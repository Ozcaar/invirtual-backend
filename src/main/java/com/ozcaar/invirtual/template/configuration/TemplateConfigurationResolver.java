package com.ozcaar.invirtual.template.configuration;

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

    void validateDefaults(TemplateModel template);

    void validatePartial(JsonNode preferences, TemplateModel template);

    void resolve(ObjectNode result, TemplateModel template, Event event);
}
