package com.ozcaar.invirtual.draft.service;

import static com.ozcaar.invirtual.billing.service.StripeService.DRAFT_CHECKOUT_ATTEMPT_KEY;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.ozcaar.invirtual.auth.service.AuthService;
import com.ozcaar.invirtual.billing.model.CheckoutAttemptModel;
import com.ozcaar.invirtual.billing.model.CheckoutAttemptModel.Status;
import com.ozcaar.invirtual.billing.repository.CheckoutAttemptRepository;
import com.ozcaar.invirtual.draft.dto.read.AdminDraftCheckoutAttemptReadDTO;
import com.ozcaar.invirtual.draft.dto.read.AdminDraftCheckoutOrderReadDTO;
import com.ozcaar.invirtual.draft.dto.update.AdminDraftCheckoutResolveDTO;
import com.ozcaar.invirtual.draft.exception.DraftPublicationException;
import com.ozcaar.invirtual.entitlement.model.EntitlementModel;
import com.ozcaar.invirtual.entitlement.repository.EntitlementRepository;
import com.ozcaar.invirtual.invitation.model.InvitationModel;
import com.ozcaar.invirtual.order.model.OrderModel;
import com.ozcaar.invirtual.order.model.OrderModel.FulfillmentStatus;
import com.ozcaar.invirtual.order.model.OrderModel.PaymentKind;
import com.ozcaar.invirtual.order.model.OrderModel.ResolutionCode;
import com.ozcaar.invirtual.order.service.OrderRepository;
import com.ozcaar.invirtual.plan.enums.EnvironmentEnum;
import com.ozcaar.invirtual.user.model.UserModel;
import com.ozcaar.invirtual.user.repository.UserRepository;
import com.stripe.exception.StripeException;
import com.stripe.model.Charge;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.checkout.SessionListParams;
import com.stripe.param.checkout.SessionRetrieveParams;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminDraftCheckoutService {

    // The last permitted creation retry is before hour 23 and a session can remain open for 24 hours.
    private static final Duration ABANDONMENT_WINDOW = Duration.ofHours(48);
    private static final Duration CLOCK_MARGIN = Duration.ofMinutes(5);

    private final AuthService authService;
    private final DraftCheckoutService checkoutService;
    private final DraftCheckoutFulfillmentService fulfillmentService;
    private final CheckoutAttemptRepository attemptRepository;
    private final OrderRepository orderRepository;
    private final EntitlementRepository entitlementRepository;
    private final UserRepository userRepository;
    private final TransactionTemplate transactions;

    @PersistenceContext
    private EntityManager entityManager;

    private record ResolutionTarget(CheckoutAttemptModel attempt, String sessionId, String paymentIntentId,
            Long amount, String currency, PaymentKind kind, AdminDraftCheckoutOrderReadDTO previousResult) {
    }

    @Transactional(readOnly = true)
    public AdminDraftCheckoutOrderReadDTO.Page orders(FulfillmentStatus status, int page, int size) {
        var statuses = status == null ? List.of(FulfillmentStatus.PENDING, FulfillmentStatus.REQUIRES_REVIEW) : List.of(status);
        var result = orderRepository.findByCheckoutAttemptIsNotNullAndFulfillmentStatusInOrderByCreatedAtAscIdAsc(
                statuses, pageRequest(page, size));
        return new AdminDraftCheckoutOrderReadDTO.Page(result.map(this::orderDto).getContent(), page, result.hasNext());
    }

    @Transactional(readOnly = true)
    public AdminDraftCheckoutAttemptReadDTO.Page attempts(Status status, int page, int size) {
        var statuses = status == null ? List.of(Status.CREATING, Status.OPEN, Status.PAID_PENDING) : List.of(status);
        var result = attemptRepository.findByStatusInOrderByCreatedAtAscIdAsc(statuses, pageRequest(page, size));
        return new AdminDraftCheckoutAttemptReadDTO.Page(result.map(this::attemptDto).getContent(), page, result.hasNext());
    }

    public AdminDraftCheckoutOrderReadDTO reconcile(String sessionId) {
        requireStripeId(sessionId, "cs_");
        fulfillmentService.reconcile(sessionId);
        return transactions.execute(tx -> orderDto(orderRepository.findByStripeSessionId(sessionId)
                .filter(order -> order.getCheckoutAttempt() != null)
                .orElseThrow(() -> notFound("No se encontró la orden conciliada."))));
    }

    public AdminDraftCheckoutOrderReadDTO resolve(UUID orderId, AdminDraftCheckoutResolveDTO request) {
        Integer actor = currentAdminId();
        boolean refund = request.resolution() == ResolutionCode.REFUNDED;
        if (refund != (request.stripeRefundId() != null)) {
            throw error(HttpStatus.BAD_REQUEST, "CHECKOUT_RESOLUTION_INVALID",
                    "Indica stripeRefundId únicamente para la resolución REFUNDED.");
        }

        ResolutionTarget target = transactions.execute(tx -> {
            OrderModel order = requireOrder(orderId);
            var previous = previousResolution(order, request);
            CheckoutAttemptModel attempt = order.getCheckoutAttempt();
            return new ResolutionTarget(attempt, order.getStripeSessionId(), order.getStripePaymentIntentId(),
                    order.getAmountTotal(), order.getCurrency(), order.getPaymentKind(), previous);
        });
        if (target.previousResult() != null) return target.previousResult();

        verifyResolution(target, request);
        return transactions.execute(tx -> {
            CheckoutAttemptModel attempt = lockAttempt(target.attempt().getId());
            OrderModel order = requireOrder(orderId);
            entityManager.refresh(order, LockModeType.PESSIMISTIC_WRITE);
            var previous = previousResolution(order, request);
            if (previous != null) return previous;
            if (!attempt.getId().equals(order.getCheckoutAttempt().getId())
                    || !target.sessionId().equals(order.getStripeSessionId())
                    || !Objects.equals(target.paymentIntentId(), order.getStripePaymentIntentId())
                    || !Objects.equals(target.amount(), order.getAmountTotal())
                    || !Objects.equals(target.currency(), order.getCurrency())
                    || target.kind() != order.getPaymentKind()
                    || entitlementRepository.findByOrder_Id(orderId).isPresent()) {
                throw conflict("CHECKOUT_RESOLUTION_CONFLICT", "La orden cambió o ya tiene un derecho asociado.");
            }
            order.setResolutionCode(request.resolution());
            order.setResolvedAt(Instant.now());
            order.setResolvedByUserId(actor);
            order.setStripeRefundId(request.stripeRefundId());
            order.setFulfillmentStatus(FulfillmentStatus.RESOLVED);

            // Only unresolved attempts can be released, and only after their primary order is resolved.
            if (attempt.getStatus() == Status.PAID_PENDING && attempt.getStripeSessionId() != null) {
                var related = orderRepository.findAllByCheckoutAttempt_Id(attempt.getId());
                boolean primaryResolved = related.stream().anyMatch(relatedOrder ->
                        attempt.getStripeSessionId().equals(relatedOrder.getStripeSessionId())
                                && relatedOrder.getFulfillmentStatus() == FulfillmentStatus.RESOLVED);
                boolean pendingOrders = related.stream().anyMatch(relatedOrder ->
                        relatedOrder.getFulfillmentStatus() == FulfillmentStatus.PENDING
                                || relatedOrder.getFulfillmentStatus() == FulfillmentStatus.REQUIRES_REVIEW);
                if (primaryResolved && !pendingOrders) attempt.setStatus(Status.RESOLVED);
            }
            return orderDto(order);
        });
    }

    public AdminDraftCheckoutAttemptReadDTO abandon(UUID attemptId, String reason) {
        Integer actor = currentAdminId();
        String auditReason = reason.strip();
        CheckoutAttemptModel candidate = transactions.execute(tx -> {
            CheckoutAttemptModel attempt = requireAttempt(attemptId);
            if (attempt.getAbandonedAt() == null) requireAbandonable(attempt);
            return attempt;
        });
        if (candidate.getAbandonedAt() != null) {
            return transactions.execute(tx -> abandonmentReplay(requireAttempt(attemptId), auditReason));
        }

        List<OrderModel> resolvedOrders = transactions.execute(tx -> requireResolvedOrders(candidate));
        Map<String, UUID> orderIds = resolvedOrders.stream()
                .collect(Collectors.toMap(OrderModel::getStripeSessionId, OrderModel::getId));
        Set<String> expiredSessions = verifyStripeSessionsForAbandonment(candidate, orderIds.keySet());
        for (OrderModel order : resolvedOrders) {
            verifyClosedOrder(candidate, order);
        }

        return transactions.execute(tx -> {
            CheckoutAttemptModel attempt = lockAttempt(attemptId);
            if (attempt.getAbandonedAt() != null) return abandonmentReplay(attempt, auditReason);
            requireAbandonable(attempt);
            List<OrderModel> currentOrders = requireResolvedOrders(attempt);
            if (currentOrders.size() != orderIds.size() || currentOrders.stream()
                    .anyMatch(order -> !order.getId().equals(orderIds.get(order.getStripeSessionId())))
                    || expiredSessions.stream().anyMatch(orderRepository::existsByStripeSessionId)) {
                throw conflict("CHECKOUT_ABANDONMENT_CONFLICT", "Las órdenes cambiaron durante la verificación en Stripe.");
            }
            attempt.setStatus(Status.RESOLVED);
            attempt.setAbandonedAt(Instant.now());
            attempt.setAbandonedByUserId(actor);
            attempt.setAbandonmentReason(auditReason);
            return attemptDto(attempt);
        });
    }

    private Session verifyResolution(ResolutionTarget target, AdminDraftCheckoutResolveDTO request) {
        checkoutService.requireStripeEnvironment(target.attempt());
        Session session = fulfillmentService.retrieveCompletedSession(target.sessionId());
        if (!target.attempt().getId().equals(fulfillmentService.identifyAttempt(session, null))
                || !Objects.equals(target.amount(), session.getAmountTotal())
                || target.currency() == null || !target.currency().equalsIgnoreCase(session.getCurrency())
                || !Objects.equals(target.paymentIntentId(), session.getPaymentIntent())) {
            throw conflict("CHECKOUT_RESOLUTION_CONFLICT", "La sesión verificada no coincide con la orden.");
        }

        if (request.resolution() == ResolutionCode.NO_COST) {
            if (target.kind() != PaymentKind.NO_COST_DISCOUNT
                    || fulfillmentService.paymentKind(target.attempt(), session) != PaymentKind.NO_COST_DISCOUNT) {
                throw conflict("CHECKOUT_RESOLUTION_CONFLICT", "Stripe no confirmó una compra sin costo autorizada.");
            }
            return session;
        }

        if (target.kind() != PaymentKind.MONETARY || target.paymentIntentId() == null || target.amount() == null
                || target.amount() <= 0) {
            throw conflict("CHECKOUT_REFUND_UNCONFIRMED", "La orden no tiene un cobro monetario verificable.");
        }
        try {
            Refund refund = Refund.retrieve(request.stripeRefundId(), checkoutService.stripeOptions());
            PaymentIntent payment = session.getPaymentIntentObject();
            if (!request.stripeRefundId().equals(refund.getId()) || !"succeeded".equals(refund.getStatus())
                    || !target.paymentIntentId().equals(refund.getPaymentIntent())
                    || payment == null || payment.getLatestCharge() == null || !payment.getLatestCharge().equals(refund.getCharge())
                    || !target.amount().equals(refund.getAmount()) || !target.currency().equalsIgnoreCase(refund.getCurrency())) {
                throw conflict("CHECKOUT_REFUND_UNCONFIRMED", "Stripe no confirmó un reembolso total para ese cobro.");
            }
        } catch (StripeException ex) {
            throw stripeFailure(ex);
        }
        return session;
    }

    private void requireAbandonable(CheckoutAttemptModel attempt) {
        if ((attempt.getStatus() != Status.CREATING && attempt.getStatus() != Status.FAILED)
                || attempt.getStripeSessionId() != null
                || Instant.now().isBefore(attempt.getCreatedAt().plus(ABANDONMENT_WINDOW))) {
            throw conflict("CHECKOUT_ABANDONMENT_CONFLICT",
                    "Solo se puede cerrar un intento abandonado de al menos 48 horas sin sesión principal registrada.");
        }
    }

    private List<OrderModel> requireResolvedOrders(CheckoutAttemptModel attempt) {
        List<OrderModel> orders = orderRepository.findAllByCheckoutAttempt_Id(attempt.getId());
        for (OrderModel order : orders) {
            entityManager.refresh(order);
            ResolutionCode resolution = order.getResolutionCode();
            if (order.getFulfillmentStatus() != FulfillmentStatus.RESOLVED
                    || order.getResolvedAt() == null || order.getResolvedByUserId() == null || resolution == null
                    || (resolution == ResolutionCode.REFUNDED
                        && (order.getStripeRefundId() == null || order.getStripeRefundId().isBlank()))
                    || entitlementRepository.findByOrder_Id(order.getId()).isPresent()) {
                throw conflict("CHECKOUT_ABANDONMENT_CONFLICT",
                        "Todas las órdenes del intento requieren una resolución auditada y sin un derecho asociado.");
            }
        }
        return orders;
    }

    private void verifyClosedOrder(CheckoutAttemptModel attempt, OrderModel order) {
        var target = new ResolutionTarget(attempt, order.getStripeSessionId(), order.getStripePaymentIntentId(),
                order.getAmountTotal(), order.getCurrency(), order.getPaymentKind(), null);
        var resolution = new AdminDraftCheckoutResolveDTO(order.getResolutionCode(), order.getStripeRefundId());
        Session session = verifyResolution(target, resolution);
        if (order.getResolutionCode() == ResolutionCode.REFUNDED) {
            PaymentIntent payment = session.getPaymentIntentObject();
            Charge charge = payment.getLatestChargeObject();
            if (charge == null || !payment.getLatestCharge().equals(charge.getId())
                    || !target.paymentIntentId().equals(charge.getPaymentIntent())
                    || !session.getLivemode().equals(charge.getLivemode())
                    || !"succeeded".equals(charge.getStatus()) || !Boolean.TRUE.equals(charge.getCaptured())
                    || !Boolean.FALSE.equals(charge.getDisputed())
                    || !Boolean.TRUE.equals(charge.getRefunded())
                    || !target.amount().equals(charge.getAmountRefunded())
                    || !target.amount().equals(charge.getAmountCaptured())
                    || !target.currency().equalsIgnoreCase(charge.getCurrency())) {
                throw conflict("CHECKOUT_REFUND_UNCONFIRMED",
                        "Stripe no confirmó que el cobro esté totalmente reembolsado y sin disputa.");
            }
        }
    }

    private Set<String> verifyStripeSessionsForAbandonment(CheckoutAttemptModel attempt, Set<String> resolvedSessions) {
        checkoutService.requireStripeEnvironment(attempt);
        RequestOptions options = checkoutService.stripeOptions();
        String reference = attempt.getId().toString();
        var created = SessionListParams.Created.builder()
                .setGte(attempt.getCreatedAt().minus(CLOCK_MARGIN).getEpochSecond())
                .setLte(Instant.now().getEpochSecond())
                .build();
        var parameters = SessionListParams.builder().setCreated(created).setLimit(100L);
        Set<String> expiredSessions = new HashSet<>();
        Set<String> cursors = new HashSet<>();
        try {
            while (true) {
                var page = Session.list(parameters.build(), options);
                List<Session> sessions = page.getData();
                if (sessions == null || page.getHasMore() == null || (sessions.isEmpty() && !cursors.isEmpty())) {
                    throw stripeSessionSearchUnconfirmed();
                }
                for (Session session : sessions) {
                    if (session == null || session.getId() == null || session.getId().isBlank()) {
                        throw stripeSessionSearchUnconfirmed();
                    }
                    boolean related = reference.equals(session.getClientReferenceId())
                            || (session.getMetadata() != null
                                && reference.equals(session.getMetadata().get(DRAFT_CHECKOUT_ATTEMPT_KEY)));
                    if (related && !resolvedSessions.contains(session.getId())) {
                        verifyExpiredUnpaidSession(attempt, session.getId(), options);
                        expiredSessions.add(session.getId());
                    }
                }
                if (!page.getHasMore()) return expiredSessions;
                String cursor = sessions.isEmpty() ? null : sessions.getLast().getId();
                if (cursor == null || cursor.isBlank() || !cursors.add(cursor)) throw stripeSessionSearchUnconfirmed();
                parameters.setStartingAfter(cursor);
            }
        } catch (StripeException ex) {
            throw stripeFailure(ex);
        }
    }

    private void verifyExpiredUnpaidSession(CheckoutAttemptModel attempt, String sessionId, RequestOptions options)
            throws StripeException {
        var expand = SessionRetrieveParams.builder().addExpand("payment_intent.latest_charge").build();
        Session session = Session.retrieve(sessionId, expand, options);
        if (!sessionId.equals(session.getId())
                || !Boolean.valueOf(attempt.getEnvironment() == EnvironmentEnum.LIVE).equals(session.getLivemode())
                || !"payment".equals(session.getMode())
                || !attempt.getId().equals(fulfillmentService.identifyAttempt(session, null))
                || !attempt.getDraftId().toString().equals(session.getMetadata().get("draftId"))
                || !Long.toString(attempt.getDraftVersion()).equals(session.getMetadata().get("draftVersion"))
                || !"expired".equals(session.getStatus()) || !"unpaid".equals(session.getPaymentStatus())
                || !hasNoCollectiblePayment(session)) {
            throw conflict("CHECKOUT_SESSION_UNRESOLVED",
                    "Stripe no confirmó la expiración sin cobro de la sesión " + sessionId + ".");
        }
    }

    private boolean hasNoCollectiblePayment(Session session) {
        if (session.getPaymentIntent() == null) return true;
        PaymentIntent payment = session.getPaymentIntentObject();
        if (payment == null || !session.getPaymentIntent().equals(payment.getId())
                || !session.getLivemode().equals(payment.getLivemode()) || !"canceled".equals(payment.getStatus())
                || !Long.valueOf(0).equals(payment.getAmountReceived())
                || !Long.valueOf(0).equals(payment.getAmountCapturable())) return false;
        if (payment.getLatestCharge() == null) return true;
        Charge charge = payment.getLatestChargeObject();
        return charge != null && payment.getLatestCharge().equals(charge.getId())
                && payment.getId().equals(charge.getPaymentIntent())
                && session.getLivemode().equals(charge.getLivemode())
                && ("succeeded".equals(charge.getStatus()) || "failed".equals(charge.getStatus()))
                && Long.valueOf(0).equals(charge.getAmountCaptured())
                && Long.valueOf(0).equals(charge.getAmountRefunded())
                && Boolean.FALSE.equals(charge.getDisputed());
    }

    private DraftPublicationException stripeSessionSearchUnconfirmed() {
        return error(HttpStatus.BAD_GATEWAY, "CHECKOUT_STRIPE_UNCONFIRMED",
                "Stripe no confirmó que se hayan revisado todas las sesiones del intento.");
    }

    private AdminDraftCheckoutAttemptReadDTO abandonmentReplay(CheckoutAttemptModel attempt, String reason) {
        if (!attempt.getAbandonmentReason().equals(reason)) {
            throw conflict("CHECKOUT_RESOLUTION_CONFLICT", "El cierre ya fue auditado con otro motivo.");
        }
        return attemptDto(attempt);
    }

    private AdminDraftCheckoutOrderReadDTO previousResolution(OrderModel order, AdminDraftCheckoutResolveDTO request) {
        if (order.getFulfillmentStatus() == FulfillmentStatus.RESOLVED
                && order.getResolutionCode() == request.resolution()
                && Objects.equals(order.getStripeRefundId(), request.stripeRefundId())) return orderDto(order);
        if (order.getFulfillmentStatus() != FulfillmentStatus.REQUIRES_REVIEW) {
            throw conflict("CHECKOUT_RESOLUTION_CONFLICT", "La orden no está pendiente de revisión.");
        }
        return null;
    }

    private CheckoutAttemptModel lockAttempt(UUID attemptId) {
        CheckoutAttemptModel attempt = requireAttempt(attemptId);
        userRepository.findForPublication(attempt.getUser().getUserId())
                .orElseThrow(() -> notFound("No se encontró el usuario del intento."));
        entityManager.refresh(attempt, LockModeType.PESSIMISTIC_WRITE);
        return attempt;
    }

    private CheckoutAttemptModel requireAttempt(UUID attemptId) {
        return attemptRepository.findById(attemptId).orElseThrow(() -> notFound("No se encontró el intento."));
    }

    private OrderModel requireOrder(UUID orderId) {
        return orderRepository.findById(orderId).filter(order -> order.getCheckoutAttempt() != null)
                .orElseThrow(() -> notFound("No se encontró la orden de Checkout de borradores."));
    }

    private Integer currentAdminId() {
        return authService.getUserFromToken().map(UserModel::getUserId)
                .orElseThrow(() -> notFound("No se encontró el administrador autenticado."));
    }

    private PageRequest pageRequest(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "Usa una página no negativa y un tamaño de 1 a 100.");
        }
        return PageRequest.of(page, size);
    }

    private void requireStripeId(String id, String prefix) {
        if (id == null || id.length() <= prefix.length() || id.length() > 120
                || !id.startsWith(prefix) || !id.matches("[A-Za-z0-9_]+")) {
            throw error(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "El identificador de Stripe no es válido.");
        }
    }

    private AdminDraftCheckoutOrderReadDTO orderDto(OrderModel order) {
        CheckoutAttemptModel attempt = order.getCheckoutAttempt();
        UUID invitationId = order.getFulfillmentStatus() == FulfillmentStatus.FULFILLED
                ? entitlementRepository.findByOrder_Id(order.getId())
                        .filter(entitlement -> entitlement.getConsumedAt() != null)
                        .map(EntitlementModel::getInvitation).map(InvitationModel::getInvitationUuid).orElse(null)
                : null;
        return new AdminDraftCheckoutOrderReadDTO(order.getId(), attempt.getId(), attempt.getDraftId(),
                attempt.getUser().getUserId(), attempt.getEnvironment(), order.getStripeSessionId(),
                order.getStripeSessionId().equals(attempt.getStripeSessionId()), attempt.getStripePriceId(),
                order.getStripeLineItemsSnapshot(), order.getAmountTotal(), order.getCurrency(), order.getPaymentKind(),
                order.getFulfillmentStatus(), order.getFulfillmentReason(), order.getCreatedAt(), invitationId,
                order.getResolutionCode(), order.getResolvedAt(), order.getResolvedByUserId(), order.getStripeRefundId());
    }

    private AdminDraftCheckoutAttemptReadDTO attemptDto(CheckoutAttemptModel attempt) {
        return new AdminDraftCheckoutAttemptReadDTO(attempt.getId(), attempt.getDraftId(), attempt.getDraftVersion(),
                attempt.getUser().getUserId(), attempt.getEnvironment(), attempt.getStatus(), attempt.getStripeSessionId(),
                attempt.getCreatedAt(), attempt.getExpiresAt(), attempt.getAbandonedAt(), attempt.getAbandonedByUserId(),
                attempt.getAbandonmentReason());
    }

    private DraftPublicationException stripeFailure(StripeException ex) {
        log.warn("Administrative Checkout verification failed (status={}, code={})", ex.getStatusCode(), ex.getCode());
        return error(HttpStatus.BAD_GATEWAY, "CHECKOUT_STRIPE_UNCONFIRMED", "Stripe no confirmó la operación administrativa.");
    }

    private DraftPublicationException conflict(String code, String message) {
        return error(HttpStatus.CONFLICT, code, message);
    }

    private DraftPublicationException notFound(String message) {
        return error(HttpStatus.NOT_FOUND, "CHECKOUT_NOT_FOUND", message);
    }

    private DraftPublicationException error(HttpStatus status, String code, String message) {
        return new DraftPublicationException(status, code, message);
    }
}
