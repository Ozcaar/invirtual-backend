package com.ozcaar.invirtual.draft.service;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ozcaar.invirtual.common.exception.global.GlobalBadRequestException;
import com.ozcaar.invirtual.template.configuration.TemplateConfigurationRegistry;
import com.ozcaar.invirtual.draft.exception.DraftPublicationException;
import com.ozcaar.invirtual.draft.model.DraftModel;
import com.ozcaar.invirtual.template.model.TemplateModel;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PublicationConfigurationService {

    private final TemplateConfigurationRegistry registry;

    record Resolved(int schemaVersion, JsonNode configuration, ObjectNode templateSnapshot,
            Optional<List<String>> availableSections) {
    }

    Resolved resolve(DraftModel draft, boolean verifiedDelivery) {
        TemplateModel template = draft.getTemplate();
        if (!registry.supports(template, draft.getInvitationType())
                && !(verifiedDelivery && registry.canKeepHistoricalSelection(template))) {
            throw unsupportedTemplate();
        }
        var supported = registry.supportedSections(template);
        var available = supported.map(PublicationCapabilities::available);
        JsonNode initial = template.getInitialConfiguration();
        JsonNode configuration;
        try {
            configuration = registry.resolve(draft.getInvitationType(), template, draft.getSchemaVersion(),
                    draft.getConfiguration(), available.map(Set::copyOf).orElseGet(Set::of), verifiedDelivery);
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
        supported.ifPresent(sections -> PublicationCapabilities.writeSections(snapshot, "supportedSections", sections));
        return new Resolved(draft.getSchemaVersion(), configuration, snapshot, available);
    }

    private DraftPublicationException invalid(String message) {
        return new DraftPublicationException(HttpStatus.BAD_REQUEST, "INVALID_CONFIGURATION", message);
    }

    private DraftPublicationException unsupportedTemplate() {
        return new DraftPublicationException(HttpStatus.BAD_REQUEST, "TEMPLATE_SCHEMA_UNSUPPORTED",
                "La revisión, el esquema o los valores iniciales de la plantilla no son compatibles con la publicación.");
    }
}
