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
            Crea el borrador del usuario autenticado con un plan seleccionado. El tipo y la plantilla son opcionales.
            Si se omite configuration se guarda {}. La versión de configuración se elige al crear el borrador.

            - schemaVersion 1 (predeterminada) admite un objeto JSON libre.
            - schemaVersion 2 admite un objeto parcial EventConfigurationV2, incluso {}, de hasta 16 KiB de JSON
              compacto UTF-8. Todos los campos son opcionales. Se rechazan propiedades desconocidas y valores null.
              Si se envían startsAt y timeZone, la hora y su desplazamiento deben ser válidos en esa zona.

            Para Wedding Editorial r1 elige schemaVersion 2 desde la creación. La configuración puede estar incompleta
            hasta publicar o iniciar Checkout. La publicación v1 está reservada a revisiones históricas reconocidas.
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
        description = "Devuelve el borrador del usuario autenticado con su configuración original v1 o v2. "
                + "No migra versiones ni completa preferencias omitidas.")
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
            o conservar una plantilla, o con null para deseleccionarla.

            Envía el mismo schemaVersion del borrador y el objeto configuration completo que deseas conservar.
            No se permiten cambios de v1 a v2 ni de v2 a v1. En v1 se admite un objeto libre. En v2 se aplican
            las mismas reglas de creación, incluido el límite de 16 KiB. Por ejemplo, {"sections":{"location":false}}
            desactiva la ubicación y deja countdown sin definir. Las preferencias omitidas no se recuperan del valor anterior.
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
            Publica con la modalidad explícita DEMO o ENTITLEMENT sin iniciar un pago. El servidor determina
            las capacidades efectivas. La cuenta regresiva y la ubicación están disponibles en ambas modalidades v2.

            WEDDING_EDITORIAL revisión 1, esquema de plantilla 1, requiere configuración de evento v2.
            Indica event.startsAt con desplazamiento, event.timeZone compatible, event.city y dos nombres en
            wedding.couple. wedding.introduction es opcional. La revisión debe definir appearance.accent,
            sections.countdown y sections.location. Solo se heredan las preferencias omitidas. Se respeta false.
            Si la ubicación queda habilitada, se requieren event.venue.name y event.venue.address.
            El recinto se conserva en la configuración privada incluso cuando la ubicación está oculta.

            La publicación v1 solo admite configuration igual a {} con OSC15_TEMP_VALIDATION_20261119,
            revisión 1 y esquema de plantilla 1. Las revisiones desconocidas se rechazan.

            Requiere app.draft-publication.enabled=true. La publicación está deshabilitada por defecto y,
            en ese estado, una solicitud válida devuelve 503 incluso si coincide con una publicación anterior.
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
                - `TEMPLATE_SCHEMA_UNSUPPORTED`: revisión, esquema de plantilla o valores iniciales incompatibles con la configuración.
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
            description = "PUBLICATION_DISABLED. La publicación sigue deshabilitada y la solicitud no realiza escrituras de publicación.",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    })
    ResponseEntity<DraftPublishReadDTO> publish(DraftPublishDTO dto);
}
