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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.store.QueuedRevision;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.workflow.chat.ChatReadBack.Answer;
import de.planmarshall.workflow.chat.ChatReadBack.Proposal;

/**
 * The proposal window of one plan: the revisions its chats have proposed and the operator has not answered yet
 * (PM-WF-24; State Catalogue § A Proposal's States; Phase Workflows § Revision from a Chat).
 * <p>
 * A chat has one open proposal at a time, which its {@link ChatReadBack} owns: the replacement of an open proposal
 * by a later one of the same chat and the refused accept of a replaced proposal are the read-back's, for every
 * subject, and this class consumes them and builds neither. It adds two things that only a plan has:
 * <ul>
 * <li><b>One queued revision.</b> A proposal of another chat of the same plan replaces nothing, so open proposals of
 * different chats coexist. While a revision of the plan is queued, the accept of any other revision, from any chat,
 * the same chat included, is refused {@value #CONFLICT} ({@value #ALREADY_QUEUED}); the proposal stays open and can
 * be rejected. Whether a revision is queued is read from the plan's status through {@link QueuedPort}, never kept
 * here.</li>
 * <li><b>The pause chosen with a proposal.</b> The operator may choose with a proposal that the plan holds at its
 * next task boundary. The window then asks {@link PausePort} for the pause, never on its own, and starts the plan
 * again when the window of that chat closes without an accepted apply. A pause the plan already had is the
 * operator's own and is never released here, and once a revision was accepted and queued under the pause, the pause
 * is the plan's way to its apply ({@code chat.applies.on_start}) and stays with the operator.</li>
 * </ul>
 * The window of a chat opens when the chat proposes a revision and closes on its accept, on its refusal (the
 * operator's reject, or a check of the apply path that failed at the accept), on the chat's end, and on the plan's
 * end. The windows are kept in memory, as the read-backs are; the queued revision is the only durable part and lives
 * in the plan's status.
 *
 * @since 0.1
 */
public final class ProposalWindow {

    /** The reason of an accept that is refused while a revision of the plan is queued. */
    public static final String CONFLICT = "conflict";

    /** The finding of that refusal, the text of the specification. */
    public static final String ALREADY_QUEUED = "a revision is already queued";

    private static final String CHAT_ID = "chatId";

    private static final String READ_BACK = "readBack";

    private static final String PROPOSAL_ID = "proposalId";

    private final String planId;

    private final QueuedPort queued;

    private final PausePort pause;

    private final Map<ChatId, Open> open = new LinkedHashMap<>();

    /** Whether the plan's pause is one this window set and has not yet released or handed to a queued revision. */
    private boolean pauseSet;

    /** The origin of a release of the pause that is owed, because the port's start failed; else {@code null}. */
    private ReplanRecord.@Nullable Chat pendingRelease;

    private boolean planEnded;

    /**
     * @param planId the plan
     * @param queued reads the plan's queued revision
     * @param pause  the operator's pause and start of the plan
     * @throws NullPointerException if an argument is {@code null}
     */
    public ProposalWindow(String planId, QueuedPort queued, PausePort pause) {
        this.planId = Objects.requireNonNull(planId, "planId");
        this.queued = Objects.requireNonNull(queued, "queued");
        this.pause = Objects.requireNonNull(pause, "pause");
    }

    /**
     * Opens the window of a chat with a proposed revision. A proposal the chat still had open is replaced by the
     * chat's read-back; the proposals of the plan's other chats stay as they are.
     *
     * @param chatId   the chat
     * @param readBack the chat's read-back
     * @param turnId   the turn of the proposal
     * @param change   the proposed change in one sentence
     * @param holding  the operator's choice to hold the plan at its next task boundary while the proposal is open,
     *                 with the origin of that act; {@code null} where the operator chose no pause
     * @return the open proposal
     * @throws NullPointerException  if an argument other than {@code holding} is {@code null}
     * @throws IllegalStateException if the plan has ended
     */
    public synchronized Proposal propose(ChatId chatId, ChatReadBack readBack, TurnId turnId, String change,
            ReplanRecord.@Nullable Chat holding) {
        Objects.requireNonNull(chatId, CHAT_ID);
        Objects.requireNonNull(readBack, READ_BACK);
        if (planEnded) {
            throw new IllegalStateException("the plan %s has ended and takes no proposal".formatted(planId));
        }
        var proposal = readBack.propose(turnId, change);
        var before = open.get(chatId);
        var origin = before == null ? null : before.holding();
        if (holding != null && origin == null) {
            if (pendingRelease != null) {
                pendingRelease = null;
            } else if (!pauseSet && open.values().stream().noneMatch(window -> window.holding() != null)) {
                pauseSet = pause.pause(planId, holding);
            }
            origin = holding;
        }
        open.put(chatId, new Open(proposal.proposalId(), origin));
        return proposal;
    }

