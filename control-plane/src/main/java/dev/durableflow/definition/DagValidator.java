package dev.durableflow.definition;

import java.util.*;

public final class DagValidator {
    public static void validate(Workflow w) {
        if (w == null || w.name() == null || w.nodes() == null || w.nodes().isEmpty() || w.nodes().size() > 1000)
            throw new IllegalArgumentException("need a name and 1-1000 nodes");
        Map<String, List<String>> deps = new LinkedHashMap<>();
        for (var n : w.nodes()) {
            if (n.key() == null || n.deps() == null || new HashSet<>(n.deps()).size() != n.deps().size()
                    || deps.put(n.key(), n.deps()) != null)
                throw new IllegalArgumentException("missing or duplicate key/deps: " + n.key());
        }
        for (var n : w.nodes())
            if (!Set.of("idempotent", "queryable", "none").contains(n.contract()))
                throw new IllegalArgumentException("unknown contract: " + n.contract());
        Set<String> done = new HashSet<>();
        for (String k : deps.keySet()) visit(k, deps, done, new ArrayList<>());
    }

    private static void visit(String k, Map<String, List<String>> deps, Set<String> done, List<String> path) {
        if (done.contains(k)) return;
        if (!deps.containsKey(k)) throw new IllegalArgumentException("unknown dependency: " + k);
        int at = path.indexOf(k);
        if (at >= 0) throw new IllegalArgumentException("cycle: " + path.subList(at, path.size()));
        path.add(k);
        for (String d : deps.get(k)) visit(d, deps, done, path);
        path.remove(path.size() - 1);
        done.add(k);
    }
}
