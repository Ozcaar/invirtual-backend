package com.ozcaar.invirtual.draft.dto.configuration;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Configuración parcial v2. Todos los campos son opcionales. Omite los datos pendientes. "
        + "No se admiten valores null, textos vacíos, marcado ni propiedades adicionales.",
        additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
public record WeddingEditorialConfigurationV2(
        EventConfigurationV2.Event event,
        WeddingConfigurationV2 wedding,
        Appearance appearance,
        Sections sections) implements EventConfigurationV2 {

    @Schema(name = "EventAppearanceV2", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
    public record Appearance(
            @Schema(allowableValues = { "burgundy", "olive" }) String accent) {
    }

    @Schema(name = "EventSectionsV2", description = "Omitir una preferencia la deja sin definir. "
            + "El valor false desactiva explícitamente la sección.",
            additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
    public record Sections(Boolean countdown, Boolean location) {
    }
}
