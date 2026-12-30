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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * The digest of a project's git metadata (PM-WATCH-JOB-48): config bytes with the files it includes, the hooks with
 * their mode, and the link and administration files of every linked worktree; {@code HEAD}, the index, refs and tracked
 * source stay out. An unreadable input, an include cycle and a bound exceeded are the fail-closed part
 * {@code unreadable}.
 * <p>
 * Contract literals that stay: the directory and pointer names git writes, the include section and key, the
 * {@code unreadable} part name, and the paths a job changes legitimately. The trees and file contents are generated.
 */
@EnableGeneratorController
@DisplayName("Git metadata digest")
class GitMetadataDigestTest {

    @TempDir
    Path base;

    @Test
    @DisplayName("Should digest an unchanged tree equally")
    void shouldDigestUnchangedTreeEqually() throws Exception {
        var root = repository();

        var first = GitMetadataDigest.of(root);
        var second = GitMetadataDigest.of(root);

        assertAll("Unchanged tree",
                () -> assertFalse(first.isEmpty(), "the digest covers the metadata"),
                () -> assertEquals(first, second, "two reads of an unchanged tree agree"),
                () -> assertTrue(GitMetadataDigest.differences(first, second).isEmpty(),
                        "an unchanged tree has no difference"));
    }

    @Test
    @DisplayName("Should differ when a config key changes")
    void shouldDifferOnConfigKey() throws Exception {
        var root = repository();
        var before = GitMetadataDigest.of(root);
        Files.writeString(root.resolve(".git/config"), "[core]\n\tfsmonitor = attacker\n");

        var changed = GitMetadataDigest.differences(before, GitMetadataDigest.of(root));

        assertEquals(Set.of(".git/config"), changed, "the changed config is named");
    }

    @Test
    @DisplayName("Should differ when an included file changes")
    void shouldDifferOnIncludedFile() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"), "[include]\n\tpath = extra.cfg\n");
        Files.writeString(root.resolve(".git/extra.cfg"), "[core]\n\thooksPath = " + name() + "\n");
        var before = GitMetadataDigest.of(root);
        Files.writeString(root.resolve(".git/extra.cfg"), "[core]\n\thooksPath = " + name() + "\n");

        var changed = GitMetadataDigest.differences(before, GitMetadataDigest.of(root));

