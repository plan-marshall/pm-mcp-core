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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.spi.ArchivedFindingsReader;
import de.planmarshall.core.spi.ArchivedFindingsReader.Archive;
import de.planmarshall.core.spi.ArchivedFindingsReader.Plan;
import de.planmarshall.core.spi.ArchivedFindingsReader.RoundRecord;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.finalize.SecurityHistory.Entry;
import de.planmarshall.workflow.finalize.SecurityHistory.History;
import org.jspecify.annotations.Nullable;

/**
 * The security history of the security audit task (Phase Workflows § Security Audit Calibration, item 5): the
 * {@code security_audit} findings of the archived plans resolved {@code fixed} on the footprint files, newest first,
 * at most twenty with the remainder counted, the fix commit from the per-round record, an unreadable archive named and
 * an empty history stated as empty.
 */
// File paths, plan ids, finding ids and the unknown commit word are contract literals of these tests.
@EnableGeneratorController
@DisplayName("Security history")
class SecurityHistoryTest {

    private static final Instant AT = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());

    private static String sha() {
        return "%040x".formatted(Generators.longs().next());
    }

    private static String planId(int index) {
        return "plan-" + index + "-" + CoreGenerators.lowerCaseWords(3, 10).next();
    }

    private static String summary(int index) {
        return Generators.letterStrings(5, 12).next() + "-" + index;
    }

    private static String file(String name) {
        return "src/" + name + ".java";
    }

    private static Finding finding(String findingId, Resolution resolution, FindingSourceKind source,
            @Nullable String filePath, @Nullable Integer line, String summary, Instant createdAt) {
        var builder = CoreGenerators.findings().next().toBuilder()
                .findingId(findingId)
                .resolution(resolution)
                .source(source)
                .disposition(null)
                .suppressReason(null)
                .filePath(filePath)
                .line(line)
                .summary(summary)
                .createdAt(createdAt);
        if (source != FindingSourceKind.SECURITY_AUDIT) {
            builder.findingType(null).security(null).submittedSeverity(null);
        }
        return builder.build();
    }

    private static Finding fixed(String findingId, String summary, String filePath, Instant createdAt) {
        return finding(findingId, Resolution.FIXED, FindingSourceKind.SECURITY_AUDIT, filePath,
                Generators.integers(1, 500).next(), summary, createdAt);
    }

    private static ArchivedFindingsReader reader(Archive archive) {
        ArchivedFindingsReader reader = createMock(ArchivedFindingsReader.class);
        expect(reader.readArchive()).andReturn(archive);
        replay(reader);
        return reader;
    }

    @Nested
    @DisplayName("The entry window")
    class EntryWindow {

        @Test
        @DisplayName("more than twenty entries are counted and the newest come first")
        void moreThanTwentyEntriesAreCounted() {
            var planId = planId(0);
            var file = file("App");
            var findings = new ArrayList<Finding>();
            var summaries = new ArrayList<String>();
            for (var index = 0; index < 25; index++) {
                var summary = summary(index);
                summaries.add(summary);
                findings.add(fixed("F-" + index, summary, file, AT.plusSeconds(index)));
            }
            var reader = reader(new Archive(List.of(new Plan(planId, findings.reversed(), List.of())), List.of()));

            var history = SecurityHistory.read(List.of(file), reader);

            assertAll(
                    () -> assertEquals(25, history.total(), "every matching finding is counted"),
                    () -> assertEquals(20, history.entries().size(), "at most twenty entries are handed over"),
                    () -> assertEquals(5, history.remainder(), "the remainder beyond twenty is counted"),
                    () -> assertEquals(summaries.get(24), history.entries().getFirst().summary(),
                            "the newest finding comes first"),
                    () -> assertEquals(summaries.get(5), history.entries().getLast().summary(),
                            "the oldest handed entry closes the window"),
                    () -> assertEquals(5, history.asFacts().get(SecurityHistory.REMAINDER_FACT),
                            "the facts carry the remainder"),
                    () -> assertEquals(20, ((List<?>) history.asFacts().get(SecurityHistory.FACT_NAME)).size(),
                            "the facts carry the twenty entry lines"),
                    () -> assertFalse(history.asFacts().containsKey(SecurityHistory.UNREADABLE_FACT),
                            "a readable archive names no unreadable archive"));
            verify(reader);
        }

        @Test
        @DisplayName("equal creation instants order by plan then finding id")
        void equalInstantsOrderDeterministically() {
            var file = file("App");
            var firstPlan = planId(1);
            var secondPlan = planId(2);
            var s1 = summary(1);
            var s2 = summary(2);
            var s3 = summary(3);
            var s4 = summary(4);
            var findings = List.of(
                    fixed("F-2", s1, file, AT),
                    fixed("F-1", s2, file, AT),
                    fixed("F-3", s3, file, AT));
            var archive = new Archive(List.of(new Plan(secondPlan, findings, List.of()),
                    new Plan(firstPlan, List.of(fixed("F-9", s4, file, AT)), List.of())), List.of());
            var reader = reader(archive);

            var history = SecurityHistory.read(List.of(file), reader);

            assertAll(
                    () -> assertEquals(4, history.entries().size(), "all tied findings are listed"),
                    () -> assertEquals(firstPlan, history.entries().get(0).planId(),
                            "the smaller plan id comes first on a tie"),
                    () -> assertEquals(s2, history.entries().get(1).summary(),
                            "the smaller finding id comes first"),
                    () -> assertEquals(s1, history.entries().get(2).summary(),
                            "the next finding id follows"),
                    () -> assertEquals(s3, history.entries().get(3).summary(),
                            "the largest finding id closes the tie"));
        }
    }

    @Nested
    @DisplayName("The selected findings")
    class Selection {

        @Test
        @DisplayName("only fixed security_audit findings on footprint files enter the history")
        void onlyFixedSecurityAuditFindingsOnFootprintFiles() {
            var footprintFile = file("App");
            var otherFile = file("Other");
            var planId = planId(0);
            var s1 = summary(1);
            var s2 = summary(2);
            var s3 = summary(3);
            var s4 = summary(4);
            var s5 = summary(5);
            var s6 = summary(6);
            var s7 = summary(7);
            var findings = List.of(
                    finding("F-1", Resolution.FIXED, FindingSourceKind.SECURITY_AUDIT, footprintFile, 10,
                            s1, AT.plusSeconds(1)),
                    finding("F-2", Resolution.FIXED, FindingSourceKind.SECURITY_AUDIT, otherFile, 10,
                            s2, AT.plusSeconds(2)),
                    finding("F-3", Resolution.PENDING, FindingSourceKind.SECURITY_AUDIT, footprintFile, 10,
                            s3, AT.plusSeconds(3)),
                    finding("F-4", Resolution.SUPPRESSED, FindingSourceKind.SECURITY_AUDIT, footprintFile, 10,
                            s4, AT.plusSeconds(4)),
                    finding("F-5", Resolution.FIXED, FindingSourceKind.CODE_REVIEW, footprintFile, 10,
                            s5, AT.plusSeconds(5)),
                    finding("F-6", Resolution.FIXED, FindingSourceKind.SECURITY_AUDIT, null, null,
                            s6, AT.plusSeconds(6)),
                    finding("F-7", Resolution.FIXED, FindingSourceKind.SECURITY_AUDIT, footprintFile, null,
                            s7, AT.plusSeconds(7)));
            var reader = reader(new Archive(List.of(new Plan(planId, findings, List.of())), List.of()));

            var history = SecurityHistory.read(List.of(footprintFile), reader);

            assertAll(
                    () -> assertEquals(2, history.total(), "two findings match the selection"),
                    () -> assertEquals(s7, history.entries().getFirst().summary(),
                            "the fixed footprint finding without a line is included"),
                    () -> assertNull(history.entries().getFirst().line(),
                            "a finding without a line carries none"),
                    () -> assertEquals(s1, history.entries().getLast().summary(),
                            "the fixed footprint finding with a line is included"));
            verify(reader);
        }

        @Test
        @DisplayName("repeated ledger records fold to each finding's current version")
        void repeatedLedgerRecordsFoldToCurrentVersion() {
            var footprintFile = file("App");
            var planId = planId(0);
            var pendingSummary = summary(1);
            var firstFixedSummary = summary(2);
            var currentSummary = summary(3);
            var otherSummary = summary(4);
            var findings = List.of(
                    finding("F-1", Resolution.PENDING, FindingSourceKind.SECURITY_AUDIT, footprintFile, 10,
                            pendingSummary, AT.plusSeconds(1)),
                    finding("F-1", Resolution.FIXED, FindingSourceKind.SECURITY_AUDIT, footprintFile, 10,
                            firstFixedSummary, AT.plusSeconds(2)),
                    finding("F-1", Resolution.FIXED, FindingSourceKind.SECURITY_AUDIT, footprintFile, 10,
                            currentSummary, AT.plusSeconds(3)),
                    finding("F-2", Resolution.FIXED, FindingSourceKind.SECURITY_AUDIT, footprintFile, 20,
                            otherSummary, AT));
            var reader = reader(new Archive(List.of(new Plan(planId, findings, List.of())), List.of()));

            var history = SecurityHistory.read(List.of(footprintFile), reader);

            assertAll(
                    () -> assertEquals(2, history.total(), "a repeated finding counts once only"),
                    () -> assertEquals(2, history.entries().size(), "only current versions enter the history"),
                    () -> assertEquals(List.of(currentSummary, otherSummary),
                            history.entries().stream().map(Entry::summary).toList(),
                            "the last record of a finding is current"));
            verify(reader);
        }

        @Test
        @DisplayName("a finding carried by two rounds takes the commit of the round that fixed it")
        void findingCarriedByTwoRoundsTakesTheFixingRound() {
            var firstRoundCommit = sha();
            var fixingRoundCommit = sha();
            var footprintFile = file("App");
            var planId = planId(0);
            var summary = summary(1);
            var findings = List.of(fixed("F-1", summary, footprintFile, AT));
            var rounds = List.of(
                    new RoundRecord(2, List.of("F-1"), fixingRoundCommit),
                    new RoundRecord(1, List.of("F-1"), firstRoundCommit));
            var reader = reader(new Archive(List.of(new Plan(planId, findings, rounds)), List.of()));

            var history = SecurityHistory.read(List.of(footprintFile), reader);

            assertAll(
                    () -> assertEquals(1, history.entries().size(), "the finding is listed once"),
                    () -> assertEquals(fixingRoundCommit, history.entries().getFirst().fixCommit(),
                            "the fixing round's commit is named, not the first round's"));
            verify(reader);
        }

        @Test
        @DisplayName("the fix commit comes from the per-round record and is unknown otherwise")
        void fixCommitComesFromTheRoundRecord() {
            var fixedSha = sha();
            var footprintFile = file("App");
            var planId = planId(0);
            var s1 = summary(1);
            var s2 = summary(2);
            var s3 = summary(3);
            var s4 = summary(4);
            var findings = List.of(
                    fixed("F-1", s1, footprintFile, AT.plusSeconds(1)),
                    fixed("F-2", s2, footprintFile, AT.plusSeconds(2)),
                    fixed("F-3", s3, footprintFile, AT.plusSeconds(3)),
                    fixed("F-4", s4, footprintFile, AT.plusSeconds(4)));
            var rounds = List.of(
                    new RoundRecord(1, List.of("F-1", "F-2"), fixedSha),
                    new RoundRecord(2, List.of("F-3"), null));
            var reader = reader(new Archive(List.of(new Plan(planId, findings, rounds)), List.of()));

            var history = SecurityHistory.read(List.of(footprintFile), reader);

            assertAll(
                    () -> assertEquals(fixedSha, entry(history, s1).fixCommit(),
                            "the fix commit comes from the round record"),
                    () -> assertEquals(fixedSha, entry(history, s2).fixCommit(),
                            "a second finding of the same round shares the commit"),
                    () -> assertNull(entry(history, s3).fixCommit(),
                            "a round record without a commit names none"),
                    () -> assertEquals("unknown", entry(history, s3).fixCommitText(),
                            "a commit-less round record states unknown"),
                    () -> assertEquals("unknown", entry(history, s4).fixCommitText(),
                            "a finding without a round record states unknown"),
                    () -> assertTrue(entry(history, s1).value().contains("fix " + fixedSha),
                            "the rendered entry names the fix commit"),
                    () -> assertTrue(entry(history, s4).value().contains("fix unknown"),
                            "the rendered entry states the unknown commit"));
            verify(reader);
        }

        private static Entry entry(History history, String summary) {
            return history.entries().stream().filter(entry -> entry.summary().equals(summary)).findFirst()
                    .orElseThrow();
        }
    }

    @Nested
    @DisplayName("Unreadable archives and the empty history")
    class ArchiveStates {

        @Test
        @DisplayName("an empty history is stated as empty")
        void emptyHistoryIsStatedAsEmpty() {
            var reader = reader(new Archive(List.of(), List.of()));

            var history = SecurityHistory.read(List.of(file("App")), reader);

            assertAll(
                    () -> assertTrue(history.empty(), "an archive without findings is empty"),
                    () -> assertEquals(0, history.total(), "an empty archive counts zero findings"),
                    () -> assertEquals("empty", history.asFacts().get(SecurityHistory.FACT_NAME),
                            "the facts state the history empty"),
                    () -> assertFalse(history.asFacts().containsKey(SecurityHistory.REMAINDER_FACT),
                            "an empty history carries no remainder"),
                    () -> assertFalse(history.asFacts().containsKey(SecurityHistory.UNREADABLE_FACT),
                            "an empty history names no unreadable archive"));
            verify(reader);
        }

        @Test
        @DisplayName("an unreadable archive is named and never rendered as no history")
        void unreadableArchiveIsNamed() {
            var footprintFile = file("App");
            var unreadableOnly = SecurityHistory.read(List.of(footprintFile),
                    reader(new Archive(List.of(), List.of("archive"))));
            var withEntries = SecurityHistory.read(List.of(footprintFile),
                    reader(new Archive(List.of(new Plan(planId(0),
                                    List.of(fixed("F-1", summary(1), footprintFile, AT)), List.of())),
                            List.of("plan-lost"))));

            assertAll(
                    () -> assertFalse(unreadableOnly.empty(), "an unreadable archive is never empty"),
                    () -> assertEquals("unreadable", unreadableOnly.asFacts().get(SecurityHistory.FACT_NAME),
                            "the unreadable read is not rendered as empty"),
                    () -> assertEquals(List.of("archive"),
                            unreadableOnly.asFacts().get(SecurityHistory.UNREADABLE_FACT),
                            "the unreadable archive root is named"),
                    () -> assertEquals(1, withEntries.entries().size(),
                            "the readable plan still contributes its entry"),
                    () -> assertEquals(List.of("plan-lost"),
                            withEntries.asFacts().get(SecurityHistory.UNREADABLE_FACT),
                            "the unreadable plan is named beside the entries"),
                    () -> assertEquals(1, ((List<?>) withEntries.asFacts().get(SecurityHistory.FACT_NAME)).size(),
                            "the readable entries are rendered beside the unreadable name"));
        }
    }

    @Nested
    @DisplayName("Value validation")
    class ValueValidation {

        @Test
        @DisplayName("entries and histories refuse states that contradict their contract")
        void entriesAndHistoriesAreValidated() {
            var sha = sha();
            var file = file("App");
            var planId = planId(0);
            var valid = new Entry(summary(1), file, 3, planId, sha);
            var firstSummary = summary(1);
            var noEntries = List.<Entry>of();
            var validEntries = List.of(valid);
            var noUnreadable = List.<String>of();
            var blankUnreadable = List.of(" ");
            var malformedSha = "not-a-sha";
            ArchivedFindingsReader mockReader = createMock(ArchivedFindingsReader.class);
            var noFiles = List.<String>of();
            ArchivedFindingsReader nullArchiveReader = reader(null);

            assertAll(
                    () -> assertEquals(sha, valid.fixCommitText(), "a present commit is its text"),
                    () -> assertTrue(valid.value().contains(":3"), "the rendered entry names the line"));
            assertThrows(NullPointerException.class, () -> new Entry(null, file, 3, planId, sha),
                    "an entry needs a summary");
            assertThrows(IllegalArgumentException.class, () -> new Entry("", file, 3, planId, sha),
                    "an empty summary is refused");
            assertEquals(" ", new Entry(" ", file, 3, planId, sha).summary(),
                    "a whitespace summary matches the finding contract");
            assertThrows(IllegalArgumentException.class, () -> new Entry(firstSummary, file, 0, planId, sha),
                    "a line below one is refused");
            assertThrows(IllegalArgumentException.class,
                    () -> new Entry(firstSummary, file, 3, planId, malformedSha),
                    "a malformed fix commit is refused");
            assertThrows(IllegalArgumentException.class, () -> new History(validEntries, 0, noUnreadable),
                    "a total below the entry count is refused");
            assertThrows(IllegalArgumentException.class, () -> new History(noEntries, 0, blankUnreadable),
                    "a blank unreadable name is refused");
            assertThrows(NullPointerException.class, () -> SecurityHistory.read(null, mockReader),
                    "a null footprint is refused");
            assertThrows(NullPointerException.class, () -> SecurityHistory.read(noFiles, null),
                    "a null reader is refused");
            assertThrows(NullPointerException.class, () -> SecurityHistory.read(noFiles, nullArchiveReader),
                    "a null archive read result is refused");
        }

        private static ArchivedFindingsReader reader(@Nullable Archive archive) {
            ArchivedFindingsReader reader = createMock(ArchivedFindingsReader.class);
            expect(reader.readArchive()).andReturn(archive);
            replay(reader);
            return reader;
        }
    }
}
