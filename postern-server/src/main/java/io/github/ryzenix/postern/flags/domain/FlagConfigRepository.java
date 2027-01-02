package io.github.ryzenix.postern.flags.domain;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** Reads and writes the per-environment config of a flag, with plain SQL like {@link FlagRepository}. */
@Repository
public class FlagConfigRepository {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Added to every change: an archived flag is read-only, and the database decides, so a race cannot slip by. */
    private static final String FLAG_IS_ACTIVE =
            " AND EXISTS (SELECT 1 FROM flags f WHERE f.id = :flag AND f.archived_at IS NULL)";

    private final JdbcClient jdbc;

    public FlagConfigRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<ConfigView> find(UUID flagId, UUID environmentId) {
        return jdbc.sql("SELECT c.id, e.key AS environment_key, c.enabled, v.key AS off_variation,"
                        + " CAST(c.rules AS text) AS rules_json, CAST(c.fallthrough AS text) AS fallthrough_json,"
                        + " c.version, c.updated_at"
                        + " FROM flag_configs c"
                        + " JOIN environments e ON e.id = c.environment_id"
                        + " JOIN variations v ON v.id = c.off_variation_id"
                        + " WHERE c.flag_id = :flag AND c.environment_id = :environment")
                .param("flag", flagId)
                .param("environment", environmentId)
                .query(FlagConfigRepository::row)
                .optional();
    }

    /**
     * Replaces the whole config and bumps its version, but only if it is still at {@code expectedVersion}.
     * False if nothing changed: the version moved on, or the flag is archived.
     */
    public boolean replace(UUID flagId, UUID environmentId, long expectedVersion, NewConfig config) {
        return jdbc.sql("UPDATE flag_configs SET enabled = :enabled,"
                                + " off_variation_id = (SELECT id FROM variations WHERE flag_id = :flag AND key = :off),"
                                + " rules = CAST(:rules AS jsonb), fallthrough = CAST(:fallthrough AS jsonb),"
                                + " version = version + 1, updated_at = now()"
                                + " WHERE flag_id = :flag AND environment_id = :environment AND version = :version"
                                + FLAG_IS_ACTIVE)
                        .param("enabled", config.enabled())
                        .param("flag", flagId)
                        .param("off", config.offVariationKey())
                        .param("rules", config.rulesJson())
                        .param("fallthrough", config.fallthroughJson())
                        .param("environment", environmentId)
                        .param("version", expectedVersion)
                        .update()
                == 1;
    }

    /**
     * Sets the switch and bumps the version, but only if the config is still at {@code expectedVersion}.
     * False if nothing changed: the config already had this state, the version moved on, or the flag is archived.
     */
    public boolean setEnabled(UUID flagId, UUID environmentId, boolean enabled, long expectedVersion) {
        return jdbc.sql("UPDATE flag_configs SET enabled = :enabled, version = version + 1, updated_at = now()"
                                + " WHERE flag_id = :flag AND environment_id = :environment AND enabled <> :enabled"
                                + " AND version = :version"
                                + FLAG_IS_ACTIVE)
                        .param("enabled", enabled)
                        .param("flag", flagId)
                        .param("environment", environmentId)
                        .param("version", expectedVersion)
                        .update()
                > 0;
    }
    /**
     * Gives the target environment a config for every flag that has one in the source environment. The new
     * configs are disabled, have no rules and version 1 (the column defaults), and keep the off variation and
     * fallthrough of the source. Returns how many were created.
     */
    public int copyAll(UUID sourceEnvironmentId, UUID targetEnvironmentId) {
        return jdbc.sql("INSERT INTO flag_configs (id, flag_id, environment_id, off_variation_id, fallthrough)"
                        + " SELECT gen_random_uuid(), c.flag_id, CAST(:target AS uuid), c.off_variation_id, c.fallthrough"
                        + " FROM flag_configs c WHERE c.environment_id = :source")
                .param("source", sourceEnvironmentId)
                .param("target", targetEnvironmentId)
                .update();
    }

    /** Deletes every config of an environment. */
    public int deleteAll(UUID environmentId) {
        return jdbc.sql("DELETE FROM flag_configs WHERE environment_id = :environment")
                .param("environment", environmentId)
                .update();
    }

    private static ConfigView row(ResultSet rs, int rowNumber) throws SQLException {
        return new ConfigView(
                rs.getObject("id", UUID.class),
                rs.getString("environment_key"),
                rs.getBoolean("enabled"),
                rs.getString("off_variation"),
                JSON.readTree(rs.getString("rules_json")),
                JSON.readTree(rs.getString("fallthrough_json")),
                rs.getLong("version"),
                rs.getObject("updated_at", OffsetDateTime.class).toInstant());
    }
}