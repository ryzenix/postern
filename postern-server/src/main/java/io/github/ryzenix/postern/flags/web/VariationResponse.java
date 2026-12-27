package io.github.ryzenix.postern.flags.web;

import io.github.ryzenix.postern.flags.domain.VariationView;
import tools.jackson.databind.JsonNode;

public record VariationResponse(String key, String name, JsonNode value) {

    static VariationResponse from(VariationView view) {
        return new VariationResponse(view.key(), view.name(), view.value());
    }
}