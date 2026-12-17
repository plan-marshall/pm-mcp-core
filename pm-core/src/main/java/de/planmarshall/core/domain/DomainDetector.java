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
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Detects the domains of a plan over the catalogue's validated descriptors and the project's {@code domains.json}
 * overrides (Phase Workflows § Widen-Only Domain Re-Merge, Match Provenance; Domain Extensions § Four-Axis Domain
 * Architecture).
 * <p>
 * The detector evaluates the three inclusion legs of the specification over the domains the project does not disable:
 * the floor {@code always_on} of the descriptor, overridden by the project; the {@code glob} leg, which matches the
 * plan's repository-relative file paths against the domain's detection globs, the descriptor's or the project's
 * replacement; and the {@code narrative} leg, whose matches the caller supplies as {@code (domain id, matches)} — the
 * detector decides nothing about what a narrative matches, because that rule belongs to the phase that reads the plan's
 * prose (ADR core-domain/005).
 * <p>
 * The offered set is the evidence-driven one where the footprint carries any match: the domain or domains with the top
 * score, beside the floor domains, because the floor is an inclusion leg and not an evidence-driven candidate. A
 * footprint with no match at all offers every offerable domain, and the domain the project disabled is never offered.
 * A domain is offerable only where no link of its additive chain is disabled by the project, so a domain never activates
 * a child the project switched off. Every offer is reported with its provenance, and a set with no evidence is marked
 * {@link DomainDetection.Reason#OVER_PROVISIONED_RESOLVE} and, where it rests on the floor alone,
 * {@link DomainDetection.Reason#FLOOR_ONLY} as well, never as a confident single-domain answer.
 * <p>
 * An ambiguous detection — several candidates sharing the top score — asks no question: the offered set is the union of
 * the tied top candidates, marked over-provisioned exactly like a zero-match result, and the one narrowing after the
 * deliverables resolves it (Phase Workflows § Widen-Only Domain Re-Merge; ADR core-domain/005).
 *
 * @param catalogue the domains the deployment offers
 * @param overrides the project's overrides of the derivation
 * @since 0.1
 */
public record DomainDetector(DomainCatalog catalogue, DomainOverrides overrides) {

    /**
     * @throws NullPointerException if an argument is {@code null}
     */
    public DomainDetector {
        Objects.requireNonNull(catalogue, "catalogue");
        Objects.requireNonNull(overrides, "overrides");
    }

    /**
     * @param filePaths the plan's repository-relative file paths; empty where the plan names none yet
     * @param narrative the matches the caller supplies for a domain; empty where it supplies none
     * @return the detection with the provenance of every leg
     * @throws NullPointerException     if an argument or a path is {@code null}
     * @throws IllegalArgumentException if a narrative row is of another source, names a domain twice or names a domain
     *                                  the catalogue does not hold
     */
    public DomainDetection detect(Collection<String> filePaths, Collection<DomainMatch> narrative) {
        Objects.requireNonNull(filePaths, "filePaths");
        for (var path : filePaths) {
            Objects.requireNonNull(path, "path");
        }
        var supplied = narrative(narrative);
        var candidates = new ArrayList<Candidate>();
        for (var axis : catalogue.domains()) {
            var domainId = axis.domainId();
            if (overrides.isDisabled(domainId) || !chainOfferable(axis)) {
                continue;
            }
            candidates.add(candidate(axis, filePaths, supplied));
        }
        var top = candidates.stream().mapToLong(Candidate::score).max().orElse(0);
        var offered = top == 0
                ? List.copyOf(candidates)
                : candidates.stream().filter(candidate -> candidate.score() == top || candidate.alwaysOn()).toList();
        var reasons = EnumSet.noneOf(DomainDetection.Reason.class);
        if (top == 0) {
            reasons.add(DomainDetection.Reason.OVER_PROVISIONED_RESOLVE);
            if (offered.stream().anyMatch(Candidate::alwaysOn)) {
                reasons.add(DomainDetection.Reason.FLOOR_ONLY);
            }
        } else if (candidates.stream().filter(candidate -> candidate.score() == top).count() > 1) {
            reasons.add(DomainDetection.Reason.OVER_PROVISIONED_RESOLVE);
        }
        return new DomainDetection(offered.stream().map(Candidate::domainId).toList(),
                offered.stream().flatMap(candidate -> candidate.rows().stream()).toList(), reasons);
    }

    private Candidate candidate(DeclarativeDomainAxisA axis, Collection<String> filePaths,
            Map<String, Integer> supplied) {
        var domainId = axis.domainId();
        var globs = overrides.detectionGlobs(domainId, axis.providesFileGlobs());
        var rows = new ArrayList<DomainMatch>();
        if (overrides.alwaysOn(domainId, axis.alwaysOn())) {
            rows.add(new DomainMatch(domainId, DomainMatch.Source.ALWAYS_ON, 0));
        }
        if (!globs.isEmpty()) {
            rows.add(new DomainMatch(domainId, DomainMatch.Source.GLOB, globMatches(globs, filePaths)));
        }
        if (supplied.containsKey(domainId)) {
            rows.add(new DomainMatch(domainId, DomainMatch.Source.NARRATIVE, supplied.get(domainId)));
        }
        var score = rows.stream().filter(row -> row.source() != DomainMatch.Source.ALWAYS_ON)
                .mapToLong(DomainMatch::matches).sum();
        return new Candidate(domainId, rows, score);
    }

    private Map<String, Integer> narrative(Collection<DomainMatch> narrative) {
        Objects.requireNonNull(narrative, "narrative");
        var supplied = new LinkedHashMap<String, Integer>();
        for (var match : narrative) {
            if (match.source() != DomainMatch.Source.NARRATIVE) {
                throw new IllegalArgumentException("A narrative input carries narrative rows alone: "
                        + match.source().wire());
            }
            if (catalogue.domain(match.domainId()).isEmpty()) {
                throw new IllegalArgumentException("The catalogue holds no domain: " + match.domainId());
            }
            if (supplied.put(match.domainId(), match.matches()) != null) {
                throw new IllegalArgumentException("The narrative names the domain twice: " + match.domainId());
            }
        }
        return supplied;
    }

    private boolean chainOfferable(DeclarativeDomainAxisA axis) {
        var parent = axis.additiveTo();
        while (parent.isPresent()) {
            if (overrides.isDisabled(parent.get())) {
                return false;
            }
            var link = catalogue.domain(parent.get());
            if (link.isEmpty()) {
                return false;
            }
            parent = link.get().additiveTo();
        }
        return true;
    }

    /**
     * Counts the paths of one footprint that match one domain's detection globs, treating a disabled domain and a
     * domain with a disabled link in its additive chain as offering no match.
     *
     * @param domainId  the domain id
     * @param filePaths the repository-relative file paths
     * @return the number of paths the domain's effective globs match
     * @throws NullPointerException if an argument or a path is {@code null}
     */
    int globMatches(String domainId, Collection<String> filePaths) {
        Objects.requireNonNull(domainId, "domainId");
        Objects.requireNonNull(filePaths, "filePaths");
        for (var path : filePaths) {
            Objects.requireNonNull(path, "path");
        }
        var axis = catalogue.domain(domainId);
        if (axis.isEmpty() || overrides.isDisabled(domainId) || !chainOfferable(axis.get())) {
            return 0;
        }
        return globMatches(overrides.detectionGlobs(domainId, axis.get().providesFileGlobs()), filePaths);
    }

    private static int globMatches(List<String> globs, Collection<String> filePaths) {
        var matched = 0;
        for (var path : filePaths) {
            for (var glob : globs) {
                if (GlobPattern.detection(glob, path)) {
                    matched++;
                    break;
                }
            }
        }
        return matched;
    }

    /** One offerable domain with the rows of its legs and the score of its evidence. */
    private record Candidate(String domainId, List<DomainMatch> rows, long score) {

        private Candidate {
            rows = List.copyOf(rows);
        }

        private boolean alwaysOn() {
            return rows.stream().anyMatch(row -> row.source() == DomainMatch.Source.ALWAYS_ON);
        }
    }
}
