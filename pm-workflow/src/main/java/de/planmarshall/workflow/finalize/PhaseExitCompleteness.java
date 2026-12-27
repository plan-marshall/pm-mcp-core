/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.CommitIdFormat;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator.AnchorRefused;
import de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator.Anchored;
import de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator.RealizedFootprint;

/**
 * The rules over the typed step records (Phase Workflows § Step Records, Re-Fire &amp; Loop-Back Rules): the lifecycle
 * of a firing, the refusal of a {@code done} without its server-derived anchor and the one shared Phase-Exit
 * Completeness evaluator.
 * <p>
 * A firing opens on the entry of a beginning state when none is open and a re-entry continues the open firing; it
 * completes exactly once, and an unsettled outcome ({@code fix_requested}, {@code loop_back}, {@code reentered},
 * {@code reauthor}, {@code asked}) emits no completion. A re-fire sets the step's outcome to {@code unverified} before
 * the step runs, and a prior {@code done} never survives it.
 * <p>
 * Phase-Exit Completeness is positional: entering a step of order N requires every step of lower order to be
 * satisfied - {@code done} or {@code skipped} with a preserving currency verdict at the current head (or with
 * {@code done}/{@code skipped} in the current firing for a step that is not head-dependent), or {@code waived} with
 * its waiver id kept. A stale {@code done} or an open firing of an earlier remediation round counts as missing. A
 * {@code waived} completion never satisfies a barrier predicate by itself. The one shared instance
 * ({@link #shared()}) serves both {@code finalize.next-step} and {@code merge.gate-entry}.
 *
 * @since 0.1
 */
public final class PhaseExitCompleteness {

    /** The one shared Phase-Exit Completeness evaluator (H-1). */
    private static final PhaseExitCompleteness SHARED = new PhaseExitCompleteness();

    /** The unsettled workflow outcomes that emit no step completion. */
    public static final Set<String> UNSETTLED_OUTCOMES = Set.of("fix_requested", "loop_back", "reentered", "reauthor",
            "asked");

    private static final String STEP_RECORD = "stepRecord";

    private PhaseExitCompleteness() {
    }

    /** @return the one shared Phase-Exit Completeness evaluator */
    public static PhaseExitCompleteness shared() {
        return SHARED;
    }

    /**
     * Opens a firing on entry of a beginning state when none is open; re-entry continues the open firing. A new
     * firing clears the waiver reference and the previous outcome becomes {@code running}.
     *
     * @param current           the current step record; {@code null} before the first firing
     * @param firedAt           the instant the firing opens
     * @param cause             why the firing opens
     * @param loopBackIteration the loop-back iteration, at least 0
     * @param jobId             the job of the firing; {@code null} when none
     * @param queueTaskIds      the queue tasks of the firing's model states
     * @return the step record with the open firing
     */
    public static StepRecord openFiring(@Nullable StepRecord current, Instant firedAt, Firing.Cause cause,
            long loopBackIteration, @Nullable String jobId, List<String> queueTaskIds) {
        Objects.requireNonNull(firedAt, "firedAt");
        Objects.requireNonNull(cause, "cause");
        Objects.requireNonNull(queueTaskIds, "queueTaskIds");
        if (current != null && current.openFiring()) {
            return current;
        }
        var firing = Firing.builder().firedAt(firedAt).cause(cause).loopBackIteration(loopBackIteration)
                .jobId(jobId).queueTaskIds(queueTaskIds).outcome(Firing.Outcome.RUNNING).proposals(List.of())
                .build();
        if (current == null) {
            return StepRecord.builder().outcome(StepRecord.Outcome.RUNNING).firings(List.of(firing)).build();
        }
        var firings = new ArrayList<>(current.firings());
        firings.add(firing);
        return current.toBuilder().outcome(StepRecord.Outcome.RUNNING).waiverRef(null).headAtCompletion(null)
                .firings(List.copyOf(firings)).build();
    }

