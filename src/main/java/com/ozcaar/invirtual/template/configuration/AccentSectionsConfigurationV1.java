package com.ozcaar.invirtual.template.configuration;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Preferencias visuales opcionales. El catálogo determina los acentos admitidos.",
        additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
public record AccentSectionsConfigurationV1(
        Appearance appearance,
        Sections sections) {

    @Schema(name = "AccentSectionsAppearanceV1", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
    public record Appearance(
            @Schema(minLength = 1, maxLength = 40) String accent) {
    }

    @Schema(name = "AccentSectionsPreferencesV1", description = "Omitir una preferencia la deja sin definir. "
            + "El valor false desactiva explícitamente la sección.",
            additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
    public record Sections(Boolean countdown, Boolean location) {
    }
}
