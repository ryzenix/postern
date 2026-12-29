package io.github.ryzenix.postern.shared.error;

import java.util.List;

/** A 400 that carries a list of everything that is wrong, so the caller can fix it all at once. */
public final class ValidationFailedException extends DomainException {

    private static final long serialVersionUID = 1L;

    private final transient List<ErrorDetail> errors;

    public ValidationFailedException(String code, String message, List<ErrorDetail> errors) {
        super(400, code, message);
        this.errors = List.copyOf(errors);
    }

    public List<ErrorDetail> errors() {
        return errors;
    }
}