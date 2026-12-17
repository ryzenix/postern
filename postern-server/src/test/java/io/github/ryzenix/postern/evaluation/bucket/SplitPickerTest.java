package io.github.ryzenix.postern.evaluation.bucket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class SplitPickerTest {

    @ParameterizedTest(name = "50/50 split: bucket {0} lands in split {1}")
    @CsvSource({"0, 0", "4999, 0", "5000, 1", "9999, 1"})
    void pickIndex_halfAndHalf_switchesExactlyAtTheBoundary(int bucket, int expectedIndex) {
        assertThat(SplitPicker.pickIndex(List.of(5_000, 5_000), bucket)).isEqualTo(expectedIndex);
    }

    @Test
    void pickIndex_singleSplitOwnsEveryBucket() {
        assertThat(SplitPicker.pickIndex(List.of(10_000), 0)).isZero();
        assertThat(SplitPicker.pickIndex(List.of(10_000), 9_999)).isZero();
    }

    @Test
    void pickIndex_neverPicksAZeroWeightSplit() {
        List<Integer> weights = List.of(2_500, 0, 7_500);
        assertThat(SplitPicker.pickIndex(weights, 2_499)).isEqualTo(0);
        assertThat(SplitPicker.pickIndex(weights, 2_500)).isEqualTo(2);
    }

    @Test
    void pickIndex_rejectsWeightsThatDoNotTotalTenThousand() {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> SplitPicker.pickIndex(List.of(5_000, 4_000), 0))
                .withMessageContaining("total 9000");
    }

    @ParameterizedTest(name = "bucket {0} is out of range")
    @ValueSource(ints = {-1, 10_000})
    void pickIndex_rejectsBucketsOutsideTheRange(int bucket) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> SplitPicker.pickIndex(List.of(5_000, 5_000), bucket))
                .withMessageContaining("between 0 and 9999");
    }
}