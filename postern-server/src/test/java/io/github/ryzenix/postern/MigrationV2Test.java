package io.github.ryzenix.postern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Checks that migration V2 makes the database itself refuse bad flag, variation and config data. */
@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MigrationV2Test {

    private static final String FALLTHROUGH = "{\"variation\": \"on\"}";

    @Autowired
    private JdbcClient jdbc;

    private UUID project;
    private UUID otherProject;
    private UUID environment;

    @BeforeEach
    void setUp() {
        UUID org = organization("acme");
        project = project(org, "web-store");
        otherProject = project(org, "api");
        environment = environment(project, "prod");
    }

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM flag_configs").update();
        jdbc.sql("DELETE FROM variations").update();
        jdbc.sql("DELETE FROM flags").update();
        jdbc.sql("DELETE FROM environments").update();
        jdbc.sql("DELETE FROM projects").update();
        jdbc.sql("DELETE FROM organizations").update();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Flag", "-flag", "a", "has space", "a.b", "flag!"})
    void flagKeyMustBeLowercaseAndUrlSafe(String badKey) {
        assertThatThrownBy(() -> flag(project, badKey, "BOOLEAN")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"new-checkout", "new_checkout", "ab", "42", "a1_b-2"})
    void flagKeyAcceptsValidValues(String goodKey) {
        flag(project, goodKey, "BOOLEAN");
        assertThat(count("flags")).isEqualTo(1L);
    }

    @Test
    void flagKeyCanBeAtMost63Characters() {
        flag(project, "a".repeat(63), "BOOLEAN");
        assertThatThrownBy(() -> flag(project, "b".repeat(64), "BOOLEAN"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void flagKeysAreUniqueInsideAProjectButNotAcrossProjects() {
        flag(project, "new-checkout", "BOOLEAN");
        flag(otherProject, "new-checkout", "BOOLEAN");
        assertThatThrownBy(() -> flag(project, "new-checkout", "BOOLEAN"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void flagTypeMustBeKnown() {
        assertThatThrownBy(() -> flag(project, "dated", "DATE")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"BOOLEAN", "STRING", "NUMBER", "JSON"})
    void flagTypeAcceptsTheFourTypes(String type) {
        flag(project, "typed", type);
        assertThat(count("flags")).isEqualTo(1L);
    }

    @Test
    void aNewFlagStartsAtVersionOneAndIsNotArchived() {
        UUID flag = flag(project, "new-checkout", "BOOLEAN");

        Map<String, Object> row = jdbc.sql("SELECT version, archived_at, description FROM flags WHERE id = :id")
                .param("id", flag)
                .query()
                .singleRow();

        assertThat(row.get("version")).isEqualTo(1L);
        assertThat(row.get("archived_at")).isNull();
        assertThat(row.get("description")).isEqualTo("");
    }

    @Test
    void variationKeysAreUniqueInsideAFlagButNotAcrossFlags() {
        UUID first = flag(project, "first", "BOOLEAN");
        UUID second = flag(project, "second", "BOOLEAN");
        variation(first, "on", 0, "true");
        variation(second, "on", 0, "true");
        assertThatThrownBy(() -> variation(first, "on", 1, "true")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void variationPositionsAreUniqueInsideAFlag() {
        UUID flag = flag(project, "new-checkout", "BOOLEAN");
        variation(flag, "on", 0, "true");
        assertThatThrownBy(() -> variation(flag, "off", 0, "false"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void variationPositionCannotBeNegative() {
        UUID flag = flag(project, "new-checkout", "BOOLEAN");
        assertThatThrownBy(() -> variation(flag, "on", -1, "true")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void variationNeedsAValue() {
        UUID flag = flag(project, "new-checkout", "BOOLEAN");
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO variations (id, flag_id, key, position, name, value)"
                                + " VALUES (:id, :flag, 'on', 0, 'On', NULL)")
                        .param("id", UUID.randomUUID())
                        .param("flag", flag)
                        .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aNewConfigIsDisabledWithNoRulesAndVersionOne() {
        UUID flag = flag(project, "new-checkout", "BOOLEAN");
        UUID off = variation(flag, "off", 0, "false");
        UUID config = config(flag, environment, off);

        Map<String, Object> row = jdbc.sql("SELECT enabled, rules::text AS rules, version FROM flag_configs WHERE id = :id")
                .param("id", config)
                .query()
                .singleRow();

        assertThat(row.get("enabled")).isEqualTo(false);
        assertThat(row.get("rules")).isEqualTo("[]");
        assertThat(row.get("version")).isEqualTo(1L);
    }

    @Test
    void aConfigNeedsAnExistingOffVariation() {
        UUID flag = flag(project, "new-checkout", "BOOLEAN");
        assertThatThrownBy(() -> config(flag, environment, UUID.randomUUID()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aConfigCannotUseAVariationOfAnotherFlag() {
        UUID flag = flag(project, "new-checkout", "BOOLEAN");
        UUID other = flag(project, "other", "BOOLEAN");
        UUID otherOff = variation(other, "off", 0, "false");
        assertThatThrownBy(() -> config(flag, environment, otherOff))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void thereIsOneConfigPerFlagAndEnvironment() {
        UUID flag = flag(project, "new-checkout", "BOOLEAN");
        UUID on = variation(flag, "on", 0, "true");
        UUID off = variation(flag, "off", 1, "false");
        config(flag, environment, off);
        assertThatThrownBy(() -> config(flag, environment, on)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "\"text\"", "5"})
    void configRulesMustBeAJsonArray(String notAnArray) {
        UUID flag = flag(project, "new-checkout", "BOOLEAN");
        UUID off = variation(flag, "off", 0, "false");
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO flag_configs (id, flag_id, environment_id, off_variation_id,"
                                + " rules, fallthrough) VALUES (:id, :flag, :env, :off, CAST(:rules AS jsonb),"
                                + " CAST(:fallthrough AS jsonb))")
                        .param("id", UUID.randomUUID())
                        .param("flag", flag)
                        .param("env", environment)
                        .param("off", off)
                        .param("rules", notAnArray)
                        .param("fallthrough", FALLTHROUGH)
                        .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "\"text\"", "5"})
    void configFallthroughMustBeAJsonObject(String notAnObject) {
        UUID flag = flag(project, "new-checkout", "BOOLEAN");
        UUID off = variation(flag, "off", 0, "false");
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO flag_configs (id, flag_id, environment_id, off_variation_id,"
                                + " fallthrough) VALUES (:id, :flag, :env, :off, CAST(:fallthrough AS jsonb))")
                        .param("id", UUID.randomUUID())
                        .param("flag", flag)
                        .param("env", environment)
                        .param("off", off)
                        .param("fallthrough", notAnObject)
                        .update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void aVariationUsedAsAnOffVariationCannotBeDeleted() {
        UUID flag = flag(project, "new-checkout", "BOOLEAN");
        UUID on = variation(flag, "on", 0, "true");
        UUID off = variation(flag, "off", 1, "false");
        config(flag, environment, off);

        jdbc.sql("DELETE FROM variations WHERE id = :id").param("id", on).update();
        assertThat(count("variations")).isEqualTo(1L);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM variations WHERE id = :id").param("id", off).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingAFlagRemovesItsVariationsAndConfigs() {
        UUID flag = flag(project, "new-checkout", "BOOLEAN");
        UUID off = variation(flag, "off", 0, "false");
        config(flag, environment, off);

        jdbc.sql("DELETE FROM flags WHERE id = :id").param("id", flag).update();

        assertThat(count("variations")).isZero();
        assertThat(count("flag_configs")).isZero();
    }

    @Test
    void deletingAnEnvironmentRemovesItsConfigsButKeepsTheFlag() {
        UUID flag = flag(project, "new-checkout", "BOOLEAN");
        UUID off = variation(flag, "off", 0, "false");
        config(flag, environment, off);

        jdbc.sql("DELETE FROM environments WHERE id = :id").param("id", environment).update();

        assertThat(count("flag_configs")).isZero();
        assertThat(count("flags")).isEqualTo(1L);
        assertThat(count("variations")).isEqualTo(1L);
    }

    @Test
    void deletingAProjectRemovesItsFlags() {
        flag(project, "new-checkout", "BOOLEAN");
        flag(otherProject, "kept", "BOOLEAN");

        jdbc.sql("DELETE FROM projects WHERE id = :id").param("id", project).update();

        assertThat(count("flags")).isEqualTo(1L);
    }

    @Test
    void theConfigsOfAnEnvironmentHaveAnIndex() {
        Long found = jdbc.sql("SELECT count(*) FROM pg_indexes WHERE indexname = 'ix_flag_configs_environment'")
                .query(Long.class)
                .single();
        assertThat(found).isEqualTo(1L);
    }

    private UUID organization(String slug) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO organizations (id, slug, name) VALUES (:id, :slug, 'Organization')")
                .param("id", id)
                .param("slug", slug)
                .update();
        return id;
    }

    private UUID project(UUID organization, String key) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO projects (id, organization_id, key, name) VALUES (:id, :org, :key, 'Project')")
                .param("id", id)
                .param("org", organization)
                .param("key", key)
                .update();
        return id;
    }

    private UUID environment(UUID project, String key) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO environments (id, project_id, key, name) VALUES (:id, :project, :key, 'Environment')")
                .param("id", id)
                .param("project", project)
                .param("key", key)
                .update();
        return id;
    }

    private UUID flag(UUID project, String key, String type) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO flags (id, project_id, key, name, type) VALUES (:id, :project, :key, 'Flag', :type)")
                .param("id", id)
                .param("project", project)
                .param("key", key)
                .param("type", type)
                .update();
        return id;
    }

    private UUID variation(UUID flag, String key, int position, String jsonValue) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO variations (id, flag_id, key, position, name, value)"
                        + " VALUES (:id, :flag, :key, :position, 'Variation', CAST(:value AS jsonb))")
                .param("id", id)
                .param("flag", flag)
                .param("key", key)
                .param("position", position)
                .param("value", jsonValue)
                .update();
        return id;
    }

    private UUID config(UUID flag, UUID environment, UUID offVariation) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO flag_configs (id, flag_id, environment_id, off_variation_id, fallthrough)"
                        + " VALUES (:id, :flag, :env, :off, CAST(:fallthrough AS jsonb))")
                .param("id", id)
                .param("flag", flag)
                .param("env", environment)
                .param("off", offVariation)
                .param("fallthrough", FALLTHROUGH)
                .update();
        return id;
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
    }
}