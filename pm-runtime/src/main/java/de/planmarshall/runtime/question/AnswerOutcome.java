/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.question;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

import de.planmarshall.core.store.QuestionRecord;

/**
 * What the one answer endpoint answered (Model Work Specification, Answers &amp; Amendments): the lines it added to
 * the transaction — one answered line per answered part and a withdrawn closing line for every still-open dependent
 * part the answer did not take — or the refusal with the error code the clients receive. A refusal adds nothing to
 * the transaction, so the record the answer was about does not change.
 *
 * @since 0.1
 */
public sealed interface AnswerOutcome permits AnswerOutcome.Accepted, AnswerOutcome.Refused {

    /**
     * @param lines the lines added to the transaction: one answered line per answered part and a withdrawn closing
     *              line with reason {@code dependency_not_taken} for each still-open dependent part the answer did
     *              not take
     * @since 0.1
     */
    record Accepted(List<QuestionRecord> lines) implements AnswerOutcome {

        /** @throws NullPointerException if the lines are {@code null} */
        public Accepted {
            lines = List.copyOf(lines);
            if (lines.isEmpty()) {
                throw new IllegalArgumentException("An accepted answer adds at least one line");
            }
        }
    }

    /**
     * The answer was refused. The reason names the error code the clients receive.
     *
     * @param reason          why the answer was refused
     * @param currentRevision the current revision of the decision, for {@link Reason#CONFLICT} with its current
     *                        revision; empty otherwise
     * @param detail          what the refusal says
     * @since 0.1
     */
    record Refused(Reason reason, OptionalInt currentRevision, String detail) implements AnswerOutcome {

        /**
         * @throws NullPointerException if the reason or the detail is {@code null}
         */
        public Refused {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(detail, "detail");
            if (reason == Reason.CONFLICT && currentRevision.isEmpty()) {
                throw new IllegalArgumentException("A conflict names the current revision");
            }
        }

        /** @return the error code of the refusal */
        public String code() {
            return reason.code();
        }
    }

    /**
     * Why the endpoint refused an answer; each reason is one error code of the clients.
     *
     * @since 0.1
     */
    enum Reason {

        /** An answer to an older revision than the current one. */
        CONFLICT("conflict"),
        /** A second answer, or an answer to a closed decision. */
        ALREADY_ANSWERED("already_answered"),
        /** An answer the part does not allow. */
        INVALID_ANSWER("invalid_answer"),
        /** An answer to a part whose dependency is unanswered or answered with another option. */
        DEPENDENCY_UNANSWERED("dependency_unanswered"),
        /** The log or a part's envelope cannot be read. */
        UNREADABLE("unreadable");

        private final String code;

        Reason(String code) {
            this.code = code;
        }

        /** @return the error code the clients receive */
        public String code() {
            return code;
        }
    }

    /**
     * @return the lines the answer added to the transaction, when the answer was accepted: one {@code ANSWERED} line
     *         per answered part and one {@code WITHDRAWN} closing line for every still-open dependent part the answer
     *         did not take
     */
    default Optional<List<QuestionRecord>> answeredLines() {
        return this instanceof Accepted(List<QuestionRecord> lines) ? Optional.of(lines) : Optional.empty();
    }

    /** @return the refusal, when the answer was refused */
    default Optional<Refused> refusal() {
        return this instanceof Refused refused ? Optional.of(refused) : Optional.empty();
    }

    /** @return whether the answer was accepted */
    default boolean accepted() {
        return this instanceof Accepted;
    }

    /** @return a refusal that carries no revision */
    static Refused refused(Reason reason, String detail) {
        return new Refused(reason, OptionalInt.empty(), detail);
    }

    /** @return a conflict carrying the current revision */
    static Refused conflict(int currentRevision, String detail) {
        return new Refused(Reason.CONFLICT, OptionalInt.of(currentRevision), detail);
    }
}