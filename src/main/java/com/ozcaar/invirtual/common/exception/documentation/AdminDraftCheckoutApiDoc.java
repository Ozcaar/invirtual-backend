package com.ozcaar.invirtual.common.exception.documentation;

import java.util.UUID;

import org.springframework.http.ResponseEntity;

import com.ozcaar.invirtual.billing.model.CheckoutAttemptModel.Status;
import com.ozcaar.invirtual.common.exception.global.ApiError;
import com.ozcaar.invirtual.common.exception.global.ApiFieldsError;
import com.ozcaar.invirtual.draft.dto.read.AdminDraftCheckoutAttemptReadDTO;
import com.ozcaar.invirtual.draft.dto.read.AdminDraftCheckoutOrderReadDTO;
import com.ozcaar.invirtual.draft.dto.update.AdminDraftCheckoutAbandonDTO;
import com.ozcaar.invirtual.draft.dto.update.AdminDraftCheckoutResolveDTO;
import com.ozcaar.invirtual.order.model.OrderModel.FulfillmentStatus;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

public interface AdminDraftCheckoutApiDoc {

    @Operation(summary = "Listar órdenes de Checkout de borradores",
            description = "Por defecto devuelve órdenes PENDING y REQUIRES_REVIEW, incluidas sesiones adicionales. Requiere ADMIN.")
    @ApiResponse(responseCode = "200", description = "Órdenes paginadas con precio esperado y líneas observadas",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminDraftCheckoutOrderReadDTO.Page.class)))
    @ApiResponse(responseCode = "400", description = "Estado o paginación inválidos",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Falta una sesión válida",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Requiere el rol ADMIN",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "500", description = "Error interno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    ResponseEntity<AdminDraftCheckoutOrderReadDTO.Page> orders(FulfillmentStatus status, int page, int size);

    @Operation(summary = "Listar intentos de Checkout de borradores",
            description = "Por defecto devuelve intentos pendientes, incluidos los que todavía carecen de orden o sesión. Requiere ADMIN.")
    @ApiResponse(responseCode = "200", description = "Intentos paginados",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminDraftCheckoutAttemptReadDTO.Page.class)))
    @ApiResponse(responseCode = "400", description = "Estado o paginación inválidos",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Falta una sesión válida",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Requiere el rol ADMIN",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "500", description = "Error interno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    ResponseEntity<AdminDraftCheckoutAttemptReadDTO.Page> attempts(Status status, int page, int size);

    @Operation(summary = "Conciliar una compra directamente con Stripe",
            description = "Consulta Stripe, registra la orden y reintenta la entrega si procede. Devuelve la orden existente en un reintento idempotente. Requiere ADMIN.")
    @ApiResponse(responseCode = "200", description = "Orden resultante, incluida una orden que requiere revisión",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminDraftCheckoutOrderReadDTO.class)))
    @ApiResponse(responseCode = "400", description = "Identificador de Stripe inválido",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Falta una sesión válida",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Requiere el rol ADMIN",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No se encontró la orden conciliada",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "502", description = "Stripe no confirmó la compra o no pudo asociarse al intento",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "503", description = "La configuración de Stripe no corresponde al entorno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "500", description = "Error interno. Una orden ya registrada queda disponible para reintento.",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    ResponseEntity<AdminDraftCheckoutOrderReadDTO> reconcile(String stripeSessionId);

    @Operation(summary = "Resolver una orden pendiente de revisión",
            description = "Audita un reembolso total ya confirmado en Stripe o el cierre de una compra sin costo verificada. Requiere ADMIN.")
    @ApiResponse(responseCode = "200", description = "Orden resuelta o resultado de la misma resolución anterior",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminDraftCheckoutOrderReadDTO.class)))
    @ApiResponse(responseCode = "400", description = "Identificador, JSON o datos de resolución inválidos",
            content = @Content(mediaType = "application/json", schema = @Schema(anyOf = {ApiError.class, ApiFieldsError.class})))
    @ApiResponse(responseCode = "401", description = "Falta una sesión válida",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Requiere el rol ADMIN",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No se encontró la orden, su usuario o el administrador",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "La orden cambió, tiene un derecho asociado, no admite la resolución o el reembolso no coincide",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "502", description = "No se pudo comprobar la resolución en Stripe",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "503", description = "La configuración de Stripe no corresponde al entorno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "500", description = "Error interno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    ResponseEntity<AdminDraftCheckoutOrderReadDTO> resolve(UUID orderId, AdminDraftCheckoutResolveDTO request);

    @Operation(summary = "Cerrar un intento abandonado",
            description = """
                Audita un intento de al menos 48 horas sin sesión principal registrada. Revisa todas las páginas
                de Stripe y exige que sus sesiones estén confirmadas como expiradas sin cobro o correspondan a
                órdenes con una resolución auditada y verificada. Conserva el borrador. Requiere ADMIN.
                """)
    @ApiResponse(responseCode = "200", description = "Intento cerrado o resultado idempotente de un cierre previo",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = AdminDraftCheckoutAttemptReadDTO.class)))
    @ApiResponse(responseCode = "400", description = "Identificador, JSON o motivo de cierre inválidos",
            content = @Content(mediaType = "application/json", schema = @Schema(anyOf = {ApiError.class, ApiFieldsError.class})))
    @ApiResponse(responseCode = "401", description = "Falta una sesión válida",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Requiere el rol ADMIN",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No se encontró el intento, su usuario o el administrador",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409",
            description = "El intento aún no puede cerrarse, existe una sesión u orden sin resolver, cambió la información verificada o el motivo difiere del cierre auditado",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "502", description = "No se pudo completar la verificación de todas las sesiones y resoluciones en Stripe",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "503", description = "La configuración de Stripe no corresponde al entorno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "500", description = "Error interno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    ResponseEntity<AdminDraftCheckoutAttemptReadDTO> abandon(UUID attemptId, AdminDraftCheckoutAbandonDTO request);
}
