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

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.BuildLogText;
import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatTranscriptLocation;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.ChatTurn;
import de.planmarshall.core.store.ChatTurn.ProposalOutcome;
import de.planmarshall.core.store.ChatTurn.ProposalOutcome.Finding;
import de.planmarshall.core.store.QueuedRevision;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.engine.ReplanApply;
import de.planmarshall.workflow.engine.RevisionWindow;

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
 * The apply path of the subject tells the class what became of an accepted proposal, and a notice of the chat tells the
 * operator and the role: {@code accepted}, {@code applied}, {@code refused}, {@code rejected}, {@code lapsed} or
 * {@code conflict}. {@code replaced} and a dropped proposal are not told, since the chat's own turns show them. While a
 * reply is written its notice is held, and {@link #tellHeld()} writes it afterwards. The proposals are kept in memory;
 * a revision queued before a restart is told by its turn ({@link #settled}).
 * <p>
 * Only a revision of a plan meets {@code conflict} for another reason than a replacement: {@link ProposalWindow} finds
 * another revision queued, and {@link PlanChatApply} a plan that is no longer the one the revision was made against.
 *
 * @since 0.1
 */
public final class ChatReadBack {

    /** The bound of the operator's message text. */
    public static final int MESSAGE_BOUND = 8000;

    /** The finding of a proposal whose plan left the time for a revision. */
    static final Finding LAPSED = new Finding(Finding.Key.LAPSED, null);

    /** The states no later event changes. */
    private static final Set<ProposalOutcome.State> FINAL = Collections.unmodifiableSet(
            EnumSet.of(ProposalOutcome.State.APPLIED, ProposalOutcome.State.REFUSED, ProposalOutcome.State.LAPSED,
                    ProposalOutcome.State.REJECTED));

    private static final String PROPOSAL_ID = "proposalId";

    private final ChatTranscriptStore transcripts;
    private final ChatId chatId;
    private final ChatRecord.Subject subject;
    private final ChatRecord.Scope scope;
    private final Clock clock;
    private final Map<String, Proposal> proposals = new LinkedHashMap<>();
    private @Nullable String openProposalId;
    private long proposalSequence;

    /** The outcome told last for each proposal: the same outcome is no second event. */
    private final Map<String, ProposalOutcome> told = new HashMap<>();

    /** The outcomes no notice tells yet, oldest first: a reply is written, or the transcript could not be. */
    private final Deque<ProposalOutcome> held = new ArrayDeque<>();

    /**
     * @param transcripts the transcript store the operator's messages are recorded in
     * @param chatId      the chat's id
     * @param subject     the chat's subject
     * @param scope       the subject's scope
     * @param clock       the clock of the instants a proposal's state is told with
     */
    public ChatReadBack(ChatTranscriptStore transcripts, ChatId chatId, ChatRecord.Subject subject,
            ChatRecord.Scope scope, Clock clock) {
        this.transcripts = Objects.requireNonNull(transcripts, "transcripts");
        this.chatId = Objects.requireNonNull(chatId, "chatId");
        this.subject = Objects.requireNonNull(subject, "subject");
        this.scope = Objects.requireNonNull(scope, "scope");
        this.clock = Objects.requireNonNull(clock, "clock");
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
    public Proposal propose(TurnId turnId, String change) {
        return propose(turnId, change, null);
    }

    /**
     * A reply proposes a revision of a plan, as {@link #propose(TurnId, String)} does for any other change.
     *
     * @param turnId the turn of the reply that made the proposal
     * @param change the proposed change
     * @param base   what the revision was made against; {@code null} for a change of another subject
     * @return the new open proposal
     */
    synchronized Proposal propose(TurnId turnId, String change, @Nullable ProposalBase base) {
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
                .base(base)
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
     * The operator accepts the named proposal. An accept naming a replaced proposal is refused {@code conflict} and
     * the proposal stays {@code replaced}; a proposal that is no longer open is refused too. One an earlier accept
     * left in {@code conflict} is still the chat's open one and can be accepted again.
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
        if (!proposalId.equals(openProposalId)) {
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
     * recorded {@code rejected}, and a notice tells it.
     *
     * @param proposalId the proposal the reject names
     * @return the answer
     */
    public synchronized Answer reject(String proposalId) {
        var answer = rejected(proposalId);
        tellHeld();
        return answer;
    }

    /** Takes the reject and leaves its notice to {@link #tellHeld()}. */
    synchronized Answer rejected(String proposalId) {
        Objects.requireNonNull(proposalId, PROPOSAL_ID);
        var proposal = proposals.get(proposalId);
        if (proposal == null) {
            return new Answer.Refused("unknown_proposal", "no proposal '%s' in this chat".formatted(proposalId));
        }
        if (!proposalId.equals(openProposalId) && proposal.state() != State.REPLACED) {
            return new Answer.Refused("not_open",
                    "the proposal '%s' is %s".formatted(proposalId, proposal.state().wireName()));
        }
        return new Answer.Rejected(become(proposal, ProposalOutcome.State.REJECTED, null));
    }

    /**
     * The apply path of the chat's subject queued the accepted change: a notice tells it {@code accepted}.
     *
     * @param proposalId the accepted proposal
     */
    public synchronized void queued(String proposalId) {
        settle(proposalId, ProposalOutcome.State.ACCEPTED, null);
        tellHeld();
    }

    /**
     * The apply path of the chat's subject applied the accepted change: the proposal is {@code applied}, and a notice
     * tells it.
     *
     * @param proposalId the accepted proposal
     */
    public synchronized void applied(String proposalId) {
        settle(proposalId, ProposalOutcome.State.APPLIED, null);
        tellHeld();
    }

    /**
     * The apply path of the chat's subject refused the accepted change. A subject whose own changes overtook the
     * proposal refuses it here as well: the proposal is {@code refused} with the finding of the path and never
     * {@code conflict}, which only a revision of a plan can meet.
     *
     * @param proposalId the accepted proposal
     * @param finding    why the check of the path failed, shown to the operator
     */
    public synchronized void refused(String proposalId, String finding) {
        settle(proposalId, ProposalOutcome.State.REFUSED, checkFailed(finding));
        tellHeld();
    }

    /**
     * Records what became of the plan's queued revision and tells it: at its task boundary, or as lapsed where the
     * plan left the window before it. It names the proposal by its turn, so it also tells a revision that was queued
     * before the daemon started again, whose proposal this read-back does not hold. A repeated call tells nothing.
     *
     * @param queued the queued revision, one of this chat
     * @param result what the boundary made of it
     */
    public synchronized void settled(QueuedRevision queued, PlanChatApply.AtBoundary result) {
        Objects.requireNonNull(queued, "queued");
        ProposalOutcome.State state;
        Finding finding;
        switch (Objects.requireNonNull(result, "result")) {
            case PlanChatApply.Applied _ -> {
                state = ProposalOutcome.State.APPLIED;
                finding = null;
            }
            case PlanChatApply.Lapsed _ -> {
                state = ProposalOutcome.State.LAPSED;
                finding = LAPSED;
            }
            case PlanChatApply.Refused refused -> {
                if (ReplanApply.REVISION_NOT_QUEUED.equals(refused.check())) {
                    return;
                }
                state = ProposalOutcome.State.REFUSED;
                finding = refused.finding();
            }
        }
        settle(new TurnId(queued.turnId()), state, finding);
        tellHeld();
    }

    /** Settles the accepted proposal of a turn, or tells its outcome where no final one of that turn is told. */
    private void settle(TurnId turnId, ProposalOutcome.State state, @Nullable Finding finding) {
        var known = proposals.values().stream().filter(proposal -> proposal.turnId().equals(turnId)
                && proposal.state() == State.ACCEPTED).findFirst();
        if (known.isPresent()) {
            settle(known.get().proposalId(), state, finding);
        } else if (!FINAL.contains(lastOutcomes().get(turnId))) {
            held.add(new ProposalOutcome(turnId, state, finding, clock.instant()));
        }
    }

    /** The outcome told last, or held to be told, of every turn that made a proposal. */
    private Map<TurnId, ProposalOutcome.State> lastOutcomes() {
        var last = new LinkedHashMap<TurnId, ProposalOutcome.State>();
        Stream.concat(transcripts.turns(chatId, subject, scope).stream().map(ChatTurn::proposal)
                .filter(Objects::nonNull), held.stream())
                .forEach(outcome -> last.put(outcome.turnId(), outcome.state()));
        return last;
    }

    /**
     * Tells what the notices of this chat still owe about the plan's queued revision, after the runtime started again:
     * it can have stopped between the write of the status and the notice. The transcript and the status are enough. A
     * queued revision not told yet is {@code accepted}, and one a re-planning record names is {@code applied}. One
     * that is told {@code accepted}, queued no more and not applied is {@code lapsed} where the plan is outside the
     * window, and else {@code refused}: what its check said is lost.
     *
     * @param status the plan's status as the store holds it
     */
    public synchronized void reconciled(WorkflowStatus status) {
        Objects.requireNonNull(status, "status");
        var waiting = status.queued().filter(queued -> queued.chatId().equals(chatId.value()))
                .map(queued -> new TurnId(queued.turnId()));
        waiting.filter(turnId -> lastOutcomes().get(turnId) != ProposalOutcome.State.ACCEPTED)
                .ifPresent(turnId -> settle(turnId, ProposalOutcome.State.ACCEPTED, null));
        status.replans().stream().map(ReplanRecord::chat).filter(Objects::nonNull)
                .filter(chat -> chat.chatId().equals(chatId))
                .forEach(chat -> settle(chat.turnId(), ProposalOutcome.State.APPLIED, null));
        lastOutcomes().forEach((turnId, state) -> {
            if (state != ProposalOutcome.State.ACCEPTED || waiting.filter(turnId::equals).isPresent()) {
                return;
            }
            if (RevisionWindow.contains(status)) {
                settle(turnId, ProposalOutcome.State.REFUSED, checkFailed("the result was lost at a restart"));
            } else {
                settle(turnId, ProposalOutcome.State.LAPSED, LAPSED);
            }
        });
        tellHeld();
    }

    /**
     * Writes the outcomes no notice tells yet, in their order. The caller calls it when a reply of the chat has ended
     * and before it offers a turn: while a reply is written, a notice is held.
     *
     * @return whether every outcome is told
     */
    public synchronized boolean tellHeld() {
        while (!held.isEmpty()) {
            if (!transcripts.recordProposal(chatId, subject, scope, held.element())) {
                return false;
            }
            held.remove();
        }
        return true;
    }

    /**
     * Moves a proposal into the state an event gives it and holds its notice. An event that does not fit the state of
     * the proposal changes nothing: a proposal that is applied, refused, rejected, lapsed or dropped keeps its state.
     *
     * @param proposalId the proposal
     * @param outcome    the state
     * @param finding    the finding of the state
     */
    synchronized void settle(String proposalId, ProposalOutcome.State outcome, @Nullable Finding finding) {
        var proposal = proposals.get(Objects.requireNonNull(proposalId, PROPOSAL_ID));
        if (proposal == null) {
            return;
        }
        var open = proposalId.equals(openProposalId);
        var accepted = proposal.state() == State.ACCEPTED;
        if (outcome == ProposalOutcome.State.REJECTED) {
            throw new IllegalArgumentException("a reject is the operator's answer");
        }
        if (outcome == ProposalOutcome.State.CONFLICT && accepted && openProposalId != null) {
            proposals.put(proposalId, proposal.toBuilder().state(State.REPLACED).build());
            return;
        }
        var changesAnOpenOne = outcome == ProposalOutcome.State.LAPSED || outcome == ProposalOutcome.State.CONFLICT;
        if (accepted || open && changesAnOpenOne) {
            become(proposal, outcome, finding);
        }
    }

    /** The proposal takes the state, and the state is told unless it is the one told last. */
    private Proposal become(Proposal proposal, ProposalOutcome.State outcome, @Nullable Finding finding) {
        var proposalId = proposal.proposalId();
        var settled = proposal.toBuilder().state(State.told(outcome)).build();
        proposals.put(proposalId, settled);
        if (outcome == ProposalOutcome.State.CONFLICT) {
            openProposalId = proposalId;
        } else if (proposalId.equals(openProposalId)) {
            openProposalId = null;
        }
        var last = told.get(proposalId);
        if (last == null || last.state() != outcome || !Objects.equals(last.finding(), finding)) {
            var event = new ProposalOutcome(proposal.turnId(), outcome, finding, clock.instant());
            told.put(proposalId, event);
            held.add(event);
        }
        return settled;
    }

    /**
     * @param text what a failed check said
     * @return the finding of the failed check, its text masked and cut to what a turn keeps
     */
    static Finding checkFailed(String text) {
        var masked = SecretRedactor.redactText(BuildLogText.stripAnsi(text)).orElseThrow();
        // a text of characters nobody sees is empty once it is masked
        var said = masked.isBlank() ? "the check failed" : masked;
        return new Finding(Finding.Key.CHECK_FAILED, said.codePointCount(0, said.length()) <= Finding.DETAIL_BOUND
                ? said : said.substring(0, said.offsetByCodePoints(0, Finding.DETAIL_BOUND)));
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
     * The state of a proposal of the chat. The states a notice tells have the names of
     * {@link ProposalOutcome.State}.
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
        /** An accept met a newer plan or a queued revision; it is still the chat's open one and can be rejected. */
        CONFLICT("conflict"),
        /** The operator ended the read-back and the proposal was dropped, nothing applied. */
        DROPPED("dropped");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** The state a notice tells, resolved by the compiler: a new outcome does not build without its state. */
        private static State told(ProposalOutcome.State outcome) {
            return switch (outcome) {
                case ACCEPTED -> ACCEPTED;
                case APPLIED -> APPLIED;
                case REFUSED -> REFUSED;
                case REJECTED -> REJECTED;
                case LAPSED -> LAPSED;
                case CONFLICT -> CONFLICT;
            };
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
     * @param base       what the proposed revision of a plan was made against; {@code null} for every other change
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Proposal(String proposalId, TurnId turnId, String change, State state,
    @Nullable ProposalBase base) {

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
