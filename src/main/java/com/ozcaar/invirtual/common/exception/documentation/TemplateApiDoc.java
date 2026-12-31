package com.ozcaar.invirtual.common.exception.documentation;

import java.util.List;

import com.ozcaar.invirtual.common.exception.global.ApiError;
import com.ozcaar.invirtual.template.dto.read.TemplateReadDTO;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;

public interface TemplateApiDoc {

    @Operation(summary = "Consultar plantillas disponibles",
        description = """
            Indica planCode y, si ya elegiste tipo de evento, invitationTypeId. Cada revisión incluye los tipos
            compatibles, las versiones de configuración del borrador admitidas y las opciones visuales disponibles.
            Usa visualContract para interpretar visualOptions e initialConfiguration. El campo schemaVersion de la
            plantilla identifica su esquema visual. El servidor vuelve a comprobar la selección por identificador.
            El catálogo muestra revisiones disponibles para nuevas selecciones. Una revisión conservada en un
            borrador puede estar ausente de esta lista. Las preferencias visuales no otorgan permisos de uso.
            """)
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200",
            description = "Revisiones activas compatibles, ordenadas por posición, nombre y código. La lista puede estar vacía.",
            content = @Content(mediaType = "application/json",
                array = @ArraySchema(schema = @Schema(implementation = TemplateReadDTO.class)))),
        @ApiResponse(responseCode = "400",
            description = "planCode ausente, filtros inválidos, tipo desactivado o plan desactivado que no corresponde al borrador actual ni al derecho pendiente del usuario",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "401", description = "Credenciales ausentes, inválidas o expiradas",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "404", description = "No se encontró el usuario, el plan o el tipo de invitación",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    })
    List<TemplateReadDTO> list(String planCode, Integer invitationTypeId);
}
