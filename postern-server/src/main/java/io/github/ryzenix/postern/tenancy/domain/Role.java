package io.github.ryzenix.postern.tenancy.domain;

/** Roles rank in the order they are declared: VIEWER < EDITOR < OWNER. */
public enum Role {
    VIEWER,
    EDITOR,
    OWNER;

    public boolean atLeast(Role minimum) {
        return compareTo(minimum) >= 0;
    }
}