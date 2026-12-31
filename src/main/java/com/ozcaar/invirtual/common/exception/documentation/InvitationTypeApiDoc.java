package com.ozcaar.invirtual.common.exception.documentation;

import java.util.List;

import com.ozcaar.invirtual.common.exception.global.ApiError;
import com.ozcaar.invirtual.invitation.dto.read.InvitationTypeReadDTO;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;

public interface InvitationTypeApiDoc {

    @Operation(summary = "Obtener tipos de invitación activos", description = "Devuelve los tipos activos y su contrato de contenido, cuando está disponible. "
            + "Usa configurationVersion para identificar la versión de configuración del borrador. "
            + "Sin contrato de contenido solo se admiten datos comunes del evento en v2.")
    @ApiResponses(value = {
        @ApiResponse(responseCode = "200",
            description = "Tipos de invitación activos, ordenados por nombre. La lista puede estar vacía.",
            content = @Content(mediaType = "application/json",
                array = @ArraySchema(schema = @Schema(implementation = InvitationTypeReadDTO.class)))),
        @ApiResponse(responseCode = "401", description = "Credenciales ausentes, inválidas o expiradas",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class))),
        @ApiResponse(responseCode = "500", description = "Error interno",
            content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class)))
    })
    List<InvitationTypeReadDTO> getInvitationTypes();
}
