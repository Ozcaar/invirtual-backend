package com.ozcaar.invirtual.draft.dto.read;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.ozcaar.invirtual.billing.model.CheckoutAttemptModel.Status;
import com.ozcaar.invirtual.plan.enums.EnvironmentEnum;

public record AdminDraftCheckoutAttemptReadDTO(
        UUID attemptId,
        UUID draftId,
        long draftVersion,
        Integer userId,
        EnvironmentEnum environment,
        Status status,
        String stripeSessionId,
        Instant createdAt,
        Instant expiresAt,
        Instant abandonedAt,
        Integer abandonedByUserId,
        String abandonmentReason) {

    public record Page(List<AdminDraftCheckoutAttemptReadDTO> items, int page, boolean hasNext) {
    }
}
