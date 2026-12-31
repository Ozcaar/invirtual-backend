-- Existing foreign keys pin a draft and its pending Checkout to the same catalog rows.
ALTER TABLE invitation_type
    ADD COLUMN content_contract_code varchar(80),
    ADD COLUMN content_contract_version integer,
    ADD CONSTRAINT ck_content_contract CHECK (
        (content_contract_code IS NULL AND content_contract_version IS NULL) OR
        (content_contract_code IS NOT NULL AND btrim(content_contract_code) <> ''
         AND content_contract_version IS NOT NULL AND content_contract_version > 0));

ALTER TABLE template
    ADD COLUMN visual_contract_code varchar(80),
    ADD COLUMN visual_contract_version integer,
    ADD COLUMN visual_options jsonb,
    ADD CONSTRAINT ck_visual_contract CHECK (
        (visual_contract_code IS NULL AND visual_contract_version IS NULL AND visual_options IS NULL) OR
        (visual_contract_code IS NOT NULL AND btrim(visual_contract_code) <> ''
         AND visual_contract_version IS NOT NULL AND visual_contract_version > 0
         AND visual_options IS NOT NULL AND jsonb_typeof(visual_options) = 'object'));

-- One-time mapping using the V2 seed key and the exact previously supported revision.
UPDATE invitation_type SET content_contract_code = 'WEDDING', content_contract_version = 1
WHERE name = 'BODA';

UPDATE template SET visual_contract_code = 'ACCENT_SECTIONS', visual_contract_version = 1,
    visual_options = '{"allowedAccents":["burgundy","olive"]}'::jsonb
WHERE code = 'WEDDING_EDITORIAL' AND revision = 1 AND schema_version = 1;

-- A previous delivery may still need reconciliation. Never guess its content family.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM draft d
        JOIN template t ON t.id = d.template_id
        LEFT JOIN invitation_type i ON i.invitation_type_id = d.invitation_type_id
        WHERE d.schema_version = 2 AND t.visual_contract_code = 'ACCENT_SECTIONS'
          AND d.invitation_type_id IS NOT NULL AND i.content_contract_code IS NULL
    ) THEN
        RAISE EXCEPTION 'Revisar la asociación de contenido de los borradores v2 existentes antes de aplicar V10';
    END IF;
END $$;

-- Incompatible changes require a new identity. Activation and ordering remain editable.
CREATE FUNCTION protect_configuration_contract() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_TABLE_NAME = 'template' THEN
        IF (OLD.visual_contract_code IS NOT NULL OR
            (OLD.code = 'OSC15_TEMP_VALIDATION_20261119' AND OLD.revision = 1 AND OLD.schema_version = 1)) AND
            (NEW.visual_contract_code, NEW.visual_contract_version, NEW.visual_options,
             NEW.initial_configuration, NEW.code, NEW.revision, NEW.schema_version)
            IS DISTINCT FROM
            (OLD.visual_contract_code, OLD.visual_contract_version, OLD.visual_options,
             OLD.initial_configuration, OLD.code, OLD.revision, OLD.schema_version) THEN
            RAISE EXCEPTION 'El contrato visual requiere una nueva revisión';
        END IF;
    ELSIF OLD.content_contract_code IS NOT NULL AND
        (NEW.content_contract_code, NEW.content_contract_version) IS DISTINCT FROM
        (OLD.content_contract_code, OLD.content_contract_version) THEN
        RAISE EXCEPTION 'La asociación de contenido ya está definida';
    END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER protect_visual_contract BEFORE UPDATE ON template
    FOR EACH ROW EXECUTE FUNCTION protect_configuration_contract();
CREATE TRIGGER protect_content_contract BEFORE UPDATE ON invitation_type
    FOR EACH ROW EXECUTE FUNCTION protect_configuration_contract();
