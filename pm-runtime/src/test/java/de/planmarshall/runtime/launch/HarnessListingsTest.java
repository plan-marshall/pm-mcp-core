/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.launch;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.profile.HarnessCandidate;
import de.planmarshall.core.profile.HarnessList;
import de.planmarshall.core.profile.HarnessListEntry;
import de.planmarshall.core.profile.HarnessScan;
import de.planmarshall.core.profile.HarnessUsageCoverage;
import de.planmarshall.core.profile.ProfileStages;
import de.planmarshall.runtime.launch.HarnessEnrolment.UsageReport;
import de.planmarshall.runtime.launch.HarnessEnrolment.UsageSource;

/**
 * The bridge from the enrolment store to the harness list (PM-CLIENT-5, Harness Profiles § Tokens, Not Money): a harness
 * the scan found shows the coverage its enrolment recorded for that version, the store's figure names are mapped to the
 * profile schema's, the start context crosses over, and a coverage of another version is never shown.
 */
@EnableGeneratorController
@DisplayName("Harness list from the enrolments")
class HarnessListingsTest {

    private static final String AAA_ID = "h-aaa" + Generators.letterStrings(2, 4).next().toLowerCase(Locale.ROOT);
    private static final String BBB_ID = "h-bbb" + Generators.letterStrings(2, 4).next().toLowerCase(Locale.ROOT);
    private static final String HINT = "install " + Generators.letterStrings(4, 8).next();
    private static final String VERSION = Generators.integers(1, 9).next() + ".0.0";
    private static final String OTHER_VERSION = VERSION + "-other";
    private static final String ORPHAN_ID = "h-zzz" + Generators.letterStrings(2, 4).next().toLowerCase(Locale.ROOT);
    private static final String MODEL = Generators.letterStrings(5, 12).next();
    private static final Long START_TOKENS = Generators.longs(1_000, 9_000).next();

    @Test
    @DisplayName("the enrolment's report becomes the row's coverage")
    void enrolmentReportBecomesTheRowsCoverage() {
        var list = HarnessListings.of(scan(), Map.of(AAA_ID, enrolment(VERSION, complete())), false);

        assertAll(
                () -> assertEquals(HarnessUsageCoverage.Status.COMPLETE, row(list, AAA_ID).usage().status(),
                        "The verified harness shows its recorded coverage"),
                () -> assertEquals(List.of(new ProfileStages.StartContext("writer", MODEL, START_TOKENS)),
                        row(list, AAA_ID).usage().startContext(), "The start context crosses over"),
                () -> assertEquals(HarnessUsageCoverage.Status.NOT_REPORTED, row(list, BBB_ID).usage().status(),
                        "A harness without an enrolment is not reported"));
    }

    @Test
    @DisplayName("a partial report names the missing figure in the schema's vocabulary")
    void partialReportNamesTheMissingFigure() {
        var list = HarnessListings.of(scan(), Map.of(AAA_ID, enrolment(VERSION, partial("input_tokens"))), false);

        assertEquals(List.of("input_tokens"), row(list, AAA_ID).usage().missingFigures(),
                "The store's figure name is mapped back to the profile's");
    }

    @Test
    @DisplayName("a coverage recorded for another version is not shown")
    void coverageOfAnotherVersionIsNotShown() {
        var list = HarnessListings.of(scan(), Map.of(AAA_ID, enrolment(OTHER_VERSION, complete())), false);

        assertEquals(HarnessUsageCoverage.Status.NOT_REPORTED, row(list, AAA_ID).usage().status(),
                "The other version's coverage is not shown");
    }

    @Test
    @DisplayName("an enrolled harness the scan did not find is shown as missing")
    void enrolledHarnessMissingFromTheScanIsShown() {
        var list = HarnessListings.of(scan(), Map.of(ORPHAN_ID, orphan()), false);
        var orphan = list.entries().stream().filter(entry -> ORPHAN_ID.equals(entry.harnessId())).findFirst();

        assertAll(
                () -> assertTrue(orphan.isPresent(), "The enrolled harness stays in the list"),
                () -> assertFalse(orphan.orElseThrow().selectable(), "A harness nothing found is never selectable"),
                () -> assertEquals(VERSION, orphan.orElseThrow().version(), "The row keeps the enrolled version"));
    }

    @Test
    @DisplayName("a missing row keeps the scan's harness-id order")
    void missingRowKeepsTheOrder() {
        var list = HarnessListings.of(scanMissing(AAA_ID), Map.of(AAA_ID, enrolment(VERSION, complete())), false);

        assertEquals(List.of(AAA_ID, BBB_ID), list.harnessIds(), "the rows stay in harness-id order");
    }

    @Test
    @DisplayName("an unreadable store shows the refusal at every row")
    void unreadableStoreShowsTheRefusalAtEveryRow() {
        var list = HarnessListings.of(scan(), Map.of(AAA_ID, enrolment(VERSION, complete())), true);

        assertTrue(list.entries().stream().allMatch(entry -> entry.usage().unreadableStore()),
                "Every row shows the store refusal");
    }

    @Test
    @DisplayName("an accepted self-update drops the report measured on the old build")
    void selfUpdateDropsTheOldReport() {
        var updated = enrolment(VERSION, complete())
                .updated(OTHER_VERSION, "1".repeat(64), Instant.parse("2026-11-13T11:00:00Z"));
        var list = HarnessListings.of(scan(OTHER_VERSION), Map.of(AAA_ID, updated), false);
        var status = row(list, AAA_ID).usage().status();

        assertEquals(HarnessUsageCoverage.Status.NOT_REPORTED, status,
                "The new build shows no report of the old one");
    }

