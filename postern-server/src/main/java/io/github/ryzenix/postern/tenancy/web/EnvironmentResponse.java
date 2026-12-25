package io.github.ryzenix.postern.tenancy.web;

import io.github.ryzenix.postern.tenancy.domain.EnvironmentView;
import java.time.Instant;

public record EnvironmentResponse(String key, String name, long configVersion, Instant createdAt) {

    static EnvironmentResponse from(EnvironmentView view) {
        return new EnvironmentResponse(view.key(), view.name(), view.configVersion(), view.createdAt());
    }
}