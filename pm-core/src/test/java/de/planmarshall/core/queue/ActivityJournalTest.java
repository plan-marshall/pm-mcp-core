/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.queue;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.queue.QueueTaskRecord.SignalAction;
import de.planmarshall.core.queue.QueueTaskRecord.SignalName;
import de.planmarshall.core.store.LockLevel;

/**
 * The activity journal of a task lies in the store of the task's scope and appends one entry per line under its own
 * leaf lock (Store Schemas § Activity Journal).
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// the refusal cases call one throwing method per case, by design
@DisplayName("Activity journal")
class ActivityJournalTest {

    // static: a well-formed queue task id that only names the journal, never compared
    private static final String TASK = "qt-" + "%016x".formatted(Generators.longs().next());
    // static: an arbitrary text prefix that only builds entry text no assertion compares
    private static final String LINE_PREFIX = Generators.letterStrings(3, 8).next();

    private static ActivityEntry signal(int seq) {
        return ActivityEntry.builder()
                .seq(seq)
                .attempt(1)
                .source(ActivityEntry.Source.SERVER)
                .kind(ActivityEntry.Kind.SIGNAL)
                .signal(new ActivityEntry.Signal(SignalName.AGENT_STARTED, SignalAction.RESTART))
                .at(QueueFixtures.AT)
                .build();
    }

    private static ActivityEntry text(int seq) {
        return ActivityEntry.builder()
                .seq(seq)
                .attempt(1)
                .source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.TEXT)
                .text(LINE_PREFIX + " " + seq)
                .at(QueueFixtures.AT)
                .build();
    }

    @Test
    @DisplayName("a plan's journal is plans/<plan_id>/tasks/activity/<queue_task_id>.jsonl")
    void planPath(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, "project-a", QueueFixtures.planScope(), new TestLocks());

        assertEquals(base.resolve("projects/project-a/plans/plan-a/tasks/activity/" + TASK + ".jsonl")
                        .toAbsolutePath().normalize(), journal.journalPath(TASK),
                "plan journal sits under the plan's activity directory");
    }

    @Test
    @DisplayName("a workspace journal is workspace/tasks/activity/<queue_task_id>.jsonl")
    void workspacePath(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, "project-a",
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.WORKSPACE, null), new TestLocks());

        assertEquals(base.resolve("projects/project-a/workspace/tasks/activity/" + TASK + ".jsonl")
                        .toAbsolutePath().normalize(), journal.journalPath(TASK),
                "workspace journal sits under workspace activity");
    }

    @Test
    @DisplayName("the machine's journal is machine/tasks/activity/<queue_task_id>.jsonl")
    void machinePath(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, null,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.MACHINE, null), new TestLocks());

        assertEquals(base.resolve("machine/tasks/activity/" + TASK + ".jsonl").toAbsolutePath().normalize(),
                journal.journalPath(TASK), "machine journal sits under machine activity");
    }

    @Test
    @DisplayName("the journal's leaf key names the journal, whose lock is the sibling .lock file")
    void journalLockKey(@TempDir Path base) {
        var locks = new TestLocks();
        var journal = new ActivityJournal(base.resolve("journal"), locks);

        journal.append(TASK, signal(1));

        var key = locks.acquisitions().getFirst();
        assertAll("the key of the journal lock",
                () -> assertEquals(LockLevel.LEAF, key.level(), "the journal lock is a leaf lock"),
                () -> assertEquals(journal.journalPath(TASK), key.lockFile(),
                        "the key names the journal, not its lock file"));
    }

    @Test
    @DisplayName("delete removes the journal and the sibling lock file beside it")
    void deleteRemovesTheSiblingLock(@TempDir Path base) throws Exception {
        var journal = new ActivityJournal(base.resolve("journal"), new TestLocks());
        journal.append(TASK, signal(1));
        var file = journal.journalPath(TASK);
        var lock = file.resolveSibling(file.getFileName() + ".lock");
        Files.writeString(lock, "");

        journal.delete(TASK);
        var journalStillThere = Files.exists(file);
        var lockStillThere = Files.exists(lock);
        journal.append(TASK, signal(1));

        assertAll("a deleted journal",
                () -> assertFalse(journalStillThere, "the journal itself is deleted"),
                () -> assertFalse(lockStillThere, "the sibling lock file is deleted"),
                () -> assertEquals(1, journal.entries(TASK).size(),
                        "the journal written again under the key holds one entry"));
    }

    @Test
    @DisplayName("entries are appended and read in sequence order")
    void appendAndRead(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, "project-a", QueueFixtures.planScope(), new TestLocks());

        journal.append(TASK, signal(1));
        journal.append(TASK, signal(2));

        assertAll(
                () -> assertEquals(List.of(signal(1), signal(2)), journal.entries(TASK),
                        "appended entries are read in sequence order"),
                () -> assertEquals(2, journal.entries(TASK).size(),
                        "both appended entries are present"));
    }

    @Test
    @DisplayName("an entry whose sequence is not the next one is refused")
    void sequence(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, "project-a", QueueFixtures.planScope(), new TestLocks());
        journal.append(TASK, signal(1));

        assertThrows(IllegalArgumentException.class, () -> journal.append(TASK, signal(3)),
                "a skipped sequence number is refused");
    }

    @Test
    @DisplayName("an observer sees the attempt's entries with the new one inside the appending transaction")
    void observerSeesTheNewEntry(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, "project-a", QueueFixtures.planScope(), new TestLocks());
        journal.append(TASK, signal(1));
        var seen = new ArrayList<Integer>();

        journal.appendNext(TASK, seq -> signal(seq), entries -> seen.addAll(
                entries.stream().map(ActivityEntry::seq).toList()));

        assertEquals(List.of(1, 2), seen, "the observer sees the new entry as well");
    }

    @Test
    @DisplayName("a throwing observer writes nothing")
    void observerRefusalWritesNothing(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, "project-a", QueueFixtures.planScope(), new TestLocks());

        assertThrows(IllegalStateException.class, () -> journal.appendNext(TASK, seq -> signal(seq), entries -> {
            throw new IllegalStateException("refused");
        }), "a throwing observer writes no entry");
        assertTrue(journal.entries(TASK).isEmpty(), "no entry survives the refused append");
    }

    @Test
    @DisplayName("an append beyond the bound rewrites the journal without its oldest text entries")
    void compaction(@TempDir Path base) {
        var journal = new ActivityJournal(base.resolve("journal"), new TestLocks(), 3);
        journal.append(TASK, text(1));
        journal.append(TASK, signal(2));
        journal.append(TASK, text(3));

        journal.append(TASK, text(4));

        var entries = journal.entries(TASK);
        assertAll(
                () -> assertEquals(3, entries.size(), "compaction keeps three entries"),
                () -> assertEquals(List.of(2, 3, 4), entries.stream().map(ActivityEntry::seq).toList(),
                        "compaction drops only the oldest text"),
                () -> assertEquals(ActivityEntry.Kind.SIGNAL, entries.getFirst().kind(),
                        "the oldest surviving entry is a signal"));
    }

    @Test
    @DisplayName("appendNext assigns the next sequence under the journal's lock")
    void appendNext(@TempDir Path base) {
        var journal = new ActivityJournal(base.resolve("journal"), new TestLocks(), 3);
        journal.appendNext(TASK, seq -> text(seq));
        journal.appendNext(TASK, seq -> text(seq));

        assertEquals(List.of(1, 2),
                journal.entries(TASK).stream().map(ActivityEntry::seq).toList(),
                "appendNext assigns increasing sequence numbers");
    }

    @Test
    @DisplayName("the next append repairs a torn last line")
    void tornTail(@TempDir Path base) throws Exception {
        var journal = ActivityJournal.ofScope(base, "project-a", QueueFixtures.planScope(), new TestLocks());
        var file = journal.journalPath(TASK);
        Files.createDirectories(file.getParent());
        var complete = ActivityEntryCodec.write(signal(1));
        var torn = Arrays.copyOf(complete, complete.length + 1);
        torn[complete.length] = '\n';
        var bytes = Arrays.copyOf(torn, torn.length + 12);
        System.arraycopy("{\"format_ver".getBytes(StandardCharsets.UTF_8), 0, bytes, torn.length,
                12);
        Files.write(file, bytes);

        journal.append(TASK, signal(2));

        var entries = journal.entries(TASK);
        assertAll(
                () -> assertEquals(2, entries.size(),
                        "the torn tail is replaced by the new entry"),
                () -> assertEquals(1, entries.getFirst().seq(),
                        "the repaired journal keeps its first entry"),
                () -> assertEquals(2, entries.getLast().seq(),
                        "the appended entry carries the next sequence"));
    }
}
