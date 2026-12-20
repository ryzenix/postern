package io.github.ryzenix.postern.evaluation.operator;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class SemVerTest {

    @Test
    void readsTheThreeNumbers() {
        var version = parse("2.3.1");

        assertThat(version.major()).isEqualTo(2);
        assertThat(version.minor()).isEqualTo(3);
        assertThat(version.patch()).isEqualTo(1);
        assertThat(version.preRelease()).isEmpty();
    }

    @Test
    void readsPreReleaseIdentifiersAndIgnoresBuildMetadata() {
        assertThat(parse("1.0.0-alpha.1+build.5").preRelease()).containsExactly("alpha", "1");
        assertThat(parse("1.0.0+first").compareTo(parse("1.0.0+second"))).isZero();
    }

    @Test
    void rejectsEverythingThatIsNotAVersion() {
        List<String> notVersions = List.of(
                "", "1", "1.2", "1.2.3.4", "01.2.3", "1.02.3", "1.2.03", "v1.2.3", " 1.2.3",
                "1.2.3-", "1.2.3-01", "1.2.3-a..b", "99999999999999999999.0.0");

        for (String text : notVersions) {
            assertThat(SemVer.parse(text)).as(text).isEmpty();
        }
        assertThat(SemVer.parse(42)).isEmpty();
        assertThat(SemVer.parse(null)).isEmpty();
    }

    @Test
    void ordersLikeTheSemVerSpecification() {
        List<String> ascending = List.of(
                "1.0.0-alpha", "1.0.0-alpha.1", "1.0.0-alpha.beta", "1.0.0-beta",
                "1.0.0-beta.2", "1.0.0-beta.11", "1.0.0-rc.1", "1.0.0");

        for (int i = 0; i + 1 < ascending.size(); i++) {
            SemVer lower = parse(ascending.get(i));
            SemVer higher = parse(ascending.get(i + 1));

            assertThat(lower.compareTo(higher)).as(ascending.get(i) + " < " + ascending.get(i + 1)).isNegative();
            assertThat(higher.compareTo(lower)).isPositive();
        }
    }

    @Test
    void comparesNumbersAsNumbersNotAsText() {
        assertThat(parse("1.9.0").compareTo(parse("1.10.0"))).isNegative();
        assertThat(parse("1.99.99").compareTo(parse("2.0.0"))).isNegative();
        assertThat(parse("2.0.0").compareTo(parse("2.0.0"))).isZero();
    }

    private static SemVer parse(String text) {
        return SemVer.parse(text).orElseThrow();
    }
}