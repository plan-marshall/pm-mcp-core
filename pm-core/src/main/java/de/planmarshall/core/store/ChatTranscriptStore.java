/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigInteger;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.store.ChatTurn.Format;
import de.planmarshall.core.store.ChatTurn.Kind;
import de.planmarshall.core.store.ChatTurn.Status;

/**
 * The transcript store of a chat: the turns kept in the chat directory of the chat's subject, in one JSONL file per
 * chat named {@code turns-<chat_id>.jsonl} (Store Schemas § Chat Records, Chat Turn; State Catalogue § Transcript).
 * <p>
 * The directory is resolved through the one {@link ChatTranscriptLocation} resolver, which delegates the
 * subject-to-directory mapping to {@link ChatRecordStore}; the transcript lies beside the chat record of its subject.
 * A turn is one line of the file in ascending turn-id order; an update rewrites the file atomically under the same
 * per-file in-process lock and sibling {@code .lock} file as the chat record store.
 * <p>
 * The store owns the turn ids: a new turn takes the next monotonic id of the chat ({@code t-0001}, {@code t-0002},
 * ...). Recording an operator's message answers the existing turn when the same {@code client_turn_id} was already
 * recorded and writes nothing; the message is always plain. A reply starts as a streaming turn; a new attempt of the
 * same reply reuses the streaming turn and clears its text.
 *
 * @since 0.1
 */
public final class ChatTranscriptStore {

    /** The most turns one page of a transcript reads. */
    public static final int PAGE_SIZE = 50;

    private static final ConcurrentHashMap<Path, ReentrantLock> LOCKS = new ConcurrentHashMap<>();

    private final Path root;

    /** The system property name of the chat id the store refuses when absent. */
    private static final String CHAT_ID = "chatId";

    /**
     * @param projectStoreRoot the per-project machine store root
     */
    public ChatTranscriptStore(Path projectStoreRoot) {
        this.root = Objects.requireNonNull(projectStoreRoot, "projectStoreRoot").toAbsolutePath().normalize();
    }

    /**
     * @param chatId the chat's id
     * @param subject the chat's subject
     * @param scope   the subject's scope
     * @return the transcript file, absolute and normalized
     */
    public Path transcriptPath(ChatId chatId, ChatRecord.Subject subject, ChatRecord.Scope scope) {
        return ChatTranscriptLocation.of(subject, scope).transcriptPath(root, chatId);
    }

    /**
     * @param chatId  the chat's id
     * @param subject the chat's subject
     * @param scope   the subject's scope
     * @return every turn of the chat's transcript, in ascending turn-id order
     * @throws StoreRefusal if the transcript cannot be read or a line is not a turn
     */
    public List<ChatTurn> turns(ChatId chatId, ChatRecord.Subject subject, ChatRecord.Scope scope) {
        return readTurns(transcriptPath(chatId, subject, scope));
    }

    /**
     * Records the operator's message as its own turn of the chat, before any reply starts. A repeat naming the same
     * {@code client_turn_id} records nothing and answers the first turn.
     *
     * @param chatId       the chat's id
     * @param subject      the chat's subject
     * @param scope        the subject's scope
     * @param text         the operator's message
     * @param clientTurnId the idempotency key of the request, or {@code null} for no key
     * @return the recorded or existing message turn
     * @throws StoreRefusal if the transcript cannot be read or written
     */
    public ChatTurn recordMessage(ChatId chatId, ChatRecord.Subject subject, ChatRecord.Scope scope, String text,
            @Nullable String clientTurnId) {
        Objects.requireNonNull(chatId, CHAT_ID);
        Objects.requireNonNull(text, "text");
        var path = transcriptPath(chatId, subject, scope);
        return locked(path, () -> {
            var turns = readTurns(path);
            if (clientTurnId != null) {
                for (var turn : turns) {
                    if (turn.kind() == Kind.MESSAGE && clientTurnId.equals(turn.clientTurnId())) {
                        return turn;
                    }
                }
            }
            var turn = ChatTurn.builder()
                    .turnId(nextTurnId(turns))
                    .kind(Kind.MESSAGE)
                    .status(Status.RECORDED)
                    .format(Format.PLAIN)
                    .untrusted(false)
                    .model(null)
                    .text(text)
                    .reason(null)
                    .steps(List.of())
                    .refs(List.of())
                    .clientTurnId(clientTurnId)
                    .lines(List.of())
                    .build();
            return append(path, turns, turn);
        });
    }

