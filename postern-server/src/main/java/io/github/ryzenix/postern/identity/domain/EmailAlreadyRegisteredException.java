package io.github.ryzenix.postern.identity.domain;

import io.github.ryzenix.postern.shared.error.DomainException;

public class EmailAlreadyRegisteredException extends DomainException {

    public EmailAlreadyRegisteredException() {
        super(409, "EMAIL_ALREADY_REGISTERED", "An account with this email already exists.");
    }
}