    /**
     * The record of a step that lands the plan's work, completed {@code done} by the transition that landed it: the
     * open firing is closed, or one is opened and closed where none is open. A landing step is not head-dependent, so
     * its completion needs no head. The firing belongs to the round that landed, also where an earlier one opened it, or
     * the check behind the landing would count the step as missing. A record that says {@code done} already stays as it
     * is, with what it says about its work.
     *
     * @param current           the current step record; {@code null} before the first firing
     * @param at                the instant of the transition
     * @param loopBackIteration the loop-back iteration, at least 0
     * @param workPerformed     whether the step did its work, as the transition tells it: for the hand-over
     *                          {@code default:land-files} whether the plan's files were written; {@code null} where
     *                          the transition does not tell it
     * @return the record with the outcome {@code done}
     */
    public static StepRecord landed(@Nullable StepRecord current, Instant at, long loopBackIteration,
            @Nullable Boolean workPerformed) {
        if (current != null && current.outcome() == StepRecord.Outcome.DONE && !current.openFiring()) {
            return current;
        }
        var landed = completeFiring(openFiring(current, at, landingCause(current), loopBackIteration, null, List.of()),
                Firing.Outcome.DONE, null);
        var firings = new ArrayList<>(landed.firings());
        firings.add(firings.removeLast().withLoopBackIteration(loopBackIteration));
        return landed.withFirings(firings).withWorkPerformed(workPerformed);
    }

    /** Why a landing opens a firing of its own where none is open. */
    private static Firing.Cause landingCause(@Nullable StepRecord current) {
        if (current == null) {
            return Firing.Cause.FIRST;
        }
        return current.outcome() == StepRecord.Outcome.FAILED ? Firing.Cause.FAILURE : Firing.Cause.LOOP_BACK;
    }

    /**
     * Writes the skip basis of one currency decision to the step record (Phase Workflows § Skip Basis: every
     * decision, skip or re-fire, is persisted on the step record as {@code skip_basis}).
     *
     * @param stepRecord the step record
     * @param decision   the currency decision
     * @return the step record carrying the decision's skip basis
     */
    public static StepRecord recordCurrencyDecision(StepRecord stepRecord,
            VerdictCurrencyEvaluator.Decision decision) {
        Objects.requireNonNull(stepRecord, STEP_RECORD);
        Objects.requireNonNull(decision, "decision");
        return stepRecord.withSkipBasis(decision.skipBasis().toPersisted());
    }

    /**
     * Marks a step for re-fire: its outcome becomes {@code unverified} before the step runs and any prior waiver
     * reference no longer stands. A prior {@code done} never survives this call.
     *
     * @param stepRecord the current step record
     * @return the record with outcome {@code unverified}
     */
    public static StepRecord refire(StepRecord stepRecord) {
        Objects.requireNonNull(stepRecord, STEP_RECORD);
        return stepRecord.toBuilder().outcome(StepRecord.Outcome.UNVERIFIED)
                .waiverRef(null).headAtCompletion(null).build();
    }

    /**
     * Completes the open firing exactly once with a settled outcome.
     *
     * @param stepRecord the current step record
     * @param outcome    a settled firing outcome
     * @param waiverRef  the waiver id of a {@code waived} completion; required for {@code waived} and forbidden
     *                   otherwise
     * @return the record with the completed firing and the new current outcome
     * @throws IllegalArgumentException if the outcome is {@code running} or the waiver reference does not fit it
     * @throws IllegalStateException    if no firing is open, so a second completion is refused
     */
    static StepRecord completeFiring(StepRecord stepRecord, Firing.Outcome outcome, @Nullable String waiverRef) {
        Objects.requireNonNull(stepRecord, STEP_RECORD);
        Objects.requireNonNull(outcome, "outcome");
        if (outcome == Firing.Outcome.RUNNING) {
            throw new IllegalArgumentException("'running' is not a settled outcome");
        }
        if (!stepRecord.openFiring()) {
            throw new IllegalStateException("step has no open firing to complete; a firing completes exactly once");
        }
        if (outcome == Firing.Outcome.WAIVED && waiverRef == null) {
            throw new IllegalArgumentException("a waived completion keeps its waiver id");
        }
        if (outcome != Firing.Outcome.WAIVED && waiverRef != null) {
            throw new IllegalArgumentException("a waiver id belongs to a waived completion only");
        }
        var firings = new ArrayList<>(stepRecord.firings());
        var last = firings.remove(firings.size() - 1);
        var completed = last.withOutcome(outcome);
        if (outcome == Firing.Outcome.WAIVED) {
            var historicalHead = historicalHead(stepRecord, firings);
            if (historicalHead.isPresent()) {
                completed = completed.withHeadAtCompletion(historicalHead.get());
            }
        }
        firings.add(completed);
        return stepRecord.toBuilder().firings(List.copyOf(firings)).outcome(mapOutcome(outcome))
                .waiverRef(waiverRef).headAtCompletion(completed.headAtCompletion()).build();
    }

