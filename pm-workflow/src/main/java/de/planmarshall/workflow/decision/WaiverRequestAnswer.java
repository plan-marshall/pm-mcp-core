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
import java.util.Optional;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.WaiverRequest;
import de.planmarshall.core.store.WaiverRequestOutcome;

/**
 * The answer to a waiver request (Model Work § Delivery to the Operator; Store Schemas § Waiver Request Record). A
 * waiver request is answered only by {@code waive} or {@code decline}; both are operator overrides, with no
 * preselection, no interpretation and no chat. It is never a decision and writes no decision-log line. Declining
 * records the outcome {@code declined} and the remediation unit goes on.
 *
 * @since 0.1
 */
@UtilityClass
public class WaiverRequestAnswer {

    /** The operator's act of granting the requested waiver. */
    public static final String WAIVE = "waive";

    /** The operator's act of declining the request. */
    public static final String DECLINE = "decline";

    /** The outcome of a declined request. */
    public static final String DECLINED = "declined";

    /** The refusal code of an own-words answer to a waiver request. */
    public static final String OWN_WORDS_REFUSED = "own_words_refused";

    /** The refusal code of a chat on a waiver request. */
    public static final String CHAT_REFUSED = "chat_refused";

    /** The refusal code of an answer to a request that is already answered. */
    public static final String ALREADY_ANSWERED = "already_answered";

    /** The refusal code of a waiver answer without a waiver outcome or id. */
    public static final String INVALID_WAIVE = "invalid_waive";

    /**
     * One attempt to answer a waiver request.
     *
     * @since 0.1
     */
    public sealed interface Attempt permits Waive, Decline, OwnWords, Chat {
    }

    /**
     * The operator waived the request.
     *
     * @param waiverId the waiver that answered it, {@code W-} and digits
     * @param outcome  the waiver's outcome, {@code waived} or {@code raised}
     * @param answered the operator's act
     * @since 0.1
     */
    public record Waive(String waiverId, WaiverRequestOutcome outcome, WaiverRequest.Answered answered)
            implements Attempt {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Waive {
            Objects.requireNonNull(waiverId, "waiverId");
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(answered, "answered");
        }
    }

    /**
     * The operator declined the request.
     *
     * @param answered the operator's act, with its reason where one was given
     * @since 0.1
     */
    public record Decline(WaiverRequest.Answered answered) implements Attempt {

        /** @throws NullPointerException if the answer is {@code null} */
        public Decline {
            Objects.requireNonNull(answered, "answered");
        }
    }

    /**
     * An own-words answer, which a waiver request refuses.
     *
     * @param words the words offered
     * @since 0.1
     */
    public record OwnWords(String words) implements Attempt {

        /** @throws NullPointerException if the words are {@code null} */
        public OwnWords {
            Objects.requireNonNull(words, "words");
        }
    }

    /**
     * A chat on a waiver request, which a waiver request refuses.
     *
     * @param text the chat text offered
     * @since 0.1
     */
    public record Chat(String text) implements Attempt {

        /** @throws NullPointerException if the text is {@code null} */
        public Chat {
            Objects.requireNonNull(text, "text");
        }
    }

    /**
     * What answering a waiver request produced.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Answered, Refused {

        /**
         * @return the decision-log line the answer writes; always empty because a waiver request is never a decision
         */
        Optional<DecisionRecord> decisionLogLine();
    }

    /**
     * The request was answered by the operator's waiver or decline.
     *
     * @param request              the answered request with its outcome set
     * @param outcome              the outcome set on the request
     * @param remediationContinues whether the remediation unit goes on after the answer
     * @since 0.1
     */
    public record Answered(WaiverRequest request, WaiverRequestOutcome outcome, boolean remediationContinues)
            implements Outcome {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Answered {
            Objects.requireNonNull(request, "request");
            Objects.requireNonNull(outcome, "outcome");
        }

        @Override
        public Optional<DecisionRecord> decisionLogLine() {
            return Optional.empty();
        }
    }

    /**
     * The attempt was refused; the request stays pending.
     *
     * @param code   the refusal code
     * @param detail what the refusal says
     * @since 0.1
     */
    public record Refused(String code, String detail) implements Outcome {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Refused {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(detail, "detail");
        }

        @Override
        public Optional<DecisionRecord> decisionLogLine() {
            return Optional.empty();
        }
    }

    /** @return whether a waiver request offers a preselection */
    public static boolean offersPreselection() {
        return false;
    }

    /** @return whether a waiver request offers an interpretation of own words */
    public static boolean offersInterpretation() {
        return false;
    }

    /** @return whether a waiver request offers a chat */
    public static boolean offersChat() {
        return false;
    }

    /**
     * Answers a waiver request by the operator's {@code waive} or {@code decline}. An own-words answer, a chat and an
     * answer to an already answered request are refused without changing the request.
     *
     * @param request the pending waiver request
     * @param attempt the operator's attempt to answer it
     * @return the answered outcome or the refusal
     */
    public static Outcome answer(WaiverRequest request, Attempt attempt) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(attempt, "attempt");
        if (request.outcome() != null) {
            return new Refused(ALREADY_ANSWERED, "the waiver request is answered already");
        }
        return switch (attempt) {
            case Waive waive -> answerWaive(request, waive);
            case Decline decline -> new Answered(request.toBuilder().outcome(WaiverRequestOutcome.DECLINED)
                    .answered(decline.answered()).build(), WaiverRequestOutcome.DECLINED, true);
            case OwnWords _ -> new Refused(OWN_WORDS_REFUSED, "a waiver request takes no own words");
            case Chat _ -> new Refused(CHAT_REFUSED, "a waiver request offers no chat");
        };
    }

    private static Outcome answerWaive(WaiverRequest request, Waive waive) {
        if (waive.outcome() != WaiverRequestOutcome.WAIVED && waive.outcome() != WaiverRequestOutcome.RAISED) {
            return new Refused(INVALID_WAIVE, "a waiver answer grants a met waiver or a raise");
        }
        if (!waive.waiverId().matches("W-\\d+")) {
            return new Refused(INVALID_WAIVE, "the waiver id is W- and digits: " + waive.waiverId());
        }
        return new Answered(request.toBuilder().outcome(waive.outcome()).waiverId(waive.waiverId())
                .answered(waive.answered()).build(), waive.outcome(), false);
    }
}
