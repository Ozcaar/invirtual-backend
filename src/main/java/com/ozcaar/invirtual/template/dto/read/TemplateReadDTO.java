package com.ozcaar.invirtual.template.dto.read;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;

import io.swagger.v3.oas.annotations.media.Schema;

public record TemplateReadDTO(
        UUID id,
        String code,
        int revision,
        String name,
        String description,
        String thumbnailUrl,
        List<String> compatiblePlanCodes,
        List<Integer> invitationTypeIds,
        @Schema(description = "Versión del esquema de la revisión visual.") int schemaVersion,
        JsonNode initialConfiguration,
        @Schema(description = "Contrato de preferencias de la revisión, si corresponde.")
        VisualContract visualContract,
        @Schema(description = "Versiones de configuración de borrador admitidas por los tipos compatibles indicados.")
        List<Integer> configurationVersions,
        @Schema(description = "Opciones visuales admitidas por la revisión, independientes de las preferencias iniciales.")
        JsonNode visualOptions) {

    public record VisualContract(String code, int version) {
    }
}
