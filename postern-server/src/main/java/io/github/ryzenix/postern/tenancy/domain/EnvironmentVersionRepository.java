package io.github.ryzenix.postern.tenancy.domain;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Moves the config version of environments forward, with plain SQL so the database does the counting. */
@Repository
public class EnvironmentVersionRepository {

    private final JdbcClient jdbc;

    public EnvironmentVersionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Adds one to the config version of one environment. */
    public void bump(UUID environmentId) {
        jdbc.sql("UPDATE environments SET config_version = config_version + 1 WHERE id = :id")
                .param("id", environmentId)
                .update();
    }

    /** Adds one to the config version of every environment of the project. */
    public void bumpAll(UUID projectId) {
        jdbc.sql("UPDATE environments SET config_version = config_version + 1 WHERE project_id = :project")
                .param("project", projectId)
                .update();
    }
}