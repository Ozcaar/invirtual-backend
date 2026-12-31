package com.ozcaar.invirtual.draft.dto.create;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

@Schema(description = "Publica el borrador persistido. Wedding Editorial r1 requiere configuración v2. "
        + "La compatibilidad v1 se limita a revisiones históricas reconocidas con configuration igual a {}. "
        + "El servidor resuelve las preferencias y determina las capacidades efectivas.")
public record DraftPublishDTO(
        @NotNull UUID draftId,
        @NotNull @PositiveOrZero Long version,
        @NotNull Mode mode) {

    public enum Mode {
        DEMO, ENTITLEMENT
    }
}
