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
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.jspecify.annotations.Nullable;

import de.planmarshall.runtime.log.RuntimeLogMessages;

/**
 * The {@link WorkTreeStatus} of a git work tree: the porcelain lines of {@code git status --porcelain
 * --untracked-files=all} and the SHA-256 of one path.
 * <p>
 * The invocation is chosen so that nothing the worker wrote into the git directory can run through the surfaces the
 * observation neutralises or refuses (Job Runtime § Git Metadata;
 * Harness Profiles § What a Worker Does): {@code core.fsmonitor=false}, an empty hooks path,
 * {@code --no-optional-locks} and {@code --ignore-submodules=all} on the command line, an environment built from an
 * allowlist with the global and system git configuration emptied, and the metadata check the caller supplies run before
 * every git invocation. A filter driver whose configured name carries {@code =} would be re-parsed as another key and
 * is refused, as is a repository whose {@code extensions.worktreeConfig} makes a second configuration file select a
 * driver; a configuration the observation cannot read refuses it too. A tree whose metadata check refuses, or a git
 * that fails or does not finish inside its bound, answers empty, so the observer takes no observation rather than
 * reading a tree it cannot trust.
 * <p>
 * Both git reads — the status and the filter-driver inventory — go through the same bounded reader, so a
 * worker-written {@code .git/config} that makes git block on its output cannot hang the pump. A git that overruns its
 * bound is ended and the observation backs off for a while, and a take that is refused is logged once per tree. The
 * read is bounded in its output too: a larger file is identified by its size and modification time instead of its
 * bytes, and a path the JVM cannot map is marked {@link WorkTreeDigest#UNREADABLE} instead of throwing out of the take.
 *
 * @since 0.1
 */
final class GitWorkTreeStatus implements WorkTreeStatus {

    private static final CuiLogger LOGGER = new CuiLogger(GitWorkTreeStatus.class);
    private static final String GIT = "git";
    private static final String CONFIG = "-c";
    private static final String FILTER = "filter.";
    private static final String HOOKS_PREFIX = "pm-mcp-no-hooks-";
    private static final String WORKTREE_EXTENSION = "extensions.worktreeConfig";
    private static final int MAX_OUTPUT_BYTES = 4 * 1024 * 1024;
    private static final int MAX_CONTENT_BYTES = 4 * 1024 * 1024;
    private static final int MAX_DRIVERS = 64;
    private static final Duration GIT_BOUND = Duration.ofSeconds(10);
    private static final Duration TIMEOUT_BACKOFF = Duration.ofSeconds(30);

    /** The daemon's one empty hooks directory; a second tree reuses it, because the path only has to stay empty. */
    private static @Nullable Path sharedHooksDirectory;

    private final Path workingDirectory;
    private final BooleanSupplier metadataTrusted;
    private final String gitProgram;
    private final Duration bound;
    private final AtomicBoolean deadLogged = new AtomicBoolean();
    private volatile boolean backedOff;
    private volatile long backoffStartedNanos;

    private GitWorkTreeStatus(Path workingDirectory, BooleanSupplier metadataTrusted, String gitProgram,
            Duration bound) {
        this.workingDirectory = workingDirectory.toAbsolutePath().normalize();
        this.metadataTrusted = metadataTrusted;
        this.gitProgram = gitProgram;
        this.bound = bound;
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
        var program = resolveProgram(GIT, System.getenv("PATH"));
        if (program == null) {
            // No absolute git on the search path: the observation refuses rather than letting the child resolve a
            // relative PATH entry against the worker's directory.
            return Optional.empty();
        }
        return Optional.of(new GitWorkTreeStatus(root, metadataTrusted, program, GIT_BOUND));
    }

    /**
     * @param workingDirectory the worker's working directory
     * @param metadataTrusted  whether the git metadata digest has been compared and still holds
     * @param git              the git program to run; the test points it at a fixture that records its arguments
     * @return the status of the tree when it is a git work tree, empty otherwise
     */
    static Optional<WorkTreeStatus> forFixture(Path workingDirectory, BooleanSupplier metadataTrusted, Path git) {
        return forFixture(workingDirectory, metadataTrusted, git, GIT_BOUND);
    }

    /**
     * @param workingDirectory the worker's working directory
     * @param metadataTrusted  whether the git metadata digest has been compared and still holds
     * @param git              the git program to run; the test points it at a fixture that records its arguments
     * @param bound            how long one git read may take; a short bound keeps a bound test fast
     * @return the status of the tree when it is a git work tree, empty otherwise
     */
    static Optional<WorkTreeStatus> forFixture(Path workingDirectory, BooleanSupplier metadataTrusted, Path git,
            Duration bound) {
        var root = workingDirectory.toAbsolutePath().normalize();
        if (!Files.exists(root.resolve(".git"))) {
            return Optional.empty();
        }
        return Optional.of(new GitWorkTreeStatus(root, metadataTrusted, git.toString(), bound));
    }

