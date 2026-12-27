/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.findings.Finding.IntroducedBy;
import de.planmarshall.core.findings.FixDiffReader.Answer;
import de.planmarshall.core.findings.FixDiffReader.ChangeKind;
import de.planmarshall.core.findings.FixDiffReader.ChangedFile;
import de.planmarshall.core.findings.FixDiffReader.Failed;
import de.planmarshall.core.findings.FixDiffReader.Hunk;
import de.planmarshall.core.findings.FixDiffReader.Read;
import de.planmarshall.core.findings.FixDiffReader.Unresolved;
import de.planmarshall.core.findings.RemediationFixes.FixCommit;

/**
 * Attributes a located finding to the remediation fix whose lines it stands on (Store Schemas § Fix Attribution,
 * PM-WF-7).
 * <p>
 * The fixes that are ancestors of the finding's {@code raised_at_head} are compared from the latest one back. The lines
 * a fix changed are those its commit wrote against its first parent. The comparison is made at the head the finding was
 * raised at, never at the fix commit: the hunks between the fix and that head move a line behind them by their net
 * count, and a line inside one of them is no longer the fix's. A line is therefore traced back from the head to the fix,
 * which gives the same answer as moving every line of the fix forward.
 * <p>
 * The attribution states a location, not a cause: a finding on a line a fix touched is attributed to that fix also when
 * the defect is older than the fix. Rename detection is off, so the lines of a file that was renamed after the fix belong
 * to the rename. Only the two ends are compared: a rename that was undone before the head does not show, and the lines
 * stay the fix's.
 *
 * @since 0.1
 */
@UtilityClass
public class FixAttribution {

    /** What the comparison of a finding with the plan's fixes gave. */
    public sealed interface Attribution permits Introduced, NotIntroduced, Unread {

        /** @return the fix the finding is attributed to; empty when there is none or it could not be read */
        default Optional<IntroducedBy> introducedBy() {
            return this instanceof Introduced(var fix) ? Optional.of(fix) : Optional.empty();
        }
    }

    /**
     * The finding stands on a line a fix changed.
     *
     * @param fix the latest such fix
     * @since 0.1
     */
    public record Introduced(IntroducedBy fix) implements Attribution {

        /** @throws NullPointerException if the fix is {@code null} */
        public Introduced {
            Objects.requireNonNull(fix, "fix");
        }
    }

    /**
     * The finding stands on no line of a fix, or it has no path or no line to compare.
     *
     * @since 0.1
     */
    public record NotIntroduced() implements Attribution {
    }

    /**
     * A fix that would win over every match found could not be compared, a line of the change ledger that may name
     * one could not be read, or the finding has a path and a line and no {@code raised_at_head} to compare them at.
     * An earlier fix that wrote the line is not taken for the latest one then. The record is filed without an
     * attribution, and the caller reports the detail.
     *
     * @param detail what could not be read
     * @since 0.1
     */
    public record Unread(String detail) implements Attribution {

        /** @throws NullPointerException if the detail is {@code null} */
        public Unread {
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * Compares a finding with the fix commits of its plan.
     *
     * @param finding the finding; one without a {@code file_path} or a {@code line} is not attributed, and one with
     *                both and without a {@code raised_at_head} is unread, because it has a line that a fix may have
     *                written and no head to map it to
     * @param fixes   the fixes of the plan; every row is compared, the latest first, so that the earlier commit of
     *                a round with two commits and a commit of the history before a rebase are found
     * @param git     the port the lines are read through
     * @return the latest fix commit whose lines the finding stands on, that there is none, or that it could not be
     *         read
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Attribution attribute(Finding finding, RemediationFixes fixes, FixDiffReader git) {
        Objects.requireNonNull(finding, "finding");
        Objects.requireNonNull(fixes, "fixes");
        Objects.requireNonNull(git, "git");
        var path = finding.filePath();
        var line = finding.line();
        var head = finding.raisedAtHead();
        if (path == null || line == null) {
            return new NotIntroduced();
        }
        if (head == null) {
            return new Unread("the finding names a line and no raised_at_head to compare it at");
        }
        if (!fixes.complete()) {
            return new Unread("the change ledger holds unreadable lines: " + fixes.unreadableLines());
        }
        var location = new Location(path, line, head);
        for (var fix : fixes.rows().reversed()) {
            var answer = compare(fix, location, git);
            if (!(answer instanceof NotIntroduced)) {
                return answer;
            }
        }
        return new NotIntroduced();
    }

    /** Where a finding was raised. */
    private record Location(String path, int line, String head) {
    }

    private static Attribution compare(FixCommit fix, Location location, FixDiffReader git) {
        var commit = fix.commitSha();
        return switch (git.mergeBase(commit, location.head())) {
            case Read<String>(var base) when base.equals(commit) -> compareLines(fix, location, git);
            case Read<String> _ -> new NotIntroduced();
            // a fix the repository does not hold is no ancestor of the head; a head it does not hold is unread
            case Unresolved<String>(var revision)
            when revision.equals(commit) && !revision.equals(location.head()) -> new NotIntroduced();
            case Unresolved<String>(var revision) -> unresolved(revision);
            case Failed<String>(var detail) -> new Unread(detail);
        };
    }

    private static Attribution compareLines(FixCommit fix, Location location, FixDiffReader git) {
        var paths = List.of(location.path());
        var commit = fix.commitSha();
        return switch (git.diff(commit, location.head(), paths)) {
            case Read<List<ChangedFile>>(var later) -> {
                var line = lineAtFix(location, later);
                yield line.isEmpty() ? new NotIntroduced()
                        : writtenBy(fix, location.path(), line.getAsInt(), git.diff(commit + "^", commit, paths));
            }
            case Unresolved<List<ChangedFile>>(var revision) -> unresolved(revision);
            case Failed<List<ChangedFile>>(var detail) -> new Unread(detail);
        };
    }

    private static Attribution writtenBy(FixCommit fix, String path, int line, Answer<List<ChangedFile>> own) {
        return switch (own) {
            case Read<List<ChangedFile>>(var files) when hunks(files, path).stream()
                    .anyMatch(hunk -> hunk.wrote(line)) -> new Introduced(new IntroducedBy(
                    fix.remediation().remediationClass(), fix.remediation().round(), fix.commitSha()));
            case Read<List<ChangedFile>> _ -> new NotIntroduced();
            case Unresolved<List<ChangedFile>>(var revision) -> unresolved(revision);
            case Failed<List<ChangedFile>>(var detail) -> new Unread(detail);
        };
    }

    private static Unread unresolved(String revision) {
        return new Unread("the revision does not resolve: " + revision);
    }

    /**
     * Traces a line of the head back to the fix commit.
     *
     * @return the line's number at the fix; empty when a later commit wrote the line, or the file has no lines to trace
     */
    private static OptionalInt lineAtFix(Location location, List<ChangedFile> later) {
        if (later.stream().anyMatch(file -> file.path().equals(location.path())
                && (file.binary() || file.changeKind() == ChangeKind.DELETED))) {
            return OptionalInt.empty();
        }
        var line = location.line();
        var moved = 0;
        for (var hunk : hunks(later, location.path())) {
            if (hunk.wrote(line)) {
                return OptionalInt.empty();
            }
            if (hunk.liesBefore(line)) {
                moved += hunk.newCount() - hunk.oldCount();
            }
        }
        return OptionalInt.of(line - moved);
    }

    private static List<Hunk> hunks(List<ChangedFile> files, String path) {
        return files.stream().filter(file -> file.path().equals(path)).flatMap(file -> file.hunks().stream()).toList();
    }
}
