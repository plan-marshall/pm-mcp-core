/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import static de.planmarshall.runtime.kit.KitItemFixtures.id;
import static de.planmarshall.runtime.kit.KitItemFixtures.item;
import static de.planmarshall.runtime.kit.KitItemFixtures.shipped;
import static de.planmarshall.runtime.kit.KitItemFixtures.skill;
import static de.planmarshall.runtime.kit.KitItemFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.runtime.kit.ReleaseLookup.Result;

/**
 * The report of {@code kit check} (PM-SKILL-6): per registered item a newer commit or release, or why none is known, and
 * the age of the recorded pin. The outcome names and the failure codes are contracts; the items are generated.
 */
@EnableGeneratorController
@DisplayName("Kit check report")
class KitCheckReportTest {

    private static final Duration AGE = Duration.ofDays(Generators.integers(1, 900).next());

    private static KitRegistry registry(KitItemRecord... items) {
        return KitRegistry.of(KitRegistryCodec.Document.of(List.of(items), List.of(), 3L),
                List.of(shipped(id("z"), "standards:shipped")));
    }

    private static Instant after(KitItemRecord item) {
        return item.recordedAt().plus(AGE);
    }

    private static KitCheckReport.Entry only(KitItemRecord item, Map<String, Result> results) {
        var entries = KitCheckReport.of(registry(item), results, after(item)).entries();
        assertEquals(1, entries.size(), "only the registered item is reported");
        return entries.getFirst();
    }

    @Test
    @DisplayName("a newer release is reported with the age of the recorded pin, and the item keeps its pin")
    void newer() {
        var item = skill(id("a"), KitSourceKind.ARCHIVE);
        var release = "v" + word();

        var entry = only(item, Map.of(item.id(), new Result.Newer(release, AGE)));

        assertAll(
                () -> assertEquals(KitCheckReport.Outcome.NEWER, entry.finding().outcome(), "a newer one is reported"),
                () -> assertEquals(release, entry.finding().newer(), "the newer release is named"),
                () -> assertEquals(AGE, entry.recordedPinAge(), "the age is the one of the lookup"),
                () -> assertEquals(item, entry.item(), "the reported item is unchanged"));
    }

    @Test
    @DisplayName("a newer commit of a git source is reported like a release")
    void newerCommit() {
        var item = skill(id("a"));
        var commit = KitItemFixtures.commit();

        assertEquals(commit, only(item, Map.of(item.id(), new Result.Newer(commit, AGE))).finding().newer(),
                "the newer commit is named");
    }

    @Test
    @DisplayName("no newer release is reported as current, with the age of the recorded pin")
    void none() {
        var item = skill(id("a"), KitSourceKind.ARCHIVE);

        var entry = only(item, Map.of(item.id(), new Result.None(AGE)));

        assertAll(
                () -> assertEquals(KitCheckReport.Finding.current(), entry.finding(), "the item is up to date"),
                () -> assertEquals(AGE, entry.recordedPinAge(), "the age is the one of the lookup"));
    }

    @Test
    @DisplayName("a failed lookup is reported as failed with its code, never as current")
    void failed() {
        var item = skill(id("a"), KitSourceKind.ARCHIVE);
        var failure = new Result.Failed(ReleaseLookup.UNREACHABLE, "the source answered HTTP 503");

        var entry = only(item, Map.of(item.id(), failure));

        assertAll(
                () -> assertEquals(KitCheckReport.Outcome.FAILED, entry.finding().outcome(), "the failure is named"),
                () -> assertEquals(failure, entry.finding().failure(), "the code and detail are kept"),
                () -> assertEquals(AGE, entry.recordedPinAge(), "the age is known without the source"));
    }

    @Test
    @DisplayName("a source recorded with an explicit 'no release URL' is reported as no_release_source")
    void noReleaseSource() {
        var item = skill(id("a"), KitSourceKind.RELEASE_ASSET);

        var entry = only(item, Map.of());

        assertAll(
                () -> assertEquals("no_release_source", entry.finding().outcome().wire(), "the outcome is named"),
                () -> assertEquals(AGE, entry.recordedPinAge(), "the age is reported all the same"));
    }

    @ParameterizedTest
    @EnumSource(value = KitSourceKind.class, names = "RELEASE_ASSET", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("an item nobody looked up is reported as not_looked_up, never as current")
    void notLookedUp(KitSourceKind kind) {
        assertEquals("not_looked_up", only(item(id("a"), kind), Map.of()).finding().outcome().wire(),
                "a missing lookup is no answer");
    }

    @Test
    @DisplayName("every registered item is reported once, by id, a refused one included, and no shipped one")
    void everyItem() {
        var refused = skill(id("b")).toBuilder().status(KitStatus.refused("level_1")).build();
        var other = skill(id("a"));

        var report = KitCheckReport.of(registry(refused, other), Map.of(), Instant.EPOCH);

        assertAll(
                () -> assertEquals(List.of(other, refused),
                        report.entries().stream().map(KitCheckReport.Entry::item).toList(), "the items are in order"),
                () -> assertEquals(Duration.ZERO, report.entries().getFirst().recordedPinAge(),
                        "a clock before the record gives no age"));
    }

    @Test
    @DisplayName("a result for an item that is not registered is a caller's error")
    void unknownItem() {
        var registry = registry(skill(id("a")));
        Map<String, Result> results = Map.of("absent-item", new Result.None(AGE));

        assertThrows(IllegalArgumentException.class, () -> KitCheckReport.of(registry, results, Instant.EPOCH),
                "a foreign result should be refused");
    }
}
