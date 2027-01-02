package io.github.ryzenix.postern.tenancy.domain;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Row locks on a project, so that changes to its set of environments and flags cannot miss each other. */
@Repository
public class ProjectLockRepository {

    private final JdbcClient jdbc;

    public ProjectLockRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Many holders at once, but never together with an exclusive holder. */
    public void lockShared(UUID projectId) {
        jdbc.sql("SELECT 1 FROM projects WHERE id = :id FOR SHARE")
                .param("id", projectId)
                .query(Integer.class)
                .list();
    }

    /** Waits for every other holder to finish and keeps the others out until this transaction ends. */
    public void lockExclusive(UUID projectId) {
        jdbc.sql("SELECT 1 FROM projects WHERE id = :id FOR UPDATE")
                .param("id", projectId)
                .query(Integer.class)
                .list();
    }
}