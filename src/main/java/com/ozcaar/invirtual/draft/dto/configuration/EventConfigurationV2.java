package com.ozcaar.invirtual.draft.dto.configuration;

import io.swagger.v3.oas.annotations.media.Schema;

public interface EventConfigurationV2 {

    Event event();

    @Schema(name = "EventDataV2", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
    record Event(
            @Schema(description = "Fecha y hora del evento en ISO 8601 con desplazamiento UTC. "
                    + "Debe coincidir con la zona horaria si se indica.", example = "2027-11-06T17:00:00-06:00")
            String startsAt,
            @Schema(description = "Zona horaria IANA.", example = "America/Mexico_City")
            String timeZone,
            @Schema(minLength = 1, maxLength = 120) String city,
            Venue venue) {
    }

    @Schema(name = "EventVenueV2", additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
    record Venue(
            @Schema(minLength = 1, maxLength = 150) String name,
            @Schema(minLength = 1, maxLength = 300) String address) {
    }
}
