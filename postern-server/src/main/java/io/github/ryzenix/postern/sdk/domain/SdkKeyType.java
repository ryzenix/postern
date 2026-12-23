package io.github.ryzenix.postern.sdk.domain;

/**
 * SERVER keys may read the full config; CLIENT keys only evaluate, because they end up inside browsers and phones.
 */
public enum SdkKeyType {
    SERVER("pst_srv_"),
    CLIENT("pst_cli_");

    private final String tokenPrefix;

    SdkKeyType(String tokenPrefix) {
        this.tokenPrefix = tokenPrefix;
    }

    public String tokenPrefix() {
        return tokenPrefix;
    }
}