    private static Optional<String> historicalHead(StepRecord stepRecord, List<Firing> previousFirings) {
        if (stepRecord.headAtCompletion() != null) {
            return Optional.of(stepRecord.headAtCompletion());
        }
        for (var previous : previousFirings.reversed()) {
            if (previous.headAtCompletion() != null) {
                return Optional.of(previous.headAtCompletion());
            }
        }
        return Optional.empty();
    }

    /**
     * Completes an open firing from a workflow outcome name. An unsettled outcome ({@link #UNSETTLED_OUTCOMES}) emits
     * no completion and returns the record unchanged.
     *
     * @param stepRecord      the current step record
     * @param workflowOutcome the workflow state's outcome name
     * @return the record unchanged for an unsettled outcome, otherwise with the completed firing
     * @throws IllegalArgumentException if the outcome is unknown or names {@code waived} without a waiver id
     */
    static StepRecord completeFiring(StepRecord stepRecord, String workflowOutcome) {
        Objects.requireNonNull(stepRecord, STEP_RECORD);
        Objects.requireNonNull(workflowOutcome, "workflowOutcome");
        if (UNSETTLED_OUTCOMES.contains(workflowOutcome)) {
            return stepRecord;
        }
        return switch (workflowOutcome) {
            case "done" -> completeFiring(stepRecord, Firing.Outcome.DONE, null);
            case "failed" -> completeFiring(stepRecord, Firing.Outcome.FAILED, null);
            case "skipped" -> completeFiring(stepRecord, Firing.Outcome.SKIPPED, null);
            case "waived" -> throw new IllegalArgumentException("a waived completion needs its waiver id");
            default -> throw new IllegalArgumentException("unknown workflow outcome: " + workflowOutcome);
        };
    }

    /**
     * Completes an open firing and applies the fail-closed anchor obligation: a {@code done} of a head-dependent step
     * derives {@code head_at_completion} from the server supplier and records it on the firing and the step record;
     * an absent or malformed derived head refuses the completion {@code missing_head_at_completion}. A head-dependent
     * {@code skipped} completion records the server-derived head when it is a valid full commit id, so its positional
     * currency verdict can be evaluated; a {@code waived} completion is refused here because it needs its waiver id
     * (use the five-argument overload).
     *
     * @param stepRecord the current step record
     * @param step       the step descriptor
     * @param outcome    the settled outcome, never {@code running}
     * @param serverHead the server's derivation of the worktree head
     * @return the completed record or the refusal
     */
    public static CompletionResult complete(StepRecord stepRecord, FinalizeStepDescriptor step, Firing.Outcome outcome,
            Supplier<@Nullable String> serverHead) {
        return complete(stepRecord, step, outcome, null, serverHead);
    }

