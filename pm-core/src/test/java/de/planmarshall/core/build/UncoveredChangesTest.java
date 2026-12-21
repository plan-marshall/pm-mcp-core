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

import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.mock;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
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

        var joined = UncoveredChanges.join(report.lineRecords(), changed, false);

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
                SF:src/unchanged.js
                LF:2
                LH:0
                DA:1,0
                DA:2,0
                end_of_record
                """;
        var cobertura = """
                <?xml version="1.0" ?>
                <coverage line-rate="0.5" branch-rate="1.0" version="1.9">
                  <packages>
                    <package name="app">
                      <classes>
                        <class name="Mod" filename="pkg/mod.py" line-rate="0.5" branch-rate="1.0">
                          <lines>
                            <line number="10" hits="1"/>
                            <line number="11" hits="0"/>
                          </lines>
                        </class>
                      </classes>
                    </package>
                  </packages>
                </coverage>
                """;
        var lcovReport = CoverageReportFixtures.reportOf(LcovReportParser.parse(lcov));
        var coberturaReport = CoverageReportFixtures.reportOf(CoberturaReportParser.parse(cobertura));
        var withUncovered = UncoveredChanges.join(lcovReport.lineRecords(),
                ChangedLineSet.of(Map.of("src/app.js", Set.of(5, 6, 7))), false);
        var allCovered = UncoveredChanges.join(lcovReport.lineRecords(),
                ChangedLineSet.of(Map.of("src/app.js", Set.of(5, 7))), false);
        var coberturaJoined = UncoveredChanges.join(coberturaReport.lineRecords(),
                ChangedLineSet.of(Map.of("pkg/mod.py", Set.of(10, 11))), false);

        assertAll(
                () -> assertEquals(Status.DERIVED, withUncovered.status(), "LCOV DA lines yield derived status"),
                () -> assertEquals(List.of(new FileRanges("src/app.js", List.of(new LineRange(6, 6)))),
                        withUncovered.files(), "only changed line 6 is reported as uncovered"),
                () -> assertEquals(Status.DERIVED, allCovered.status(), "covered changed lines still derive cleanly"),
                () -> assertTrue(allCovered.files().isEmpty(), "fully covered changed lines produce empty file list"),
                () -> assertEquals(List.of(new FileRanges("pkg/mod.py", List.of(new LineRange(11, 11)))),
                        coberturaJoined.files(), "Cobertura XML line records join cleanly"));
    }

    @Test
    @DisplayName("reports not_derived with file_not_reported, no_line_data (Istanbul and LCOV), and stale_report")
    void reportsNotDerivedReasons() {
        var istanbul = """
                {
                  "total": {
                    "lines": {"total": 10, "covered": 8, "pct": 80.0},
                    "statements": {"total": 10, "covered": 8, "pct": 80.0},
                    "functions": {"total": 2, "covered": 2, "pct": 100.0},
                    "branches": {"total": 0, "covered": 0, "pct": 100.0}
                  },
                  "src/istanbul.js": {
                    "lines": {"total": 10, "covered": 8, "pct": 80.0},
                    "branches": {"total": 0, "covered": 0, "pct": 100.0}
                  }
                }
                """;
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
        var istanbulReport = CoverageReportFixtures.reportOf(IstanbulSummaryParser.parse(istanbul));
        var noDataReport = CoverageReportFixtures.reportOf(LcovReportParser.parse(lcovNoDa));
        var withDataReport = CoverageReportFixtures.reportOf(LcovReportParser.parse(lcovWithDa));

        var notReported = UncoveredChanges.join(withDataReport.lineRecords(),
                ChangedLineSet.of(Map.of("src/b.js", Set.of(1), "src/missing.js", Set.of(3))), false);
        var istanbulNoLineData = UncoveredChanges.join(
                istanbulReport.lineRecords(), ChangedLineSet.of(Map.of("src/istanbul.js", Set.of(2))), false);
        var noLineData = UncoveredChanges.join(noDataReport.lineRecords(),
                ChangedLineSet.of(Map.of("src/a.js", Set.of(1))), false);
        var stale = UncoveredChanges.join(withDataReport.lineRecords(),
                ChangedLineSet.of(Map.of("src/b.js", Set.of(2))), true);

        assertAll(
                () -> assertEquals(Status.NOT_DERIVED, notReported.status(), "unreported file forces not_derived"),
                () -> assertEquals(NotDerivedReason.FILE_NOT_REPORTED, notReported.reason(),
                        "missing file reports file_not_reported reason"),
                () -> assertEquals(List.of("src/missing.js"), notReported.unresolvedFiles(),
                        "unreported path is named in unresolvedFiles"),
                () -> assertEquals(Status.NOT_DERIVED, istanbulNoLineData.status(),
                        "Istanbul summary forces not_derived status"),
                () -> assertEquals(NotDerivedReason.NO_LINE_DATA, istanbulNoLineData.reason(),
                        "Istanbul summary alone reports no_line_data reason"),
                () -> assertEquals(Status.NOT_DERIVED, noLineData.status(), "SF without DA forces not_derived"),
                () -> assertEquals(NotDerivedReason.NO_LINE_DATA, noLineData.reason(),
                        "reported file without lines reports no_line_data"),
                () -> assertEquals(Status.NOT_DERIVED, stale.status(), "stale report forces not_derived"),
                () -> assertEquals(NotDerivedReason.STALE_REPORT, stale.reason(),
                        "stale report records stale_report reason"));
    }

    @Test
    @DisplayName("pin test: the uncovered-changes join stays linear on a generated large input")
    void largeJoinIsLinear() {
        var lines = new TreeSet<Integer>();
        for (int index = 1; index <= 5_000; index++) {
            lines.add(index);
        }
        var reported = new TreeMap<String, CoverageLineRecords.FileLines>();
        var changed = new TreeMap<String, Set<Integer>>();
        for (int index = 0; index < 2_000; index++) {
            var path = "mod" + index + "/src/main/java/App" + index + ".java";
            reported.put(path, new CoverageLineRecords.FileLines(new TreeSet<>(Set.of(1)),
                    new TreeSet<>(Set.of(1, 2, 3))));
            changed.put(path, Set.of(1, 2, 3));
        }
        var records = new CoverageLineRecords(reported);
        var changedSet = ChangedLineSet.of(changed);

        var joined = assertTimeoutPreemptively(Duration.ofSeconds(2),
                () -> UncoveredChanges.join(records, changedSet, false),
                "the join is linear in the changed paths");

        assertAll("large join",
                () -> assertEquals(Status.DERIVED, joined.status(), "the large join derives its ranges"),
                () -> assertEquals(2_000, joined.files().size(), "every changed source file is joined"));
    }

    @Test
    @DisplayName("pin test: docs/README.md beside README.md stays ambiguous and not derived")
    void readmeAndDocsReadmeStayAmbiguous() {
        var records = new CoverageLineRecords(Map.of("README.md",
                new CoverageLineRecords.FileLines(new TreeSet<>(Set.of(1)), new TreeSet<>(List.of(4)))));
        var changed = ChangedLineSet.of(Map.of("README.md", Set.of(4), "docs/README.md", Set.of(4)));

        var joined = UncoveredChanges.join(records, changed, false);

        assertAll("README sibling paths",
                () -> assertEquals(Status.NOT_DERIVED, joined.status(), "competing README paths fail closed"),
                () -> assertEquals(NotDerivedReason.FILE_NOT_REPORTED, joined.reason(),
                        "the reason is file_not_reported"),
                () -> assertEquals(List.of("README.md", "docs/README.md"), joined.unresolvedFiles(),
                        "both README paths are unresolved"));
    }

    @Test
    @DisplayName("rejects shared suffix match across two distinct changed files and merges aliased paths")
    void rejectsSharedSuffixAndMergesAliasedPaths() {
        var lcov = LcovReportParser.parse("""
                SF:src/app.js
                LF:2
                LH:1
                DA:7,1
                DA:8,0
                end_of_record
                """);
        var report = CoverageReportFixtures.reportOf(lcov);
        var sharedSuffix = UncoveredChanges.join(report.lineRecords(),
                ChangedLineSet.of(Map.of("a/src/app.js", Set.of(7), "b/src/app.js", Set.of(7))), false);
        ChangedLineSet unnormalizedAlias = mock(ChangedLineSet.class);
        expect(unnormalizedAlias.changedLinesByFile()).andReturn(Map.of(
                "src/app.js", new TreeSet<>(Set.of(7)),
                "./src/app.js", new TreeSet<>(Set.of(8))));
        replay(unnormalizedAlias);
        var mergedAlias = UncoveredChanges.join(report.lineRecords(), unnormalizedAlias, false);

        assertAll(
                () -> assertEquals(Status.NOT_DERIVED, sharedSuffix.status(),
                        "shared suffix across two changed files fails closed"),
                () -> assertEquals(NotDerivedReason.FILE_NOT_REPORTED, sharedSuffix.reason(),
                        "ambiguous suffix reports file_not_reported"),
                () -> assertEquals(List.of("a/src/app.js", "b/src/app.js"), sharedSuffix.unresolvedFiles(),
                        "both ambiguous changed files are listed"),
                () -> assertEquals(Status.DERIVED, mergedAlias.status(),
                        "aliased path keys merge rather than overwriting"),
                () -> assertEquals(List.of(new FileRanges("src/app.js", List.of(new LineRange(8, 8)))),
                        mergedAlias.files(), "uncovered line from merged alias key is preserved"));
    }

    @Test
    @DisplayName("joins distinct exact report keys and keeps shared suffix competition ambiguous")
    void joinsDistinctExactKeysAndRejectsSharedSuffixCompetition() {
        var repoRoot = Path.of("/workspace/repo").toAbsolutePath().normalize();
        var rootSlash = repoRoot.toString().replace('\\', '/');
        var bothLcov = LcovReportParser.parse("""
                SF:%s/src/app.js
                LF:2
                LH:1
                DA:7,1
                DA:8,0
                end_of_record
                SF:%s/module/src/app.js
                LF:2
                LH:1
                DA:3,1
                DA:4,0
                end_of_record
                """.formatted(rootSlash, rootSlash));
        var rootOnlyLcov = LcovReportParser.parse("""
                SF:%s/src/app.js
                LF:2
                LH:1
                DA:7,1
                DA:8,0
                end_of_record
                """.formatted(rootSlash));
        var bothReports = CoverageReportFixtures.reportOf(bothLcov).lineRecords();
        var rootOnlyReport = CoverageReportFixtures.reportOf(rootOnlyLcov).lineRecords();
        var bothChanged = Map.<String, Set<Integer>>of(
                "src/app.js", Set.of(8), "module/src/app.js", Set.of(4));

        var distinctExact = UncoveredChanges.join(bothReports, ChangedLineSet.of(bothChanged), repoRoot, false);
        var competing = UncoveredChanges.join(rootOnlyReport, ChangedLineSet.of(bothChanged), repoRoot, false);

        assertAll(
                () -> assertEquals(Status.DERIVED, distinctExact.status(),
                        "distinct exact report keys both resolve"),
                () -> assertEquals(List.of(
                                new FileRanges("module/src/app.js", List.of(new LineRange(4, 4))),
                                new FileRanges("src/app.js", List.of(new LineRange(8, 8)))),
                        distinctExact.files(), "both files keep their uncovered ranges"),
                () -> assertEquals(Status.NOT_DERIVED, competing.status(),
                        "one exact key claimed by two paths is ambiguous"),
                () -> assertEquals(NotDerivedReason.FILE_NOT_REPORTED, competing.reason(),
                        "shared suffix competition reports file_not_reported"),
                () -> assertEquals(List.of("module/src/app.js", "src/app.js"), competing.unresolvedFiles(),
                        "both competing changed paths are listed"));
    }

    @Test
    @DisplayName("matches absolute LCOV and Istanbul keys against repo-relative changed paths when repoRoot is supplied")
    void joinsAbsoluteReportKeysUsingRepoRoot() {
        var repoRoot = Path.of("/workspace/repo").toAbsolutePath().normalize();
        var rootSlash = repoRoot.toString().replace('\\', '/');
        var lcov = LcovReportParser.parse("""
                SF:%s/src/app.js
                LF:2
                LH:1
                DA:4,1
                DA:5,0
                end_of_record
                """.formatted(rootSlash));
        var istanbul = IstanbulSummaryParser.parse("""
                {
                  "total": {
                    "lines": {"total": 2, "covered": 1, "pct": 50.0},
                    "statements": {"total": 2, "covered": 1, "pct": 50.0},
                    "functions": {"total": 1, "covered": 1, "pct": 100.0},
                    "branches": {"total": 0, "covered": 0, "pct": 100.0}
                  },
                  "%s/src/inst.js": {
                    "lines": {"total": 2, "covered": 1, "pct": 50.0},
                    "branches": {"total": 0, "covered": 0, "pct": 100.0}
                  }
                }
                """.formatted(rootSlash));

        var lcovReport = CoverageReportFixtures.reportOf(lcov);
        var istanbulReport = CoverageReportFixtures.reportOf(istanbul);
        var withRoot = UncoveredChanges.join(lcovReport.lineRecords(),
                ChangedLineSet.of(Map.of("src/app.js", Set.of(4, 5))), repoRoot, false);
        var withoutRoot = UncoveredChanges.join(lcovReport.lineRecords(),
                ChangedLineSet.of(Map.of("src/app.js", Set.of(4, 5))), false);
        var wrongRoot = UncoveredChanges.join(lcovReport.lineRecords(),
                ChangedLineSet.of(Map.of("src/app.js", Set.of(4, 5))), Path.of("/other/root"), false);
        var istanbulWithRoot = UncoveredChanges.join(istanbulReport.lineRecords(),
                ChangedLineSet.of(Map.of("src/inst.js", Set.of(1))), repoRoot, false);

        assertAll(
                () -> assertEquals(Status.DERIVED, withRoot.status(), "repoRoot relativizes absolute LCOV keys"),
                () -> assertEquals(List.of(new FileRanges("src/app.js", List.of(new LineRange(5, 5)))),
                        withRoot.files(), "uncovered line is joined cleanly under repoRoot"),
                () -> assertEquals(Status.NOT_DERIVED, withoutRoot.status(),
                        "unrelativized key fails closed without root"),
                () -> assertEquals(NotDerivedReason.FILE_NOT_REPORTED, wrongRoot.reason(),
                        "mismatched repoRoot fails closed"),
                () -> assertEquals(NotDerivedReason.NO_LINE_DATA, istanbulWithRoot.reason(),
                        "relativized Istanbul summary entry resolves to no_line_data"));
    }

    @Test
    @DisplayName("GateFacts.derive defaults uncovered_changes to not_derived with reason not_computed")
    void deriveDefaultsToNotComputed() {
        var facts = GateFacts.derive(List.of("coverage(production)"), List.of(), List.of(), null, Set.of("coverage"));

        assertAll("default uncovered_changes",
                () -> assertEquals(Status.NOT_DERIVED, facts.uncoveredChanges().status(),
                        "the default is not_derived, never a derived empty result"),
                () -> assertEquals(NotDerivedReason.NOT_COMPUTED, facts.uncoveredChanges().reason(),
                        "the default reason is not_computed"),
                () -> assertEquals(UncoveredChanges.notComputed(), facts.uncoveredChanges(),
                        "the default equals the notComputed factory"));
    }

    @Test
    @DisplayName("the join requires a report entry only for production or test source changes")
    void joinRequiresReportOnlyForSourceChanges() {
        var records = new CoverageLineRecords(Map.of(
                "src/App.java",
                new CoverageLineRecords.FileLines(new TreeSet<>(Set.of(7, 8)), new TreeSet<>())), Set.of());
        var withDoc = ChangedLineSet.of(Map.of("src/App.java", Set.of(7), "doc/guide.adoc", Set.of(1)));
        var withUnreportedSource = ChangedLineSet.of(Map.of("src/App.java", Set.of(7), "src/Other.java", Set.of(1)));

        var derived = UncoveredChanges.join(records, withDoc, false,
                path -> path.startsWith("src/") && path.endsWith(".java"));
        var missingSource = UncoveredChanges.join(records, withUnreportedSource, false,
                path -> path.startsWith("src/") && path.endsWith(".java"));

        assertAll("predicate filters required changed files",
                () -> assertEquals(Status.DERIVED, derived.status(),
                        "a doc change beside a covered source change derives"),
                () -> assertTrue(missingSource.status() == Status.NOT_DERIVED
                        && missingSource.reason() == NotDerivedReason.FILE_NOT_REPORTED,
                        "an unreported source file stays file_not_reported"));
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

    @Test
    @DisplayName("merges aliased CoverageLineRecords keys and preserves trailing-whitespace filenames")
    void mergesAliasedCoverageKeysAndPreservesFilenameWhitespace() {
        var mergedRecords = new CoverageLineRecords(Map.of(
                "./src/app.js", new CoverageLineRecords.FileLines(new TreeSet<>(Set.of(1)), new TreeSet<>(Set.of(2))),
                "src/app.js", new CoverageLineRecords.FileLines(new TreeSet<>(Set.of(3)), new TreeSet<>(Set.of(1))),
                "src/space.js ", new CoverageLineRecords.FileLines(new TreeSet<>(), new TreeSet<>(Set.of(4)))), Set.of());
        var joinedMerged = UncoveredChanges.join(mergedRecords,
                ChangedLineSet.of(Map.of("src/app.js", Set.of(1, 2, 3), "src/space.js ", Set.of(4))), false);

        assertAll(
                () -> assertEquals(Status.DERIVED, joinedMerged.status(), "merged aliased keys resolve cleanly"),
                () -> assertEquals(List.of(
                                new FileRanges("src/app.js", List.of(new LineRange(2, 2))),
                                new FileRanges("src/space.js ", List.of(new LineRange(4, 4)))),
                        joinedMerged.files(),
                        "covered wins and trailing space survives"));
    }
}
