package io.github.ryzenix.postern.tenancy.web;

import io.github.ryzenix.postern.tenancy.domain.ProjectView;
import java.time.Instant;

public record ProjectResponse(String key, String name, Instant createdAt) {

    static ProjectResponse from(ProjectView view) {
        return new ProjectResponse(view.key(), view.name(), view.createdAt());
    }
}