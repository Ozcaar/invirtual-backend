package com.ozcaar.invirtual.draft.exception;

import org.springframework.http.HttpStatus;

import lombok.Getter;

@Getter
public class DraftPublicationException extends RuntimeException {

    private final HttpStatus status;
    private final String reason;

    public DraftPublicationException(HttpStatus status, String reason, String message) {
        super(message);
        this.status = status;
        this.reason = reason;
    }
}
