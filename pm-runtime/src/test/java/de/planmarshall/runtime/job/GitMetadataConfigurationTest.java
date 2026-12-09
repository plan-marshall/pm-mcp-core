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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The configuration of a project as one read ({@link GitMetadataDigest#configuration}, ADR {@code runtime-job/027}): the
 * entry names as git lists them, every occurrence of a repeated key by its position, and the entries a {@code push -u}
 * may write. A text git cannot list is refused, never read as an empty configuration.
 * <p>
 * Contract literals that stay: the git directory and config names, the section and key spellings of a configuration,
 * the {@code push -u} keys and the bound of a configuration file. The trees, the names and the values are generated.
 */
@EnableGeneratorController
@DisplayName("Git metadata configuration")
class GitMetadataConfigurationTest {

    @TempDir
    Path base;

    @Test
    @DisplayName("Should read a configuration entry as git lists it and a same-line header as git reads it")
    void shouldReadConfigurationEntriesByName() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"),
                "[core]\n\trepositoryformatversion = 0\n[branch \"main\"]\n\tremote = origin\n");

        var entries = GitMetadataDigest.configuration(root).entries();
        Files.writeString(root.resolve(".git/config"),
                "[core]\n\trepositoryformatversion = 0\n[branch \"main\"] [core]\n\tfsmonitor = attacker\n");
        var sameLine = GitMetadataDigest.configuration(root).entries();

        assertAll("The entries are named by section and key",
                () -> assertTrue(entries.containsKey(".git/config#branch.main.remote#1"),
                        "a branch key is named by its section and key"),
                () -> assertTrue(entries.containsKey(".git/config#core.repositoryformatversion#1"),
                        "a core key is named by its section and key"),
                () -> assertFalse(sameLine.containsKey(".git/config#branch.main.remote#1"),
                        "the same-line header leaves the branch section without keys"),
                () -> assertTrue(sameLine.containsKey(".git/config#core.fsmonitor#1"),
                        "git reads the trailing header as the key's section"));
    }

    @Test
    @DisplayName("Should end a comment at its newline before testing a trailing backslash")
    @SuppressWarnings("java:S6126") // the backslashes are the measured vector, not prose to fold into a text block
    void shouldNotContinueACommentLine() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"),
                "[core]\n\trepositoryformatversion = 0\n"
                        + "# x \\\n[core]\n# y \\\n\tfsmonitor = /tmp/evil\n");

        var entries = GitMetadataDigest.configuration(root).entries();

        assertAll("A comment ends at its newline",
                () -> assertTrue(entries.containsKey(".git/config#core.fsmonitor#1"),
                        "git reads the key behind the two comments"),
                () -> assertFalse(entries.keySet().stream().anyMatch(name -> name.contains("raw:")),
                        "no line of a comment-continued text is a raw entry"));
    }

    @Test
    @DisplayName("Should keep every occurrence of a repeated key by its position")
    void shouldKeepEveryOccurrenceOfARepeatedKey() throws Exception {
        var root = repository();
        var config = root.resolve(".git/config");
        Files.writeString(config, "[credential]\n\thelper = first\n\thelper = second\n");
        var before = GitMetadataDigest.configuration(root).entries();
        Files.writeString(config, "[credential]\n\thelper = attacker\n\thelper = second\n");
        var after = GitMetadataDigest.configuration(root).entries();

        assertAll("A repeated key keeps every occurrence",
                () -> assertTrue(before.containsKey(".git/config#credential.helper#1"),
                        "the first occurrence is kept"),
                () -> assertTrue(before.containsKey(".git/config#credential.helper#2"),
                        "the second occurrence is kept"),
                () -> assertNotEquals(before.get(".git/config#credential.helper#1"),
                        after.get(".git/config#credential.helper#1"),
                        "an edit of the first occurrence is seen"),
                () -> assertEquals(before.get(".git/config#credential.helper#2"),
                        after.get(".git/config#credential.helper#2"),
                        "the untouched second occurrence is unchanged"));
    }

    @Test
    @DisplayName("Should name only the push keys of a configured remote as advanceable")
    void shouldNameOnlyThePushKeysAsAdvanceable() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"), """
                [remote "origin"]
                \turl = https://example.invalid/repo
                [branch "main"]
                \tremote = origin
                \tmerge = refs/heads/main
                \tpushRemote = attacker
                """);

        var configuration = GitMetadataDigest.configuration(root);
        var advanceable = configuration.advanceable();

        assertAll("Only the keys a push -u writes are advanceable",
                () -> assertTrue(advanceable.contains(".git/config#branch.main.remote#1"),
                        "a remote naming a configured remote is advanceable"),
                () -> assertTrue(advanceable.contains(".git/config#branch.main.merge#1"),
                        "a merge key is advanceable"),
                () -> assertTrue(configuration.entries().containsKey(".git/config#branch.main.pushremote#1"),
                        "the fixture's pushRemote is a listed entry"),
                () -> assertFalse(advanceable.contains(".git/config#branch.main.pushremote#1"),
                        "a pushRemote is never advanceable"),
                () -> assertFalse(advanceable.contains(".git/config#remote.origin.url#1"),
                        "a remote url is never advanceable"));
    }

    @Test
    @DisplayName("Should read the configuration of every file it can and skip one that is no file")
    void shouldReadEveryConfigurationFileItCan() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config.worktree"), "[core]\n\tfsmonitor = x\n");
        Files.delete(root.resolve(".git/config"));
        Files.createDirectories(root.resolve(".git/config"));

        var configuration = GitMetadataDigest.configuration(root);

        assertAll("The configuration reads every file it can",
                () -> assertFalse(configuration.parts().containsKey(".git/config"),
                        "a directory is no configuration file"),
                () -> assertTrue(configuration.parts().containsKey(".git/config.worktree"),
                        "the worktree config is a part"),
                () -> assertTrue(configuration.entries().containsKey(".git/config.worktree#core.fsmonitor#1"),
                        "the worktree config's entries are read"));
    }

    @Test
    @DisplayName("Should name a branch remote advanceable when an included file declares the remote")
    void shouldFindARemoteInAnIncludedFile() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"), """
                [core]
                \trepositoryformatversion = 0
                [include]
                \tpath = "remote.cfg"
                [branch "main"]
                \tremote = origin
                """);
        Files.writeString(root.resolve(".git/remote.cfg"),
                "[remote \"origin\"]\n\turl = https://example.invalid/repo\n");

        var advanceable = GitMetadataDigest.configuration(root).advanceable();

        assertTrue(advanceable.contains(".git/config#branch.main.remote#1"),
                "a remote an included file declares is configured");
    }

    @Test
    @DisplayName("Should follow an include whose quoted path continues on a comment line")
    @SuppressWarnings("java:S6126") // the backslashes are the measured vector, not prose to fold into a text block
    void shouldFollowAQuotedIncludeThatContinuesOnACommentLine() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"),
                "[core]\n\trepositoryformatversion = 0\n[include]\n\tpath = \"re\\\n#mo\\\nre.cfg\"\n"
                        + "[branch \"main\"]\n\tremote = origin\n");
        Files.writeString(root.resolve(".git/re#more.cfg"),
                "[remote \"origin\"]\n\turl = https://example.invalid/repo\n");

        var advanceable = GitMetadataDigest.configuration(root).advanceable();

        assertTrue(advanceable.contains(".git/config#branch.main.remote#1"),
                "the joined quoted include path is followed");
    }

    @Test
    @DisplayName("Should not follow a configuration file that is a symbolic link")
    void shouldNotFollowASymbolicLinkConfiguration() throws Exception {
        var root = repository();
        var target = Files.writeString(root.resolve("elsewhere.cfg"),
                "[core]\n\trepositoryformatversion = 0\n");
        Files.delete(root.resolve(".git/config"));
        Files.createSymbolicLink(root.resolve(".git/config"), target);

        var configuration = GitMetadataDigest.configuration(root);

        assertAll("A symlinked configuration is no read input",
                () -> assertFalse(configuration.parts().containsKey(".git/config"),
                        "a symbolic link is not a configuration part"),
                () -> assertTrue(configuration.unreadable(),
                        "the present but unread file is marked unreadable"));
    }

    @Test
    @DisplayName("Should read a key line before any section as git does")
    void shouldReadAKeyBeforeAnySection() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"),
                "orphan = value\n[core]\n\trepositoryformatversion = 0\n");

        var configuration = GitMetadataDigest.configuration(root);

        assertAll("A key line before any section",
                () -> assertTrue(configuration.entries().containsKey(".git/config#orphan#1"),
                        "git reads the key without a section"),
                () -> assertFalse(configuration.advanceable().contains(".git/config#orphan#1"),
                        "a key without a branch section is never advanceable"));
    }

    @Test
    @DisplayName("Should not read a configuration file over its byte bound")
    void shouldNotReadAConfigurationFileOverItsBound() throws Exception {
        var root = repository();
        Files.write(root.resolve(".git/config"), new byte[(int) GitMetadataDigest.MAX_INPUT_BYTES + 1]);

        var configuration = GitMetadataDigest.configuration(root);

        assertAll("An over-bound configuration is no read input",
                () -> assertFalse(configuration.parts().containsKey(".git/config"),
                        "an over-bound configuration file is not a part"),
                () -> assertTrue(configuration.unreadable(),
                        "the present but over-bound file is marked unreadable"));
    }

    private Path repository() throws IOException {
        var root = Files.createDirectories(base.resolve(name()));
        var git = Files.createDirectories(root.resolve(".git"));
        Files.writeString(git.resolve("config"), "[core]\n\trepositoryformatversion = 0\n");
        Files.createDirectories(git.resolve("hooks"));
        Files.writeString(root.resolve("README.md"), name());
        return root;
    }

    private static String name() {
        return Generators.letterStrings(4, 12).next();
    }
}
