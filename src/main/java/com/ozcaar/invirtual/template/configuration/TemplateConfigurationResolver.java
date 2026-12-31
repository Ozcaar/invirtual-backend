package com.ozcaar.invirtual.template.configuration;

import java.util.List;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ozcaar.invirtual.invitation.configuration.EventConfigurationV2.Event;
import com.ozcaar.invirtual.template.model.TemplateModel;

public interface TemplateConfigurationResolver {

    record VisualContract(String code, int version, int templateSchemaVersion) {
    }

    VisualContract contract();

    default int configurationVersion() {
        return 2;
    }

    Class<?> visualType();

    List<String> supportedSections();

    void validateDefaults(TemplateModel template);

    void validatePartial(JsonNode preferences, TemplateModel template);

    void resolve(ObjectNode result, TemplateModel template, Event event, Set<String> availableSections);
}
