package dev.durableflow.definition;

import java.util.List;

public record Workflow(String name, List<Node> nodes) {
    public record Node(String key, List<String> deps) {}
}
