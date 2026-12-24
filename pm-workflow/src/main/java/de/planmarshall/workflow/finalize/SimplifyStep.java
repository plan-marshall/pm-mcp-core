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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;


import lombok.Builder;
import lombok.Getter;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.OwnCall;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor.InputScope;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor.Lane;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor.LaneClass;
import de.planmarshall.workflow.finalize.ProposalRecord.Disposition;

/**
 * The {@code default:finalize-step-simplify} step and the two tasks of its firing (Phase Workflows § Finalize Step
 * Ordering Bands): the read-only review task {@code review-simplify} that submits proposals with the clone candidates as
 * evidence, and the writer task {@code simplify-apply} that applies the accepted subset in the plan worktree.
 * <p>
 * The review task carries no write tool and never takes the plan's writer slot, so the step itself declares
 * {@code mutatesSource == false} and files no finding: a clone candidate is evidence for the restraint ladder, never a
 * finding by itself. The apply task's change routes through {@code finalize.settle-commit} like every other change.
 * <p>
 * The review task also receives the plan's shortcuts as facts (Phase Workflows § Own Calls of a Writer, Reading): the
 * own calls of the kind {@code shortcut} with their site, limit and ending condition. A shortcut stands until the
 * condition that ends it has occurred, and that occurrence is a fact the operator or the plan recorded, handed in by
 * the caller, never what the model says: a submission with a proposal over the site of a shortcut that has not ended
 * is refused whole, naming the proposal and the shortcut, and records nothing.
 *
 * @since 0.1
 */
@UtilityClass
public final class SimplifyStep {

    /** The step id. */
    public static final String NAME = "default:finalize-step-simplify";

    /** The role of the review task, read-only. */
    public static final String REVIEW_ROLE = "review-simplify";

    /** The vocabulary of the review task. */
    public static final String SKILL = "skill://pm/finalize/simplify";

    /** The role of the apply task, the writer. */
    public static final String APPLY_ROLE = "implement";

    /** The state a change of the apply task routes through. */
    public static final String SETTLE_STATE = "finalize.settle-commit";

    /** The fact that carries the clone candidates to the review task. */
    public static final String CLONE_CANDIDATES = "clone_candidates";

    /** The fact that carries the recorded proposals to the apply task. */
    public static final String PROPOSALS = "proposals";

    /** The fact that carries the plan's shortcuts to the review task; absent for a plan without a shortcut. */
    public static final String SHORTCUTS_FACT = "shortcuts";

    /** The refusal code of a submission with a proposal over the site of a shortcut that has not ended. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    /** The name of the proposal-record list parameter, as a null refusal names it. */
    private static final String RECORDS = "records";

    /**
     * @return the descriptor of the step, read-only at order 5
     */
    public static FinalizeStepDescriptor descriptor() {
        return FinalizeStepDescriptor.builder()
                .name(NAME)
                .order(FinalizeStepDescriptor.SIMPLIFY_ORDER)
                .defaultOn(true)
                .presets(Set.of())
                .description("Reviews the touched code for simplifications and proposes them, read-only")
                .mutatesSource(false)
                .headDependent(true)
                .inputScope(InputScope.PLAN_FOOTPRINT)
                .verdictInputs(List.of())
                .advancesMainViaRebase(false)
                .postRunReview(false)
                .reads(List.of("worktree", "outline", "intent"))
                .destroys(List.of())
                .recordsFacts(List.of("work_performed", CLONE_CANDIDATES, PROPOSALS))
                .lane(Lane.builder()
                        .laneClass(LaneClass.PRUNABLE)
                        .tier(null)
                        .prunableWhen("land_lane")
                        .costSize("M")
                        .build())
                .requires(List.of())
                .configurable(List.of())
                .persona(REVIEW_ROLE)
                .requiresPromptFields(List.of())
                .cannotReach(null)
                .filesFindings(List.of())
                .build();
    }

    /**
     * @return the review task, which carries no write tool and never takes the plan's writer slot
     */
    public static ReviewTask reviewTask() {
        return ReviewTask.builder()
                .role(REVIEW_ROLE)
                .skill(SKILL)
                .carriesWriteTool(false)
                .takesWriterSlot(false)
                .build();
    }

    /**
     * @param candidates the clone candidates the server computed before the task
     * @return the facts of the review task
     */
    public static Map<String, Object> reviewFacts(List<CloneCandidate> candidates) {
        Objects.requireNonNull(candidates, "candidates");
        var facts = new LinkedHashMap<String, Object>();
        facts.put(CLONE_CANDIDATES, List.copyOf(candidates));
        return Map.copyOf(facts);
    }