    /**
     * Starts a new reply turn of the chat.
     *
     * @param chatId    the chat's id
     * @param subject   the chat's subject
     * @param scope     the subject's scope
     * @param untrusted whether the reply's text is untrusted and so stays plain
     * @return the started streaming reply turn
     * @throws StoreRefusal if the transcript cannot be read or written
     */
    public ChatTurn startReply(ChatId chatId, ChatRecord.Subject subject, ChatRecord.Scope scope, boolean untrusted) {
        Objects.requireNonNull(chatId, CHAT_ID);
        var path = transcriptPath(chatId, subject, scope);
        return locked(path, () -> {
            var turns = new ArrayList<>(readTurns(path));
            var created = ChatTurn.builder()
                    .turnId(nextTurnId(turns))
                    .kind(Kind.REPLY)
                    .status(Status.STREAMING)
                    .format(untrusted ? Format.PLAIN : Format.MARKDOWN)
                    .untrusted(untrusted)
                    .model(null)
                    .text("")
                    .reason(null)
                    .steps(List.of())
                    .refs(List.of())
                    .clientTurnId(null)
                    .lines(List.of())
                    .build();
            turns.add(created);
            writeTurns(path, turns);
            return created;
        });
    }

    /**
     * Writes the narrative lines that arose since the last notice as one notice turn (State Catalogue § The Subject's
     * Narrative). While a reply is written nothing is recorded: the caller hands the lines in again after the reply's
     * end, and they are then the one notice after it. A line the transcript holds already is not told again, so the
     * caller may hand in every line since the chat opened.
     *
     * @param chatId  the chat's id
     * @param subject the chat's subject
     * @param scope   the subject's scope
     * @param lines   the lines of the subject, in the order of their events
     * @return the recorded notice; empty while a reply is written and where no line is new
     * @throws StoreRefusal if the transcript cannot be read or written
     */
    public Optional<ChatTurn> recordLines(ChatId chatId, ChatRecord.Subject subject, ChatRecord.Scope scope,
            List<NarrativeLine> lines) {
        var given = List.copyOf(Objects.requireNonNull(lines, "lines"));
        Objects.requireNonNull(chatId, CHAT_ID);
        var path = transcriptPath(chatId, subject, scope);
        return locked(path, () -> {
            var turns = readTurns(path);
            var untold = new LinkedHashSet<>(given);
            turns.forEach(turn -> untold.removeAll(turn.lines()));
            if (untold.isEmpty() || replying(turns)) {
                return Optional.empty();
            }
            return Optional.of(append(path, turns, ChatTurn.notice(nextTurnId(turns), List.copyOf(untold), null)));
        });
    }

    /**
     * Writes the state a proposal of the chat took as a notice turn of its own. As with
     * {@link #recordLines(ChatId, ChatRecord.Subject, ChatRecord.Scope, List)}, nothing is recorded while a reply is
     * written, and an outcome the transcript holds already is not told again.
     *
     * @param chatId   the chat's id
     * @param subject  the chat's subject
     * @param scope    the subject's scope
     * @param proposal the state the proposal took
     * @return whether the transcript tells the outcome now; {@code false} while a reply is written
     * @throws StoreRefusal if the transcript cannot be read or written
     */
    public boolean recordProposal(ChatId chatId, ChatRecord.Subject subject, ChatRecord.Scope scope,
            ChatTurn.ProposalOutcome proposal) {
        Objects.requireNonNull(chatId, CHAT_ID);
        Objects.requireNonNull(proposal, "proposal");
        var path = transcriptPath(chatId, subject, scope);
        return locked(path, () -> {
            var turns = readTurns(path);
            if (turns.stream().anyMatch(turn -> proposal.equals(turn.proposal()))) {
                return true;
            }
            if (replying(turns)) {
                return false;
            }
            append(path, turns, ChatTurn.notice(nextTurnId(turns), List.of(), proposal));
            return true;
        });
    }

