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

import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.GitMetadata;
import de.planmarshall.core.store.JobRecord.Seccomp;
import de.planmarshall.core.store.StrictJson;

/**
 * The launch report of {@code pm-exec} (PM-EXEC-4): the one line holding one JSON object the launcher writes to
 * {@code stderr} right before {@code execve}, so it is the first line of the job log. It names the job PID, which is
 * its process-group id, the process start instant, the confinement applied and the Landlock ABI of the ruleset; a
 * worker's report also names whether the git metadata of its project is unwritable for it.
 * <p>
 * The report of the launcher may also carry its marker {@code pm_exec: launched}, the egress the launcher states, the
 * system call filter {@code seccomp} and {@code no_new_privs}. The marker, the egress and {@code no_new_privs} are
 * accepted and not stored, so the runtime reads the launcher's real output; {@code seccomp} is recorded for the job.
 * <p>
 * Exactly the first line of the log is the report: {@link #read(String)} takes it, and the job's own output is
 * everything after it, byte for byte. A first line of the job's own output that looks like a report stays in the
 * output, because only one line is ever taken. A log whose first line is no report keeps all of its content: the
 * launcher failed before {@code execve}, and with its exit code {@code 64} (usage), {@code 126} (confinement could not
 * be applied) or {@code 127} ({@code execve} failed) that is a launcher failure ({@link #isLauncherFailure(Reading,
 * int)}), whose fate the outcome derivation takes from the exit code. A log the runtime read over its cap reaches this
 * read as the tail read's text — a launch report and its remaining tail — so the output it answers is that text's, not
 * the whole file's.
 *
 * @param pid              the PID of the job, equal to its process-group id
 * @param processStartedAt the start instant of the process
 * @param confinement      the confinement applied to the job
 * @param landlockAbi      the Landlock ABI version of the applied ruleset; {@code null} when none was applied
 * @param gitMetadata      whether the git metadata of the project is unwritable for the job; {@code null} when the
 *                         launcher's report names no such member
 * @param seccomp          whether the launcher's system call filter is applied; {@code null} when the report names no
 *                         such member
 * @since 0.1
 */
