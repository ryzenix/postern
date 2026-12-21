package io.github.ryzenix.postern.shared.security;

/** A signed access token and how long it stays valid, in seconds. */
public record IssuedToken(String value, long expiresInSeconds) {}