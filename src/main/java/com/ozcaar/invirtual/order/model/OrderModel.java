package com.ozcaar.invirtual.order.model;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.fasterxml.jackson.databind.JsonNode;
import com.ozcaar.invirtual.billing.model.CheckoutAttemptModel;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "orders")
public class OrderModel {

    public enum PaymentKind {
        MONETARY, NO_COST_DISCOUNT
    }

    public enum FulfillmentStatus {
        PENDING, FULFILLED, REQUIRES_REVIEW, RESOLVED
    }

    public enum ResolutionCode {
        REFUNDED, NO_COST
    }

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @Column(name = "supabase_id", nullable = false, length = 80)
    private String supabaseId;

    @Column(name = "stripe_session_id", nullable = false, unique = true, length = 120)
    private String stripeSessionId;

    @Column(name = "stripe_payment_intent_id", length = 120)
    private String stripePaymentIntentId;

    @Column(name = "stripe_price_id", nullable = false, length = 120)
    private String stripePriceId;

    @Column(name = "amount_total")
    private Long amountTotal;

    @Column(name = "currency", length = 3)
    private String currency;

    @Column(name = "status", nullable = false, length = 30)
    private String status; // PAID, etc.

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "checkout_attempt_id")
    private CheckoutAttemptModel checkoutAttempt;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_kind", length = 30)
    private PaymentKind paymentKind;

    @Enumerated(EnumType.STRING)
    @Column(name = "fulfillment_status", length = 30)
    private FulfillmentStatus fulfillmentStatus;

    @Column(name = "fulfillment_reason", length = 80)
    private String fulfillmentReason;

    @Getter @Setter
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "stripe_line_items_snapshot", columnDefinition = "jsonb")
    private JsonNode stripeLineItemsSnapshot;

    @Getter @Setter
    @Enumerated(EnumType.STRING)
    @Column(name = "resolution_code", length = 30)
    private ResolutionCode resolutionCode;

    @Getter @Setter
    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Getter @Setter
    @Column(name = "resolved_by_user_id")
    private Integer resolvedByUserId;

    @Getter @Setter
    @Column(name = "stripe_refund_id", length = 120, unique = true)
    private String stripeRefundId;

    @CreationTimestamp
    private java.time.Instant createdAt;

    // Getters & setters

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getSupabaseId() {
        return supabaseId;
    }

    public void setSupabaseId(String supabaseId) {
        this.supabaseId = supabaseId;
    }

    public String getStripeSessionId() {
        return stripeSessionId;
    }

    public void setStripeSessionId(String stripeSessionId) {
        this.stripeSessionId = stripeSessionId;
    }

    public String getStripePaymentIntentId() {
        return stripePaymentIntentId;
    }

    public void setStripePaymentIntentId(String stripePaymentIntentId) {
        this.stripePaymentIntentId = stripePaymentIntentId;
    }

    public String getStripePriceId() {
        return stripePriceId;
    }

    public void setStripePriceId(String stripePriceId) {
        this.stripePriceId = stripePriceId;
    }

    public Long getAmountTotal() {
        return amountTotal;
    }

    public void setAmountTotal(Long amountTotal) {
        this.amountTotal = amountTotal;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public CheckoutAttemptModel getCheckoutAttempt() {
        return checkoutAttempt;
    }

    public void setCheckoutAttempt(CheckoutAttemptModel checkoutAttempt) {
        this.checkoutAttempt = checkoutAttempt;
    }

    public PaymentKind getPaymentKind() {
        return paymentKind;
    }

    public void setPaymentKind(PaymentKind paymentKind) {
        this.paymentKind = paymentKind;
    }

    public FulfillmentStatus getFulfillmentStatus() {
        return fulfillmentStatus;
    }

    public void setFulfillmentStatus(FulfillmentStatus fulfillmentStatus) {
        this.fulfillmentStatus = fulfillmentStatus;
    }

    public String getFulfillmentReason() {
        return fulfillmentReason;
    }

    public void setFulfillmentReason(String fulfillmentReason) {
        this.fulfillmentReason = fulfillmentReason;
    }

    public java.time.Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(java.time.Instant createdAt) {
        this.createdAt = createdAt;
    }
}
