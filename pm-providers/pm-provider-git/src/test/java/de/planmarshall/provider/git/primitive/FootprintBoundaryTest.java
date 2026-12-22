/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git.primitive;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.ProtectedDiffAcceptance;
import de.planmarshall.core.store.ProtectedPaths.AdmittedServerFile;
import de.planmarshall.core.store.ScopeType;
import de.planmarshall.provider.git.primitive.FootprintBoundary.Kind;
import de.planmarshall.provider.git.primitive.FootprintBoundary.ProtectedPathInputs;
import de.planmarshall.provider.git.primitive.FootprintBoundary.Violated;
import de.planmarshall.provider.git.primitive.FootprintBoundary.Within;
import de.planmarshall.provider.git.primitive.StagingSets.StagingSet;

/**
 * The footprint check before anything is staged: the staging set's outside paths, the site's pinned-file and
 * main-checkout breaches, and the protected paths for a plan's commit, with the offending files bounded to fifty names.
 * A protected path breaches unless an accepted diff covers exactly its current diff; an epic commit of
 * {@code .marshall/epics/**} and a workspace commit of {@code .marshall/config/**} are never such a breach.
 */
@EnableGeneratorController
@DisplayName("FootprintBoundary")
class FootprintBoundaryTest {

    private final TypedGenerator<String> names = Generators.letterStrings(1, 16);

    private final TypedGenerator<String> digests = Generators.letterStrings(8, 24);

    @Test
    @DisplayName("nothing outside and no breach is within the boundary")
    void within() {
        var set = new StagingSet(new TreeSet<>(Set.of(names.next())), new TreeSet<>());

        assertInstanceOf(Within.class,
                FootprintBoundary.check(set, List.of(), List.of(), ScopeType.PLAN, ProtectedPathInputs.none()),
                "A clean footprint is within the boundary");
    }

    @Test
    @DisplayName("each of the three halves breaks the boundary, offenders sorted and named once")
    void eachHalfBreaksTheBoundary() {
        var outside = "z-" + names.next();
        var pinned = "m-" + names.next();
        var mainCheckout = "a-" + names.next();
        var set = new StagingSet(new TreeSet<>(), new TreeSet<>(Set.of(outside)));

        var verdict = FootprintBoundary.check(set, List.of(pinned, outside), List.of(mainCheckout), ScopeType.PLAN,
                ProtectedPathInputs.none());

        var violated = assertInstanceOf(Violated.class, verdict, "A breach violates the boundary");
        assertAll("offending files",
                () -> assertEquals(List.of(mainCheckout, pinned, outside), violated.offendingFiles(),
                        "Offenders are sorted and named once"),
                () -> assertEquals(3, violated.offendingCount(), "The count names every offender"),
                () -> assertEquals(Kind.BOUNDARY, violated.kind(), "The breach kind is boundary"),
                () -> assertEquals(Map.of(), violated.protectedPathDiffs(), "No protected diff is named here"));
    }

    @Test
    @DisplayName("a pinned-file breach alone breaks the boundary with nothing outside")
    void pinnedFileAloneBreaksTheBoundary() {
        var pinned = names.next();
        var set = new StagingSet(new TreeSet<>(Set.of(names.next())), new TreeSet<>());

        var verdict = FootprintBoundary.check(set, List.of(pinned), List.of(), ScopeType.PLAN,
                ProtectedPathInputs.none());

        var violated = assertInstanceOf(Violated.class, verdict, "A pinned-file breach violates the boundary");
        assertAll("pinned-file offender",
                () -> assertEquals(List.of(pinned), violated.offendingFiles(), "The pinned file is the offender"),
                () -> assertEquals(1, violated.offendingCount(), "The count names the one pinned file"));
    }

    @Test
    @DisplayName("a main-checkout breach alone breaks the boundary with nothing outside")
    void mainCheckoutAloneBreaksTheBoundary() {
        var mainCheckout = names.next();
        var set = new StagingSet(new TreeSet<>(Set.of(names.next())), new TreeSet<>());

        var verdict = FootprintBoundary.check(set, List.of(), List.of(mainCheckout), ScopeType.PLAN,
                ProtectedPathInputs.none());

        var violated = assertInstanceOf(Violated.class, verdict, "A main-checkout breach violates the boundary");
        assertAll("main-checkout offender",
                () -> assertEquals(List.of(mainCheckout), violated.offendingFiles(),
                        "The main-checkout path is the offender"),
                () -> assertEquals(1, violated.offendingCount(), "The count names the one main-checkout path"));
    }

