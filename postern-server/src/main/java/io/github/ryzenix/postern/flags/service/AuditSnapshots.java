package io.github.ryzenix.postern.flags.service;

import io.github.ryzenix.postern.flags.domain.ConfigView;
import io.github.ryzenix.postern.flags.domain.FlagView;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** The JSON text stored as the before and after state of an audit row. */
final class AuditSnapshots {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private AuditSnapshots() {}

    static String flag(FlagView flag) {
        ObjectNode node = JSON.createObjectNode();
        node.put("key", flag.key());
        node.put("name", flag.name());
        node.put("description", flag.description());
        node.put("type", flag.type().name());
        node.put("archived", flag.archivedAt() != null);
        node.put("version", flag.version());
        node.set("variations", JSON.valueToTree(flag.variations()));
        return node.toString();
    }

    static String config(ConfigView config) {
        ObjectNode node = JSON.createObjectNode();
        node.put("environment", config.environmentKey());
        node.put("enabled", config.enabled());
        node.put("offVariation", config.offVariationKey());
        node.set("rules", config.rules());
        node.set("fallthrough", config.fallthrough());
        node.put("version", config.version());
        return node.toString();
    }
}