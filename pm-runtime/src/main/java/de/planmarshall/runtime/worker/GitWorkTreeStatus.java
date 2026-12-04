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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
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
 * invocation. A tree whose metadata check refuses, or a git that fails or does not finish inside its bound, answers
 * empty, so the observer takes no observation rather than reading a tree it cannot trust.
 * <p>
 * The read is bounded: git's output and a file's content are capped, and a larger file is identified by its size and
 * modification time instead of its bytes, so a worker cannot make the observation allocate without bound. The digests
 * are comparable only inside one attempt: they are a change detector, never a durable identity.
 *
 * @since 0.1
 */
final class GitWorkTreeStatus implements WorkTreeStatus {

    private static final CuiLogger LOGGER = new CuiLogger(GitWorkTreeStatus.class);
    private static final String DIRECTORY = "directory";
    private static final String UNREADABLE = "unreadable";
    private static final String LARGE = "large:";
    private static final String GIT = "git";
    private static final String HOOKS_PREFIX = "pm-mcp-no-hooks-";
    private static final int MAX_OUTPUT_BYTES = 4 * 1024 * 1024;
    private static final int MAX_CONTENT_BYTES = 4 * 1024 * 1024;
    private static final Duration GIT_BOUND = Duration.ofSeconds(10);
    private final Path workingDirectory;
    private final BooleanSupplier metadataTrusted;
    private final Path hooksDirectory;
    private final String gitProgram;

    private GitWorkTreeStatus(Path workingDirectory, BooleanSupplier metadataTrusted, String gitProgram) {
        this.workingDirectory = workingDirectory.toAbsolutePath().normalize();
        this.metadataTrusted = metadataTrusted;
        this.hooksDirectory = emptyHooksDirectory();
        this.gitProgram = gitProgram;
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
        return Optional.of(new GitWorkTreeStatus(root, metadataTrusted, GIT));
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
        return Optional.of(new GitWorkTreeStatus(root, metadataTrusted, git.toString()));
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
        Process process;
        try {
            process = builder.start();
        } catch (IOException e) {
            LOGGER.warn(e, RuntimeLogMessages.WARN.OBSERVATION_GIT_FAILED);
            return Optional.empty();
        }
        try {
            var reader = new FutureTask<byte[]>(
                    () -> process.getInputStream().readNBytes(MAX_OUTPUT_BYTES + 1));
            Thread.ofVirtual().start(reader);
            var output = reader.get(GIT_BOUND.toMillis(), TimeUnit.MILLISECONDS);
            if (output.length > MAX_OUTPUT_BYTES) {
                process.destroyForcibly();
                return Optional.empty();
            }
            if (!process.waitFor(GIT_BOUND.toSeconds(), TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return Optional.empty();
            }
            if (process.exitValue() != 0) {
                return Optional.empty();
            }
            return Optional.of(porcelain(new String(output, StandardCharsets.UTF_8)));
        } catch (TimeoutException _) {
            // A git that does not answer inside the bound is ended here, so it is not left running for the daemon.
            process.destroyForcibly();
            return Optional.empty();
        } catch (ExecutionException e) {
            process.destroyForcibly();
            LOGGER.warn(e, RuntimeLogMessages.WARN.OBSERVATION_GIT_FAILED);
            return Optional.empty();
        } catch (InterruptedException _) {
            process.destroyForcibly();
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
        try (var input = Files.newInputStream(candidate)) {
            var content = input.readNBytes(MAX_CONTENT_BYTES + 1);
            if (content.length > MAX_CONTENT_BYTES) {
                return Optional.of(LARGE + content.length + ":"
                        + Files.getLastModifiedTime(candidate).toMillis());
            }
            return Optional.of(HexFormat.of().formatHex(digest().digest(content)));
        } catch (IOException _) {
            // A path the runtime cannot read is still a path that changed: the marker keeps it visible without
            // failing the observation of the whole tree.
            return Optional.of(UNREADABLE);
        }
    }

    private List<String> command() {
        var command = new ArrayList<String>();
        command.add(gitProgram);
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

    // The directory is the daemon's own, created 0700 by the JVM and removed on exit; the hooks path only has to be
    // empty, and one that does not exist runs no hooks. Sonar flags the system temp directory itself.
    @SuppressWarnings("java:S5443")
    private static Path emptyHooksDirectory() {
        try {
            var directory = Files.createTempDirectory(HOOKS_PREFIX);
            directory.toFile().deleteOnExit();
            return directory;
        } catch (IOException _) {
            // A hooks path that does not exist runs no hooks, which is the property that matters.
            return Path.of(System.getProperty("java.io.tmpdir"), HOOKS_PREFIX + "absent");
        }
    }
}
