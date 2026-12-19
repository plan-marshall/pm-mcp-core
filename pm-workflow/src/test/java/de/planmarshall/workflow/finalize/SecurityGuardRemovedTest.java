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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.Supplier;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.FindingStatus;
import de.planmarshall.core.findings.FindingType;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ResolveState;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.TransmitOutcome;
import de.planmarshall.core.spi.ArchivedFindingsReader;
import de.planmarshall.core.spi.ArchivedFindingsReader.Archive;
import de.planmarshall.core.spi.ArchivedFindingsReader.Plan;
import de.planmarshall.core.spi.ArchivedFindingsReader.RoundRecord;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.finalize.SecurityGuardRemoved.BlamePort;
import de.planmarshall.workflow.finalize.SecurityGuardRemoved.BlameRead;
import de.planmarshall.workflow.finalize.SecurityGuardRemoved.BlamedLine;
import de.planmarshall.workflow.finalize.SecurityGuardRemoved.Candidate;
import de.planmarshall.workflow.finalize.SecurityGuardRemoved.Filed;
import de.planmarshall.workflow.finalize.SecurityGuardRemoved.RemovedLine;
import de.planmarshall.workflow.finalize.SecurityGuardRemoved.Unchanged;
import de.planmarshall.workflow.finalize.SecurityGuardRemoved.Unreadable;

/**
 * The removed-guard rule of the security audit calibration (Phase Workflows § Security Audit Calibration, item 6;
 * Domain Extensions § Removed Guards): a removed guard that a fix commit of an earlier security finding added is
 * filed as a blocking {@code security_guard_removed} finding with the earlier severity; any other removed guard files
 * none; an unreadable blame leaves the candidate unchanged and is reported.
 */
// Fixture paths, job ids, finding ids and the job-id pattern are contract literals of these tests.
@EnableGeneratorController
@DisplayName("Removed security guard")
class SecurityGuardRemovedTest {

    private static String sha() {
        return "%040x".formatted(Generators.longs().next());
    }

    private static String planId(int index) {
        return "plan-" + index + "-" + Generators.letterStrings(3, 10).next();
    }

    private static String findingId(int index) {
        return "F-" + index;
    }

    private static Finding earlierFinding(String findingId, Severity severity, Resolution resolution) {
        return CoreGenerators.findings().next().toBuilder()
                .findingId(findingId)
                .disposition(null)
                .suppressReason(null)
                .resolution(resolution)
                .severity(severity)
                .findingType(null)
                .build();
    }

    private static Plan planWithFix(String planId, String findingId, Severity severity, String fixCommit) {
        return new Plan(planId,
                List.of(earlierFinding(findingId, severity, Resolution.FIXED)),
                List.of(new RoundRecord(1, List.of(findingId), fixCommit)));
    }

    private static Candidate candidate(String file, String baseCommit, String headCommit, int line) {
        return candidateWithRemovedLines(file, baseCommit, headCommit,
                List.of(new RemovedLine(line, "if (check) { allow(); }")));
    }

    private static Candidate candidateWithRemovedLines(String file, String baseCommit, String headCommit,
            List<RemovedLine> removedLines) {
        return Candidate.builder()
                .filePath(file)
                .baseCommit(baseCommit)
                .headCommit(headCommit)
                .removedLines(removedLines)
                .build();
    }

    private static ArchivedFindingsReader archiveReader(Archive archive) {
        ArchivedFindingsReader reader = createMock(ArchivedFindingsReader.class);
        expect(reader.readArchive()).andReturn(archive);
        replay(reader);
        return reader;
    }

    private static BlamePort blamePort(String revision, String file, BlameRead read) {
        BlamePort blame = createMock(BlamePort.class);
        expect(blame.blame(revision, file)).andReturn(read);
        replay(blame);
        return blame;
    }

    private static SecurityGuardRemoved rule(ArchivedFindingsReader archive, String findingId, Instant at) {
        Supplier<String> ids = () -> findingId;
        return new SecurityGuardRemoved(archive, ids, Clock.fixed(at, ZoneOffset.UTC));
    }

    @Nested
    @DisplayName("Filing a removed guard")
    class Filing {

