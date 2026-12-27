/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import java.util.List;
import java.util.Objects;
import java.util.TreeSet;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.ReplanRecord.Reentry;
import de.planmarshall.workflow.engine.ReplanActions.FollowUpPlan;
import de.planmarshall.workflow.engine.ReplanActions.Judgment;
import de.planmarshall.workflow.engine.ReplanActions.NewTask;
import de.planmarshall.workflow.engine.ReplanActions.Reintegrate;
import de.planmarshall.workflow.engine.ReplanActions.RevisedDeliverable;
import de.planmarshall.workflow.engine.ReplanActions.Revision;
import de.planmarshall.workflow.engine.ReplanActions.Submit;

/**
 * The change of a plan's intent a chat proposes (PM-WF-24, PM-WF-17; Phase Workflows § Actions &amp; Guards,
 * {@code revised_intent}; § Revision from a Chat).
 * <p>
 * A chat that changes the intent proposes a revision of the plan that carries {@code revised_intent}, a new
 * revision of the plan's intent record. This class only shapes the proposal and writes nothing: the acceptance of
 * the revised intent by the intent record and the {@code Satisfies} coverage of the revised outline against it are
 * checked by the guards of a revision when the operator accepts and again at the plan's boundary
 * ({@link PlanChatApply}), and the record that apply writes is the operator's, without a trigger and without a
 * charge to the re-plan budget. The original request of the plan is not touched.
 * <p>
 * Where the changed intent leaves the plan's surface, it cannot be a revision of the outline: a revised or new
 * deliverable, or a new task, names a file the surface does not cover. The proposal is then a follow-up plan with
 * the files that left the surface, and the running plan goes on or ends as the operator chooses.
 *
 * @since 0.1
 */
@UtilityClass
public class IntentRevision {

    /**
     * Shapes the proposal of a changed intent.
     *
     * @param change the change the chat's role drafted
     * @return a revision carrying the revised intent, or the follow-up plan where the change leaves the surface
     * @throws NullPointerException if the change is {@code null}
     */
    public static Proposed propose(Change change) {
        Objects.requireNonNull(change, "change");
        var outside = new TreeSet<String>();
        if (change.surface() != null) {
            for (var deliverable : change.deliverables()) {
                if (deliverable.fields() != null) {
                    deliverable.fields().affectedFiles().stream().map(OutlineRecord.AffectedFile::path)
                            .filter(path -> !change.surface().covers(path)).forEach(outside::add);
                }
            }
            for (var task : change.newTasks()) {
                task.targetFiles().stream().filter(path -> !change.surface().covers(path)).forEach(outside::add);
            }
        }
        if (!outside.isEmpty()) {
            return new FollowUp(new FollowUpPlan(change.followUpTitle(), change.followUpScope()),
                    List.copyOf(outside));
        }
        return new Revised(new Reintegrate(change.judgment(),
                new Revision(change.deliverables(), change.newTasks(), change.revisedIntent()), Reentry.EXECUTE));
    }

    /** Whether a path lies within what the plan may change. */
    @FunctionalInterface
    public interface Surface {

        /**
         * @param path a repository-relative path
         * @return whether the plan's surface covers the path
         */
        boolean covers(String path);
    }

    /**
     * The change of the intent as the chat's role drafted it.
     *
     * @param judgment      the rationale and the confidence of the proposal
     * @param deliverables  the revised outline: every deliverable with its change
     * @param newTasks      the new plan tasks
     * @param revisedIntent the new revision of the plan's intent record
     * @param surface       what the plan may change: the declared surface of its epic row; {@code null} for a plan
     *                      of no epic, whose revision re-derives its declared files
     * @param followUpTitle the title of the follow-up plan, proposed where the change leaves the surface
     * @param followUpScope the scope text of that follow-up plan
     */
    @Builder(toBuilder = true)
    public record Change(Judgment judgment, List<RevisedDeliverable> deliverables, List<NewTask> newTasks,
    IntentRecord revisedIntent, @Nullable Surface surface, String followUpTitle, String followUpScope) {

        /**
         * @throws NullPointerException if a component other than the surface is {@code null}
         */
        public Change {
            Objects.requireNonNull(judgment, "judgment");
            deliverables = List.copyOf(Objects.requireNonNull(deliverables, "deliverables"));
            newTasks = List.copyOf(Objects.requireNonNull(newTasks, "newTasks"));
            Objects.requireNonNull(revisedIntent, "revisedIntent");
            Objects.requireNonNull(followUpTitle, "followUpTitle");
            Objects.requireNonNull(followUpScope, "followUpScope");
        }
    }

    /** What the chat proposes for a changed intent. */
    public sealed interface Proposed permits Revised, FollowUp {
    }

    /**
     * A revision of the plan that carries the revised intent, to be read back and, accepted, applied through
     * {@link PlanChatApply}.
     *
     * @param submit the revision, an action {@code reintegrate_in_plan} with the re-entry {@code execute}
     */
    public record Revised(Submit submit) implements Proposed {

        /**
         * @throws NullPointerException if the revision is {@code null}
         */
        public Revised {
            Objects.requireNonNull(submit, "submit");
        }
    }

    /**
     * A follow-up plan, proposed where the changed intent leaves the plan's surface.
     *
     * @param plan         the follow-up plan
     * @param outsidePaths the files of the change the surface does not cover, sorted
     */
    public record FollowUp(FollowUpPlan plan, List<String> outsidePaths) implements Proposed {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public FollowUp {
            Objects.requireNonNull(plan, "plan");
            outsidePaths = List.copyOf(outsidePaths);
        }
    }
}
