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
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatRecordStore;
import de.planmarshall.core.store.DecisionPart;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.workflow.chat.ChatSubject;
import de.planmarshall.workflow.decision.DecisionScopes.ChatOffer;
import de.planmarshall.workflow.decision.DecisionScopes.EntryKind;
import de.planmarshall.workflow.decision.DecisionScopes.RoutedRole;

/**
 * The chat inside a decision (state-catalogue.adoc § Chatting with the Planning Role, Apply paths, <i>A decision</i>;
 * State Catalogue § {@code decision.chat}; PM-WF-24).
 * <p>
 * The chat never answers. An answer it proposes is {@linkplain #carry carried} to the decision as the operator's own
 * words and passes {@code decision.interpret} and {@code decision.read-back} unchanged: the interpreting task
 * receives the facts of {@link OwnWordsInterpretation#taskFacts}, which hold neither the recommendation nor the
 * votes, and an answer is recorded only by an act of the operator at the read-back. A waiver request and a decision of
 * the machine scope {@linkplain #offersChat offer no chat}. An answer in another channel closes the decision and
 * {@linkplain #answered ends the chat}; that an answer followed the chat is read from the question record's
 * {@code afterChat} and {@code chat} pair, which the answer transaction writes.
 *
 * @since 0.1
 */
@UtilityClass
public class DecisionChat {

    private static final String CARRIED = "carried";

    /**
     * How the planning role of a decision's chat is found.
     *
     * @param askingRole the role of the task that asked; {@code null} for a server-raised question
     * @param entryKind  the kind of a pending entry; {@code null} for every other scope
     * @param routedRole whether the routed role exists and qualifies, with the detail where it does not
     * @since 0.1
     */
    public record Routing(@Nullable String askingRole, @Nullable EntryKind entryKind, RoutedRole routedRole) {

        /** @throws NullPointerException if the routed role is {@code null} */
        public Routing {
            Objects.requireNonNull(routedRole, "routedRole");
        }
    }

    /**
     * A proposed answer on its way to the decision: the operator's own words, not yet interpreted and not recorded.
     *
     * @param words the proposed answer the operator accepted, verbatim
     * @since 0.1
     */
    public record Carried(String words) {

        /**
         * @throws NullPointerException     if the words are {@code null}
         * @throws IllegalArgumentException if the words are blank
         */
        public Carried {
            Objects.requireNonNull(words, "words");
            if (words.isBlank()) {
                throw new IllegalArgumentException("A proposed answer is not blank");
            }
        }

        /** @return the state the carried answer enters: the interpretation, never the answer */
        public String stateId() {
            return OwnWordsInterpretation.INTERPRET_STATE;
        }
    }

    /**
     * What an answer to the decision did to the decision's chat.
     *
     * @since 0.1
     */
    public enum Ending {
        /** No chat of the decision was open. */
        NO_CHAT,
        /** The answer was the chat's own carried proposal; the chat is closed {@code proposed}. */
        CARRIED,
        /** The answer came in another channel; the chat is ended. */
        ENDED
    }

    /**
     * Tells whether a decision offers a chat at all. A waiver request offers none, and neither does a decision of
     * the machine scope or the lesson store, which take no operator decision.
     *
     * @param scopeType     the journal scope the decision is asked in
     * @param waiverRequest whether the decision is a waiver request
     * @return whether the decision offers the act <i>chat</i>, enabled or disabled
     * @throws NullPointerException if the scope type is {@code null}
     */
    public static boolean offersChat(JournalScopeType scopeType, boolean waiverRequest) {
        Objects.requireNonNull(scopeType, "scopeType");
        return !waiverRequest && scopeType != JournalScopeType.MACHINE && scopeType != JournalScopeType.LESSONS;
    }

