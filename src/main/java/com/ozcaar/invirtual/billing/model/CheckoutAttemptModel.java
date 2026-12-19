package com.ozcaar.invirtual.billing.model;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import com.fasterxml.jackson.databind.JsonNode;
import com.ozcaar.invirtual.plan.enums.EnvironmentEnum;
import com.ozcaar.invirtual.plan.model.PlanModel;
import com.ozcaar.invirtual.user.model.UserModel;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "checkout_attempt")
@Getter
@Setter
public class CheckoutAttemptModel {

    public enum Status {
        CREATING, OPEN, EXPIRED, CANCELLED, FAILED, PAID_PENDING, FULFILLED, RESOLVED
    }

    // Available before saving so the UUID can identify the original Stripe request.
    @Id
    @Setter(AccessLevel.NONE)
    private UUID id = UUID.randomUUID();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private UserModel user;

    @Column(name = "draft_id", nullable = false, updatable = false)
    private UUID draftId;

    @Column(name = "draft_version", nullable = false, updatable = false)
    private long draftVersion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false, updatable = false)
    private PlanModel plan;

    @Column(name = "plan_code_snapshot", nullable = false, updatable = false, length = 40)
    private String planCodeSnapshot;

    @Column(name = "plan_name_snapshot", nullable = false, updatable = false, length = 80)
    private String planNameSnapshot;

    @Column(name = "max_people", nullable = false, updatable = false)
    private int maxPeople;

    @Column(name = "duration_days", nullable = false, updatable = false)
    private int durationDays;

    @Column(name = "stripe_price_id", nullable = false, updatable = false, length = 120)
    private String stripePriceId;

    @Column(nullable = false, updatable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 10)
    private EnvironmentEnum environment;

    // The original Session.create parameters, including discounts and promotion settings.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "request_parameters", nullable = false, updatable = false, columnDefinition = "jsonb")
    private JsonNode requestParameters;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Status status = Status.CREATING;

    @Column(name = "stripe_session_id", unique = true, length = 120)
    private String stripeSessionId;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "abandoned_at")
    private Instant abandonedAt;

    @Column(name = "abandoned_by_user_id")
    private Integer abandonedByUserId;

    @Column(name = "abandonment_reason", length = 240)
    private String abandonmentReason;

    @Version
    @Column(nullable = false)
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