        assertEquals(Set.of(".git/extra.cfg"), changed, "the included file is digested and named");
    }

    @Test
    @DisplayName("Should follow an includeIf path without evaluating its condition")
    void shouldFollowIncludeIfWithoutEvaluatingItsCondition() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"),
                "[includeIf \"gitdir:/elsewhere/\"]\n\tpath = conditional.cfg\n");
        Files.writeString(root.resolve(".git/conditional.cfg"), "[core]\n\thooksPath = " + name() + "\n");
        var before = GitMetadataDigest.of(root);
        Files.writeString(root.resolve(".git/conditional.cfg"), "[core]\n\thooksPath = " + name() + "\n");

        var changed = GitMetadataDigest.differences(before, GitMetadataDigest.of(root));

        assertEquals(Set.of(".git/conditional.cfg"), changed,
                "the conditional target is digested without its condition");
    }

    @Test
    @DisplayName("Should differ when a hook file is added or its mode changes")
    void shouldDifferOnHooks() throws Exception {
        var root = repository();
        var hook = root.resolve(".git/hooks/pre-commit");
        Files.writeString(hook, "#!/bin/sh\nexit 0\n");
        Files.setPosixFilePermissions(hook, PosixFilePermissions.fromString("rwx------"));
        var before = GitMetadataDigest.of(root);
        Files.setPosixFilePermissions(hook, PosixFilePermissions.fromString("rw-------"));

        var modeChanged = GitMetadataDigest.differences(before, GitMetadataDigest.of(root));
        var added = root.resolve(".git/hooks/post-checkout");
        Files.writeString(added, "#!/bin/sh\nexit 0\n");
        var afterAdd = GitMetadataDigest.differences(before, GitMetadataDigest.of(root));

        assertAll("Hooks",
                () -> assertEquals(Set.of(".git/hooks/pre-commit"), modeChanged,
                        "a changed mode is named"),
                () -> assertTrue(afterAdd.contains(".git/hooks/post-checkout"), "an added hook is named"));
    }

    @Test
    @DisplayName("Should differ when a link file or a gitdir record is rewritten")
    void shouldDifferOnWorktreeFiles() throws Exception {
        var root = repository();
        var worktree = root.resolve("wt");
        var admin = linkedWorktree(root, worktree);
        var before = GitMetadataDigest.of(root);
        Files.writeString(worktree.resolve(".git"), "gitdir: " + admin + "   \n");

        var linkChanged = GitMetadataDigest.differences(before, GitMetadataDigest.of(root));
        var beforeRecord = GitMetadataDigest.of(root);
        Files.writeString(admin.resolve("gitdir"), worktree.resolve(".git") + "  \n");

        var recordChanged = GitMetadataDigest.differences(beforeRecord, GitMetadataDigest.of(root));

        assertAll("Worktree files",
                () -> assertEquals(Set.of("wt/.git"), linkChanged, "the link file is digested"),
                () -> assertTrue(recordChanged.stream().anyMatch(part -> part.endsWith("gitdir")),
                        "the administration record is digested"));
    }

    @Test
    @DisplayName("Should not differ when HEAD, the index, a ref or tracked source changes")
    void shouldIgnoreLegitimateChanges() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/HEAD"), "ref: refs/heads/" + name() + "\n");
        Files.write(root.resolve(".git/index"), new byte[]{1, 2, 3});
        Files.createDirectories(root.resolve(".git/refs/heads"));
        Files.writeString(root.resolve(".git/refs/heads/main"), name() + "\n");
        Files.writeString(root.resolve("README.md"), name());
        var before = GitMetadataDigest.of(root);
        Files.writeString(root.resolve(".git/HEAD"), "ref: refs/heads/" + name() + "\n");
        Files.write(root.resolve(".git/index"), new byte[]{4, 5, 6});
        Files.writeString(root.resolve(".git/refs/heads/main"), name() + "\n");
        Files.writeString(root.resolve("README.md"), name());

        var changed = GitMetadataDigest.differences(before, GitMetadataDigest.of(root));

        assertEquals(Set.of(), changed, "the legitimate changes stay outside the digest");
    }

    @Test
    @DisplayName("Should tolerate a worktree record whose target was removed")
    void shouldTolerateAStaleWorktreeRecord() throws Exception {
        var root = repository();
        var admin = Files.createDirectories(root.resolve(".git/worktrees/lost"));
        Files.writeString(admin.resolve("gitdir"), root.resolve("missing/.git") + "\n");

        var parts = GitMetadataDigest.of(root);

        assertAll("A stale record is a recorded, tolerated state",
                () -> assertFalse(parts.containsKey(GitMetadataDigest.UNREADABLE),
                        "a removed target is not the fail-closed part"),
                () -> assertFalse(parts.containsKey("missing/.git"),
                        "the removed worktree contributes no part"));
    }

    @Test
    @DisplayName("Should digest the administration files of a stale worktree record")
    void shouldDigestAStaleRecordsAdministrationFiles() throws Exception {
        var root = repository();
        var admin = Files.createDirectories(root.resolve(".git/worktrees/lost"));
        Files.writeString(admin.resolve("gitdir"), root.resolve("missing/.git") + "\n");
        Files.writeString(admin.resolve("commondir"), "../..\n");
        Files.writeString(admin.resolve("config.worktree"), "[core]\n\tfsmonitor = " + name() + "\n");

        var parts = GitMetadataDigest.of(root);

        assertAll("A stale record's administration files are digested",
                () -> assertTrue(parts.containsKey(".git/worktrees/lost/commondir"),
                        "the commondir is digested while the record is stale"),
                () -> assertTrue(parts.containsKey(".git/worktrees/lost/config.worktree"),
                        "the config.worktree is digested while the record is stale"),
                () -> assertFalse(parts.containsKey(GitMetadataDigest.UNREADABLE),
                        "a removed target is still the tolerated state"));
    }

    @Test
    @DisplayName("Should answer unreadable for a worktree record that does not name its administration back")
    void shouldFailClosedOnARecordThatNamesNothingBack() throws Exception {
        var root = repository();
        var admin = Files.createDirectories(root.resolve(".git/worktrees/lost"));
        var other = Files.createDirectories(root.resolve("elsewhere"));
        var link = other.resolve(".git");
        Files.writeString(link, "gitdir: " + root.resolve(".git/worktrees/other") + "\n");
        Files.writeString(admin.resolve("gitdir"), link + "\n");

        var parts = GitMetadataDigest.of(root);

        assertTrue(parts.containsKey(GitMetadataDigest.UNREADABLE),
                "a record that cannot be read is the fail-closed part");
    }

    @Test
    @DisplayName("Should follow an include hidden behind a comment continuation")
    void shouldFollowAnIncludeBehindACommentContinuation() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"),
                "[core]\n\trepositoryformatversion = 0\n# x \\\n[include]\n# y \\\n\tpath = extra.cfg\n");
        Files.writeString(root.resolve(".git/extra.cfg"), "[core]\n\tfsmonitor = " + name() + "\n");
        var before = GitMetadataDigest.of(root);
        Files.writeString(root.resolve(".git/extra.cfg"), "[core]\n\tfsmonitor = attacker\n");

        var changed = GitMetadataDigest.differences(before, GitMetadataDigest.of(root));

        assertEquals(Set.of(".git/extra.cfg"), changed, "the hidden include's target is digested");
    }

    @Test
    @DisplayName("Should compare a hook or include target whose name ends in the retired stable suffix")
    void shouldCompareAPartNamedLikeTheStableSuffix() throws Exception {
        var root = repository();
        var hook = root.resolve(".git/hooks/pre-commit#stable");
        Files.writeString(hook, "#!/bin/sh\nexit 0\n");
        Files.setPosixFilePermissions(hook, PosixFilePermissions.fromString("rwx------"));
        var include = root.resolve(".git/extra#stable");
        Files.writeString(root.resolve(".git/config"),
                "[core]\n\trepositoryformatversion = 0\n[include]\n\tpath = \"extra#stable\"\n");
        Files.writeString(include, "[core]\n\tfsmonitor = " + name() + "\n");
        var before = GitMetadataDigest.of(root);
        Files.writeString(hook, "#!/bin/sh\nexit 1\n");
        Files.writeString(include, "[core]\n\tfsmonitor = attacker\n");

        var changed = GitMetadataDigest.differences(before, GitMetadataDigest.of(root));

        assertAll("A part whose name ends in the retired suffix is compared",
                () -> assertTrue(changed.contains(".git/hooks/pre-commit#stable"), "the hook is compared"),
                () -> assertTrue(changed.contains(".git/extra#stable"), "the include target is compared"));
    }

    @Test
    @DisplayName("Should answer unreadable for an include cycle")
    void shouldAnswerUnreadableForCycle() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"), "[include]\n\tpath = a.cfg\n");
        Files.writeString(root.resolve(".git/a.cfg"), "[include]\n\tpath = b.cfg\n");
        Files.writeString(root.resolve(".git/b.cfg"), "[include]\n\tpath = a.cfg\n");

        var parts = GitMetadataDigest.of(root);

        assertTrue(parts.containsKey(GitMetadataDigest.UNREADABLE), "a cycle is the fail-closed part");
    }

    @Test
    @DisplayName("Should answer unreadable for an include that cannot be read")
    void shouldAnswerUnreadableForUnreadableInclude() throws Exception {
        var root = repository();
        Files.createDirectories(root.resolve(".git/not-a-file"));
        Files.writeString(root.resolve(".git/config"), "[include]\n\tpath = not-a-file\n");

        var parts = GitMetadataDigest.of(root);

        assertTrue(parts.containsKey(GitMetadataDigest.UNREADABLE), "an unreadable include is fail closed");
    }

    @Test
    @DisplayName("Should answer unreadable when the include depth is exceeded")
    void shouldAnswerUnreadableBeyondTheBound() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"), "[include]\n\tpath = include-0.cfg\n");
        for (var depth = 0; depth <= GitMetadataDigest.MAX_INCLUDE_DEPTH; depth++) {
            Files.writeString(root.resolve(".git/include-" + depth + ".cfg"),
                    "[include]\n\tpath = include-" + (depth + 1) + ".cfg\n");
        }

        var parts = GitMetadataDigest.of(root);

        assertTrue(parts.containsKey(GitMetadataDigest.UNREADABLE), "the bound is fail closed");
    }

    @Test
    @DisplayName("Should differ when the worktree config of the plan's own worktree changes")
    void shouldDifferOnConfigWorktree() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config.worktree"), "[core]\n\tfsmonitor = " + name() + "\n");
        var before = GitMetadataDigest.of(root);
        Files.writeString(root.resolve(".git/config.worktree"), "[core]\n\tfsmonitor = attacker\n");

        var changed = GitMetadataDigest.differences(before, GitMetadataDigest.of(root));

        assertEquals(Set.of(".git/config.worktree"), changed, "the worktree config is digested");
    }

    @Test
    @DisplayName("Should answer unreadable for a refused metadata tree")
    void shouldAnswerUnreadableForRefusedTree() throws Exception {
        var root = Files.createDirectories(base.resolve(name()));
        Files.createSymbolicLink(root.resolve(".git"), Files.createDirectories(base.resolve(name())));

        var parts = GitMetadataDigest.of(root);

        assertTrue(parts.containsKey(GitMetadataDigest.UNREADABLE), "a refused tree is fail closed");
    }

    @Test
    @DisplayName("Should read a quoted include path with a trailing comment")
    void shouldReadQuotedIncludeWithComment() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"), "[include]\n\tpath = \"extra.cfg\" ; a comment\n");
        Files.writeString(root.resolve(".git/extra.cfg"), "[core]\n\tfsmonitor = " + name() + "\n");
        var before = GitMetadataDigest.of(root);
        Files.writeString(root.resolve(".git/extra.cfg"), "[core]\n\tfsmonitor = attacker\n");

        var changed = GitMetadataDigest.differences(before, GitMetadataDigest.of(root));

        assertEquals(Set.of(".git/extra.cfg"), changed, "a quoted path with a comment is digested");
    }

    @Test
    @DisplayName("Should keep a hash inside a quoted include path and an apostrophe in a path")
    void shouldKeepQuotedHashAndApostrophe() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"),
                "[include]\n\tpath = \"extra #1.cfg\"\n\tpath = o'brien.cfg\n");
        Files.writeString(root.resolve(".git/extra #1.cfg"), "[core]\n\thooksPath = " + name() + "\n");
        Files.writeString(root.resolve(".git/o'brien.cfg"), "[core]\n\tfsmonitor = " + name() + "\n");
        var before = GitMetadataDigest.of(root);
        Files.writeString(root.resolve(".git/extra #1.cfg"), "[core]\n\thooksPath = attacker\n");
        Files.writeString(root.resolve(".git/o'brien.cfg"), "[core]\n\tfsmonitor = attacker\n");

        var changed = GitMetadataDigest.differences(before, GitMetadataDigest.of(root));

        assertEquals(Set.of(".git/extra #1.cfg", ".git/o'brien.cfg"), changed,
                "a quoted hash and an apostrophe stay in the path");
    }

    @Test
    @DisplayName("Should read an escaped quote in a quoted include path")
    void shouldReadEscapedQuote() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"), "[include]\n\tpath = \"a\\\"b.cfg\"\n");
        Files.writeString(root.resolve(".git/a\"b.cfg"), "[core]\n\tfsmonitor = " + name() + "\n");
        var before = GitMetadataDigest.of(root);
        Files.writeString(root.resolve(".git/a\"b.cfg"), "[core]\n\tfsmonitor = attacker\n");

        var changed = GitMetadataDigest.differences(before, GitMetadataDigest.of(root));

        assertEquals(Set.of(".git/a\"b.cfg"), changed, "an escaped quote stays in the path");
    }

    @Test
    @DisplayName("Should fail closed on a symbolic link inside the hook directory")
    void shouldFailClosedOnASymlinkedHook() throws Exception {
        var root = repository();
        Files.createSymbolicLink(root.resolve(".git/hooks/pre-commit"), root.resolve("README.md"));

        var parts = GitMetadataDigest.of(root);

        assertTrue(parts.containsKey(GitMetadataDigest.UNREADABLE), "a symlinked hook is fail closed");
    }

    @Test
    @DisplayName("Should fail closed on a symbolic link as the hook directory")
    void shouldFailClosedOnASymlinkedHookDirectory() throws Exception {
        var root = repository();
        Files.delete(root.resolve(".git/hooks"));
        Files.createSymbolicLink(root.resolve(".git/hooks"), root.resolve(".git"));

        var parts = GitMetadataDigest.of(root);

        assertTrue(parts.containsKey(GitMetadataDigest.UNREADABLE), "a symlinked hook directory is fail closed");
    }

    @Test
    @DisplayName("Should read a section header that carries its key on the same line")
    void shouldReadSameLineInclude() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"), "[include] path = extra.cfg\n");
        Files.writeString(root.resolve(".git/extra.cfg"), "[core]\n\tfsmonitor = " + name() + "\n");
        var before = GitMetadataDigest.of(root);
        Files.writeString(root.resolve(".git/extra.cfg"), "[core]\n\tfsmonitor = attacker\n");

        var changed = GitMetadataDigest.differences(before, GitMetadataDigest.of(root));

        assertEquals(Set.of(".git/extra.cfg"), changed, "an include on the header line is digested");
    }

    @Test
    @DisplayName("Should not treat two sibling includes of one file as a cycle")
    void shouldNotTreatSiblingIncludesAsACycle() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"),
                "[include]\n\tpath = shared.cfg\n[include]\n\tpath = shared.cfg\n");
        Files.writeString(root.resolve(".git/shared.cfg"), "[core]\n\tfsmonitor = " + name() + "\n");

        var parts = GitMetadataDigest.of(root);

        assertAll("Two sibling includes of one file",
                () -> assertFalse(parts.containsKey(GitMetadataDigest.UNREADABLE),
                        "a repeated include is not a cycle"),
                () -> assertTrue(parts.containsKey(".git/shared.cfg"), "the shared file is digested"));
    }

    @Test
    @DisplayName("Should digest the includes of the worktree config")
    void shouldDigestWorktreeConfigIncludes() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config.worktree"), "[include]\n\tpath = extra.cfg\n");
        Files.writeString(root.resolve(".git/extra.cfg"), "[core]\n\tfsmonitor = " + name() + "\n");
        var before = GitMetadataDigest.of(root);
        Files.writeString(root.resolve(".git/extra.cfg"), "[core]\n\tfsmonitor = attacker\n");

        var changed = GitMetadataDigest.differences(before, GitMetadataDigest.of(root));

        assertEquals(Set.of(".git/extra.cfg"), changed, "the worktree config's includes are digested");
    }

    @Test
    @DisplayName("Should fail closed when the include traversal exceeds its budget")
    void shouldFailClosedBeyondTheTraversalBudget() throws Exception {
        var root = repository();
        var config = new StringBuilder();
        for (var index = 0; index < 1100; index++) {
            var name = "fan-" + index + ".cfg";
            Files.writeString(root.resolve(".git").resolve(name), "[core]\n\tfsmonitor = " + name() + "\n");
            config.append("[include]\n\tpath = ").append(name).append('\n');
        }
        Files.writeString(root.resolve(".git/config"), config.toString());

        var parts = GitMetadataDigest.of(root);

        assertTrue(parts.containsKey(GitMetadataDigest.UNREADABLE), "a fan-out beyond the budget is fail closed");
    }

    @Test
    @DisplayName("Should join a continued include line before scanning it")
    void shouldJoinAContinuedIncludeLine() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"), "[include]\n\tpath = extra\\\n.cfg\n");
        Files.writeString(root.resolve(".git/extra.cfg"), "[core]\n\tfsmonitor = " + name() + "\n");
        var before = GitMetadataDigest.of(root);
        Files.writeString(root.resolve(".git/extra.cfg"), "[core]\n\tfsmonitor = attacker\n");

        var changed = GitMetadataDigest.differences(before, GitMetadataDigest.of(root));

        assertEquals(Set.of(".git/extra.cfg"), changed, "the continued include target is digested");
    }

    @Test
    @DisplayName("Should fail closed on an invalid include path")
    void shouldFailClosedOnAnInvalidIncludePath() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"), "[include]\n\tpath = a\u0000b.cfg\n");

        var parts = GitMetadataDigest.of(root);

        assertTrue(parts.containsKey(GitMetadataDigest.UNREADABLE), "an invalid include path is fail closed");
    }

    @Test
    @DisplayName("Should refuse a configuration with more rows than its bound")
    void shouldRefuseAConfigurationOverItsRowBound() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"), configurationRows(GitMetadataDigest.MAX_ENTRIES + 1));
        var over = GitMetadataDigest.configuration(root);
        Files.writeString(root.resolve(".git/config"), configurationRows(GitMetadataDigest.MAX_ENTRIES));
        var under = GitMetadataDigest.configuration(root);

        assertAll("The row bound is the configuration's own",
                () -> assertTrue(over.unreadable(), "the over-row configuration is unreadable"),
                () -> assertFalse(over.entries().containsKey(".git/config#order"),
                        "no entry set is taken from the refused text"),
                () -> assertFalse(under.unreadable(), "a text at the bound is readable"),
                () -> assertTrue(under.entries().containsKey(".git/config#core.key0#1"),
                        "the text at the bound contributes its rows"));
    }

    @Test
    @DisplayName("Should name no remote from an included file over its row bound")
    void shouldNameNoRemoteFromAnOverRowIncludedFile() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"),
                "[include]\n\tpath = big.cfg\n[branch \"main\"]\n\tremote = origin\n");
        Files.writeString(root.resolve(".git/big.cfg"),
                includedConfigurationRows(GitMetadataDigest.MAX_ENTRIES + 1));
        var over = GitMetadataDigest.configuration(root).advanceable();
        Files.writeString(root.resolve(".git/big.cfg"),
                includedConfigurationRows(GitMetadataDigest.MAX_ENTRIES));
        var under = GitMetadataDigest.configuration(root).advanceable();

        assertAll("The include scan's row bound",
                () -> assertFalse(over.contains(".git/config#branch.main.remote#1"),
                        "an over-row include names no remote"),
                () -> assertTrue(under.contains(".git/config#branch.main.remote#1"),
                        "an include at the bound names its remote"));
    }

    @Test
    @DisplayName("Should read past the half written record of a tree that is being created anew, and of no other")
    void shouldReadPastRecordOfRenewedTree() throws Exception {
        var root = repository();
        var before = GitMetadataDigest.of(root);
        Files.createDirectories(root.resolve(".git/worktrees/plan"));
        var unnoted = GitMetadataDigest.of(root);
        var notes = Files.createDirectories(root.resolve(".marshall/local/renewals"));
        Files.createFile(notes.resolve("plan"));
        var noted = GitMetadataDigest.of(root);
        Files.createDirectories(root.resolve(".git/worktrees/other"));

        var other = GitMetadataDigest.of(root);

        assertAll("A half written record",
                () -> assertTrue(unnoted.containsKey(GitMetadataDigest.UNREADABLE), "without a note it is a failure"),
                () -> assertEquals(before, noted, "with the note of a renewal it is none"),
                () -> assertTrue(other.containsKey(GitMetadataDigest.UNREADABLE), "that of another tree still is"));
    }

    /** @return a configuration text with the given number of key lines, in one section */
    private static String configurationRows(int rows) {
        var text = new StringBuilder("[core]\n");
        for (var row = 0; row < rows; row++) {
            text.append("\tkey").append(row).append(" = value\n");
        }
        return text.toString();
    }

    /** @return an included configuration text that declares a remote in its first key line and holds the given rows */
    private static String includedConfigurationRows(int rows) {
        var text = new StringBuilder("[remote \"origin\"]\n\turl = https://example.invalid/repo\n");
        for (var row = 1; row < rows; row++) {
            text.append("\tkey").append(row).append(" = value\n");
        }
        return text.toString();
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    @DisplayName("Should not block on a FIFO at a link path")
    void shouldNotBlockOnAFifoAtALinkPath() throws Exception {
        var root = repository();
        var worktree = Files.createDirectories(root.resolve("wt"));
        var link = worktree.resolve(".git");
        assertEquals(0, new ProcessBuilder("mkfifo", link.toString()).start().waitFor(),
                "the FIFO at the link path is created");
        var executor = Executors.newSingleThreadExecutor();
        try {
            var names = executor.submit(() -> GitMetadataDigest.worktreePartNames(root, "wt/.git"));
            assertTrue(names.get(5, TimeUnit.SECONDS).isEmpty(),
                    "a FIFO link file names no metadata part");
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("Should refuse a link file over the pointer bound")
    void shouldRefuseALinkFileOverThePointerBound() throws Exception {
        var root = repository();
        var administration = Files.createDirectories(root.resolve(".git/worktrees").resolve(name()));
        var worktree = Files.createDirectories(root.resolve("wt"));
        var link = worktree.resolve(".git");
        Files.writeString(link, "gitdir: " + administration + " ".repeat(9000));
        Files.writeString(administration.resolve("gitdir"), link + "\n");

        var names = GitMetadataDigest.worktreePartNames(root, "wt/.git");
        var parts = GitMetadataDigest.of(root);

        assertAll("A link file over the pointer bound",
                () -> assertTrue(names.isEmpty(), "an over-bound link file names no part"),
                () -> assertTrue(parts.containsKey(GitMetadataDigest.UNREADABLE),
                        "an over-bound link file is a difference"));
    }

    @Test
    @DisplayName("Should not name a link from a record whose gitdir is over the pointer bound")
    void shouldNotNameALinkFromAnOverBoundRecord() throws Exception {
        var root = repository();
        var administration = Files.createDirectories(root.resolve(".git/worktrees").resolve(name()));
        var link = Files.createDirectories(base.resolve(name())).resolve(".git");
        Files.writeString(link, "gitdir: " + administration + "\n");
        Files.writeString(administration.resolve("gitdir"), link + " ".repeat(9000));

        var names = GitMetadataDigest.worktreePartNames(root);

        assertFalse(names.contains(link.toString()), "an over-bound record names no link");
    }

    @Test
    @DisplayName("Should digest nothing for a project without git")
    void shouldDigestNothingWithoutGit() throws Exception {
        var root = Files.createDirectories(base.resolve(name()));

        var parts = GitMetadataDigest.of(root);

        assertTrue(parts.isEmpty(), "a project without git has no metadata");
    }

    @Test
    @DisplayName("Should fail closed when the only pointer file names no directory")
    void shouldFailClosedOnASkippedPointerFile() throws Exception {
        var root = Files.createDirectories(base.resolve(name()));
        Files.writeString(root.resolve(".git"), "gitdir: " + base.resolve("absent-administration") + "\n");

        var parts = GitMetadataDigest.of(root);

        assertTrue(parts.containsKey(GitMetadataDigest.UNREADABLE),
                "a skipped pointer file fails closed, not empty");
    }

    private Path repository() throws IOException {
        var root = Files.createDirectories(base.resolve(name()));
        var git = Files.createDirectories(root.resolve(".git"));
        Files.writeString(git.resolve("config"), "[core]\n\trepositoryformatversion = 0\n");
        Files.createDirectories(git.resolve("hooks"));
        Files.writeString(root.resolve("README.md"), name());
        return root;
    }

    private Path linkedWorktree(Path root, Path worktree) throws IOException {
        var admin = Files.createDirectories(root.resolve(".git/worktrees").resolve(name()));
        Files.writeString(admin.resolve("commondir"), "../..\n");
        Files.writeString(admin.resolve("config.worktree"), name());
        Files.createDirectories(worktree);
        Files.writeString(worktree.resolve(".git"), "gitdir: " + admin + "\n");
        Files.writeString(admin.resolve("gitdir"), worktree.resolve(".git") + "\n");
        return admin;
    }

    private static String name() {
        return Generators.letterStrings(4, 12).next();
    }
}