    /**
     * Restarts the named streaming reply turn of the chat when the task is offered to a new worker: its text so far
     * and its attempt-derived steps are cleared and the turn stays {@code streaming}.
     *
     * @param chatId  the chat's id
     * @param subject the chat's subject
     * @param scope   the subject's scope
     * @param turnId  the streaming reply turn to restart
     * @return the restarted streaming reply turn
     * @throws IllegalStateException if the turn is unknown or not a streaming reply
     * @throws StoreRefusal          if the transcript cannot be read or written
     */
    public ChatTurn restartReply(ChatId chatId, ChatRecord.Subject subject, ChatRecord.Scope scope, TurnId turnId) {
        Objects.requireNonNull(chatId, CHAT_ID);
        Objects.requireNonNull(turnId, "turnId");
        var path = transcriptPath(chatId, subject, scope);
        return locked(path, () -> {
            var turns = new ArrayList<>(readTurns(path));
            for (int index = turns.size() - 1; index >= 0; index--) {
                var turn = turns.get(index);
                if (turn.turnId().equals(turnId)) {
                    if (turn.kind() != Kind.REPLY || turn.status() != Status.STREAMING) {
                        throw new IllegalStateException(
                                "Not a streaming reply turn: " + turnId.value());
                    }
                    var restarted = turn.toBuilder().text("").reason(null).steps(List.of()).refs(List.of()).build();
                    turns.set(index, restarted);
                    writeTurns(path, turns);
                    return restarted;
                }
            }
            throw new IllegalStateException("No turn of the chat has the id: " + turnId.value());
        });
    }

    /**
     * @param chatId  the chat's id
     * @param subject the chat's subject
     * @param scope   the subject's scope
     * @return the streaming reply turn of the chat; empty when no reply runs
     */
    public Optional<ChatTurn> streamingReply(ChatId chatId, ChatRecord.Subject subject, ChatRecord.Scope scope) {
        var turns = turns(chatId, subject, scope);
        for (int index = turns.size() - 1; index >= 0; index--) {
            var turn = turns.get(index);
            if (turn.kind() == Kind.REPLY && turn.status() == Status.STREAMING) {
                return Optional.of(turn);
            }
        }
        return Optional.empty();
    }

    /**
     * Writes a changed turn over the stored one (or appends a new turn after the last), keeping the transcript in
     * ascending turn-id order.
     *
     * @param chatId  the chat's id
     * @param subject the chat's subject
     * @param scope   the subject's scope
     * @param turn    the turn to write
     * @return the written turn
     * @throws IllegalStateException if a new turn does not come after the last stored turn
     * @throws StoreRefusal          if the transcript cannot be read or written
     */
    public ChatTurn writeTurn(ChatId chatId, ChatRecord.Subject subject, ChatRecord.Scope scope, ChatTurn turn) {
        Objects.requireNonNull(chatId, CHAT_ID);
        Objects.requireNonNull(turn, "turn");
        var path = transcriptPath(chatId, subject, scope);
        return locked(path, () -> {
            var turns = new ArrayList<>(readTurns(path));
            var existing = -1;
            for (int index = 0; index < turns.size(); index++) {
                if (turns.get(index).turnId().equals(turn.turnId())) {
                    existing = index;
                    break;
                }
            }
            if (existing >= 0) {
                turns.set(existing, turn);
            } else {
                if (!turns.isEmpty() && turn.turnId().number().compareTo(turns.getLast().turnId().number()) <= 0) {
                    throw new IllegalStateException(
                            "A new turn must come after the last stored one: " + turn.turnId().value());
                }
                turns.add(turn);
            }
            writeTurns(path, turns);
            return turn;
        });
    }

