/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git.testing;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.Config;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.util.SystemReader;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The module's git tests read no configuration of the machine. The matched pair: a reader whose user configuration signs
 * commits with SSH, as a developer's machine may, makes a commit fail; the same reader isolated, as the extension
 * installs it, does not, and a commit of a fixture succeeds.
 */
// The signing configuration is the machine's, simulated here; no other datum is of the test's own.
@DisplayName("Isolated git configuration")
class IsolatedGitConfigTest {

    private SystemReader original;

    @TempDir
    Path base;

    @BeforeEach
    void remember() {
        original = SystemReader.getInstance();
    }

    @AfterEach
    void restore() {
        SystemReader.setInstance(original);
    }

    /** A machine whose user configuration signs every commit with SSH and names an identity. */
    private SystemReader signingMachine() {
        var user = new FileBasedConfig(base.resolve("machine-config").toFile(), FS.DETECTED);
        user.setBoolean("commit", null, "gpgsign", true);
        user.setString("gpg", null, "format", "ssh");
        user.setString("user", null, "signingkey", "/nonexistent/key.pub");
        user.setString("init", null, "defaultBranch", "trunk");
        return new SystemReader.Delegate(original) {
            @Override
            public StoredConfig getUserConfig() {
                return user;
            }
        };
    }

    private void commitInNewRepository(String name) throws Exception {
        try (var git = Git.init().setDirectory(base.resolve(name).toFile()).call()) {
            git.commit().setMessage("fixture").setAllowEmpty(true).call();
        }
    }

    @Test
    @DisplayName("a machine that signs commits breaks a commit, and the isolated reader does not")
    void signingMachineIsHidden() throws Exception {
        SystemReader.setInstance(signingMachine());
        assertThrows(GitAPIException.class, () -> commitInNewRepository("machine"),
                "the machine signs, so the control commit fails");

        SystemReader.setInstance(IsolatedGitConfig.isolate(signingMachine(), base.resolve("isolated")));

        assertDoesNotThrow(() -> commitInNewRepository("isolated-repo"),
                "an isolated reader signs nothing, so the commit succeeds");
    }

    @Test
    @DisplayName("the user and system configuration of the isolated reader are empty, the JGit one signs nothing")
    void scopesAreEmpty() throws Exception {
        var isolated = IsolatedGitConfig.isolate(signingMachine(), base.resolve("empty"));

        Config user = isolated.getUserConfig();
        assertAll(
                () -> assertFalse(user.getBoolean("commit", "gpgsign", false), "the user scope does not sign"),
                () -> assertEquals("ssh", signingMachine().getUserConfig().getString("gpg", null, "format"),
                        "the control machine does set the SSH format"),
                () -> assertTrue(user.getSections().isEmpty(), "the user scope holds no section"),
                () -> assertTrue(isolated.getSystemConfig().getSections().isEmpty(),
                        "the system scope holds no section"),
                () -> assertFalse(isolated.getJGitConfig().getBoolean("commit", "gpgsign", false),
                        "the JGit scope does not sign"));
    }

    @Test
    @DisplayName("the extension installed the isolated reader for this run")
    void extensionIsInstalled() throws Exception {
        SystemReader.setInstance(original);

        assertTrue(original.getUserConfig().getSections().isEmpty(),
                "the reader of the test run reads no user configuration");
    }
}
