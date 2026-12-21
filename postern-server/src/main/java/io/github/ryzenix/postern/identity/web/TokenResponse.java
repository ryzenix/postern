package io.github.ryzenix.postern.identity.web;

import io.github.ryzenix.postern.shared.security.IssuedToken;

public record TokenResponse(String accessToken, String tokenType, long expiresIn) {

    static TokenResponse from(IssuedToken token) {
        return new TokenResponse(token.value(), "Bearer", token.expiresInSeconds());
    }
}