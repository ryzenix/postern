package io.github.ryzenix.postern.flags.domain;

import tools.jackson.databind.JsonNode;

/** One variation of a flag that is about to be created. Its position is its place in the list. */
public record NewVariation(String key, String name, JsonNode value) {}