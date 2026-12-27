package io.github.ryzenix.postern.flags.domain;

import tools.jackson.databind.JsonNode;

/** One variation of a stored flag, as it is read back. */
public record VariationView(String key, String name, JsonNode value) {}