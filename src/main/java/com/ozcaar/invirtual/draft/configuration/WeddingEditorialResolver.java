package com.ozcaar.invirtual.draft.configuration;

import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ozcaar.invirtual.common.exception.global.GlobalBadRequestException;
import com.ozcaar.invirtual.draft.dto.configuration.EventConfigurationV2;
import com.ozcaar.invirtual.draft.dto.configuration.WeddingEditorialConfigurationV2;
import com.ozcaar.invirtual.draft.exception.DraftPublicationException;
import com.ozcaar.invirtual.draft.service.EventConfigurationService;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class WeddingEditorialResolver implements TemplateConfigurationResolver {

    private static final Set<String> ACCENTS = Set.of("burgundy", "olive");

    private final EventConfigurationService configurations;
    private final WeddingContentValidator content;

    @Override
    public TemplateKey key() {
        return new TemplateKey("WEDDING_EDITORIAL", 1, 1);
    }

    @Override
    public int configurationVersion() {
        return 2;
    }

    @Override
    public Class<WeddingEditorialConfigurationV2> configurationType() {
        return WeddingEditorialConfigurationV2.class;
    }

    @Override
    public void validatePartial(JsonNode configuration) {
        read(configuration);
    }

    private WeddingEditorialConfigurationV2 read(JsonNode configuration) {
        var data = configurations.validateV2(configuration, configurationType());
        content.validatePartial(data.wedding());
        if (data.appearance() != null && data.appearance().accent() != null
                && !ACCENTS.contains(data.appearance().accent())) {
            throw new GlobalBadRequestException("Los valores admitidos para appearance.accent son burgundy y olive.");
        }
        return data;
    }

    // Keep revision 1 stable for retries and reconciliation.
    @Override
    public ObjectNode resolve(JsonNode configuration, JsonNode initial) {
        var defaults = weddingDefaults(initial);
        var data = read(configuration);

        String accent = data.appearance() == null ? null : data.appearance().accent();
        Boolean countdown = data.sections() == null ? null : data.sections().countdown();
        Boolean location = data.sections() == null ? null : data.sections().location();
        if (accent == null) accent = defaults.appearance().accent();
        if (countdown == null) countdown = defaults.sections().countdown();
        if (location == null) location = defaults.sections().location();

        EventConfigurationV2.Event event = data.event();
        if (event == null || event.startsAt() == null) throw new GlobalBadRequestException("Falta event.startsAt.");
        if (event.timeZone() == null) throw new GlobalBadRequestException("Falta event.timeZone.");
        if (event.city() == null) throw new GlobalBadRequestException("Falta event.city.");
        content.requireComplete(data.wedding());
        if (location) {
            if (event.venue() == null || event.venue().name() == null) throw new GlobalBadRequestException("Falta event.venue.name.");
            if (event.venue().address() == null) throw new GlobalBadRequestException("Falta event.venue.address.");
        }

        // Private snapshot. A public projection must omit event.venue when location is disabled.
        ObjectNode resolved = configuration.deepCopy();
        resolved.putObject("appearance").put("accent", accent);
        resolved.putObject("sections").put("countdown", countdown).put("location", location);
        return resolved;
    }

    private WeddingEditorialConfigurationV2 weddingDefaults(JsonNode initial) {
        WeddingEditorialConfigurationV2 defaults;
        try {
            defaults = read(initial);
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

    private DraftPublicationException unsupportedTemplate() {
        return new DraftPublicationException(HttpStatus.BAD_REQUEST, "TEMPLATE_SCHEMA_UNSUPPORTED",
                "La revisión, el esquema o los valores iniciales de la plantilla no son compatibles con la publicación.");
    }
}
