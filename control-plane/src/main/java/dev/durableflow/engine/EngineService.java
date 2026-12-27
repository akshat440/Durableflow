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

    public EngineService(JdbcTemplate db, ObjectMapper json) { this.db = db; this.json = json; }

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
            db.update("INSERT INTO task_runs(id,tenant_id,run_id,node_key,status,remaining_deps) VALUES (?,?,?,?,?,?)",
                id, TENANT, run, n.key(), n.deps().isEmpty() ? "READY" : "PENDING", n.deps().size());
        }
        for (var n : w.nodes())
            for (String d : n.deps()) db.update("INSERT INTO task_deps VALUES (?,?)", ids.get(d), ids.get(n.key()));
        event(run, "RUN_SUBMITTED");
        return run;
    }

    @Transactional
    public Optional<Claim> claim(UUID worker) {
        return db.query("""
            UPDATE task_runs SET status='LEASED', fencing_token=fencing_token+1, lease_owner=?,
              lease_expires_at=now()+interval '15 seconds'
            WHERE id=(SELECT id FROM task_runs WHERE status='READY' FOR UPDATE SKIP LOCKED LIMIT 1)
            RETURNING id,node_key,fencing_token""",
            (rs, i) -> new Claim(rs.getObject(1, UUID.class), rs.getString(2), rs.getLong(3)), worker)
            .stream().findFirst();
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
        for (UUID child : db.queryForList("SELECT child_id FROM task_deps WHERE parent_id=? ORDER BY child_id",
                UUID.class, task))
            db.update("UPDATE task_runs SET remaining_deps=remaining_deps-1, " +
                "status=CASE WHEN remaining_deps=1 THEN 'READY' ELSE status END WHERE id=?", child);
        event(run, "TASK_SUCCEEDED"); // locks the run row, so the check below cannot race
        db.update("UPDATE runs SET status='SUCCEEDED' WHERE id=? AND NOT EXISTS " +
            "(SELECT 1 FROM task_runs WHERE run_id=? AND status<>'SUCCEEDED')", run, run);
        return true;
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
