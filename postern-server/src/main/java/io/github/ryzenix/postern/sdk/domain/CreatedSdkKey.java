package io.github.ryzenix.postern.sdk.domain;

/** The result of creating a key: the stored view plus the full key, which exists only in this object. */
public record CreatedSdkKey(SdkKeyView key, String secret) {

    @Override
    public String toString() {
        return "CreatedSdkKey[key=" + key + ", secret=***]";
    }
}