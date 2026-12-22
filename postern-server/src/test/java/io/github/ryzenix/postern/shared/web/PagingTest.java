package io.github.ryzenix.postern.shared.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.ryzenix.postern.shared.error.BadRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.data.domain.Pageable;

class PagingTest {

    @ParameterizedTest
    @CsvSource({"-1,20", "0,0", "0,101", "0,-5"})
    void invalidValuesAreRejected(int page, int size) {
        assertThatThrownBy(() -> Paging.of(page, size))
                .isInstanceOfSatisfying(
                        BadRequestException.class, e -> assertThat(e.code()).isEqualTo("INVALID_PAGE"));
    }

    @Test
    void theLargestAllowedValuesPassThrough() {
        Pageable pageable = Paging.of(2, 100);

        assertThat(pageable.getPageNumber()).isEqualTo(2);
        assertThat(pageable.getPageSize()).isEqualTo(100);
    }
}