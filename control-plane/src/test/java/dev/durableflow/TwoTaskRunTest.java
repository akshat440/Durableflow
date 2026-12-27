package dev.durableflow;

import static org.junit.jupiter.api.Assertions.*;

import dev.durableflow.definition.Workflow;
import dev.durableflow.engine.EngineService;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;

@SpringBootTest
@Testcontainers
class TwoTaskRunTest {
    @Container @ServiceConnection
    static PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:16");
    @Autowired EngineService engine;

    @Test
    void bRunsOnlyAfterA() throws Exception {
        var v = engine.publish(new Workflow("ab", List.of(
            new Workflow.Node("A", List.of()), new Workflow.Node("B", List.of("A")))));
        var run = engine.submit(v, "k1");
        assertEquals(run, engine.submit(v, "k1"));
        var worker = UUID.randomUUID();
        var a = engine.claim(worker).orElseThrow();
        assertEquals("A", a.nodeKey());
        assertTrue(engine.claim(worker).isEmpty());
        assertTrue(engine.start(a.taskId(), a.token()));
        assertFalse(engine.complete(a.taskId(), a.token() - 1, "stale"));
        assertTrue(engine.complete(a.taskId(), a.token(), "out-a"));
        var b = engine.claim(worker).orElseThrow();
        assertEquals("B", b.nodeKey());
        engine.start(b.taskId(), b.token());
        engine.complete(b.taskId(), b.token(), "out-b");
        assertEquals("SUCCEEDED", engine.status(run));
    }
}
