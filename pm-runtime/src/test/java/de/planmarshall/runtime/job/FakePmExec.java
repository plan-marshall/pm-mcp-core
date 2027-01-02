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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;

/**
 * A fake of the launcher {@code pm-exec} for the tests of the job runtime, shared through the test JAR of
 * {@code pm-runtime}: a {@code /bin/sh} script the test writes to {@code <PM_MCP_HOME>/bin/pm-exec} of a temporary
 * directory. It runs on Linux only, so every test that starts it carries {@code @EnabledOnOs(OS.LINUX)}.
 * <p>
 * Like the real launcher it accepts the confinement options {@code --listed-read} (a flag with no path), {@code --write},
 * {@code --read}, {@code --read-only}, {@code --deny-read} and {@code --socket}, ignores them, and then requires
 * {@code -- <absolute executable> [args…]} (exit {@code 64} otherwise), makes
 * itself the leader of a new process group without changing its PID ({@code setsid}, which leaves the PID alone because
 * the started process is no group leader), writes one launch report line to {@code stderr} with the real launcher's
 * shape — the marker {@code pm_exec}, its PID, the start instant, the confinement {@code unavailable},
 * {@code landlock_abi} {@code null} and {@code no_new_privs} — and replaces itself with the target by {@code exec}. It
 * applies no confinement and verifies nothing. {@link Mode} selects the launcher failures: no report, or exit
 * {@code 64}, {@code 126} or {@code 127} without starting the target.
 * <p>
 * Every datum of this class is a contract: the script text, the option names and the exit codes are the launcher's
 * command-line and exit-code contract, the launch report line is its wire format, and the tool directories are the
 * fixture paths of the base system.
 *
 * @since 0.1
 */
@UtilityClass
public class FakePmExec {

    private static final List<Path> TOOL_DIRECTORIES = List.of(Path.of("/usr/bin"), Path.of("/bin"));

    private static final String HEADER = """
            #!/bin/sh
            # FakePmExec: the test launcher of the job runtime
            RAW_ARGS="$*"
            while :; do
              case "$1" in
                --write|--read|--read-only|--deny-read|--socket) shift 2 ;;
                --listed-read) shift ;;
                *) break ;;
              esac
            done
            if [ "$1" != "--" ]; then
              echo "pm-exec: usage: pm-exec [--listed-read] [--write PATH] [--read PATH] [--read-only PATH] [--deny-read PATH] [--socket PATH] -- <executable> [args]" >&2
              exit 64
            fi
            shift
            """;

    private static final String REPORT_AND_EXEC = """
            exec @SETSID@ /bin/sh -c 'printf "{\\"pm_exec\\":\\"launched\\",\\"pid\\":%s,\\"process_started_at\\":\\"%s\\",\\"confinement\\":\
            \\"unavailable\\",\\"landlock_abi\\":null,\\"no_new_privs\\":true}\\n" "@PID@" "$(@DATE@ -u +%Y-%m-%dT%H:%M:%SZ)" >&2; exec "$@"' \
            pm-exec "$@"
            """;

    private static final String REPORT_ARGV_AND_EXEC = """
            exec @SETSID@ /bin/sh -c 'printf "{\\"pm_exec\\":\\"launched\\",\\"pid\\":%s,\\"process_started_at\\":\\"%s\\",\\"confinement\\":\
            \\"unavailable\\",\\"landlock_abi\\":null,\\"no_new_privs\\":true}\\n" "@PID@" "$(@DATE@ -u +%Y-%m-%dT%H:%M:%SZ)" >&2; \
            printf "ARGV:%s\\n" "$0" >&2; \
            if [ -n "$MVND_DAEMON_STORAGE" ]; then echo "TOOLCHAIN:set" >&2; else echo "TOOLCHAIN:unset" >&2; fi; \
            exec "$@"' "$RAW_ARGS" "$@"
            """;

    private static final String REPORT_GIT_METADATA_AND_EXEC = """
            exec @SETSID@ /bin/sh -c 'printf "{\\"pm_exec\\":\\"launched\\",\\"pid\\":%s,\\"process_started_at\\":\\"%s\\",\\"confinement\\":\
            \\"unavailable\\",\\"landlock_abi\\":null,\\"git_metadata\\":\\"enforced\\",\\"no_new_privs\\":true}\\n" "@PID@" \
            "$(@DATE@ -u +%Y-%m-%dT%H:%M:%SZ)" >&2; exec "$@"' pm-exec "$@"
            """;

    private static final String REPORT_SECCOMP_AND_EXEC = """
            exec @SETSID@ /bin/sh -c 'printf "{\\"pm_exec\\":\\"launched\\",\\"pid\\":%s,\\"process_started_at\\":\\"%s\\",\\"confinement\\":\
            \\"unavailable\\",\\"landlock_abi\\":null,\\"seccomp\\":\\"enforced\\",\\"no_new_privs\\":true}\\n" "@PID@" \
            "$(@DATE@ -u +%Y-%m-%dT%H:%M:%SZ)" >&2; exec "$@"' pm-exec "$@"
            """;

