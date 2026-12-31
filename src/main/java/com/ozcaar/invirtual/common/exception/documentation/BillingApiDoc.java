package com.ozcaar.invirtual.common.exception.documentation;

import org.springframework.security.oauth2.jwt.Jwt;

import com.ozcaar.invirtual.common.exception.global.ApiError;
import com.ozcaar.invirtual.plan.dto.create.CheckoutSessionCreateDTO;
import com.ozcaar.invirtual.plan.dto.read.CheckoutSessionReadDTO;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

public interface BillingApiDoc {

    @Operation(summary = "Iniciar Checkout anterior", deprecated = true,
            description = "Crea una sesión de pago mientras esta operación esté disponible. Su retirada no interrumpe el procesamiento de sesiones existentes.")
    @ApiResponse(responseCode = "200", description = "Sesión de pago creada",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = CheckoutSessionReadDTO.class)))
    @ApiResponse(responseCode = "400", description = "Solicitud inválida",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "401", description = "Falta una sesión válida",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No existe un precio activo para el plan",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "El usuario ya tiene un derecho disponible",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "410", description = "LEGACY_CHECKOUT_DISABLED cuando el Checkout anterior está retirado",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "500", description = "Error interno o error de creación en Stripe",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    CheckoutSessionReadDTO createCheckoutSession(@Parameter(hidden = true) Jwt jwt, CheckoutSessionCreateDTO req);
}
