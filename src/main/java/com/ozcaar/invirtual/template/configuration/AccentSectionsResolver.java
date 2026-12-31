package com.ozcaar.invirtual.template.configuration;

import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ozcaar.invirtual.common.exception.global.GlobalBadRequestException;
import com.ozcaar.invirtual.invitation.configuration.EventConfigurationService;
import com.ozcaar.invirtual.invitation.configuration.EventConfigurationV2.Event;
import com.ozcaar.invirtual.template.model.TemplateModel;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class AccentSectionsResolver implements TemplateConfigurationResolver {

    private static final String COUNTDOWN = "countdown";
    private static final String LOCATION = "location";

    @Override
    public List<String> supportedSections() {
        return List.of(COUNTDOWN, LOCATION);
    }

    private final EventConfigurationService configurations;

    private record Options(List<String> allowedAccents) {
    }

    @Override
    public VisualContract contract() {
        return new VisualContract("ACCENT_SECTIONS", 1, 1);
    }

    @Override
    public Class<AccentSectionsConfigurationV1> visualType() {
        return AccentSectionsConfigurationV1.class;
    }

    private AccentSectionsConfigurationV1 read(JsonNode node, TemplateModel template) {
        var data = configurations.read(node, visualType());
        var options = template.getVisualOptions();
        configurations.validateStructure(options);
        var accents = configurations.read(options, Options.class).allowedAccents();
        if (accents == null || accents.isEmpty() || accents.stream().distinct().count() != accents.size()) {
            throw new GlobalBadRequestException("Define una lista de acentos permitidos sin duplicados.");
        }
        for (String accent : accents) EventConfigurationService.validateText("allowedAccents", accent, 40);
        if (data.appearance() != null && data.appearance().accent() != null
                && !accents.contains(data.appearance().accent())) {
            throw new GlobalBadRequestException("El acento seleccionado no está disponible para esta revisión.");
        }
        return data;
    }

    @Override
    public void validatePartial(JsonNode preferences, TemplateModel template) {
        read(preferences, template);
    }

    private AccentSectionsConfigurationV1 defaults(TemplateModel template) {
        var initial = template.getInitialConfiguration();
        configurations.validateStructure(initial);
        var defaults = read(initial, template);
        if (defaults.appearance() == null || defaults.appearance().accent() == null
                || defaults.sections() == null || defaults.sections().countdown() == null
                || defaults.sections().location() == null) {
            throw new GlobalBadRequestException("La revisión requiere preferencias iniciales completas.");
        }
        return defaults;
    }

    @Override
    public void validateDefaults(TemplateModel template) {
        defaults(template);
    }

    @Override
    public void resolve(ObjectNode result, TemplateModel template, Event event, Set<String> availableSections) {
        var defaults = defaults(template);
        var data = read(result.deepCopy().retain("appearance", "sections"), template);
        String accent = data.appearance() == null ? null : data.appearance().accent();
        Boolean countdown = data.sections() == null ? null : data.sections().countdown();
        Boolean location = data.sections() == null ? null : data.sections().location();
        if (accent == null) accent = defaults.appearance().accent();
        if (countdown == null) countdown = defaults.sections().countdown();
        if (location == null) location = defaults.sections().location();
        if (location && availableSections.contains(LOCATION)) {
            if (event.venue() == null || event.venue().name() == null) throw new GlobalBadRequestException("Falta event.venue.name.");
            if (event.venue().address() == null) throw new GlobalBadRequestException("Falta event.venue.address.");
        }

        // The private snapshot retains the venue even if the public section is hidden.
        result.putObject("appearance").put("accent", accent);
        result.putObject("sections").put(COUNTDOWN, countdown).put(LOCATION, location);
    }
}
