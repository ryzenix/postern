package io.github.ryzenix.postern.evaluation.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ServeTest {

    @Test
    void aFixedServeNeedsAVariationKey() {
        assertThat(new FixedServe("on").variationKey()).isEqualTo("on");
        assertThatThrownBy(() -> new FixedServe(" ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aSplitWeightMustBeBetweenZeroAndTenThousand() {
        assertThat(new Split("on", 0).weight()).isZero();
        assertThat(new Split("on", 10_000).weight()).isEqualTo(10_000);
        assertThatThrownBy(() -> new Split("on", -1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Split("on", 10_001)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aRolloutAcceptsWeightsThatAddUpToTenThousand() {
        var rollout = new RolloutServe(List.of(new Split("on", 2_000), new Split("off", 8_000)));

        assertThat(rollout.splits()).hasSize(2);
    }

    @Test
    void aRolloutRejectsWeightsThatDoNotAddUpToTenThousand() {
        assertThatThrownBy(() -> new RolloutServe(List.of(new Split("on", 2_000), new Split("off", 7_000))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("10000");
    }

    @Test
    void aRolloutNeedsAtLeastOneSplit() {
        assertThatThrownBy(() -> new RolloutServe(List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aRolloutKeepsItsOwnCopyOfTheSplits() {
        var splits = new ArrayList<>(List.of(new Split("on", 10_000)));
        var rollout = new RolloutServe(splits);

        splits.add(new Split("off", 5));

        assertThat(rollout.splits()).hasSize(1);
        assertThatThrownBy(() -> rollout.splits().add(new Split("off", 5)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void aSwitchOverServeHandlesBothKinds() {
        assertThat(describe(new FixedServe("on"))).isEqualTo("fixed on");
        assertThat(describe(new RolloutServe(List.of(new Split("on", 10_000))))).isEqualTo("rollout of 1");
    }

    // No default branch: the compiler checks that every kind of Serve is covered.
    private static String describe(Serve serve) {
        return switch (serve) {
            case FixedServe fixed -> "fixed " + fixed.variationKey();
            case RolloutServe rollout -> "rollout of " + rollout.splits().size();
        };
    }
}