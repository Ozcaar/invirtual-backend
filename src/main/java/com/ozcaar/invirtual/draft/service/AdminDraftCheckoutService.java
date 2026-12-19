package com.ozcaar.invirtual.draft.service;

import static com.ozcaar.invirtual.billing.service.StripeService.DRAFT_CHECKOUT_ATTEMPT_KEY;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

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
import com.ozcaar.invirtual.user.model.UserModel;
import com.ozcaar.invirtual.user.repository.UserRepository;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.model.checkout.Session;
import com.stripe.param.checkout.SessionListParams;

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

        requireNoStripeSession(candidate);
        return transactions.execute(tx -> {
            CheckoutAttemptModel attempt = lockAttempt(attemptId);
            if (attempt.getAbandonedAt() != null) return abandonmentReplay(attempt, auditReason);
            requireAbandonable(attempt);
            attempt.setStatus(Status.RESOLVED);
            attempt.setAbandonedAt(Instant.now());
            attempt.setAbandonedByUserId(actor);
            attempt.setAbandonmentReason(auditReason);
            return attemptDto(attempt);
        });
    }

    private void verifyResolution(ResolutionTarget target, AdminDraftCheckoutResolveDTO request) {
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
            return;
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
    }

    private void requireAbandonable(CheckoutAttemptModel attempt) {
        if ((attempt.getStatus() != Status.CREATING && attempt.getStatus() != Status.FAILED)
                || attempt.getStripeSessionId() != null || orderRepository.existsByCheckoutAttempt_Id(attempt.getId())
                || Instant.now().isBefore(attempt.getCreatedAt().plus(ABANDONMENT_WINDOW))) {
            throw conflict("CHECKOUT_ABANDONMENT_CONFLICT",
                    "Solo se puede cerrar un intento abandonado de al menos 48 horas sin sesión ni orden.");
        }
    }

    private void requireNoStripeSession(CheckoutAttemptModel attempt) {
        checkoutService.requireStripeEnvironment(attempt);
        String reference = attempt.getId().toString();
        var created = SessionListParams.Created.builder()
                .setGte(attempt.getCreatedAt().minus(CLOCK_MARGIN).getEpochSecond())
                .setLte(Instant.now().getEpochSecond())
                .build();
        try {
            var candidates = Session.list(SessionListParams.builder().setCreated(created).setLimit(100L).build(),
                    checkoutService.stripeOptions());
            for (Session session : candidates.autoPagingIterable()) {
                if (reference.equals(session.getClientReferenceId())
                        || (session.getMetadata() != null && reference.equals(session.getMetadata().get(DRAFT_CHECKOUT_ATTEMPT_KEY)))) {
                    throw conflict("CHECKOUT_SESSION_EXISTS", "Stripe tiene una sesión asociada al intento: " + session.getId());
                }
            }
        } catch (StripeException ex) {
            throw stripeFailure(ex);
        }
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
