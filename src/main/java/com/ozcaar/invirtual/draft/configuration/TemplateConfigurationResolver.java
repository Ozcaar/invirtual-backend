package com.ozcaar.invirtual.draft.configuration;

import com.fasterxml.jackson.databind.JsonNode;

public interface TemplateConfigurationResolver {

    record TemplateKey(String code, int revision, int schemaVersion) {
    }

    TemplateKey key();

    int configurationVersion();

    Class<?> configurationType();

    void validatePartial(JsonNode configuration);

    JsonNode resolve(JsonNode configuration, JsonNode initial);
}
