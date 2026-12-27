package dev.durableflow.api.rest;

import dev.durableflow.engine.EngineService;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1/worker")
public class WorkerController {
    record Lease(long token, String detail) {}
    private final EngineService engine;

    public WorkerController(EngineService engine) { this.engine = engine; }

    @PostMapping("/claim/{worker}")
    ResponseEntity<?> claim(@PathVariable UUID worker) {
        return engine.claim(worker).map(ResponseEntity::ok).orElse(ResponseEntity.noContent().build());
    }

    @PostMapping("/tasks/{id}/{action}")
    ResponseEntity<Void> act(@PathVariable UUID id, @PathVariable String action, @RequestBody Lease l) {
        boolean ok = switch (action) {
            case "start" -> engine.start(id, l.token());
            case "heartbeat" -> engine.heartbeat(id, l.token());
            case "complete" -> engine.complete(id, l.token(), l.detail());
            case "fail" -> engine.fail(id, l.token(), l.detail());
            default -> false;
        };
        return ResponseEntity.status(ok ? 200 : 409).build();
    }
}
