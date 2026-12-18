package com.ozcaar.invirtual.draft.dto.create;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

@Schema(description = "Publica exclusivamente el estado persistido del borrador. En v1 sus personalizaciones deben ser {}. No garantiza renderización.")
public record DraftPublishDTO(
        @NotNull UUID draftId,
        @NotNull @PositiveOrZero Long version,
        @NotNull Mode mode) {

    public enum Mode {
        DEMO, ENTITLEMENT
    }
}