    @Override
    public Optional<List<String>> porcelainLines() {
        if (backingOff()) {
            return Optional.empty();
        }
        if (!metadataTrusted.getAsBoolean()) {
            dead("the git metadata check refused");
            return Optional.empty();
        }
        var hooks = hooksDirectory();
        if (hooks.isEmpty()) {
            dead("the empty hooks directory could not be created");
            return Optional.empty();
        }
        var drivers = configuredFilterDrivers();
        if (drivers.isEmpty()) {
            return Optional.empty();
        }
        // The inventory is a second git read of a tree the worker can write: the metadata is checked again right before
        // the status starts, so a configuration changed after the inventory cannot select a driver it never saw.
        if (!metadataTrusted.getAsBoolean()) {
            dead("the git metadata check refused after the inventory");
            return Optional.empty();
        }
        var builder = new ProcessBuilder(command(drivers.get(), hooks.get()))
                .directory(workingDirectory.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD);
        sanitisedEnvironment(builder);
        Process process;
        try {
            process = builder.start();
        } catch (IOException e) {
            LOGGER.warn(e, RuntimeLogMessages.WARN.OBSERVATION_GIT_FAILED, e.getMessage());
            return Optional.empty();
        }
        var output = readBounded(process);
        if (output.isEmpty() || output.get().length > MAX_OUTPUT_BYTES) {
            if (output.isPresent()) {
                process.destroyForcibly();
                backOff();
                dead("git produced more output than the observation admits");
            }
            return Optional.empty();
        }
        try {
            if (!process.waitFor(Duration.of(bound.toMillis(), TimeUnit.MILLISECONDS.toChronoUnit()))) {
                process.destroyForcibly();
                backOff();
                dead("git overran its bound");
                return Optional.empty();
            }
            if (process.exitValue() != 0) {
                dead("git exited " + process.exitValue());
                return Optional.empty();
            }
            return Optional.of(porcelain(new String(output.get(), StandardCharsets.UTF_8)));
        } catch (InterruptedException _) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    @Override
    public Optional<String> digest(String path) {
        Path candidate;
        try {
            candidate = workingDirectory.resolve(path).normalize();
        } catch (InvalidPathException _) {
            // A path the JVM cannot map is still a path of the tree: the marker keeps it visible without throwing out
            // of the take.
            return Optional.of(WorkTreeDigest.UNREADABLE);
        }
        if (!candidate.startsWith(workingDirectory)) {
            return Optional.empty();
        }
        if (Files.isSymbolicLink(candidate)) {
            try {
                return Optional.of(WorkTreeDigest.LINK + Files.readSymbolicLink(candidate));
            } catch (IOException _) {
                return Optional.of(WorkTreeDigest.UNREADABLE);
            }
        }
        if (Files.isDirectory(candidate)) {
            return Optional.of(WorkTreeDigest.DIRECTORY);
        }
        if (!Files.isRegularFile(candidate)) {
            return Optional.empty();
        }
        try (var input = Files.newInputStream(candidate)) {
            var content = input.readNBytes(MAX_CONTENT_BYTES + 1);
            if (content.length > MAX_CONTENT_BYTES) {
                return Optional.of(WorkTreeDigest.LARGE + Files.size(candidate) + ":"
                        + Files.getLastModifiedTime(candidate).toMillis());
            }
            return Optional.of(HexFormat.of().formatHex(digest().digest(content)));
        } catch (IOException _) {
            // A path the runtime cannot read is still a path that changed: the marker keeps it visible without
            // failing the observation of the whole tree.
            return Optional.of(WorkTreeDigest.UNREADABLE);
        }
    }

    private List<String> command(List<String> drivers, Path hooks) {
        var command = new ArrayList<String>();
        command.add(gitProgram);
        command.add(CONFIG);
        command.add("core.fsmonitor=false");
        command.add(CONFIG);
        command.add("core.hooksPath=" + hooks);
        command.add(CONFIG);
        command.add("diff.external=");
        // A clean filter a worker configures would otherwise run for a path whose stat changed: replace the commands of
        // every driver the local configuration defines with the runtime's passthrough, so the attribute can select a
        // driver but the worker's program never runs.
        for (var driver : drivers) {
            command.add(CONFIG);
            command.add(FILTER + driver + ".clean=cat");
            command.add(CONFIG);
            command.add(FILTER + driver + ".smudge=cat");
            command.add(CONFIG);
            command.add(FILTER + driver + ".process=");
        }
        command.add("--no-optional-locks");
        command.add("status");
        // A gitlink would run a child status in the submodule's own configuration, whose drivers the inventory cannot
        // see: the observation ignores the submodules instead.
        command.add("--ignore-submodules=all");
        command.add("--porcelain");
        command.add("--untracked-files=all");
        return command;
    }

    /**
     * Reads the driver names of the local git configuration. A read that fails refuses the observation, so no filter a
     * worker could select runs unneutralised. A driver whose name carries {@code =} is refused: git would re-parse
     * {@code -c filter.x=y.clean=cat} as the key {@code filter.x}, so the override would neutralise another driver and
     * leave that one running. A repository whose {@code extensions.worktreeConfig} is on is refused too: a second
     * configuration file may define drivers this inventory does not read.
     *
     * @return the driver names, or empty when the configuration cannot be read or is refused
     */
    @SuppressWarnings({"java:S3776", "java:S135"}) // one flat parse of the bounded inventory; a rejected entry skips it
    private Optional<List<String>> configuredFilterDrivers() {
        var builder = new ProcessBuilder(gitProgram, "config", "--local", "--includes", "--get-regexp",
                "^(filter\\..*\\.(clean|smudge|process)|" + WORKTREE_EXTENSION + ")$")
                .directory(workingDirectory.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD);
        sanitisedEnvironment(builder);
        Process process;
        try {
            process = builder.start();
        } catch (IOException e) {
            LOGGER.warn(e, RuntimeLogMessages.WARN.OBSERVATION_GIT_FAILED, e.getMessage());
            return Optional.empty();
        }
        var output = readBounded(process);
        if (output.isEmpty() || output.get().length > MAX_OUTPUT_BYTES) {
            if (output.isPresent()) {
                process.destroyForcibly();
                backOff();
                dead("the filter-driver inventory was truncated");
            }
            return Optional.empty();
        }
        int exit;
        try {
            if (!process.waitFor(Duration.of(bound.toMillis(), TimeUnit.MILLISECONDS.toChronoUnit()))) {
                process.destroyForcibly();
                backOff();
                dead("the filter-driver inventory overran its bound");
                return Optional.empty();
            }
            exit = process.exitValue();
        } catch (InterruptedException _) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
        if (exit == 1) {
            // git config answers 1 when no key matches: no driver is configured.
            return Optional.of(List.of());
        }
        if (exit != 0) {
            dead("the filter-driver inventory exited " + exit);
            return Optional.empty();
        }
        var drivers = new LinkedHashSet<String>();
        for (var line : new String(output.get(), StandardCharsets.UTF_8).lines().toList()) {
            var space = line.indexOf(' ');
            var key = space < 0 ? line : line.substring(0, space);
            var value = space < 0 ? "" : line.substring(space + 1);
            if (WORKTREE_EXTENSION.equalsIgnoreCase(key)) {
                // A valueless key is printed without a space and git reads it as true; an explicit empty value has a
                // trailing space and reads as false.
                if (space < 0 || isGitTrue(value)) {
                    dead("the repository may define drivers in a second configuration file");
                    return Optional.empty();
                }
            } else {
                var name = driverName(key).orElse(null);
                if (name != null) {
                    if (name.indexOf('=') >= 0) {
                        dead("a filter driver's name carries '='");
                        return Optional.empty();
                    }
                    drivers.add(name);
                    if (drivers.size() > MAX_DRIVERS) {
                        dead("the repository configures more filter drivers than the observation admits");
                        return Optional.empty();
                    }
                }
            }
        }
        return Optional.of(List.copyOf(drivers));
    }

    /**
     * Reads a running git's output through one bounded reader, so no git invocation can block the caller on its
     * output. A reader that fails ends the process and answers empty.
     *
     * @param process the running git
     * @return the bytes it wrote, at most {@code MAX_OUTPUT_BYTES + 1}, or empty when it did not answer inside the bound
     *         or its stream could not be read
     */
    Optional<byte[]> readBounded(Process process) {
        try {
            var reader = new FutureTask<byte[]>(() -> process.getInputStream().readNBytes(MAX_OUTPUT_BYTES + 1));
            Thread.ofVirtual().start(reader);
            return Optional.of(reader.get(bound.toMillis(), TimeUnit.MILLISECONDS));
        } catch (TimeoutException _) {
            // A git that does not answer inside the bound is ended here, so it is not left running for the daemon.
            process.destroyForcibly();
            backOff();
            dead("git did not answer inside its bound");
            return Optional.empty();
        } catch (ExecutionException e) {
            process.destroyForcibly();
            LOGGER.warn(e, RuntimeLogMessages.WARN.OBSERVATION_GIT_FAILED, String.valueOf(e.getCause()));
            return Optional.empty();
        } catch (InterruptedException _) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    private boolean backingOff() {
        return backedOff && System.nanoTime() - backoffStartedNanos < TIMEOUT_BACKOFF.toNanos();
    }

    private void backOff() {
        backoffStartedNanos = System.nanoTime();
        backedOff = true;
    }

    private void dead(String reason) {
        if (deadLogged.compareAndSet(false, true)) {
            LOGGER.warn(RuntimeLogMessages.WARN.OBSERVATION_UNAVAILABLE, workingDirectory, reason);
        }
    }

    /**
     * @param value a value git reads as a boolean
     * @return whether git reads it as true; an unknown spelling is refused as true (the fail-closed direction)
     */
    static boolean isGitTrue(String value) {
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "false", "no", "off", "0", "" -> false;
            default -> true;
        };
    }

    private static Optional<String> driverName(String key) {
        var prefix = FILTER;
        var suffix = key.lastIndexOf('.');
        if (!key.startsWith(prefix) || suffix <= prefix.length()) {
            return Optional.empty();
        }
        return Optional.of(key.substring(prefix.length(), suffix));
    }

    /**
     * Builds the child environment from an allowlist: nothing the parent process holds is inherited except the search
     * path a scripted git needs and the Windows system directories, so a {@code GIT_CONFIG_COUNT},
     * {@code GIT_CONFIG_PARAMETERS}, {@code GIT_CEILING_DIRECTORIES} or any other inherited {@code GIT_*} variable
     * cannot redirect or reconfigure the observation.
     *
     * @param builder the process builder whose environment is replaced
     */
    static void sanitisedEnvironment(ProcessBuilder builder) {
        var parent = System.getenv();
        var environment = builder.environment();
        environment.clear();
        copyIfPresent(parent, environment, "PATH");
        copyIfPresent(parent, environment, "SYSTEMROOT");
        copyIfPresent(parent, environment, "WINDIR");
        environment.put("GIT_CONFIG_GLOBAL", "");
        environment.put("GIT_CONFIG_SYSTEM", "");
        environment.put("GIT_OPTIONAL_LOCKS", "0");
        environment.put("GIT_ATTR_NOSYSTEM", "1");
    }

    private static void copyIfPresent(Map<String, String> parent, Map<String, String> child,
            String name) {
        var value = parent.get(name);
        if (value != null) {
            child.put(name, value);
        }
    }

    /**
     * @param program    a git program name or path
     * @param searchPath the {@code PATH} the parent holds
     * @return the absolute path of the program when it is found on an absolute entry of the search path; {@code null}
     *         when a named program has no absolute candidate, because a relative or empty {@code PATH} entry would let
     *         the child resolve the program against the worker's own directory
     */
    static @Nullable String resolveProgram(String program, @Nullable String searchPath) {
        if (program.indexOf('/') >= 0 || program.indexOf('\\') >= 0) {
            return Path.of(program).toAbsolutePath().normalize().toString();
        }
        if (searchPath == null) {
            return null;
        }
        for (var directory : searchPath.split(File.pathSeparator)) {
            var base = directory.isEmpty() ? null : Path.of(directory);
            if (base != null && base.isAbsolute()) {
                var candidate = base.resolve(program);
                if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                    return candidate.toAbsolutePath().normalize().toString();
                }
            }
        }
        return null;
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

    /**
     * The daemon's one empty hooks directory, created on first use with {@link Files#createTempDirectory(String)} and
     * removed on exit. No fixed fallback path exists: a fixed name in the shared temp directory is guessable, and a
     * directory the worker creates there would hold its hooks. A directory that cannot be created refuses the
     * observation instead.
     *
     * @return the directory, or empty when it cannot be created
     */
    @SuppressWarnings("java:S5443") // the hooks path only has to be an empty directory the daemon owns
    private static synchronized Optional<Path> hooksDirectory() {
        var shared = sharedHooksDirectory;
        if (shared == null) {
            try {
                // The directory is the daemon's own, created 0700 by the JVM and removed on exit; the hooks path only
                // has to be empty, and one that does not exist runs no hooks. No fixed fallback path exists: a fixed
                // name in the shared temp directory is guessable, and a directory the worker creates there would hold
                // its hooks.
                var directory = Files.createTempDirectory(HOOKS_PREFIX);
                directory.toFile().deleteOnExit();
                sharedHooksDirectory = directory;
                shared = directory;
            } catch (IOException _) {
                return Optional.empty();
            }
        }
        return Optional.of(shared);
    }
}
