package dev.durableflow.engine;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.durableflow.definition.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The only class that changes task state. */
@Service
public class EngineService {
    private static final UUID TENANT = new UUID(0, 1); // dev only, until auth exists
    private final JdbcTemplate db;
    private final ObjectMapper json;

    private final String order;

    public EngineService(JdbcTemplate db, ObjectMapper json,
            @org.springframework.beans.factory.annotation.Value("${durableflow.policy:fifo}") String policy) {
        this.db = db;
        this.json = json;
        this.order = switch (policy) {
            case "fifo" -> "t.ready_at, t.id";
            // average time of past successful attempts; tasks with no history go first, to learn them
            case "shortest" -> """
                (SELECT avg(extract(epoch FROM a.ended_at-a.started_at)) FROM attempts a
                  JOIN task_runs p ON p.id=a.task_id JOIN runs pr ON pr.id=p.run_id
                  JOIN workflow_versions pv ON pv.id=pr.workflow_version_id
                  WHERE a.outcome='SUCCEEDED' AND p.node_key=t.node_key AND pv.name=
                    (SELECT name FROM workflow_versions WHERE id=r.workflow_version_id)) NULLS FIRST,
                t.ready_at, t.id""";
            default -> throw new IllegalArgumentException("unknown policy: " + policy);
        };
    }

    public record Claim(UUID taskId, String nodeKey, long token) {}

    @Transactional
    public UUID publish(Workflow w) throws JsonProcessingException {
        DagValidator.validate(w);
        UUID id = UUID.randomUUID();
        db.update("""
            INSERT INTO workflow_versions(id,tenant_id,name,version,definition)
            SELECT ?,?,?,coalesce(max(version),0)+1,?::jsonb FROM workflow_versions
            WHERE tenant_id=? AND name=?""",
            id, TENANT, w.name(), json.writeValueAsString(w), TENANT, w.name());
        return id;
    }

    @Transactional
    public UUID submit(UUID versionId, String idemKey) throws JsonProcessingException {
        String def = db.queryForObject("SELECT definition::text FROM workflow_versions WHERE id=? AND tenant_id=?",
            String.class, versionId, TENANT);
        UUID run = UUID.randomUUID();
        String hash = versionId.toString(); // add run inputs to the hash once they exist
        if (db.update("INSERT INTO runs(id,tenant_id,workflow_version_id,status,idem_key,request_hash) " +
                "VALUES (?,?,?,'RUNNING',?,?) ON CONFLICT DO NOTHING", run, TENANT, versionId, idemKey, hash) == 0) {
            var old = db.queryForMap("SELECT id,request_hash FROM runs WHERE tenant_id=? AND idem_key=?", TENANT, idemKey);
            if (!hash.equals(old.get("request_hash"))) throw new IllegalStateException("key reused with another body");
            return (UUID) old.get("id");
        }
        Workflow w = json.readValue(def, Workflow.class);
        Map<String, UUID> ids = new HashMap<>();
        for (var n : w.nodes()) {
            UUID id = UUID.randomUUID();
            ids.put(n.key(), id);
            db.update("INSERT INTO task_runs(id,tenant_id,run_id,node_key,status,remaining_deps,contract) VALUES (?,?,?,?,?,?,?)",
                id, TENANT, run, n.key(), n.deps().isEmpty() ? "READY" : "PENDING", n.deps().size(), n.contract());
        }
        for (var n : w.nodes())
            for (String d : n.deps()) db.update("INSERT INTO task_deps VALUES (?,?)", ids.get(d), ids.get(n.key()));
        event(run, "RUN_SUBMITTED");
        return run;
    }

    @Transactional
    public Optional<Claim> claim(UUID worker) {
        var claim = db.query(("""
            UPDATE task_runs SET status='LEASED', fencing_token=fencing_token+1, attempt_no=attempt_no+1,
              lease_owner=?, lease_expires_at=now()+interval '15 seconds'
            WHERE id=(SELECT t.id FROM task_runs t JOIN runs r ON r.id=t.run_id
              WHERE t.status='READY' AND r.status='RUNNING' ORDER BY %s FOR UPDATE OF t SKIP LOCKED LIMIT 1)
            RETURNING id,node_key,fencing_token""").formatted(order),
            (rs, i) -> new Claim(rs.getObject(1, UUID.class), rs.getString(2), rs.getLong(3)), worker)
            .stream().findFirst();
        claim.ifPresent(c -> db.update("INSERT INTO attempts(task_id,attempt_no,worker_id,token) " +
            "SELECT id,attempt_no,lease_owner,fencing_token FROM task_runs WHERE id=?", c.taskId()));
        return claim;
    }

    @Transactional
    public boolean start(UUID task, long token) {
        return db.update("UPDATE task_runs SET status='RUNNING' WHERE id=? AND status='LEASED' " +
            "AND fencing_token=? AND lease_expires_at>now()", task, token) == 1;
    }

