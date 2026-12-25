package io.github.ryzenix.postern.identity.domain;

import io.github.ryzenix.postern.shared.error.DomainException;

/** The one and only login failure: the message never says which half was wrong. */
public class InvalidCredentialsException extends DomainException {

    public InvalidCredentialsException() {
        super(401, "INVALID_CREDENTIALS", "Email or password is incorrect.");
    }
}