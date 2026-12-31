package com.ozcaar.invirtual.template.configuration;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ozcaar.invirtual.common.exception.global.GlobalBadRequestException;
import com.ozcaar.invirtual.invitation.configuration.EventConfigurationService;
import com.ozcaar.invirtual.invitation.configuration.EventContentValidator;
import com.ozcaar.invirtual.invitation.configuration.EventContentValidator.Contract;
import com.ozcaar.invirtual.invitation.model.InvitationTypeModel;
import com.ozcaar.invirtual.template.configuration.TemplateConfigurationResolver.VisualContract;
import com.ozcaar.invirtual.template.configuration.legacy.LegacyTemplateResolver;
import com.ozcaar.invirtual.template.model.TemplateModel;

@Component
public class TemplateConfigurationRegistry {

    private final Map<Contract, EventContentValidator> contents;
    private final Map<VisualContract, TemplateConfigurationResolver> visuals;
    private final Set<String> contentFields;
    private final Set<String> visualFields;
    private final EventConfigurationService events;
    private final LegacyTemplateResolver legacy;

    public TemplateConfigurationRegistry(List<EventContentValidator> validators,
            List<TemplateConfigurationResolver> resolvers, EventConfigurationService events,
            LegacyTemplateResolver legacy) {
        contents = validators.stream().collect(Collectors.toUnmodifiableMap(
                EventContentValidator::contract, Function.identity()));
        visuals = resolvers.stream().collect(Collectors.toUnmodifiableMap(
                TemplateConfigurationResolver::contract, Function.identity()));
        contentFields = new HashSet<>();
        visualFields = new HashSet<>();
        validators.forEach(v -> registerFields(v.contentType(), contentFields));
        resolvers.forEach(r -> registerFields(r.visualType(), visualFields));
        if (contentFields.contains("event") || visualFields.contains("event")
                || visualFields.stream().anyMatch(contentFields::contains)) {
            throw new IllegalStateException("Los contratos de contenido y presentación comparten propiedades reservadas.");
        }
        this.events = events;
        this.legacy = legacy;
    }

    private static void registerFields(Class<?> contract, Set<String> fields) {
        for (var property : contract.getRecordComponents()) fields.add(property.getName());
    }

    public Optional<EventContentValidator> content(InvitationTypeModel type) {
        if (type == null || type.getContentContractCode() == null) return Optional.empty();
        return Optional.ofNullable(contents.get(new Contract(type.getContentContractCode(), type.getContentContractVersion())));
    }

    private TemplateConfigurationResolver visual(TemplateModel template) {
        if (template == null || template.getVisualContractCode() == null) return null;
        return visuals.get(new VisualContract(template.getVisualContractCode(),
                template.getVisualContractVersion(), template.getSchemaVersion()));
    }

    public boolean supports(TemplateModel template, InvitationTypeModel type) {
        // A retired compatibility revision must never be offered for selection or a new purchase.
        if (legacy.recognizes(template)) return false;
        var resolver = visual(template);
        if (resolver == null || (type != null && content(type).filter(validator ->
                validator.configurationVersion() == resolver.configurationVersion()).isEmpty())) return false;
        try {
            resolver.validateDefaults(template);
            return true;
        } catch (GlobalBadRequestException ex) {
            return false;
        }
    }

    public boolean canKeepHistoricalSelection(TemplateModel template) {
        if (!legacy.recognizes(template)) return false;
        var initial = template.getInitialConfiguration();
        return initial != null && initial.isObject();
    }

    public Optional<List<String>> supportedSections(TemplateModel template) {
        // Historical deliveries keep their original snapshot shape, including absent section metadata.
        if (legacy.recognizes(template)) return Optional.empty();
        return Optional.ofNullable(visual(template)).map(TemplateConfigurationResolver::supportedSections);
    }

    public int configurationVersion(TemplateModel template) {
        if (legacy.recognizes(template)) return 1;
        var resolver = visual(template);
        if (resolver == null) throw new GlobalBadRequestException("Revisión de plantilla no admitida.");
        return resolver.configurationVersion();
    }

    public void validateDraft(InvitationTypeModel type, TemplateModel template, Integer version,
            JsonNode configuration, JsonNode previous) {
        if (template != null && !version.equals(configurationVersion(template))) {
            throw new GlobalBadRequestException("La versión de configuración es incompatible con la plantilla.");
        }
        if (Integer.valueOf(1).equals(version)) {
            legacy.validatePartial(configuration);
            return;
        }
        if (!Integer.valueOf(2).equals(version)) {
            throw new GlobalBadRequestException("La versión de configuración no está admitida.");
        }
        validateBlocks(type, template, configuration, previous, false, Set.of());
    }

    public JsonNode resolve(InvitationTypeModel type, TemplateModel template, int version, JsonNode configuration,
            Set<String> availableSections, boolean verifiedDelivery) {
        if (verifiedDelivery && canKeepHistoricalSelection(template)) {
            return legacy.resolveDelivery(template, version, configuration);
        }
        if (!supports(template, type)) {
            throw new GlobalBadRequestException("La plantilla no admite el contrato de contenido seleccionado.");
        }
        if (version != configurationVersion(template)) {
            throw new GlobalBadRequestException("La versión de configuración es incompatible con la plantilla.");
        }
        return validateBlocks(type, template, configuration, null, true, availableSections);
    }

    private ObjectNode validateBlocks(InvitationTypeModel type, TemplateModel template, JsonNode configuration,
            JsonNode previous, boolean publishing, Set<String> availableSections) {
        if (!publishing && template != null && !supports(template, type)) {
            throw new GlobalBadRequestException("La plantilla no admite el contrato seleccionado.");
        }
        events.validateStructure(configuration);
        ObjectNode remaining = configuration.deepCopy();
        ObjectNode common = JsonNodeFactory.instance.objectNode();
        if (remaining.has("event")) common.set("event", remaining.remove("event"));
        var event = events.validateCommon(common);
        var validator = content(type).filter(v -> v.configurationVersion() == 2).orElse(null);
        var resolver = visual(template);
        if (publishing) {
            if (event == null || event.startsAt() == null) throw new GlobalBadRequestException("Falta event.startsAt.");
            if (event.timeZone() == null) throw new GlobalBadRequestException("Falta event.timeZone.");
            if (event.city() == null) throw new GlobalBadRequestException("Falta event.city.");
            if (validator == null || resolver == null) {
                throw new GlobalBadRequestException("La combinación seleccionada no admite publicación.");
            }
        }
        if (validator != null) validator.validate(take(remaining, validator.contentType()), publishing);
        if (resolver != null) resolver.validatePartial(take(remaining, resolver.visualType()), template);

        // Only unchanged private blocks may survive deselection. Never infer a contract from their contents.
        for (var fields = remaining.fields(); fields.hasNext();) {
            var field = fields.next();
            boolean detached = (type == null && contentFields.contains(field.getKey()))
                    || (template == null && visualFields.contains(field.getKey()));
            if (!detached || previous == null || !field.getValue().equals(previous.get(field.getKey()))) {
                throw new GlobalBadRequestException("La propiedad no corresponde al tipo de evento o plantilla seleccionados.");
            }
        }

        ObjectNode result = configuration.deepCopy();
        if (publishing) resolver.resolve(result, template, event, availableSections);
        return result;
    }

    private ObjectNode take(ObjectNode source, Class<?> contract) {
        ObjectNode block = JsonNodeFactory.instance.objectNode();
        for (var property : contract.getRecordComponents()) {
            String name = property.getName();
            if (source.has(name)) block.set(name, source.remove(name));
        }
        return block;
    }
}
