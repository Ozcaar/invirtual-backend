package com.ozcaar.invirtual.common.exception.documentation;

import java.util.UUID;

import org.springframework.http.ResponseEntity;

import com.ozcaar.invirtual.common.exception.global.ApiError;
import com.ozcaar.invirtual.common.exception.global.ApiFieldsError;
import com.ozcaar.invirtual.draft.dto.create.DraftCheckoutCreateDTO;
import com.ozcaar.invirtual.draft.dto.read.DraftCheckoutReadDTO;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;

public interface DraftCheckoutApiDoc {

    @Operation(summary = "Iniciar Checkout para publicar el borrador",
        description = """
            Valida la versión persistida y resuelve el precio y descuento en el servidor. Si ya existe un intento
            pendiente para la misma versión, reutiliza sus parámetros originales. Para cambiar la moneda o promoción,
            cancela primero el intento abierto. Acepta tarjeta y descuentos del catálogo aplicados por el servidor.

            Antes de reservar un intento nuevo se aplican los requisitos de publicación. WEDDING_EDITORIAL revisión 1
            requiere configuración v2 con fecha, zona horaria, ciudad y dos nombres. La introducción es opcional.
            El recinto y la dirección se requieren solo si la ubicación queda habilitada al resolver las preferencias.
            La compatibilidad v1 con configuration igual a {} se limita a OSC15_TEMP_VALIDATION_20261119,
            revisión 1 y esquema de plantilla 1. Las revisiones desconocidas se rechazan.
            Los intentos históricos se recuperan con su reserva original. La entrega verifica de nuevo la misma
            versión del borrador. Un conflicto de publicación tras registrar la compra requiere revisión.

            Requiere autenticación, app.draft-checkout.enabled=true y una clave compatible con el entorno de Stripe.
            En LIVE también requiere habilitar la publicación de borradores y retirar las ventas del Checkout anterior.
            El webhook firmado de Stripe procesa la entrega tras verificar la compra.
            """)
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Se registró un intento nuevo",
            headers = {
                @Header(name = "Location", description = "Ruta del intento para consultar su estado",
                    schema = @Schema(type = "string", example = "/api/draft/checkout/2fdc4d6e-0599-4c69-a0c5-dc4b40307515")),
                @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store"))
            },
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = DraftCheckoutReadDTO.class))),
        @ApiResponse(responseCode = "200", description = "Intento existente. Conserva los parámetros de la solicitud original.",
            headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = DraftCheckoutReadDTO.class))),
        @ApiResponse(responseCode = "400",
            description = "JSON o campos inválidos, borrador no publicable, plan inactivo o promoción no disponible. "
                    + "INVALID_CONFIGURATION indica una configuración de evento inválida, incompleta o incompatible con la revisión. "
                    + "TEMPLATE_SCHEMA_UNSUPPORTED indica una revisión, esquema o valores iniciales incompatibles.",
            content = @Content(mediaType = "application/json", schema = @Schema(anyOf = {ApiError.class, ApiFieldsError.class}))),
        @ApiResponse(responseCode = "401", description = "Token ausente, inválido o expirado",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "404", description = "Usuario, borrador propio o precio activo no encontrado",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "409", description = """
            Conflicto indicado en error.errortype.

            - `DRAFT_CHANGED` o `CHECKOUT_IN_PROGRESS` si la versión cambió o el intento pendiente corresponde a otra versión.
            - `NAME_IN_USE` o `SLUG_IN_USE` si el usuario ya utiliza ese nombre o enlace.
            - `ENTITLEMENT_AVAILABLE` si debe utilizar el derecho existente, o `ENTITLEMENT_PLAN_UNKNOWN`,
              `ENTITLEMENT_PLAN_MISMATCH` o `ENTITLEMENT_INVALID` si el derecho no se puede usar con el borrador.
            - `CHECKOUT_RECONCILIATION_REQUIRED` si ya no es seguro repetir la creación de la sesión.
            """,
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "502", description = "Stripe rechazó la solicitud o no pudo confirmarse el resultado. Consulta el intento pendiente.",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "503", description = "Ventas pausadas, transición LIVE incompleta o credencial de Stripe incompatible.",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    })
    ResponseEntity<DraftCheckoutReadDTO> start(DraftCheckoutCreateDTO dto);

    @Operation(summary = "Consultar un intento de Checkout",
        description = """
            Consulta un intento propio y comprueba su sesión en Stripe cuando procede. fulfillmentStatus refleja la orden
            persistida y puede indicar REQUIRES_REVIEW si hay un conflicto. invitationUuid se devuelve tras la entrega confirmada.
            """)
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Estado del intento",
            headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = DraftCheckoutReadDTO.class))),
        @ApiResponse(responseCode = "400", description = "Identificador del intento inválido",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "401", description = "Token ausente, inválido o expirado",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "404", description = "Usuario o intento propio no encontrado",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "502", description = "No se pudo comprobar la sesión en Stripe",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "503", description = "La consulta a Stripe requiere configurar el entorno y la credencial del intento.",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    })
    ResponseEntity<DraftCheckoutReadDTO> get(UUID attemptId);

    @Operation(summary = "Recuperar el Checkout pendiente",
        description = """
            Busca por usuario autenticado sin requerir un identificador del navegador. Si el intento está en CREATING
            y aún no tiene sesión asociada, se puede reintentar la solicitud de inicio con el mismo draftId y version.
            """)
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Último estado del intento pendiente, incluso si Stripe acaba de confirmar su expiración",
            headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = DraftCheckoutReadDTO.class))),
        @ApiResponse(responseCode = "204", description = "El usuario no tiene un intento pendiente. Sin cuerpo.",
            headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
            content = @Content),
        @ApiResponse(responseCode = "401", description = "Token ausente, inválido o expirado",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "404", description = "Usuario no registrado",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "502", description = "No se pudo comprobar la sesión en Stripe",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "503", description = "La consulta a Stripe requiere configurar el entorno y la credencial del intento.",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    })
    ResponseEntity<DraftCheckoutReadDTO> getCurrent();

    @Operation(summary = "Cancelar un intento de Checkout",
        description = """
            Expira la sesión en Stripe y conserva el borrador. Para un intento sin sesión guardada, utiliza la misma
            solicitud idempotente antes de cancelar cuando las ventas están habilitadas. Con ventas pausadas, un intento sin sesión
            confirmada requiere conciliación. La cancelación se solicita en este endpoint después de volver desde Stripe.
            """)
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Intento cancelado, expirado, resuelto o rechazado sin sesión. Respuesta idempotente.",
            headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = DraftCheckoutReadDTO.class))),
        @ApiResponse(responseCode = "400", description = "Identificador del intento inválido",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "401", description = "Token ausente, inválido o expirado",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "404", description = "Usuario o intento propio no encontrado",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "409",
            description = "CHECKOUT_ALREADY_COMPLETED si Stripe completó la compra, o CHECKOUT_RECONCILIATION_REQUIRED si el intento requiere revisión.",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "502", description = "No se pudo confirmar la cancelación en Stripe",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "503", description = "La cancelación en Stripe requiere configurar el entorno y la credencial del intento.",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    })
    ResponseEntity<DraftCheckoutReadDTO> cancel(UUID attemptId);
}
