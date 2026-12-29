package io.github.ryzenix.postern.shared.error;

/** One thing wrong with a request: where it is and what is wrong. */
public record ErrorDetail(String field, String message) {}