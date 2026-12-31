package com.ozcaar.invirtual.draft.dto.read;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.ozcaar.invirtual.draft.dto.configuration.EventConfigurationV2;

import io.swagger.v3.oas.annotations.media.Schema;

public record DraftReadDTO(
        UUID id,
        @Schema(description = "Versión de concurrencia del borrador.")
        Long version,
        SelectedPlan plan,
        String name,
        Integer invitationTypeId,
        SelectedTemplate template,
        String slugUrl,
        @Schema(description = "Versión de la configuración del evento, independiente del esquema de la plantilla.",
                allowableValues = { "1", "2" })
        Integer schemaVersion,
        @Schema(type = "object", anyOf = { Map.class, EventConfigurationV2.class },
                description = "Configuración guardada sin aplicar valores predeterminados. "
                        + "En v1 contiene un objeto JSON libre. En v2 contiene los campos admitidos que se hayan guardado.")
        JsonNode configuration,
        EntitlementPlanMatch entitlementPlanMatch,
        Instant createdAt,
        Instant updatedAt) {

    public record SelectedPlan(UUID id, String code, String name, boolean active) {
    }

    public record SelectedTemplate(UUID id, String code, int revision, String name, boolean active,
            @Schema(description = "Versión del esquema de la revisión de plantilla seleccionada.")
            int schemaVersion) {
    }

    public enum EntitlementPlanMatch {
        NO_ENTITLEMENT, SAME_PLAN, DIFFERENT_PLAN, UNKNOWN_PLAN
    }
}
