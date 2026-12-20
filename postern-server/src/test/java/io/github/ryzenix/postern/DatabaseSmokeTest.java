package io.github.ryzenix.postern;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.junit.jupiter.api.Tag;

@Tag("integration")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class DatabaseSmokeTest {

    @Autowired
    private JdbcClient jdbc;

    @Test
    void talksToPostgres17() {
        String version = jdbc.sql("SHOW server_version").query(String.class).single();
        assertThat(version).startsWith("17");
    }

    @Test
    void flywayHasCreatedItsHistoryTable() {
        Long tables = jdbc.sql(
                        "SELECT count(*) FROM information_schema.tables WHERE table_name = 'flyway_schema_history'")
                .query(Long.class)
                .single();
        assertThat(tables).isEqualTo(1L);
    }
}