package io.github.ryzenix.postern.support;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Holds a database lock from the test, and waits until other statements are stuck behind a lock. */
public final class RowLocks {

    private RowLocks() {}

    /** Starts a transaction on its own connection and runs the locking statement. Commit or close releases it. */
    public static Connection hold(DataSource dataSource, String lockSql) throws SQLException {
        Connection connection = dataSource.getConnection();
        try {
            connection.setAutoCommit(false);
            try (Statement statement = connection.createStatement()) {
                statement.execute(lockSql);
            }
            return connection;
        } catch (SQLException | RuntimeException e) {
            connection.close();
            throw e;
        }
    }

    /** Waits (at most 20 seconds) until at least {@code expected} statements starting with the text wait on a lock. */
    public static void awaitBlocked(JdbcClient jdbc, String statementStart, int expected)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (System.nanoTime() < deadline) {
            long blocked = jdbc.sql("SELECT count(*) FROM pg_stat_activity WHERE datname = current_database()"
                            + " AND wait_event_type = 'Lock' AND query LIKE :start")
                    .param("start", statementStart + "%")
                    .query(Long.class)
                    .single();
            if (blocked >= expected) {
                return;
            }
            Thread.sleep(50);
        }
        throw new IllegalStateException(expected + " statements starting with '" + statementStart
                + "' did not end up waiting on a lock within 20 seconds.");
    }
}