        @Test
        @DisplayName("a guard added by a fix commit is filed with the earlier severity and names the finding")
        void guardAddedByFixCommitIsFiled() {
            var fixCommit = sha();
            var earlierPlan = planId(1);
            var earlierId = findingId(11);
            var head = sha();
            var base = sha();
            var file = "src/App.java";
            var at = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
            var candidate = candidate(file, base, head, 12);
            var archive = archiveReader(new Archive(
                    List.of(planWithFix(earlierPlan, earlierId, Severity.CRITICAL, fixCommit)), List.of()));
            var blame = blamePort(base, file,
                    new BlameRead.Lines(List.of(new BlamedLine(12, fixCommit), new BlamedLine(13, sha()))));

            var outcome = rule(archive, findingId(99), at).file(candidate, blame);

            var filed = assertInstanceOf(Filed.class, outcome, "the removed guard is filed");
            var finding = filed.finding();
            assertAll(
                    () -> assertEquals(FindingSourceKind.SELF_REVIEW, finding.source(),
                            "the finding is a self-review finding"),
                    () -> assertEquals(FindingType.SECURITY_GUARD_REMOVED, finding.findingType(),
                            "the finding carries the security_guard_removed type"),
                    () -> assertTrue(finding.blocking(), "the removed guard is blocking"),
                    () -> assertEquals(Severity.CRITICAL, finding.severity(),
                            "the finding carries the earlier severity"),
                    () -> assertEquals("F-99", finding.findingId(), "the allocated finding id is used"),
                    () -> assertEquals(file, finding.filePath(), "the finding names the candidate file"),
                    () -> assertEquals(head, finding.raisedAtHead(), "the finding is raised at the head"),
                    () -> assertEquals(FindingStatus.OPEN, finding.status(), "the finding is open at filing"),
                    () -> assertEquals(Resolution.PENDING, finding.resolution(), "the finding is pending"),
                    () -> assertEquals(TransmitOutcome.PENDING, finding.transmitOutcome(),
                            "the finding transmits nothing yet"),
                    () -> assertEquals(ResolveState.NOT_APPLICABLE, finding.resolveState(),
                            "a self-review finding has no provider thread"),
                    () -> assertEquals(at, finding.createdAt(), "the finding carries the clock instant"),
                    () -> assertTrue(finding.summary().contains(earlierId),
                            "the summary names the earlier finding"),
                    () -> assertTrue(finding.summary().contains(earlierPlan),
                            "the summary names the earlier finding's plan"),
                    () -> assertTrue(finding.summary().contains(fixCommit),
                            "the summary names the fix commit that added the guard"));
            verify(archive);
            verify(blame);
        }

        @Test
        @DisplayName("the matching earlier fix is chosen among several archived plans")
        void matchingEarlierFixIsChosen() {
            var matchingCommit = sha();
            var otherCommit = sha();
            var unrelatedCommit = sha();
            var matchingPlan = planId(2);
            var matchingId = findingId(21);
            var base = sha();
            var head = sha();
            var file = "src/App.java";
            var archive = archiveReader(new Archive(List.of(
                    planWithFix(planId(1), findingId(11), Severity.MAJOR, otherCommit),
                    planWithFix(matchingPlan, matchingId, Severity.MINOR, matchingCommit)), List.of()));
            var blame = blamePort(base, file,
                    new BlameRead.Lines(List.of(new BlamedLine(4, unrelatedCommit),
                            new BlamedLine(5, matchingCommit))));
            var candidate = Candidate.builder().filePath(file).baseCommit(base).headCommit(head)
                    .removedLines(List.of(new RemovedLine(4, "old"), new RemovedLine(5, "older"))).build();

            var outcome = rule(archive, findingId(99), Instant.EPOCH).file(candidate, blame);

            var finding = assertInstanceOf(Filed.class, outcome, "the matching security fix files the guard").finding();
            assertAll(
                    () -> assertEquals(Severity.MINOR, finding.severity(),
                            "the matching finding's severity is carried"),
                    () -> assertTrue(finding.summary().contains(matchingId),
                            "the summary names the matching earlier finding"),
                    () -> assertTrue(finding.summary().contains(matchingPlan),
                            "the summary names the matching earlier plan"));
            verify(archive);
            verify(blame);
        }

