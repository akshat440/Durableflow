package dev.durableflow.api.rest;

import dev.durableflow.effects.EffectService;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1/worker")
public class EffectController {
    record Lease(long token) {}
    private final EffectService effects;
    private final JdbcTemplate db;

    public EffectController(EffectService effects, JdbcTemplate db) { this.effects = effects; this.db = db; }

    @PostMapping("/tasks/{id}/effect/begin")
    ResponseEntity<?> begin(@PathVariable UUID id, @RequestBody Lease l) {
        return effects.begin(id, l.token(), "amount=100").map(ResponseEntity::ok)
            .orElse(ResponseEntity.status(409).build());
    }

    @PostMapping("/tasks/{id}/effect/confirm")
    ResponseEntity<Void> confirm(@PathVariable UUID id, @RequestBody Lease l) {
        return ResponseEntity.status(effects.confirm(id, l.token()) ? 200 : 409).build();
    }

    // A stand-in bank that does NOT deduplicate, so only the ledger prevents double charges.
    @PostMapping("/fake-bank/{key}/charge")
    void charge(@PathVariable String key) { db.update("INSERT INTO fake_charges(effect_key) VALUES (?)", key); }

    @PostMapping("/fake-bank/{key}/count")
    String count(@PathVariable String key) {
        return String.valueOf(db.queryForObject("SELECT count(*) FROM fake_charges WHERE effect_key=?", Long.class, key));
    }
}
