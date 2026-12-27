package dev.durableflow.api.rest;

import dev.durableflow.definition.Workflow;
import dev.durableflow.engine.EngineService;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1")
public class WorkflowController {
    private final EngineService engine;

    public WorkflowController(EngineService engine) { this.engine = engine; }

    @PostMapping("/workflows")
    Map<String, UUID> publish(@RequestBody Workflow w) throws Exception {
        return Map.of("versionId", engine.publish(w));
    }

    @PostMapping("/workflows/{id}/runs")
    Map<String, UUID> submit(@PathVariable UUID id, @RequestHeader("Idempotency-Key") String key) throws Exception {
        return Map.of("runId", engine.submit(id, key));
    }

    @GetMapping("/runs/{id}")
    Map<String, String> run(@PathVariable UUID id) { return Map.of("status", engine.status(id)); }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail invalid(Exception e) { return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage()); }

    @ExceptionHandler(IllegalStateException.class)
    ProblemDetail conflict(Exception e) { return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage()); }
}
