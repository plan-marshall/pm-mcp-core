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

import java.util.Objects;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.QuestionRecord.AnswerKind;

/**
 * The read-back of the interpretation of the operator's own words (Model Work § Answers in the Operator's Own Words;
 * State Catalogue § {@code decision.read-back}). The read-back shows "I understood: ..." beside the operator's words
 * and records nothing before the operator confirms it. Words that fit no option are offered as the operator's own
 * option, in the operator's words, never as the closest option. The operator can {@code confirm}, {@code edit} (new
 * words, interpreted again) or {@code choose} an option instead.
 *
 * @since 0.1
 */
@UtilityClass
public class ReadBack {

    /** The state that shows the read-back. */
    public static final String STATE = "decision.read-back";

    /** The state the confirmed or chosen answer enters. */
    public static final String ANSWER_STATE = "decision.answer";

    /** The state new words are interpreted in. */
    public static final String INTERPRET_STATE = "decision.interpret";

    /** The text that introduces the read-back. */
    public static final String UNDERSTOOD_PREFIX = "I understood: ";

    /**
     * The read-back shown to the operator: the sentence read beside the operator's words. A result that is the
     * operator's own option carries the words themselves; no answer is recorded before the operator acts.
     *
     * @param words     the operator's words, verbatim
     * @param reading   the one-sentence reading
     * @param ownOption the offered own option in the operator's words; {@code null} unless the result is an own option
     * @since 0.1
     */
    public record Prompt(String words, String reading, @Nullable String ownOption) {

        /**
         * @throws NullPointerException     if the words or reading are {@code null}
         * @throws IllegalArgumentException if the reading is blank
         */
        public Prompt {
            Objects.requireNonNull(words, "words");
            Objects.requireNonNull(reading, "reading");
            if (reading.isBlank()) {
                throw new IllegalArgumentException("A read-back reading is not blank");
            }
        }

        /** @return the read-back sentence shown beside the words */
        public String text() {
            return UNDERSTOOD_PREFIX + reading;
        }
    }

    /**
     * What the operator does at the read-back.
     *
     * @since 0.1
     */
    public enum Act {

        /** Takes the interpretation as the answer. */
        CONFIRM("confirm"),
        /** Replaces the words and interprets them again. */
        EDIT("edit"),
        /** Chooses an option instead of the words. */
        CHOOSE("choose");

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
     * Where one read-back act leads.
     *
     * @param stateId        the state the act enters
     * @param answerRecorded whether the act records an answer
     * @param value          the branch key, the new words or the delegation marker; {@code null} where none applies
     * @param condition      the condition of a confirmed option with a condition; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record Transition(String stateId, boolean answerRecorded, @Nullable String value,
    @Nullable String condition) {

        /** @throws NullPointerException if the state id is {@code null} */
        public Transition {
            Objects.requireNonNull(stateId, "stateId");
        }
    }

    /**
     * Shows the read-back of an understood result.
     *
     * @param words  the operator's words, verbatim
     * @param result the understood result of the interpretation
     * @return the read-back prompt
     */
    public static Prompt show(String words, OwnWordsInterpretation.Result result) {
        Objects.requireNonNull(result, "result");
        var ownOption = result.kind() == OwnWordsInterpretation.ResultKind.OWN_OPTION ? words : null;
        return new Prompt(words, result.reading(), ownOption);
    }

    /**
     * Applies one read-back act.
     *
     * @param part      the part the words answer
     * @param prompt    the read-back shown to the operator
     * @param result    the understood result the read-back shows
     * @param act       what the operator did
     * @param newWords  the new words of an {@code edit}; {@code null} otherwise
     * @param branchKey the option of a {@code choose}; {@code null} otherwise
     * @return the transition the act leads to
     * @throws IllegalArgumentException if the act lacks its value, the option is not offered, the result is unclear, or
     *                                  the prompt does not show the result (another reading, an own option outside an
     *                                  own-option result, or an own option that is not the operator's words)
     */
    public static Transition act(DecisionPart part, Prompt prompt, OwnWordsInterpretation.Result result, Act act,
            @Nullable String newWords, @Nullable String branchKey) {
        Objects.requireNonNull(part, "part");
        Objects.requireNonNull(prompt, "prompt");
        Objects.requireNonNull(result, "result");
        Objects.requireNonNull(act, "act");
        requireMatchingPrompt(prompt, result);
        return switch (act) {
            case CONFIRM -> {
                if (result.kind() == OwnWordsInterpretation.ResultKind.UNCLEAR) {
                    throw new IllegalArgumentException("An unclear result is not confirmed at the read-back");
                }
                var condition = result.kind() == OwnWordsInterpretation.ResultKind.OPTION_WITH_CONDITION
                        ? result.condition()
                        : null;
                yield new Transition(ANSWER_STATE, true, confirmedValue(result, prompt), condition);
            }
            case EDIT -> {
                if (newWords == null || newWords.isBlank()) {
                    throw new IllegalArgumentException("Edit replaces the words with not-blank words");
                }
                yield new Transition(INTERPRET_STATE, false, newWords, null);
            }
            case CHOOSE -> {
                if (branchKey == null || !part.offers(branchKey)) {
                    throw new IllegalArgumentException("Choose names an option the part offers: " + branchKey);
                }
                yield new Transition(ANSWER_STATE, true, branchKey, null);
            }
        };
    }

    /**
     * Refuses a prompt that does not show the given result, and an unclear result, which has no read-back action.
     * The own option of the prompt belongs to an own-option result and is the operator's words verbatim.
     */
    private static void requireMatchingPrompt(Prompt prompt, OwnWordsInterpretation.Result result) {
        if (result.kind() == OwnWordsInterpretation.ResultKind.UNCLEAR) {
            throw new IllegalArgumentException("An unclear result has no read-back action");
        }
        if (!prompt.reading().equals(result.reading())) {
            throw new IllegalArgumentException("The read-back prompt does not show the result's reading");
        }
        var ownOption = result.kind() == OwnWordsInterpretation.ResultKind.OWN_OPTION;
        if (ownOption != (prompt.ownOption() != null)) {
            throw new IllegalArgumentException("The read-back prompt's own option disagrees with the result");
        }
        if (ownOption && !prompt.ownOption().equals(prompt.words())) {
            throw new IllegalArgumentException("The read-back own option is the operator's words verbatim");
        }
    }

    /**
     * @param kind a confirmed interpretation result
     * @return how the answer is recorded in the question log
     */
    public static AnswerKind answerKind(OwnWordsInterpretation.ResultKind kind) {
        Objects.requireNonNull(kind, "kind");
        return switch (kind) {
            case OPTION, OPTION_WITH_CONDITION -> AnswerKind.INTERPRETED;
            case OWN_OPTION -> AnswerKind.OWN_OPTION;
            case DELEGATION -> AnswerKind.DELEGATED;
            case UNCLEAR -> throw new IllegalArgumentException("An unclear result is no answer");
        };
    }

    private static String confirmedValue(OwnWordsInterpretation.Result result, Prompt prompt) {
        return switch (result.kind()) {
            case OPTION, OPTION_WITH_CONDITION -> Objects.requireNonNull(result.branchKey(), "branchKey");
            case OWN_OPTION -> Objects.requireNonNull(prompt.ownOption(), "ownOption");
            case DELEGATION -> "delegated";
            case UNCLEAR -> throw new IllegalArgumentException("An unclear result is no answer");
        };
    }
}
