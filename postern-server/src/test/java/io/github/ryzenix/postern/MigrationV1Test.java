package io.github.ryzenix.postern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Checks that migration V1 makes the database itself refuse bad identity and tenancy data. */
@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MigrationV1Test {

    @Autowired
    private JdbcClient jdbc;

    @AfterEach
    void cleanUp() {
        jdbc.sql("DELETE FROM sdk_keys").update();
        jdbc.sql("DELETE FROM environments").update();
        jdbc.sql("DELETE FROM projects").update();
        jdbc.sql("DELETE FROM memberships").update();
        jdbc.sql("DELETE FROM organizations").update();
        jdbc.sql("DELETE FROM users").update();
    }

    @Test
    void emailIsUniqueIgnoringCase() {
        user("Ada@Example.com");
        assertThatThrownBy(() -> user("ada@example.COM")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Acme", "-acme", "a", "has space", "acme_corp"})
    void organizationSlugMustBeLowercaseAndUrlSafe(String badSlug) {
        assertThatThrownBy(() -> organization(badSlug)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"acme", "a1", "acme-co", "42"})
    void organizationSlugAcceptsValidValues(String goodSlug) {
        organization(goodSlug);
        assertThat(count("organizations")).isEqualTo(1);
    }

    @Test
    void organizationSlugCanBeAtMost63Characters() {
        organization("a".repeat(63));
        assertThatThrownBy(() -> organization("b".repeat(64))).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void organizationSlugsAreUnique() {
        organization("acme");
        assertThatThrownBy(() -> organization("acme")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void membershipRoleMustBeKnown() {
        UUID user = user("a@example.com");
        UUID org = organization("acme");
        assertThatThrownBy(() -> membership(user, org, "ADMIN")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void membershipAcceptsOwnerEditorAndViewer() {
        UUID org = organization("acme");
        membership(user("owner@example.com"), org, "OWNER");
        membership(user("editor@example.com"), org, "EDITOR");
        membership(user("viewer@example.com"), org, "VIEWER");
        assertThat(count("memberships")).isEqualTo(3);
    }

    @Test
    void aUserHasOnlyOneMembershipPerOrganization() {
        UUID user = user("a@example.com");
        UUID org = organization("acme");
        membership(user, org, "OWNER");
        assertThatThrownBy(() -> membership(user, org, "VIEWER")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void projectKeyIsUniqueOnlyWithinOneOrganization() {
        UUID first = organization("first-org");
        UUID second = organization("second-org");
        project(first, "web");
        project(second, "web");
        assertThatThrownBy(() -> project(first, "web")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void sdkKeyTypeMustBeServerOrClient() {
        UUID env = environment(project(organization("acme"), "web"), "production");
        sdkKey(env, "SERVER", "hash-1");
        sdkKey(env, "CLIENT", "hash-2");
        assertThatThrownBy(() -> sdkKey(env, "PUBLIC", "hash-3")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void sdkKeyHashIsUnique() {
        UUID env = environment(project(organization("acme"), "web"), "production");
        sdkKey(env, "SERVER", "same-hash");
        assertThatThrownBy(() -> sdkKey(env, "CLIENT", "same-hash")).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void environmentStartsAtConfigVersionZero() {
        UUID env = environment(project(organization("acme"), "web"), "production");
        Long version = jdbc.sql("SELECT config_version FROM environments WHERE id = ?")
                .params(env)
                .query(Long.class)
                .single();
        assertThat(version).isZero();
    }

    @Test
    void deletingAnOrganizationRemovesEverythingBelowItButNotTheUser() {
        UUID user = user("a@example.com");
        UUID org = organization("acme");
        membership(user, org, "OWNER");
        UUID env = environment(project(org, "web"), "production");
        sdkKey(env, "SERVER", "hash-1");

        jdbc.sql("DELETE FROM organizations WHERE id = ?").params(org).update();

        assertThat(count("memberships")).isZero();
        assertThat(count("projects")).isZero();
        assertThat(count("environments")).isZero();
        assertThat(count("sdk_keys")).isZero();
        assertThat(count("users")).isEqualTo(1);
    }

    @Test
    void deletingAUserRemovesTheirMembershipsButNotTheOrganization() {
        UUID user = user("a@example.com");
        UUID org = organization("acme");
        membership(user, org, "OWNER");

        jdbc.sql("DELETE FROM users WHERE id = ?").params(user).update();

        assertThat(count("memberships")).isZero();
        assertThat(count("organizations")).isEqualTo(1);
    }

    private UUID user(String email) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO users (id, email, password_hash, display_name) VALUES (?, ?, ?, ?)")
                .params(id, email, "hash", "Test User")
                .update();
        return id;
    }

    private UUID organization(String slug) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO organizations (id, slug, name) VALUES (?, ?, ?)")
                .params(id, slug, "Test Org")
                .update();
        return id;
    }

    private void membership(UUID userId, UUID organizationId, String role) {
        jdbc.sql("INSERT INTO memberships (user_id, organization_id, role) VALUES (?, ?, ?)")
                .params(userId, organizationId, role)
                .update();
    }

    private UUID project(UUID organizationId, String key) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO projects (id, organization_id, key, name) VALUES (?, ?, ?, ?)")
                .params(id, organizationId, key, "Test Project")
                .update();
        return id;
    }

    private UUID environment(UUID projectId, String key) {
        UUID id = UUID.randomUUID();
        jdbc.sql("INSERT INTO environments (id, project_id, key, name) VALUES (?, ?, ?, ?)")
                .params(id, projectId, key, "Test Environment")
                .update();
        return id;
    }

    private void sdkKey(UUID environmentId, String type, String hash) {
        jdbc.sql("INSERT INTO sdk_keys (id, environment_id, type, name, key_prefix, key_hash) VALUES (?, ?, ?, ?, ?, ?)")
                .params(UUID.randomUUID(), environmentId, type, "Test Key", "sdk-test", hash)
                .update();
    }

    private long count(String table) {
        return jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
    }
}