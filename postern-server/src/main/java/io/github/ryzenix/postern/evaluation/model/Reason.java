package io.github.ryzenix.postern.evaluation.model;

/** Why an evaluation gave the answer it did. */
public sealed interface Reason {

    /** The flag is switched off, so the off variation was served. */
    record Off() implements Reason {}

    /** A targeting rule matched. */
    record RuleMatch(String ruleId) implements Reason {
        public RuleMatch {
            Checks.requireText(ruleId, "ruleId");
        }
    }

    /** No rule matched, so the fallthrough was served. */
    record Fallthrough() implements Reason {}

    /** Something went wrong; the code says what. */
    record Failure(String code) implements Reason {
        public Failure {
            Checks.requireText(code, "code");
        }
    }

    /** The name clients see: OFF, RULE_MATCH, FALLTHROUGH or ERROR. */
    default String kind() {
        return switch (this) {
            case Off _ -> "OFF";
            case RuleMatch _ -> "RULE_MATCH";
            case Fallthrough _ -> "FALLTHROUGH";
            case Failure _ -> "ERROR";
        };
    }
}