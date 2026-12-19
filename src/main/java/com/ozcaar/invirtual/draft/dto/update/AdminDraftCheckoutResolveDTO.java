package com.ozcaar.invirtual.draft.dto.update;

import com.ozcaar.invirtual.order.model.OrderModel.ResolutionCode;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AdminDraftCheckoutResolveDTO(
        @NotNull ResolutionCode resolution,
        @Pattern(regexp = "re_[A-Za-z0-9]+") @Size(max = 120) String stripeRefundId) {
}
