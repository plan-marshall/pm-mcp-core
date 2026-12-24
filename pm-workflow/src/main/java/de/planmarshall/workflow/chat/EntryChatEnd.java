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

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.spi.ChatReplySink;
import de.planmarshall.core.spi.EntryChatEndPort;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatRecordStore;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.ChatTurn;

/**
 * The end-first step of a pending entry's chat (State Catalogue § Starting a Plan, Creation; PM-WF-24): before the
 * entry's directory moves into a new scope or is deleted, a chat about the entry that is still open is ended. A running
 * turn's task is withdrawn and its turn written {@code stopped}, an unaccepted proposal is dropped, and the chat's
 * record is closed {@code ended}, so the transcript that moves or goes with the entry is complete.
 * <p>
 * The step is the engine's implementation of {@link EntryChatEndPort}: the creation of a scope and the abandonment of
 * an entry call it in the engine, and the runtime calls it through the port before the release of a project deletes
 * the project's entries. A reply and a proposal live in memory, so the step reaches them through {@link LiveChats},
 * which the assembly implements over the open chats. A reply whose stop is refused leaves the chat open and the step
 * answers {@link EntryChatEndPort.EndResult.Refused}; a turn that is still marked running with no live reply, the
 * residue of a stop of the daemon, is written {@code stopped} from the store.
 *
 * @since 0.1
 */
public final class EntryChatEnd implements EntryChatEndPort {

    /**
     * What of an open chat lives in memory only.
     *
     * @since 0.1
     */
    public interface LiveChats {

        /**
         * @param chatId a chat
         * @return the sink of the chat's running reply; empty where no reply runs
         */
        Optional<ChatReplySink> reply(ChatId chatId);

        /**
         * Drops the chat's open proposal, if it has one.
         *
         * @param chatId a chat
         */
        void dropProposal(ChatId chatId);
    }

    private final ChatRecordStore chats;
    private final ChatTranscriptStore transcripts;
    private final LiveChats live;

    /**
     * @param projectStoreRoot the per-project machine store root
     * @param live             the replies and proposals of the open chats
     */
    public EntryChatEnd(Path projectStoreRoot, LiveChats live) {
        Objects.requireNonNull(projectStoreRoot, "projectStoreRoot");
        this.chats = new ChatRecordStore(projectStoreRoot);
        this.transcripts = new ChatTranscriptStore(projectStoreRoot);
        this.live = Objects.requireNonNull(live, "live");
    }

    @Override
    public EndResult end(EndRequest request) {
        Objects.requireNonNull(request, "request");
        var entryId = request.entryId().value();
        var ended = 0;
        for (var subject : List.of(new ChatSubject.StartPlan(entryId), new ChatSubject.StartEpic(entryId))) {
            var open = chats.current(subject.recordSubject(), subject.recordScope()).filter(ChatRecord::isOpen);
            if (open.isEmpty()) {
                continue;
            }
            var refusal = stopReply(open.get());
            if (refusal.isPresent()) {
                return new EndResult.Refused(refusal.get());
            }
            live.dropProposal(open.get().chatId());
            chats.close(open.get().subject(), open.get().scope(), ChatRecord.State.ENDED);
            ended++;
        }
        return new EndResult.Ended(ended);
    }

    /** Stops the chat's running reply; answers the reason where the stop is refused. */
    private Optional<String> stopReply(ChatRecord chat) {
        var reply = live.reply(chat.chatId());
        if (reply.isPresent()) {
            try {
                reply.get().stop();
            } catch (IllegalStateException e) {
                return Optional.of(String.valueOf(e.getMessage()));
            }
        }
        transcripts.streamingReply(chat.chatId(), chat.subject(), chat.scope())
                .ifPresent(turn -> transcripts.writeTurn(chat.chatId(), chat.subject(), chat.scope(),
                        turn.toBuilder().status(ChatTurn.Status.STOPPED).reason(null).build()));
        return Optional.empty();
    }
}
