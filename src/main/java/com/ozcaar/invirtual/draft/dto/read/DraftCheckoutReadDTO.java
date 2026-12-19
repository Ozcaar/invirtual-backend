package com.ozcaar.invirtual.draft.dto.read;

import java.time.Instant;
import java.util.UUID;

import com.ozcaar.invirtual.billing.model.CheckoutAttemptModel.Status;
import com.ozcaar.invirtual.order.model.OrderModel.FulfillmentStatus;
import com.ozcaar.invirtual.order.model.OrderModel.PaymentKind;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Estado del intento de Checkout. Un pago pendiente de entrega no confirma la publicación.")
public record DraftCheckoutReadDTO(
        UUID attemptId,
        UUID draftId,
        long version,
        String planCode,
        String currency,
        @Schema(description = "PAID_PENDING identifica una compra confirmada por Stripe y pendiente de entrega.")
        Status status,
        @Schema(description = "Enlace temporal de Stripe para una sesión abierta.", nullable = true)
        String checkoutUrl,
        @Schema(description = "Vencimiento de la sesión, cuando Stripe lo ha informado.", nullable = true)
        Instant expiresAt,
        @Schema(description = "Clasificación de la compra observada en Stripe, cuando está disponible.", nullable = true)
        PaymentKind paymentKind,
        @Schema(description = "Estado de entrega de la orden de la sesión asociada, cuando se ha registrado.", nullable = true)
        FulfillmentStatus fulfillmentStatus,
        @Schema(description = "Identificador de la invitación publicada por la orden entregada.", nullable = true)
        UUID invitationUuid) {
}
