package io.github.ryzenix.postern.shared.error;

/** 412: the version the caller read is no longer the current one. */
public final class StaleVersionException extends DomainException {

    private static final long serialVersionUID = 1L;

    public StaleVersionException() {
        super(412, "STALE_VERSION", "The resource was changed after you read it. Fetch it again and retry.");
    }
}