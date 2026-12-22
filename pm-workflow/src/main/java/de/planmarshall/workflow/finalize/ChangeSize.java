/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;

/**
 * The size of a plan's change at one capture of the realized footprint (Store Schemas, The Size of a Plan's Change,
 * {@code #change-size}): the files the diff names, the lines it inserted and deleted, and the commit it measured.
 * <p>
 * The writer is pure. The caller runs {@code git diff --numstat -M <base_ref>...HEAD} in the plan's own worktree and
 * hands its standard output to {@link #fromNumstat(String, String)}; this module reads no git, so the seam that runs the
 * job belongs to the caller (the assembly's job runner, or a {@code GitOperations} read of {@code pm-provider-git},
 * which this module may not depend on). {@link #applyTo(RealizedState)} writes the four members into the {@code realized_state}
 * object of {@code references.json} and leaves every other member of that object — {@code state}, {@code cause},
 * {@code base_ref}, {@code base_commits_behind} and {@code captured_at} — as the capture set them. The record's
 * top-level {@code realized_files}, {@code realized_renames} and {@code captured_changes} are not members of the object
 * and stay untouched.
 * <p>
 * A size is whole or absent: either {@code head} and the three totals are all present, for the state {@code measured},
 * or all four are {@code null}, for {@code unresolved} and {@code not_captured}. {@link #applyTo(RealizedState)}
 * refuses a size that contradicts the state it writes into. The schema permits a measured state without a size; this
 * writer always writes a whole size into a measured state and refuses {@link #unmeasured()} against one. A measured
 * empty diff is a measured zero; an absent size is never written as {@code 0}. Git measures the size, never a
 * worker's report, and a binary file counts as a file and adds no lines.
 *
 * @param head            the full forty-digit commit the size measured; {@code null} while the state is not measured
 * @param filesTotal      the files the diff names, a rename counting once; {@code null} while the state is not measured
 * @param insertionsTotal the lines the diff inserted; {@code null} while the state is not measured
 * @param deletionsTotal  the lines the diff deleted; {@code null} while the state is not measured
 * @since 0.1
 */