        @Test
        @DisplayName("the strongest earlier finding fixed by the blamed commit is filed")
        void strongestEarlierFindingIsFiled() {
            var fixCommit = sha();
            var weakerPlan = planId(1);
            var strongerPlan = planId(2);
            var weakerId = findingId(11);
            var strongerId = findingId(21);
            var base = sha();
            var head = sha();
            var file = "src/App.java";
            var archive = archiveReader(new Archive(List.of(
                    planWithFix(weakerPlan, weakerId, Severity.MAJOR, fixCommit),
                    planWithFix(strongerPlan, strongerId, Severity.CRITICAL, fixCommit)), List.of()));
            var blame = blamePort(base, file, new BlameRead.Lines(List.of(new BlamedLine(12, fixCommit))));
            var candidate = candidate(file, base, head, 12);

            var outcome = rule(archive, findingId(99), Instant.EPOCH).file(candidate, blame);

            var finding = assertInstanceOf(Filed.class, outcome, "the strongest earlier finding is filed").finding();
            assertAll(
                    () -> assertEquals(Severity.CRITICAL, finding.severity(),
                            "the strongest severity is carried"),
                    () -> assertTrue(finding.summary().contains(strongerId),
                            "the summary names the stronger finding"),
                    () -> assertTrue(finding.summary().contains(strongerPlan),
                            "the summary names the stronger plan"));
            verify(archive);
            verify(blame);
        }

        @Test
        @DisplayName("a renamed guard is blamed at its base path and filed at its head path")
        void renamedGuardIsFiledAtHeadPath() {
            var fixCommit = sha();
            var earlierPlan = planId(1);
            var earlierId = findingId(11);
            var base = sha();
            var head = sha();
            var basePath = "src/OldName.java";
            var headPath = "src/NewName.java";
            var archive = archiveReader(new Archive(
                    List.of(planWithFix(earlierPlan, earlierId, Severity.MAJOR, fixCommit)), List.of()));
            var blame = blamePort(base, basePath, new BlameRead.Lines(List.of(new BlamedLine(12, fixCommit))));
            var candidate = Candidate.builder().filePath(headPath).baseFilePath(basePath)
                    .baseCommit(base).headCommit(head).removedLines(List.of(new RemovedLine(12, "guard"))).build();

            var outcome = rule(archive, findingId(99), Instant.EPOCH).file(candidate, blame);

            var finding = assertInstanceOf(Filed.class, outcome, "the renamed guard is filed").finding();
            assertAll(
                    () -> assertEquals(headPath, finding.filePath(),
                            "the finding is filed at the head path"),
                    () -> assertTrue(finding.summary().contains(headPath),
                            "the summary names the head path"),
                    () -> assertEquals(basePath, candidate.blamePath(),
                            "the candidate is blamed at its base path"));
            verify(archive);
            verify(blame);
        }

        @Test
        @DisplayName("the current version of an earlier finding decides the fix")
        void currentVersionOfEarlierFindingDecidesTheFix() {
            var fixCommit = sha();
            var earlierPlan = planId(1);
            var earlierId = findingId(11);
            var base = sha();
            var head = sha();
            var file = "src/App.java";
            var plan = new Plan(earlierPlan,
                    List.of(earlierFinding(earlierId, Severity.MAJOR, Resolution.PENDING),
                            earlierFinding(earlierId, Severity.MINOR, Resolution.FIXED)),
                    List.of(new RoundRecord(1, List.of(earlierId), fixCommit)));
            var archive = archiveReader(new Archive(List.of(plan), List.of()));
            var blame = blamePort(base, file, new BlameRead.Lines(List.of(new BlamedLine(12, fixCommit))));
            var candidate = candidate(file, base, head, 12);

            var outcome = rule(archive, findingId(99), Instant.EPOCH).file(candidate, blame);

            var filed = assertInstanceOf(Filed.class, outcome, "the current fixed finding files the guard");
            assertEquals(Severity.MINOR, filed.finding().severity(), "the current version's severity is carried");
            verify(archive);
            verify(blame);
        }
    }

    @Nested
    @DisplayName("Candidates left unchanged")
    class UnchangedCandidates {

        @Test
        @DisplayName("a removed guard that no earlier security fix added files nothing")
        void otherGuardFilesNone() {
            var earlierCommit = sha();
            var otherCommit = sha();
            var base = sha();
            var head = sha();
            var file = "src/App.java";
            var archive = archiveReader(new Archive(
                    List.of(planWithFix(planId(1), findingId(11), Severity.MAJOR, earlierCommit)), List.of()));
            var blame = blamePort(base, file, new BlameRead.Lines(List.of(new BlamedLine(12, otherCommit))));
            var candidate = candidate(file, base, head, 12);

            var outcome = rule(archive, findingId(99), Instant.EPOCH).file(candidate, blame);

            assertInstanceOf(Unchanged.class, outcome,
                    "a guard no security fix added stays a candidate");
            verify(archive);
            verify(blame);
        }

