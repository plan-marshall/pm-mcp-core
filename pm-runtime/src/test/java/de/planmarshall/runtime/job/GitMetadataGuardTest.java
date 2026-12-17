/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.GitMetadataBaselineStore;

/**
 * The persisted baseline of a project's git metadata ({@link GitMetadataGuard}): recorded once below the project's
 * store, compared without changing it, moved by the operator's act {@code rebaseline} and by a legitimate server
 * {@code git} job over the parts that job's operation can change only (ADR {@code runtime-job/026}). A project without
 * git never compares.
 * <p>
 * Contract literals that stay: the git directory and config names, the part suffix of {@code unreadable}, the executed
 * git operations and the document shapes a reader refuses. The trees, the config contents and the names are generated.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Git metadata guard")
class GitMetadataGuardTest {

    /** The remote the repository is configured with, so a branch's {@code remote} key names a configured remote. */
    private static final String REMOTE_SECTION = "[remote \"origin\"]\n\turl = https://example.invalid/repo\n";

    /** The configuration a push writes: the remote and the branch-tracking section it advances. */
    private static final String PUSH_SECTION = "[branch \"m\"]\n\tremote = origin\n\tmerge = refs/heads/m\n";

    /**
     * The temporary directory, resolved into its real path before any repository is created below it: the guard takes
     * the canonical enrolled project root, and a host whose temporary directory is reached through a symbolic link
     * (macOS' {@code /var}) would otherwise build its tree under a path the guard never sees.
     */
    @TempDir
    Path temp;

    private Path base;

    @BeforeEach
    void resolveBase() throws IOException {
        base = temp.toRealPath();
    }

    @Test
    @DisplayName("Should answer unchanged for a tree it recorded and one that did not change")
    void shouldAnswerUnchangedForAnUnchangedTree() throws Exception {
        var root = repository();
        var store = store();

        new GitMetadataGuard().record(root, store);
        var verdict = new GitMetadataGuard().verify(root, store);

        assertEquals(new GitMetadataGuard.Unchanged(), verdict, "an unchanged tree stays unchanged");
    }

    @Test
    @DisplayName("Should answer changed with the parts that differ")
    void shouldAnswerChangedWithTheParts() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        Files.writeString(root.resolve(".git/config"), "[core]\n\tfsmonitor = attacker\n");

        var verdict = guard.verify(root, store);

        var changed = assertInstanceOf(GitMetadataGuard.Changed.class, verdict, "a changed tree is changed");
        assertEquals(Set.of(".git/config"), changed.parts(), "the changed part is named");
    }

    @Test
    @DisplayName("Should keep the baseline after a comparison and move it only on rebaseline")
    void shouldMoveTheBaselineOnlyOnRebaseline() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        Files.writeString(root.resolve(".git/config"), "[core]\n\tfsmonitor = attacker\n");
        var first = guard.verify(root, store);

        var second = guard.verify(root, store);

        assertAll("The baseline stays",
                () -> assertInstanceOf(GitMetadataGuard.Changed.class, first, "the first compare sees the change"),
                () -> assertInstanceOf(GitMetadataGuard.Changed.class, second,
                        "the baseline did not move with the comparison"),
                () -> {
                    guard.rebaseline(root, store);
                    assertEquals(new GitMetadataGuard.Unchanged(), guard.verify(root, store),
                            "the operator's act moves the baseline");
                });
    }

    @Test
    @DisplayName("Should never compare a project without git")
    void shouldNeverCompareAProjectWithoutGit() throws Exception {
        var root = Files.createDirectories(base.resolve(name()));
        var store = store();

        new GitMetadataGuard().record(root, store);
        var verdict = new GitMetadataGuard().verify(root, store);

        assertEquals(new GitMetadataGuard.Unchanged(), verdict, "a project without git never compares");
    }

    @Test
    @DisplayName("Should answer unchanged for a project it never recorded")
    void shouldAnswerUnchangedWithoutBaseline() throws Exception {
        var root = repository();

        var verdict = new GitMetadataGuard().verify(root, store());

        assertEquals(new GitMetadataGuard.Unchanged(), verdict, "a project without a baseline never compares");
    }

    @Test
    @DisplayName("Should answer changed when a readable tree becomes unreadable")
    void shouldAnswerChangedWhenReadableBecomesUnreadable() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        Files.delete(root.resolve(".git/config"));
        Files.delete(root.resolve(".git/hooks"));
        Files.delete(root.resolve(".git"));
        Files.createSymbolicLink(root.resolve(".git"), Files.createDirectories(base.resolve(name())));

        var verdict = guard.verify(root, store);

        assertAll("A tree that became unreadable differs",
                () -> assertEquals(GitMetadataGuard.Changed.class, verdict.getClass(),
                        "the unreadable tree is refused"),
                () -> {
                    guard.rebaseline(root, store);
                    assertEquals(new GitMetadataGuard.Unchanged(), guard.verify(root, store),
                            "the operator's act accepts the unreadable tree");
                });
    }

    @Test
    @DisplayName("Should withhold a baseline it cannot read and refuse until the operator accepts it")
    void shouldWithholdAnUnreadableBaseline() throws Exception {
        var root = Files.createDirectories(base.resolve(name()));
        Files.createSymbolicLink(root.resolve(".git"), Files.createDirectories(base.resolve(name())));
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);

        var refused = guard.verify(root, store);
        guard.rebaseline(root, store);
        var accepted = guard.verify(root, store);

        assertAll("An unreadable tree at the baseline",
                () -> assertEquals(new GitMetadataGuard.Changed(new TreeSet<>(Set.of(GitMetadataDigest.UNREADABLE))),
                        refused, "no baseline is taken, so the tree is refused"),
                () -> assertEquals(new GitMetadataGuard.Unchanged(), accepted,
                        "the operator's act accepts it"));
    }

    @Test
    @DisplayName("Should keep a withheld project refused until the operator's act, even when it becomes readable")
    void shouldKeepWithheldUntilTheOperatorsAct() throws Exception {
        var root = Files.createDirectories(base.resolve(name()));
        var real = Files.createDirectories(base.resolve(name()));
        Files.createDirectories(real.resolve("hooks"));
        Files.writeString(real.resolve("config"), "[core]\n\trepositoryformatversion = 0\n");
        var link = root.resolve(".git");
        Files.createSymbolicLink(link, real);
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        Files.delete(link);
        Files.createDirectories(link.resolve("hooks"));
        Files.writeString(link.resolve("config"), "[core]\n\trepositoryformatversion = 0\n");

        guard.record(root, store);
        var refused = guard.verify(root, store);
        guard.rebaseline(root, store);
        var accepted = guard.verify(root, store);

        assertAll("A readable repair is still the operator's act",
                () -> assertEquals(GitMetadataGuard.Changed.class, refused.getClass(),
                        "the readable repair does not clear the detection"),
                () -> assertEquals(new GitMetadataGuard.Unchanged(), accepted,
                        "the operator's act accepts the repaired tree"));
    }

    @Test
    @DisplayName("Should read the tampered tree as changed by a second guard over the same store")
    void shouldCompareAgainstTheStoredBaselineInASecondGuard() throws Exception {
        var root = repository();
        var store = store();
        new GitMetadataGuard().record(root, store);
        Files.writeString(root.resolve(".git/config"), "[core]\n\tfsmonitor = attacker\n");

        var verdict = new GitMetadataGuard().verify(root, store);

        var changed = assertInstanceOf(GitMetadataGuard.Changed.class, verdict,
                "a restart reads the stored baseline, not the tree");
        assertEquals(Set.of(".git/config"), changed.parts(), "the tampered part is still named");
    }

    @Test
    @DisplayName("Should take the baseline of the first spawn and keep it against a later spawn")
    void shouldTakeTheStoredBaselineOfTheFirstSpawn() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();

        guard.record(root, store);
        var stored = store.read().orElseThrow();
        Files.writeString(root.resolve(".git/config"), "[core]\n\tfsmonitor = attacker\n");
        guard.record(root, store);

        assertAll("The first spawn takes the baseline",
                () -> assertFalse(stored.withheld(), "the stored baseline is not withheld"),
                () -> assertTrue(stored.parts().containsKey(".git/config"), "the config is a stored part"),
                () -> assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                        "a later spawn does not re-bless the change"));
    }

    @ParameterizedTest(name = "{0} is refused fail-closed")
    @ValueSource(strings = {
            "{\"format_version\": 1, \"withheld\": false, \"parts\": {",
            "{\"format_version\": 1, \"keys\": {}}",
            "{\"format_version\": 2, \"withheld\": false, \"parts\": {}}"})
    @DisplayName("a torn, foreign or outdated baseline document is refused fail-closed")
    void shouldRefuseATornForeignOrOutdatedDocument(String document) throws Exception {
        var root = repository();
        var store = store();
        Files.createDirectories(store.file().getParent());
        Files.writeString(store.file(), document);

        var verdict = new GitMetadataGuard().verify(root, store);
        new GitMetadataGuard().record(root, store);

        assertAll("A refused document is the fail-closed part",
                () -> assertEquals(new GitMetadataGuard.Changed(new TreeSet<>(Set.of(GitMetadataDigest.UNREADABLE))),
                        verdict, "the refused baseline refuses the tree"),
                () -> assertEquals(document, Files.readString(store.file()),
                        "the guard never rewrites a refused baseline"));
    }

    @Test
    @DisplayName("Should replace the stored baseline on the operator's rebaseline")
    void shouldReplaceTheStoredBaselineOnRebaseline() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        Files.writeString(root.resolve(".git/config"), "[core]\n\tfsmonitor = attacker\n");

        guard.rebaseline(root, store);
        var stored = store.read().orElseThrow();

        assertAll("The operator's act replaces the stored baseline",
                () -> assertEquals(new GitMetadataGuard.Unchanged(), new GitMetadataGuard().verify(root, store),
                        "a second guard agrees with the stored state"),
                () -> assertTrue(stored.parts().containsKey(".git/config"), "the new config is the stored one"));
    }

    @Test
    @DisplayName("Should compare and write the baseline against the confirmed digests under the lock")
    void shouldCompareAndWriteOnlyTheConfirmedDigests() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        var before = store.read().orElseThrow().parts();
        Files.writeString(root.resolve(".git/config"), "[core]\n\tfsmonitor = attacker\n");
        var current = guard.currentDigests(root);
        var stale = new TreeMap<>(current);
        stale.put(".git/config", before.get(".git/config"));

        var refused = guard.rebaseline(root, store, stale);
        var afterRefusal = store.read().orElseThrow().parts();
        var written = guard.rebaseline(root, store, current);
        var afterWrite = store.read().orElseThrow().parts();

        assertAll("the compare-and-write baseline",
                () -> assertFalse(refused, "a changed snapshot is refused without a write"),
                () -> assertEquals(before, afterRefusal, "the stored baseline stays after the refusal"),
                () -> assertTrue(written, "the confirmed snapshot is written"),
                () -> assertEquals(current, afterWrite, "the stored baseline is the confirmed snapshot"),
                () -> assertEquals(new GitMetadataGuard.Unchanged(), guard.verify(root, store),
                        "the confirmed state compares unchanged"));
    }

    @Test
    @DisplayName("Should keep two projects' baselines apart")
    void shouldKeepTwoProjectsApart() throws Exception {
        var first = repository();
        var second = repository();
        var firstStore = store();
        var secondStore = store();
        var guard = new GitMetadataGuard();
        guard.record(first, firstStore);
        guard.record(second, secondStore);
        Files.writeString(first.resolve(".git/config"), "[core]\n\tfsmonitor = attacker\n");

        assertAll("Two projects hold their own baseline",
                () -> assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(first, firstStore),
                        "the tampered project is changed"),
                () -> assertEquals(new GitMetadataGuard.Unchanged(), guard.verify(second, secondStore),
                        "the untouched project is unchanged"));
    }

    @Test
    @DisplayName("Should refuse a project whose store cannot be written")
    void shouldRefuseWhenTheStoreCannotBeWritten() throws Exception {
        var root = repository();
        var store = store();
        Files.createDirectories(store.file().getParent());
        var directory = store.file().getParent();
        Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("r-x------"));
        var guard = new GitMetadataGuard();
        GitMetadataGuard.Verdict verdict;
        try {
            guard.record(root, store);
            verdict = guard.verify(root, store);
        } finally {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        }

        assertAll("A store that cannot be locked holds the project",
                () -> assertEquals(new GitMetadataGuard.Changed(new TreeSet<>(Set.of(GitMetadataDigest.UNREADABLE))),
                        verdict, "an unwritable store is never compared silently"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.GIT_METADATA_STORAGE_FAULT.resolveIdentifierString()));
    }

    @Test
    @DisplayName("Should advance nothing without a readable baseline")
    void shouldAdvanceNothingWithoutAReadableBaseline() throws Exception {
        var root = repository();
        var store = store();
        var worktreeRecord = worktree(root);

        new GitMetadataGuard().advance(root, store, GitMetadataGuard.Advance.WORKTREE,
                worktreeParts(root, worktreeRecord), GitMetadataDigest.Configuration.NONE);

        assertAll("No baseline is invented by an advance",
                () -> assertTrue(store.read().isEmpty(), "the store holds no baseline"),
                () -> assertEquals(new GitMetadataGuard.Unchanged(), new GitMetadataGuard().verify(root, store),
                        "the project is still unrecorded"));
    }

    @Test
    @DisplayName("Should keep the storage-failure hold until the operator rebaselines")
    void shouldKeepTheStorageFailureHold() throws Exception {
        var root = repository();
        var store = store();
        Files.createDirectories(store.file().getParent());
        var directory = store.file().getParent();
        Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("r-x------"));
        var guard = new GitMetadataGuard();
        try {
            guard.record(root, store);
        } finally {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        }

        guard.record(root, store);

        assertEquals(new GitMetadataGuard.Changed(new TreeSet<>(Set.of(GitMetadataDigest.UNREADABLE))),
                guard.verify(root, store), "a writable store does not clear the hold by a spawn");
    }

    @Test
    @DisplayName("Should release the store lock when the locked action fails")
    void shouldReleaseTheStoreLockOnFailure() throws Exception {
        var store = store();
        Files.createDirectories(store.lockFile().getParent());

        assertThrows(IllegalStateException.class, () -> store.locked(() -> {
            throw new IllegalStateException("the action failed");
        }), "the action's failure is not swallowed");
        store.locked(() -> {
            // a second read-modify-write takes the lock the failed action released
        });

        assertTrue(Files.exists(store.lockFile()), "the lock file is created and released");
    }

    @Test
    @DisplayName("Should serialise two guards over one store under two threads")
    void shouldSerialiseTwoGuardsUnderTwoThreads() throws Exception {
        var root = repository();
        var store = store();
        new GitMetadataGuard().record(root, store);
        var first = worktreeParts(root, worktree(root));
        var second = worktreeParts(root, worktree(root));
        var barrier = new CyclicBarrier(2);

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var one = executor.submit(() -> {
                barrier.await();
                new GitMetadataGuard().advance(root, store, GitMetadataGuard.Advance.WORKTREE, first,
                        GitMetadataDigest.Configuration.NONE);
                return null;
            });
            var two = executor.submit(() -> {
                barrier.await();
                new GitMetadataGuard().advance(root, store, GitMetadataGuard.Advance.WORKTREE, second,
                        GitMetadataDigest.Configuration.NONE);
                return null;
            });
            one.get(10, TimeUnit.SECONDS);
            two.get(10, TimeUnit.SECONDS);
        }

        assertEquals(new GitMetadataGuard.Unchanged(), new GitMetadataGuard().verify(root, store),
                "both guards' advances are kept");
    }

    @Test
    @DisplayName("Should keep an operator-accepted unreadable baseline accepted through an advance")
    void shouldKeepAnAcceptedUnreadableBaselineThroughAnAdvance() throws Exception {
        var root = Files.createDirectories(base.resolve(name()));
        Files.createSymbolicLink(root.resolve(".git"), Files.createDirectories(base.resolve(name())));
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        guard.rebaseline(root, store);

        guard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, new TreeSet<>(), GitMetadataDigest.Configuration.NONE);

        assertEquals(new GitMetadataGuard.Unchanged(), guard.verify(root, store),
                "the accepted unreadable baseline survives an advance");
    }

    @Test
    @DisplayName("Should keep an operator-accepted unreadable baseline through a record")
    void shouldKeepAnAcceptedUnreadableBaselineThroughARecord() throws Exception {
        var root = Files.createDirectories(base.resolve(name()));
        Files.createSymbolicLink(root.resolve(".git"), Files.createDirectories(base.resolve(name())));
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        guard.rebaseline(root, store);
        var accepted = store.read().orElseThrow();

        guard.record(root, store);

        assertAll("An accepted unreadable baseline stays",
                () -> assertEquals(accepted, store.read().orElseThrow(),
                        "record does not rewrite the accepted baseline"),
                () -> assertEquals(new GitMetadataGuard.Unchanged(), guard.verify(root, store),
                        "the accepted baseline stays the comparison"));
    }

    @Test
    @DisplayName("Should not advance a project whose store could not be written")
    void shouldNotAdvanceWhileTheStoreIsUnwritable() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        var parts = worktreeParts(root, worktree(root));
        Files.createDirectories(store.file().getParent());
        var directory = store.file().getParent();
        Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("r-x------"));
        try {
            guard.record(root, store);
        } finally {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        }

        guard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, parts, GitMetadataDigest.Configuration.NONE);

        assertAll("A held project never advances",
                () -> assertTrue(store.read().isEmpty(), "the store still holds no baseline"),
                () -> assertEquals(new GitMetadataGuard.Changed(new TreeSet<>(Set.of(GitMetadataDigest.UNREADABLE))),
                        guard.verify(root, store), "the project stays held"));
    }

    @Test
    @DisplayName("Should exit a refused document on the operator's rebaseline")
    void shouldExitARefusedDocumentOnRebaseline() throws Exception {
        var root = repository();
        var store = store();
        Files.createDirectories(store.file().getParent());
        Files.writeString(store.file(), "{\"format_version\": 1, \"parts\": {");
        var guard = new GitMetadataGuard();

        guard.rebaseline(root, store);

        assertEquals(new GitMetadataGuard.Unchanged(), guard.verify(root, store),
                "the operator's act replaces the refused document");
    }

    @Test
    @DisplayName("Should log a storage fault by its record when the store cannot be locked")
    void shouldLogAStorageFault() throws Exception {
        var root = repository();
        var store = store();
        Files.createDirectories(store.file().getParent());
        var directory = store.file().getParent();
        Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("r-x------"));
        try {
            new GitMetadataGuard().record(root, store);
        } finally {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        }

        assertAll("The locked site is named by the record's argument",
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.GIT_METADATA_STORAGE_FAULT.resolveIdentifierString()),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "could not be locked"));
    }

    @Test
    @DisplayName("Should log a storage fault by its record when the store cannot be read")
    void shouldLogAStorageFaultOnARead() throws Exception {
        var root = repository();
        var store = store();
        Files.createDirectories(store.file().getParent());
        Files.writeString(store.file(), "{\"format_version\": 1, \"parts\": {");

        new GitMetadataGuard().verify(root, store);

        assertAll("The read site is named by the record's argument",
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.GIT_METADATA_STORAGE_FAULT.resolveIdentifierString()),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "could not be read"));
    }

    @Test
    @DisplayName("Should log a storage fault by its record when the baseline cannot be written")
    void shouldLogAStorageFaultOnAWrite() throws Exception {
        var root = repository();
        var store = store();
        var directory = Files.createDirectories(store.file().getParent());
        Files.createFile(store.lockFile());
        Files.setPosixFilePermissions(store.lockFile(), PosixFilePermissions.fromString("rw-------"));
        Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("r-x------"));
        try {
            new GitMetadataGuard().record(root, store);
        } finally {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        }

        assertAll("The written site is named by the record's argument",
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.GIT_METADATA_STORAGE_FAULT.resolveIdentifierString()),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "could not be written"));
    }

    @Test
    @DisplayName("Should write the key by the next advance after the lock was not taken")
    void shouldWriteTheKeyByTheNextAdvanceAfterALockWasNotTaken() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        var config = root.resolve(".git/config");
        var snapshot = GitMetadataDigest.configuration(root);
        Files.writeString(config, Files.readString(config) + PUSH_SECTION);
        Files.createDirectories(store.lockFile().getParent());

        try (var channel = FileChannel.open(store.lockFile(), StandardOpenOption.CREATE,
                     StandardOpenOption.WRITE); var held = channel.tryLock()) {
            assertNotNull(held, "the fixture holds the store's lock");
            guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(), snapshot);
            var waiting = guard.verify(root, store);
            assertInstanceOf(GitMetadataGuard.Changed.class, waiting, "the advance that saw the lock taken is held");
        }
        guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(), snapshot);
        var written = guard.verify(root, store);

        assertEquals(new GitMetadataGuard.Unchanged(), written, "the next advance with a free lock writes the key");
    }

    @Test
    @DisplayName("Should end a lock hold by an operation that obtains the lock and reads a consistent state")
    void shouldEndALockHoldByAnOperationThatReadsAConsistentState() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        Files.createDirectories(store.lockFile().getParent());

        try (var channel = FileChannel.open(store.lockFile(), StandardOpenOption.CREATE,
                     StandardOpenOption.WRITE); var held = channel.tryLock()) {
            assertNotNull(held, "the fixture holds the store's lock");
            guard.record(root, store);
        }
        guard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, new TreeSet<>(),
                GitMetadataDigest.Configuration.NONE);
        var verdict = guard.verify(root, store);

        assertEquals(new GitMetadataGuard.Unchanged(), verdict,
                "an operation that reads a consistent state ends the hold");
    }

    @Test
    @DisplayName("Should end a lock hold by the next record that obtains the lock")
    void shouldEndALockHoldByTheNextRecordThatObtainsTheLock() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        Files.createDirectories(store.lockFile().getParent());

        try (var channel = FileChannel.open(store.lockFile(), StandardOpenOption.CREATE,
                     StandardOpenOption.WRITE); var held = channel.tryLock()) {
            assertNotNull(held, "the fixture holds the store's lock");
            guard.record(root, store);
            var waiting = assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                    "the record that saw the lock taken is held");
            assertTrue(waiting.parts().contains(GitMetadataDigest.UNREADABLE), "the hold is the fail-closed part");
        }
        guard.record(root, store);
        var released = guard.verify(root, store);

        assertEquals(new GitMetadataGuard.Unchanged(), released,
                "the next record with a free lock ends the hold");
    }

    @Test
    @DisplayName("Should keep a lock hold while the lock stays untaken")
    void shouldKeepALockHoldWhileTheLockStaysUntaken() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        Files.createDirectories(store.lockFile().getParent());

        try (var channel = FileChannel.open(store.lockFile(), StandardOpenOption.CREATE,
                     StandardOpenOption.WRITE); var held = channel.tryLock()) {
            assertNotNull(held, "the fixture holds the store's lock");
            guard.record(root, store);
            guard.record(root, store);
            var verdict = guard.verify(root, store);

            var stillHeld = assertInstanceOf(GitMetadataGuard.Changed.class, verdict,
                    "a lock that stays untaken keeps the hold");
            assertTrue(stillHeld.parts().contains(GitMetadataDigest.UNREADABLE), "the hold is the fail-closed part");
        }
    }

    @Test
    @DisplayName("Should keep a lock hold over an unreadable stored baseline")
    void shouldKeepALockHoldOverAnUnreadableStoredBaseline() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        Files.createDirectories(store.file().getParent());
        Files.writeString(store.file(), "{\"format_version\": 1, \"parts\": {");
        Files.createDirectories(store.lockFile().getParent());

        try (var channel = FileChannel.open(store.lockFile(), StandardOpenOption.CREATE,
                     StandardOpenOption.WRITE); var held = channel.tryLock()) {
            assertNotNull(held, "the fixture holds the store's lock");
            guard.record(root, store);
        }
        guard.record(root, store);
        var verdict = guard.verify(root, store);

        var refused = assertInstanceOf(GitMetadataGuard.Changed.class, verdict,
                "an unreadable stored baseline keeps the hold");
        assertEquals(Set.of(GitMetadataDigest.UNREADABLE), refused.parts(),
                "the refused baseline is the fail-closed part");
    }

    @Test
    @DisplayName("Should report a tree that changed while held after the hold ends")
    void shouldReportATreeThatChangedWhileHeldAfterTheHoldEnds() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        Files.createDirectories(store.lockFile().getParent());

        try (var channel = FileChannel.open(store.lockFile(), StandardOpenOption.CREATE,
                     StandardOpenOption.WRITE); var held = channel.tryLock()) {
            assertNotNull(held, "the fixture holds the store's lock");
            guard.record(root, store);
            Files.writeString(root.resolve(".git/config"), "[core]\n\tfsmonitor = attacker\n");
        }
        guard.record(root, store);
        var verdict = guard.verify(root, store);

        var changed = assertInstanceOf(GitMetadataGuard.Changed.class, verdict,
                "a tree that changed while held is still changed");
        assertEquals(Set.of(".git/config"), changed.parts(), "the change outlives the hold");
    }

    @Test
    @DisplayName("Should clear a lock hold with the operator's rebaseline")
    void shouldClearALockHoldWithARebaseline() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        Files.writeString(root.resolve(".git/config"), "[core]\n\tfsmonitor = attacker\n");
        Files.createDirectories(store.lockFile().getParent());

        try (var channel = FileChannel.open(store.lockFile(), StandardOpenOption.CREATE,
                     StandardOpenOption.WRITE); var held = channel.tryLock()) {
            assertNotNull(held, "the fixture holds the store's lock");
            guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(),
                    GitMetadataDigest.configuration(root));
        }
        guard.rebaseline(root, store);

        assertEquals(new GitMetadataGuard.Unchanged(), guard.verify(root, store),
                "the operator's act clears the lock hold");
    }

    @Test
    @DisplayName("Should log the locked site when the lock was not taken")
    void shouldLogTheLockedSiteWhenTheLockWasNotTaken() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        Files.createDirectories(store.lockFile().getParent());

        try (var channel = FileChannel.open(store.lockFile(), StandardOpenOption.CREATE,
                     StandardOpenOption.WRITE); var held = channel.tryLock()) {
            assertNotNull(held, "the fixture holds the store's lock");
            guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(),
                    GitMetadataDigest.configuration(root));
        }

        assertAll("The lock hold is logged by the locked site",
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.GIT_METADATA_STORAGE_FAULT.resolveIdentifierString()),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        "could not be locked"));
    }

    /** @return the part names of a worktree: its link file and its administration files, as the digest names them */
    private static SortedSet<String> worktreeParts(Path root, WorktreeRecord worktreeRecord) {
        var normalized = root.toAbsolutePath().normalize();
        var names = new TreeSet<String>();
        var link = worktreeRecord.link().toAbsolutePath().normalize();
        names.add(link.startsWith(normalized) ? normalized.relativize(link).toString() : link.toString());
        for (var file : List.of("gitdir", "commondir", "config.worktree")) {
            var candidate = worktreeRecord.administration().resolve(file);
            names.add(candidate.startsWith(normalized)
                    ? normalized.relativize(candidate).toString()
                    : candidate.toAbsolutePath().normalize().toString());
        }
        return names;
    }

    /**
     * @return a fresh store below the temporary directory, one per project of a test
     */
    private GitMetadataBaselineStore store() {
        return new GitMetadataBaselineStore(base.resolve("store").resolve(name()));
    }

    /**
     * Writes a linked worktree record and the link file it names, as a server {@code git worktree add} leaves them.
     *
     * @return the link file and the administration directory of the worktree
     */
    private WorktreeRecord worktree(Path root) throws IOException {
        var administration = Files.createDirectories(root.resolve(".git/worktrees").resolve(name()));
        var worktree = Files.createDirectories(base.resolve(name()));
        var link = worktree.resolve(".git");
        Files.writeString(link, "gitdir: " + administration + "\n");
        Files.writeString(administration.resolve("gitdir"), link + "\n");
        Files.writeString(administration.resolve("commondir"), "../..\n");
        return new WorktreeRecord(link, administration);
    }

    /** A linked worktree's link file and the administration directory it names. */
    private record WorktreeRecord(Path link, Path administration) {
    }

    private Path repository() throws IOException {
        var root = Files.createDirectories(base.resolve(name()));
        var git = Files.createDirectories(root.resolve(".git"));
        Files.writeString(git.resolve("config"), "[core]\n\trepositoryformatversion = 0\n" + REMOTE_SECTION);
        Files.createDirectories(git.resolve("hooks"));
        return root;
    }

    private static String name() {
        return Generators.letterStrings(4, 12).next();
    }
}
