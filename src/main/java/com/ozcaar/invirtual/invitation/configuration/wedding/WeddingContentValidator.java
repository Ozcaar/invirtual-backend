package com.ozcaar.invirtual.invitation.configuration.wedding;

import static com.ozcaar.invirtual.invitation.configuration.EventConfigurationService.validateText;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.ozcaar.invirtual.common.exception.global.GlobalBadRequestException;
import com.ozcaar.invirtual.invitation.configuration.EventConfigurationService;
import com.ozcaar.invirtual.invitation.configuration.EventContentValidator;
import com.ozcaar.invirtual.invitation.configuration.wedding.WeddingConfigurationV2.Wedding;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class WeddingContentValidator implements EventContentValidator {

    private final EventConfigurationService configurations;

    @Override
    public Contract contract() {
        return new Contract("WEDDING", 1);
    }

    @Override
    public Class<WeddingConfigurationV2> contentType() {
        return WeddingConfigurationV2.class;
    }

    @Override
    public void validate(JsonNode content, boolean publishing) {
        Wedding wedding = configurations.read(content, contentType()).wedding();
        validatePartial(wedding);
        if (publishing) requireComplete(wedding);
    }

    private void validatePartial(Wedding wedding) {
        if (wedding == null) return;
        validateText("wedding.introduction", wedding.introduction(), 2000);
        if (wedding.couple() == null) return;
        if (wedding.couple().isEmpty() || wedding.couple().size() > 2) {
            throw new GlobalBadRequestException("wedding.couple debe contener uno o dos nombres.");
        }
        for (String name : wedding.couple()) {
            validateText("wedding.couple", name, 100);
        }
    }

    private void requireComplete(Wedding wedding) {
        if (wedding == null || wedding.couple() == null || wedding.couple().size() != 2) {
            throw new GlobalBadRequestException("wedding.couple debe contener exactamente dos nombres.");
        }
    }
}
