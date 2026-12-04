/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import de.cuioss.tools.logging.CuiLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;

import de.planmarshall.runtime.log.RuntimeLogMessages;

/**
 * The {@link WorkTreeStatus} of a git work tree: the porcelain lines of {@code git status --porcelain --untracked-files=all}
 * and the SHA-256 of one path.
 * <p>
 * The invocation is chosen so that nothing the worker wrote into the git directory can run (Job Runtime § Git Metadata;
 * Harness Profiles § What a Worker Does): {@code core.fsmonitor=false}, an empty hooks path and
 * {@code --no-optional-locks} on the command line, {@code GIT_CONFIG_GLOBAL} and {@code GIT_CONFIG_SYSTEM} emptied,
 * {@code GIT_OPTIONAL_LOCKS=0} in the environment, and the metadata check the caller supplies run before every git
 * invocation. A tree whose metadata check refuses, or a git that fails, answers empty, so the observer takes no
 * observation rather than reading a tree it cannot trust.
 * <p>
 * The digests are comparable only inside one attempt: they are a change detector, never a durable identity.
 *
 * @since 0.1
 */
final class GitWorkTreeStatus implements WorkTreeStatus {

    private static final CuiLogger LOGGER = new CuiLogger(GitWorkTreeStatus.class);
    private static final String DIRECTORY = "directory";
    private static final String GIT = "git";
    private static final String HOOKS_PREFIX = "pm-mcp-no-hooks-";
    private final Path workingDirectory;
    private final BooleanSupplier metadataTrusted;
    private final Path hooksDirectory;
    private final Map<String, String> environment;
    private final String gitExecutable;

    private GitWorkTreeStatus(Path workingDirectory, BooleanSupplier metadataTrusted,
            Map<String, String> environment, String gitExecutable) {
        this.workingDirectory = workingDirectory.toAbsolutePath().normalize();
        this.metadataTrusted = metadataTrusted;
        this.hooksDirectory = emptyHooksDirectory();
        this.environment = Map.copyOf(environment);
        this.gitExecutable = gitExecutable;
    }

    /**
     * @param workingDirectory the worker's working directory
     * @param metadataTrusted  whether the git metadata digest has been compared and still holds; run before every git
     *                         invocation
     * @return the status of the tree when it is a git work tree, empty otherwise
     */
    static Optional<WorkTreeStatus> forWorkingDirectory(Path workingDirectory, BooleanSupplier metadataTrusted) {
        var root = workingDirectory.toAbsolutePath().normalize();
        if (!Files.exists(root.resolve(".git"))) {
            return Optional.empty();
        }
        return Optional.of(new GitWorkTreeStatus(root, metadataTrusted, Map.of(), GIT));
    }

    /**
     * @param workingDirectory the worker's working directory
     * @param metadataTrusted  whether the git metadata digest has been compared and still holds
     * @param git              the git program to run; the test points it at a fixture that records its arguments
     * @return the status of the tree when it is a git work tree, empty otherwise
     */
    static Optional<WorkTreeStatus> forFixture(Path workingDirectory, BooleanSupplier metadataTrusted, Path git) {
        var root = workingDirectory.toAbsolutePath().normalize();
        if (!Files.exists(root.resolve(".git"))) {
            return Optional.empty();
        }
        return Optional.of(new GitWorkTreeStatus(root, metadataTrusted, Map.of(), git.toString()));
    }

    @Override
    public Optional<List<String>> porcelainLines() {
        if (!metadataTrusted.getAsBoolean()) {
            LOGGER.debug("The git metadata check refused the file-change observation of '%s'", workingDirectory);
            return Optional.empty();
        }
        var builder = new ProcessBuilder(command()).directory(workingDirectory.toFile())
                .redirectError(ProcessBuilder.Redirect.DISCARD);
        var processEnvironment = builder.environment();
        processEnvironment.put("GIT_CONFIG_GLOBAL", "");
        processEnvironment.put("GIT_CONFIG_SYSTEM", "");
        processEnvironment.put("GIT_OPTIONAL_LOCKS", "0");
        processEnvironment.putAll(environment);
        try {
            var process = builder.start();
            var output = process.getInputStream().readAllBytes();
            if (process.waitFor() != 0) {
                return Optional.empty();
            }
            return Optional.of(porcelain(new String(output, StandardCharsets.UTF_8)));
        } catch (IOException e) {
            LOGGER.warn(e, RuntimeLogMessages.WARN.OBSERVATION_GIT_FAILED);
            return Optional.empty();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    @Override
    public Optional<String> digest(String path) {
        var candidate = workingDirectory.resolve(path).normalize();
        if (!candidate.startsWith(workingDirectory)) {
            return Optional.empty();
        }
        if (Files.isDirectory(candidate)) {
            return Optional.of(DIRECTORY);
        }
        if (!Files.isRegularFile(candidate)) {
            return Optional.empty();
        }
        try {
            return Optional.of(HexFormat.of().formatHex(digest().digest(Files.readAllBytes(candidate))));
        } catch (IOException e) {
            throw new UncheckedIOException("A path of the worktree cannot be read: " + path, e);
        }
    }

    private List<String> command() {
        var command = new ArrayList<String>();
        command.add(gitExecutable);
        command.add("-c");
        command.add("core.fsmonitor=false");
        command.add("-c");
        command.add("core.hooksPath=" + hooksDirectory);
        command.add("-c");
        command.add("diff.external=");
        command.add("--no-optional-locks");
        command.add("status");
        command.add("--porcelain");
        command.add("--untracked-files=all");
        return command;
    }

    private static List<String> porcelain(String output) {
        return output.lines().filter(line -> !line.isEmpty()).toList();
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every JVM ships SHA-256", e);
        }
    }

    private static Path emptyHooksDirectory() {
        try {
            var directory = Files.createTempDirectory(HOOKS_PREFIX);
            directory.toFile().deleteOnExit();
            return directory;
        } catch (IOException e) {
            // A hooks path that does not exist runs no hooks, which is the property that matters.
            return Path.of(System.getProperty("java.io.tmpdir"), HOOKS_PREFIX + "absent");
        }
    }
}
