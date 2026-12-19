package com.ozcaar.invirtual.draft.dto.update;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AdminDraftCheckoutAbandonDTO(@NotBlank @Size(max = 240) String reason) {
}
