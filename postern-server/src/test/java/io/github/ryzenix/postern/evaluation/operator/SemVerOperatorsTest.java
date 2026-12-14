package io.github.ryzenix.postern.evaluation.operator;

import static io.github.ryzenix.postern.evaluation.operator.OperatorTestSupport.matches;
import static io.github.ryzenix.postern.evaluation.operator.OperatorTestSupport.outcome;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SemVerOperatorsTest {

    @Test
    void semverEqIgnoresBuildMetadata() {
        assertThat(matches("SEMVER_EQ", "2.1.0", "2.1.0")).isTrue();
        assertThat(matches("SEMVER_EQ", "2.1.0+build7", "2.1.0")).isTrue();
        assertThat(matches("SEMVER_EQ", "2.1.0", "2.1.1")).isFalse();
    }

    @Test
    void theComparisonsFollowSemVerPrecedence() {
        assertThat(matches("SEMVER_GTE", "2.1.0", "2.1.0")).isTrue();
        assertThat(matches("SEMVER_GTE", "2.10.0", "2.9.0")).isTrue();
        assertThat(matches("SEMVER_GT", "2.1.0", "2.1.0")).isFalse();
        assertThat(matches("SEMVER_LT", "1.9.9", "2.0.0")).isTrue();
        assertThat(matches("SEMVER_LTE", "2.0.0", "2.1.0")).isTrue();
        assertThat(matches("SEMVER_LTE", "2.2.0", "2.1.0")).isFalse();
    }

    @Test
    void aPreReleaseIsBelowItsRelease() {
        assertThat(matches("SEMVER_LT", "2.1.0-rc.1", "2.1.0")).isTrue();
        assertThat(matches("SEMVER_GT", "2.1.0-rc.1", "2.1.0")).isFalse();
        assertThat(matches("SEMVER_GTE", "2.1.0", "2.1.0-rc.1")).isTrue();
    }

    @Test
    void invalidVersionsAndMissingValuesAreNotApplicable() {
        assertThat(outcome("SEMVER_GTE", "not-a-version", "2.1.0")).isEqualTo(Outcome.NOT_APPLICABLE);
        assertThat(outcome("SEMVER_GTE", "2.1.0", "oops")).isEqualTo(Outcome.NOT_APPLICABLE);
        assertThat(outcome("SEMVER_GTE", 42, "2.1.0")).isEqualTo(Outcome.NOT_APPLICABLE);
        assertThat(outcome("SEMVER_GTE", null, "2.1.0")).isEqualTo(Outcome.NOT_APPLICABLE);
        assertThat(outcome("SEMVER_GTE", "2.1.0")).isEqualTo(Outcome.NOT_APPLICABLE);
    }
}