    @Test
    @DisplayName("more than fifty offenders are bounded to fifty names with the total count")
    void offendersAreBounded() {
        var outside = new TreeSet<String>();
        IntStream.range(0, 60).forEach(index -> outside.add("f%03d-%s".formatted(index, names.next())));
        var set = new StagingSet(new TreeSet<>(), outside);

        var violated = assertInstanceOf(Violated.class,
                FootprintBoundary.check(set, List.of(), List.of(), ScopeType.PLAN, ProtectedPathInputs.none()),
                "Sixty outside paths violate the boundary");

        assertAll("bounded offenders",
                () -> assertEquals(outside.stream().limit(FootprintBoundary.OFFENDING_FILES_LIMIT).toList(),
                        violated.offendingFiles(), "The first fifty offenders are named"),
                () -> assertEquals(60, violated.offendingCount(), "The count names all sixty offenders"));
    }

    @Test
    @DisplayName("a protected path of a plan's commit is a protected_path breach with its diff digest")
    void protectedPathBlocksPlanCommit() {
        var path = ".github/workflows/ci.yml";
        var digest = digests.next();

        var verdict = FootprintBoundary.check(cleanSet(), List.of(), List.of(), ScopeType.PLAN,
                inputs(Map.of(path, digest), Map.of(path, digests.next()), List.of(), null, List.of()));

        var violated = assertInstanceOf(Violated.class, verdict, "A protected path violates the boundary");
        assertAll("Protected path breach",
                () -> assertEquals(Kind.PROTECTED_PATH, violated.kind(), "The breach kind is protected_path"),
                () -> assertEquals(List.of(path), violated.offendingFiles(), "The protected path is the offender"),
                () -> assertEquals(1, violated.offendingCount(), "The count names the protected path"),
                () -> assertEquals(Map.of(path, digest), violated.protectedPathDiffs(),
                        "The diff digest travels in the breach"));
    }

    @Test
    @DisplayName("the same protected path with its accepted diff passes the check")
    void acceptedProtectedDiffPasses() {
        var path = ".github/workflows/ci.yml";
        var digest = digests.next();

        var verdict = FootprintBoundary.check(cleanSet(), List.of(), List.of(), ScopeType.PLAN,
                inputs(Map.of(path, digest), Map.of(path, digests.next()),
                        List.of(new ProtectedDiffAcceptance(path, digest)), null, List.of()));

        assertInstanceOf(Within.class, verdict, "The accepted diff is within the boundary");
    }

    @Test
    @DisplayName("an acceptance of another path with the same diff digest accepts nothing")
    void acceptanceOfAnotherPathWithTheSameDigestDoesNotAccept() {
        var path = ".github/workflows/ci.yml";
        var otherPath = ".claude/settings.json";
        var digest = digests.next();

        var verdict = FootprintBoundary.check(cleanSet(), List.of(), List.of(), ScopeType.PLAN,
                inputs(Map.of(path, digest), Map.of(path, digests.next()),
                        List.of(new ProtectedDiffAcceptance(otherPath, digest)), null, List.of()));

        var violated = assertInstanceOf(Violated.class, verdict, "Another path's acceptance covers nothing");
        assertEquals(Map.of(path, digest), violated.protectedPathDiffs(),
                "The unaccepted path is named with its diff");
    }

    @Test
    @DisplayName("several protected paths with one accepted still raise for the others")
    void oneAcceptedOfSeveralProtectedPathsStillRaisesForTheOthers() {
        var accepted = ".github/workflows/ci.yml";
        var second = ".claude/settings.json";
        var third = ".envrc";
        var digest = digests.next();
        var diffs = Map.of(accepted, digest, second, digests.next(), third, digests.next());

        var verdict = FootprintBoundary.check(cleanSet(), List.of(), List.of(), ScopeType.PLAN,
                inputs(diffs, Map.of(), List.of(new ProtectedDiffAcceptance(accepted, digest)), null, List.of()));

        var violated = assertInstanceOf(Violated.class, verdict, "The unaccepted paths still violate");
        assertAll("One accepted of three",
                () -> assertEquals(List.of(second, third), violated.offendingFiles(),
                        "Only the unaccepted paths are offenders"),
                () -> assertEquals(Map.of(second, diffs.get(second), third, diffs.get(third)),
                        violated.protectedPathDiffs(), "Each unaccepted path carries its own diff"),
                () -> assertEquals(Kind.PROTECTED_PATH, violated.kind(), "The breach kind is protected_path"));
    }