    /**
     * Reads one page of the chat's transcript, newest first: at most {@value #PAGE_SIZE} turns older than the
     * {@code before} cursor, or the newest page when no cursor is given. The returned turns stay in ascending turn-id
     * order and the page's own {@code before} is the cursor of the next older page, present only when older turns
     * remain.
     *
     * @param chatId  the chat's id
     * @param subject the chat's subject
     * @param scope   the subject's scope
     * @param before  the cursor of the page: only turns older than it are read; {@code null} for the newest page
     * @return the page
     * @throws StoreRefusal if the transcript cannot be read or a line is not a turn
     */
    public Page page(ChatId chatId, ChatRecord.Subject subject, ChatRecord.Scope scope, @Nullable TurnId before) {
        return page(chatId, subject, scope, before, PAGE_SIZE);
    }

    /**
     * Reads one page of the chat's transcript with an explicit page bound of at most {@value #PAGE_SIZE} turns.
     *
     * @param chatId  the chat's id
     * @param subject the chat's subject
     * @param scope   the subject's scope
     * @param before  the cursor of the page, or {@code null}
     * @param limit   the requested page size, capped to {@value #PAGE_SIZE}
     * @return the page
     */
    public Page page(ChatId chatId, ChatRecord.Subject subject, ChatRecord.Scope scope, @Nullable TurnId before,
            int limit) {
        Objects.requireNonNull(chatId, CHAT_ID);
        if (limit < 1) {
            throw new IllegalArgumentException("A page holds at least one turn: " + limit);
        }
        var bound = Math.min(limit, PAGE_SIZE);
        var path = transcriptPath(chatId, subject, scope);
        var content = StoreSnapshot.read(path).content();
        if (content.isEmpty()) {
            return new Page(List.of(), null);
        }
        var lines = lineRanges(path, content.get());
        var selected = new ArrayList<ChatTurn>();
        TurnId newer = null;
        for (int index = lines.size() - 1; index >= 0; index--) {
            var range = lines.get(index);
            var turn = ChatTurnCodec.read(path, Arrays.copyOfRange(content.get(), range[0], range[1]));
            if (newer != null && turn.turnId().number().compareTo(newer.number()) >= 0) {
                throw StoreRefusal.unreadable(path, ChatTurn.FORMAT_VERSION,
                        "turn '%s' is out of order".formatted(turn.turnId().value()), null);
            }
            newer = turn.turnId();
            if (before == null || turn.turnId().number().compareTo(before.number()) < 0) {
                selected.add(turn);
                if (selected.size() > bound) {
                    break;
                }
            }
        }
        Collections.reverse(selected);
        if (selected.size() > bound) {
            var page = List.copyOf(selected.subList(1, selected.size()));
            return new Page(page, page.getFirst().turnId());
        }
        return new Page(List.copyOf(selected), null);
    }

    private static List<int[]> lineRanges(Path path, byte[] bytes) {
        var ranges = new ArrayList<int[]>();
        var start = 0;
        for (var index = 0; index < bytes.length; index++) {
            if (bytes[index] == '\n') {
                if (index == start) {
                    throw StoreRefusal.unreadable(path, ChatTurn.FORMAT_VERSION,
                            "blank line in the transcript", null);
                }
                ranges.add(new int[]{start, index});
                start = index + 1;
            }
        }
        if (start < bytes.length) {
            ranges.add(new int[]{start, bytes.length});
        }
        return ranges;
    }

    /**
     * One page of a transcript: the turns in ascending turn order and the cursor of the next older page.
     *
     * @param turns  the turns of the page, in ascending turn-id order
     * @param before the cursor of the next older page; {@code null} when the page reaches the first turn
     * @since 0.1
     */
    public record Page(List<ChatTurn> turns, @Nullable TurnId before) {

