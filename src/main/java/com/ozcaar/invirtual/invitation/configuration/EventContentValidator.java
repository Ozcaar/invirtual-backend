package com.ozcaar.invirtual.invitation.configuration;

import com.fasterxml.jackson.databind.JsonNode;

public interface EventContentValidator {

    record Contract(String code, int version) {
    }

    Contract contract();

    default int configurationVersion() {
        return 2;
    }

    Class<?> contentType();

    void validate(JsonNode content, boolean publishing);
}
