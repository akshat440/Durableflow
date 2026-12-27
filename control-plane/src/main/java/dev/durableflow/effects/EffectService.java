package dev.durableflow.effects;

import dev.durableflow.engine.EngineService;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EffectService {
    public record Decision(String decision, String key) {}
    private final JdbcTemplate db;
    private final EngineService engine;

    public EffectService(JdbcTemplate db, EngineService engine) { this.db = db; this.engine = engine; }

    /** Records intent before the side effect. Only the first caller is told to EXECUTE. */
    @Transactional
    public Optional<Decision> begin(UUID task, long token, String requestHash) {
        return engine.lockLease(task, token).map(key -> {
            if (db.update("INSERT INTO effects VALUES (?,?,?,'SENT') ON CONFLICT DO NOTHING",
                    key, task, requestHash) == 1) return new Decision("EXECUTE", key);
            var old = db.queryForMap("SELECT request_hash,state FROM effects WHERE effect_key=?", key);
            if (!requestHash.equals(old.get("request_hash")))
                throw new IllegalStateException("same effect key, different request");
            return new Decision("CONFIRMED".equals(old.get("state")) ? "SKIP" : "QUERY", key);
        });
    }

    @Transactional
    public boolean confirm(UUID task, long token) {
        return engine.lockLease(task, token)
            .map(key -> db.update("UPDATE effects SET state='CONFIRMED' WHERE effect_key=?", key) == 1)
            .orElse(false);
    }
}
