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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.GitMetadataBaselineStore;

/**
 * The advance over a {@code push}'s configuration parts ({@link GitMetadataGuard}, ADR {@code runtime-job/027}): only the
 * entries git lists as keys a {@code push -u} writes are taken, every other row a worker wrote in the window — a hidden
 * key behind a comment continuation, a non-last occurrence of a repeated key, a hidden include, a push remote — stays a
 * difference.
 * <p>
 * Contract literals that stay: the git directory and config names, the section and key spellings of a measured vector,
 * the {@code push -u} keys, and the part name of the configuration. The trees, the names and the values are generated.
 */
@EnableGeneratorController
@DisplayName("Git metadata configuration advance")
class GitMetadataConfigurationAdvanceTest {

    /** The remote the repository is configured with, so a branch's {@code remote} key names a configured remote. */
    private static final String REMOTE_SECTION = "[remote \"origin\"]\n\turl = https://example.invalid/repo\n";

    /** The configuration a push writes: a core section and the branch-tracking section it advances. */
    private static final String BRANCH_SECTION =
            "[core]\n\trepositoryformatversion = 0\n" + REMOTE_SECTION
                    + "[branch \"main\"]\n\tremote = origin\n\tmerge = refs/heads/main\n";

    @TempDir
    Path base;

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
    @DisplayName("Should not advance a reordering of the rows a push does not write")
    void shouldNotAdvanceAReorderingOfTheRowsAPushDoesNotWrite() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        var config = root.resolve(".git/config");
        Files.writeString(config, """
                [include]
                \tpath = extra.cfg
                [core]
                \tsshCommand = /usr/bin/ssh
                [branch "main"]
                \tmerge = refs/heads/old
                """);
        guard.record(root, store);
        var snapshot = GitMetadataDigest.configuration(root);
        // the push rewrites only a branch entry; the worker moves [core] above [include], which changes what git applies
        Files.writeString(config, """
                [core]
                \tsshCommand = /usr/bin/ssh
                [include]
                \tpath = extra.cfg
                [branch "main"]
                \tmerge = refs/heads/new
                """);

        guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(), snapshot);

        assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "a reordering of other rows is not a push's write");
    }

    @Test
    @DisplayName("Should not advance a bare boolean changed to an empty value")
    void shouldNotAdvanceABareBooleanTurnedIntoAnEmptyValue() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        var config = root.resolve(".git/config");
        Files.writeString(config, "[http]\n\tsslVerify\n[branch \"main\"]\n\tmerge = refs/heads/old\n");
        guard.record(root, store);
        var snapshot = GitMetadataDigest.configuration(root);
        Files.writeString(config, "[http]\n\tsslVerify =\n[branch \"main\"]\n\tmerge = refs/heads/new\n");

        guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(), snapshot);

        assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "a bare boolean is not the empty value git reads");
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
