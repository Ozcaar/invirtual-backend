package com.ozcaar.invirtual.common.exception.documentation;

import java.util.UUID;

import org.springframework.http.ResponseEntity;

import com.ozcaar.invirtual.common.exception.global.ApiError;
import com.ozcaar.invirtual.common.exception.global.ApiFieldsError;
import com.ozcaar.invirtual.draft.dto.create.DraftCreateDTO;
import com.ozcaar.invirtual.draft.dto.create.DraftPublishDTO;
import com.ozcaar.invirtual.draft.dto.read.DraftPublishReadDTO;
import com.ozcaar.invirtual.draft.dto.read.DraftReadDTO;
import com.ozcaar.invirtual.draft.dto.update.DraftUpdateDTO;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;

public interface DraftApiDoc {

    @Operation(summary = "Crear borrador",
        description = """
            Crea el único borrador del usuario autenticado con el plan elegido. El tipo de evento y la plantilla
            son opcionales. Elige la versión de configuración al crear el borrador. En v2 puedes guardar datos comunes
            sin seleccionar tipo ni plantilla. Para añadir contenido específico selecciona un tipo con contrato
            de contenido y para añadir preferencias visuales elige una revisión compatible. Consulta los contratos
            y las opciones admitidas en los catálogos de tipos y plantillas. Puedes guardar datos parciales
            y completarlos antes de publicar o iniciar Checkout. Guardar el borrador no reserva ni consume derechos.
            """)
    @ApiResponses(value = {
        @ApiResponse(responseCode = "201", description = "Borrador creado",
            headers = @Header(name = "Location", description = "Ruta del borrador actual",
                schema = @Schema(type = "string", example = "/api/draft/current")),
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = DraftReadDTO.class))),
        @ApiResponse(responseCode = "400",
            description = "JSON inválido, errores de campos, selección incompatible, versión de configuración no admitida "
                    + "o configuración inválida para su versión, incluido el límite de 16 KiB exclusivo de v2",
            content = @Content(mediaType = "application/json",
                schema = @Schema(anyOf = { ApiError.class, ApiFieldsError.class }))),
        @ApiResponse(responseCode = "401", description = "Credenciales ausentes, inválidas o expiradas",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "404", description = "No se encontró el usuario, el plan, el tipo de invitación o la plantilla",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "409", description = "El usuario ya tiene un borrador",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    })
    ResponseEntity<DraftReadDTO> create(DraftCreateDTO dto);

    @Operation(summary = "Recuperar borrador actual",
        description = "Devuelve el borrador del usuario autenticado con la configuración guardada, sin completar las preferencias omitidas.")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Borrador actual del usuario",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = DraftReadDTO.class))),
        @ApiResponse(responseCode = "401", description = "Credenciales ausentes, inválidas o expiradas",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "404", description = "No se encontró el usuario o no tiene un borrador guardado",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    })
    DraftReadDTO getCurrent();

    @Operation(summary = "Reemplazar datos del borrador",
        description = """
            Requiere el identificador y la versión de concurrencia vigentes. Envía templateId con un UUID para seleccionar
            o conservar una plantilla, o con null para deseleccionarla. Puedes mantener una revisión retirada
            que ya pertenece al borrador. Para volver a seleccionarla debe estar disponible en el catálogo.

            Conserva el mismo schemaVersion y envía el objeto configuration completo que deseas guardar.
            Al retirar una selección puedes conservar sus bloques sin cambios u omitirlos para eliminarlos.
            Para editarlos, selecciona una referencia compatible. El servidor valida el contrato según el tipo y la revisión.
            Las preferencias omitidas quedan sin definir y se conservan los valores false explícitos.
            """)
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200", description = "Borrador actualizado",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = DraftReadDTO.class))),
        @ApiResponse(responseCode = "400",
            description = "JSON inválido, errores de campos, omisión de templateId, selección incompatible, "
                    + "cambio de schemaVersion o configuración inválida para la versión del borrador",
            content = @Content(mediaType = "application/json",
                schema = @Schema(anyOf = { ApiError.class, ApiFieldsError.class }))),
        @ApiResponse(responseCode = "401", description = "Credenciales ausentes, inválidas o expiradas",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "404",
            description = "No se encontró el usuario, su borrador, el plan, el tipo de invitación o la plantilla",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "409",
            description = "El identificador o la versión no coincide, el borrador cambió durante la actualización o hay un Checkout pendiente",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    })
    DraftReadDTO update(DraftUpdateDTO dto);

    @Operation(summary = "Descartar borrador", description = "Requiere draftId para identificar el borrador que se desea descartar.")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "204", description = "Borrador descartado o ya inexistente. Sin cuerpo.",
            content = @Content),
        @ApiResponse(responseCode = "400", description = "El parámetro draftId está ausente o no es un UUID válido",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "401", description = "Credenciales ausentes, inválidas o expiradas",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "404", description = "No se encontró el usuario autenticado",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "409", description = "El borrador actual es otro, cambió durante el descarte o tiene un Checkout pendiente",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    })
    ResponseEntity<Void> delete(UUID draftId);

    @Operation(summary = "Publicar el borrador persistido",
        description = """
            Publica la versión guardada del borrador en modalidad DEMO o ENTITLEMENT sin iniciar un pago.
            Se requieren nombre, identificador del enlace, plan, tipo de evento activo y una revisión de plantilla
            compatible y admitida para publicación. Conservar una revisión en el borrador no garantiza que admita
            nuevas publicaciones. La configuración debe cumplir los requisitos de la revisión seleccionada.

            Una sección se muestra si la revisión la soporta, el servidor la autoriza y la preferencia resuelta
            la habilita. Solo las preferencias omitidas heredan valores iniciales. Se respeta false explícito.
            El servidor determina el cupo y la vigencia según la modalidad y el derecho utilizado. Repetir la solicitud
            con el mismo borrador, versión y modalidad devuelve la publicación original.
            """)
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200",
            description = "Reintento con el mismo draftId, versión y modalidad. Devuelve la invitación original con replayed=true, sin renovar su vigencia ni consumir otro derecho.",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = DraftPublishReadDTO.class))),
        @ApiResponse(responseCode = "201", description = "Invitación publicada con replayed=false",
            headers = @Header(name = "Location", description = "Ruta de consulta de la invitación publicada",
                schema = @Schema(type = "string", example = "/invitation/2fdc4d6e-0599-4c69-a0c5-dc4b40307515")),
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = DraftPublishReadDTO.class))),
        @ApiResponse(responseCode = "400",
            description = """
                Solicitud ilegible, campos inválidos o borrador no publicable. Motivos en error.errortype:

                - `BAD_REQUEST`: el cuerpo no se pudo leer o hay errores de campos.
                - `PLAN_REQUIRED`, `TYPE_REQUIRED`, `TEMPLATE_REQUIRED`: falta la selección indicada.
                - `PLAN_INACTIVE`: un plan inactivo impide una demo o una publicación que requiere una compra nueva.
                - `TYPE_INACTIVE`: el tipo de invitación está desactivado.
                - `INVALID_NAME`, `INVALID_SLUG`: el nombre o el identificador del enlace no es válido.
                - `INVALID_CONFIGURATION`: datos del evento inválidos o incompletos, o configuración incompatible con la revisión.
                - `TEMPLATE_INCOMPATIBLE`: la revisión seleccionada no corresponde al plan o al tipo.
                - `TEMPLATE_SCHEMA_UNSUPPORTED`: la revisión no admite publicaciones nuevas o su esquema o valores iniciales son incompatibles.
                """,
            content = @Content(mediaType = "application/json",
                schema = @Schema(anyOf = { ApiError.class, ApiFieldsError.class }))),
        @ApiResponse(responseCode = "401", description = "Credenciales ausentes, inválidas o expiradas",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "404",
            description = "USER_NOT_FOUND si no se encuentra el usuario. DRAFT_NOT_FOUND si el borrador no existe o pertenece a otro usuario y no hay una publicación previa propia para ese identificador.",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "409",
            description = """
                La publicación no puede completarse. Motivos en error.errortype:

                - `DRAFT_CHANGED`: la versión enviada no coincide con la actual.
                - `PUBLICATION_REQUEST_MISMATCH`: el borrador ya se publicó con otra versión o modalidad.
                - `NAME_IN_USE`, `SLUG_IN_USE`: el nombre o el identificador del enlace ya está en uso por el usuario.
                - `DEMO_NOT_ELIGIBLE`: el usuario ya tiene otra demo activa y vigente.
                - `ENTITLEMENT_PLAN_MISMATCH`, `ENTITLEMENT_PLAN_UNKNOWN`: el derecho pertenece a otro plan o su plan no puede recuperarse.
                - `ENTITLEMENT_INVALID`: el derecho no está disponible o sus capacidades no son válidas.
                - `PAYMENT_REQUIRED`: falta un derecho para el plan activo. No se inicia ningún pago.
                - `CHECKOUT_IN_PROGRESS`: hay un Checkout pendiente que debe resolverse antes de publicar.
                """,
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "503",
            description = "PUBLICATION_DISABLED. La publicación no está disponible. También se rechazan los reintentos de publicaciones previas.",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    })
    ResponseEntity<DraftPublishReadDTO> publish(DraftPublishDTO dto);
}
