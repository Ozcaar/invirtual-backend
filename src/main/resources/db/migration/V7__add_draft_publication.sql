-- Legacy invitations retain NULL publication metadata; no historical data is invented.
ALTER TABLE invitation
    ADD COLUMN source_draft_uuid uuid,
    ADD COLUMN source_draft_version bigint,
    ADD COLUMN selected_plan_id uuid REFERENCES plan(id),
    ADD COLUMN template_id uuid REFERENCES template(id),
    ADD COLUMN template_snapshot jsonb,
    ADD COLUMN configuration jsonb,
    ADD COLUMN schema_version integer,
    ADD COLUMN capabilities_snapshot jsonb,
    ADD CONSTRAINT uq_invitation_source_draft UNIQUE (source_draft_uuid),
    ADD CONSTRAINT ck_invitation_template_snapshot CHECK (jsonb_typeof(template_snapshot) = 'object'),
    ADD CONSTRAINT ck_invitation_configuration CHECK (jsonb_typeof(configuration) = 'object'),
    ADD CONSTRAINT ck_invitation_capabilities_snapshot CHECK (jsonb_typeof(capabilities_snapshot) = 'object'),
    ADD CONSTRAINT ck_invitation_publication_complete CHECK (
        source_draft_uuid IS NULL OR (
            source_draft_version IS NOT NULL AND source_draft_version >= 0
            AND selected_plan_id IS NOT NULL AND template_id IS NOT NULL
            AND template_snapshot IS NOT NULL AND configuration IS NOT NULL
            AND schema_version IS NOT NULL AND schema_version > 0
            AND capabilities_snapshot IS NOT NULL
            AND max_people > 0 AND limit_date > creation_date
        )
    );
