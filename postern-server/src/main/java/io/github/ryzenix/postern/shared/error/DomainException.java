package io.github.ryzenix.postern.shared.error;

/** Base class for expected business errors. Each carries a stable code and an HTTP status number. */
public abstract class DomainException extends RuntimeException {

    private final int status;
    private final String code;

    protected DomainException(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }
}