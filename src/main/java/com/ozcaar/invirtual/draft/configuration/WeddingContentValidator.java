package com.ozcaar.invirtual.draft.configuration;

import static com.ozcaar.invirtual.draft.service.EventConfigurationService.validateText;

import org.springframework.stereotype.Component;

import com.ozcaar.invirtual.common.exception.global.GlobalBadRequestException;
import com.ozcaar.invirtual.draft.dto.configuration.WeddingConfigurationV2;

@Component
public class WeddingContentValidator {

    public void validatePartial(WeddingConfigurationV2 wedding) {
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

    public void requireComplete(WeddingConfigurationV2 wedding) {
        if (wedding == null || wedding.couple() == null || wedding.couple().size() != 2) {
            throw new GlobalBadRequestException("wedding.couple debe contener exactamente dos nombres.");
        }
    }
}
