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

import static de.planmarshall.runtime.question.QuestionFixtures.asked;
import static de.planmarshall.runtime.question.QuestionFixtures.closing;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.spi.QuestionRecordReader.QuestionRead.Open;
import de.planmarshall.core.spi.QuestionRecordReader.QuestionRead.Resolved;
import de.planmarshall.core.spi.QuestionRecordReader.QuestionRead.Unreadable;
import de.planmarshall.core.spi.QuestionRecordReader.ReadRequest;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.WorkspaceRoots;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.question.QuestionFixtures.EndOfLine;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;
import de.planmarshall.runtime.workspace.WorkspaceConfinement;

/**
 * The read of the adapter as a read (PM-SEC-2, ADR {@code core-store/032}): it takes no lock an append waits on, writes
 * nothing, and passes the log path through the workspace confinement, where a refused path is a value.
 */
@EnableGeneratorController
@DisplayName("Question log record reader: the read is a read")
class QuestionLogRecordReaderReadTest {

    private static final String PROJECT = "pm-mcp-core";
    private static final String PLAN = "a-plan";

    private String question;

    @TempDir
    Path temp;

    private Path base;
    private JournalScope plan;
    private FileLockManager locks;
    private QuestionLogRecordReader reader;

    @BeforeEach
    void createRuntime() throws IOException {
        question = RuntimeGenerators.questionIds().next();
        base = temp.toRealPath();
        plan = JournalScope.plan(base, PROJECT, PLAN);
        Files.createDirectories(plan.journalFile().getParent());
        locks = new FileLockManager(event -> {
            // a lock acquisition of these tests records nothing
        });
        reader = QuestionFixtures.reader(base, PROJECT);
    }

    private ReadRequest request(String scopeId, String questionId) {
        return new ReadRequest(scopeId, questionId);
    }

    @Nested
    @DisplayName("the file tree of the scope")
    class FileTree {

        @ParameterizedTest
        @EnumSource(EndOfLine.class)
        @DisplayName("is identical before and after a read: same names, sizes and modification times")
        void leavesTheTreeUnchanged(EndOfLine endOfLine) throws Exception {
            QuestionFixtures.append(locks, plan, endOfLine, asked(question),
                    closing(question, QuestionEvent.ANSWERED));
            var before = tree(plan.pathBase());

            var read = reader.read(request(PLAN, question));

            assertEquals(new Resolved("answered"), read,
                    "a resolved record reads back as resolved");
            assertEquals(before, tree(plan.pathBase()),
                    "a read leaves the names, sizes and times unchanged");
        }

        private static Map<String, String> tree(Path root) throws IOException {
            try (var walk = Files.walk(root)) {
                return walk.collect(Collectors.toMap(
                        path -> root.relativize(path).toString(),
                        FileTree::describe,
                        (left, right) -> left,
                        TreeMap::new));
            }
        }