    @Transactional
    public boolean complete(UUID task, long token, String outputRef) {
        var runs = db.queryForList("UPDATE task_runs SET status='SUCCEEDED', output_ref=? WHERE id=? " +
            "AND status='RUNNING' AND fencing_token=? AND lease_expires_at>now() RETURNING run_id",
            UUID.class, outputRef, task, token);
        if (runs.isEmpty()) return false; // stale or expired
        UUID run = runs.get(0);
        closeAttempt(task, token, "SUCCEEDED", null);
        for (UUID child : db.queryForList("SELECT child_id FROM task_deps WHERE parent_id=? ORDER BY child_id",
                UUID.class, task))
            db.update("UPDATE task_runs SET remaining_deps=remaining_deps-1, " +
                "status=CASE WHEN remaining_deps=1 THEN 'READY' ELSE status END WHERE id=?", child);
        event(run, "TASK_SUCCEEDED"); // locks the run row, so the check below cannot race
        db.update("UPDATE runs SET status='SUCCEEDED' WHERE id=? AND NOT EXISTS " +
            "(SELECT 1 FROM task_runs WHERE run_id=? AND status<>'SUCCEEDED')", run, run);
        return true;
    }

    @Transactional
    public boolean heartbeat(UUID task, long token) {
        return db.update("UPDATE task_runs SET lease_expires_at=now()+interval '15 seconds' WHERE id=? " +
            "AND status IN ('LEASED','RUNNING') AND fencing_token=? AND lease_expires_at>now()", task, token) == 1;
    }

    @Transactional
    public boolean fail(UUID task, long token, String error) {
        var rows = db.queryForList("SELECT run_id FROM task_runs WHERE id=? AND status='RUNNING' " +
            "AND fencing_token=? AND lease_expires_at>now() FOR UPDATE", UUID.class, task, token);
        if (rows.isEmpty()) return false;
        retryOrFail(task, rows.get(0), token, "FAILED", error);
        return true;
    }

    /** Recovers at most one expired lease per transaction, and releases due retries. */
    @Transactional
    public boolean sweepOne() {
        db.update("UPDATE task_runs SET status='READY' WHERE status='RETRY_WAIT' AND next_retry_at<=now()");
        var rows = db.queryForList("SELECT id,run_id,fencing_token FROM task_runs " +
            "WHERE status IN ('LEASED','RUNNING') AND lease_expires_at<=now() FOR UPDATE SKIP LOCKED LIMIT 1");
        if (rows.isEmpty()) return false;
        var r = rows.get(0);
        retryOrFail((UUID) r.get("id"), (UUID) r.get("run_id"), (Long) r.get("fencing_token"), "LEASE_EXPIRED", null);
        return true;
    }

    private void retryOrFail(UUID task, UUID run, long token, String outcome, String error) {
        closeAttempt(task, token, outcome, error);
        db.update("UPDATE effects SET state='UNKNOWN' WHERE task_id=? AND state='SENT'", task);
        // exponential backoff with jitter
        String status = db.queryForObject("""
            UPDATE task_runs SET
              status=CASE WHEN contract='none' AND status='RUNNING' THEN 'NEEDS_OPERATOR'
                          WHEN attempt_no<max_attempts THEN 'RETRY_WAIT' ELSE 'FAILED' END,
              next_retry_at=now()+(power(2,attempt_no-1)+random())*interval '1 second',
              lease_owner=NULL, lease_expires_at=NULL
            WHERE id=? RETURNING status""", String.class, task);
        event(run, "TASK_" + status);
        if (status.equals("FAILED")) db.update("UPDATE runs SET status='FAILED' WHERE id=?", run);
        if (status.equals("NEEDS_OPERATOR")) db.update("UPDATE runs SET status='BLOCKED' WHERE id=?", run);
    }

    private void closeAttempt(UUID task, long token, String outcome, String error) {
        db.update("UPDATE attempts SET ended_at=now(), outcome=?, error=? WHERE task_id=? AND token=?",
            outcome, error, task, token);
    }

    /** Locks the task if this token still holds it, and returns a key that is the same on every attempt. */
    @Transactional
    public Optional<String> lockLease(UUID task, long token) {
        return db.queryForList("SELECT run_id::text || ':' || node_key FROM task_runs WHERE id=? " +
            "AND status='RUNNING' AND fencing_token=? AND lease_expires_at>now() FOR UPDATE",
            String.class, task, token).stream().findFirst();
    }

    public String status(UUID run) {
        return db.queryForObject("SELECT status FROM runs WHERE id=? AND tenant_id=?", String.class, run, TENANT);
    }

    private void event(UUID run, String type) {
        Long seq = db.queryForObject("UPDATE runs SET event_seq=event_seq+1 WHERE id=? RETURNING event_seq", Long.class, run);
        db.update("INSERT INTO events(run_id,seq,type,payload) VALUES (?,?,?,'{}')", run, seq, type);
        db.update("INSERT INTO outbox(run_id,seq) VALUES (?,?)", run, seq);
    }
}
