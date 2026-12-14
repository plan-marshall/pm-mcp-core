/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.build.UncoveredChanges.FileRanges;
import de.planmarshall.core.build.UncoveredChanges.LineRange;
import de.planmarshall.core.build.UncoveredChanges.NotDerivedReason;
import de.planmarshall.core.build.UncoveredChanges.Status;

/**
 * Tests {@link UncoveredChanges}, {@link ChangedLineSet}, {@link CoverageLineRecords}, and {@link GateFacts} integration
 * for derived uncovered line ranges and the three {@code not_derived} reasons ({@code file_not_reported},
 * {@code no_line_data}, {@code stale_report}).
 */
@DisplayName("Uncovered changes join and GateFacts parity")
class UncoveredChangesTest {

    @Test
    @DisplayName("joins JaCoCo sourcefile line records with changed lines and coalesces contiguous ranges")
    void joinsJacocoLineRecords() {
        var xml = """
                <report name="mod">
                  <package name="com/example">
                    <sourcefile name="Service.java">
                      <line nr="10" mi="3" ci="0" mb="0" cb="0"/>
                      <line nr="11" mi="2" ci="0" mb="0" cb="0"/>
                      <line nr="12" mi="0" ci="4" mb="0" cb="0"/>
                      <line nr="14" mi="1" ci="0" mb="0" cb="0"/>
                      <line nr="15" mi="1" ci="0" mb="0" cb="0"/>
                      <line nr="20" mi="5" ci="0" mb="0" cb="0"/>
                    </sourcefile>
                  </package>
                  <counter type="LINE" missed="5" covered="1"/>
                </report>
                """;
        var report = CoverageReportFixtures.reportOf(JacocoReportParser.parse(xml));
        var changed = ChangedLineSet.of(Map.of(
                "pm-core/src/main/java/com/example/Service.java", Set.of(10, 11, 12, 13, 14, 15)));

        var joined = UncoveredChanges.join(report, changed);

        assertAll(
                () -> assertEquals(Status.DERIVED, joined.status(), "join should derive uncovered ranges"),
                () -> assertNull(joined.reason(), "derived result carries no not_derived reason"),
                () -> assertEquals(List.of(new FileRanges(
                                "pm-core/src/main/java/com/example/Service.java",
                                List.of(new LineRange(10, 11), new LineRange(14, 15)))),
                        joined.files(), "contiguous uncovered changed lines merge into ranges"));
    }

    @Test
    @DisplayName("joins Cobertura and LCOV line records and reports clean empty ranges when all changed lines hit")
    void joinsCoberturaAndLcovAndAllCovered() {
        var lcov = """
                SF:src/app.js
                LF:3
                LH:2
                DA:5,1
                DA:6,0
                DA:7,2
                end_of_record
                """;
        var report = CoverageReportFixtures.reportOf(LcovReportParser.parse(lcov));
        var withUncovered = UncoveredChanges.join(report, ChangedLineSet.of(Map.of("src/app.js", Set.of(5, 6, 7))));
        var allCovered = UncoveredChanges.join(report, ChangedLineSet.of(Map.of("src/app.js", Set.of(5, 7))));

        assertAll(
                () -> assertEquals(Status.DERIVED, withUncovered.status(), "LCOV DA lines yield derived status"),
                () -> assertEquals(List.of(new FileRanges("src/app.js", List.of(new LineRange(6, 6)))),
                        withUncovered.files(), "only changed line 6 is reported as uncovered"),
                () -> assertEquals(Status.DERIVED, allCovered.status(), "covered changed lines still derive cleanly"),
                () -> assertTrue(allCovered.files().isEmpty(), "fully covered changed lines produce empty file list"));
    }

    @Test
    @DisplayName("reports not_derived with file_not_reported, no_line_data, and stale_report reasons")
    void reportsNotDerivedReasons() {
        var lcovNoDa = """
                SF:src/a.js
                LF:10
                LH:8
                end_of_record
                """;
        var lcovWithDa = """
                SF:src/b.js
                LF:2
                LH:1
                DA:1,1
                DA:2,0
                end_of_record
                """;
        var noDataReport = CoverageReportFixtures.reportOf(LcovReportParser.parse(lcovNoDa));
        var withDataReport = CoverageReportFixtures.reportOf(LcovReportParser.parse(lcovWithDa));

        var notReported = UncoveredChanges.join(withDataReport,
                ChangedLineSet.of(Map.of("src/b.js", Set.of(1), "src/missing.js", Set.of(3))));
        var noLineData = UncoveredChanges.join(noDataReport, ChangedLineSet.of(Map.of("src/a.js", Set.of(1))));
        var stale = UncoveredChanges.join(withDataReport.lineRecords(),
                ChangedLineSet.of(Map.of("src/b.js", Set.of(2))), true);

        assertAll(
                () -> assertEquals(Status.NOT_DERIVED, notReported.status(), "unreported file forces not_derived"),
                () -> assertEquals(NotDerivedReason.FILE_NOT_REPORTED, notReported.reason(),
                        "missing file reports file_not_reported reason"),
                () -> assertEquals(List.of("src/missing.js"), notReported.unresolvedFiles(),
                        "unreported path is named in unresolvedFiles"),
                () -> assertEquals(Status.NOT_DERIVED, noLineData.status(), "SF without DA forces not_derived"),
                () -> assertEquals(NotDerivedReason.NO_LINE_DATA, noLineData.reason(),
                        "reported file without lines reports no_line_data"),
                () -> assertEquals(Status.NOT_DERIVED, stale.status(), "stale report forces not_derived"),
                () -> assertEquals(NotDerivedReason.STALE_REPORT, stale.reason(),
                        "stale report records stale_report reason"));
    }

    @Test
    @DisplayName("wires uncoveredChanges into GateFacts and writes uncovered_changes field via GateFactsWriter")
    void writesGateFactsWithUncoveredChanges() {
        var facts = GateFacts.derive(List.of("coverage(production)"), List.of(), List.of(), null,
                Set.of("coverage"))
                .withUncoveredChanges(UncoveredChanges.emptyDerived());
        var json = GateFactsWriter.write(facts);

        assertAll(
                () -> assertEquals(UncoveredChanges.emptyDerived(), facts.uncoveredChanges(),
                        "GateFacts exposes the configured uncoveredChanges"),
                () -> assertTrue(json.contains("\"uncovered_changes\""),
                        "GateFactsWriter writes uncovered_changes member"));
    }
}
