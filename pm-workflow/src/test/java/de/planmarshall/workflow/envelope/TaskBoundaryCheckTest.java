/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.envelope;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.PlanTaskRecord.Profile;
import de.planmarshall.core.store.ProtectedDiffAcceptance;
import de.planmarshall.workflow.envelope.TaskBoundaryCheck.EmptyDiff;
import de.planmarshall.workflow.envelope.TaskBoundaryCheck.FootprintViolation;
import de.planmarshall.workflow.envelope.TaskBoundaryCheck.Inputs;
import de.planmarshall.workflow.envelope.TaskBoundaryCheck.Kind;
import de.planmarshall.workflow.envelope.TaskBoundaryCheck.SnapshotUnavailable;
import de.planmarshall.workflow.envelope.TaskBoundaryCheck.Within;
import de.planmarshall.workflow.task.TaskRefusal;

/**
 * The non-empty-diff and boundary check of a task submit (PM-WF-11, PM-IMPL-7): the refused empty diff and its
 * read-only exemption, the three boundary breaches and the unaccepted protected path with their paths, and the path
 * beyond the declared intents that is no breach.
 */
@EnableGeneratorController
@DisplayName("Task boundary check")
@SuppressWarnings("java:S5778") // the lambdas name the refused call; hoisting its arguments hides the case
class TaskBoundaryCheckTest {

    // A protected path of the matcher's golden table, and the grammar of a diff digest.
    private static final String PROTECTED = "lefthook.yml";
    private static final String DIFF = "d".repeat(64);

    private String changed;
    private String breach;

    @BeforeEach
    void drawData() {
        var name = Generators.letterStrings(3, 10).next();
        changed = "module/" + name + ".java";
        breach = "outside/" + name + ".txt";
    }

    @ParameterizedTest(name = "profile {0}")
    @EnumSource(value = Profile.class, mode = EnumSource.Mode.EXCLUDE, names = "VERIFICATION")
    @DisplayName("an empty diff of a task that must change something is refused as invalid_link_args / empty_diff")
    void emptyDiffIsRefused(Profile profile) {
        var verdict = TaskBoundaryCheck.check(Inputs.builder().profile(profile).changedPaths(List.of()).build());

        var empty = assertInstanceOf(EmptyDiff.class, verdict, "An empty diff is refused");
        assertAll("The refusal",
                () -> assertEquals(TaskRefusal.INVALID_LINK_ARGS, empty.refusal(),
                        "The refusal is invalid_link_args"),
                // The detail is the contract of the refusal.
                () -> assertEquals("empty_diff", empty.detail(), "The detail names the empty diff"));
    }

    @Test
    @DisplayName("the read-only profile is exempt from the empty-diff refusal, and a non-empty diff is within")
    void readOnlyProfileIsExempt() {
        var readOnly = TaskBoundaryCheck.check(
                Inputs.builder().profile(Profile.VERIFICATION).changedPaths(List.of()).build());
        var nonEmpty = TaskBoundaryCheck.check(
                Inputs.builder().profile(Profile.IMPLEMENTATION).changedPaths(List.of(changed)).build());

        assertAll("The accepted submits",
                () -> assertInstanceOf(Within.class, readOnly, "A read-only task may change nothing"),
                () -> assertInstanceOf(Within.class, nonEmpty,
                        "A path beyond the declared intents is no breach"));
    }

    @Test
    @DisplayName("a path outside the worktree raises footprint_violation with that path")
    void outsideWorktreeBreaches() {
        var verdict = TaskBoundaryCheck.check(Inputs.builder().profile(Profile.IMPLEMENTATION)
                .changedPaths(List.of(changed)).outsideWorktree(List.of(breach)).build());

        var violation = assertInstanceOf(FootprintViolation.class, verdict, "The outside path breaches");
        assertAll("The breach",
                // The condition name is the contract.
                () -> assertEquals("footprint_violation", violation.condition(), "The condition is raised"),
                () -> assertEquals(Kind.BOUNDARY, violation.kind(), "The breach is a boundary breach"),
                () -> assertEquals(List.of(breach), violation.breachingPaths(), "The breaching path is named"));
    }

    @Test
    @DisplayName("a main-checkout path where no job is confined raises footprint_violation with that path")
    void mainCheckoutBreaches() {
        var verdict = TaskBoundaryCheck.check(Inputs.builder().profile(Profile.IMPLEMENTATION)
                .changedPaths(List.of(changed)).mainCheckoutBreaches(List.of(breach)).build());

        assertEquals(List.of(breach),
                assertInstanceOf(FootprintViolation.class, verdict, "The main checkout path breaches")
                        .breachingPaths(),
                "The main checkout path is named");
    }

    @Test
    @DisplayName("a changed pinned build file raises footprint_violation with that file")
    void pinnedFileBreaches() {
        var verdict = TaskBoundaryCheck.check(Inputs.builder().profile(Profile.IMPLEMENTATION)
                .changedPaths(List.of(changed)).pinnedFilesChanged(List.of(breach)).build());

        assertEquals(List.of(breach),
                assertInstanceOf(FootprintViolation.class, verdict, "The pinned file breaches").breachingPaths(),
                "The pinned file is named");
    }

