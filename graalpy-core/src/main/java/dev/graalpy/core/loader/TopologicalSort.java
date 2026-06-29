package dev.graalpy.core.loader;

import java.util.*;

/**
 * Kahn's algorithm topological sort for Python mod dependency ordering.
 *
 * <p>Given a list of {@link PythonModManifest}s, returns them ordered so that
 * a mod always appears <em>after</em> all its declared {@code python_mods}
 * dependencies. Mods with no dependencies sort first (stable relative order
 * within the same depth level).
 *
 * <p>Throws {@link CyclicDependencyException} if the dependency graph
 * contains a cycle, which would mean two mods mutually depend on each other.
 */
public final class TopologicalSort {

    private TopologicalSort() {}

    /**
     * @param manifests unordered list of all discovered Python mod manifests
     * @return ordered list, safe to load in sequence
     * @throws CyclicDependencyException if a dependency cycle is detected
     * @throws MissingDependencyException if a declared dependency mod id is not found
     */
    public static List<PythonModManifest> sort(List<PythonModManifest> manifests) {
        // Build id → manifest map
        Map<String, PythonModManifest> byId = new LinkedHashMap<>();
        for (PythonModManifest m : manifests) {
            byId.put(m.id, m);
        }

        // Validate: every declared dependency must be present
        for (PythonModManifest m : manifests) {
            for (String dep : m.pythonDependencies) {
                if (!byId.containsKey(dep)) {
                    throw new MissingDependencyException(
                            "Python mod '" + m.id + "' declares dependency '" + dep
                            + "' but no mod with that id was found.");
                }
            }
        }

        // Kahn's algorithm
        // in-degree: number of unresolved deps for each mod
        Map<String, Integer> inDegree = new LinkedHashMap<>();
        // adjacency: dep → list of mods that depend on dep
        Map<String, List<String>> adj = new LinkedHashMap<>();

        for (PythonModManifest m : manifests) {
            inDegree.putIfAbsent(m.id, 0);
            adj.putIfAbsent(m.id, new ArrayList<>());
            for (String dep : m.pythonDependencies) {
                adj.computeIfAbsent(dep, k -> new ArrayList<>()).add(m.id);
                inDegree.merge(m.id, 1, Integer::sum);
            }
        }

        // Start queue: all mods with no dependencies
        Queue<String> queue = new ArrayDeque<>();
        for (Map.Entry<String, Integer> e : inDegree.entrySet()) {
            if (e.getValue() == 0) queue.add(e.getKey());
        }

        List<PythonModManifest> sorted = new ArrayList<>(manifests.size());
        while (!queue.isEmpty()) {
            String id = queue.poll();
            sorted.add(byId.get(id));
            for (String dependent : adj.getOrDefault(id, List.of())) {
                int deg = inDegree.merge(dependent, -1, Integer::sum);
                if (deg == 0) queue.add(dependent);
            }
        }

        if (sorted.size() != manifests.size()) {
            // Some nodes were never dequeued — they're in a cycle
            Set<String> remaining = new LinkedHashSet<>(byId.keySet());
            sorted.forEach(m -> remaining.remove(m.id));
            throw new CyclicDependencyException(
                    "Cyclic dependency detected among Python mods: " + remaining);
        }

        return sorted;
    }

    public static final class CyclicDependencyException extends RuntimeException {
        public CyclicDependencyException(String msg) { super(msg); }
    }

    public static final class MissingDependencyException extends RuntimeException {
        public MissingDependencyException(String msg) { super(msg); }
    }
}