        @Test
        @DisplayName("a round record without a commit or a non-fixed finding is no earlier fix")
        void incompleteRoundRecordsFileNone() {
            var fixCommit = sha();
            var base = sha();
            var head = sha();
            var file = "src/App.java";
            var noCommitPlan = new Plan(planId(1),
                    List.of(earlierFinding(findingId(1), Severity.MAJOR, Resolution.FIXED)),
                    List.of(new RoundRecord(1, List.of(findingId(1)), null)));
            var pendingPlan = new Plan(planId(2),
                    List.of(earlierFinding(findingId(2), Severity.MAJOR, Resolution.PENDING)),
                    List.of(new RoundRecord(1, List.of(findingId(2)), fixCommit)));
            var absentFindingPlan = new Plan(planId(3), List.of(),
                    List.of(new RoundRecord(1, List.of(findingId(3)), fixCommit)));
            var archive = archiveReader(new Archive(List.of(noCommitPlan, pendingPlan, absentFindingPlan), List.of()));
            var blame = blamePort(base, file, new BlameRead.Lines(List.of(new BlamedLine(12, fixCommit))));
            var candidate = candidate(file, base, head, 12);

            var outcome = rule(archive, findingId(99), Instant.EPOCH).file(candidate, blame);

            assertInstanceOf(Unchanged.class, outcome,
                    "a round without a commit or a non-fixed finding files none");
            verify(archive);
            verify(blame);
        }
    }

    @Nested
    @DisplayName("Unreadable inputs")
    class UnreadableInputs {

        @Test
        @DisplayName("an unreadable blame leaves the candidate unchanged and is reported")
        void unreadableBlameIsReported() {
            var reason = Generators.letterStrings(5, 30).next();
            var base = sha();
            var head = sha();
            var file = "src/App.java";
            ArchivedFindingsReader archive = createMock(ArchivedFindingsReader.class);
            replay(archive);
            var blame = blamePort(base, file, new BlameRead.Unreadable(reason));
            var candidate = candidate(file, base, head, 12);

            var outcome = rule(archive, findingId(99), Instant.EPOCH).file(candidate, blame);

            var unreadable = assertInstanceOf(Unreadable.class, outcome, "an unreadable blame is reported");
            assertAll(
                    () -> assertEquals(reason, unreadable.reason(), "the report keeps the blame's reason"),
                    () -> assertEquals("src/App.java", candidate.filePath(), "the candidate is left unchanged"),
                    () -> assertEquals(1, candidate.removedLines().size(),
                            "the candidate's removed lines are left unchanged"));
            verify(archive);
            verify(blame);
        }

        @Test
        @DisplayName("an empty blame is reported unreadable, never unchanged")
        void emptyBlameIsUnreadable() {
            var base = sha();
            var head = sha();
            var file = "src/App.java";
            ArchivedFindingsReader archive = createMock(ArchivedFindingsReader.class);
            replay(archive);
            var blame = blamePort(base, file, new BlameRead.Lines(List.of()));
            var candidate = candidate(file, base, head, 12);

            var outcome = rule(archive, findingId(99), Instant.EPOCH).file(candidate, blame);

            var unreadable = assertInstanceOf(Unreadable.class, outcome, "an empty blame is unreadable");
            assertAll(
                    () -> assertTrue(unreadable.reason().contains("no lines"),
                            "the report names the empty blame"),
                    () -> assertEquals(file, candidate.filePath(), "the candidate is left unchanged"));
            verify(archive);
            verify(blame);
        }

        @Test
        @DisplayName("a partial blame that misses a removed line is reported unreadable")
        void partialBlameIsUnreadable() {
            var base = sha();
            var head = sha();
            var file = "src/App.java";
            ArchivedFindingsReader archive = createMock(ArchivedFindingsReader.class);
            replay(archive);
            var blame = blamePort(base, file,
                    new BlameRead.Lines(List.of(new BlamedLine(11, sha()))));
            var candidate = candidate(file, base, head, 12);

            var outcome = rule(archive, findingId(99), Instant.EPOCH).file(candidate, blame);

            var unreadable = assertInstanceOf(Unreadable.class, outcome, "a partial blame is unreadable");
            assertAll(
                    () -> assertTrue(unreadable.reason().contains("12"),
                            "the report names the uncovered removed line"),
                    () -> assertEquals(file, candidate.filePath(), "the candidate is left unchanged"));
            verify(archive);
            verify(blame);
        }

