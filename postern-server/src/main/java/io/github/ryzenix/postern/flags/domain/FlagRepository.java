package io.github.ryzenix.postern.flags.domain;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads and writes flags with plain SQL. Flags use JdbcClient and not JPA on purpose: the rules and
 * values are JSONB, and the optimistic locking in T3.4 is an explicit {@code UPDATE ... WHERE version = ?}
 * that should be visible in the code.
 */
@Repository
public class FlagRepository {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final String SELECT_FLAGS =
            "SELECT id, key, name, description, type, archived_at, version, created_at, updated_at FROM flags";

    private record FlagRow(
            UUID id,
            String key,
            String name,
            String description,
            FlagType type,
            Instant archivedAt,
            long version,
            Instant createdAt,
            Instant updatedAt) {}

    private record VariationRow(UUID flagId, VariationView view) {}

    private final JdbcClient jdbc;

    public FlagRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean existsByKey(UUID projectId, String flagKey) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM flags WHERE project_id = :project AND key = :key)")
                .param("project", projectId)
                .param("key", flagKey)
                .query(Boolean.class)
                .single();
    }

    /** @throws org.springframework.dao.DuplicateKeyException if the project already has a flag with this key */
    public void insertFlag(UUID flagId, UUID projectId, NewFlag flag) {
        jdbc.sql("INSERT INTO flags (id, project_id, key, name, description, type)"
                        + " VALUES (:id, :project, :key, :name, :description, :type)")
                .param("id", flagId)
                .param("project", projectId)
                .param("key", flag.key())
                .param("name", flag.name())
                .param("description", flag.description())
                .param("type", flag.type().name())
                .update();
    }

    /** Stores the variations in list order and returns their new ids by variation key. */
    public Map<String, UUID> insertVariations(UUID flagId, List<NewVariation> variations) {
        Map<String, UUID> ids = new LinkedHashMap<>();
        for (int position = 0; position < variations.size(); position++) {
            NewVariation variation = variations.get(position);
            UUID id = UUID.randomUUID();
            jdbc.sql("INSERT INTO variations (id, flag_id, key, position, name, value)"
                            + " VALUES (:id, :flag, :key, :position, :name, CAST(:value AS jsonb))")
                    .param("id", id)
                    .param("flag", flagId)
                    .param("key", variation.key())
                    .param("position", position)
                    .param("name", variation.name())
                    .param("value", variation.value().toString())
                    .update();
            ids.put(variation.key(), id);
        }
        return ids;
    }

    /** A new config is always disabled, has no rules and version 1: those are the column defaults. */
    public void insertConfig(
            UUID configId, UUID flagId, UUID environmentId, UUID offVariationId, String fallthroughJson) {
        jdbc.sql("INSERT INTO flag_configs (id, flag_id, environment_id, off_variation_id, fallthrough)"
                        + " VALUES (:id, :flag, :environment, :off, CAST(:fallthrough AS jsonb))")
                .param("id", configId)
                .param("flag", flagId)
                .param("environment", environmentId)
                .param("off", offVariationId)
                .param("fallthrough", fallthroughJson)
                .update();
    }
        /**
     * Changes the name and/or the description (null leaves a field alone) and bumps the version, but only if
     * the flag is still at {@code expectedVersion}. Returns false if nothing was changed: the version moved on,
     * or the flag is archived.
     */
    public boolean updateDetails(UUID flagId, long expectedVersion, String name, String description) {
        return jdbc.sql("UPDATE flags SET name = COALESCE(CAST(:name AS text), name),"
                                + " description = COALESCE(CAST(:description AS text), description),"
                                + " version = version + 1, updated_at = now()"
                                + " WHERE id = :id AND version = :version AND archived_at IS NULL")
                        .param("name", name)
                        .param("description", description)
                        .param("id", flagId)
                        .param("version", expectedVersion)
                        .update()
                == 1;
    }

    /** Archives an active flag at {@code expectedVersion} and bumps the version. False if nothing changed. */
    public boolean archive(UUID flagId, long expectedVersion) {
        return jdbc.sql("UPDATE flags SET archived_at = now(), version = version + 1, updated_at = now()"
                                + " WHERE id = :id AND version = :version AND archived_at IS NULL")
                        .param("id", flagId)
                        .param("version", expectedVersion)
                        .update()
                == 1;
    }

    public Optional<FlagView> find(UUID projectId, String flagKey) {
        List<FlagRow> rows = jdbc.sql(SELECT_FLAGS + " WHERE project_id = :project AND key = :key")
                .param("project", projectId)
                .param("key", flagKey)
                .query(FlagRepository::flagRow)
                .list();
        return withVariations(rows).stream().findFirst();
    }

    /** One page of a project's flags, ordered by key. Archived flags are left out unless asked for. */
    public Page<FlagView> list(UUID projectId, boolean includeArchived, Pageable pageable) {
        String where = " WHERE project_id = :project" + (includeArchived ? "" : " AND archived_at IS NULL");
        long total = jdbc.sql("SELECT count(*) FROM flags" + where)
                .param("project", projectId)
                .query(Long.class)
                .single();
        List<FlagRow> rows = jdbc.sql(SELECT_FLAGS + where + " ORDER BY key LIMIT :limit OFFSET :offset")
                .param("project", projectId)
                .param("limit", pageable.getPageSize())
                .param("offset", pageable.getOffset())
                .query(FlagRepository::flagRow)
                .list();
        return new PageImpl<>(withVariations(rows), pageable, total);
    }

    /** Loads the variations of all the given flags with one query, so a list is not one query per flag. */
    private List<FlagView> withVariations(List<FlagRow> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<VariationView>> byFlag = jdbc.sql(
                        "SELECT flag_id, key, name, CAST(value AS text) AS value_json FROM variations"
                                + " WHERE flag_id IN (:ids) ORDER BY flag_id, position")
                .param("ids", rows.stream().map(FlagRow::id).toList())
                .query(FlagRepository::variationRow)
                .list()
                .stream()
                .collect(Collectors.groupingBy(
                        VariationRow::flagId,
                        Collectors.mapping(VariationRow::view, Collectors.toCollection(ArrayList::new))));
        return rows.stream()
                .map(row -> new FlagView(
                        row.id(),
                        row.key(),
                        row.name(),
                        row.description(),
                        row.type(),
                        row.archivedAt(),
                        row.version(),
                        row.createdAt(),
                        row.updatedAt(),
                        List.copyOf(byFlag.getOrDefault(row.id(), List.of()))))
                .toList();
    }

    private static FlagRow flagRow(ResultSet rs, int rowNumber) throws SQLException {
        return new FlagRow(
                rs.getObject("id", UUID.class),
                rs.getString("key"),
                rs.getString("name"),
                rs.getString("description"),
                FlagType.valueOf(rs.getString("type")),
                instant(rs, "archived_at"),
                rs.getLong("version"),
                instant(rs, "created_at"),
                instant(rs, "updated_at"));
    }

    private static VariationRow variationRow(ResultSet rs, int rowNumber) throws SQLException {
        return new VariationRow(
                rs.getObject("flag_id", UUID.class),
                new VariationView(
                        rs.getString("key"), rs.getString("name"), JSON.readTree(rs.getString("value_json"))));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}