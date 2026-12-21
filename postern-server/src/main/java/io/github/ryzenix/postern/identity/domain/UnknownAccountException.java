package io.github.ryzenix.postern.identity.domain;

import io.github.ryzenix.postern.shared.error.DomainException;

/** The token is genuine, but the account it names is gone. */
public class UnknownAccountException extends DomainException {

    public UnknownAccountException() {
        super(401, "UNAUTHENTICATED", "The account for this token no longer exists.");
    }
}