    /**
     * The chat offer of a decision.
     *
     * @param scope         the scope the decision is asked in
     * @param waiverRequest whether the decision is a waiver request
     * @param routing       how the planning role is found
     * @return the offer, enabled or disabled with its reason and detail; empty where the decision offers no chat
     */
    public static Optional<ChatOffer> offer(DecisionScopes.Scope scope, boolean waiverRequest, Routing routing) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(routing, "routing");
        if (!offersChat(scope.scope().type(), waiverRequest)) {
            return Optional.empty();
        }
        return Optional.of(scope.chat(routing.askingRole(), routing.entryKind(), routing.routedRole()));
    }

    /**
     * Carries an answer the chat proposed and the operator accepted to the decision, as the operator's own words.
     * Nothing is recorded: the words enter {@code decision.interpret}.
     *
     * @param proposedAnswer the proposed answer, verbatim
     * @return the carried answer
     */
    public static Carried carry(String proposedAnswer) {
        return new Carried(proposedAnswer);
    }

    /**
     * The facts the interpreting task receives for a carried answer: those of any own words, without the
     * recommendation and the votes.
     *
     * @param part    the part the answer is proposed for
     * @param carried the carried answer
     * @return the task's facts
     * @throws IllegalArgumentException if the recommendation's rationale occurs in the facts
     */
    public static OwnWordsInterpretation.TaskFacts facts(DecisionPart part, Carried carried) {
        Objects.requireNonNull(carried, CARRIED);
        return OwnWordsInterpretation.taskFacts(part, carried.words());
    }

    /**
     * Takes the interpreting task's result of a carried answer through the server's check, as for any own words: the
     * read-back for an understood result, a clarification or the part unanswered otherwise.
     *
     * @param part               the part the answer is proposed for
     * @param carried            the carried answer
     * @param result             the result of the interpreting task
     * @param clarificationsUsed how many clarification questions this part already asked
     * @return the next state; never the answer
     */
    public static OwnWordsInterpretation.Step interpreted(DecisionPart part, Carried carried,
            OwnWordsInterpretation.Result result, int clarificationsUsed) {
        Objects.requireNonNull(carried, CARRIED);
        var checked = OwnWordsInterpretation.check(part, carried.words(), result);
        return OwnWordsInterpretation.next(checked, clarificationsUsed, OwnWordsInterpretation.CLARIFY_MAX);
    }

    /**
     * The read-back of an understood carried answer, as shown to the operator.
     *
     * @param carried    the carried answer
     * @param understood the understood result
     * @return the read-back prompt; no answer is recorded before the operator acts on it
     */
    public static ReadBack.Prompt readBack(Carried carried, OwnWordsInterpretation.ReadBack understood) {
        Objects.requireNonNull(carried, CARRIED);
        Objects.requireNonNull(understood, "understood");
        return ReadBack.show(carried.words(), understood.result());
    }

    /**
     * Ends the decision's chat when the decision is answered. An answer that followed the open chat is the chat's
     * own carried proposal, and the chat is closed {@code proposed}; an answer in another channel ends the chat. The
     * chat that was compared is the one that is closed; one opened in its place meanwhile is compared again.
     * <p>
     * It closes the record and nothing else, as {@code chat.end} does: the caller stops a reply that is still running
     * and drops the chat's open proposal first, because {@code EntryChatEnd} looks at open records only and a reply
     * left running would go on writing beside an entry that moves.
     *
     * @param chats    the chat record store of the project
     * @param decision the decision as the chat's subject
     * @param answer   the answer the question record holds
     * @return what the answer did to the chat
     */
    public static Ending answered(ChatRecordStore chats, ChatSubject.Decision decision, QuestionRecord.Answer answer) {
        Objects.requireNonNull(chats, "chats");
        Objects.requireNonNull(decision, "decision");
        Objects.requireNonNull(answer, "answer");
        var subject = decision.recordSubject();
        var scope = decision.recordScope();
        var reference = answer.chat();
        var open = chats.current(subject, scope).filter(ChatRecord::isOpen);
        while (open.isPresent()) {
            var carried = reference != null && reference.chatId().equals(open.get().chatId().value());
            var closed = chats.closeChat(open.get(), carried ? ChatRecord.State.PROPOSED : ChatRecord.State.ENDED);
            if (closed.isPresent()) {
                return carried ? Ending.CARRIED : Ending.ENDED;
            }
            open = chats.current(subject, scope).filter(ChatRecord::isOpen);
        }
        return Ending.NO_CHAT;
    }
}