    /**
     * @param calls the own calls of the plan ({@link OwnCallsSection#of(List)})
     * @param ended the identifiers ({@code D-<n>}) of the shortcuts whose ending condition is recorded as occurred by
     *              the operator or the plan; never taken from a model's submission
     * @return the shortcuts among the own calls, in their order, each with whether it has ended
     * @throws NullPointerException if an argument is {@code null}
     */
    public static List<Shortcut> shortcuts(List<OwnCallsSection.Listed> calls, Set<String> ended) {
        Objects.requireNonNull(calls, "calls");
        Objects.requireNonNull(ended, "ended");
        var shortcuts = new ArrayList<Shortcut>();
        for (var listed : calls) {
            var call = listed.recorded().call();
            var path = call.sitePath();
            if (call.kind() != OwnCall.Kind.SHORTCUT || path.isEmpty()) {
                continue;
            }
            var id = listed.recorded().decisionId();
            shortcuts.add(Shortcut.builder().decisionId(id).site(String.valueOf(call.site())).sitePath(path.get())
                    .limit(String.valueOf(call.limit())).endsWhen(String.valueOf(call.endsWhen()))
                    .ended(ended.contains(id)).build());
        }
        return List.copyOf(shortcuts);
    }

    /**
     * @param candidates the clone candidates the server computed before the task
     * @param shortcuts  the plan's shortcuts ({@link #shortcuts(List, Set)})
     * @return the facts of the review task: the clone candidates and, for a plan with a shortcut, under
     *         {@value #SHORTCUTS_FACT} per shortcut its {@code id}, {@code site} (the path with its line),
     *         {@code limit}, {@code ends_when} and {@code ended}; a plan without a shortcut has no such member
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Map<String, Object> reviewFacts(List<CloneCandidate> candidates, List<Shortcut> shortcuts) {
        Objects.requireNonNull(candidates, "candidates");
        Objects.requireNonNull(shortcuts, SHORTCUTS_FACT);
        var facts = new LinkedHashMap<String, Object>();
        facts.put(CLONE_CANDIDATES, List.copyOf(candidates));
        if (!shortcuts.isEmpty()) {
            facts.put(SHORTCUTS_FACT, shortcuts.stream().map(Shortcut::asFact).toList());
        }
        return Map.copyOf(facts);
    }

    /**
     * Records a submission of {@code submit:simplify} as proposal records, each open, unless a proposal names the
     * file of the site of a shortcut that has not ended: a proposal carries a file and no line, so every change of
     * that file could remove or rewrite the site. The file is compared without its empty and {@code .} segments.
     *
     * @param proposals   the submitted proposals
     * @param firstNumber the next free proposal number of the plan
     * @param shortcuts   the plan's shortcuts ({@link #shortcuts(List, Set)})
     * @return the records, in submission order
     * @throws ProposalRefused          if a proposal names the file of the site of a shortcut that has not ended;
     *                                  nothing is recorded
     * @throws IllegalArgumentException if the first number is below 1
     */
    public static List<ProposalRecord> recordProposals(List<SimplifyProposal> proposals, int firstNumber,
            List<Shortcut> shortcuts) {
        Objects.requireNonNull(proposals, PROPOSALS);
        Objects.requireNonNull(shortcuts, SHORTCUTS_FACT);
        for (var index = 0; index < proposals.size(); index++) {
            var standing = standingAt(proposals.get(index).file(), shortcuts);
            if (standing.isPresent()) {
                throw new ProposalRefused(index, standing.get());
            }
        }
        return open(proposals, firstNumber);
    }

    private static Optional<Shortcut> standingAt(String file, List<Shortcut> shortcuts) {
        var named = normalized(file);
        return shortcuts.stream()
                .filter(shortcut -> !shortcut.ended() && normalized(shortcut.sitePath()).equals(named))
                .findFirst();
    }

    /** The path without its empty and its {@code .} segments, so two spellings of one file compare equal. */
    private static String normalized(String path) {
        return Arrays.stream(path.split("/")).filter(segment -> !segment.isEmpty() && !".".equals(segment))
                .collect(Collectors.joining("/"));
    }

    private static List<ProposalRecord> open(List<SimplifyProposal> proposals, int firstNumber) {
        if (firstNumber < 1) {
            throw new IllegalArgumentException("the first proposal number is at least 1: " + firstNumber);
        }
        var records = new ArrayList<ProposalRecord>();
        for (var index = 0; index < proposals.size(); index++) {
            records.add(new ProposalRecord("SP-" + (firstNumber + index), proposals.get(index), Disposition.OPEN));
        }
        return List.copyOf(records);
    }

    /**
     * @param records the open proposal records
     * @return the facts of the apply task
     */
    public static Map<String, Object> applyFacts(List<ProposalRecord> records) {
        Objects.requireNonNull(records, RECORDS);
        var facts = new LinkedHashMap<String, Object>();
        facts.put(PROPOSALS, List.copyOf(records));
        return Map.copyOf(facts);
    }

