package io.github.ryzenix.postern.tenancy.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RoleTest {

    @ParameterizedTest
    @CsvSource({
        "OWNER,OWNER,true", "OWNER,EDITOR,true", "OWNER,VIEWER,true",
        "EDITOR,OWNER,false", "EDITOR,EDITOR,true", "EDITOR,VIEWER,true",
        "VIEWER,OWNER,false", "VIEWER,EDITOR,false", "VIEWER,VIEWER,true"
    })
    void atLeastFollowsTheRanking(Role have, Role need, boolean expected) {
        assertThat(have.atLeast(need)).isEqualTo(expected);
    }
}