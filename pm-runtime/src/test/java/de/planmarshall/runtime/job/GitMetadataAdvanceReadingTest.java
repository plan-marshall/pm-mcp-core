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

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.store.GitMetadataBaselineStore;

/**
 * The advance's configuration reading against the two inputs the landing of PLAN-V2-271 measured: a comment continued
 * on the next physical line, and an edit of a non-last occurrence of a repeated key. Both are read through the API that
 * existed before the repair, so this class also runs against the base commit the repair was measured on.
 * <p>
 * Contract literals that stay: the git directory and config names, the section names of the measured vector and the
 * {@code push -u} keys. The trees and the random names are generated.
 */
@EnableGeneratorController
@DisplayName("Git metadata advance reading")
class GitMetadataAdvanceReadingTest {

    /** The configuration a push writes: the remote and the branch-tracking section it advances. */
    private static final String PUSH_SECTION = "[branch \"m\"]\n\tremote = origin\n\tmerge = refs/heads/m\n";

    /** The remote the repository is configured with, so a branch's {@code remote} key names a configured remote. */
    private static final String REMOTE_SECTION = "[remote \"origin\"]\n\turl = https://example.invalid/repo\n";

    @TempDir
    Path base;

    @Test
    @DisplayName("Should not bless what git reads behind a comment continuation")
    void shouldNotBlessACommentContinuation() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        guard.record(root, store);
        var config = root.resolve(".git/config");
        var snapshot = GitMetadataDigest.configuration(root);
        // the measured vector: git ends both comments at their newline and reads core.fsmonitor
        Files.writeString(config, Files.readString(config)
                + PUSH_SECTION
                + "# x \\\n[core]\n# y \\\n\tfsmonitor = /tmp/evil\n");

        guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(), snapshot);

        assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "a hidden key in the push's window is a difference");
    }

    @Test
    @DisplayName("Should not bless an edit of a non-last occurrence of a doubled key")
    void shouldNotBlessANonLastOccurrence() throws Exception {
        var root = repository();
        var store = store();
        var guard = new GitMetadataGuard();
        var config = root.resolve(".git/config");
        Files.writeString(config, Files.readString(config)
                + "[credential]\n\thelper = first\n\thelper = second\n");
        guard.record(root, store);
        var snapshot = GitMetadataDigest.configuration(root);
        Files.writeString(config, PUSH_SECTION
                + Files.readString(config).replace("helper = first", "helper = attacker"));

        guard.advance(root, store, GitMetadataGuard.Advance.BRANCH_CONFIG, new TreeSet<>(), snapshot);

        assertInstanceOf(GitMetadataGuard.Changed.class, guard.verify(root, store),
                "an edit of the first of two keys is a difference");
    }

    private GitMetadataBaselineStore store() {
        return new GitMetadataBaselineStore(base.resolve("store").resolve(name()));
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
