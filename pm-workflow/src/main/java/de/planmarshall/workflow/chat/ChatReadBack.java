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

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatTranscriptLocation;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.ChatTurn;

/**
 * The chat's read-back state: the operator writing on while a proposal is open (State Catalogue § The Reply as It Is
 * Written, § A Proposal's States, § {@code chat.read-back}).
 * <p>
 * This class is the single owner of the within-chat replacement and of the refused accept of a replaced proposal,
 * for every chat subject (a plan, an epic, a draft, an item, a decision, a start, ended work). A reply that proposes
 * again replaces the chat's open proposal, which is recorded {@code replaced}; an {@code accept} naming a replaced
 * proposal is refused {@code conflict} while its {@code reject} is taken. While a proposal is open the operator may
 * {@code message}: the message is recorded as its own turn and the proposal stays open. {@code end} drops the open
 * proposal, applying nothing.
 * <p>
 * Later plans build on this class: a plan's proposal window adds only the queued-revision {@code conflict}, and the
 * states, their notices and the instance-version {@code conflict} at accept are built beside it.
 *
 * @since 0.1
 */
public final class ChatReadBack {

    /** The bound of the operator's message text. */
    public static final int MESSAGE_BOUND = 8000;

    private static final String PROPOSAL_ID = "proposalId";

    private final ChatTranscriptStore transcripts;
    private final ChatId chatId;
    private final ChatRecord.Subject subject;
    private final ChatRecord.Scope scope;
    private final Map<String, Proposal> proposals = new LinkedHashMap<>();
    private @Nullable String openProposalId;
    private long proposalSequence;

    /**
     * @param transcripts the transcript store the operator's messages are recorded in
     * @param chatId      the chat's id
     * @param subject     the chat's subject
     * @param scope       the subject's scope
     */
    public ChatReadBack(ChatTranscriptStore transcripts, ChatId chatId, ChatRecord.Subject subject,
            ChatRecord.Scope scope) {
        this.transcripts = Objects.requireNonNull(transcripts, "transcripts");
        this.chatId = Objects.requireNonNull(chatId, "chatId");
        this.subject = Objects.requireNonNull(subject, "subject");
        this.scope = Objects.requireNonNull(scope, "scope");
        ChatTranscriptLocation.of(subject, scope);
    }

    /**
     * A reply proposes a change of the chat's subject. A new proposal of the same chat replaces the chat's open one,
     * which is recorded {@code replaced}; the new proposal is the chat's open one.
     *
     * @param turnId the turn of the reply that made the proposal
     * @param change the proposed change
     * @return the new open proposal
     */
    public synchronized Proposal propose(TurnId turnId, String change) {
        Objects.requireNonNull(turnId, "turnId");
        Objects.requireNonNull(change, "change");
        if (change.isBlank()) {
            throw new IllegalArgumentException("A proposal names a change");
        }
        if (openProposalId != null) {
            var open = proposals.get(openProposalId);
            proposals.put(openProposalId, open.toBuilder().state(State.REPLACED).build());
        }
        var proposal = Proposal.builder()
                .proposalId(String.format(Locale.ROOT, "p-%04d", ++proposalSequence))
                .turnId(turnId)
                .change(change)
                .state(State.OPEN)
                .build();
        proposals.put(proposal.proposalId(), proposal);
        openProposalId = proposal.proposalId();
        return proposal;
    }

    /**
     * The operator writes on while a proposal is open: the message is recorded as its own turn and the open proposal
     * stays open for the next reply to replace or the operator to answer.
     *
     * @param text         the operator's message
     * @param clientTurnId the idempotency key of the request, or {@code null}
     * @return the recorded message turn
     */
    public synchronized ChatTurn message(String text, @Nullable String clientTurnId) {
        Objects.requireNonNull(text, "text");
        var length = text.codePointCount(0, text.length());
        if (length < 1 || length > MESSAGE_BOUND) {
            throw new IllegalArgumentException(
                    "A chat message has 1 to %d characters, not %d".formatted(MESSAGE_BOUND, length));
        }
        return transcripts.recordMessage(chatId, subject, scope, text, clientTurnId);
    }

    /**
     * The operator ends the chat's read-back: the open proposal is dropped and nothing is applied.
     *
     * @return the dropped proposal; empty when no proposal was open
     */
    public synchronized Optional<Proposal> end() {
        if (openProposalId == null) {
            return Optional.empty();
        }
        var dropped = proposals.get(openProposalId).toBuilder().state(State.DROPPED).build();
        proposals.put(openProposalId, dropped);
        openProposalId = null;
        return Optional.of(dropped);
    }