    /**
     * Applies the accepted subset: every accepted proposal becomes {@code accepted}, every other open proposal
     * {@code declined}.
     *
     * @param records  the proposal records of the firing
     * @param accepted the proposal ids the task accepted, possibly empty
     * @return the records after the apply and whether the step routes through {@value #SETTLE_STATE}
     * @throws IllegalArgumentException if an accepted id is not an open proposal of the firing
     */
    public static ApplyResult apply(List<ProposalRecord> records, List<String> accepted) {
        Objects.requireNonNull(records, RECORDS);
        Objects.requireNonNull(accepted, "accepted");
        for (var id : accepted) {
            var known = records.stream().anyMatch(proposal -> proposal.proposalId().equals(id)
                    && proposal.disposition() == Disposition.OPEN);
            if (!known) {
                throw new IllegalArgumentException("the accepted id '%s' is no open proposal of the firing"
                        .formatted(id));
            }
        }
        var updated = records.stream().map(proposal -> {
            if (proposal.disposition() != Disposition.OPEN) {
                return proposal;
            }
            return proposal.with(accepted.contains(proposal.proposalId())
                    ? Disposition.ACCEPTED
                    : Disposition.DECLINED);
        }).toList();
        return new ApplyResult(updated, !accepted.isEmpty());
    }

    /**
     * The review task of the step.
     *
     * @param role            the role
     * @param skill           the vocabulary
     * @param carriesWriteTool whether the task may write
     * @param takesWriterSlot whether the task takes the plan's writer slot
     * @since 0.1
     */
    @Builder
    public record ReviewTask(String role, String skill, boolean carriesWriteTool, boolean takesWriterSlot) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public ReviewTask {
            Objects.requireNonNull(role, "role");
            Objects.requireNonNull(skill, "skill");
        }
    }

    /**
     * One shortcut of the plan as the review task is given it.
     *
     * @param decisionId the identifier of the own call, {@code D-<n>}
     * @param site       the site, {@code <path>:<line>}
     * @param sitePath   the path of the site
     * @param limit      what the shortcut accepts
     * @param endsWhen   the condition that ends the shortcut
     * @param ended      whether that condition is recorded as occurred
     * @since 0.1
     */
    @Builder
    public record Shortcut(String decisionId, String site, String sitePath, String limit, String endsWhen,
    boolean ended) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Shortcut {
            Objects.requireNonNull(decisionId, "decisionId");
            Objects.requireNonNull(site, "site");
            Objects.requireNonNull(sitePath, "sitePath");
            Objects.requireNonNull(limit, "limit");
            Objects.requireNonNull(endsWhen, "endsWhen");
        }

        /** @return the shortcut as a fact of the review task */
        Map<String, Object> asFact() {
            var fact = new LinkedHashMap<String, Object>();
            fact.put("id", decisionId);
            fact.put("site", site);
            fact.put("limit", limit);
            fact.put("ends_when", endsWhen);
            fact.put("ended", ended);
            return fact;
        }
    }

    /**
     * The refusal of a submission of {@code submit:simplify}: a proposal names the file of the site of a shortcut
     * whose ending condition is not recorded as occurred.
     *
     * @since 0.1
     */
    @Getter
    public static final class ProposalRefused extends IllegalArgumentException {

        private static final long serialVersionUID = 1L;

        /** The index of the refused proposal in the submission, from 0. */
        private final int index;

        /** The identifier of the shortcut the proposal would remove or rewrite, {@code D-<n>}. */
        private final String shortcutId;

        ProposalRefused(int index, Shortcut shortcut) {
            super("proposals[%d] changes '%s', the site of the shortcut %s (%s), which stands until: %s".formatted(
                    index, shortcut.sitePath(), shortcut.decisionId(), shortcut.site(), shortcut.endsWhen()));
            this.index = index;
            this.shortcutId = shortcut.decisionId();
        }

        /** @return the refusal code, {@value SimplifyStep#INVALID_LINK_ARGS} */
        public String code() {
            return INVALID_LINK_ARGS;
        }

        /** @return the detail of the refusal, naming the proposal and the shortcut */
        public String detail() {
            return getMessage();
        }
    }

    /**
     * The result of applying a submission of {@code apply}.
     *
     * @param records the records after the apply
     * @param applied whether at least one proposal was accepted, which routes the change through
     *                {@value SimplifyStep#SETTLE_STATE}
     * @since 0.1
     */
    public record ApplyResult(List<ProposalRecord> records, boolean applied) {

        /**
         * @throws NullPointerException if the records are {@code null}
         */
        public ApplyResult {
            records = List.copyOf(Objects.requireNonNull(records, RECORDS));
        }

        /** @return the state the applied change routes through */
        public String settleState() {
            return SETTLE_STATE;
        }
    }
}