    /**
     * Takes the operator's accept of a proposal. While a revision of the plan is queued the accept is refused
     * {@value #CONFLICT} and the proposal stays open; otherwise the chat's read-back answers. The window of an
     * accepted proposal closes when the caller tells what the apply path made of it, with
     * {@link #queuedAfterAccept(ChatId, String)} or {@link #refusedAfterAccept(ChatId, String)}; a caller whose
     * apply path failed with an exception calls {@link #refusedAfterAccept(ChatId, String)} as well.
     *
     * @param chatId     the chat
     * @param readBack   the chat's read-back
     * @param proposalId the proposal the accept names
     * @return the answer
     * @throws NullPointerException if an argument is {@code null}
     */
    public synchronized Answer accept(ChatId chatId, ChatReadBack readBack, String proposalId) {
        Objects.requireNonNull(chatId, CHAT_ID);
        Objects.requireNonNull(readBack, READ_BACK);
        Objects.requireNonNull(proposalId, PROPOSAL_ID);
        if (queued.queued(planId).isPresent()) {
            return new Answer.Refused(CONFLICT, ALREADY_QUEUED);
        }
        return readBack.accept(proposalId);
    }

    /**
     * Records that the accepted revision of a chat passed its guards and is queued: the chat's window closes with an
     * accepted apply, and a pause chosen with a proposal stays, since the plan applies the revision when the
     * operator starts it. The pause is the operator's from then on: no window that closes later releases it. A
     * call for a proposal that is no longer the chat's open one changes nothing, so a later proposal of the chat
     * keeps its window.
     *
     * @param chatId     the chat
     * @param proposalId the accepted proposal
     * @throws NullPointerException if an argument is {@code null}
     */
    public synchronized void queuedAfterAccept(ChatId chatId, String proposalId) {
        Objects.requireNonNull(proposalId, PROPOSAL_ID);
        var window = open.get(Objects.requireNonNull(chatId, CHAT_ID));
        if (window != null && window.proposalId().equals(proposalId)) {
            open.remove(chatId);
            pauseSet = false;
            pendingRelease = null;
        }
    }

    /**
     * Records that the accepted revision of a chat was refused by a check of its apply path at the accept, or that
     * the apply path failed: the chat's window closes without an accepted apply and a pause chosen with the
     * proposal is released. A call for a proposal that is no longer the chat's open one closes nothing; like every
     * closing call it tries again a release of the pause that is still owed.
     *
     * @param chatId     the chat
     * @param proposalId the accepted proposal
     * @throws NullPointerException if an argument is {@code null}
     */
    public synchronized void refusedAfterAccept(ChatId chatId, String proposalId) {
        Objects.requireNonNull(proposalId, PROPOSAL_ID);
        var window = open.get(Objects.requireNonNull(chatId, CHAT_ID));
        if (window != null && window.proposalId().equals(proposalId)) {
            close(chatId);
        } else {
            release();
        }
    }

    /**
     * Takes the operator's reject of a proposal. A rejected open proposal closes the chat's window and releases a
     * pause chosen with it; the reject of a replaced proposal leaves the window of the later one open.
     *
     * @param chatId     the chat
     * @param readBack   the chat's read-back
     * @param proposalId the proposal the reject names
     * @return the answer of the read-back
     * @throws NullPointerException if an argument is {@code null}
     */
    public synchronized Answer reject(ChatId chatId, ChatReadBack readBack, String proposalId) {
        Objects.requireNonNull(chatId, CHAT_ID);
        Objects.requireNonNull(readBack, READ_BACK);
        var answer = readBack.reject(proposalId);
        var window = open.get(chatId);
        if (answer instanceof Answer.Rejected && window != null && window.proposalId().equals(proposalId)) {
            close(chatId);
        } else {
            release();
        }
        return answer;
    }