    @Test
    @DisplayName("with more than fifty offenders a protected path is named before the boundary offenders")
    void protectedPathIsCutInBeforeBoundaryOffenders() {
        // lefthook.yml sorts after every boundary offender below, so a plain sorted cut would drop it
        var protectedPath = "lefthook.yml";
        var digest = digests.next();
        var outside = new TreeSet<String>();
        IntStream.range(0, 60).forEach(index -> outside.add("a%03d-%s".formatted(index, names.next())));
        var set = new StagingSet(new TreeSet<>(), outside);

        var violated = assertInstanceOf(Violated.class,
                FootprintBoundary.check(set, List.of(), List.of(), ScopeType.PLAN,
                        inputs(Map.of(protectedPath, digest), Map.of(), List.of(), null, List.of())),
                "Sixty boundary offenders and a protected path violate");

        var expected = new TreeSet<>(outside.stream().limit(FootprintBoundary.OFFENDING_FILES_LIMIT - 1L).toList());
        expected.add(protectedPath);
        assertAll("the protected path survives the bound",
                () -> assertEquals(Kind.PROTECTED_PATH, violated.kind(), "The breach kind is protected_path"),
                () -> assertEquals(Map.of(protectedPath, digest), violated.protectedPathDiffs(),
                        "The protected diff is never cut away"),
                () -> assertEquals(List.copyOf(expected), violated.offendingFiles(),
                        "Forty-nine boundary names and the protected path"),
                () -> assertEquals(61, violated.offendingCount(), "The count names all sixty-one offenders"));
    }

    @Test
    @DisplayName("a later different change of an accepted path raises again")
    void differentChangeOfAcceptedPathRaisesAgain() {
        var path = ".github/workflows/ci.yml";
        var accepted = digests.next();
        var changed = accepted + "-later";

        var verdict = FootprintBoundary.check(cleanSet(), List.of(), List.of(), ScopeType.PLAN,
                inputs(Map.of(path, changed), Map.of(path, digests.next()),
                        List.of(new ProtectedDiffAcceptance(path, accepted)), null, List.of()));

        var violated = assertInstanceOf(Violated.class, verdict, "A changed diff raises the boundary again");
        assertAll("A later different change",
                () -> assertEquals(List.of(path), violated.offendingFiles(), "The protected path is the offender"),
                () -> assertEquals(Map.of(path, changed), violated.protectedPathDiffs(),
                        "The new diff digest is named in the breach"));
    }

    @Test
    @DisplayName("an epic commit of epic records and a workspace commit of config pass")
    void scopeRulePassesEpicAndWorkspaceCommits() {
        var epicPath = ".marshall/epics/epic-1.json";
        var workspacePath = ".marshall/config/project.json";
        var epicDigest = digests.next();
        var workspaceDigest = digests.next();
        var epicSet = new StagingSet(new TreeSet<>(Set.of(epicPath)), new TreeSet<>());
        var workspaceSet = new StagingSet(new TreeSet<>(Set.of(workspacePath)), new TreeSet<>());

        var epicVerdict = FootprintBoundary.check(epicSet, List.of(), List.of(), ScopeType.EPIC,
                inputs(Map.of(epicPath, epicDigest), Map.of(epicPath, digests.next()), List.of(), null, List.of()));
        var workspaceVerdict = FootprintBoundary.check(workspaceSet, List.of(), List.of(), ScopeType.WORKSPACE,
                inputs(Map.of(workspacePath, workspaceDigest), Map.of(workspacePath, digests.next()), List.of(), null,
                        List.of()));
        var planVerdict = FootprintBoundary.check(cleanSet(), List.of(), List.of(), ScopeType.PLAN,
                inputs(Map.of(workspacePath, workspaceDigest), Map.of(workspacePath, digests.next()), List.of(), null,
                        List.of()));

        assertAll("The scope rule",
                () -> assertInstanceOf(Within.class, epicVerdict, "An epic commit is never held for a protected path"),
                () -> assertInstanceOf(Within.class, workspaceVerdict,
                        "A workspace commit is never held for a protected path"),
                () -> assertInstanceOf(Violated.class, planVerdict,
                        "The same path is held for a plan commit"));
    }

