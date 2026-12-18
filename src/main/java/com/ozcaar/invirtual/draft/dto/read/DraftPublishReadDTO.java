package com.ozcaar.invirtual.draft.dto.read;

import java.time.LocalDateTime;
import java.util.UUID;

import com.ozcaar.invirtual.draft.dto.create.DraftPublishDTO.Mode;

public record DraftPublishReadDTO(
        UUID invitationUuid,
        UUID draftId,
        Long version,
        Mode mode,
        boolean replayed,
        UUID templateId,
        LocalDateTime publishedAt,
        LocalDateTime limitDate,
        Capabilities capabilities) {

    public record Capabilities(int maxPeople, int durationDays) {
    }
}