    @Test
    @DisplayName("an unaccepted protected path raises footprint_violation of kind protected_path with its diff")
    void protectedPathBreaches() {
        var verdict = TaskBoundaryCheck.check(Inputs.builder().profile(Profile.IMPLEMENTATION)
                .changedPaths(List.of(changed, PROTECTED)).outsideWorktree(List.of(breach))
                .changedPathDiffs(Map.of(PROTECTED, DIFF)).build());

        var violation = assertInstanceOf(FootprintViolation.class, verdict, "The protected path breaches");
        assertAll("The protected breach",
                () -> assertEquals(Kind.PROTECTED_PATH, violation.kind(), "A protected path decides the kind"),
                // The wire name is the contract of the commit's footprint check.
                () -> assertEquals("protected_path", violation.kind().wireName(), "The kind has its wire name"),
                () -> assertEquals(List.of(PROTECTED, breach), violation.breachingPaths(),
                        "Both breaching paths are named, sorted"),
                () -> assertEquals(Map.of(PROTECTED, DIFF), violation.protectedPathDiffs(),
                        "The protected path carries its diff digest"));
    }

    @Test
    @DisplayName("a protected path is accepted only for its own path and current diff")
    void protectedPathAcceptedForItsCurrentDiff() {
        var inputs = Inputs.builder().profile(Profile.IMPLEMENTATION).changedPaths(List.of(PROTECTED))
                .changedPathDiffs(Map.of(PROTECTED, DIFF));

        var accepted = TaskBoundaryCheck.check(
                inputs.acceptedProtectedDiffs(List.of(new ProtectedDiffAcceptance(PROTECTED, DIFF))).build());
        var otherDiff = TaskBoundaryCheck.check(inputs
                .acceptedProtectedDiffs(List.of(new ProtectedDiffAcceptance(PROTECTED, "e".repeat(64)))).build());

        assertAll("The acceptance",
                () -> assertInstanceOf(Within.class, accepted, "The accepted current diff is no breach"),
                () -> assertInstanceOf(FootprintViolation.class, otherDiff,
                        "An acceptance of another diff does not hold"));
    }

    @Test
    @DisplayName("an own snapshot that could not be taken is indeterminate; an observed breach still raises")
    void ownSnapshotUnavailable() {
        var unjudged = TaskBoundaryCheck.check(Inputs.builder().profile(Profile.IMPLEMENTATION).build());
        var breached = TaskBoundaryCheck.check(
                Inputs.builder().profile(Profile.IMPLEMENTATION).outsideWorktree(List.of(breach)).build());

        assertAll("Without the task's own snapshot",
                () -> assertInstanceOf(SnapshotUnavailable.class, unjudged,
                        "An unseen task is never within its boundary"),
                // The reason is the contract of the indeterminate submit.
                () -> assertEquals("snapshot_unavailable", SnapshotUnavailable.REASON,
                        "The verdict has its reason code"),
                () -> assertEquals(Kind.BOUNDARY,
                        assertInstanceOf(FootprintViolation.class, breached, "The observed breach raises").kind(),
                        "The observed breach is a boundary breach"));
    }

    @Test
    @DisplayName("unknown changed paths with an own snapshot judge the protected paths over every path of it")
    void predecessorUnavailableJudgesEveryOwnPath() {
        var inputs = Inputs.builder().profile(Profile.IMPLEMENTATION).changedPathDiffs(Map.of(PROTECTED, DIFF));

        var breached = TaskBoundaryCheck.check(inputs.snapshotPaths(List.of(changed, PROTECTED)).build());
        var accepted = TaskBoundaryCheck.check(inputs.snapshotPaths(List.of(changed, PROTECTED))
                .acceptedProtectedDiffs(List.of(new ProtectedDiffAcceptance(PROTECTED, DIFF))).build());
        var nothingProtected = TaskBoundaryCheck.check(inputs.acceptedProtectedDiffs(List.of())
                .snapshotPaths(List.of(changed)).build());
        var emptySnapshot = TaskBoundaryCheck.check(inputs.snapshotPaths(List.of()).build());

        assertAll("The task's own paths",
                () -> assertEquals(List.of(PROTECTED),
                        assertInstanceOf(FootprintViolation.class, breached,
                                "An unaccepted protected path is refused").breachingPaths(),
                        "The protected path of the snapshot is named"),
                () -> assertInstanceOf(Within.class, accepted, "The accepted diff is no breach"),
                () -> assertInstanceOf(Within.class, nothingProtected, "No protected path is no breach"),
                () -> assertInstanceOf(Within.class, emptySnapshot,
                        "An unmeasured diff is not judged as empty"));
    }

    @Test
    @DisplayName("a violation names its paths, and exactly a protected-path breach names protected diffs")
    void violationInvariants() {
        var diffs = new TreeMap<>(Map.of(PROTECTED, DIFF));

        assertAll("The violation refuses",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new FootprintViolation(Kind.BOUNDARY, List.of(), new TreeMap<>()),
                        "A violation names a breaching path"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new FootprintViolation(Kind.BOUNDARY, List.of(PROTECTED), diffs),
                        "A boundary breach names no protected diff"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new FootprintViolation(Kind.PROTECTED_PATH, List.of(breach), diffs),
                        "A protected diff names a breaching path"),
                () -> assertTrue(new FootprintViolation(Kind.BOUNDARY, List.of(breach), new TreeMap<>())
                        .protectedPathDiffs().isEmpty(), "A boundary breach holds no protected diff"));
    }
}
