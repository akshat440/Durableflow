package dev.durableflow;

import static org.junit.jupiter.api.Assertions.*;

import dev.durableflow.definition.Workflow;
import dev.durableflow.engine.EngineService;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(properties = "durableflow.sweeper=false")
@Testcontainers
class ChaosTest {
    @Container @ServiceConnection
    static PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:16");
    @Autowired EngineService engine;
    @Autowired JdbcTemplate jdbc;

    int count(String sql) { return jdbc.queryForObject(sql, Integer.class); }

    @Test
    void noStaleCommitIsAccepted() throws Exception {
        var v = engine.publish(new Workflow("chaos", List.of(new Workflow.Node("A", List.of()))));
        for (int i = 0; i < 300; i++) engine.submit(v, "chaos-" + i);
        jdbc.update("UPDATE task_runs SET max_attempts=1000");

        var faults = new AtomicInteger();
        var accepted = new AtomicInteger();
        var dead = new ConcurrentLinkedQueue<EngineService.Claim>();
        long deadline = System.currentTimeMillis() + 180_000;
        Callable<Void> worker = () -> {
            var me = UUID.randomUUID();
            while (System.currentTimeMillis() < deadline
                    && count("SELECT count(*) FROM task_runs WHERE status<>'SUCCEEDED'") > 0) {
                try {
                    jdbc.update("UPDATE task_runs SET next_retry_at=now()-interval '1 second' WHERE status='RETRY_WAIT'");
                    engine.sweepOne();
                    var claim = engine.claim(me);
                    if (claim.isEmpty()) continue;
                    var c = claim.get();
                    if (!engine.start(c.taskId(), c.token())) continue;
                    if (ThreadLocalRandom.current().nextDouble() < 0.8 && faults.getAndIncrement() < 1000) {
                        jdbc.update("UPDATE task_runs SET lease_expires_at=now()-interval '1 second' WHERE id=?", c.taskId());
                        dead.add(c);
                        continue;
                    }
                    var zombie = dead.poll();
                    if (zombie != null && engine.complete(zombie.taskId(), zombie.token(), "stale")) accepted.incrementAndGet();
                    engine.complete(c.taskId(), c.token(), "ok");
                } catch (org.springframework.dao.ConcurrencyFailureException e) {
                    // deadlock victim: the lease expires and the task is retried
                }
            }
            return null;
        };
        var pool = Executors.newFixedThreadPool(8);
        for (var f : pool.invokeAll(Collections.nCopies(8, worker))) f.get();
        pool.shutdown();
        for (var z : dead) if (engine.complete(z.taskId(), z.token(), "stale")) accepted.incrementAndGet();

        System.out.println("CHAOS faults=" + Math.min(faults.get(), 1000) + " staleAccepted=" + accepted.get());
        assertEquals(0, accepted.get());
        assertEquals(0, count("SELECT count(*) FROM task_runs WHERE status<>'SUCCEEDED'"));
        assertEquals(0, count("SELECT count(*) FROM task_runs WHERE output_ref='stale'"));
        assertEquals(300, count("SELECT count(*) FROM attempts WHERE outcome='SUCCEEDED'"));
    }
}
