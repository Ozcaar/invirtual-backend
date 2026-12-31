package com.ozcaar.invirtual.draft.service;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ozcaar.invirtual.common.exception.global.GlobalBadRequestException;
import com.ozcaar.invirtual.draft.configuration.TemplateConfigurationRegistry;
import com.ozcaar.invirtual.draft.exception.DraftPublicationException;
import com.ozcaar.invirtual.draft.model.DraftModel;
import com.ozcaar.invirtual.template.model.TemplateModel;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PublicationConfigurationService {

    private final TemplateConfigurationRegistry registry;

    record Resolved(int schemaVersion, JsonNode configuration, ObjectNode templateSnapshot) {
    }

    Resolved resolve(DraftModel draft) {
        TemplateModel template = draft.getTemplate();
        var resolver = registry.find(template).orElseThrow(this::unsupportedTemplate);
        JsonNode initial = template.getInitialConfiguration();
        if (initial == null || !initial.isObject()) throw unsupportedTemplate();
        if (!Integer.valueOf(resolver.configurationVersion()).equals(draft.getSchemaVersion())) {
            throw invalid("La versión de configuración no es compatible con la revisión seleccionada.");
        }

        JsonNode configuration;
        try {
            configuration = resolver.resolve(draft.getConfiguration(), initial);
        } catch (GlobalBadRequestException ex) {
            throw invalid(ex.getMessage());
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

    private DraftPublicationException invalid(String message) {
        return new DraftPublicationException(HttpStatus.BAD_REQUEST, "INVALID_CONFIGURATION", message);
    }

    private DraftPublicationException unsupportedTemplate() {
        return new DraftPublicationException(HttpStatus.BAD_REQUEST, "TEMPLATE_SCHEMA_UNSUPPORTED",
                "La revisión, el esquema o los valores iniciales de la plantilla no son compatibles con la publicación.");
    }
}
