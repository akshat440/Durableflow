package dev.durableflow;

import static org.junit.jupiter.api.Assertions.*;

import dev.durableflow.definition.Workflow;
import dev.durableflow.engine.EngineService;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest(properties = "durableflow.sweeper=false")
@Testcontainers
class RecoveryTest {
    @Container @ServiceConnection
    static PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:16");
    @Autowired EngineService engine;
    @Autowired JdbcTemplate jdbc;

    UUID submit(String key) throws Exception {
        var v = engine.publish(new Workflow(key, List.of(new Workflow.Node("A", List.of()))));
        return engine.submit(v, key);
    }

    void skipBackoff() {
        jdbc.update("UPDATE task_runs SET next_retry_at=now()-interval '1 second' WHERE status='RETRY_WAIT'");
        engine.sweepOne();
    }

    @Test
    void deadWorkerIsReplacedAndItsCommitRejected() throws Exception {
        var run = submit("takeover");
        var old = engine.claim(UUID.randomUUID()).orElseThrow();
        engine.start(old.taskId(), old.token());
        jdbc.update("UPDATE task_runs SET lease_expires_at=now()-interval '1 second'");
        assertTrue(engine.sweepOne());
        skipBackoff();
        var next = engine.claim(UUID.randomUUID()).orElseThrow();
        engine.start(next.taskId(), next.token());
        assertFalse(engine.heartbeat(old.taskId(), old.token()));
        assertFalse(engine.complete(old.taskId(), old.token(), "stale"));
        assertTrue(engine.complete(next.taskId(), next.token(), "ok"));
        assertEquals("SUCCEEDED", engine.status(run));
    }

    @Autowired dev.durableflow.effects.EffectService effects;

    @Test
    void retryDoesNotSendTheEffectAgain() throws Exception {
        submit("payment");
        var old = engine.claim(UUID.randomUUID()).orElseThrow();
        engine.start(old.taskId(), old.token());
        assertEquals("EXECUTE", effects.begin(old.taskId(), old.token(), "100").orElseThrow().decision());
        jdbc.update("UPDATE task_runs SET lease_expires_at=now()-interval '1 second' WHERE id=?", old.taskId());
        engine.sweepOne();
        skipBackoff();
        var next = engine.claim(UUID.randomUUID()).orElseThrow();
        engine.start(next.taskId(), next.token());
        assertEquals("QUERY", effects.begin(next.taskId(), next.token(), "100").orElseThrow().decision());
        assertFalse(effects.confirm(old.taskId(), old.token()));
        assertTrue(effects.confirm(next.taskId(), next.token()));
        engine.complete(next.taskId(), next.token(), "paid");
    }

    @Test
    void unsafeTaskIsNotRetriedAfterItsWorkerDies() throws Exception {
        var v = engine.publish(new Workflow("unsafe", List.of(new Workflow.Node("send", List.of(), "none"))));
        var run = engine.submit(v, "unsafe");
        var c = engine.claim(UUID.randomUUID()).orElseThrow();
        engine.start(c.taskId(), c.token());
        jdbc.update("UPDATE task_runs SET lease_expires_at=now()-interval '1 second' WHERE id=?", c.taskId());
        engine.sweepOne();
        skipBackoff();
        assertTrue(engine.claim(UUID.randomUUID()).isEmpty());
        assertEquals("BLOCKED", engine.status(run));
    }

    @Test
    void runFailsAfterThreeAttempts() throws Exception {
        var run = submit("poison");
        for (int i = 0; i < 3; i++) {
            var c = engine.claim(UUID.randomUUID()).orElseThrow();
            engine.start(c.taskId(), c.token());
            assertTrue(engine.fail(c.taskId(), c.token(), "boom"));
            skipBackoff();
        }
        assertTrue(engine.claim(UUID.randomUUID()).isEmpty());
        assertEquals("FAILED", engine.status(run));
    }
}