    /**
     * Completes an open firing under the anchor obligation, carrying the waiver id of a {@code waived} completion.
     * The public {@code complete} overloads are the only firing-completion entry points: a direct firing completion
     * cannot record a {@code done} of a head-dependent step without its server-derived head.
     *
     * @param stepRecord the current step record
     * @param step       the step descriptor
     * @param outcome    the settled outcome, never {@code running}
     * @param waiverRef  the waiver id of a {@code waived} completion; required for {@code waived} and forbidden
     *                   otherwise
     * @param serverHead the server's derivation of the worktree head
     * @return the completed record or the refusal
     */
    public static CompletionResult complete(StepRecord stepRecord, FinalizeStepDescriptor step, Firing.Outcome outcome,
            @Nullable String waiverRef, Supplier<@Nullable String> serverHead) {
        Objects.requireNonNull(stepRecord, STEP_RECORD);
        Objects.requireNonNull(step, "step");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(serverHead, "serverHead");
        if (outcome == Firing.Outcome.RUNNING) {
            throw new IllegalArgumentException("'running' is not a settled outcome");
        }
        if (!stepRecord.openFiring()) {
            return new CompletionRefused("firing_not_open",
                    "step '%s' has no open firing to complete".formatted(step.name()));
        }
        if (outcome == Firing.Outcome.WAIVED) {
            if (waiverRef == null) {
                return new CompletionRefused("waiver_ref_required",
                        "a waived completion of step '%s' keeps its waiver id".formatted(step.name()));
            }
            return new Completed(completeFiring(stepRecord, Firing.Outcome.WAIVED, waiverRef));
        }
        if (waiverRef != null) {
            return new CompletionRefused("waiver_ref_unexpected",
                    "a waiver id belongs to a waived completion only");
        }
        if (outcome == Firing.Outcome.DONE) {
            var anchor = VerdictCurrencyEvaluator.requireCompletionAnchor(step, outcome.wireName(), serverHead);
            return switch (anchor) {
                case AnchorRefused(String code, String detail) -> new CompletionRefused(code, detail);
                case Anchored(String head) -> new Completed(
                        withHead(completeFiring(stepRecord, outcome, null), head));
            };
        }
        var completed = completeFiring(stepRecord, outcome, null);
        if (outcome == Firing.Outcome.SKIPPED && step.headDependent()) {
            var derived = serverHead.get();
            if (CommitIdFormat.isValid(derived)) {
                completed = withHead(completed, derived);
            }
        }
        return new Completed(completed);
    }

    /**
     * Completes the open firing from a workflow outcome name under the anchor obligation. An unsettled outcome emits
     * no completion and returns the record unchanged; a {@code waived} outcome is refused here because it needs its
     * waiver id; an unknown outcome is refused.
     *
     * @param stepRecord      the current step record
     * @param step            the step descriptor
     * @param workflowOutcome the workflow state's outcome name
     * @param serverHead      the server's derivation of the worktree head
     * @return the completed record, the unchanged record for an unsettled outcome, or the refusal
     * @throws IllegalArgumentException if the outcome is unknown
     */
    public static CompletionResult complete(StepRecord stepRecord, FinalizeStepDescriptor step,
            String workflowOutcome, Supplier<@Nullable String> serverHead) {
        Objects.requireNonNull(stepRecord, STEP_RECORD);
        Objects.requireNonNull(step, "step");
        Objects.requireNonNull(workflowOutcome, "workflowOutcome");
        Objects.requireNonNull(serverHead, "serverHead");
        if (UNSETTLED_OUTCOMES.contains(workflowOutcome)) {
            return new Completed(stepRecord);
        }
        return switch (workflowOutcome) {
            case "done" -> complete(stepRecord, step, Firing.Outcome.DONE, serverHead);
            case "failed" -> complete(stepRecord, step, Firing.Outcome.FAILED, serverHead);
            case "skipped" -> complete(stepRecord, step, Firing.Outcome.SKIPPED, serverHead);
            case "waived" -> new CompletionRefused("waiver_ref_required",
                    "a waived completion of step '%s' keeps its waiver id".formatted(step.name()));
            default -> throw new IllegalArgumentException("unknown workflow outcome: " + workflowOutcome);
        };
    }

    private static StepRecord withHead(StepRecord completed, @Nullable String head) {
        if (head == null) {
            return completed;
        }
        var firings = new ArrayList<>(completed.firings());
        var last = firings.remove(firings.size() - 1);
        firings.add(last.withHeadAtCompletion(head));
        return completed.toBuilder().firings(List.copyOf(firings)).headAtCompletion(head).build();
    }

