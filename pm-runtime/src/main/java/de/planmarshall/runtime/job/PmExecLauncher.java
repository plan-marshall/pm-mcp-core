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

import de.cuioss.tools.logging.CuiLogger;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Starts a verified job through the launcher {@code pm-exec} (PM-EXEC-4, PM-EXEC-1, PM-EXEC-5): the process
 * {@code <PM_MCP_HOME>/bin/pm-exec -- <verified argv…>}, started by its absolute path in the runtime's own installation
 * directory and never through {@code PATH}. The launcher makes itself the leader of a new process group, writes its
 * launch report ({@link LaunchReport}) as the first line of the job log and replaces itself with the target, so the PID
 * this class answers is both the job PID and its process-group id.
 * <p>
 * The launch is a plain {@link ProcessBuilder} start: the working directory is the verified one, the environment is
 * cleared and filled from exactly the allowlist the caller supplies (its content belongs to the job's confinement and
 * environment), {@code stdout} and {@code stderr} go to the job log, and {@code stdin} is {@code /dev/null} unless the
 * job carries an in-memory payload. A payload is written as UTF-8 by a virtual thread that closes the stream right
 * after flushing, so the child sees EOF and never waits for interactive input; it never enters the argument vector, a
 * file or a shell.
 * <p>
 * {@code pm-runtime} depends on no native {@code pm-exec} artifact: the launcher is a binary of the release, found only
 * at its path below {@code <PM_MCP_HOME>}.
 * <p>
 * Specification: {@code doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc} (Process-Group Creation via
 * the {@code pm-exec} Launcher, runtime side; In-Memory {@code stdin} Streaming).
 *
 * @since 0.1
 */
public final class PmExecLauncher {

    private static final CuiLogger LOGGER = new CuiLogger(PmExecLauncher.class);

    /** The path of the launcher below {@code <PM_MCP_HOME>}. */
    static final String LAUNCHER = "bin/pm-exec";

    /** The separator between the launcher and the verified argument vector. */
    static final String SEPARATOR = "--";

    // java:S1075 does not apply: /dev/null is the fixed POSIX null device, not a configurable resource location. It gives
    // the child an input that is at EOF at once; making it a parameter would only let a caller replace that guarantee.
    @SuppressWarnings("java:S1075")
    private static final File NO_INPUT = new File("/dev/null");

    /** {@code rw-------}: the mode of a job log. */
    private static final FileAttribute<Set<PosixFilePermission>> OWNER_ONLY =
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"));

    private final Path launcherPath;

    /**
     * @param pmMcpHome the runtime's installation directory {@code PM_MCP_HOME}
     * @throws NullPointerException     if the directory is {@code null}
     * @throws IllegalArgumentException if the directory is not absolute
     */
    public PmExecLauncher(Path pmMcpHome) {
        Objects.requireNonNull(pmMcpHome, "pmMcpHome");
        if (!pmMcpHome.isAbsolute()) {
            throw new IllegalArgumentException("PM_MCP_HOME must be absolute: " + pmMcpHome);
        }
        this.launcherPath = pmMcpHome.resolve(LAUNCHER).normalize();
    }

    /** @return the absolute path of the launcher this instance starts */
    public Path launcher() {
        return launcherPath;
    }

