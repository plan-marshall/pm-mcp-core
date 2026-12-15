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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.GitMetadataBaselineStore;

/**
 * The include scan of {@link GitMetadataDigest} reads the paths git itself lists (ADR {@code runtime-job/027}): the
 * {@code include.path} and {@code includeIf.*.path} rows of a configuration text, resolved against the file that names
 * them. A comment ends at its newline, so a section header with a trailing comment that ends in a backslash hides no
 * include from a real git and none from the digest; a path git cannot resolve is the fail-closed part.
 * <p>
 * A real git is the oracle: the test asks the listing for the rows and compares them with the parts the digest took. The
 * contract literals that stay are the configuration syntax git defines and the {@code unreadable} part name; the trees,
 * the random names and the file contents are generated.
 */
@EnableGeneratorController
@DisplayName("Git metadata include scan")
class GitMetadataIncludeScanTest {

    @TempDir
    Path base;

    @Test
    @DisplayName("Should find the include a header's trailing comment hides, as git lists it")
    @SuppressWarnings("java:S6126") // the backslashes are the measured vector, not prose to fold into a text block
    void shouldFindAnIncludeBehindACommentOnItsHeader() throws Exception {
        var root = repository();
        var config = "[core]\n\trepositoryformatversion = 0\n[include] # c \\\n\tpath = other.cfg\n";
        Files.writeString(root.resolve(".git/config"), config);
        Files.writeString(root.resolve(".git/other.cfg"), "[core]\n\tfsmonitor = " + name() + "\n");

        var rows = GitConfigurationListing.of(config.getBytes(StandardCharsets.UTF_8)).orElseThrow();

        assertAll("A trailing comment on a header hides nothing from git",
                () -> assertTrue(rows.contains(new GitConfigurationListing.Row("include.path", "other.cfg", true)),
                        "git lists the include path behind the comment"),
                () -> assertTrue(GitMetadataDigest.of(root).containsKey(".git/other.cfg"),
                        "the included file is a digested part"));
    }

