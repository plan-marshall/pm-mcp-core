/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi.validation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DecisionPart;

/**
 * The model-supplied part of a refine submission, {@code submit:refine} (Phase Workflows § Six Quality Dimensions and
 * § Single-Batch Clarification &amp; Relaunch Ceiling): the six dimension scores, the optional batched clarification
 * prompt, and no evidence class.
 * <p>
 * The submission is refused with {@link #INVALID_LINK_ARGS} when its {@code refine_prompt} carries more than
 * {@value #MAX_PROMPT_PARTS} parts, or when it names an {@code evidence_class}: the server derives the evidence class
 * from its own records ({@link de.planmarshall.core.store.IntentAcceptance#evidenceClass}) and never takes it from the
 * model. Otherwise {@link #route} decides where the pass goes: a first pass whose prompt carries questions opens the
 * plan's clarification round whatever its score; a pass without questions below {@value #CONFIDENCE_THRESHOLD}
 * continues with {@code low_confidence_manual_review}; a pass that carries questions after the relaunch was used also
 * continues with {@code low_confidence_manual_review}, keeping those questions as
 * {@code facts.builder_open_questions}.
 * <p>
 * A Q-Gate remediation pass of {@code refine.analyze} never opens a clarification round (Phase Workflows §
 * Single-Batch Clarification &amp; Relaunch Ceiling, item 6): its questions and a below-threshold score are recorded
 * as {@code low_confidence_manual_review}, with the questions kept as {@code facts.builder_open_questions}. The
 * remediation adapter in {@code plan-marshall-mcp} owns that distinction and must not route a remediation pass
 * through the first-pass branch of {@link #route}; this helper takes no pass-kind input.
 * <p>
 * The scores are the six quality dimensions of the specification with their fixed weights: {@code correctness} 20 %,
 * {@code completeness} 20 %, {@code consistency} 20 %, {@code non_duplication} 10 %, {@code ambiguity} 20 % and
 * {@code module_mapping} 10 %; the confidence is the floored weighted sum.
 *
 * @param scores        the six raw dimension scores, each 0 to 100
 * @param refinePrompt  the clarification questions the prompt carries; empty when the submission carries none
 * @param evidenceClass the class a payload named; {@code null} always (the server derives it, never accepts it)
 * @since 0.1
 */
public record RefineSubmission(Scores scores, List<DecisionPart> refinePrompt, @Nullable String evidenceClass) {

    /** The refusal code of a submission the server refuses: an argument of the worker's submit. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    /** The most parts a {@code refine_prompt} carries. */
    public static final int MAX_PROMPT_PARTS = 4;

    /** The compiled confidence threshold against which the score is compared. */
    public static final int CONFIDENCE_THRESHOLD = 95;

    /** The most relaunches the refine task has; {@code refine_relaunch_count} of the status is 0 or 1. */
    public static final int MAX_RELAUNCH_COUNT = 1;

    /** The fact that flags a below-threshold pass or a pass whose questions the round no longer asks. */
    public static final String LOW_CONFIDENCE_MANUAL_REVIEW = "low_confidence_manual_review";

    /** The name of the fact that keeps operator questions the clarification round does not ask. */
    public static final String BUILDER_OPEN_QUESTIONS = "builder_open_questions";

    /**
     * @throws NullPointerException if the scores or the prompt are {@code null}, or a prompt part is {@code null}
     */
    public RefineSubmission {
        Objects.requireNonNull(scores, "scores");
        refinePrompt = List.copyOf(Objects.requireNonNull(refinePrompt, "refinePrompt"));
    }

    /**
     * The six quality dimension scores of a refine submission (Phase Workflows § Six Quality Dimensions).
     *
     * @param correctness   technical validity of references, APIs, flags and proposed fixes
     * @param completeness  scope boundaries, acceptance criteria, test expectations and dependencies
     * @param consistency   absence of internal contradictions or conflicting constraints
     * @param nonDuplication absence of redundant or overlapping requirement statements
     * @param ambiguity     single unambiguous interpretation of terminology and scope
     * @param moduleMapping confidence in mapping the request to concrete modules and directions
     * @since 0.1
     */
    @Builder
    public record Scores(int correctness, int completeness, int consistency, int nonDuplication, int ambiguity,
    int moduleMapping) {

        /** The lowest score a dimension takes. */
        public static final int MIN = 0;

        /** The highest score a dimension takes. */
        public static final int MAX = 100;

        /**
         * @throws IllegalArgumentException if a dimension lies outside {@value #MIN} to {@value #MAX}
         */
        public Scores {
            requireScore(correctness, "correctness");
            requireScore(completeness, "completeness");
            requireScore(consistency, "consistency");
            requireScore(nonDuplication, "non_duplication");
            requireScore(ambiguity, "ambiguity");
            requireScore(moduleMapping, "module_mapping");
        }

        /**
         * @return the fixed-weight confidence, floored to a whole number (0 to 100)
         */
        public int confidence() {
            return (20 * correctness + 20 * completeness + 20 * consistency + 10 * nonDuplication
                    + 20 * ambiguity + 10 * moduleMapping) / 100;
        }

        private static void requireScore(int value, String name) {
            if (value < MIN || value > MAX) {
                throw new IllegalArgumentException("'%s' lies between %d and %d: %d".formatted(name, MIN, MAX, value));
            }
        }
    }

