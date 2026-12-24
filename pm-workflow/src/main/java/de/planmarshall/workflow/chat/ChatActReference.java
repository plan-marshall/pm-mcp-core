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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.ChatTurn;

/**
 * The check of the references of the kind {@code act} a chat's reply names (State Catalogue, The Role Names an Act;
 * PM-WF-24): {@code {kind: act, act, subject}} names an operator act, the act one of those the clients offer on that
 * subject. The check runs at the reply's submit; an act its subject does not offer refuses the submit
 * {@code invalid_arguments}.
 * <p>
 * The class names and never performs: it holds no port that carries an act out. What a subject offers is asked of
 * {@link OfferedActs}, which the assembly implements from the actions it composes for the clients, so the reply is
 * checked against the same names the clients show. A reference of the kind {@code hold} names no act and is not
 * checked here.
 *
 * @since 0.1
 */
@UtilityClass
public class ChatActReference {

    /** The refusal code of a submit that names an act its subject does not offer. */
    public static final String INVALID_ARGUMENTS = "invalid_arguments";

    /**
     * The acts the clients offer on a subject now. The assembly implements it from the actions of the subject's
     * resource; it reads and changes nothing.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface OfferedActs {

        /**
         * @param subject the subject a reference names, as the reference states it
         * @return the names of the acts the clients offer on the subject; empty for a subject that offers none or
         *         does not exist
         */
        Set<String> of(String subject);
    }

    /**
     * The result of the check.
     *
     * @since 0.1
     */
    public sealed interface Verdict permits Verdict.Accepted, Verdict.Refused, Verdict.NotAnswered {

        /**
         * Every named act is offered by its subject.
         *
         * @since 0.1
         */
        record Accepted() implements Verdict {
        }

        /**
         * The references pass, and the reply was still not stored as the turn's answer: it passed the reply bound
         * and its turn failed {@code too_long}, or its turn had ended before the submit.
         *
         * @param reason why the turn holds no answer of this submit: {@link #TOO_LONG} or {@link #TURN_ENDED}
         * @since 0.1
         */
        record NotAnswered(String reason) implements Verdict {

            /** The submitted reply passed the reply bound. */
            public static final String TOO_LONG = "too_long";

            /** The turn had ended before the submit, as answered, stopped or failed. */
            public static final String TURN_ENDED = "turn_ended";

            /**
             * @throws NullPointerException if the reason is {@code null}
             */
            public NotAnswered {
                Objects.requireNonNull(reason, "reason");
            }
        }

        /**
         * A named act is not offered by its subject; the submit is refused and the reply's task stays executing.
         *
         * @param code   the refusal code, {@link #INVALID_ARGUMENTS}
         * @param detail the unoffered acts with their subjects
         * @since 0.1
         */
        record Refused(String code, String detail) implements Verdict {

            /**
             * @throws NullPointerException if a component is {@code null}
             */
            public Refused {
                Objects.requireNonNull(code, "code");
                Objects.requireNonNull(detail, "detail");
            }
        }
    }

    /**
     * Checks the references of a reply against the acts their subjects offer.
     *
     * @param refs    the references the reply names
     * @param offered the acts the clients offer on a subject
     * @return whether every act is offered, or the refusal naming those that are not
     */
    public static Verdict check(List<ChatTurn.Ref> refs, OfferedActs offered) {
        Objects.requireNonNull(refs, "refs");
        Objects.requireNonNull(offered, "offered");
        var unoffered = new ArrayList<String>();
        for (var ref : refs) {
            if (ref.kind() != ChatTurn.Ref.Kind.ACT) {
                continue;
            }
            var subject = Objects.requireNonNull(ref.subject(), "subject");
            if (!offered.of(subject).contains(ref.act())) {
                unoffered.add("%s on %s".formatted(ref.act(), subject));
            }
        }
        if (unoffered.isEmpty()) {
            return new Verdict.Accepted();
        }
        return new Verdict.Refused(INVALID_ARGUMENTS,
                "the subject does not offer the act: " + String.join(", ", unoffered));
    }
}