    @Test
    @DisplayName("the hooks directory and the admitted server-written file reach the check")
    void hooksDirectoryAndAdmittedServerFileReachTheCheck() {
        var directory = "hooks-" + names.next();
        var hookPath = directory + "/pre-commit";
        var hookDigest = digests.next();
        var sanityPath = ".marshall/sanity/dependencies.json";
        var sanityDigest = digests.next();
        var sanityContent = digests.next();
        var admitted = List.of(new AdmittedServerFile(sanityPath, sanityContent));

        var hookVerdict = FootprintBoundary.check(cleanSet(), List.of(), List.of(), ScopeType.PLAN,
                inputs(Map.of(hookPath, hookDigest), Map.of(hookPath, digests.next()), List.of(), directory, List.of()));
        var admittedVerdict = FootprintBoundary.check(cleanSet(), List.of(), List.of(), ScopeType.PLAN,
                inputs(Map.of(sanityPath, sanityDigest), Map.of(sanityPath, sanityContent), List.of(), null,
                        admitted));
        var wrongContentVerdict = FootprintBoundary.check(cleanSet(), List.of(), List.of(), ScopeType.PLAN,
                inputs(Map.of(sanityPath, sanityDigest), Map.of(sanityPath, digests.next()), List.of(), null,
                        admitted));

        assertAll("Hooks directory and admission",
                () -> assertInstanceOf(Violated.class, hookVerdict, "A file below the hooks directory is held"),
                () -> assertInstanceOf(Within.class, admittedVerdict, "The admitted sanity file passes the check"),
                () -> assertInstanceOf(Violated.class, wrongContentVerdict,
                        "A different content of the sanity file is held"));
    }

    @Test
    @DisplayName("a staged protected path missing from the diff map is still held")
    void stagedProtectedPathMissingFromDiffMapIsHeld() {
        var path = ".github/workflows/ci.yml";
        var set = new StagingSet(new TreeSet<>(Set.of(path)), new TreeSet<>());

        var verdict = FootprintBoundary.check(set, List.of(), List.of(), ScopeType.PLAN,
                ProtectedPathInputs.none());

        var violated = assertInstanceOf(Violated.class, verdict, "the omitted protected path still violates");
        assertAll("Missing diff evidence fails closed",
                () -> assertEquals(List.of(path), violated.offendingFiles(),
                        "the staged protected path is the offender"),
                () -> assertEquals(Map.of(path, ""), violated.protectedPathDiffs(),
                        "the missing diff digest is empty evidence"));
    }

    @Test
    @DisplayName("a violation names at least one file and no more than its count")
    void violationInvariants() {
        var none = List.<String>of();
        var one = List.of(names.next());
        var otherPath = names.next();
        var digest = names.next();
        var offender = one.getFirst();
        var outsideDiffs = Map.of(otherPath, digest);
        var boundaryDiffs = Map.of(offender, digest);

        assertAll("violation invariants",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Violated(none, 0, Kind.BOUNDARY, Map.of()),
                        "A violation without offenders is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Violated(one, 0, Kind.BOUNDARY, Map.of()),
                        "A count below the named files is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Violated(one, 1, Kind.PROTECTED_PATH, outsideDiffs),
                        "A diff outside the bounded offenders is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Violated(one, 1, Kind.BOUNDARY, boundaryDiffs),
                        "A boundary breach naming a diff is refused"));
    }

    private static StagingSet cleanSet() {
        return new StagingSet(new TreeSet<>(), new TreeSet<>());
    }

    private static ProtectedPathInputs inputs(Map<String, String> diffs, Map<String, String> contentDigests,
            List<ProtectedDiffAcceptance> accepted, String hooksDirectory, List<AdmittedServerFile> admitted) {
        return ProtectedPathInputs.builder().changedPathDiffs(diffs).changedPathContentDigests(contentDigests)
                .acceptedProtectedDiffs(accepted).effectiveHooksDirectory(hooksDirectory)
                .admittedServerFiles(admitted).build();
    }
}
