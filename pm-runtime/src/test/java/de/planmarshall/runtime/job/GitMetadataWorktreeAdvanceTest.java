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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.GitMetadataBaselineStore;

/**
 * The worktree advance over what git itself writes (ADR {@code runtime-job/027}): a real {@code git worktree move} and
 * a real {@code git worktree repair} rewrite the existing record's {@code gitdir}, which both sides of the comparison
 * hold with a new digest. The advance takes it only when the bytes prove the derivation, and a part whose directory
 * still exists is never dropped as removed.
 * <p>
 * Contract literals that stay: the directory, link and record names git writes, the executed git operations, and the
 * part suffix of {@code unreadable}. The trees and the random names are generated.
 */
@EnableGeneratorController
@DisplayName("Git metadata worktree advance")
class GitMetadataWorktreeAdvanceTest {

    @TempDir
    Path base;

    @Test
    @DisplayName("Should advance a real worktree move over the rewritten record")
    void shouldAdvanceARealWorktreeMove() throws Exception {
        var root = gitRepository();
        var store = store();
        var guard = new GitMetadataGuard();
        var source = base.resolve("wt-move-source");
        git(root, "worktree", "add", source.toString(), "-b", "move-source");
        guard.record(root, store);
        var target = base.resolve("wt-move-target");

        git(root, "worktree", "move", source.toString(), target.toString());
        guard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, movedParts(root, source, target),
                GitMetadataDigest.Configuration.NONE);

        assertEquals(new GitMetadataGuard.Unchanged(), guard.verify(root, store),
                "a real move's rewritten record is the new baseline");
    }

    @Test
    @DisplayName("Should advance a real worktree repair over the rewritten record")
    void shouldAdvanceARealWorktreeRepair() throws Exception {
        var root = gitRepository();
        var store = store();
        var guard = new GitMetadataGuard();
        var before = base.resolve("wt-repair-before");
        git(root, "worktree", "add", before.toString(), "-b", "repair-branch");
        guard.record(root, store);
        var after = base.resolve("wt-repair-after");
        Files.move(before, after);

        git(root, "worktree", "repair", after.toString());
        var targetParts = GitMetadataDigest.worktreePartNames(root, after.resolve(".git").toString());
        var parts = new TreeSet<>(targetParts);
        parts.add(partName(root, before.resolve(".git")));
        guard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, parts, GitMetadataDigest.Configuration.NONE);

        assertEquals(new GitMetadataGuard.Unchanged(), guard.verify(root, store),
                "the record a repair rewrote is the new baseline");
    }

    @Test
    @DisplayName("Should not advance a rewritten record whose target names no link back")
    void shouldNotAdvanceARecordThatNamesNoLinkBack() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        var worktree = worktree(root);
        var parts = worktreeParts(root, worktree);
        guard.record(root, store);
        Files.writeString(worktree.administration().resolve("gitdir"),
                base.resolve("absent").resolve(".git") + "\n");

        guard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, parts,
                GitMetadataDigest.Configuration.NONE);

        assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "a record whose link names it not back stays a difference");
    }

    @Test
    @DisplayName("Should not increase the baseline over a part a worker made unreadable")
    void shouldNotAdvanceAPartTheJobCannotHaveRewritten() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        var worktree = worktree(root);
        var parts = worktreeParts(root, worktree);
        guard.record(root, store);
        Files.writeString(worktree.administration().resolve("config.worktree"),
                "[core]\n\tfsmonitor = attacker\n");

        guard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, parts, GitMetadataDigest.Configuration.NONE);

        assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "a worker's worktree config stays a difference");
    }

    @Test
    @DisplayName("Should not drop a link a worker deleted from a surviving worktree")
    void shouldNotDropALinkOfASurvivingWorktree() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        var worktree = worktree(root);
        var parts = worktreeParts(root, worktree);
        guard.record(root, store);
        Files.delete(worktree.link());

        guard.advance(root, store, GitMetadataGuard.Advance.WORKTREE, parts, GitMetadataDigest.Configuration.NONE);

        assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "a link deleted from a surviving worktree is a difference");
    }

    /** @return the parts a moved worktree names: the source's link, the target's link and the target's record */
    private static SortedSet<String> movedParts(Path root, Path source, Path target) {
        var parts = new TreeSet<String>();
        parts.add(partName(root, source.resolve(".git")));
        var targetLink = partName(root, target.resolve(".git"));
        parts.add(targetLink);
        parts.addAll(GitMetadataDigest.worktreePartNames(root, targetLink));
        return parts;
    }

    /** @return the part names of a worktree: its link file and its administration files, as the digest names them */
    private static SortedSet<String> worktreeParts(Path root, WorktreeRecord worktreeRecord) {
        var normalized = root.toAbsolutePath().normalize();
        var parts = new TreeSet<String>();
        parts.add(partName(normalized, worktreeRecord.link()));
        for (var file : List.of("gitdir", "commondir", "config.worktree")) {
            parts.add(partName(normalized, worktreeRecord.administration().resolve(file)));
        }
        return parts;
    }

    private static String partName(Path root, Path path) {
        var absolute = path.toAbsolutePath().normalize();
        return absolute.startsWith(root) ? root.relativize(absolute).toString() : absolute.toString();
    }

    /**
     * @return a git repository whose {@code .git} the digest reads, as git leaves it
     */
    private Path gitRepository() throws Exception {
        var root = Files.createDirectories(base.resolve(name()));
        git(root, "init", "-b", "main");
        git(root, "config", "user.email", "lane@example.invalid");
        git(root, "config", "user.name", "Lane");
        Files.writeString(root.resolve("README.md"), name());
        git(root, "add", "README.md");
        git(root, "commit", "-m", "init");
        return root;
    }

    private static void git(Path directory, String... arguments) throws Exception {
        var command = new ArrayList<String>();
        command.add("git");
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).directory(directory.toFile())
                .redirectErrorStream(true).start();
        process.getInputStream().readAllBytes();
        assertEquals(0, process.waitFor(), "the scratch git command succeeds");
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
        Files.writeString(git.resolve("config"), "[core]\n\trepositoryformatversion = 0\n");
        Files.createDirectories(git.resolve("hooks"));
        return root;
    }

    private static String name() {
        return Generators.letterStrings(4, 12).next();
    }
}
