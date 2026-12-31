package com.ozcaar.invirtual.draft.configuration;

import java.util.Map;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.ozcaar.invirtual.common.exception.global.GlobalBadRequestException;

@Component
public class LegacyTemplateResolver implements TemplateConfigurationResolver {

    @Override
    public TemplateKey key() {
        return new TemplateKey("OSC15_TEMP_VALIDATION_20261119", 1, 1);
    }

    @Override
    public int configurationVersion() {
        return 1;
    }

    @Override
    public Class<?> configurationType() {
        return Map.class;
    }

    @Override
    public void validatePartial(JsonNode configuration) {
        if (configuration == null || !configuration.isObject()) {
            throw new GlobalBadRequestException("La configuración debe ser un objeto JSON.");
        }
    }

    @Override
    public JsonNode resolve(JsonNode configuration, JsonNode initial) {
        validatePartial(configuration);
        if (!configuration.isEmpty()) {
            throw new GlobalBadRequestException("La publicación v1 requiere configuration igual a {}.");
        }
        return configuration.deepCopy();
    }
}