        @Test
        @DisplayName("an unreadable archive with no matching fix is reported, not read as no history")
        void unreadableArchiveIsReported() {
            var base = sha();
            var head = sha();
            var file = "src/App.java";
            var archive = archiveReader(new Archive(List.of(), List.of("plan-lost")));
            var blame = blamePort(base, file, new BlameRead.Lines(List.of(new BlamedLine(12, sha()))));
            var candidate = candidate(file, base, head, 12);

            var outcome = rule(archive, findingId(99), Instant.EPOCH).file(candidate, blame);

            var unreadable = assertInstanceOf(Unreadable.class, outcome, "the unreadable archive is reported");
            assertAll(
                    () -> assertTrue(unreadable.reason().contains("plan-lost"),
                            "the report names the unreadable archive"),
                    () -> assertFalse(unreadable.reason().isBlank(), "the report gives a reason"));
        }
    }

    @Nested
    @DisplayName("Value validation")
    class Validation {

        @Test
        @DisplayName("candidates, blame lines and outcomes refuse malformed values")
        void valuesAreValidated() {
            var base = sha();
            var head = sha();
            var sha = sha();
            var noRemovedLines = List.<RemovedLine>of();
            var noIds = (Supplier<String>) () -> findingId(1);
            var clock = Clock.systemUTC();
            var emptyArchive = archiveReader(new Archive(List.of(), List.of()));
            assertThrows(IllegalArgumentException.class, () -> candidate(" ", base, head, 1),
                    "a blank candidate file is refused");
            var blankBasePath = Candidate.builder().filePath("src/App.java").baseFilePath(" ")
                    .baseCommit(base).headCommit(head)
                    .removedLines(List.of(new RemovedLine(1, "x")));
            assertThrows(IllegalArgumentException.class, blankBasePath::build,
                    "a blank base path is refused");
            assertThrows(IllegalArgumentException.class, () -> candidate("src/App.java", "bad", head, 1),
                    "a malformed base commit is refused");
            assertThrows(IllegalArgumentException.class, () -> candidate("src/App.java", base, "bad", 1),
                    "a malformed head commit is refused");
            assertThrows(IllegalArgumentException.class,
                    () -> candidateWithRemovedLines("src/App.java", base, head, noRemovedLines),
                    "a candidate without removed lines is refused");
            assertThrows(IllegalArgumentException.class, () -> new RemovedLine(0, "x"),
                    "a removed line below one is refused");
            assertThrows(IllegalArgumentException.class, () -> new BlamedLine(0, sha),
                    "a blamed line below one is refused");
            assertThrows(IllegalArgumentException.class, () -> new BlamedLine(1, "bad"),
                    "a malformed blamed commit is refused");
            assertThrows(IllegalArgumentException.class, () -> new BlameRead.Unreadable(" "),
                    "a blank blame unreadable reason is refused");
            assertThrows(NullPointerException.class, () -> new BlameRead.Unreadable(null),
                    "a null blame unreadable reason is refused");
            assertThrows(NullPointerException.class, () -> new Filed(null),
                    "a filed outcome needs a finding");
            assertThrows(IllegalArgumentException.class, () -> new Unreadable(" "),
                    "a blank unreadable outcome reason is refused");
            assertThrows(NullPointerException.class, () -> new Unreadable(null),
                    "a null unreadable outcome reason is refused");
            assertThrows(NullPointerException.class, () -> new SecurityGuardRemoved(null, noIds, clock),
                    "a null archive port is refused");
            assertThrows(NullPointerException.class, () -> new SecurityGuardRemoved(emptyArchive, null, clock),
                    "a null finding id supplier is refused");
            assertThrows(NullPointerException.class, () -> new SecurityGuardRemoved(emptyArchive, noIds, null),
                    "a null clock is refused");
        }

        @Test
        @DisplayName("null candidate or blame ports are refused before any port call")
        void nullPortsAreRefused() {
            ArchivedFindingsReader archive = createMock(ArchivedFindingsReader.class);
            BlamePort blame = createMock(BlamePort.class);
            replay(archive, blame);
            var rule = rule(archive, findingId(99), Instant.EPOCH);
            var candidate = candidate("src/App.java", sha(), sha(), 1);

            assertAll(
                    () -> assertThrows(NullPointerException.class, () -> rule.file(null, blame),
                            "a null candidate is refused"),
                    () -> assertThrows(NullPointerException.class, () -> rule.file(candidate, null),
                            "a null blame port is refused"));
        }
    }
}