    private static final String EXEC = """
            exec @SETSID@ "$@"
            """;

    private static final String FAIL = """
            echo "pm-exec: launcher failure @CODE@" >&2
            exit @CODE@
            """;

    /** The one result line the fixture launcher answers: every check enforced except the signal check. */
    private static final String SELF_CHECK_LINE = selfCheckLine();

    /** The self-check mode of the test launcher: one result line with every check enforced. */
    private static final String SELF_CHECK = """
            #!/bin/sh
            # FakePmExec: the self-check mode of the test launcher
            if [ "$1" = "--self-check" ]; then
              printf '%s\\n' '@LINE@'
              exit 0
            fi
            echo "pm-exec: usage: pm-exec --self-check" >&2
            exit 64
            """.replace("@LINE@", SELF_CHECK_LINE);

    /** The self-check mode of the test launcher, answering the same result line twice. */
    private static final String SELF_CHECK_TWICE = """
            #!/bin/sh
            # FakePmExec: the self-check mode of the test launcher, two result lines
            if [ "$1" = "--self-check" ]; then
              printf '%s\\n' '@LINE@'
              printf '%s\\n' '@LINE@'
              exit 0
            fi
            echo "pm-exec: usage: pm-exec --self-check" >&2
            exit 64
            """.replace("@LINE@", SELF_CHECK_LINE);

    /** The self-check mode of the test launcher that refuses to pass while the fixture tree is incomplete. */
    private static final String SELF_CHECK_FIXTURES = """
            #!/bin/sh
            # FakePmExec: the self-check mode that needs the two fixtures
            if [ "$1" = "--self-check" ]; then
              if [ -d git-metadata/repository/.git ] && [ -f git-metadata/repository/work.txt ] \\
                 && [ -f git-metadata/worktree/.git ] && [ -f withheld/secret.txt ] \\
                 && [ -f withheld/beside.txt ]; then
                printf '%s\\n' '@LINE@'
                exit 0
              fi
              echo "fixtures missing" >&2
              exit 1
            fi
            echo "pm-exec: usage: pm-exec --self-check" >&2
            exit 64
            """.replace("@LINE@", SELF_CHECK_LINE);

    private static String selfCheckLine() {
        var checks = new StringBuilder();
        for (var check : SelfCheckResult.Check.values()) {
            if (!checks.isEmpty()) {
                checks.append(',');
            }
            var outcome = check == SelfCheckResult.Check.SIGNAL ? SelfCheckResult.Outcome.NOT_APPLICABLE
                    : SelfCheckResult.Outcome.ENFORCED;
            checks.append('"').append(check.wireName()).append("\":\"").append(outcome.wireName()).append('"');
        }
        return "{\"pm_exec\":\"self_check\",\"checks\":{" + checks + "}}";
    }

    /**
     * How the fake launcher behaves.
     *
     * @since 0.1
     */
    public enum Mode {
        /** A new process group, the launch report, then the target: the launcher as it works. */
        REPORT(0),
        /** {@link #REPORT}, and a second line naming the raw argument vector the runner passed. */
        REPORT_ARGV(0),
        /** {@link #REPORT}, with a report that states the git metadata of the job's project was made unwritable. */
        REPORT_GIT_METADATA(0),
        /** {@link #REPORT}, with a report that states the launcher's system call filter is applied. */
        REPORT_SECCOMP(0),
        /** A new process group and the target, but no launch report. */
        NO_REPORT(0),
        /** Exit {@code 64} (usage) without a report and without starting the target. */
        EXIT_64(64),
        /** Exit {@code 126} (confinement could not be applied) without a report and without starting the target. */
        EXIT_126(126),
        /** Exit {@code 127} ({@code execve} failed) without a report and without starting the target. */
        EXIT_127(127);

        private final int exitCode;

        Mode(int exitCode) {
            this.exitCode = exitCode;
        }

        /** @return the exit code of the launcher itself; {@code 0} when it starts the target */
        public int exitCode() {
            return exitCode;
        }
    }

    /**
     * Writes the fake launcher to {@code <home>/bin/pm-exec}.
     *
     * @param home the temporary {@code PM_MCP_HOME}
     * @param mode how the launcher behaves
     * @return the home, for a {@link PmExecLauncher}
     * @throws IOException if the launcher cannot be written
     */
    public static Path install(Path home, Mode mode) throws IOException {
        Objects.requireNonNull(mode, "mode");
        return write(home, HEADER + body(mode));
    }

