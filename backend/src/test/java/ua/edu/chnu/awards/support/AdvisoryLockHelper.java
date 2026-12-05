package ua.edu.chnu.awards.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Starts several runs at once behind a transaction-scoped advisory lock held by the test, the way two application
 * instances meet on the same database.
 */
public final class AdvisoryLockHelper {

    private static final String LOCK = "select pg_advisory_xact_lock(hashtext(?))";
    private static final String WAITING = "select count(*) from pg_locks where locktype = 'advisory'"
        + " and not granted and objid::bigint = (hashtext(?)::bigint & 4294967295)";
    private static final Duration WAIT = Duration.ofSeconds(10);
    private static final Duration FINISH = Duration.ofSeconds(60);

    private AdvisoryLockHelper() {
    }

    /**
     * Holds the lock, starts the runs, checks that every run waits on the lock, then releases it and collects the
     * results.
     *
     * @param dataSource the application data source
     * @param key        the lock name, as the code passes it to hashtext
     * @param runs       the runs to start at once
     * @param <T>        result type
     * @return the results, in the order of the runs
     * @throws Exception when a run fails
     */
    public static <T> List<T> behindLock(DataSource dataSource, String key, List<Callable<T>> runs) throws Exception {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        ExecutorService pool = Executors.newFixedThreadPool(runs.size());
        try (Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            try (PreparedStatement lock = holder.prepareStatement(LOCK)) {
                lock.setString(1, key);
                lock.execute();
            }
            List<Future<T>> started = runs.stream().map(pool::submit).toList();
            Long waiting = Eventually.equalTo(() -> jdbc.queryForObject(WAITING, Long.class, key),
                (long) runs.size(), WAIT);
            assertThat(waiting).as("runs waiting on the %s lock", key).isEqualTo(runs.size());
            holder.commit();
            List<T> results = new ArrayList<>();
            for (Future<T> run : started) {
                results.add(run.get(FINISH.toSeconds(), TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
