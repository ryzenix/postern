package io.github.ryzenix.postern.flags.domain;

import tools.jackson.databind.JsonNode;

/** What kind of value a flag's variations hold. */
public enum FlagType {
    BOOLEAN,
    STRING,
    NUMBER,
    JSON;

    /** True if this is a value a variation of this type may hold. JSON accepts anything except null. */
    public boolean accepts(JsonNode value) {
        if (value == null || value.isNull()) {
            return false;
        }
        return switch (this) {
            case BOOLEAN -> value.isBoolean();
            case STRING -> value.isString();
            case NUMBER -> value.isNumber();
            case JSON -> true;
        };
    }
}