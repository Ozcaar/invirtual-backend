package com.ozcaar.invirtual.template.configuration.legacy;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.ozcaar.invirtual.common.exception.global.GlobalBadRequestException;
import com.ozcaar.invirtual.template.model.TemplateModel;

@Component
public class LegacyTemplateResolver {

    public boolean supports(TemplateModel template) {
        return "OSC15_TEMP_VALIDATION_20261119".equals(template.getCode())
                && template.getRevision() == 1 && template.getSchemaVersion() == 1;
    }

    public void validatePartial(JsonNode configuration) {
        if (configuration == null || !configuration.isObject()) {
            throw new GlobalBadRequestException("La configuración debe ser un objeto JSON.");
        }
    }

    public JsonNode resolve(JsonNode configuration) {
        validatePartial(configuration);
        if (!configuration.isEmpty()) {
            throw new GlobalBadRequestException("La publicación v1 requiere configuration igual a {}.");
        }
        return configuration.deepCopy();
    }
}
