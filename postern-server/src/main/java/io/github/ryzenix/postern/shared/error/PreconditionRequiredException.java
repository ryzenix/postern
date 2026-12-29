package io.github.ryzenix.postern.shared.error;

/** 428: the request must say which version it is changing, and it did not. */
public final class PreconditionRequiredException extends DomainException {

    private static final long serialVersionUID = 1L;

    public PreconditionRequiredException() {
        super(428, "IF_MATCH_REQUIRED",
                "Send the version you are changing in an If-Match header, such as If-Match: \"3\".");
    }
}