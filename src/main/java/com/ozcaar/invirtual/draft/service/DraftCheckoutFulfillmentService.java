package com.ozcaar.invirtual.draft.service;

import static com.ozcaar.invirtual.billing.service.StripeService.DRAFT_CHECKOUT_ATTEMPT_KEY;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ozcaar.invirtual.billing.model.CheckoutAttemptModel;
import com.ozcaar.invirtual.billing.model.CheckoutAttemptModel.Status;
import com.ozcaar.invirtual.billing.repository.CheckoutAttemptRepository;
import com.ozcaar.invirtual.draft.exception.DraftPublicationException;
import com.ozcaar.invirtual.draft.model.DraftModel;
import com.ozcaar.invirtual.draft.repository.DraftRepository;
import com.ozcaar.invirtual.draft.service.PublicationConfigurationService.Resolved;
import com.ozcaar.invirtual.entitlement.model.EntitlementModel;
import com.ozcaar.invirtual.entitlement.repository.EntitlementRepository;
import com.ozcaar.invirtual.entitlement.service.EntitlementService;
import com.ozcaar.invirtual.entitlement.service.EntitlementService.EntitlementSnapshot;
import com.ozcaar.invirtual.invitation.model.InvitationModel;
import com.ozcaar.invirtual.invitation.repository.InvitationRepository;
import com.ozcaar.invirtual.order.model.OrderModel;
import com.ozcaar.invirtual.order.model.OrderModel.FulfillmentStatus;
import com.ozcaar.invirtual.order.model.OrderModel.PaymentKind;
import com.ozcaar.invirtual.order.service.OrderRepository;
import com.ozcaar.invirtual.plan.enums.EnvironmentEnum;
import com.ozcaar.invirtual.user.model.UserModel;
import com.ozcaar.invirtual.user.repository.UserRepository;
import com.stripe.exception.StripeException;
import com.stripe.model.Charge;
import com.stripe.model.LineItem;
import com.stripe.model.LineItemCollection;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.model.checkout.Session;
import com.stripe.param.RefundListParams;
import com.stripe.param.checkout.SessionRetrieveParams;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class DraftCheckoutFulfillmentService {

    private static final String AVAILABLE_ENTITLEMENT_CONFLICT = "OTHER_ENTITLEMENT_AVAILABLE";
    private static final String AVAILABLE_ENTITLEMENT_INDEX = "ux_entitlement_user_unconsumed";

    private final DraftCheckoutService checkoutService;
    private final DraftPublicationService publicationService;
    private final CheckoutAttemptRepository attemptRepository;
    private final OrderRepository orderRepository;
    private final DraftRepository draftRepository;
    private final InvitationRepository invitationRepository;
    private final EntitlementRepository entitlementRepository;
    private final EntitlementService entitlementService;
    private final UserRepository userRepository;
    private final PlatformTransactionManager transactionManager;

    @PersistenceContext
    private EntityManager entityManager;

    private record Delivery(Integer userId, UUID attemptId, UUID orderId) {
    }

    public void fulfill(String stripeSessionId, String eventAttemptId) {
        if (eventAttemptId == null || eventAttemptId.isBlank()) {
            throw unconfirmed("El evento no identifica el intento de Checkout.");
        }
        processPurchase(stripeSessionId, eventAttemptId, false);
    }

    public void reconcile(String stripeSessionId) {
        processPurchase(stripeSessionId, null, true);
    }

    private void processPurchase(String stripeSessionId, String eventAttemptId, boolean adminRetry) {
        Session session = retrieveCompletedSession(stripeSessionId);
        UUID attemptId = identifyAttempt(session, eventAttemptId);
        String refundIssue = pendingRefundIssue(session);

        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        // Commit the purchase before any publication writes.
        Delivery delivery = transactions.execute(tx -> registerPurchase(attemptId, session, adminRetry, refundIssue));
        if (delivery == null) return;

        try {
            transactions.executeWithoutResult(tx -> deliver(delivery));
        } catch (RuntimeException ex) {
            // The legacy grant path may insert an available right between our check and insert.
            if (!isAvailableEntitlementConflict(ex)) throw ex;
            transactions.executeWithoutResult(tx -> {
                lockUser(delivery.userId());
                OrderModel order = lockOrder(delivery.orderId());
                if (order.getFulfillmentStatus() == FulfillmentStatus.PENDING) {
                    requireReview(order, AVAILABLE_ENTITLEMENT_CONFLICT);
                }
            });
        }
    }

    Session retrieveCompletedSession(String stripeSessionId) {
        if (stripeSessionId == null || stripeSessionId.isBlank()) {
            throw new DraftPublicationException(HttpStatus.BAD_REQUEST, "CHECKOUT_SESSION_INVALID",
                    "El evento de Stripe no identifica una sesión de Checkout.");
        }
        SessionRetrieveParams parameters = SessionRetrieveParams.builder()
                .addExpand("line_items")
                .addExpand("payment_intent.latest_charge")
                .build();
        try {
            var options = checkoutService.stripeOptions();
            Session session = Session.retrieve(stripeSessionId, parameters, options);
            if (!stripeSessionId.equals(session.getId())
                    || !Boolean.valueOf(checkoutService.stripeEnvironment() == EnvironmentEnum.LIVE).equals(session.getLivemode())
                    || !"payment".equals(session.getMode()) || !"complete".equals(session.getStatus())
                    || !("paid".equals(session.getPaymentStatus()) || "no_payment_required".equals(session.getPaymentStatus()))) {
                throw unconfirmed("Stripe no confirmó una compra completada en el entorno configurado.");
            }
            if (session.getLineItems() != null && Boolean.TRUE.equals(session.getLineItems().getHasMore())) {
                session.setLineItems(session.listLineItems(Map.of("limit", 100), options));
            }
            return session;
        } catch (StripeException ex) {
            log.warn("Stripe purchase verification failed for session {} (status={}, code={})",
                    stripeSessionId, ex.getStatusCode(), ex.getCode());
            throw unconfirmed("No se pudo verificar la compra con Stripe.");
        }
    }

    UUID identifyAttempt(Session session, String eventAttemptId) {
        Map<String, String> metadata = session.getMetadata();
        String stripeAttemptId = metadata == null ? null : metadata.get(DRAFT_CHECKOUT_ATTEMPT_KEY);
        if (stripeAttemptId == null || !stripeAttemptId.equals(session.getClientReferenceId())
                || (eventAttemptId != null && !eventAttemptId.equals(stripeAttemptId))) {
            throw unconfirmed("No se pudo asociar la sesión de Stripe a su intento.");
        }
        try {
            return UUID.fromString(stripeAttemptId);
        } catch (IllegalArgumentException ex) {
            throw unconfirmed("La sesión de Stripe contiene un intento inválido.");
        }
    }

    private Delivery registerPurchase(UUID attemptId, Session session, boolean adminRetry, String refundIssue) {
        CheckoutAttemptModel attempt = attemptRepository.findById(attemptId)
                .orElseThrow(() -> unconfirmed("No se encontró el intento asociado a la compra."));
        UserModel user = lockUser(attempt.getUser().getUserId());
        entityManager.refresh(attempt, LockModeType.PESSIMISTIC_WRITE);
        checkoutService.requireStripeEnvironment(attempt);

        OrderModel order = orderRepository.findByStripeSessionId(session.getId()).orElse(null);
        if (order != null) {
            entityManager.refresh(order, LockModeType.PESSIMISTIC_WRITE);
            if (!user.getSupabaseId().equals(order.getSupabaseId())
                    || (order.getCheckoutAttempt() != null && !attemptId.equals(order.getCheckoutAttempt().getId()))) {
                log.warn("Stripe order {} has a conflicting owner or attempt for session {}", order.getId(), session.getId());
                throw unconfirmed("La compra ya está asociada a otro usuario o intento.");
            }
            if (order.getFulfillmentStatus() == FulfillmentStatus.FULFILLED
                    || order.getFulfillmentStatus() == FulfillmentStatus.RESOLVED) {
                return null;
            }
            if (order.getFulfillmentStatus() == FulfillmentStatus.REQUIRES_REVIEW && !adminRetry) {
                if (order.getStripeLineItemsSnapshot() == null) order.setStripeLineItemsSnapshot(lineItemsSnapshot(session));
                return null;
            }
        }

        PaymentKind kind = paymentKind(attempt, session);
        boolean sameDraft = attempt.getDraftId().toString().equals(session.getMetadata().get("draftId"))
                && Long.toString(attempt.getDraftVersion()).equals(session.getMetadata().get("draftVersion"));
        String reason = sameDraft ? verificationIssue(attempt, session, kind) : "CHECKOUT_DRAFT_MISMATCH";
        boolean matchesRequest = reason == null;
        if (matchesRequest && kind == PaymentKind.MONETARY) {
            reason = chargeIssue(session, session.getPaymentIntentObject());
            if (reason == null) reason = refundIssue;
        }
        boolean pending = attempt.getStatus() == Status.CREATING || attempt.getStatus() == Status.OPEN
                || attempt.getStatus() == Status.PAID_PENDING;

        // A signed event can arrive before creation stored the session id.
        if (attempt.getStripeSessionId() == null && pending && matchesRequest) {
            attempt.setStripeSessionId(session.getId());
            if (session.getExpiresAt() != null) attempt.setExpiresAt(Instant.ofEpochSecond(session.getExpiresAt()));
        }
        if (session.getId().equals(attempt.getStripeSessionId())) {
            if (pending) attempt.setStatus(Status.PAID_PENDING);
            else reason = "CHECKOUT_NOT_PENDING";
        } else if (attempt.getStripeSessionId() != null) {
            reason = "ADDITIONAL_STRIPE_SESSION";
        } else if (reason == null) {
            reason = "CHECKOUT_NOT_PENDING";
        }

        if (order == null) {
            order = new OrderModel();
            order.setSupabaseId(user.getSupabaseId());
            order.setStripeSessionId(session.getId());
            order.setStripePaymentIntentId(session.getPaymentIntent());
            // The attempt's price is the expected price. The session retains the actual line items for review.
            order.setStripePriceId(attempt.getStripePriceId());
            order.setAmountTotal(session.getAmountTotal());
            order.setCurrency(session.getCurrency());
            order.setStatus(session.getPaymentStatus());
            order.setPaymentKind(kind);
        } else if (!samePurchase(order, attempt, session)) {
            if (reason == null) reason = "ORDER_PAYMENT_MISMATCH";
        } else {
            order.setPaymentKind(kind);
        }
        order.setCheckoutAttempt(attempt);
        order.setStripeLineItemsSnapshot(lineItemsSnapshot(session));
        if (reason == null) {
            order.setFulfillmentStatus(FulfillmentStatus.PENDING);
            order.setFulfillmentReason(null);
        } else {
            requireReview(order, reason);
        }
        orderRepository.saveAndFlush(order);
        return reason == null ? new Delivery(user.getUserId(), attemptId, order.getId()) : null;
    }

    PaymentKind paymentKind(CheckoutAttemptModel attempt, Session session) {
        Long total = session.getAmountTotal();
        if (total != null && total > 0 && "paid".equals(session.getPaymentStatus())) return PaymentKind.MONETARY;
        Long subtotal = session.getAmountSubtotal();
        if (Long.valueOf(0).equals(total) && session.getPaymentIntent() == null
                && subtotal != null && subtotal > 0 && session.getTotalDetails() != null
                && subtotal.equals(session.getTotalDetails().getAmountDiscount())
                && attempt.getRequestParameters().path("discounts").size() == 1 && matchingDiscount(attempt, session)) {
            return PaymentKind.NO_COST_DISCOUNT;
        }
        return null;
    }

    private String verificationIssue(CheckoutAttemptModel attempt, Session session, PaymentKind kind) {
        if (!attempt.getCurrency().equalsIgnoreCase(session.getCurrency())) return "CHECKOUT_CURRENCY_MISMATCH";
        if (!List.of("card").equals(session.getPaymentMethodTypes())) return "CHECKOUT_PAYMENT_METHOD_MISMATCH";
        LineItemCollection lines = session.getLineItems();
        if (lines == null || !Boolean.FALSE.equals(lines.getHasMore()) || lines.getData() == null
                || lines.getData().size() != 1) {
            return "CHECKOUT_LINE_ITEMS_MISMATCH";
        }
        LineItem line = lines.getData().getFirst();
        if (line.getPrice() == null || !attempt.getStripePriceId().equals(line.getPrice().getId())
                || !Long.valueOf(1).equals(line.getQuantity())
                || !attempt.getCurrency().equalsIgnoreCase(line.getCurrency())
                || !Objects.equals(session.getAmountSubtotal(), line.getAmountSubtotal())
                || !Objects.equals(session.getAmountTotal(), line.getAmountTotal())) {
            return "CHECKOUT_LINE_ITEMS_MISMATCH";
        }
        if (!matchingDiscount(attempt, session)) return "CHECKOUT_DISCOUNT_MISMATCH";
        if (kind == null) return "CHECKOUT_PAYMENT_MISMATCH";
        if (kind == PaymentKind.MONETARY) {
            PaymentIntent payment = session.getPaymentIntentObject();
            if (payment == null || !session.getLivemode().equals(payment.getLivemode()) || !"succeeded".equals(payment.getStatus())
                    || !attempt.getCurrency().equalsIgnoreCase(payment.getCurrency())
                    || !session.getAmountTotal().equals(payment.getAmountReceived())) {
                return "CHECKOUT_PAYMENT_MISMATCH";
            }
        }
        return null;
    }

    private String chargeIssue(Session session, PaymentIntent payment) {
        Charge charge = payment.getLatestChargeObject();
        if (charge == null || !payment.getId().equals(charge.getPaymentIntent())
                || !session.getLivemode().equals(charge.getLivemode())
                || !Boolean.TRUE.equals(charge.getCaptured())
                || !session.getAmountTotal().equals(charge.getAmountCaptured())
                || !session.getCurrency().equalsIgnoreCase(charge.getCurrency())
                || charge.getDisputed() == null || charge.getAmountRefunded() == null || charge.getRefunded() == null) {
            return "CHECKOUT_CHARGE_UNCONFIRMED";
        }
        if (charge.getDisputed()) return "CHECKOUT_CHARGE_DISPUTED";
        if (charge.getRefunded() || charge.getAmountRefunded() > 0) return "CHECKOUT_CHARGE_REFUNDED";
        return null;
    }

    private String pendingRefundIssue(Session session) {
        PaymentIntent payment = session.getPaymentIntentObject();
        if (payment == null || payment.getId() == null || session.getAmountTotal() == null
                || session.getCurrency() == null || chargeIssue(session, payment) != null) return null;
        try {
            var request = RefundListParams.builder().setPaymentIntent(payment.getId()).setLimit(100L).build();
            for (Refund refund : Refund.list(request, checkoutService.stripeOptions()).autoPagingIterable()) {
                String status = refund.getStatus();
                if ("succeeded".equals(status)) return "CHECKOUT_CHARGE_REFUNDED";
                if (!"failed".equals(status) && !"canceled".equals(status)) return "CHECKOUT_REFUND_PENDING";
            }
            return null;
        } catch (StripeException ex) {
            log.warn("Stripe refund verification failed for session {} (status={}, code={})",
                    session.getId(), ex.getStatusCode(), ex.getCode());
            throw unconfirmed("No se pudieron verificar los reembolsos de la compra.");
        }
    }

    private JsonNode lineItemsSnapshot(Session session) {
        LineItemCollection lines = session.getLineItems();
        if (lines == null || lines.getData() == null) return null;
        ObjectNode snapshot = JsonNodeFactory.instance.objectNode();
        snapshot.put("complete", Boolean.FALSE.equals(lines.getHasMore()));
        ArrayNode items = snapshot.putArray("items");
        for (LineItem line : lines.getData()) {
            items.addObject()
                    .put("priceId", line.getPrice() == null ? null : line.getPrice().getId())
                    .put("quantity", line.getQuantity())
                    .put("amountTotal", line.getAmountTotal())
                    .put("currency", line.getCurrency());
        }
        return snapshot;
    }

    private boolean matchingDiscount(CheckoutAttemptModel attempt, Session session) {
        JsonNode expected = attempt.getRequestParameters().path("discounts");
        List<Session.Discount> applied = session.getDiscounts();
        if (expected.isMissingNode()) return applied == null || applied.isEmpty();
        if (!expected.isArray() || expected.size() != 1 || applied == null || applied.size() != 1) return false;
        JsonNode discount = expected.get(0);
        Session.Discount actual = applied.getFirst();
        if (discount.hasNonNull("promotion_code")) {
            return discount.get("promotion_code").asText().equals(actual.getPromotionCode());
        }
        return discount.hasNonNull("coupon") && actual.getPromotionCode() == null
                && discount.get("coupon").asText().equals(actual.getCoupon());
    }

    private boolean samePurchase(OrderModel order, CheckoutAttemptModel attempt, Session session) {
        return attempt.getStripePriceId().equals(order.getStripePriceId())
                && Objects.equals(order.getAmountTotal(), session.getAmountTotal())
                && order.getCurrency() != null && order.getCurrency().equalsIgnoreCase(session.getCurrency())
                && session.getPaymentStatus().equalsIgnoreCase(order.getStatus())
                && Objects.equals(order.getStripePaymentIntentId(), session.getPaymentIntent());
    }

    private void deliver(Delivery delivery) {
        UserModel user = lockUser(delivery.userId());
        CheckoutAttemptModel attempt = attemptRepository.findByIdAndUser_UserId(delivery.attemptId(), delivery.userId())
                .orElseThrow(() -> unconfirmed("No se encontró el intento que se debe entregar."));
        entityManager.refresh(attempt, LockModeType.PESSIMISTIC_WRITE);
        OrderModel order = lockOrder(delivery.orderId());
        if (order.getFulfillmentStatus() != FulfillmentStatus.PENDING) return;
        if (!user.getSupabaseId().equals(order.getSupabaseId())
                || !order.getStripeSessionId().equals(attempt.getStripeSessionId()) || order.getPaymentKind() == null
                || order.getCheckoutAttempt() == null || !attempt.getId().equals(order.getCheckoutAttempt().getId())) {
            requireReview(order, "ORDER_ATTEMPT_MISMATCH");
            return;
        }

        EntitlementModel entitlement = entitlementRepository.findByOrder_Id(order.getId()).orElse(null);
        if (entitlement != null) {
            entityManager.refresh(entitlement, LockModeType.PESSIMISTIC_WRITE);
            if (!matchesSnapshot(entitlement, attempt, user)) {
                requireReview(order, "ORDER_ENTITLEMENT_MISMATCH");
                return;
            }
        }

        InvitationModel previous = invitationRepository.findPublication(user.getUserId(), attempt.getDraftId()).orElse(null);
        if (previous != null) {
            if (entitlement != null && entitlement.getConsumedAt() != null && entitlement.getInvitation() != null
                    && previous.getInvitationUuid().equals(entitlement.getInvitation().getInvitationUuid())
                    && Objects.equals(previous.getSourceDraftVersion(), attempt.getDraftVersion())
                    && previous.getSelectedPlan() != null && attempt.getPlan().getId().equals(previous.getSelectedPlan().getId())
                    && Boolean.FALSE.equals(previous.getIsDemo())) {
                markFulfilled(order, attempt);
            } else {
                requireReview(order, "DRAFT_ALREADY_PUBLISHED");
            }
            return;
        }
        if (attempt.getStatus() != Status.PAID_PENDING) {
            requireReview(order, "CHECKOUT_NOT_PENDING");
            return;
        }

        DraftModel draft = draftRepository.findByIdAndUser_UserId(attempt.getDraftId(), user.getUserId()).orElse(null);
        if (draft == null || !Objects.equals(draft.getVersion(), attempt.getDraftVersion())
                || !draft.getPlan().getId().equals(attempt.getPlan().getId())) {
            requireReview(order, "DRAFT_CHANGED");
            return;
        }
        Resolved resolved;
        try {
            resolved = publicationService.prepareDelivery(draft, user, attempt);
            if (entitlement != null) publicationService.validateEntitlement(entitlement, draft);
        } catch (DraftPublicationException ex) {
            requireReview(order, ex.getReason());
            return;
        }

        Long exactEntitlementId = entitlement == null ? null : entitlement.getId();
        boolean otherEntitlement = entitlementRepository.findAvailableForUpdate(user.getSupabaseId(), Pageable.unpaged())
                .stream().anyMatch(available -> !available.getId().equals(exactEntitlementId));
        if (otherEntitlement) {
            requireReview(order, AVAILABLE_ENTITLEMENT_CONFLICT);
            return;
        }
        if (entitlement == null) {
            var snapshot = new EntitlementSnapshot(attempt.getPlan(), attempt.getPlanCodeSnapshot(),
                    attempt.getPlanNameSnapshot(), attempt.getMaxPeople(), attempt.getDurationDays());
            entitlement = entitlementService.grantFromCheckout(order, user, snapshot);
        }
        publicationService.persistPublication(draft, user, entitlement, LocalDateTime.now(), resolved);
        markFulfilled(order, attempt);
    }

    private boolean matchesSnapshot(EntitlementModel entitlement, CheckoutAttemptModel attempt, UserModel user) {
        return user.getUserId().equals(entitlement.getUser().getUserId())
                && entitlement.getPlan() != null && attempt.getPlan().getId().equals(entitlement.getPlan().getId())
                && attempt.getPlanCodeSnapshot().equals(entitlement.getPlanCodeSnapshot())
                && attempt.getPlanNameSnapshot().equals(entitlement.getPlanNameSnapshot())
                && Objects.equals(attempt.getMaxPeople(), entitlement.getMaxPeople())
                && Objects.equals(attempt.getDurationDays(), entitlement.getDurationDays());
    }

    private UserModel lockUser(Integer userId) {
        return userRepository.findForPublication(userId)
                .orElseThrow(() -> unconfirmed("No se encontró el usuario asociado a la compra."));
    }

    private OrderModel lockOrder(UUID orderId) {
        OrderModel order = orderRepository.findById(orderId)
                .orElseThrow(() -> unconfirmed("No se encontró la orden asociada a la compra."));
        entityManager.refresh(order, LockModeType.PESSIMISTIC_WRITE);
        return order;
    }

    private void markFulfilled(OrderModel order, CheckoutAttemptModel attempt) {
        order.setFulfillmentStatus(FulfillmentStatus.FULFILLED);
        order.setFulfillmentReason(null);
        attempt.setStatus(Status.FULFILLED);
    }

    private void requireReview(OrderModel order, String reason) {
        order.setFulfillmentStatus(FulfillmentStatus.REQUIRES_REVIEW);
        order.setFulfillmentReason(reason);
        log.warn("Draft Checkout session {} requires review ({})", order.getStripeSessionId(), reason);
    }

    private boolean isAvailableEntitlementConflict(RuntimeException ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && AVAILABLE_ENTITLEMENT_INDEX.equals(violation.getConstraintName())) return true;
        }
        return false;
    }

    private DraftPublicationException unconfirmed(String message) {
        return new DraftPublicationException(HttpStatus.BAD_GATEWAY, "CHECKOUT_FULFILLMENT_UNCONFIRMED", message);
    }
}