        /**
         * @throws NullPointerException if the turns are {@code null}
         */
        public Page {
            turns = List.copyOf(Objects.requireNonNull(turns, "turns"));
        }

        /** @return the cursor of the next older page; empty when the page reaches the first turn */
        public Optional<TurnId> beforeCursor() {
            return Optional.ofNullable(before);
        }
    }

    /**
     * @return whether the latest reply is still being written. An earlier reply that was abandoned while it was written
     *         holds nothing back.
     */
    private static boolean replying(List<ChatTurn> turns) {
        return turns.reversed().stream().filter(turn -> turn.kind() == Kind.REPLY).findFirst()
                .filter(turn -> turn.status() == Status.STREAMING).isPresent();
    }

    private static ChatTurn append(Path path, List<ChatTurn> turns, ChatTurn turn) {
        var updated = new ArrayList<>(turns);
        updated.add(turn);
        writeTurns(path, updated);
        return turn;
    }

    private static TurnId nextTurnId(List<ChatTurn> turns) {
        return turns.isEmpty() ? TurnId.of(1) : turns.getLast().turnId().next();
    }

    private static List<ChatTurn> readTurns(Path path) {
        var content = StoreSnapshot.read(path).content();
        if (content.isEmpty()) {
            return List.of();
        }
        var bytes = content.get();
        var turns = new ArrayList<ChatTurn>();
        for (var range : lineRanges(path, bytes)) {
            turns.add(ChatTurnCodec.read(path, Arrays.copyOfRange(bytes, range[0], range[1])));
        }
        BigInteger last = null;
        for (var turn : turns) {
            if (last != null && turn.turnId().number().compareTo(last) <= 0) {
                throw StoreRefusal.unreadable(path, ChatTurn.FORMAT_VERSION,
                        "turn '%s' is out of order".formatted(turn.turnId().value()), null);
            }
            last = turn.turnId().number();
        }
        return List.copyOf(turns);
    }

    private static void writeTurns(Path path, List<ChatTurn> turns) {
        var bytes = render(turns);
        var directory = path.getParent();
        var temporary = directory.resolve(path.getFileName() + ".tmp." + UUID.randomUUID());
        try {
            Files.createDirectories(directory);
            try {
                SyncedFiles.writeNew(temporary, bytes);
                Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Chat transcript cannot be written: " + path, e);
        }
        try {
            SyncedFiles.forceDirectory(directory);
        } catch (IOException e) {
            throw new UncheckedIOException(
                    "Chat transcript was replaced, but its directory cannot be forced to disk: " + path, e);
        }
    }

    private static byte[] render(List<ChatTurn> turns) {
        var out = new ByteArrayOutputStream();
        for (var turn : turns) {
            var line = ChatTurnCodec.write(turn);
            out.writeBytes(line);
            out.write('\n');
        }
        return out.toByteArray();
    }

    private static <T> T locked(Path path, Supplier<T> action) {
        var lock = LOCKS.computeIfAbsent(path, key -> new ReentrantLock());
        lock.lock();
        try {
            requireScopeDirectory(path);
            Files.createDirectories(path.getParent());
            try (var channel = FileChannel.open(lockFile(path), StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
                var fileLock = channel.lock();
                try {
                    return action.get();
                } finally {
                    fileLock.release();
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Chat transcript cannot be locked: " + path, e);
        } finally {
            lock.unlock();
        }
    }

    private static void requireScopeDirectory(Path path) {
        var scopeDirectory = path.getParent().getParent();
        if (!Files.isDirectory(scopeDirectory)) {
            throw new IllegalStateException("the chat scope directory does not exist: " + scopeDirectory);
        }
    }

    private static Path lockFile(Path path) {
        return path.resolveSibling(path.getFileName() + ".lock");
    }
}