    @Test
    @DisplayName("an enrolled harness whose executable is no longer found is shown as missing")
    void enrolledHarnessNoLongerFoundIsShownAsMissing() {
        var list = HarnessListings.of(scanMissing(AAA_ID), Map.of(AAA_ID, enrolment(VERSION, complete())), false);
        var rows = list.entries().stream().filter(entry -> AAA_ID.equals(entry.harnessId())).toList();

        assertAll(
                () -> assertEquals(1, rows.size(), "The enrolled harness takes exactly one row"),
                () -> assertEquals(VERSION, rows.getFirst().version(), "The row keeps the enrolled version"),
                () -> assertFalse(rows.getFirst().selectable(), "A harness no longer found is not selectable"),
                () -> assertEquals("install the harness again, or remove its enrolment",
                        rows.getFirst().installHint(), "The row offers the removal"));
    }

    @Test
    @DisplayName("the unreadable-status wire name is the launch refusal's code")
    void unreadableStatusNamesTheLaunchRefusal() {
        assertEquals(LaunchRefusal.HARNESS_STORE_UNREADABLE.code(),
                HarnessUsageCoverage.Status.UNREADABLE.wireName(), "The two spellings are one code");
    }

    @Test
    @DisplayName("a report whose every figure is missing reads as not_reported")
    void everyFigureMissingReadsAsNotReported() {
        var list = HarnessListings.of(scan(), Map.of(AAA_ID, enrolment(VERSION, partialEveryFigure())), false);

        assertEquals(HarnessUsageCoverage.Status.NOT_REPORTED, row(list, AAA_ID).usage().status(),
                "A report that names nothing is not reported");
    }

    @Test
    @DisplayName("an accepted self-update keeps a declared report and drops only a verified one")
    void selfUpdateKeepsTheDeclaredReport() {
        var updated = enrolment(VERSION, declared())
                .updated(OTHER_VERSION, "1".repeat(64), Instant.parse("2026-11-13T11:00:00Z"));
        var list = HarnessListings.of(scan(OTHER_VERSION), Map.of(AAA_ID, updated), false);

        assertEquals(HarnessUsageCoverage.Status.COMPLETE, row(list, AAA_ID).usage().status(),
                "The profile's own declaration survives the new build");
    }

    private static HarnessListEntry row(HarnessList list, String harnessId) {
        return list.entries().stream().filter(entry -> entry.harnessId().equals(harnessId)).findFirst().orElseThrow();
    }

    private static HarnessScan scan() {
        return scan(VERSION);
    }

    private static HarnessScan scan(String version) {
        return new HarnessScan(List.of(candidate(AAA_ID, version), candidate(BBB_ID, version)));
    }

    private static HarnessScan scanMissing(String harnessId) {
        return new HarnessScan(List.of(notFoundCandidate(harnessId), candidate(BBB_ID, VERSION)));
    }

    private static HarnessCandidate notFoundCandidate(String harnessId) {
        return HarnessCandidate.builder()
                .harnessId(harnessId)
                .displayName("Harness " + harnessId)
                .found(false)
                .version(null)
                .executablePath(null)
                .supported(false)
                .workerEligible(false)
                .installHint(HINT)
                .build();
    }

    private static HarnessCandidate candidate(String harnessId, String version) {
        return HarnessCandidate.builder()
                .harnessId(harnessId)
                .displayName("Harness " + harnessId)
                .found(true)
                .version(version)
                .executablePath("/opt/" + harnessId + "/bin/run")
                .supported(true)
                .workerEligible(true)
                .installHint(HINT)
                .build();
    }

    private static HarnessEnrolment enrolment(String version, UsageReport report) {
        return enrolment(AAA_ID, version, report);
    }

    private static HarnessEnrolment orphan() {
        return enrolment(ORPHAN_ID, VERSION, complete());
    }

    private static HarnessEnrolment enrolment(String harnessId, String version, UsageReport report) {
        var now = Instant.parse("2026-11-13T10:00:00Z");
        return HarnessEnrolment.builder()
                .harnessId(harnessId)
                .executablePath(Path.of("/opt/" + harnessId + "/bin/run"))
                .sha256("0".repeat(64))
                .version(version)
                .enrolledAt(now)
                .updatedAt(now)
                .usageReport(report)
                .events(Map.of())
                .weights(Map.of())
                .build();
    }

    private static UsageReport complete() {
        return report(figure -> "reported");
    }

    private static UsageReport partial(String missing) {
        return report(figure -> figure.equals(missing) ? "missing" : "reported");
    }

    private static UsageReport partialEveryFigure() {
        return report(figure -> "missing");
    }

    private static UsageReport declared() {
        var figures = new LinkedHashMap<String, String>();
        ProfileStages.REPORT_FIGURES.forEach(figure -> figures.put(figure, "reported"));
        return UsageReport.of(UsageSource.DECLARED, figures, List.of());
    }

    private static UsageReport report(Function<String, String> status) {
        var figures = new LinkedHashMap<String, String>();
        ProfileStages.REPORT_FIGURES.forEach(figure -> figures.put(figure, status.apply(figure)));
        return UsageReport.of(UsageSource.VERIFIED, figures,
                List.of(new UsageReport.StartContext("writer", MODEL, START_TOKENS)));
    }
}
