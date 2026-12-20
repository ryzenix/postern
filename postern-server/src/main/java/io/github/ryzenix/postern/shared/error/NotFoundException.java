package io.github.ryzenix.postern.shared.error;

public class NotFoundException extends DomainException {

    public NotFoundException(String message) {
        super(404, "NOT_FOUND", message);
    }
}