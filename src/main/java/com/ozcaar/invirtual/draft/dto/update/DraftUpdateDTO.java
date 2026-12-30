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
                description = "Enviar siempre: UUID para seleccionar o conservar; null para deseleccionar. Omitir el campo devuelve 400.")
        UUID templateId,
        String slugUrl,
        @Schema(description = "Debe coincidir con la versión de configuración original del borrador.",
                allowableValues = { "1", "2" })
        @NotNull @Positive Integer schemaVersion,
        @Schema(type = "object", anyOf = { Map.class, EventConfigurationV2.class },
                description = "Reemplaza todas las personalizaciones. Objeto libre en v1 o EventConfigurationV2 parcial "
                        + "de hasta 16 KiB de JSON compacto UTF-8 en v2. Se conserva false y las claves omitidas quedan ausentes. "
                        + "Cambiar templateId no fusiona ni reinicia la configuración. El editor deberá resolver "
                        + "incompatibilidades visuales. La configuración no concede funcionalidades del plan.")
        @NotNull JsonNode configuration) {

    public DraftUpdateDTO {
        name = name == null ? null : name.trim();
    }
}
