/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.envelope;

import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.OwnCall;
import de.planmarshall.workflow.task.TaskRefusal;

/**
 * The server checks of the own calls of a {@code submit:TASK-NNN} (PM-WF-11; Phase Workflows § Own Calls of a Writer,
 * <em>Server checks</em>), a pure judge of the plan's records and the task's changed paths it is handed.
 * <p>
 * Three checks run over each item, in the order of the items, and the first violation is the answer:
 * <ol>
 * <li>every identifier of {@code touches} exists in the plan's current intent record ({@code AC-<n>}, {@code CN-<n>},
 * {@code NG-<n>}, {@code DC-<n>}) or names a deliverable of the outline ({@code D<n>});</li>
 * <li>the {@code site} of a shortcut is a path of the task's changed paths;</li>
 * <li>no identifier of {@code touches} names a decision of the intent record whose decider is {@code operator} or
 * {@code quorum}: a choice on such a decision is a task question ({@code ask:TASK-NNN}), never an own call.</li>
 * </ol>
 * A violation is refused with {@link TaskRefusal#INVALID_LINK_ARGS} and a detail that names the item,
 * {@code own_calls[<index>]}.
 * <p>
 * The checks run at the submit, before the re-run's job is started. The Task Diff Record of the task is appended only
 * by the accepting transaction at the job's end, so the site is checked against the changed paths measured from the
 * end snapshot the submit took, never against a stored record.
 *
 * @since 0.1
 */
@UtilityClass
public class OwnCallChecks {

    /**
     * The first violation of the checks.
     *
     * @param index  the position of the item at fault, from 0
     * @param detail what the refusal says, naming the item
     * @since 0.1
     */
    public record Violation(int index, String detail) {

        /**
         * @throws NullPointerException     if the detail is {@code null}
         * @throws IllegalArgumentException if the index is negative
         */
        public Violation {
            Objects.requireNonNull(detail, "detail");
            if (index < 0) {
                throw new IllegalArgumentException("The index of an item is not negative: " + index);
            }
        }

        /** @return the closed refusal of the submit, {@code invalid_link_args} */
        public TaskRefusal refusal() {
            return TaskRefusal.INVALID_LINK_ARGS;
        }
    }

    /**
     * Checks the own calls of one submit.
     *
     * @param calls        the own calls, in the order of the submit
     * @param intent       the plan's current intent record
     * @param outline      the plan's current outline
     * @param changedPaths the paths the task changed, measured from the end snapshot of the submit
     * @return the first violation; empty when every item passes
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Optional<Violation> check(List<OwnCall> calls, IntentRecord intent, OutlineRecord outline,
            List<String> changedPaths) {
        Objects.requireNonNull(calls, "calls");
        Objects.requireNonNull(intent, "intent");
        Objects.requireNonNull(outline, "outline");
        Objects.requireNonNull(changedPaths, "changedPaths");
        for (var index = 0; index < calls.size(); index++) {
            var detail = violation(calls.get(index), intent, outline, changedPaths);
            if (detail.isPresent()) {
                return Optional.of(new Violation(index, "%s: %s".formatted(OwnCalls.item(index), detail.get())));
            }
        }
        return Optional.empty();
    }

    private static Optional<String> violation(OwnCall call, IntentRecord intent, OutlineRecord outline,
            List<String> changedPaths) {
        for (var touched : call.touches()) {
            if (!exists(touched, intent, outline)) {
                return Optional.of("'touches' names '%s', which the intent record and the outline do not hold"
                        .formatted(touched));
            }
        }
        var site = call.sitePath();
        if (site.isPresent() && !changedPaths.contains(site.get())) {
            return Optional.of("'site' names '%s', which is no path the task changed".formatted(site.get()));
        }
        for (var decisionId : call.touchedDecisions()) {
            var decider = intent.choices().stream().filter(decision -> decision.id().equals(decisionId))
                    .map(IntentRecord.Decision::decider).findFirst();
            if (decider.isPresent() && (decider.get() == DeciderKind.OPERATOR || decider.get() == DeciderKind.QUORUM)) {
                return Optional.of(
                        "'touches' names '%s', a decision of the %s: ask it as a task question, ask:TASK-NNN"
                                .formatted(decisionId, decider.get().wireName()));
            }
        }
        return Optional.empty();
    }

    private static boolean exists(String touched, IntentRecord intent, OutlineRecord outline) {
        return OwnCall.deliverableNumber(touched)
                .map(number -> outline.deliverable(number).isPresent())
                .orElseGet(() -> intent.holds(touched));
    }
}