    @Test
    @DisplayName("Should report an edit of an included file a comment-hidden include names")
    @SuppressWarnings("java:S6126") // the backslashes are the measured vector, not prose to fold into a text block
    void shouldReportAnEditOfACommentHiddenInclude() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"),
                "[core]\n\trepositoryformatversion = 0\n[include] # c \\\n\tpath = other.cfg\n");
        Files.writeString(root.resolve(".git/other.cfg"), "[core]\n\tfsmonitor = " + name() + "\n");
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        guard.rebaseline(root, store);
        Files.writeString(root.resolve(".git/other.cfg"), "[core]\n\tfsmonitor = attacker\n");

        var verdict = guard.verify(root, store);

        var changed = assertInstanceOf(GitMetadataGuard.Changed.class, verdict,
                "the accepted include's edit is a difference");
        assertTrue(changed.parts().contains(".git/other.cfg"), "the edited include is the named part");
    }

    @Test
    @DisplayName("Should find the include a comment on its own line precedes")
    @SuppressWarnings("java:S6126") // the backslashes are the measured vector, not prose to fold into a text block
    void shouldFindAnIncludeWithTheCommentOnItsOwnLine() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"),
                "[core]\n\trepositoryformatversion = 0\n[include]\n# c \\\n\tpath = other.cfg\n");
        Files.writeString(root.resolve(".git/other.cfg"), "[core]\n\tfsmonitor = " + name() + "\n");

        var parts = GitMetadataDigest.of(root);

        assertAll("The same include with the comment on its own line is found",
                () -> assertTrue(parts.containsKey(".git/other.cfg"), "the included file is a digested part"),
                () -> assertTrue(parts.containsKey(".git/config"), "the naming file is a digested part"));
    }

    @Test
    @DisplayName("Should treat an empty include path as no include")
    void shouldTreatAnEmptyIncludePathAsNoInclude() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"),
                "[core]\n\trepositoryformatversion = 0\n[include]\n\tpath =\n");

        var parts = GitMetadataDigest.of(root);

        assertAll("An empty include path names no file",
                () -> assertFalse(parts.containsKey(GitMetadataDigest.UNREADABLE),
                        "an empty path is not a difference"),
                () -> assertTrue(parts.containsKey(".git/config"), "the naming file is digested"));
    }

    @Test
    @DisplayName("Should list a target one time however many rows name it")
    void shouldListATargetOnceHoweverManyRowsNameIt() throws Exception {
        var root = repository();
        var config = new StringBuilder("[include]\n");
        // more repeated rows than MAX_INCLUDE_FILES (1024) admits, so a per-row listing would exhaust the budget
        for (var row = 0; row < 2000; row++) {
            config.append("\tpath = shared.cfg\n");
        }
        Files.writeString(root.resolve(".git/config"), config.toString());
        Files.writeString(root.resolve(".git/shared.cfg"), "[core]\n\tfsmonitor = " + name() + "\n");

        var parts = GitMetadataDigest.of(root);

        assertAll("A repeated include is one listed target",
                () -> assertTrue(parts.containsKey(".git/shared.cfg"), "the target is digested"),
                () -> assertFalse(parts.containsKey(GitMetadataDigest.UNREADABLE),
                        "the repeats do not exhaust the traversal budget"));
    }

    @Test
    @DisplayName("Should fail closed on an include path that names no file")
    void shouldFailClosedOnAMissingInclude() throws Exception {
        var root = repository();
        Files.writeString(root.resolve(".git/config"), "[include]\n\tpath = " + name() + ".cfg\n");

        var parts = GitMetadataDigest.of(root);

        assertTrue(parts.containsKey(GitMetadataDigest.UNREADABLE),
                "a path git cannot resolve is the fail-closed part");
    }

    @Test
    @DisplayName("Should fail closed on a ~user include git expands to another home")
    void shouldFailClosedOnAUserHomeInclude() throws Exception {
        var root = repository();
        var user = name();
        var relative = "~" + user + "/extra.cfg";
        var shadowed = Files.createDirectories(root.resolve(".git").resolve("~" + user));
        Files.writeString(shadowed.resolve("extra.cfg"), "[core]\n\tfsmonitor = " + name() + "\n");
        Files.writeString(root.resolve(".git/config"), "[include]\n\tpath = " + relative + "\n");

        var parts = GitMetadataDigest.of(root);

        assertAll("A ~user include is unresolvable",
                () -> assertTrue(parts.containsKey(GitMetadataDigest.UNREADABLE),
                        "the ~user include is the fail-closed part"),
                () -> assertFalse(parts.containsKey(".git/" + relative),
                        "the local path named like ~user is not followed"));
    }

    @Test
    @DisplayName("Should keep a resolvable sibling include covered beside a ~user include")
    void shouldKeepASiblingIncludeBesideAUserHomeInclude() throws Exception {
        var root = repository();
        var user = name();
        var relative = "~" + user + "/extra.cfg";
        var shadowed = Files.createDirectories(root.resolve(".git").resolve("~" + user));
        Files.writeString(shadowed.resolve("extra.cfg"), "[core]\n\tfsmonitor = " + name() + "\n");
        var sibling = root.resolve(".git/safe.cfg");
        Files.writeString(sibling, "[core]\n\tfsmonitor = " + name() + "\n");
        Files.writeString(root.resolve(".git/config"),
                "[include]\n\tpath = safe.cfg\n\tpath = " + relative + "\n");
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        guard.rebaseline(root, store);
        Files.writeString(sibling, "[core]\n\tfsmonitor = " + name() + "\n");

        var verdict = guard.verify(root, store);

        var changed = assertInstanceOf(GitMetadataGuard.Changed.class, verdict,
                "the accepted sibling include's edit is a difference");
        assertAll("The sibling include stays covered beside a ~user include",
                () -> assertTrue(GitMetadataDigest.of(root).containsKey(GitMetadataDigest.UNREADABLE),
                        "the ~user include remains the fail-closed part"),
                () -> assertTrue(GitMetadataDigest.of(root).containsKey(".git/safe.cfg"),
                        "the resolvable sibling include is still digested"),
                () -> assertTrue(changed.parts().contains(".git/safe.cfg"),
                        "the edited sibling include is the named part"));
    }

    private GitMetadataBaselineStore store() {
        return new GitMetadataBaselineStore(base.resolve("store").resolve(name()));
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
