package io.github.ryzenix.postern.shared.error;

public class ConflictException extends DomainException {

    public ConflictException(String code, String message) {
        super(409, code, message);
    }
}