    /**
     * Ends a chat: its open proposal is dropped by the read-back, its window closes and a pause chosen with the
     * proposal is released.
     *
     * @param chatId   the chat
     * @param readBack the chat's read-back
     * @return the dropped proposal, empty when the chat had none open
     * @throws NullPointerException if an argument is {@code null}
     */
    public synchronized Optional<Proposal> chatEnded(ChatId chatId, ChatReadBack readBack) {
        Objects.requireNonNull(chatId, CHAT_ID);
        var dropped = Objects.requireNonNull(readBack, READ_BACK).end();
        close(chatId);
        return dropped;
    }

    /**
     * Ends the plan: every window closes and no further proposal is taken. No pause is released, since an ended
     * plan is not started.
     *
     * @return the chats whose windows were open
     */
    public synchronized List<ChatId> planEnded() {
        var chats = List.copyOf(open.keySet());
        open.clear();
        pauseSet = false;
        pendingRelease = null;
        planEnded = true;
        return chats;
    }

    /**
     * @param chatId a chat
     * @return whether the window of that chat is open
     * @throws NullPointerException if the chat is {@code null}
     */
    public synchronized boolean isOpen(ChatId chatId) {
        return open.containsKey(Objects.requireNonNull(chatId, CHAT_ID));
    }

    /** @return the chats whose windows are open, in the order they opened */
    public synchronized List<ChatId> openChats() {
        return List.copyOf(open.keySet());
    }

    private void close(ChatId chatId) {
        var window = open.remove(chatId);
        if (window != null && window.holding() != null && pauseSet
                && open.values().stream().noneMatch(other -> other.holding() != null)) {
            pendingRelease = window.holding();
        }
        release();
    }

    /**
     * Releases the pause this window set, once no chat holds any more. The release stays owed while the port
     * refuses it, so a later closing event or {@link #retryRelease()} tries again.
     */
    private void release() {
        var origin = pendingRelease;
        if (origin == null || open.values().stream().anyMatch(other -> other.holding() != null)) {
            return;
        }
        pause.start(planId, origin);
        pendingRelease = null;
        pauseSet = false;
    }

    /**
     * Tries again to release a pause whose release the port refused with an exception. Without an owed release it
     * does nothing.
     */
    public synchronized void retryRelease() {
        release();
    }

    /** One open window: the proposal, and the origin of the operator's choice to hold the plan with it. */
    private record Open(String proposalId, ReplanRecord.@Nullable Chat holding) {
    }

    /**
     * Reads the revision a plan has queued, from the plan's status.
     */
    @FunctionalInterface
    public interface QueuedPort {

        /**
         * @param planId the plan
         * @return the revision that waits for the plan's next task boundary, empty when none is queued
         */
        Optional<QueuedRevision> queued(String planId);
    }

    /**
     * The operator's pause and start of a plan, as the window asks for them. The pause form is the one that holds
     * the plan at its next task boundary ({@code after_task}); the assembly binds the port to the operator's acts
     * on a plan, which record the channel and the device.
     */
    public interface PausePort {

        /**
         * Pauses the plan at its next task boundary.
         *
         * @param planId the plan
         * @param origin the operator's channel and device, with the chat's task
         * @return whether this call set the pause; {@code false} where the plan was paused or pausing already, in
         *         which case the pause is the operator's own and the window never releases it
         */
        boolean pause(String planId, ReplanRecord.Chat origin);

        /**
         * Starts the plan again, releasing the pause {@link #pause(String, ReplanRecord.Chat)} set. The port
         * releases that pause and no other: where the operator has started the plan meanwhile, or set a pause of
         * their own since, the call changes nothing. The window cannot see such a change; the port's
         * implementation compares the plan's present pause with the one it set.
         *
         * @param planId the plan
         * @param origin the operator's channel and device, with the chat's task
         */
        void start(String planId, ReplanRecord.Chat origin);
    }
}
