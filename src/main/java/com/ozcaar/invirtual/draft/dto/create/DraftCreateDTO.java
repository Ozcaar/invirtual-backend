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
        @Schema(description = "Versión de la configuración del evento. Se fija al crear el borrador y debe ser compatible "
                + "con la revisión elegida para publicar. En v1 solo se puede publicar con configuration igual a {}.",
                allowableValues = { "1", "2" }, defaultValue = "1")
        @Positive Integer schemaVersion,
        @Schema(type = "object", anyOf = { Map.class, EventConfigurationV2.class },
                description = "Si se omite, se guarda {}. En v1 se admite cualquier objeto JSON. En v2 se admite un objeto "
                        + "parcial de hasta 16 KiB de JSON compacto en UTF-8, incluido {}. Se rechazan propiedades desconocidas "
                        + "y valores null. Si se indican fecha y zona horaria, la hora y su desplazamiento deben ser válidos en esa zona.")
        JsonNode configuration) {

    public DraftCreateDTO {
        name = name == null ? null : name.trim();
        schemaVersion = schemaVersion == null ? 1 : schemaVersion;
        configuration = configuration == null ? JsonNodeFactory.instance.objectNode() : configuration;
    }
}