public record ChangeSize(
@Nullable String head,
@Nullable Integer filesTotal,
@Nullable Integer insertionsTotal,
@Nullable Integer deletionsTotal) {

    /** The {@code realized_state} member naming the commit the size measured. */
    public static final String MEMBER_HEAD = "head";

    /** The {@code realized_state} member naming the files the diff names. */
    public static final String MEMBER_FILES_TOTAL = "files_total";

    /** The {@code realized_state} member naming the inserted lines. */
    public static final String MEMBER_INSERTIONS_TOTAL = "insertions_total";

    /** The {@code realized_state} member naming the deleted lines. */
    public static final String MEMBER_DELETIONS_TOTAL = "deletions_total";

    /** The {@code realized_state} member the head rule reads. */
    public static final String MEMBER_STATE = "state";

    /** The one state under which a size is shown. */
    public static final String MEASURED_STATE = "measured";

    /** The members {@link #applyTo(RealizedState)} replaces, in the order the schema declares them. */
    public static final List<String> SIZE_MEMBERS = List.of(MEMBER_HEAD, MEMBER_FILES_TOTAL,
            MEMBER_INSERTIONS_TOTAL, MEMBER_DELETIONS_TOTAL);

    /** The schema's pattern for a full commit name. */
    private static final Pattern FULL_SHA = Pattern.compile("^[0-9a-f]{40}$");

    /** The size of a state that carries none; every capture may hand this out instead of {@code null}. */
    private static final ChangeSize UNMEASURED = new ChangeSize(null, null, null, null);

    /**
     * Refuses a size that is neither whole nor absent, a head that is not a full commit name, and a negative total.
     *
     * @throws IllegalArgumentException if the components are partly absent, the head is not forty lowercase hex digits,
     *                                  or a total is negative
     */
    @Builder
    public ChangeSize {
        var present = (head == null ? 0 : 1) + (filesTotal == null ? 0 : 1) + (insertionsTotal == null ? 0 : 1)
                + (deletionsTotal == null ? 0 : 1);
        if (present != 0 && present != SIZE_MEMBERS.size()) {
            throw new IllegalArgumentException("a size is whole or absent");
        }
        if (head != null && !FULL_SHA.matcher(head).matches()) {
            throw new IllegalArgumentException("head is not a full commit name");
        }
        if (negative(filesTotal) || negative(insertionsTotal) || negative(deletionsTotal)) {
            throw new IllegalArgumentException("a size total is negative");
        }
    }

    /**
     * Parses the standard output of {@code git diff --numstat -M <base_ref>...HEAD} into the size it measures.
     * <p>
     * Every non-empty line names one file: its inserted and deleted lines, tab separated, then the path. A binary file
     * is one line {@code -<tab>-} and adds no lines. A rename reported as one line counts as one file. An empty output
     * is the measured size of an unchanged diff, {@code 0} files and no lines, never an absent size. A line ending
     * {@code CRLF} is read like one ending {@code LF}.
     *
     * @param numstat the standard output of the git job
     * @param head    the full commit the job measured
     * @return the measured size
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if a line is not a numstat line or {@code head} is not a full commit name
     * @throws ArithmeticException      if a line total overflows an {@code int}
     */
    public static ChangeSize fromNumstat(String numstat, String head) {
        Objects.requireNonNull(numstat, "numstat");
        Objects.requireNonNull(head, "head");
        var files = 0;
        var insertions = 0;
        var deletions = 0;
        for (var raw : numstat.split("\n", -1)) {
            var line = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;
            if (line.isEmpty()) {
                continue;
            }
            var columns = line.split("\t", 3);
            if (columns.length != 3) {
                throw new IllegalArgumentException("not a numstat line: " + line);
            }
            var added = columns[0];
            var removed = columns[1];
            if ("-".equals(added) != "-".equals(removed)) {
                throw new IllegalArgumentException("a binary size needs both columns: " + line);
            }
            files = Math.addExact(files, 1);
            if (!"-".equals(added)) {
                insertions = Math.addExact(insertions, count(added, line));
                deletions = Math.addExact(deletions, count(removed, line));
            }
        }
        return new ChangeSize(head, files, insertions, deletions);
    }

    /**
     * @return the size of a state that carries none, every member {@code null}
     */
    public static ChangeSize unmeasured() {
        return UNMEASURED;
    }

    /**
     * @return whether the size carries a measurement
     */
    public boolean measured() {
        return head != null;
    }

    /**
     * Writes the size into the typed {@code realized_state}, keeping every other member as the capture set it.
     * <p>
     * The state, its cause, the base reference, the commits the base branch is ahead and the capture instant are
     * kept; the four size members are this size's. The input is not modified.
     *
     * @param realizedState the realized state of the capture
     * @return a new state carrying the size
     * @throws NullPointerException     if {@code realizedState} is {@code null}
     * @throws IllegalArgumentException if this size disagrees with the state
     */
    public RealizedState applyTo(RealizedState realizedState) {
        Objects.requireNonNull(realizedState, "realizedState");
        if ((realizedState.state() == ReferencesRecord.State.MEASURED) != measured()) {
            throw new IllegalArgumentException("the size and the state disagree");
        }
        return RealizedState.builder()
                .state(realizedState.state())
                .cause(realizedState.cause())
                .baseRef(realizedState.baseRef())
                .baseCommitsBehind(realizedState.baseCommitsBehind())
                .capturedAt(realizedState.capturedAt())
                .head(measured() ? head : null)
                .filesTotal(measured() ? filesTotal : null)
                .insertionsTotal(measured() ? insertionsTotal : null)
                .deletionsTotal(measured() ? deletionsTotal : null)
                .build();
    }

    private static boolean negative(@Nullable Integer total) {
        return total != null && total < 0;
    }

    private static int count(String column, String line) {
        try {
            var value = Integer.parseInt(column);
            if (value < 0) {
                throw new IllegalArgumentException("a size total is negative: " + line);
            }
            return value;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("not a numstat count: " + line, exception);
        }
    }
}
