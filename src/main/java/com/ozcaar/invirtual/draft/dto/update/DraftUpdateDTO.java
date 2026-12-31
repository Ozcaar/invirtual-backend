package com.ozcaar.invirtual.draft.dto.update;

import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.ozcaar.invirtual.draft.dto.configuration.EventConfigurationV2;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record DraftUpdateDTO(
        @NotNull UUID id,
        @Schema(description = "Versión de concurrencia devuelta en la última lectura del borrador.")
        @NotNull @PositiveOrZero Long version,
        @NotBlank @Size(max = 40) String planCode,
        @Size(min = 3, max = 100) String name,
        @Positive Integer invitationTypeId,
        @JsonProperty(value = "templateId", required = true)
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true,
                description = "Envía un UUID para seleccionar o conservar la plantilla, o null para deseleccionarla. Omitir el campo devuelve 400.")
        UUID templateId,
        String slugUrl,
        @Schema(description = "Debe coincidir con la versión de configuración original del borrador. "
                + "En v1 solo se puede publicar con configuration igual a {}.",
                allowableValues = { "1", "2" })
        @NotNull @Positive Integer schemaVersion,
        @Schema(type = "object", anyOf = { Map.class, EventConfigurationV2.class },
                description = "Reemplaza la configuración completa. En v1 se admite cualquier objeto JSON. En v2 se admite un objeto "
                        + "parcial de hasta 16 KiB de JSON compacto en UTF-8, sin propiedades desconocidas ni valores null. "
                        + "Se conserva false y las claves omitidas quedan ausentes. Cambiar la plantilla no combina ni restablece "
                        + "las preferencias. La configuración no concede permisos.")
        @NotNull JsonNode configuration) {

    public DraftUpdateDTO {
        name = name == null ? null : name.trim();
    }
}