    /**
     * What to launch: a job that passed its verification, with the environment and the input it runs with.
     *
     * @param workingDirectory the verified working directory
     * @param argv             the verified argument vector; its first element is the verified absolute executable
     * @param environment      the complete environment of the job, the allowlist of its confinement; nothing of the
     *                         runtime's own environment is added
     * @param stdin            the in-memory input of the job, written byte for byte; {@code null} for {@code /dev/null}
     * @param log              the job log, which receives {@code stdout} and {@code stderr}
     * @param confinement      the write set, the extra read paths and the read-denied paths of the job
     * @since 0.1
     */
    @Builder
    public record Launch(Path workingDirectory, List<String> argv, Map<String, String> environment,
    byte @Nullable [] stdin, Path log, JobConfinement confinement) {

        /**
         * A launch without a composed confinement, for a caller that passes none.
         *
         * @param workingDirectory the verified working directory
         * @param argv             the verified argument vector
         * @param environment      the complete environment of the job
         * @param stdin            the in-memory input of the job; {@code null} for none
         * @param log              the job log
         */
        public Launch(Path workingDirectory, List<String> argv, Map<String, String> environment,
                byte @Nullable [] stdin, Path log) {
            this(workingDirectory, argv, environment, stdin, log, JobConfinement.none());
        }

        /**
         * @throws NullPointerException     if a component other than the input or an element is {@code null}
         * @throws IllegalArgumentException if the argument vector is empty or its executable is not an absolute path
         */
        public Launch {
            Objects.requireNonNull(workingDirectory, "workingDirectory");
            argv = List.copyOf(Objects.requireNonNull(argv, "argv"));
            if (argv.isEmpty()) {
                throw new IllegalArgumentException("A launched argument vector has at least the executable");
            }
            if (!Path.of(argv.getFirst()).isAbsolute()) {
                throw new IllegalArgumentException("The executable must be an absolute path: " + argv.getFirst());
            }
            environment = Map.copyOf(Objects.requireNonNull(environment, "environment"));
            Objects.requireNonNull(log, "log");
            Objects.requireNonNull(confinement, "confinement");
            if (stdin != null) {
                stdin = stdin.clone();
            }
        }

        /** @return a copy of the in-memory input; {@code null} when the job has none */
        @Override
        public byte @Nullable [] stdin() {
            return stdin == null ? null : stdin.clone();
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof Launch(var otherWorkingDirectory, var otherArgv, var otherEnvironment,
                    var otherStdin, var otherLog, var otherConfinement))) {
                return false;
            }
            return Objects.equals(workingDirectory, otherWorkingDirectory) && Objects.equals(argv, otherArgv)
                    && Objects.equals(environment, otherEnvironment) && Arrays.equals(stdin, otherStdin)
                    && Objects.equals(log, otherLog) && Objects.equals(confinement, otherConfinement);
        }

        @Override
        public int hashCode() {
            return Objects.hash(workingDirectory, argv, environment, Arrays.hashCode(stdin), log,
                    confinement);
        }

        @Override
        public String toString() {
            return "Launch[workingDirectory=%s, argv=%s, environment=%d vars, stdin=%s, log=%s, confinement=%s]"
                    .formatted(workingDirectory, argv, environment.size(),
                            stdin == null ? "none" : stdin.length + " bytes", log, confinement);
        }

        /**
         * @param job         the verified job
         * @param environment the complete environment of the job
         * @param stdin       the in-memory input of the job; {@code null} for {@code /dev/null}
         * @param log         the job log
         * @param confinement the confinement of the job
         * @return the launch of the verified job
         */
        public static Launch of(VerifiedJob job, Map<String, String> environment, byte @Nullable [] stdin, Path log,
                JobConfinement confinement) {
            Objects.requireNonNull(job, "job");
            return new Launch(job.workingDirectory(), job.argv(), environment, stdin, log, confinement);
        }

        /**
         * @param job         the verified job
         * @param environment the complete environment of the job
         * @param stdin       the in-memory input of the job; {@code null} for {@code /dev/null}
         * @param log         the job log
         * @return the launch of the verified job, without a composed confinement
         */
        public static Launch of(VerifiedJob job, Map<String, String> environment, byte @Nullable [] stdin, Path log) {
            return of(job, environment, stdin, log, JobConfinement.none());
        }
    }

    /**
     * A piped launch: what a pool process starts with (Job Runtime § Local Upstream MCP Servers). It carries the
     * working directory, the verified argument vector, the complete environment and the confinement, and writes no job
     * log: {@code stdin}, {@code stdout} and {@code stderr} are pipes or the null device, never a log file.
     *
     * @param workingDirectory the working directory of the process
     * @param argv             the argument vector; its first element is the absolute executable
     * @param environment      the complete environment of the process
     * @param confinement      the confinement of the process
     * @since 0.1
     */
    @Builder
    public record Piped(Path workingDirectory, List<String> argv, Map<String, String> environment,
    JobConfinement confinement) {

        /**
         * @throws NullPointerException     if a component or an element is {@code null}
         * @throws IllegalArgumentException if the argument vector is empty or its executable is not an absolute path
         */
        public Piped {
            Objects.requireNonNull(workingDirectory, "workingDirectory");
            argv = List.copyOf(Objects.requireNonNull(argv, "argv"));
            if (argv.isEmpty()) {
                throw new IllegalArgumentException("A launched argument vector has at least the executable");
            }
            if (!Path.of(argv.getFirst()).isAbsolute()) {
                throw new IllegalArgumentException("The executable must be an absolute path: " + argv.getFirst());
            }
            environment = Map.copyOf(Objects.requireNonNull(environment, "environment"));
            Objects.requireNonNull(confinement, "confinement");
        }
    }

    /**
     * A started launcher process.
     *
     * @param process the process, which is the launcher until it replaces itself with the target
     * @param pid     the PID of the process, which is the job PID and its process-group id
     * @since 0.1
     */
    public record Launched(Process process, long pid) {

        /** @throws NullPointerException if the process is {@code null} */
        public Launched {
            Objects.requireNonNull(process, "process");
        }
    }

    /**
     * Starts the launcher with the verified argument vector.
     *
     * @param launch what to launch
     * @return the started process and its PID
     * @throws IOException if the process cannot be started, for example because the launcher is missing
     */
    public Launched launch(Launch launch) throws IOException {
        Objects.requireNonNull(launch, "launch");
        var builder = processBuilder(launch);
        createLog(launch.log());
        var process = builder.start();
        if (launch.stdin() != null) {
            writeInput(process, launch.stdin());
        }
        return new Launched(process, process.pid());
    }

    /**
     * Starts the launcher for a pool process: stdin and stdout are pipes the caller speaks to, stderr is discarded,
     * and no job log is created.
     *
     * @param launch what to launch
     * @return the started process and its PID
     * @throws IOException if the process cannot be started, for example because the launcher is missing
     * @since 0.1
     */
    public Launched launchPiped(Piped launch) throws IOException {
        Objects.requireNonNull(launch, "launch");
        var builder = new ProcessBuilder(command(launch.argv(), launch.confinement()));
        builder.directory(launch.workingDirectory().toFile());
        var environment = builder.environment();
        environment.clear();
        environment.putAll(launch.environment());
        builder.redirectInput(ProcessBuilder.Redirect.PIPE);
        builder.redirectOutput(ProcessBuilder.Redirect.PIPE);
        builder.redirectError(ProcessBuilder.Redirect.DISCARD);
        var process = builder.start();
        return new Launched(process, process.pid());
    }

    /**
     * The process builder {@link #launch(Launch)} starts: the command line, the working directory, exactly the
     * environment of the launch, {@code stdin} from {@code /dev/null} or a pipe for the payload, and {@code stdout}
     * and {@code stderr} appended to the job log. The payload is not part of it; it is written to the started process.
     *
     * @param launch what to launch
     * @return the configured builder, not started
     * @throws IllegalArgumentException if the operating system refuses a name or a value of the environment
     */
    ProcessBuilder processBuilder(Launch launch) {
        var builder = new ProcessBuilder(command(launch));
        builder.directory(launch.workingDirectory().toFile());
        var environment = builder.environment();
        environment.clear();
        environment.putAll(launch.environment());
        builder.redirectInput(launch.stdin() != null ? ProcessBuilder.Redirect.PIPE
                : ProcessBuilder.Redirect.from(NO_INPUT));
        builder.redirectOutput(ProcessBuilder.Redirect.appendTo(launch.log().toFile()));
        builder.redirectErrorStream(true);
        return builder;
    }

    /** @return the command line of the launcher: its absolute path, the separator and the verified vector */
    List<String> command(List<String> argv) {
        return command(argv, JobConfinement.none());
    }

    /**
     * The command line of the launcher: its absolute path, the confinement options, the separator and the verified
     * vector.
     *
     * @param launch what to launch
     * @return the command line
     */
    List<String> command(Launch launch) {
        return command(launch.argv(), launch.confinement());
    }

    private List<String> command(List<String> argv, JobConfinement confinement) {
        var arguments = confinement.launcherArguments();
        var command = new ArrayList<String>(argv.size() + arguments.size() + 2);
        command.add(launcherPath.toString());
        command.addAll(arguments);
        command.add(SEPARATOR);
        command.addAll(argv);
        return command;
    }

    /**
     * Creates the job log readable and writable by its owner only, before the child inherits it: it may hold what the
     * job printed, secrets included. The child writes it opened for appending, so a job cannot seek back and overwrite
     * the launch report of {@code pm-exec} in the first line; the length check of {@link JobLog} catches a log observed
     * shorter than the runtime already read from it during a read. It compares sizes and never the identity or the
     * content of the file, so a rewrite that keeps the length, and a shrink after the read has finished, are not caught.
     */
    private static void createLog(Path log) throws IOException {
        Files.newByteChannel(log, Set.of(StandardOpenOption.CREATE, StandardOpenOption.WRITE), OWNER_ONLY).close();
    }

    private static void writeInput(Process process, byte[] payload) {
        Thread.startVirtualThread(() -> {
            try (var input = process.getOutputStream()) {
                input.write(payload);
                input.flush();
            } catch (IOException e) {
                // The child ended before it read its input; its exit and the outcome derivation decide the fate
                LOGGER.debug(e, "The input of process %s was not delivered completely", process.pid());
            }
        });
    }
}
