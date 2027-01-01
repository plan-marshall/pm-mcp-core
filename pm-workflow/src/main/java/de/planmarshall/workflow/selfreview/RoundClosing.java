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
import java.util.regex.Pattern;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.RoundOutcome;
import de.planmarshall.core.store.SelfReviewRoundRecord;

/**
 * What ends a round of the self-review: the verdicts of its review tasks and the findings they raised.
 *
 * @param expectedTasks        the tasks the round expects a verdict from, each review role and each reading of the
 *                             code review as one of its own; the caller names them, the round derives none
 * @param queueTaskIds         the queue task id of each expected task by its task key, so that a finding's
 *                             {@code queueTaskId} attributes it to the task that raised it; a task without one is
 *                             absent
 * @param verdicts             the verdict of each review task of the round by its task key; {@code null} for a task
 *                             that did not submit one
 * @param unsubmittedReason    the reason a task without a verdict was closed with, such as {@code role_unqualified};
 *                             a lower-case wire name of the form {@code [a-z][a-z0-9_]*}, or {@code null} when none
 *                             is known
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
public record RoundClosing(Set<String> expectedTasks, Map<String, String> queueTaskIds,
Map<String, @Nullable RoundOutcome> verdicts, @Nullable String unsubmittedReason, List<Finding> findings,
List<String> observedOutOfSurface, Set<String> fixCommits, String base, String head, Instant at) {

    private static final Pattern REASON_FORM = Pattern.compile("[a-z][a-z0-9_]*");

    /**
     * Copies the collections. A note without a text is dropped, and one longer than the store takes is cut, so that a
     * talkative task never keeps a round from being stored. A reason outside the form of the record is refused here,
     * where it is handed in, and a verdict or queue task id for a task the round does not expect is refused as well.
     *
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the reason is not a lower-case wire name of the form
     *                                  {@code [a-z][a-z0-9_]*}, or the verdict map or the queue task id map names a
     *                                  task outside {@code expectedTasks}
     */
    public RoundClosing {
        expectedTasks = Set.copyOf(Objects.requireNonNull(expectedTasks, "expectedTasks"));
        queueTaskIds = Map.copyOf(Objects.requireNonNull(queueTaskIds, "queueTaskIds"));
        for (var task : queueTaskIds.keySet()) {
            if (!expectedTasks.contains(task)) {
                throw new IllegalArgumentException("unknown task: " + task);
            }
        }
        verdicts = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(verdicts, "verdicts")));
        for (var task : verdicts.keySet()) {
            if (!expectedTasks.contains(task)) {
                throw new IllegalArgumentException("unknown task: " + task);
            }
        }
        if (unsubmittedReason != null && !REASON_FORM.matcher(unsubmittedReason).matches()) {
            throw new IllegalArgumentException("not a reason: " + unsubmittedReason);
        }
        findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
        observedOutOfSurface = Objects.requireNonNull(observedOutOfSurface, "observedOutOfSurface").stream()
                .map(String::strip).filter(note -> !note.isEmpty())
                .map(note -> note.substring(0, Math.min(note.length(), SelfReviewRoundRecord.MAX_NOTE))).toList();
        fixCommits = Set.copyOf(Objects.requireNonNull(fixCommits, "fixCommits"));
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(head, "head");
        Objects.requireNonNull(at, "at");
    }

    /**
     * Combines the verdicts over the tasks the round expects. A blocking finding, or a finding owned by a task that
     * submitted {@code findings} through its queue task id, decides the round whatever the other tasks did, also when
     * one is missing; without one, a task without a verdict leaves the round without one, so it closes nothing. A
     * finding that blocks nothing, such as a {@code not_verified} criterion, leaves the verdict to the tasks; a task
     * that answers {@code findings} and raised none of its own delivered no verdict.
     *
     * @return the weakest verdict of the round; empty when the change was not reviewed
     */
    Optional<RoundOutcome> verdict() {
        if (findings.stream().anyMatch(Finding::blocking)) {
            return Optional.of(RoundOutcome.FINDINGS);
        }
        if (findings.stream().anyMatch(finding -> ownedByFindingsTask(finding))) {
            return Optional.of(RoundOutcome.FINDINGS);
        }
        if (expectedTasks.isEmpty() || expectedTasks.stream().anyMatch(task -> verdicts.get(task) == null)) {
            return Optional.empty();
        }
        var outcomes = expectedTasks.stream().map(verdicts::get).filter(Objects::nonNull).toList();
        if (outcomes.contains(RoundOutcome.FINDINGS)) {
            return Optional.empty();
        }
        return outcomes.stream().reduce(RoundOutcome::combine);
    }

    /** Whether the finding's queue task id belongs to a task of the round that submitted {@code findings}. */
    private boolean ownedByFindingsTask(Finding finding) {
        var queueTaskId = finding.queueTaskId();
        return queueTaskId != null && expectedTasks.stream()
                .filter(task -> queueTaskId.equals(queueTaskIds.get(task)))
                .anyMatch(task -> verdicts.get(task) == RoundOutcome.FINDINGS);
    }
}
