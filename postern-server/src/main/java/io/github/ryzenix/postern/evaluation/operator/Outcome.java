package io.github.ryzenix.postern.evaluation.operator;

/** The three possible answers of an operator. */
public enum Outcome {

    /** The comparison was made and the values match. */
    MATCH,

    /** The comparison was made and the values do not match. */
    NO_MATCH,

    /** The comparison could not be made: a missing attribute, a wrong type or unusable values. */
    NOT_APPLICABLE;

    static Outcome of(boolean matched) {
        return matched ? MATCH : NO_MATCH;
    }
}