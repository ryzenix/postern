package io.github.ryzenix.postern.flags.service;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.ryzenix.postern.flags.domain.ConfigView;
import io.github.ryzenix.postern.flags.domain.FlagType;
import io.github.ryzenix.postern.flags.domain.FlagView;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class AuditSnapshotsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static FlagView flag(String description, Instant archivedAt) {
        return new FlagView(
                UUID.randomUUID(),
                "new-checkout",
                "New checkout",
                description,
                FlagType.BOOLEAN,
                archivedAt,
                3L,
                Instant.now(),
                Instant.now(),
                List.of());
    }

    @Test
    void aFlagSnapshotHasTheFieldsAnAuditorWantsToCompare() {
        JsonNode node = JSON.readTree(AuditSnapshots.flag(flag("Shows the new checkout", null)));

        assertThat(node.get("key").asString()).isEqualTo("new-checkout");
        assertThat(node.get("name").asString()).isEqualTo("New checkout");
        assertThat(node.get("description").asString()).isEqualTo("Shows the new checkout");
        assertThat(node.get("type").asString()).isEqualTo("BOOLEAN");
        assertThat(node.get("archived").booleanValue()).isFalse();
        assertThat(node.get("version").longValue()).isEqualTo(3L);
        assertThat(node.get("variations").isArray()).isTrue();
    }

    @Test
    void anArchivedFlagSaysSo() {
        JsonNode node = JSON.readTree(AuditSnapshots.flag(flag("x", Instant.now())));

        assertThat(node.get("archived").booleanValue()).isTrue();
    }

    @Test
    void aMissingDescriptionIsAJsonNull() {
        JsonNode node = JSON.readTree(AuditSnapshots.flag(flag(null, null)));

        assertThat(node.get("description").isNull()).isTrue();
    }

    @Test
    void aConfigSnapshotKeepsTheRulesAndFallthroughAsTheyAre() {
        JsonNode rules = JSON.readTree("[{\"id\": \"r1\"}]");
        JsonNode fallthrough = JSON.readTree("{\"variation\": \"on\"}");
        ConfigView config = new ConfigView(UUID.randomUUID(), "prod", true, "off", rules, fallthrough, 4L, Instant.now());

        JsonNode node = JSON.readTree(AuditSnapshots.config(config));

        assertThat(node.get("environment").asString()).isEqualTo("prod");
        assertThat(node.get("enabled").booleanValue()).isTrue();
        assertThat(node.get("offVariation").asString()).isEqualTo("off");
        assertThat(node.get("rules")).isEqualTo(rules);
        assertThat(node.get("fallthrough")).isEqualTo(fallthrough);
        assertThat(node.get("version").longValue()).isEqualTo(4L);
    }
}