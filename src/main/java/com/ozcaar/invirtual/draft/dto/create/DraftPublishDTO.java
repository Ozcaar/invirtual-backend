package com.ozcaar.invirtual.draft.dto.create;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

@Schema(description = "Identifica el borrador, su versión de concurrencia y la modalidad de publicación. "
        + "El servidor valida la configuración guardada y determina las capacidades efectivas.")
public record DraftPublishDTO(
        @NotNull UUID draftId,
        @NotNull @PositiveOrZero Long version,
        @Schema(description = "DEMO publica una demostración sin consumir derechos. ENTITLEMENT requiere un derecho disponible y compatible.")
        @NotNull Mode mode) {

    public enum Mode {
        DEMO, ENTITLEMENT
    }
}
