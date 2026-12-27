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

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.ChatTurn;
import de.planmarshall.core.store.NarrativeLine;

/**
 * The narrative of a plan, an epic or an entry (State Catalogue § The Subject's Narrative): every line derived from its
 * events, oldest first. The history resources read it from a point on, and the notices of the subject's chats are
 * written from it, so both tell the same lines.
 * <p>
 * It is complete only with the lines its caller keeps: those of a change no lasting record dates, the pause of a plan
 * and its re-planning triggers among them ({@link NarrativeLines}). The status of a plan holds a pause and a pending
 * trigger only until they are cleared, so a history composed from the status alone loses them, and a pause and a start
 * within one reply would never be told.
 *
 * @param lines the lines, in the order of their instants; lines of one instant keep the order they were given in
 * @since 0.1
 */
public record SubjectHistory(List<NarrativeLine> lines) {

    /** @throws NullPointerException if the lines or one of them is {@code null} */
    public SubjectHistory {
        lines = Objects.requireNonNull(lines, "lines").stream().sorted(Comparator.comparing(NarrativeLine::at))
                .toList();
    }

    /**
     * @param parts the lines of each kind of event of the subject
     * @return the narrative of them all
     */
    public static SubjectHistory of(Collection<List<NarrativeLine>> parts) {
        return new SubjectHistory(parts.stream().flatMap(List::stream).toList());
    }

    /**
     * Reads the narrative from a point on. The point is an instant and no line: every line of that instant is left
     * out, so a reader passes on the instant of the last line of a read it took whole. Lines of one instant are told
     * together and are told apart by key and arguments.
     *
     * @param since the point; {@code null} for the whole narrative
     * @return the lines after that instant, oldest first
     */
    public List<NarrativeLine> since(@Nullable Instant since) {
        return since == null ? lines : lines.stream().filter(line -> line.at().isAfter(since)).toList();
    }

    /**
     * The subject whose narrative a chat tells: a chat about a part of an epic tells the epic's, a decision's chat that
     * of the decision's subject, and a chat about ended work none, since its archive never changes.
     *
     * @param subject the chat's subject
     * @return the subject whose events the chat's notices are derived from; empty where the chat has no narrative
     */
    public static Optional<ChatSubject> followedBy(ChatSubject subject) {
        return switch (Objects.requireNonNull(subject, "subject")) {
            case ChatSubject.Plan plan -> Optional.of(plan);
            case ChatSubject.Epic epic -> Optional.of(epic);
            case ChatSubject.DecompositionDraft(var epicId) -> Optional.of(new ChatSubject.Epic(epicId));
            case ChatSubject.Register(var epicId, _) -> Optional.of(new ChatSubject.Epic(epicId));
            case ChatSubject.RegisterItem(var epicId, _) -> Optional.of(new ChatSubject.Epic(epicId));
            case ChatSubject.Decision decision -> decision.subject() == null ? Optional.empty()
                    : followedBy(decision.subject());
            case ChatSubject.StartPlan start -> Optional.of(start);
            case ChatSubject.StartEpic start -> Optional.of(start);
            case ChatSubject.EndedPlan _, ChatSubject.EndedEpic _ -> Optional.empty();
        };
    }

    /**
     * Writes the lines that arose since a chat opened and are not told yet as one notice turn of the chat. The caller
     * calls it with every change of the subject, with the end of a reply, and before it offers a turn. While a reply is
     * written nothing is written: the lines are then the notice after it.
     *
     * @param transcripts the transcript store
     * @param chat        the chat's record
     * @param openedAt    the instant the chat opened: what happened before is the core's to tell
     * @return the notice; empty while a reply is written and where no line is new
     */
    public Optional<ChatTurn> tell(ChatTranscriptStore transcripts, ChatRecord chat, Instant openedAt) {
        Objects.requireNonNull(openedAt, "openedAt");
        return transcripts.recordLines(chat.chatId(), chat.subject(), chat.scope(), since(openedAt));
    }
}
