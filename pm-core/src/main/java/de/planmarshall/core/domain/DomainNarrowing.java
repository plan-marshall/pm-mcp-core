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
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;

/**
 * The one narrowing of a plan's domain set, after the deliverables are declared (Phase 3 § 3 Single Domain Narrowing
 * Pass; Phase Workflows § Widen-Only Domain Re-Merge).
 * <p>
 * The narrowing is a pure function over a detection, the detector that produced it and the deliverables' declared
 * footprints. It removes a domain no deliverable needs: a domain is kept when it is the always-on floor or recorded
 * (whose inclusion is the descriptor's, the project's or the plan's decision), when the deliverables' own detection
 * offers it, when at least one deliverable path matches its detection globs — whether or not the detector offers it
 * at the top score, because a domain with at least one deliverable path that matches it is a domain a deliverable
 * needs — or when the detection carried evidence for it and was not over-provisioned. It never removes a domain with
 * deliverable evidence: a domain below the top score that deliverable paths match survives, and the narrowing exists
 * only to remove the over-provisioning of a zero-match or tied detection. The provenance rows of a retained domain are
 * the deliverable evidence of that domain beside the plan's recorded rows, with the floor's {@code always_on} row
 * kept where the domain is on the floor and kept on narrative or glob evidence. The result is a plain
 * {@link DomainDetection}; it carries {@code over_provisioned_resolve} exactly where the deliverables' footprint
 * supports no selection, so a pass that could remove nothing because nothing was supported leaves the set marked, and
 * a result that rests on the floor alone — no match and no recorded domain — keeps the {@code floor_only} mark.
 *
 * @since 0.1
 */
@UtilityClass
public final class DomainNarrowing {

    /**
     * @param detected          the detection to narrow, usually the widened re-merge of Phase 2
     * @param detector          the detector that produced it, which the narrowing asks for the deliverables' own
     *                          detection
     * @param deliverablePaths  the deliverables' declared repository-relative file paths; empty where no deliverable
     *                          declares one yet, in which case nothing is removed
     * @return the narrowed detection
     * @throws NullPointerException if an argument is {@code null}
     */
    public static DomainDetection narrow(DomainDetection detected, DomainDetector detector,
            Collection<String> deliverablePaths) {
        Objects.requireNonNull(detected, "detected");
        Objects.requireNonNull(detector, "detector");
        var paths = Objects.requireNonNull(deliverablePaths, "deliverablePaths");
        var evidence = detector.detect(paths, List.of());
        var surviving = new ArrayList<String>();
        for (var domainId : detected.domains()) {
            if (immune(detected, domainId) || evidence.domains().contains(domainId)
                    || matchesDeliverables(detector, domainId, paths)
                    || (!detected.overProvisioned() && hasEvidence(detected, domainId))) {
                surviving.add(domainId);
            }
        }
        var rows = new ArrayList<DomainMatch>();
        for (var domainId : surviving) {
            rows.addAll(rowsFor(detector, detected, evidence, domainId, paths));
            rows.addAll(detected.matchesOf(domainId).stream()
                    .filter(match -> match.source() == DomainMatch.Source.RECORDED).toList());
        }
        var reasons = EnumSet.noneOf(DomainDetection.Reason.class);
        if (evidence.overProvisioned()) {
            reasons.add(DomainDetection.Reason.OVER_PROVISIONED_RESOLVE);
        }
        if (rows.stream().noneMatch(DomainMatch::matched)
                && rows.stream().noneMatch(match -> match.source() == DomainMatch.Source.RECORDED)
                && rows.stream().anyMatch(match -> match.source() == DomainMatch.Source.ALWAYS_ON)) {
            reasons.add(DomainDetection.Reason.FLOOR_ONLY);
        }
        return new DomainDetection(surviving, rows, reasons);
    }

    private static boolean immune(DomainDetection detected, String domainId) {
        return detected.matchesOf(domainId).stream().anyMatch(match -> match.source() == DomainMatch.Source.ALWAYS_ON
                || match.source() == DomainMatch.Source.RECORDED);
    }

    private static boolean hasEvidence(DomainDetection detected, String domainId) {
        return detected.matchesOf(domainId).stream().anyMatch(DomainMatch::matched);
    }

    private static boolean matchesDeliverables(DomainDetector detector, String domainId,
            Collection<String> deliverablePaths) {
        return detector.globMatches(domainId, deliverablePaths) > 0;
    }

    private static List<DomainMatch> rowsFor(DomainDetector detector, DomainDetection detected, DomainDetection evidence,
            String domainId, Collection<String> deliverablePaths) {
        var evidenceRows = evidence.matchesOf(domainId);
        if (evidenceRows.stream().anyMatch(DomainMatch::matched)) {
            return evidenceRows;
        }
        if (matchesDeliverables(detector, domainId, deliverablePaths)) {
            return deliverableEvidence(detector, domainId, deliverablePaths);
        }
        if (!detected.overProvisioned() && hasEvidence(detected, domainId)) {
            return detected.matchesOf(domainId).stream()
                    .filter(match -> match.source() == DomainMatch.Source.ALWAYS_ON
                            || match.matched() && match.source() != DomainMatch.Source.RECORDED)
                    .toList();
        }
        return evidenceRows;
    }

    private static List<DomainMatch> deliverableEvidence(DomainDetector detector, String domainId,
            Collection<String> deliverablePaths) {
        var axis = detector.catalogue().domain(domainId);
        if (axis.isEmpty()) {
            return List.of();
        }
        var rows = new ArrayList<DomainMatch>();
        if (detector.overrides().alwaysOn(domainId, axis.get().alwaysOn())) {
            rows.add(new DomainMatch(domainId, DomainMatch.Source.ALWAYS_ON, 0));
        }
        var globs = detector.overrides().detectionGlobs(domainId, axis.get().providesFileGlobs());
        if (!globs.isEmpty()) {
            rows.add(new DomainMatch(domainId, DomainMatch.Source.GLOB,
                    detector.globMatches(domainId, deliverablePaths)));
        }
        return rows;
    }
}
