package dev.durableflow.definition;

import java.util.List;

public record Workflow(String name, List<Node> nodes) {
    /** contract: idempotent (safe to repeat), queryable (check first), none (never repeat blindly). */
    public record Node(String key, List<String> deps, String contract) {
        public Node { if (contract == null) contract = "idempotent"; }
        public Node(String key, List<String> deps) { this(key, deps, null); }
    }
}
