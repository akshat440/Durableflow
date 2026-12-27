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

@SpringBootTest(properties = {"durableflow.policy=shortest", "durableflow.sweeper=false"})
@Testcontainers
class PolicyTest {
    @Container @ServiceConnection
    static PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:16");
    @Autowired EngineService engine;
    @Autowired JdbcTemplate jdbc;

    @Test
    void shortestTaskIsClaimedFirstOnceThereIsHistory() throws Exception {
        var v = engine.publish(new Workflow("mixed", List.of(
            new Workflow.Node("slow", List.of()), new Workflow.Node("fast", List.of()))));
        engine.submit(v, "first");
        for (int i = 0; i < 2; i++) {
            var c = engine.claim(UUID.randomUUID()).orElseThrow();
            engine.start(c.taskId(), c.token());
            if (c.nodeKey().equals("slow"))
                jdbc.update("UPDATE attempts SET started_at=now()-interval '20 seconds' WHERE task_id=?", c.taskId());
            engine.complete(c.taskId(), c.token(), "ok");
        }
        engine.submit(v, "second");
        assertEquals("fast", engine.claim(UUID.randomUUID()).orElseThrow().nodeKey());
    }
}
