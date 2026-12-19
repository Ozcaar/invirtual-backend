CREATE TABLE checkout_attempt (
    id uuid PRIMARY KEY,
    user_id integer NOT NULL REFERENCES app_user(user_id),
    -- The source draft may be deleted after publication.
    draft_id uuid NOT NULL,
    draft_version bigint NOT NULL CHECK (draft_version >= 0),
    plan_id uuid NOT NULL REFERENCES plan(id),
    plan_code_snapshot varchar(40) NOT NULL,
    plan_name_snapshot varchar(80) NOT NULL,
    max_people integer NOT NULL CHECK (max_people > 0),
    duration_days integer NOT NULL CHECK (duration_days > 0),
    stripe_price_id varchar(120) NOT NULL,
    currency varchar(3) NOT NULL,
    environment varchar(10) NOT NULL CHECK (environment IN ('TEST', 'LIVE')),
    request_parameters jsonb NOT NULL,
    status varchar(30) NOT NULL,
    stripe_session_id varchar(120),
    expires_at timestamp with time zone,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamp with time zone NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_checkout_attempt_stripe_session UNIQUE (stripe_session_id),
    CONSTRAINT ck_checkout_attempt_request_parameters CHECK (
        jsonb_typeof(request_parameters) = 'object' AND request_parameters <> '{}'::jsonb
    ),
    CONSTRAINT ck_checkout_attempt_status CHECK (
        status IN ('CREATING', 'OPEN', 'EXPIRED', 'CANCELLED', 'FAILED', 'PAID_PENDING', 'FULFILLED', 'RESOLVED')
    )
);

CREATE UNIQUE INDEX uq_checkout_attempt_pending_user ON checkout_attempt (user_id)
    WHERE status IN ('CREATING', 'OPEN', 'PAID_PENDING');

-- Legacy orders have no draft Checkout classification or fulfillment state.
ALTER TABLE orders
    ADD COLUMN checkout_attempt_id uuid REFERENCES checkout_attempt(id),
    ADD COLUMN payment_kind varchar(30),
    ADD COLUMN fulfillment_status varchar(30),
    ADD COLUMN fulfillment_reason varchar(80),
    ADD CONSTRAINT ck_order_payment_kind CHECK (
        payment_kind IS NULL OR (
            amount_total IS NOT NULL AND (
                (payment_kind = 'MONETARY' AND amount_total > 0)
                OR (payment_kind = 'NO_COST_DISCOUNT' AND amount_total = 0)
            )
        )
    ),
    ADD CONSTRAINT ck_order_fulfillment_status CHECK (
        fulfillment_status IN ('PENDING', 'FULFILLED', 'REQUIRES_REVIEW', 'RESOLVED')
    );

CREATE INDEX ix_order_checkout_attempt ON orders (checkout_attempt_id);
