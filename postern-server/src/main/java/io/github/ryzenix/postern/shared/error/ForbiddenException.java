package io.github.ryzenix.postern.shared.error;

public class ForbiddenException extends DomainException {

    public ForbiddenException(String message) {
        super(403, "FORBIDDEN", message);
    }
}