    /**
     * The result of a completion under the anchor obligation.
     *
     * @since 0.1
     */
    public sealed interface CompletionResult permits Completed, CompletionRefused {
    }

    /**
     * The completion was admitted.
     *
     * @param stepRecord the completed step record
     * @since 0.1
     */
    public record Completed(StepRecord stepRecord) implements CompletionResult {

        /** @throws NullPointerException if the record is {@code null} */
        public Completed {
            Objects.requireNonNull(stepRecord, STEP_RECORD);
        }
    }

    /**
     * The completion was refused and nothing was recorded.
     *
     * @param code   the refusal code
     * @param detail what the refusal names
     * @since 0.1
     */
    public record CompletionRefused(String code, String detail) implements CompletionResult {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public CompletionRefused {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * The values the positional check reads to evaluate the currency of a head-dependent lower-order step. The changed
     * paths are keyed by the step's recorded head, so each step is evaluated against the tree diff from its own anchor
     * to the current head rather than a single plan-wide diff.
     *
     * @param currentHeadSha                 the current worktree head
     * @param rebaseReplayedCommits          whether a replaying rebase intervened
     * @param changedRepoRelativePathsByHead the changed paths per recorded head, keyed by the recorded head
     * @param realizedFootprint              the realized footprint, or unresolvable
     * @param evaluator                      the currency evaluator
     * @param remediationRound               the remediation round currently in flight; a firing of an earlier round
     *                                       counts as missing
     * @since 0.1
     */
    @Builder
    public record CurrencyContext(String currentHeadSha, boolean rebaseReplayedCommits,
    Map<String, Set<String>> changedRepoRelativePathsByHead, RealizedFootprint realizedFootprint,
    VerdictCurrencyEvaluator evaluator, long remediationRound) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the remediation round is negative
         */
        public CurrencyContext {
            Objects.requireNonNull(currentHeadSha, "currentHeadSha");
            var changed = new LinkedHashMap<String, Set<String>>();
            Objects.requireNonNull(changedRepoRelativePathsByHead, "changedRepoRelativePathsByHead")
                    .forEach((head, paths) -> changed.put(Objects.requireNonNull(head, "recordedHead"),
                            Set.copyOf(Objects.requireNonNull(paths, "paths"))));
            changedRepoRelativePathsByHead = Map.copyOf(changed);
            Objects.requireNonNull(realizedFootprint, "realizedFootprint");
            Objects.requireNonNull(evaluator, "evaluator");
            if (remediationRound < 0) {
                throw new IllegalArgumentException("remediationRound must be at least 0: " + remediationRound);
            }
        }

        Optional<Set<String>> changedPathsFor(@Nullable String recordedHead) {
            if (recordedHead == null) {
                return Optional.of(Set.of());
            }
            return Optional.ofNullable(changedRepoRelativePathsByHead.get(recordedHead));
        }
    }

    /**
     * The result of the positional Phase-Exit Completeness check.
     *
     * @param complete      whether every lower-order step is satisfied
     * @param missingSteps  the names of the lower-order steps that are not satisfied, by descriptor order
     * @param waivedSteps   the names of the satisfied lower-order steps that are {@code waived} (their barrier
     *                      admission still requires a consumed waiver lookup)
     * @since 0.1
     */
    public record PositionResult(boolean complete, List<String> missingSteps, List<String> waivedSteps) {

        /**
         * @throws NullPointerException if a list is {@code null}
         */
        public PositionResult {
            missingSteps = List.copyOf(Objects.requireNonNull(missingSteps, "missingSteps"));
            waivedSteps = List.copyOf(Objects.requireNonNull(waivedSteps, "waivedSteps"));
        }
    }

