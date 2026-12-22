package io.github.ryzenix.postern.tenancy.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "projects")
public class Project {

    @Id
    private UUID id;

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    // Named projectKey in Java so it cannot be mistaken for the query language's KEY keyword.
    @Column(name = "key", nullable = false)
    private String projectKey;

    @Column(nullable = false)
    private String name;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Project() {
        // for JPA
    }

    public Project(UUID id, UUID organizationId, String projectKey, String name, Instant createdAt) {
        this.id = id;
        this.organizationId = organizationId;
        this.projectKey = projectKey;
        this.name = name;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public String getProjectKey() {
        return projectKey;
    }

    public String getName() {
        return name;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}