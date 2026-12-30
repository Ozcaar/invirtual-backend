package com.ozcaar.invirtual.draft.dto.configuration;

import java.util.List;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Configuración parcial v2. Todos los campos son opcionales. Omite los datos pendientes. "
        + "No se admiten valores null, textos vacíos, marcado ni propiedades adicionales.",
        additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
public record EventConfigurationV2(
        Event event,
        Wedding wedding,
        Appearance appearance,
        Sections sections) {

    @Schema(name = "EventDataV2", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
    public record Event(
            @Schema(description = "Fecha y hora del evento en ISO 8601 con desplazamiento UTC. "
                    + "Debe coincidir con la zona horaria si se indica.", example = "2027-11-06T17:00:00-06:00")
            String startsAt,
            @Schema(description = "Zona horaria IANA.", example = "America/Mexico_City")
            String timeZone,
            @Schema(minLength = 1, maxLength = 120) String city,
            Venue venue) {
    }

    @Schema(name = "EventVenueV2", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
    public record Venue(
            @Schema(minLength = 1, maxLength = 150) String name,
            @Schema(minLength = 1, maxLength = 300) String address) {
    }

    @Schema(name = "WeddingV2", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
    public record Wedding(
            @ArraySchema(minItems = 1, maxItems = 2, schema = @Schema(type = "string", minLength = 1, maxLength = 100))
            List<String> couple,
            @Schema(minLength = 1, maxLength = 2000) String introduction) {
    }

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
