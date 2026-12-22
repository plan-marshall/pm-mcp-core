/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The {@code provides} check over an enabled set (Kits § {@code provides}: One Job, One Item): a conflicting switch-on is
 * refused at the registry, project and epic level, a replacement for one level is admitted, the whole set re-checks,
 * and items without {@code provides} and a {@code refines} never conflict. The item ids and provides values are
 * contract fixtures of the check.
 */
@DisplayName("Kit provides check")
class ProvidesCheckTest {

    private static KitItem item(String id, @Nullable String provides, @Nullable String refines) {
        return KitItem.builder().id(id)
                .labels(ItemLabels.builder().ecosystem(KitVocabulary.GENERAL).technologies(Set.of())
                        .concerns(Set.of()).activities(Set.of()).build())
                .provides(provides).refines(refines).build();
    }

    private static Stream<Arguments> conflictingLevels() {
        return Stream.of(
                Arguments.of("registry", item("shipped-java-core", "standards:java", null),
                        item("team-java-core", "standards:java", null), "shipped-java-core"),
                Arguments.of("project", item("testing-practices", "practice:testing", null),
                        item("our-testing", "practice:testing", null), "testing-practices"),
                Arguments.of("epic", item("asciidoc-standards", "standards:asciidoc", null),
                        item("epic-asciidoc", "standards:asciidoc", null), "asciidoc-standards"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("conflictingLevels")
    @DisplayName("a conflicting switch-on is refused at every level naming the other holder")
    void conflictingSwitchOnIsRefusedAtEveryLevel(String level, KitItem holder, KitItem candidate,
            String expectedHolder) {
        var verdict = ProvidesCheck.switchOn(List.of(holder), candidate, Map.of());

        assertAll("the conflicting switch-on at " + level,
                () -> assertFalse(verdict.allowed(), "The conflicting switch-on is refused"),
                () -> assertEquals(ProvidesCheck.PROVIDES_CONFLICT, verdict.reason(),
                        "The refusal reason is provides_conflict"),
                () -> assertEquals(expectedHolder, verdict.conflictValue().orElseThrow().holder(),
                        "The conflict names the other holder"),
                () -> assertEquals(candidate.id(), verdict.conflictValue().orElseThrow().other(),
                        "The conflict names the switching-on item"),
                () -> assertTrue(verdict.conflictValue().orElseThrow().message().contains(expectedHolder),
                        "The refusal message names the other holder"));
    }

    @Test
    @DisplayName("replacing an item, a shipped item included, for one level admits the switch-on")
    void replacementForOneLevelAdmitsTheSwitchOn() {
        var shipped = item("asciidoc-standards", "standards:asciidoc", null);
        var replacement = item("team-asciidoc", "standards:asciidoc", null);
        var replacements = Map.of("asciidoc-standards", "team-asciidoc");

        var allowed = ProvidesCheck.switchOn(List.of(shipped), replacement, replacements);
        var refusedWithoutReplacement = ProvidesCheck.switchOn(List.of(shipped), replacement, Map.of());
        var wholeSet = ProvidesCheck.check(List.of(shipped, replacement), replacements);
        var wholeSetWithoutReplacement = ProvidesCheck.check(List.of(shipped, replacement), Map.of());

        assertAll("the replacement of a shipped item",
                () -> assertTrue(allowed.allowed(), "The replacement switch-on is allowed"),
                () -> assertFalse(refusedWithoutReplacement.allowed(),
                        "The same switch-on is refused without the replacement"),
                () -> assertTrue(wholeSet.isEmpty(), "The re-check admits the replaced whole set"),
                () -> assertEquals(1, wholeSetWithoutReplacement.size(),
                        "Without the replacement the whole set reports one conflict"),
                () -> assertEquals("asciidoc-standards", wholeSetWithoutReplacement.getFirst().holder(),
                        "The whole-set conflict names the existing holder"));
    }

    @Test
    @DisplayName("a whole enabled set re-checked after an item change reports the new conflict")
    void wholeSetRecheckReportsANewConflict() {
        var first = item("first-item", "standards:one", null);
        var second = item("second-item", "standards:two", null);
        var clean = ProvidesCheck.check(List.of(first, second), Map.of());
        var changed = item("second-item", "standards:one", null);
        var conflicts = ProvidesCheck.check(List.of(first, changed), Map.of());

        assertAll("the whole-set re-check",
                () -> assertTrue(clean.isEmpty(), "The unchanged enabled set has no conflict"),
                () -> assertEquals(1, conflicts.size(), "The changed item creates one conflict"),
                () -> assertEquals("first-item", conflicts.getFirst().holder(),
                        "The conflict names the other holder"),
                () -> assertEquals("second-item", conflicts.getFirst().other(),
                        "The conflict names the changed item"));
    }

    @Test
    @DisplayName("a candidate that is itself a replacement key holds no provides at that level")
    void replacementKeyCandidateIsAllowed() {
        var candidate = item("asciidoc-standards", "standards:asciidoc", null);
        var replacement = item("team-asciidoc", "standards:asciidoc", null);
        var replacements = Map.of("asciidoc-standards", "team-asciidoc");

        var verdict = ProvidesCheck.switchOn(List.of(replacement), candidate, replacements);

        assertAll("the replaced candidate",
                () -> assertTrue(verdict.allowed(), "A candidate replaced at the level is allowed"),
                () -> assertTrue(ProvidesCheck.switchOn(List.of(replacement), candidate, Map.of()).conflictValue()
                        .isPresent(), "The same candidate conflicts without the replacement"));
    }

    @Test
    @DisplayName("a diverged or absent replacement does not allow the replaced candidate")
    void divergedReplacementCandidateIsRefused() {
        var shipped = item("shipped-item", "standards:one", null);
        var oldReplacement = item("old-replacement", "standards:two", null);
        var other = item("other-item", "standards:one", null);
        var replacements = Map.of("shipped-item", "old-replacement");

        var diverged = ProvidesCheck.switchOn(List.of(oldReplacement, other), shipped, replacements);
        var absent = ProvidesCheck.switchOn(List.of(other), shipped, Map.of("shipped-item", "absent-replacement"));

        assertAll("the diverged candidate",
                () -> assertFalse(diverged.allowed(), "A diverged replacement does not allow the candidate"),
                () -> assertEquals("other-item", diverged.conflictValue().orElseThrow().holder(),
                        "The diverged candidate conflict names the other holder"),
                () -> assertFalse(absent.allowed(), "An absent replacement does not allow the candidate"),
                () -> assertEquals("other-item", absent.conflictValue().orElseThrow().holder(),
                        "The absent candidate conflict names the other holder"));
    }

    @Test
    @DisplayName("a whole enabled set reports every pair of holders")
    void wholeSetReportsEveryPair() {
        var first = item("alpha-holder", "standards:shared", null);
        var second = item("beta-holder", "standards:shared", null);
        var third = item("gamma-holder", "standards:shared", null);

        var conflicts = ProvidesCheck.check(List.of(first, second, third), Map.of());

        assertAll("the complete pair conflicts",
                () -> assertEquals(3, conflicts.size(), "Three holders produce three conflict pairs"),
                () -> assertTrue(conflicts.stream().anyMatch(conflict -> "alpha-holder".equals(conflict.holder())
                        && "beta-holder".equals(conflict.other())), "The first pair is reported"),
                () -> assertTrue(conflicts.stream().anyMatch(conflict -> "alpha-holder".equals(conflict.holder())
                        && "gamma-holder".equals(conflict.other())), "The second pair is reported"),
                () -> assertTrue(conflicts.stream().anyMatch(conflict -> "beta-holder".equals(conflict.holder())
                        && "gamma-holder".equals(conflict.other())), "The third pair is reported"));
    }

    @Test
    @DisplayName("a whole enabled set sorts all conflict pairs by holder and other item id")
    void wholeSetSortsConflicts() {
        var alpha = item("alpha-holder", "standards:one", null);
        var bravo = item("bravo-holder", "standards:two", null);
        var charlie = item("charlie-holder", "standards:one", null);
        var delta = item("delta-holder", "standards:one", null);
        var echo = item("echo-holder", "standards:two", null);

        var conflicts = ProvidesCheck.check(List.of(alpha, bravo, charlie, delta, echo), Map.of());
        var pairs = conflicts.stream().map(conflict -> conflict.holder() + "/" + conflict.other()).toList();

        assertAll("the sorted conflict pairs",
                () -> assertEquals(4, conflicts.size(), "Two provides groups produce four pairs"),
                () -> assertEquals(List.of("alpha-holder/charlie-holder", "alpha-holder/delta-holder",
                                "bravo-holder/echo-holder", "charlie-holder/delta-holder"), pairs,
                        "The pairs sort by holder and other item id"));
    }

    @Test
    @DisplayName("an old replacement does not suppress a holder after the jobs diverged")
    void oldReplacementDoesNotSuppressADivergedHolder() {
        var shipped = item("shipped-item", "standards:one", null);
        var oldReplacement = item("old-replacement", "standards:two", null);
        var other = item("other-item", "standards:one", null);

        var conflicts = ProvidesCheck.check(List.of(shipped, oldReplacement, other),
                Map.of("shipped-item", "old-replacement"));

        assertAll("the diverged replacement",
                () -> assertEquals(1, conflicts.size(), "The diverged mapping no longer suppresses the holder"),
                () -> assertTrue(conflicts.stream().anyMatch(conflict -> "shipped-item".equals(conflict.holder())
                                || "shipped-item".equals(conflict.other())),
                        "The conflict names the no-longer-suppressed holder"));
    }

    @Test
    @DisplayName("items without provides and a refines never conflict")
    void itemsWithoutProvidesAndRefinesNeverConflict() {
        var plainOne = KitItem.builder().id("plain-one").labels(item("x", null, null).labels()).build();
        var plainTwo = KitItem.builder().id("plain-two").labels(item("y", null, null).labels()).build();
        var base = item("testing-practices", "practice:testing", null);
        var refined = item("junit-standards", "standards:junit", "practice:testing");

        assertAll("the non-conflicting controls",
                () -> assertTrue(ProvidesCheck.check(List.of(plainOne, plainTwo), Map.of()).isEmpty(),
                        "Items without provides are never in conflict"),
                () -> assertTrue(ProvidesCheck.switchOn(List.of(plainOne), plainTwo, Map.of()).allowed(),
                        "Switching on an item without provides is allowed"),
                () -> assertTrue(ProvidesCheck.check(List.of(base, refined), Map.of()).isEmpty(),
                        "A refining item never conflicts with its refined target"),
                () -> assertTrue(ProvidesCheck.switchOn(List.of(base), refined, Map.of()).allowed(),
                        "Switching on a refining item is allowed"));
    }
}
