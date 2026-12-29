/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.RoundOutcome;

/**
 * What ends a round of the self-review: the verdicts of its review tasks and the findings they raised.
 *
 * @param verdicts             the verdict of each review task of the round by its role; {@code null} for a task that
 *                             did not submit one
 * @param findings             the findings the round raised, as the ledger holds them
 * @param observedOutOfSurface what the tasks saw outside the surface; it blocks nothing
 * @param fixCommits           the fix commits since the last reviewed round; a finding one of them introduced is
 *                             self-seeded
 * @param base                 the base commit of the plan
 * @param head                 the reviewed head
 * @param at                   when the round ended
 * @since 0.1
 */
@Builder
public record RoundClosing(Map<String, @Nullable RoundOutcome> verdicts, List<Finding> findings,
List<String> observedOutOfSurface, Set<String> fixCommits, String base, String head, Instant at) {

    /**
     * Copies the collections.
     *
     * @throws NullPointerException if a component is {@code null}
     */
    public RoundClosing {
        verdicts = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(verdicts, "verdicts")));
        findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
        observedOutOfSurface = List.copyOf(Objects.requireNonNull(observedOutOfSurface, "observedOutOfSurface"));
        fixCommits = Set.copyOf(Objects.requireNonNull(fixCommits, "fixCommits"));
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(head, "head");
        Objects.requireNonNull(at, "at");
    }

    /**
     * Combines the verdicts. A finding is one whatever the other tasks did; without one, a task that did not run
     * leaves the round without a verdict.
     *
     * @return the weakest verdict of the round; empty when the change was not reviewed
     */
    Optional<RoundOutcome> verdict() {
        if (!findings.isEmpty() || verdicts.containsValue(RoundOutcome.FINDINGS)) {
            return Optional.of(RoundOutcome.FINDINGS);
        }
        if (verdicts.isEmpty() || verdicts.containsValue(null)) {
            return Optional.empty();
        }
        return verdicts.values().stream().reduce(RoundOutcome::combine);
    }
}
