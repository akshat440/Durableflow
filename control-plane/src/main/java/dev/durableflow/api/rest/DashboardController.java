package dev.durableflow.api.rest;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/** Read-only view for the live page. */
@RestController
public class DashboardController {
    private final JdbcTemplate db;

    public DashboardController(JdbcTemplate db) { this.db = db; }

    @GetMapping("/v1/dashboard")
    List<Map<String, Object>> dashboard() {
        var runs = db.queryForList("SELECT r.id, r.status FROM runs r JOIN events e " +
            "ON e.run_id=r.id AND e.seq=1 ORDER BY e.at DESC LIMIT 5");
        for (var run : runs) {
            run.put("tasks", db.queryForList(
                "SELECT node_key, status FROM task_runs WHERE run_id=? ORDER BY node_key", run.get("id")));
            run.put("attempts", db.queryForList(
                "SELECT t.node_key, a.token, left(a.worker_id::text,8) AS worker, " +
                "coalesce(a.outcome,'IN PROGRESS') AS outcome FROM attempts a " +
                "JOIN task_runs t ON t.id=a.task_id WHERE t.run_id=? ORDER BY a.started_at", run.get("id")));
            run.put("charges", db.queryForObject(
                "SELECT count(*) FROM fake_charges WHERE effect_key LIKE ?", Long.class, run.get("id") + ":%"));
        }
        return runs;
    }
}
