package com.ozcaar.invirtual.draft.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ozcaar.invirtual.common.exception.global.GlobalBadRequestException;
import com.ozcaar.invirtual.draft.dto.configuration.EventConfigurationV2;
import com.ozcaar.invirtual.draft.exception.DraftPublicationException;
import com.ozcaar.invirtual.draft.model.DraftModel;
import com.ozcaar.invirtual.template.model.TemplateModel;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PublicationConfigurationService {

    private static final String WEDDING_EDITORIAL = "WEDDING_EDITORIAL";
    private static final String LEGACY_VALIDATION = "OSC15_TEMP_VALIDATION_20261119";

    private final EventConfigurationService configurations;

    record Resolved(int schemaVersion, JsonNode configuration, ObjectNode templateSnapshot) {
    }

    Resolved resolve(DraftModel draft) {
        TemplateModel template = draft.getTemplate();
        JsonNode initial = template.getInitialConfiguration();
        if (template.getRevision() != 1 || template.getSchemaVersion() != 1 || initial == null || !initial.isObject()) {
            throw unsupportedTemplate();
        }

        JsonNode configuration;
        if (LEGACY_VALIDATION.equals(template.getCode())) {
            configuration = resolveLegacy(draft);
        } else if (WEDDING_EDITORIAL.equals(template.getCode())) {
            if (!Integer.valueOf(2).equals(draft.getSchemaVersion())) {
                throw invalid("Wedding Editorial revisión 1 requiere configuración de evento v2.");
            }
            configuration = resolveWeddingEditorialR1(draft.getConfiguration(), initial);
        } else {
            throw unsupportedTemplate();
        }

        ObjectNode snapshot = JsonNodeFactory.instance.objectNode();
        snapshot.put("id", template.getId().toString());
        snapshot.put("code", template.getCode());
        snapshot.put("revision", template.getRevision());
        snapshot.put("name", template.getName());
        snapshot.put("schemaVersion", template.getSchemaVersion());
        snapshot.set("initialConfiguration", initial);
        return new Resolved(draft.getSchemaVersion(), configuration, snapshot);
    }

    private JsonNode resolveLegacy(DraftModel draft) {
        JsonNode configuration = draft.getConfiguration();
        if (!Integer.valueOf(1).equals(draft.getSchemaVersion()) || configuration == null
                || !configuration.isObject() || !configuration.isEmpty()) {
            throw invalid("La revisión histórica solo admite schemaVersion 1 y configuration igual a {}.");
        }
        return configuration.deepCopy();
    }

    // Keep these rules stable for retries. Incompatible design changes require a new revision.
    private ObjectNode resolveWeddingEditorialR1(JsonNode configuration, JsonNode initial) {
        EventConfigurationV2 defaults = weddingDefaults(initial);
        EventConfigurationV2 data;
        try {
            data = configurations.validateV2(configuration);
        } catch (GlobalBadRequestException ex) {
            throw invalid(ex.getMessage());
        }

        String accent = data.appearance() == null ? null : data.appearance().accent();
        Boolean countdown = data.sections() == null ? null : data.sections().countdown();
        Boolean location = data.sections() == null ? null : data.sections().location();
        if (accent == null) accent = defaults.appearance().accent();
        if (countdown == null) countdown = defaults.sections().countdown();
        if (location == null) location = defaults.sections().location();

        EventConfigurationV2.Event event = data.event();
        if (event == null || event.startsAt() == null) throw invalid("Falta event.startsAt.");
        if (event.timeZone() == null) throw invalid("Falta event.timeZone.");
        if (event.city() == null) throw invalid("Falta event.city.");
        if (data.wedding() == null || data.wedding().couple() == null || data.wedding().couple().size() != 2) {
            throw invalid("wedding.couple debe contener exactamente dos nombres.");
        }
        if (location) {
            if (event.venue() == null || event.venue().name() == null) throw invalid("Falta event.venue.name.");
            if (event.venue().address() == null) throw invalid("Falta event.venue.address.");
        }

        // Private snapshot. A public projection must omit event.venue when location is disabled.
        ObjectNode resolved = configuration.deepCopy();
        resolved.putObject("appearance").put("accent", accent);
        resolved.putObject("sections").put("countdown", countdown).put("location", location);
        return resolved;
    }

    private EventConfigurationV2 weddingDefaults(JsonNode initial) {
        EventConfigurationV2 defaults;
        try {
            defaults = configurations.validateV2(initial);
        } catch (GlobalBadRequestException ex) {
            throw unsupportedTemplate();
        }
        if (defaults.event() != null || defaults.wedding() != null
                || defaults.appearance() == null || defaults.appearance().accent() == null
                || defaults.sections() == null || defaults.sections().countdown() == null
                || defaults.sections().location() == null) {
            throw unsupportedTemplate();
        }
        return defaults;
    }

    private DraftPublicationException invalid(String message) {
        return new DraftPublicationException(HttpStatus.BAD_REQUEST, "INVALID_CONFIGURATION", message);
    }

    private DraftPublicationException unsupportedTemplate() {
        return new DraftPublicationException(HttpStatus.BAD_REQUEST, "TEMPLATE_SCHEMA_UNSUPPORTED",
                "La revisión, el esquema o los valores iniciales de la plantilla no son compatibles con la publicación.");
    }
}
