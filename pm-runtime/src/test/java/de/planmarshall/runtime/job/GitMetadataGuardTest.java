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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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

    /** The configuration a push writes: a core section and the branch-tracking section it advances. */
    private static final String BRANCH_SECTION =
            "[core]\n\trepositoryformatversion = 0\n" + REMOTE_SECTION
                    + "[branch \"main\"]\n\tremote = origin\n\tmerge = refs/heads/main\n";

    @TempDir
    Path base;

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

        assertEquals(new GitMetadataGuard.Changed(new TreeSet<>(Set.of(GitMetadataDigest.UNREADABLE))), verdict,
                "an unwritable store is never compared silently");
    }

    @Test
    @DisplayName("Should advance over the worktree parts a server git job created")
    void shouldAdvanceTheWorktreePartsAServerGitJobCreated() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        var worktreeRecord = worktree(root);

        guard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, worktreeParts(root, worktreeRecord),
                GitMetadataDigest.Configuration.NONE);

        assertEquals(new GitMetadataGuard.Unchanged(), guard.verify(root, store),
                "the created worktree is the new baseline");
    }

    @Test
    @DisplayName("Should not advance a worker's write in an existing worktree part")
    void shouldNotAdvanceAWorkersWriteInAWorktreePart() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        var worktreeRecord = worktree(root);
        var parts = worktreeParts(root, worktreeRecord);
        guard.record(root, store);
        Files.writeString(worktreeRecord.link(), "gitdir: " + worktreeRecord.administration() + " \n");

        guard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, parts, GitMetadataDigest.Configuration.NONE);

        assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "a changed existing part is not re-blessed");
    }

    @Test
    @DisplayName("Should not advance another worktree's part")
    void shouldNotAdvanceAnotherWorktreesPart() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        var target = worktree(root);
        guard.record(root, store);
        Files.delete(target.link());

        guard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, new TreeSet<>(), GitMetadataDigest.Configuration.NONE);

        assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "a worktree the job does not name stays a difference");
    }

    @Test
    @DisplayName("Should advance over the configuration parts a push changed")
    void shouldAdvanceTheConfigurationPartsOfAPush() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        var snapshot = GitMetadataDigest.configuration(root);
        Files.writeString(root.resolve(".git/config"), BRANCH_SECTION);

        guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(), snapshot);

        assertEquals(new GitMetadataGuard.Unchanged(), guard.verify(root, store),
                "the branch configuration is the new baseline");
    }

    @Test
    @DisplayName("Should not advance a configuration entry outside the branch sections")
    void shouldNotAdvanceAConfigurationEntryOutsideTheBranchSections() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        var snapshot = GitMetadataDigest.configuration(root);
        Files.writeString(root.resolve(".git/config"),
                BRANCH_SECTION + "[core]\n\tfsmonitor = attacker\n");

        guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(), snapshot);

        var changed = assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "an entry outside the branch sections is not re-blessed");
        assertEquals(Set.of(".git/config"), changed.parts(), "the configuration stays the changed part");
    }

    @ParameterizedTest(name = "the vector {0} stays a difference")
    @ValueSource(strings = {
            "[branch \"main\"] [core]\n\tfsmonitor = /tmp/evil\n",
            "[branch \"main\"]\t[core]\n\tfsmonitor = /tmp/evil\n",
            "# a comment\n[branch \"main\"] [core]\n\tfsmonitor = /tmp/evil\n",
            "[branch \"main\"] [core] fsmonitor = /tmp/evil\n"})
    @DisplayName("Should not advance what a worker wrote behind a same-line section header")
    void shouldNotAdvanceBehindASameLineHeader(String vector) throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        var config = root.resolve(".git/config");
        var snapshot = GitMetadataDigest.configuration(root);
        Files.writeString(config, Files.readString(config) + vector);

        guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(), snapshot);

        var changed = assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "a same-line header never blesses the write");
        assertEquals(Set.of(".git/config"), changed.parts(), "the configuration stays the changed part");
    }

    @Test
    @DisplayName("Should not advance what git reads behind a comment continuation")
    void shouldNotAdvanceWhatGitReadsBehindACommentContinuation() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        var config = root.resolve(".git/config");
        var snapshot = GitMetadataDigest.configuration(root);
        // the vector the landing measured: git ends both comments at their newline and reads core.fsmonitor
        Files.writeString(config, Files.readString(config)
                + "[branch \"m\"]\n\tremote = origin\n\tmerge = refs/heads/m\n"
                + "# x \\\n[core]\n# y \\\n\tfsmonitor = /tmp/evil\n");

        guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(), snapshot);

        var changed = assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "a push's window never blesses the hidden key");
        assertEquals(Set.of(".git/config"), changed.parts(), "the configuration stays the changed part");
    }

    @Test
    @DisplayName("Should not advance an edit of a non-last occurrence of a doubled key")
    void shouldNotAdvanceANonLastOccurrenceOfADoubledKey() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        var config = root.resolve(".git/config");
        Files.writeString(config, Files.readString(config)
                + "[credential]\n\thelper = first\n\thelper = second\n");
        guard.record(root, store);
        var snapshot = GitMetadataDigest.configuration(root);
        Files.writeString(config, "[branch \"m\"]\n\tremote = origin\n\tmerge = refs/heads/m\n"
                + Files.readString(config).replace("helper = first", "helper = attacker"));

        guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(), snapshot);

        var changed = assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "an edit of the first of two equal keys stays a difference");
        assertEquals(Set.of(".git/config"), changed.parts(), "the configuration stays the changed part");
    }

    @Test
    @DisplayName("Should not advance a hidden include a worker wrote in the window")
    void shouldNotAdvanceAHiddenInclude() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        var config = root.resolve(".git/config");
        var snapshot = GitMetadataDigest.configuration(root);
        Files.writeString(config, Files.readString(config)
                + "[branch \"m\"]\n\tremote = origin\n\tmerge = refs/heads/m\n"
                + "# x \\\n[include]\n# y \\\n\tpath = evil.cfg\n");

        guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(), snapshot);

        assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "a hidden include stays a difference");
    }


    @Test
    @DisplayName("Should not advance a push remote or a remote that is not configured")
    void shouldNotAdvanceAPushRemoteOrAnUnconfiguredRemote() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        var config = root.resolve(".git/config");
        var snapshot = GitMetadataDigest.configuration(root);
        Files.writeString(config, Files.readString(config) + "[branch \"main\"]\n\tpushRemote = attacker\n");

        guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(), snapshot);
        var pushRemote = guard.verify(root, store);

        guard.rebaseline(root, store);
        var afterRebaseline = GitMetadataDigest.configuration(root);
        Files.writeString(config, Files.readString(config) + "[branch \"main\"]\n\tremote = attacker\n");
        guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(), afterRebaseline);
        var unconfigured = guard.verify(root, store);

        assertAll("Only the keys a push -u writes advance",
                () -> assertInstanceOf(GitMetadataGuard.Changed.class, pushRemote,
                        "a pushRemote written in the window stays a difference"),
                () -> assertInstanceOf(GitMetadataGuard.Changed.class, unconfigured,
                        "a remote that is not configured stays a difference"));
    }

    @Test
    @DisplayName("Should take a removed worktree out of the baseline without refusing the project")
    void shouldTakeARemovedWorktreeOutOfTheBaseline() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        var worktreeRecord = worktree(root);
        var parts = worktreeParts(root, worktreeRecord);
        guard.record(root, store);
        Files.delete(worktreeRecord.link());
        Files.delete(worktreeRecord.link().getParent());

        guard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, parts, GitMetadataDigest.Configuration.NONE);

        assertEquals(new GitMetadataGuard.Unchanged(), guard.verify(root, store),
                "the removed worktree leaves the baseline");
    }

    @Test
    @DisplayName("Should not advance a linked worktree's configuration entry outside the branch sections")
    void shouldNotAdvanceAWorktreeConfigurationEntry() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        var worktreeRecord = worktree(root);
        var configuration = worktreeRecord.administration().resolve("config.worktree");
        Files.writeString(configuration, "[core]\n\tworktreeConfig = true\n");
        guard.record(root, store);
        var snapshot = GitMetadataDigest.configuration(root);
        Files.writeString(configuration, "[core]\n\tworktreeConfig = true\n\tfsmonitor = attacker\n");

        guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(), snapshot);

        assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "a worktree config entry stays a difference");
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
    @DisplayName("Should withhold the baseline when the tree becomes unreadable before an advance")
    void shouldWithholdWhenTheTreeBecomesUnreadableBeforeAnAdvance() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        Files.delete(root.resolve(".git/config"));
        Files.delete(root.resolve(".git/hooks"));
        Files.delete(root.resolve(".git"));
        Files.createSymbolicLink(root.resolve(".git"), Files.createDirectories(base.resolve(name())));

        guard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, new TreeSet<>(), GitMetadataDigest.Configuration.NONE);

        assertAll("An unreadable tree turns the baseline withheld",
                () -> assertTrue(store.read().orElseThrow().withheld(), "the stored baseline is withheld"),
                () -> assertEquals(new GitMetadataGuard.Changed(new TreeSet<>(Set.of(GitMetadataDigest.UNREADABLE))),
                        guard.verify(root, store), "the project is refused until the operator's act"));
    }

    @Test
    @DisplayName("Should not derive a commondir that is absolute")
    void shouldNotDeriveAnAbsoluteCommondir() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        var worktreeRecord = worktree(root);
        var commondir = worktreeRecord.administration().resolve("commondir");
        Files.writeString(commondir, root.resolve(".git").toAbsolutePath() + "\n");
        var part = root.relativize(commondir).toString();

        guard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, new TreeSet<>(Set.of(part)),
                GitMetadataDigest.Configuration.NONE);

        assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "an absolute commondir is not derived");
    }

    @Test
    @DisplayName("Should not advance a worktree config or a commondir a worker created in the window")
    void shouldNotAdvanceAWorkerCreatedWorktreePart() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        var worktreeRecord = worktree(root);
        var parts = worktreeParts(root, worktreeRecord);
        var configuration = worktreeRecord.administration().resolve("config.worktree");
        Files.writeString(configuration, "[core]\n\tfsmonitor = attacker\n");
        var escaping = Files.createDirectories(root.resolve(".git/worktrees").resolve(name()));
        var escapingLink = Files.createDirectories(base.resolve(name())).resolve(".git");
        Files.writeString(escapingLink, "gitdir: " + escaping + "\n");
        Files.writeString(escaping.resolve("gitdir"), escapingLink + "\n");
        var commondir = escaping.resolve("commondir");
        Files.writeString(commondir, "../../../../attacker\n");
        parts.add(root.relativize(configuration).toString());
        parts.add(root.relativize(commondir).toString());

        guard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, parts, GitMetadataDigest.Configuration.NONE);

        var changed = assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "a worker-created part is not re-blessed");
        assertAll("Only the job's own parts advance",
                () -> assertTrue(changed.parts().contains(root.relativize(configuration).toString()),
                        "the config.worktree stays a difference"),
                () -> assertTrue(changed.parts().contains(root.relativize(commondir).toString()),
                        "the escaping commondir stays a difference"));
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
    @DisplayName("Should log a storage fault by its record when the store cannot be written")
    void shouldLogAStorageFault() throws Exception {
        var root = repository();
        var store = store();
        Files.createDirectories(store.file().getParent());
        Files.writeString(store.lockFile(), "");
        var directory = store.file().getParent();
        Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("r-x------"));
        try {
            new GitMetadataGuard().record(root, store);
        } finally {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        }

        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.GIT_METADATA_STORAGE_FAULT.resolveIdentifierString());
    }

    @Test
    @DisplayName("Should log a storage fault by its record when the store cannot be read")
    void shouldLogAStorageFaultOnARead() throws Exception {
        var root = repository();
        var store = store();
        Files.createDirectories(store.file().getParent());
        Files.writeString(store.file(), "{\"format_version\": 1, \"parts\": {");

        new GitMetadataGuard().verify(root, store);

        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.GIT_METADATA_STORAGE_FAULT.resolveIdentifierString());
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

        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.GIT_METADATA_STORAGE_FAULT.resolveIdentifierString());
    }

    @Test
    @DisplayName("Should not advance when the snapshot is not the stored baseline")
    void shouldNotAdvanceWhenTheSnapshotIsNotTheBaseline() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        var configuration = GitMetadataDigest.configuration(root);
        var wrongParts = new TreeMap<String, String>(configuration.parts());
        wrongParts.put(".git/config", "0".repeat(64));
        var snapshot = new GitMetadataDigest.Configuration(wrongParts, configuration.entries(),
                configuration.advanceable(), false);
        var config = root.resolve(".git/config");
        Files.writeString(config, Files.readString(config)
                + "[branch \"main\"]\n\tremote = origin\n\tmerge = refs/heads/main\n");

        guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(), snapshot);

        assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "a snapshot that is not the baseline advances nothing");
    }

    @Test
    @DisplayName("Should not drop a part a worker deleted from a surviving record")
    void shouldNotDropAPartOfASurvivingRecord() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        var worktreeRecord = worktree(root);
        var configuration = worktreeRecord.administration().resolve("config.worktree");
        Files.writeString(configuration, "[core]\n\tworktreeConfig = true\n");
        guard.record(root, store);
        var part = root.relativize(configuration).toString();
        Files.delete(configuration);

        guard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, new TreeSet<>(Set.of(part)),
                GitMetadataDigest.Configuration.NONE);

        assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "a part of a surviving record stays a difference");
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