@Builder
public record LaunchReport(long pid, Instant processStartedAt, Confinement confinement,
@Nullable Integer landlockAbi, @Nullable GitMetadata gitMetadata, @Nullable Seccomp seccomp) {

    /** The exit codes of the launcher itself: usage, confinement not applied, {@code execve} failed. */
    public static final Set<Integer> LAUNCHER_FAILURE_EXITS = Set.of(64, 126, 127);

    /** The lowest Landlock ABI a ruleset is recorded with; an ABI-2-only ruleset is {@code partial(abi=2)}. */
    static final int MIN_LANDLOCK_ABI = 2;

    /** The lowest Landlock ABI a report may call {@code confined}; below it the level is {@code partial(abi=2)}. */
    static final int MIN_CONFINED_ABI = 3;

    /** The ABI a {@code partial(abi=2)} report names. */
    static final int PARTIAL_ABI = 2;

    /** The egress values the launcher may state; accepted and not stored, the record's value has its own rule. */
    static final Set<String> EGRESS_VALUES = Set.of("enforced", "unenforced", "open");

    private static final String PID_MEMBER = "pid";
    private static final String PROCESS_STARTED_AT = "process_started_at";
    private static final String CONFINEMENT_MEMBER = "confinement";
    private static final String LANDLOCK_ABI = "landlock_abi";
    private static final String GIT_METADATA = "git_metadata";
    private static final String PM_EXEC = "pm_exec";
    private static final String NO_NEW_PRIVS = "no_new_privs";
    private static final String SECCOMP_MEMBER = "seccomp";
    private static final String EGRESS = "egress";
    private static final String LAUNCHED = "launched";
    private static final String UNDECLARED_VALUE = "'%s' has the undeclared value '%s'";

    /**
     * @throws NullPointerException     if the start instant or the confinement is {@code null}
     * @throws IllegalArgumentException if the PID is less than 1
     */
    public LaunchReport {
        if (pid < 1) {
            throw new IllegalArgumentException("pid must be at least 1: " + pid);
        }
        Objects.requireNonNull(processStartedAt, "processStartedAt");
        Objects.requireNonNull(confinement, CONFINEMENT_MEMBER);
        if (confinement == Confinement.CONFINED && (landlockAbi == null || landlockAbi < MIN_CONFINED_ABI)) {
            throw new IllegalArgumentException(
                    "a confined report needs a Landlock ABI of at least " + MIN_CONFINED_ABI + ": " + landlockAbi);
        }
        if (confinement == Confinement.PARTIAL_ABI_2 && (landlockAbi == null || landlockAbi != PARTIAL_ABI)) {
            throw new IllegalArgumentException("a partial(abi=2) report needs the ABI " + PARTIAL_ABI + ": " + landlockAbi);
        }
    }

    /**
     * What reading a job log for its launch report found.
     *
     * @since 0.1
     */
    public sealed interface Reading permits Reported, Unreported {

        /** @return the output of the job: the log after the report, or the log it was given when there is no report */
        String jobOutput();
    }

    /**
     * The first line of the log was the report; it is stripped from the job's output.
     *
     * @param report    the report
     * @param jobOutput the log after the first line
     * @since 0.1
     */
    public record Reported(LaunchReport report, String jobOutput) implements Reading {

        /** @throws NullPointerException if a component is {@code null} */
        public Reported {
            Objects.requireNonNull(report, "report");
            Objects.requireNonNull(jobOutput, "jobOutput");
        }
    }

    /**
     * The log carries no report: it is empty, or its first line does not parse as one. Nothing is stripped.
     *
     * @param detail    why there is no report
     * @param jobOutput the log the read was given, unchanged
     * @since 0.1
     */
    public record Unreported(String detail, String jobOutput) implements Reading {

        /** @throws NullPointerException if a component is {@code null} */
        public Unreported {
            Objects.requireNonNull(detail, "detail");
            Objects.requireNonNull(jobOutput, "jobOutput");
        }
    }

    /**
     * Takes the first line of a job log as the launch report.
     *
     * @param log the job log as the caller holds it, launch report included
     * @return the report and the job's output after it, or why there is no report and the log the read was given
     */
    public static Reading read(String log) {
        Objects.requireNonNull(log, "log");
        var end = log.indexOf('\n');
        if (end < 0) {
            return new Unreported("the log holds no complete first line", log);
        }
        var firstLine = log.substring(0, end);
        try {
            return new Reported(parse(firstLine), log.substring(end + 1));
        } catch (StrictJson.Malformed | IllegalArgumentException e) {
            return new Unreported("the first line is no launch report: " + e.getMessage(), log);
        } catch (IOException e) {
            return new Unreported("the first line is no JSON object: " + e.getMessage(), log);
        }
    }

    /**
     * @param reading  what reading the job log found
     * @param exitCode the exit code of the job's process
     * @return whether the launcher failed before {@code execve}: no report, and one of the launcher's own exit codes
     */
    public static boolean isLauncherFailure(Reading reading, int exitCode) {
        return Objects.requireNonNull(reading, "reading") instanceof Unreported
                && LAUNCHER_FAILURE_EXITS.contains(exitCode);
    }

    private static LaunchReport parse(String line) throws IOException {
        @Nullable Long pid = null;
        @Nullable Instant startedAt = null;
        @Nullable Confinement confinement = null;
        @Nullable Integer landlockAbi = null;
        @Nullable GitMetadata gitMetadata = null;
        @Nullable Seccomp seccomp = null;
        var seen = new HashSet<String>();
        try (var parser = StrictJson.factory().createParser(line)) {
            parser.nextToken();
            StrictJson.requireObject(parser, "launch report");
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = StrictJson.nextField(parser, seen);
                switch (field) {
                    case PID_MEMBER -> pid = StrictJson.integer(parser, field);
                    case PROCESS_STARTED_AT -> startedAt = instant(StrictJson.string(parser, field));
                    case CONFINEMENT_MEMBER -> confinement = confinement(StrictJson.string(parser, field));
                    case LANDLOCK_ABI -> landlockAbi = parser.currentToken() == JsonToken.VALUE_NULL ? null
                            : abi(StrictJson.integer(parser, field));
                    case GIT_METADATA -> gitMetadata = gitMetadata(StrictJson.string(parser, field));
                    case SECCOMP_MEMBER -> seccomp = seccomp(StrictJson.string(parser, field));
                    case EGRESS -> egress(StrictJson.string(parser, field));
                    case PM_EXEC -> launched(StrictJson.string(parser, field));
                    case NO_NEW_PRIVS -> StrictJson.bool(parser, field);
                    default -> throw StrictJson.undeclared(field);
                }
            }
            if (parser.nextToken() != null) {
                throw StrictJson.unreadable("content after the launch report");
            }
        }
        StrictJson.requireFields(seen, "launch report", PID_MEMBER, PROCESS_STARTED_AT, CONFINEMENT_MEMBER,
                LANDLOCK_ABI);
        return new LaunchReport(pid, startedAt, confinement, landlockAbi, gitMetadata, seccomp);
    }

    private static Instant instant(String text) {
        try {
            return Instant.parse(text);
        } catch (DateTimeException e) {
            throw StrictJson.unreadable("'%s' is not an instant: %s".formatted(PROCESS_STARTED_AT, text), e);
        }
    }

    private static int abi(long value) {
        if (value < MIN_LANDLOCK_ABI || value > Integer.MAX_VALUE) {
            throw StrictJson.unreadable("'%s' is no ABI version of an applied ruleset: %d".formatted(LANDLOCK_ABI,
                    value));
        }
        return (int) value;
    }

    private static Confinement confinement(String wireName) {
        return Confinement.fromWireName(wireName)
                .orElseThrow(() -> undeclaredValue(CONFINEMENT_MEMBER, wireName));
    }

    private static GitMetadata gitMetadata(String wireName) {
        return GitMetadata.fromWireName(wireName).orElseThrow(() -> undeclaredValue(GIT_METADATA, wireName));
    }

    private static Seccomp seccomp(String wireName) {
        return Seccomp.fromWireName(wireName).orElseThrow(() -> undeclaredValue(SECCOMP_MEMBER, wireName));
    }

    private static void launched(String marker) {
        if (!LAUNCHED.equals(marker)) {
            throw undeclaredValue(PM_EXEC, marker);
        }
    }

    private static StrictJson.Malformed undeclaredValue(String field, String value) {
        return StrictJson.unreadable(UNDECLARED_VALUE.formatted(field, value));
    }

    /** The report may state the job's egress; it is accepted and not stored, the record's value has its own rule. */
    private static void egress(String wireName) {
        if (!EGRESS_VALUES.contains(wireName)) {
            throw undeclaredValue(EGRESS, wireName);
        }
    }
}
