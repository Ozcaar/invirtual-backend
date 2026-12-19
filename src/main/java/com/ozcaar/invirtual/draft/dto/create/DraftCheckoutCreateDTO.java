package com.ozcaar.invirtual.draft.dto.create;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

@Schema(description = "Solicita Checkout para publicar una versión persistida del borrador.")
public record DraftCheckoutCreateDTO(
        @NotNull UUID draftId,
        @NotNull @PositiveOrZero Long version,
        @Pattern(regexp = "[A-Za-z]{3}") @Schema(description = "Moneda opcional. Por defecto se usa la configuración del servidor.", example = "MXN")
        String currency,
        @Size(max = 60) @Schema(description = "Código promocional opcional del catálogo, validado por el servidor.")
        String promoCode) {
}
