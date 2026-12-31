package com.ozcaar.invirtual.draft.dto.configuration;

import java.util.List;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "WeddingV2", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
public record WeddingConfigurationV2(
        @ArraySchema(minItems = 1, maxItems = 2, schema = @Schema(type = "string", minLength = 1, maxLength = 100))
        List<String> couple,
        @Schema(minLength = 1, maxLength = 2000) String introduction) {
}
