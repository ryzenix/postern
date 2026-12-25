package io.github.ryzenix.postern.tenancy.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "environments")
public class Environment {

    @Id
    private UUID id;

    @Column(name = "project_id", nullable = false)
    private UUID projectId;

    @Column(name = "key", nullable = false)
    private String environmentKey;

    @Column(nullable = false)
    private String name;

    @Column(name = "config_version", nullable = false)
    private long configVersion;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Environment() {
        // for JPA
    }

    public Environment(
            UUID id, UUID projectId, String environmentKey, String name, long configVersion, Instant createdAt) {
        this.id = id;
        this.projectId = projectId;
        this.environmentKey = environmentKey;
        this.name = name;
        this.configVersion = configVersion;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getProjectId() {
        return projectId;
    }

    public String getEnvironmentKey() {
        return environmentKey;
    }

    public String getName() {
        return name;
    }

    public long getConfigVersion() {
        return configVersion;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}