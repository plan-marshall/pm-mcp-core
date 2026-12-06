/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.profile.HarnessList.Key;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The harness list and the usage coverage it shows (PM-CLIENT-5, Harness Profiles § Harness Scan, § Tokens, Not Money;
 * State Catalogue § {@code harness.choose}): every harness with its path and version, the coverage its verification
 * recorded for that version, the start context the usage stage measured, and {@code harness_store_unreadable} instead of
 * an empty map where the enrolment store could not be read.
 */
@EnableGeneratorController
@DisplayName("Harness list and usage coverage")
class HarnessListTest {

    // static: the literal 'h-aaa' prefix fixes the order against BBB_ID for every suffix
    private static final String AAA_ID = "h-aaa" + CoreGenerators.lowerCaseWords(2, 4).next();
    // static: the literal 'h-bbb' prefix keeps it after AAA_ID for every suffix
    private static final String BBB_ID = "h-bbb" + CoreGenerators.lowerCaseWords(2, 4).next();
    // static: the install hint is read back as the same value, never against a literal
    private static final String HINT = "install " + Generators.letterStrings(4, 8).next();
    // static: the scan and the coverage key carry it, and OTHER_VERSION is derived to differ
    private static final String VERSION = Generators.integers(1, 9).next() + ".0.0";
    private static final String OTHER_VERSION = VERSION + "-other";

    @Test
    @DisplayName("the missing figures are report figures named in schema order")
    void missingFiguresAreReportFiguresInSchemaOrder() {
        var notAFigure = List.of("cost_usd");
        var outOfOrder = List.of(ProfileStages.REPORT_FIGURES.get(3), ProfileStages.REPORT_FIGURES.get(1));

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new HarnessUsageCoverage(HarnessUsageCoverage.Status.PARTIAL, notAFigure, List.of()),
                        "A figure outside the usage report is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new HarnessUsageCoverage(HarnessUsageCoverage.Status.PARTIAL, outOfOrder, List.of()),
                        "The missing figures are in schema order"));
    }

    @Test
    @DisplayName("an unreadable store is shown instead of an empty map")
    void unreadableStoreShownInsteadOfEmptyMap() {
        var coverage = HarnessUsageCoverage.unreadable();
        var wireName = coverage.status().wireName();
        var unreadableStore = coverage.unreadableStore();
        var missingFigures = coverage.missingFigures();
        var startContext = coverage.startContext();

        assertAll(
                () -> assertEquals("harness_store_unreadable", wireName,
                        "The refusal is the status, not an empty map"),
                () -> assertTrue(unreadableStore, "The coverage reports the unreadable store"),
                () -> assertTrue(missingFigures.isEmpty(), "A refusal names no missing figure"),
                () -> assertTrue(startContext.isEmpty(), "A refusal carries no start context"));
    }

    @Test
    @DisplayName("the list follows the harness id order and marks the default")
    void listFollowsHarnessIdOrderAndMarksTheDefault() {
        var list = HarnessList.of(scan(), Map.of(), false);
        var first = list.entries().getFirst();
        var second = list.entries().get(1);
        var ids = list.harnessIds();
        var preselected = list.preselected().stream().map(HarnessListEntry::harnessId).toList();
        var path = first.executablePath();
        var hint = first.installHint();
        var firstDefault = first.defaultHarness();
        var secondDefault = second.defaultHarness();

        assertAll(
                () -> assertEquals(List.of(AAA_ID, BBB_ID), ids, "The list follows the id order"),
                () -> assertTrue(firstDefault, "The first preselected is the default"),
                () -> assertFalse(secondDefault, "The other entry is not the default"),
                () -> assertEquals("/opt/" + AAA_ID + "/bin/run", path,
                        "A found row carries the path the scan found"),
                () -> assertEquals(HINT, hint, "A row carries the install hint"),
                () -> assertEquals(List.of(AAA_ID, BBB_ID), preselected,
                        "Every supported eligible row is preselected"));
    }

    @Test
    @DisplayName("a harness no verification recorded is not reported")
    void unrecordedHarnessIsNotReported() {
        var recorded = Map.of(new Key(AAA_ID, VERSION), complete());
        var list = HarnessList.of(scan(), recorded, false);
        var recordedStatus = list.entries().getFirst().usage().status();
        var unrecordedStatus = list.entries().get(1).usage().status();

        assertAll(
                () -> assertEquals(HarnessUsageCoverage.Status.COMPLETE, recordedStatus,
                        "The recorded harness shows its coverage"),
                () -> assertEquals(HarnessUsageCoverage.Status.NOT_REPORTED, unrecordedStatus,
                        "A harness without a record is not reported"));
    }

    @Test
    @DisplayName("a coverage recorded for another version is not shown")
    void coverageOfAnotherVersionIsNotShown() {
        var recorded = Map.of(new Key(AAA_ID, OTHER_VERSION),
                complete());
        var list = HarnessList.of(scan(), recorded, false);
        var status = list.entries().getFirst().usage().status();

        assertEquals(HarnessUsageCoverage.Status.NOT_REPORTED, status, "Another version's coverage is not shown");
    }

    @Test
    @DisplayName("an unreadable store shows harness_store_unreadable at every entry")
    void unreadableStoreShownAtEveryEntry() {
        var recorded = Map.of(new Key(AAA_ID, VERSION), complete());
        var list = HarnessList.of(scan(), recorded, true);
        var everyRowUnreadable = list.entries().stream().allMatch(entry -> entry.usage().unreadableStore());

        assertTrue(everyRowUnreadable, "Every row shows the store refusal");
    }

    private static HarnessScan scan() {
        return new HarnessScan(List.of(candidate(BBB_ID), candidate(AAA_ID)));
    }

    private static HarnessCandidate candidate(String harnessId) {
        return HarnessCandidate.builder()
                .harnessId(harnessId)
                .displayName("Harness " + harnessId)
                .found(true)
                .version(VERSION)
                .executablePath("/opt/" + harnessId + "/bin/run")
                .supported(true)
                .workerEligible(true)
                .installHint(HINT)
                .build();
    }

    private static HarnessUsageCoverage complete() {
        return new HarnessUsageCoverage(HarnessUsageCoverage.Status.COMPLETE, List.of(), List.of());
    }
}
