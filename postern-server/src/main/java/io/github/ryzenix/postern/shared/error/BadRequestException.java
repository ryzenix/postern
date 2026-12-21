package io.github.ryzenix.postern.shared.error;

/** The caller sent something we cannot accept. Each use gives its own stable code. */
public class BadRequestException extends DomainException {

    public BadRequestException(String code, String message) {
        super(400, code, message);
    }
}