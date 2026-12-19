package com.ozcaar.invirtual.draft.dto.read;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.JsonNode;
import com.ozcaar.invirtual.order.model.OrderModel.FulfillmentStatus;
import com.ozcaar.invirtual.order.model.OrderModel.PaymentKind;
import com.ozcaar.invirtual.order.model.OrderModel.ResolutionCode;
import com.ozcaar.invirtual.plan.enums.EnvironmentEnum;

import io.swagger.v3.oas.annotations.media.Schema;

public record AdminDraftCheckoutOrderReadDTO(
        UUID orderId,
        UUID attemptId,
        UUID draftId,
        Integer userId,
        EnvironmentEnum environment,
        String stripeSessionId,
        boolean primarySession,
        String expectedStripePriceId,
        @Schema(description = "Líneas observadas en Stripe. Puede ser nulo en órdenes históricas.")
        JsonNode observedLineItems,
        Long amountTotal,
        String currency,
        PaymentKind paymentKind,
        FulfillmentStatus fulfillmentStatus,
        String fulfillmentReason,
        Instant createdAt,
        UUID invitationUuid,
        ResolutionCode resolutionCode,
        Instant resolvedAt,
        Integer resolvedByUserId,
        String stripeRefundId) {

    public record Page(List<AdminDraftCheckoutOrderReadDTO> items, int page, boolean hasNext) {
    }
}