    /**
     * The operator accepts the named proposal. An accept naming a replaced proposal is refused {@code conflict}; a
     * proposal that is no longer open is refused too.
     *
     * @param proposalId the proposal the accept names
     * @return the answer
     */
    public synchronized Answer accept(String proposalId) {
        Objects.requireNonNull(proposalId, PROPOSAL_ID);
        var proposal = proposals.get(proposalId);
        if (proposal == null) {
            return new Answer.Refused("unknown_proposal", "no proposal '%s' in this chat".formatted(proposalId));
        }
        if (proposal.state() == State.REPLACED) {
            return new Answer.Refused("conflict",
                    "the proposal '%s' was replaced by a later proposal of the same chat".formatted(proposalId));
        }
        if (proposal.state() != State.OPEN || !proposalId.equals(openProposalId)) {
            return new Answer.Refused("not_open",
                    "the proposal '%s' is %s".formatted(proposalId, proposal.state().wireName()));
        }
        var accepted = proposal.toBuilder().state(State.ACCEPTED).build();
        proposals.put(proposalId, accepted);
        openProposalId = null;
        return new Answer.Accepted(accepted);
    }

    /**
     * The operator rejects the named proposal. A reject naming a replaced proposal is taken: the proposal is
     * recorded {@code rejected}.
     *
     * @param proposalId the proposal the reject names
     * @return the answer
     */
    public synchronized Answer reject(String proposalId) {
        Objects.requireNonNull(proposalId, PROPOSAL_ID);
        var proposal = proposals.get(proposalId);
        if (proposal == null) {
            return new Answer.Refused("unknown_proposal", "no proposal '%s' in this chat".formatted(proposalId));
        }
        if (proposal.state() != State.OPEN && proposal.state() != State.REPLACED) {
            return new Answer.Refused("not_open",
                    "the proposal '%s' is %s".formatted(proposalId, proposal.state().wireName()));
        }
        var rejected = proposal.toBuilder().state(State.REJECTED).build();
        proposals.put(proposalId, rejected);
        if (proposalId.equals(openProposalId)) {
            openProposalId = null;
        }
        return new Answer.Rejected(rejected);
    }

    /** @return the chat's open proposal; empty when none is open */
    public synchronized Optional<Proposal> openProposal() {
        return Optional.ofNullable(openProposalId).map(proposals::get);
    }

    /**
     * @param proposalId a proposal id
     * @return the proposal of that id; empty when the chat holds none
     */
    public synchronized Optional<Proposal> proposal(String proposalId) {
        Objects.requireNonNull(proposalId, PROPOSAL_ID);
        return Optional.ofNullable(proposals.get(proposalId));
    }

    /**
     * The state of a proposal of the chat.
     *
     * @since 0.1
     */
    public enum State {
        /** The proposal is open and awaits the operator's answer. */
        OPEN("open"),
        /** A later proposal of the same chat replaced it. */
        REPLACED("replaced"),
        /** The operator rejected it. */
        REJECTED("rejected"),
        /** The operator accepted it and it awaits its apply path. */
        ACCEPTED("accepted"),
        /** Its apply path applied it. */
        APPLIED("applied"),
        /** A check of its apply path failed. */
        REFUSED("refused"),
        /** Its subject left the window the proposal was made in. */
        LAPSED("lapsed"),
        /** The operator ended the read-back and the proposal was dropped, nothing applied. */
        DROPPED("dropped");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the state in a representation */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One proposal of the chat.
     *
     * @param proposalId the proposal's id
     * @param turnId     the turn of the reply that made it
     * @param change     the proposed change
     * @param state      the proposal's state
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Proposal(String proposalId, TurnId turnId, String change, State state) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the proposal id or change is blank
         */
        public Proposal {
            Objects.requireNonNull(proposalId, PROPOSAL_ID);
            Objects.requireNonNull(turnId, "turnId");
            Objects.requireNonNull(change, "change");
            Objects.requireNonNull(state, "state");
            if (proposalId.isBlank()) {
                throw new IllegalArgumentException("A proposal id is not blank");
            }
            if (change.isBlank()) {
                throw new IllegalArgumentException("A proposal names its change");
            }
        }
    }

    /**
     * The answer to an accept or a reject of a proposal.
     *
     * @since 0.1
     */
    public sealed interface Answer permits Answer.Accepted, Answer.Rejected, Answer.Refused {

        /**
         * The proposal was accepted.
         *
         * @param proposal the accepted proposal
         * @since 0.1
         */
        record Accepted(Proposal proposal) implements Answer {

            /** @throws NullPointerException if the proposal is {@code null} */
            public Accepted {
                Objects.requireNonNull(proposal, "proposal");
            }
        }

        /**
         * The proposal was rejected.
         *
         * @param proposal the rejected proposal
         * @since 0.1
         */
        record Rejected(Proposal proposal) implements Answer {

            /** @throws NullPointerException if the proposal is {@code null} */
            public Rejected {
                Objects.requireNonNull(proposal, "proposal");
            }
        }

        /**
         * The accept or reject was refused with its reason code and finding.
         *
         * @param reason  the closed reason code, such as {@code conflict}
         * @param finding the finding naming the cause
         * @since 0.1
         */
        record Refused(String reason, String finding) implements Answer {

            /**
             * @throws NullPointerException     if the reason or finding is {@code null}
             * @throws IllegalArgumentException if the reason is blank
             */
            public Refused {
                Objects.requireNonNull(reason, "reason");
                Objects.requireNonNull(finding, "finding");
                if (reason.isBlank()) {
                    throw new IllegalArgumentException("A refused answer carries its reason");
                }
            }
        }
    }
}
