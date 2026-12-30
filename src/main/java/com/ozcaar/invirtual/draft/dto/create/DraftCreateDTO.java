package com.ozcaar.invirtual.draft.dto.create;

import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.ozcaar.invirtual.draft.dto.configuration.EventConfigurationV2;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record DraftCreateDTO(
        @NotBlank @Size(max = 40) String planCode,
        @Size(min = 3, max = 100) String name,
        @Positive Integer invitationTypeId,
        UUID templateId,
        String slugUrl,
        @Schema(description = "Versión de la configuración del evento. Se fija al crear el borrador.",
                allowableValues = { "1", "2" }, defaultValue = "1")
        @Positive Integer schemaVersion,
        @Schema(type = "object", anyOf = { Map.class, EventConfigurationV2.class },
                description = "Se inicializa con {} si se omite. En v1 admite un objeto libre. "
                        + "En v2 admite solo los campos opcionales de EventConfigurationV2 y hasta 16 KiB de JSON compacto UTF-8.")
        JsonNode configuration) {

    public DraftCreateDTO {
        name = name == null ? null : name.trim();
        schemaVersion = schemaVersion == null ? 1 : schemaVersion;
        configuration = configuration == null ? JsonNodeFactory.instance.objectNode() : configuration;
    }
}
