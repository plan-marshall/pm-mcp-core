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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.storage.file.FileBasedConfig;
import org.eclipse.jgit.util.FS;
import org.eclipse.jgit.util.SystemReader;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Gives every test of the module a JGit that reads no configuration of the machine: the user configuration
 * ({@code ~/.gitconfig}, {@code $XDG_CONFIG_HOME/git/config}), the system configuration and the JGit configuration are
 * files of the test alone, empty at the start, so a machine that signs commits with SSH ({@code commit.gpgsign=true},
 * {@code gpg.format=ssh}) or sets an identity, a default branch or a hook path changes no fixture. The production code
 * is unchanged; it reads the configuration through the same {@link SystemReader}.
 * <p>
 * The extension is registered for the whole module (auto-detection, {@code META-INF/services}), and installs the
 * reader once for the test run; {@link #isolate(SystemReader, Path)} is the seam its own test uses.
 */
// This class carries no datum: the configuration it hides is the machine's, the one it supplies is empty.
public final class IsolatedGitConfig implements BeforeAllCallback {

    private static final String INSTALLED = "isolated git configuration";

    @Override
    public void beforeAll(ExtensionContext context) {
        context.getRoot().getStore(ExtensionContext.Namespace.create(IsolatedGitConfig.class))
                .computeIfAbsent(INSTALLED, key -> install(), Installed.class);
    }

    private static Installed install() {
        try {
            var directory = Files.createTempDirectory("pm-git-config");
            var previous = SystemReader.getInstance();
            SystemReader.setInstance(isolate(previous, directory));
            return new Installed(previous, directory);
        } catch (IOException e) {
            throw new IllegalStateException("the empty git configuration cannot be created", e);
        }
    }

    /**
     * @param parent    the reader whose configuration is hidden; everything else is read through it
     * @param directory the directory that holds the empty configuration files of the test
     * @return a reader whose user, system and JGit configuration are empty
     */
    public static SystemReader isolate(SystemReader parent, Path directory) {
        Objects.requireNonNull(directory, "directory");
        return new Isolated(Objects.requireNonNull(parent, "parent"), config(directory, "user"),
                config(directory, "system"), config(directory, "jgit"));
    }

    private static StoredConfig config(Path directory, String name) {
        return new FileBasedConfig(directory.resolve(name + "-config").toFile(), FS.DETECTED);
    }

    /**
     * The reader of the test: the three configuration scopes of the machine replaced by configurations that start empty.
     * JGit keeps what it learns about the file system (timestamp resolution) in its own scope, so that one is never
     * the user's.
     */
    private static final class Isolated extends SystemReader.Delegate {

        private final StoredConfig user;
        private final StoredConfig system;
        private final StoredConfig jgit;

        Isolated(SystemReader parent, StoredConfig user, StoredConfig system, StoredConfig jgit) {
            super(parent);
            this.user = user;
            this.system = system;
            this.jgit = jgit;
        }

        @Override
        public StoredConfig getUserConfig() {
            return user;
        }

        @Override
        public StoredConfig getSystemConfig() {
            return system;
        }

        @Override
        public StoredConfig getJGitConfig() {
            return jgit;
        }
    }

    /** The reader that was installed before, restored when the test run ends. */
    private record Installed(SystemReader previous, Path directory) implements AutoCloseable {

        @Override
        public void close() throws IOException {
            SystemReader.setInstance(previous);
            try (var files = Files.list(directory)) {
                for (var file : files.toList()) {
                    Files.deleteIfExists(file);
                }
            }
            Files.deleteIfExists(directory);
        }
    }
}
