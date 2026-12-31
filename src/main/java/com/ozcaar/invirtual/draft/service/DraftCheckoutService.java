package com.ozcaar.invirtual.draft.service;

import static com.ozcaar.invirtual.billing.service.StripeService.DRAFT_CHECKOUT_ATTEMPT_KEY;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ozcaar.invirtual.auth.service.AuthService;
import com.ozcaar.invirtual.billing.config.StripeCheckoutProperties;
import com.ozcaar.invirtual.billing.enums.BillingTypeEnum;
import com.ozcaar.invirtual.billing.model.CheckoutAttemptModel;
import com.ozcaar.invirtual.billing.model.CheckoutAttemptModel.Status;
import com.ozcaar.invirtual.billing.repository.CheckoutAttemptRepository;
import com.ozcaar.invirtual.draft.dto.create.DraftCheckoutCreateDTO;
import com.ozcaar.invirtual.draft.dto.read.DraftCheckoutReadDTO;
import com.ozcaar.invirtual.draft.exception.DraftPublicationException;
import com.ozcaar.invirtual.draft.model.DraftModel;
import com.ozcaar.invirtual.draft.repository.DraftRepository;
import com.ozcaar.invirtual.entitlement.model.EntitlementModel;
import com.ozcaar.invirtual.entitlement.repository.EntitlementRepository;
import com.ozcaar.invirtual.invitation.model.InvitationModel;
import com.ozcaar.invirtual.order.model.OrderModel;
import com.ozcaar.invirtual.order.model.OrderModel.FulfillmentStatus;
import com.ozcaar.invirtual.order.model.OrderModel.PaymentKind;
import com.ozcaar.invirtual.order.service.OrderRepository;
import com.ozcaar.invirtual.plan.enums.EnvironmentEnum;
import com.ozcaar.invirtual.plan.model.PlanDiscountModel;
import com.ozcaar.invirtual.plan.model.PlanModel;
import com.ozcaar.invirtual.plan.service.PriceResolverService;
import com.ozcaar.invirtual.plan.service.PriceResolverService.ResolvedCheckout;
import com.ozcaar.invirtual.user.model.UserModel;
import com.ozcaar.invirtual.user.repository.UserRepository;
import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.StripeException;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class DraftCheckoutService {

    // Leave a margin before Stripe can prune a v1 idempotency key after 24 hours.
    private static final Duration CREATION_RETRY_WINDOW = Duration.ofHours(23);

    private final AuthService authService;
    private final UserRepository userRepository;
    private final DraftRepository draftRepository;
    private final CheckoutAttemptRepository attemptRepository;
    private final EntitlementRepository entitlementRepository;
    private final OrderRepository orderRepository;
    private final DraftPublicationService publicationService;
    private final PriceResolverService priceResolver;
    private final StripeCheckoutProperties stripeProperties;
    private final TransactionTemplate transactions;
    private final ObjectMapper mapper;

    @PersistenceContext
    private EntityManager entityManager;

    @Value("${app.draft-checkout.enabled:false}")
    private boolean enabled;

    @Value("${app.draft-publication.enabled:false}")
    private boolean publicationEnabled;

    @Value("${app.legacy-checkout.enabled:true}")
    private boolean legacyCheckoutEnabled;

    public record Started(DraftCheckoutReadDTO checkout, boolean created) {
    }

    private record Reservation(CheckoutAttemptModel attempt, boolean created) {
    }

    public Started start(DraftCheckoutCreateDTO request) {
        requireNewSales();
        stripeOptions();
        Integer userId = currentUserId();
        Reservation reservation = transactions.execute(tx -> reserve(userId, request));
        CheckoutAttemptModel attempt = ensureSession(userId, reservation.attempt());
        return new Started(refresh(userId, attempt), reservation.created());
    }

    public DraftCheckoutReadDTO get(UUID attemptId) {
        Integer userId = currentUserId();
        return refresh(userId, requireAttempt(userId, attemptId));
    }

    public Optional<DraftCheckoutReadDTO> getCurrent() {
        Integer userId = currentUserId();
        return attemptRepository.findPendingByUserId(userId).map(attempt -> refresh(userId, attempt));
    }

    public DraftCheckoutReadDTO cancel(UUID attemptId) {
        Integer userId = currentUserId();
        CheckoutAttemptModel attempt = requireAttempt(userId, attemptId);
        if (attempt.getStatus() == Status.CREATING && attempt.getStripeSessionId() == null && !newSalesEnabled()) {
            throw failure(HttpStatus.CONFLICT, "CHECKOUT_RECONCILIATION_REQUIRED",
                    "La sesión no está confirmada. Se requiere conciliación mientras las ventas están pausadas.");
        }
        attempt = ensureSession(userId, attempt);
        if (attempt.getStripeSessionId() == null || !canObserve(attempt) || attempt.getStatus() == Status.PAID_PENDING) {
            return cancellationResult(toDto(attempt, null, null));
        }

        Session session = retrieveSession(attempt);
        if (observedStatus(session) != Status.OPEN) {
            return cancellationResult(recordObservation(userId, attempt, session, false));
        }
        try {
            Session expired = session.expire(stripeOptions());
            return cancellationResult(recordObservation(userId, attempt, expired, true));
        } catch (InvalidRequestException ex) {
            // Checkout may have completed or expired between retrieve and expire.
            DraftCheckoutReadDTO current = refresh(userId, attempt);
            if (current.status() != Status.OPEN) return cancellationResult(current);
            throw stripeFailure(attempt, ex);
        } catch (StripeException ex) {
            throw stripeFailure(attempt, ex);
        }
    }

    private Reservation reserve(Integer userId, DraftCheckoutCreateDTO request) {
        UserModel user = userRepository.findForPublication(userId)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Usuario no registrado."));
        Optional<CheckoutAttemptModel> pending = attemptRepository.findPendingByUserId(userId);
        if (pending.isPresent()) {
            CheckoutAttemptModel attempt = pending.get();
            requireStripeEnvironment(attempt);
            if (!attempt.getDraftId().equals(request.draftId()) || attempt.getDraftVersion() != request.version()) {
                throw failure(HttpStatus.CONFLICT, "CHECKOUT_IN_PROGRESS",
                        "Recupera el Checkout de la versión original antes de iniciar otro.");
            }
            return new Reservation(attempt, false);
        }

        DraftModel draft = draftRepository.findByIdAndUser_UserId(request.draftId(), userId)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "DRAFT_NOT_FOUND", "Borrador no encontrado."));
        if (!Objects.equals(draft.getVersion(), request.version())) {
            throw failure(HttpStatus.CONFLICT, "DRAFT_CHANGED", "El borrador cambió. Recupéralo antes de iniciar Checkout.");
        }
        // Resolve before reserving a new payment. Pending attempts keep their original parameters.
        publicationService.preparePublication(draft, user);
        entitlementRepository.findAvailableForUpdate(user.getSupabaseId(), Pageable.unpaged()).stream()
                .findFirst().ifPresent(entitlement -> {
                    publicationService.validateEntitlement(entitlement, draft);
                    throw failure(HttpStatus.CONFLICT, "ENTITLEMENT_AVAILABLE", "Ya tienes un derecho compatible. Úsalo para publicar.");
                });

        PlanModel plan = draft.getPlan();
        if (!plan.isActive()) {
            throw failure(HttpStatus.BAD_REQUEST, "PLAN_INACTIVE", "El plan ya no admite nuevas compras.");
        }
        String currency = request.currency() == null ? stripeProperties.getDefaultCurrency() : request.currency();
        currency = currency.toUpperCase(Locale.ROOT);
        String promoCode = request.promoCode();
        ResolvedCheckout price = priceResolver.resolve(plan.getCode(), stripeEnvironment(), currency, BillingTypeEnum.ONE_TIME, promoCode);
        if (promoCode != null && !promoCode.isBlank() && price.discountToApply().isEmpty()) {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_PROMO_CODE", "El código promocional no está disponible para este plan.");
        }

        CheckoutAttemptModel attempt = new CheckoutAttemptModel();
        attempt.setUser(user);
        attempt.setDraftId(draft.getId());
        attempt.setDraftVersion(draft.getVersion());
        attempt.setPlan(plan);
        attempt.setPlanCodeSnapshot(plan.getCode());
        attempt.setPlanNameSnapshot(plan.getName());
        attempt.setMaxPeople(plan.getMaxPeople());
        attempt.setDurationDays(plan.getDurationDays());
        attempt.setStripePriceId(price.stripePriceIdToCharge());
        attempt.setCurrency(currency);
        attempt.setEnvironment(stripeEnvironment());
        attempt.setRequestParameters(checkoutParameters(attempt, price));
        // Commit the attempt and its exact parameters before making any Stripe request.
        return new Reservation(attemptRepository.saveAndFlush(attempt), true);
    }

    private ObjectNode checkoutParameters(CheckoutAttemptModel attempt, ResolvedCheckout price) {
        UUID id = attempt.getId();
        ObjectNode parameters = mapper.createObjectNode();
        parameters.put("mode", "payment");
        parameters.put("client_reference_id", id.toString());
        parameters.put("success_url", returnUrl(stripeProperties.getSuccessUrl(), id));
        parameters.put("cancel_url", returnUrl(stripeProperties.getCancelUrl(), id));
        parameters.putArray("payment_method_types").add("card");
        parameters.putArray("line_items").addObject()
                .put("price", price.stripePriceIdToCharge()).put("quantity", 1);
        parameters.putObject("metadata")
                .put(DRAFT_CHECKOUT_ATTEMPT_KEY, id.toString())
                .put("draftId", attempt.getDraftId().toString())
                .put("draftVersion", Long.toString(attempt.getDraftVersion()));
        price.discountToApply().ifPresent(discount -> applyDiscount(parameters, discount));
        return parameters;
    }

    private void applyDiscount(ObjectNode parameters, PlanDiscountModel discount) {
        String promotion = discount.getStripePromotionCodeId();
        String coupon = discount.getStripeCouponId();
        if (promotion != null && !promotion.isBlank()) {
            parameters.putArray("discounts").addObject().put("promotion_code", promotion.trim());
        } else if (coupon != null && !coupon.isBlank()) {
            parameters.putArray("discounts").addObject().put("coupon", coupon.trim());
        } else {
            throw failure(HttpStatus.BAD_REQUEST, "INVALID_PROMO_CODE", "El descuento no tiene una referencia válida de Stripe.");
        }
    }

    private String returnUrl(String configuredUrl, UUID attemptId) {
        return UriComponentsBuilder.fromUriString(configuredUrl).replaceQueryParam("attemptId", attemptId).build().toUriString();
    }

    private CheckoutAttemptModel ensureSession(Integer userId, CheckoutAttemptModel attempt) {
        if (attempt.getStatus() != Status.CREATING || attempt.getStripeSessionId() != null) return attempt;
        requireNewSales();
        requireStripeEnvironment(attempt);
        if (!Instant.now().isBefore(attempt.getCreatedAt().plus(CREATION_RETRY_WINDOW))) {
            throw failure(HttpStatus.CONFLICT, "CHECKOUT_RECONCILIATION_REQUIRED",
                    "El intento necesita revisión antes de volver a crear una sesión.");
        }

        Map<String, Object> parameters = mapper.convertValue(attempt.getRequestParameters(), new TypeReference<>() {});
        RequestOptions options = RequestOptions.builder().setApiKey(stripeProperties.getSecretKey())
                .setIdempotencyKey(attempt.getId().toString()).build();
        try {
            Session session = Session.create(parameters, options);
            verifySession(attempt, session);
            return transactions.execute(tx -> {
                CheckoutAttemptModel current = lockAttempt(userId, attempt.getId());
                verifySession(current, session);
                current.setStripeSessionId(session.getId());
                current.setExpiresAt(expiresAt(session));
                return current;
            });
        } catch (InvalidRequestException ex) {
            // Only a definitive parameter rejection can release an attempt without a session.
            if (Integer.valueOf(400).equals(ex.getStatusCode()) && ex.getParam() != null) {
                transactions.executeWithoutResult(tx -> {
                    CheckoutAttemptModel current = lockAttempt(userId, attempt.getId());
                    if (current.getStatus() == Status.CREATING && current.getStripeSessionId() == null) {
                        current.setStatus(Status.FAILED);
                    }
                });
            }
            throw stripeFailure(attempt, ex);
        } catch (StripeException ex) {
            throw stripeFailure(attempt, ex);
        }
    }

    private DraftCheckoutReadDTO refresh(Integer userId, CheckoutAttemptModel attempt) {
        if (attempt.getStripeSessionId() == null || !canObserve(attempt)) return toDto(attempt, null, null);
        if (attempt.getStatus() == Status.PAID_PENDING) {
            DraftCheckoutReadDTO persisted = toDto(attempt, null, null);
            if (persisted.fulfillmentStatus() != null) return persisted;
        }
        return recordObservation(userId, attempt, retrieveSession(attempt), false);
    }

    private Session retrieveSession(CheckoutAttemptModel attempt) {
        requireStripeEnvironment(attempt);
        try {
            Session session = Session.retrieve(attempt.getStripeSessionId(), stripeOptions());
            verifySession(attempt, session);
            return session;
        } catch (StripeException ex) {
            throw stripeFailure(attempt, ex);
        }
    }

    private DraftCheckoutReadDTO recordObservation(Integer userId, CheckoutAttemptModel attempt, Session session, boolean cancelled) {
        Status observed = observedStatus(session);
        if (observed != Status.EXPIRED && !attempt.getCurrency().equalsIgnoreCase(session.getCurrency())) {
            throw stripeUnconfirmed("La moneda de la sesión de Stripe no coincide con el intento.");
        }
        PaymentKind kind = observed == Status.PAID_PENDING ? paymentKind(attempt, session) : null;
        CheckoutAttemptModel current = transactions.execute(tx -> {
            CheckoutAttemptModel locked = lockAttempt(userId, attempt.getId());
            verifySession(locked, session);
            if (locked.getStatus() == Status.CREATING || locked.getStatus() == Status.OPEN) {
                locked.setStatus(cancelled && observed == Status.EXPIRED ? Status.CANCELLED : observed);
                locked.setExpiresAt(expiresAt(session));
            }
            return locked;
        });
        String url = current.getStatus() == Status.OPEN && observed == Status.OPEN ? session.getUrl() : null;
        return toDto(current, url, current.getStatus() == Status.PAID_PENDING ? kind : null);
    }

    private Status observedStatus(Session session) {
        if ("open".equals(session.getStatus())) return Status.OPEN;
        if ("expired".equals(session.getStatus())) return Status.EXPIRED;
        if ("complete".equals(session.getStatus())) return Status.PAID_PENDING;
        throw stripeUnconfirmed("Stripe no confirmó el estado de la sesión.");
    }

    private PaymentKind paymentKind(CheckoutAttemptModel attempt, Session session) {
        Long total = session.getAmountTotal();
        if (total != null && total > 0 && "paid".equals(session.getPaymentStatus())) return PaymentKind.MONETARY;
        Long subtotal = session.getAmountSubtotal();
        if (Long.valueOf(0).equals(total) && session.getPaymentIntent() == null
                && ("no_payment_required".equals(session.getPaymentStatus()) || "paid".equals(session.getPaymentStatus()))
                && attempt.getRequestParameters().path("discounts").isArray()
                && subtotal != null && subtotal > 0 && session.getTotalDetails() != null
                && subtotal.equals(session.getTotalDetails().getAmountDiscount())) {
            return PaymentKind.NO_COST_DISCOUNT;
        }
        throw stripeUnconfirmed("Stripe devolvió una compra que no pudo verificarse.");
    }

    private void verifySession(CheckoutAttemptModel attempt, Session session) {
        String id = attempt.getId().toString();
        if (!Boolean.valueOf(attempt.getEnvironment() == EnvironmentEnum.LIVE).equals(session.getLivemode())
                || !"payment".equals(session.getMode())
                || session.getId() == null || !id.equals(session.getClientReferenceId())
                || session.getMetadata() == null || !id.equals(session.getMetadata().get(DRAFT_CHECKOUT_ATTEMPT_KEY))
                || (attempt.getStripeSessionId() != null && !attempt.getStripeSessionId().equals(session.getId()))) {
            throw stripeUnconfirmed("La sesión de Stripe no coincide con el intento.");
        }
    }

    private DraftCheckoutReadDTO cancellationResult(DraftCheckoutReadDTO current) {
        return switch (current.status()) {
            case CANCELLED, EXPIRED, FAILED, RESOLVED -> current;
            case PAID_PENDING, FULFILLED -> throw failure(HttpStatus.CONFLICT, "CHECKOUT_ALREADY_COMPLETED",
                    "Stripe ya completó la compra. La cancelación no modifica el borrador ni la orden.");
            case CREATING, OPEN -> throw stripeUnconfirmed("Stripe no confirmó la cancelación.");
        };
    }

    private boolean canObserve(CheckoutAttemptModel attempt) {
        return switch (attempt.getStatus()) {
            case CREATING, OPEN, PAID_PENDING -> true;
            case EXPIRED, CANCELLED, FAILED, FULFILLED, RESOLVED -> false;
        };
    }

    private CheckoutAttemptModel requireAttempt(Integer userId, UUID attemptId) {
        return attemptRepository.findByIdAndUser_UserId(attemptId, userId)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "CHECKOUT_NOT_FOUND", "Intento de Checkout no encontrado."));
    }

    private CheckoutAttemptModel lockAttempt(Integer userId, UUID attemptId) {
        CheckoutAttemptModel attempt = requireAttempt(userId, attemptId);
        // Refresh even if the request already read this entity before calling Stripe.
        entityManager.refresh(attempt, LockModeType.PESSIMISTIC_WRITE);
        return attempt;
    }

    private Integer currentUserId() {
        return authService.getUserFromToken().map(UserModel::getUserId)
                .orElseThrow(() -> failure(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Usuario no registrado."));
    }

    private boolean newSalesEnabled() {
        return enabled && (stripeEnvironment() == EnvironmentEnum.TEST || (publicationEnabled && !legacyCheckoutEnabled));
    }

    private void requireNewSales() {
        if (!newSalesEnabled()) {
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, "CHECKOUT_DISABLED", "Las nuevas ventas de Checkout están pausadas.");
        }
    }

    EnvironmentEnum stripeEnvironment() {
        return stripeProperties.getEnvironment();
    }

    void requireStripeEnvironment(CheckoutAttemptModel attempt) {
        if (attempt.getEnvironment() != stripeEnvironment()) {
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, "CHECKOUT_STRIPE_UNAVAILABLE",
                    "El entorno de Stripe configurado no corresponde al intento.");
        }
    }

    RequestOptions stripeOptions() {
        String key = stripeProperties.getSecretKey();
        EnvironmentEnum environment = stripeEnvironment();
        String mode = environment == EnvironmentEnum.LIVE ? "live" : "test";
        if (environment == null || key == null
                || !(key.startsWith("sk_" + mode + "_") || key.startsWith("rk_" + mode + "_"))) {
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, "CHECKOUT_STRIPE_UNAVAILABLE",
                    "La credencial de Stripe no corresponde al entorno configurado.");
        }
        return RequestOptions.builder().setApiKey(key).build();
    }

    private Instant expiresAt(Session session) {
        return session.getExpiresAt() == null ? null : Instant.ofEpochSecond(session.getExpiresAt());
    }

    private DraftCheckoutReadDTO toDto(CheckoutAttemptModel attempt, String url, PaymentKind kind) {
        return transactions.execute(tx -> {
            OrderModel order = attempt.getStripeSessionId() == null ? null
                    : orderRepository.findByStripeSessionId(attempt.getStripeSessionId())
                            .filter(saved -> saved.getCheckoutAttempt() != null
                                    && attempt.getId().equals(saved.getCheckoutAttempt().getId()))
                            .orElse(null);
            FulfillmentStatus fulfillment = order == null ? null : order.getFulfillmentStatus();
            UUID invitationUuid = fulfillment == FulfillmentStatus.FULFILLED
                    ? entitlementRepository.findByOrder_Id(order.getId())
                            .filter(entitlement -> entitlement.getConsumedAt() != null
                                    && attempt.getUser().getUserId().equals(entitlement.getUser().getUserId()))
                            .map(EntitlementModel::getInvitation)
                            .map(InvitationModel::getInvitationUuid)
                            .orElse(null)
                    : null;
            Status status = attempt.getStatus();
            if (invitationUuid != null) {
                status = Status.FULFILLED;
            } else if (fulfillment != null && canObserve(attempt)) {
                status = Status.PAID_PENDING;
            }
            PaymentKind paymentKind = order == null ? kind : order.getPaymentKind();
            return new DraftCheckoutReadDTO(attempt.getId(), attempt.getDraftId(), attempt.getDraftVersion(),
                    attempt.getPlanCodeSnapshot(), attempt.getCurrency(), status, status == Status.OPEN ? url : null,
                    attempt.getExpiresAt(), paymentKind, fulfillment, invitationUuid);
        });
    }

    private DraftPublicationException stripeFailure(CheckoutAttemptModel attempt, StripeException ex) {
        log.warn("Stripe Checkout failed for attempt {} (status={}, code={})",
                attempt.getId(), ex.getStatusCode(), ex.getCode());
        return stripeUnconfirmed("No se pudo confirmar la operación con Stripe. Consulta el estado del intento.");
    }

    private DraftPublicationException stripeUnconfirmed(String message) {
        return failure(HttpStatus.BAD_GATEWAY, "STRIPE_CHECKOUT_UNCONFIRMED", message);
    }

    private DraftPublicationException failure(HttpStatus status, String code, String message) {
        return new DraftPublicationException(status, code, message);
    }
}