    /**
     * Writes a launcher whose {@code --self-check} mode answers one result line with every check enforced.
     *
     * @param home the temporary {@code PM_MCP_HOME}
     * @return the home, for a {@link ConfinementSelfCheck}
     * @throws IOException if the launcher cannot be written
     */
    public static Path installSelfCheck(Path home) throws IOException {
        return write(home, SELF_CHECK);
    }

    /**
     * Writes a launcher whose {@code --self-check} mode answers the same result line twice.
     *
     * @param home the temporary {@code PM_MCP_HOME}
     * @return the home, for a {@link ConfinementSelfCheck}
     * @throws IOException if the launcher cannot be written
     */
    public static Path installSelfCheckTwice(Path home) throws IOException {
        return write(home, SELF_CHECK_TWICE);
    }

    /**
     * Writes a launcher whose {@code --self-check} mode answers the result line only while the fixture repository, its
     * linked worktree link file and the withheld file beside its readable neighbour exist in the check directory.
     *
     * @param home the temporary {@code PM_MCP_HOME}
     * @return the home, for a {@link ConfinementSelfCheck}
     * @throws IOException if the launcher cannot be written
     */
    public static Path installSelfCheckWithFixtures(Path home) throws IOException {
        return write(home, SELF_CHECK_FIXTURES);
    }

    /**
     * Writes the fake launcher of {@link Mode#REPORT}, with a launch report that names a PID other than the one of the
     * process it starts. A broken or hostile launcher can write such a report, and the runtime must not take the PID it
     * reports for the process it started.
     *
     * @param home         the temporary {@code PM_MCP_HOME}
     * @param reportedPid  the PID the report names, not that of the started process
     * @return the home, for a {@link PmExecLauncher}
     * @throws IOException if the launcher cannot be written
     */
    public static Path installReportingPid(Path home, long reportedPid) throws IOException {
        return write(home, HEADER + body(Mode.REPORT).replace("\"$$\"", Long.toString(reportedPid)));
    }

    private static Path write(Path home, String body) throws IOException {
        var launcher = home.resolve(PmExecLauncher.LAUNCHER);
        Files.createDirectories(launcher.getParent());
        Files.writeString(launcher, body);
        Files.setPosixFilePermissions(launcher, PosixFilePermissions.fromString("rwx------"));
        return home;
    }

    /**
     * @param name the name of a tool of the base system, for example {@code sleep}
     * @return its absolute path in {@code /usr/bin} or {@code /bin}
     * @throws IllegalStateException if neither holds it
     */
    public static Path tool(String name) {
        return TOOL_DIRECTORIES.stream().map(directory -> directory.resolve(name)).filter(Files::isExecutable)
                .findFirst().orElseThrow(() -> new IllegalStateException("No " + name + " in " + TOOL_DIRECTORIES));
    }

    /**
     * Waits until the log of a job started through the fake launcher holds the launch report and at least a number of
     * output lines after it.
     *
     * @param log     the job log
     * @param process the process of the job; its end cuts no wait short, because its output may still be read
     * @param lines   how many output lines to wait for
     * @return the read of the log from offset {@code 0}
     * @throws InterruptedException if the waiting thread is interrupted
     * @throws AssertionError       if the log does not hold them within ten seconds
     */
    public static JobLog.Lines awaitLines(JobLog log, Process process, int lines) throws InterruptedException {
        var deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        JobLog.Read read = null;
        while (System.nanoTime() < deadline) {
            read = log.readLines(0);
            if (read instanceof JobLog.Lines found && found.report() != null && found.lines().size() >= lines) {
                return found;
            }
            // Waits on the process, not a fixed sleep: it returns at once when the process has ended
            process.waitFor(Duration.ofMillis(20));
        }
        throw new AssertionError("The job log holds no launch report and %d lines: %s".formatted(lines, read));
    }

    private static String body(Mode mode) {
        return switch (mode) {
            case REPORT -> REPORT_AND_EXEC.replace("@SETSID@", tool("setsid").toString())
                    .replace("@DATE@", tool("date").toString()).replace("@PID@", "\"$$\"");
            case REPORT_ARGV -> REPORT_ARGV_AND_EXEC.replace("@SETSID@", tool("setsid").toString())
                    .replace("@DATE@", tool("date").toString()).replace("@PID@", "\"$$\"");
            case REPORT_GIT_METADATA -> REPORT_GIT_METADATA_AND_EXEC.replace("@SETSID@", tool("setsid").toString())
                    .replace("@DATE@", tool("date").toString()).replace("@PID@", "\"$$\"");
            case REPORT_SECCOMP -> REPORT_SECCOMP_AND_EXEC.replace("@SETSID@", tool("setsid").toString())
                    .replace("@DATE@", tool("date").toString()).replace("@PID@", "\"$$\"");
            case NO_REPORT -> EXEC.replace("@SETSID@", tool("setsid").toString());
            case EXIT_64, EXIT_126, EXIT_127 -> FAIL.replace("@CODE@", Integer.toString(mode.exitCode()));
        };
    }
}
