package com.nexsys.marketplace.catalog.domain;

import com.nexsys.marketplace.shared.domain.DomainException;
import com.nexsys.marketplace.shared.domain.ErrorCode;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Grafo dirigido producto → producto de los bundles del tenant (WF-10): una arista P → Q significa que un
 * bundle de P contiene un SKU de Q. {@link #assertCanContain(UUID, UUID)} lanza {@code 422 BUNDLE_CYCLE}
 * cuando Q es P o Q ya alcanza a P, es decir, cuando el bundle se contendria a si mismo directa o
 * transitivamente.
 */
public final class BundleGraph {

    private final Map<UUID, Set<UUID>> edges;

    private BundleGraph(Map<UUID, Set<UUID>> edges) {
        this.edges = edges;
    }

    public static BundleGraph empty() {
        return new BundleGraph(new HashMap<>());
    }

    public static BundleGraph of(List<BundleEdge> edges) {
        BundleGraph graph = empty();
        for (BundleEdge edge : edges) {
            graph.addEdge(edge.fromProductId(), edge.toProductId());
        }
        return graph;
    }

    public BundleGraph addEdge(UUID fromProductId, UUID toProductId) {
        edges.computeIfAbsent(fromProductId, key -> new HashSet<>()).add(toProductId);
        return this;
    }

    /** {@code true} si existe un camino de una o mas aristas de {@code from} a {@code target}. */
    public boolean reaches(UUID fromProductId, UUID targetProductId) {
        Deque<UUID> pending = new ArrayDeque<>();
        Set<UUID> visited = new HashSet<>();
        pending.add(fromProductId);
        visited.add(fromProductId);
        while (!pending.isEmpty()) {
            UUID current = pending.poll();
            for (UUID next : edges.getOrDefault(current, Set.of())) {
                if (next.equals(targetProductId)) {
                    return true;
                }
                if (visited.add(next)) {
                    pending.add(next);
                }
            }
        }
        return false;
    }

    /** Valida que el bundle del producto {@code bundleProductId} pueda incluir un SKU de {@code candidateProductId}. */
    public void assertCanContain(UUID bundleProductId, UUID candidateProductId) {
        if (candidateProductId.equals(bundleProductId)) {
            throw new DomainException(ErrorCode.BUNDLE_CYCLE,
                    "Un bundle no puede contener un SKU de su propio producto");
        }
        if (reaches(candidateProductId, bundleProductId)) {
            throw new DomainException(ErrorCode.BUNDLE_CYCLE,
                    "El bundle crearia un ciclo: el producto destino ya contiene al producto del bundle");
        }
    }

    public List<BundleEdge> edges() {
        List<BundleEdge> list = new ArrayList<>();
        edges.forEach((from, targets) -> targets.forEach(to -> list.add(new BundleEdge(from, to))));
        return list;
    }
}
