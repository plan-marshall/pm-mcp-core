/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import java.util.List;
import java.util.Objects;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.QuestionRecord.Reversibility;

/**
 * The confirmation before a decision is recorded (Model Work § The Decision Structure; State Catalogue §
 * {@code decision.confirm}, § {@code decision.record}). A decision with more than one part, or one whose reversibility
 * is not {@code reversible}, goes through {@code decision.confirm} before {@code decision.record}; the confirmation
 * shows the whole answer part by part with what follows from it as the runtime composes it, with {@code confirm} and
 * {@code back} (back returns to the answer). A single reversible part is recorded without it.
 *
 * @since 0.1
 */
@UtilityClass
public class DecisionConfirmation {

    /** The state that shows the confirmation. */
    public static final String STATE = "decision.confirm";

    /** The state the answer returns to on {@code back}. */
    public static final String ANSWER_STATE = "decision.answer";

    /** The state a confirmed answer enters. */
    public static final String RECORD_STATE = "decision.record";

    /**
     * What the operator does at the confirmation.
     *
     * @since 0.1
     */
    public enum Act {

        /** Confirms the composed answer and records it. */
        CONFIRM("confirm"),
        /** Returns to the answer without recording it. */
        BACK("back");

        private final String wireName;

        Act(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the act in a record */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One part of the composed answer shown at the confirmation.
     *
     * @param questionText the part's question
     * @param answer       the answer part by part
     * @param consequences what follows from the answer, as the runtime composes it
     * @since 0.1
     */
    public record AnsweredPart(String questionText, String answer, List<String> consequences) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public AnsweredPart {
            Objects.requireNonNull(questionText, "questionText");
            Objects.requireNonNull(answer, "answer");
            consequences = List.copyOf(consequences);
        }
    }

    /**
     * The whole answer shown part by part with what follows from it.
     *
     * @param parts the parts in the decision's order
     * @since 0.1
     */
    public record Confirmation(List<AnsweredPart> parts) {

        /**
         * @throws NullPointerException     if the parts are {@code null}
         * @throws IllegalArgumentException if there is no part
         */
        public Confirmation {
            parts = List.copyOf(parts);
            if (parts.isEmpty()) {
                throw new IllegalArgumentException("A confirmation shows at least one part");
            }
        }
    }

    /**
     * Where one confirmation act leads.
     *
     * @param stateId        the state the act enters
     * @param answerRecorded whether the act records the answer
     * @since 0.1
     */
    public record Outcome(String stateId, boolean answerRecorded) {

        /** @throws NullPointerException if the state id is {@code null} */
        public Outcome {
            Objects.requireNonNull(stateId, "stateId");
        }
    }

    /**
     * @param reversibility how reversible the decision is
     * @param partCount     how many parts the decision has
     * @return whether the confirmation is required before recording
     */
    public static boolean requiresConfirmation(Reversibility reversibility, int partCount) {
        Objects.requireNonNull(reversibility, "reversibility");
        if (partCount < 1) {
            throw new IllegalArgumentException("A decision has at least one part: " + partCount);
        }
        return partCount > 1 || reversibility != Reversibility.REVERSIBLE;
    }

    /**
     * @param reversibility how reversible the decision is
     * @param partCount     how many parts the decision has
     * @return {@code decision.confirm} when confirmation is required, {@code decision.record} otherwise
     */
    public static String stateAfterAnswer(Reversibility reversibility, int partCount) {
        return requiresConfirmation(reversibility, partCount) ? STATE : RECORD_STATE;
    }

    /**
     * Composes the confirmation shown to the operator.
     *
     * @param parts the answered parts with what follows from each
     * @return the confirmation
     */
    public static Confirmation show(List<AnsweredPart> parts) {
        return new Confirmation(parts);
    }

    /**
     * Applies one confirmation act: {@code confirm} records the answer, {@code back} returns to the answer and leaves
     * it unrecorded.
     *
     * @param act the operator's act
     * @return where the act leads
     */
    public static Outcome act(Act act) {
        return switch (Objects.requireNonNull(act, "act")) {
            case CONFIRM -> new Outcome(RECORD_STATE, true);
            case BACK -> new Outcome(ANSWER_STATE, false);
        };
    }
}
