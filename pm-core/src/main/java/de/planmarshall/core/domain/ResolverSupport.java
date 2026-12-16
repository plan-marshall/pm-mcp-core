/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.experimental.UtilityClass;

/**
 * The small shared shapes of the concrete Axis-C resolvers: a coherent {@code RAN} result, the outcome-to-reason
 * mapping of the discovery job output, and the deterministic ordering of raw edges and identity collisions.
 */
@UtilityClass
final class ResolverSupport {

    /**
     * @param resolverId the stable resolver id
     * @param edges      the candidate edges of a resolver that ran
     * @param notes      the resolver's own suppression notes
     * @return the coherent {@code RAN} result
     */
    static ResolverExecutionResult ran(String resolverId, List<RawEdge> edges, List<String> notes) {
        return ResolverExecutionResult.builder()
                .resolverId(resolverId)
                .status(ResolverStatus.RAN)
                .nonRunReason(NonRunReason.NONE)
                .edges(edges)
                .notes(notes)
                .build();
    }

    /**
     * @param resolverId the stable resolver id
     * @param reason     why the resolver did not run
     * @param message    what the resolver observed instead
     * @return the explicit non-run result, which carries no edge
     */
    static ResolverExecutionResult notRun(String resolverId, NonRunReason reason, String message) {
        return ResolverExecutionResult.notRun(resolverId, reason, message);
    }

    /**
     * @param outcome the closed outcome of a discovery job
     * @return why the resolver did not run; empty for {@link DiscoveryJobOutput.Outcome#RAN}
     */
    static Optional<NonRunReason> nonRunReason(DiscoveryJobOutput.Outcome outcome) {
        return switch (outcome) {
            case RAN -> Optional.empty();
            case FAILED_TO_START, REFUSED -> Optional.of(NonRunReason.FAILED_TO_START);
            case TIMEOUT -> Optional.of(NonRunReason.TIMEOUT);
        };
    }

    /**
     * Keeps the unambiguous identity owners and reports every collision.
     *
     * @param claimants identity key to the distinct module ids claiming it
     * @param label     the noun the collision note names, {@code coordinate} or {@code name}
     * @return the owner per unambiguous key, and the collision notes in key order
     */
    static Owners owners(Map<String, ? extends Set<String>> claimants, String label) {
        var owned = new TreeMap<String, String>();
        var notes = new ArrayList<String>();
        claimants.forEach((key, ids) -> {
            var sorted = new TreeSet<>(ids);
            if (sorted.size() == 1) {
                owned.put(key, sorted.first());
            } else {
                notes.add(DiagnosticText.sanitize("ambiguous " + label + " " + key + ": claimed by "
                        + String.join(", ", sorted) + " — no edge emitted"));
            }
        });
        return new Owners(owned, List.copyOf(notes));
    }

    /**
     * @param edges edges per source module id, destination module ids
     * @return the raw edges sorted by {@code (from, to)}, without detail
     */
    static List<RawEdge> rawEdges(TreeMap<String, TreeSet<String>> edges) {
        var raw = new ArrayList<RawEdge>();
        edges.forEach((from, targets) -> targets.forEach(to -> raw.add(new RawEdge(from, to, null))));
        return List.copyOf(raw);
    }

    /**
     * A set of unambiguous identity owners and the notes of the collisions excluded from it.
     *
     * @param byKey the owner module id per unambiguous key
     * @param notes one note per ambiguous key, sorted by key
     */
    record Owners(Map<String, String> byKey, List<String> notes) {

        /**
         * @param key the identity key
         * @return the owning module id; empty when no module claims it unambiguously
         */
        Optional<String> owner(String key) {
            return Optional.ofNullable(byKey.get(key));
        }
    }
}
