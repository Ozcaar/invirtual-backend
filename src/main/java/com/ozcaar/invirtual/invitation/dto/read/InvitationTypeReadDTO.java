package com.ozcaar.invirtual.invitation.dto.read;

import io.swagger.v3.oas.annotations.media.Schema;

public record InvitationTypeReadDTO(Integer invitationTypeId, String name,
        @Schema(description = "Contrato de contenido admitido y versión de borrador aplicable, si están definidos.")
        ContentContract contentContract) {

    public record ContentContract(String code, int version, int configurationVersion) {
    }
}
