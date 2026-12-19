ALTER TABLE orders
    ADD COLUMN stripe_line_items_snapshot jsonb,
    ADD COLUMN resolution_code varchar(30),
    ADD COLUMN resolved_at timestamp with time zone,
    ADD COLUMN resolved_by_user_id integer REFERENCES app_user(user_id),
    ADD COLUMN stripe_refund_id varchar(120) UNIQUE,
    ADD CONSTRAINT ck_order_stripe_line_items_snapshot CHECK (
        jsonb_typeof(stripe_line_items_snapshot) = 'object'
    ),
    ADD CONSTRAINT ck_order_resolution_audit CHECK (
        (resolved_at IS NULL AND resolved_by_user_id IS NULL AND resolution_code IS NULL AND stripe_refund_id IS NULL)
        OR (resolved_at IS NOT NULL AND resolved_by_user_id IS NOT NULL AND resolution_code IS NOT NULL
            AND fulfillment_status IS NOT DISTINCT FROM 'RESOLVED'
            AND ((resolution_code = 'REFUNDED' AND stripe_refund_id IS NOT NULL)
                OR (resolution_code = 'NO_COST' AND stripe_refund_id IS NULL)))
    );

ALTER TABLE checkout_attempt
    ADD COLUMN abandoned_at timestamp with time zone,
    ADD COLUMN abandoned_by_user_id integer REFERENCES app_user(user_id),
    ADD COLUMN abandonment_reason varchar(240),
    ADD CONSTRAINT ck_checkout_attempt_abandonment_audit CHECK (
        (abandoned_at IS NULL AND abandoned_by_user_id IS NULL AND abandonment_reason IS NULL)
        OR (abandoned_at IS NOT NULL AND abandoned_by_user_id IS NOT NULL
            AND abandonment_reason IS NOT NULL AND length(trim(abandonment_reason)) > 0
            AND status = 'RESOLVED' AND stripe_session_id IS NULL)
    );