    /**
     * Evaluates the positional Phase-Exit Completeness check for entering a step of order {@code targetOrder}.
     *
     * @param targetOrder the order being entered
     * @param steps       the descriptors of the plan instance's steps
     * @param records     the persisted step records by step id
     * @param context     the currency values for head-dependent lower-order steps
     * @return the completeness result with every missing lower-order step and the waived lower-order steps
     * @throws NullPointerException if a required argument or element is {@code null}
     */
    public PositionResult evaluatePosition(int targetOrder, Collection<FinalizeStepDescriptor> steps,
            Map<String, StepRecord> records, CurrencyContext context) {
        Objects.requireNonNull(steps, "steps");
        Objects.requireNonNull(records, "records");
        Objects.requireNonNull(context, "context");
        var missing = new ArrayList<String>();
        var waived = new ArrayList<String>();
        var lower = steps.stream().filter(step -> step.order() < targetOrder)
                .sorted(Comparator.comparingInt(FinalizeStepDescriptor::order)
                        .thenComparing(FinalizeStepDescriptor::name))
                .toList();
        for (var step : lower) {
            var stepRecord = records.get(step.name());
            if (!satisfied(step, stepRecord, context)) {
                missing.add(step.name());
            } else if (stepRecord.outcome() == StepRecord.Outcome.WAIVED) {
                waived.add(step.name());
            }
        }
        return new PositionResult(missing.isEmpty(), missing, waived);
    }

    /**
     * Whether a step record satisfies a barrier predicate by itself. A {@code waived} completion never does: the
     * Pre-Merge Review Barrier still evaluates {@code HEAD} and admits a failure only through a waiver lookup that logs
     * a consumption.
     *
     * @param stepRecord the step record; {@code null} for a missing step
     * @return {@code true} only for a settled {@code done} or {@code skipped} record; {@code false} for a waived record
     *         and for every unsettled or failed one
     */
    public static boolean satisfiesBarrierPredicate(@Nullable StepRecord stepRecord) {
        if (stepRecord == null || stepRecord.openFiring()) {
            return false;
        }
        var firingOutcome = stepRecord.currentFiring().map(Firing::outcome);
        return switch (stepRecord.outcome()) {
            case DONE -> firingOutcome.filter(Firing.Outcome.DONE::equals).isPresent();
            case SKIPPED -> firingOutcome.filter(Firing.Outcome.SKIPPED::equals).isPresent();
            default -> false;
        };
    }

    private static boolean satisfied(FinalizeStepDescriptor step, @Nullable StepRecord stepRecord,
            CurrencyContext context) {
        if (stepRecord == null || stepRecord.openFiring()) {
            return false;
        }
        var current = stepRecord.currentFiring();
        if (current.isEmpty()) {
            return false;
        }
        var firing = current.get();
        if (firing.loopBackIteration() < context.remediationRound()) {
            return false;
        }
        var outcome = stepRecord.outcome();
        if (outcome == StepRecord.Outcome.WAIVED) {
            return firing.outcome() == Firing.Outcome.WAIVED && stepRecord.waiverRef() != null;
        }
        if (outcome != StepRecord.Outcome.DONE && outcome != StepRecord.Outcome.SKIPPED) {
            return false;
        }
        var expected = outcome == StepRecord.Outcome.DONE ? Firing.Outcome.DONE : Firing.Outcome.SKIPPED;
        if (firing.outcome() != expected) {
            return false;
        }
        if (!step.headDependent()) {
            return true;
        }
        var recordedHead = stepRecord.headAtCompletion();
        var changed = context.changedPathsFor(recordedHead);
        if (changed.isEmpty()) {
            return false;
        }
        var decision = context.evaluator().evaluate(step, recordedHead, context.currentHeadSha(),
                context.rebaseReplayedCommits(), changed.get(), context.realizedFootprint());
        return decision.preserves();
    }

    private static StepRecord.Outcome mapOutcome(Firing.Outcome outcome) {
        return switch (outcome) {
            case RUNNING -> StepRecord.Outcome.RUNNING;
            case DONE -> StepRecord.Outcome.DONE;
            case FAILED -> StepRecord.Outcome.FAILED;
            case SKIPPED -> StepRecord.Outcome.SKIPPED;
            case WAIVED -> StepRecord.Outcome.WAIVED;
        };
    }
}
