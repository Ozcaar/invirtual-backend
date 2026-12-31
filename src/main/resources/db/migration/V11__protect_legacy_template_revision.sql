CREATE OR REPLACE FUNCTION protect_configuration_contract() RETURNS trigger LANGUAGE plpgsql AS $$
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