        private static String describe(Path path) {
            try {
                if (Files.isDirectory(path)) {
                    return "directory:" + Files.getLastModifiedTime(path).toMillis();
                }
                return "file:" + Files.size(path) + ":" + Files.getLastModifiedTime(path).toMillis();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    @Nested
    @DisplayName("an append that holds the lock")
    class AppendLock {

        @ParameterizedTest
        @EnumSource(EndOfLine.class)
        @DisplayName("does not delay the read, and the read does not block the append it follows")
        void readsWhileAnotherThreadHoldsTheAppendLock(EndOfLine endOfLine) throws Exception {
            QuestionFixtures.append(locks, plan, endOfLine, asked(question));
            var locked = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            var failure = new AtomicReference<Throwable>();
            var holder = Thread.ofPlatform().start(() -> {
                try (var transaction = locks.openTransaction()) {
                    transaction.acquire(plan.lockKey());
                    locked.countDown();
                    release.await();
                } catch (InterruptedException _) {
                    Thread.currentThread().interrupt();
                } catch (RuntimeException e) {
                    failure.set(e);
                }
            });

            try {
                assertTrue(locked.await(10, SECONDS), "the holder should hold the append lock");
                var read = assertTimeout(Duration.ofSeconds(10),
                        () -> reader.read(request(PLAN, question)),
                        "a read takes no lock while an append holds it");
                assertEquals(new Open(), read,
                        "the read returns open while the append is uncommitted");
            } finally {
                release.countDown();
                holder.join(10_000);
            }
            assertNull(failure.get(), "the lock holder ends without a failure");

            QuestionFixtures.append(locks, plan, endOfLine, closing(question, QuestionEvent.ANSWERED));

            assertEquals(new Resolved("answered"), reader.read(request(PLAN, question)),
                    "the append the read did not block is in the log");
        }
    }

    @Nested
    @DisplayName("the digest sidecar of the scope")
    class Digest {

        @Test
        @DisplayName("answers Unreadable when a valid out-of-band edit differs from the digest sidecar")
        void refusesAnOutOfBandEdit() throws Exception {
            QuestionFixtures.append(locks, plan, EndOfLine.LF, asked(question));
            var store = new QuestionLog(plan).store();
            Files.writeString(store, Files.readString(store)
                    + QuestionFixtures.line(closing(question, QuestionEvent.ANSWERED)) + "\n", StandardCharsets.UTF_8);

            var read = reader.read(request(PLAN, question));

            var unreadable = assertInstanceOf(Unreadable.class, read,
                    "an out-of-band edit is never reported open or resolved");
            assertEquals("the question log questions.jsonl has an unverified digest", unreadable.reason(),
                    "the reason names the unverified digest");
        }
    }

    @Nested
    @DisplayName("the confinement of the log path")
    class Confinement {

        @ParameterizedTest
        @EnumSource(EndOfLine.class)
        @DisplayName("answers Unreadable, as a value, for a log outside the confinement")
        void refusesAPathOutsideTheConfinement(EndOfLine endOfLine) throws Exception {
            QuestionFixtures.append(locks, plan, endOfLine, asked(question));
            var elsewhere = Files.createDirectories(base.resolve("elsewhere"));
            var confined = new QuestionLogRecordReader(base, PROJECT,
                    new WorkspaceConfinement(new WorkspaceRoots(elsewhere, Set.of())));

            var read = assertDoesNotThrow(() -> confined.read(request(PLAN, question)),
                    "a refused path is a value, never an exception");

            assertNotEquals(new Open(), read, "a refused log is never reported open");
            var unreadable = assertInstanceOf(Unreadable.class, read,
                    "the refused log is an unreadable value");
            assertEquals("the question log is refused with path_traversal_rejected: outside_workspace",
                    unreadable.reason(),
                    "the reason names the confinement refusal");
        }

        @Test
        @DisplayName("answers Unreadable when the enrolled root cannot be canonicalized")
        void refusesEveryPathOfAMissingRoot() {
            var missing = base.resolve("missing-root");
            var confined = new QuestionLogRecordReader(base, PROJECT,
                    new WorkspaceConfinement(new WorkspaceRoots(missing, Set.of())));

            var read = assertDoesNotThrow(() -> confined.read(request(PLAN, question)),
                    "a root that cannot be canonicalized is answered");

            var unreadable = assertInstanceOf(Unreadable.class, read,
                    "a missing root still yields an unreadable value");
            assertEquals("the question log is refused with path_traversal_rejected: canonicalization_failed",
                    unreadable.reason(),
                    "the reason names the canonicalization failure");
        }

        @ParameterizedTest
        @EnumSource(EndOfLine.class)
        @DisabledOnOs(OS.WINDOWS)
        @DisplayName("answers Unreadable for a scope directory reached through a symbolic link")
        void refusesASymbolicLink(EndOfLine endOfLine) throws Exception {
            QuestionFixtures.append(locks, plan, endOfLine, asked(question));
            var linkedScope = plan.pathBase().getParent().resolve("linked-plan");
            Files.createSymbolicLink(linkedScope, plan.pathBase());

            var read = assertDoesNotThrow(() -> reader.read(request("linked-plan", question)),
                    "a symbolic link is answered, not thrown");

            var unreadable = assertInstanceOf(Unreadable.class, read,
                    "the linked scope is an unreadable value");
            assertEquals("the question log is not reached by its canonical path", unreadable.reason(),
                    "the reason names the canonical path refusal");
        }
    }
}