    /** Where the pass goes, once the submission is accepted. */
    public sealed interface Routing permits ClarificationRound, Continue {
    }

    /**
     * The first pass carries questions while the refine relaunch is unused: it opens the plan's clarification round.
     *
     * @param batch the parts of the batch in {@code refine.awaiting_answers}
     * @since 0.1
     */
    public record ClarificationRound(List<DecisionPart> batch) implements Routing {

        /** @throws NullPointerException if the batch or a part is {@code null} */
        public ClarificationRound {
            batch = List.copyOf(Objects.requireNonNull(batch, "batch"));
            if (batch.isEmpty()) {
                throw new IllegalArgumentException("a clarification round carries at least one part");
            }
        }
    }

    /**
     * The pass continues without opening a clarification round.
     *
     * @param lowConfidenceManualReview whether the pass sets {@code low_confidence_manual_review} in its facts
     * @param openQuestions             the questions kept as {@code facts.builder_open_questions}; empty when none
     * @since 0.1
     */
    public record Continue(boolean lowConfidenceManualReview, List<DecisionPart> openQuestions) implements Routing {

        /** @throws NullPointerException if the list or a part is {@code null} */
        public Continue {
            openQuestions = List.copyOf(Objects.requireNonNull(openQuestions, "openQuestions"));
        }

        /**
         * @return the facts this routing contributes: {@code low_confidence_manual_review} when flagged, and
         *         {@code builder_open_questions} when questions are kept
         */
        public Map<String, Object> facts() {
            var facts = new LinkedHashMap<String, Object>();
            if (lowConfidenceManualReview) {
                facts.put(LOW_CONFIDENCE_MANUAL_REVIEW, Boolean.TRUE);
            }
            if (!openQuestions.isEmpty()) {
                facts.put(BUILDER_OPEN_QUESTIONS, openQuestions);
            }
            return Collections.unmodifiableMap(facts);
        }
    }

    /** The outcome of routing a refine submission. */
    public sealed interface Outcome permits Accepted, Refused {
    }

    /**
     * The submission is accepted and routed.
     *
     * @param routing where the pass goes
     * @since 0.1
     */
    public record Accepted(Routing routing) implements Outcome {

        /** @throws NullPointerException if the routing is {@code null} */
        public Accepted {
            Objects.requireNonNull(routing, "routing");
        }
    }

    /**
     * The submission is refused; its detail names the offending member and its code is {@link #INVALID_LINK_ARGS}.
     *
     * @param detail what the payload breaks
     * @since 0.1
     */
    public record Refused(String detail) implements Outcome {

        /** @throws NullPointerException if the detail is {@code null} */
        public Refused {
            Objects.requireNonNull(detail, "detail");
        }

        /** @return the refusal code, {@value RefineSubmission#INVALID_LINK_ARGS} */
        public String code() {
            return INVALID_LINK_ARGS;
        }
    }

    /**
     * Validates the submission and decides where the pass goes.
     *
     * @param submission            the refine submission
     * @param refineRelaunchCount   the plan's {@code refine_relaunch_count}: 0 while the relaunch is unused, 1 once
     *                              the round was used
     * @return the accepted routing, or the refusal naming the offending member
     * @throws NullPointerException     if the submission is {@code null}
     * @throws IllegalArgumentException if the relaunch count lies outside 0 to {@value #MAX_RELAUNCH_COUNT}
     */
    public static Outcome route(RefineSubmission submission, int refineRelaunchCount) {
        Objects.requireNonNull(submission, "submission");
        if (refineRelaunchCount < 0 || refineRelaunchCount > MAX_RELAUNCH_COUNT) {
            throw new IllegalArgumentException("'refine_relaunch_count' lies between 0 and %d: %d"
                    .formatted(MAX_RELAUNCH_COUNT, refineRelaunchCount));
        }
        if (submission.evidenceClass() != null) {
            return new Refused("the payload carries the server-derived field 'evidence_class': the server derives "
                    + "the class from its own records");
        }
        if (submission.refinePrompt().size() > MAX_PROMPT_PARTS) {
            return new Refused("the 'refine_prompt' carries %d parts, at most %d are allowed"
                    .formatted(submission.refinePrompt().size(), MAX_PROMPT_PARTS));
        }
        var prompt = submission.refinePrompt();
        if (refineRelaunchCount == 0 && !prompt.isEmpty()) {
            return new Accepted(new ClarificationRound(prompt));
        }
        if (!prompt.isEmpty()) {
            return new Accepted(new Continue(true, prompt));
        }
        if (submission.scores().confidence() < CONFIDENCE_THRESHOLD) {
            return new Accepted(new Continue(true, List.of()));
        }
        return new Accepted(new Continue(false, List.of()));
    }
}
