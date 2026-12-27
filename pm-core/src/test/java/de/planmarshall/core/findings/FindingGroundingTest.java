/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.findings.Finding.Security;
import de.planmarshall.core.findings.FindingGrounding.Accepted;
import de.planmarshall.core.findings.FindingGrounding.Refused;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The located-finding grounding check at filing (Store Schemas § Located Finding Grounding, PM-WATCH-STORE-57): every
 * case of the watch item with its matched control, over the {@link CommitFileReader} port with EasyMock.
 */
@EnableGeneratorController
@DisplayName("Finding grounding")
class FindingGroundingTest {

    private static Finding qgate(String head, String path, Integer line) {
        return CoreGenerators.findings().next().toBuilder()
                .source(FindingSourceKind.QGATE)
                .findingType(null)
                .phase(FindingPhase.PHASE_5_EXECUTE)
                .security(null)
                .submittedSeverity(null)
                .filePath(path)
                .line(line)
                .raisedAtHead(head)
                .build();
    }

    private static Finding securityAudit(String head, String path, Integer line, Security.Ingress ingress) {
        return CoreGenerators.findings().next().toBuilder()
                .filePath(path)
                .line(line)
                .raisedAtHead(head)
                .security(GeneratorsSecurity.security(ingress))
                .build();
    }

    /** Builds a Security value with every rule satisfied and the given ingress. */
    private static final class GeneratorsSecurity {
        static Security security(Security.Ingress ingress) {
            return new Security(ingress, Security.AttackerPosition.REMOTE_UNAUTHENTICATED,
                    Security.PrivilegesRequired.NONE, Security.EvidenceLevel.REASONED, null, null);
        }
    }

    /** Checks a finding of a plan without a fix: no line is read through the diff port. */
    private static FindingGrounding.Outcome check(Finding finding, CommitFileReader reader) {
        FixDiffReader git = createMock(FixDiffReader.class);
        replay(git);
        return FindingGrounding.check(finding, reader, new RemediationFixes(List.of(), List.of()), git);
    }

    private static byte[] bytes(String text) {
        return text.getBytes(UTF_8);
    }

    @Test
    @DisplayName("a finding on an existing line at raised_at_head is filed")
    void existingLineIsFiled() {
        var finding = qgate("a".repeat(40), "src/App.java", 2);
        CommitFileReader reader = createMock(CommitFileReader.class);
        expect(reader.readAtCommit("a".repeat(40), "src/App.java")).andReturn(Optional.of(bytes("one\ntwo\n")));
        replay(reader);

        var outcome = check(finding, reader);

        assertAll(
                () -> assertInstanceOf(Accepted.class, outcome, "the existing line is accepted"),
                () -> verify(reader));
    }

    @Test
    @DisplayName("a path absent at raised_at_head is refused naming the finding")
    void absentPathIsRefused() {
        var finding = qgate("b".repeat(40), "src/Gone.java", 1);
        CommitFileReader reader = createMock(CommitFileReader.class);
        expect(reader.readAtCommit("b".repeat(40), "src/Gone.java")).andReturn(Optional.empty());
        replay(reader);

        var outcome = assertInstanceOf(Refused.class, check(finding, reader),
                "an absent path is refused");

        assertAll(
                () -> assertEquals(FindingGrounding.INVALID_LINK_ARGS, outcome.code(), "the refusal is invalid_link_args"),
                () -> assertTrue(outcome.detail().contains(finding.findingId()), "the refusal names the finding"),
                () -> assertTrue(outcome.detail().contains("does not exist"), "the refusal names the cause"),
                () -> verify(reader));
    }

    @Test
    @DisplayName("a line beyond the last line at raised_at_head is refused")
    void lineBeyondLastIsRefused() {
        var finding = qgate("c".repeat(40), "src/App.java", 4);
        CommitFileReader reader = createMock(CommitFileReader.class);
        expect(reader.readAtCommit("c".repeat(40), "src/App.java")).andReturn(Optional.of(bytes("one\ntwo\nthree\n")));
        replay(reader);

        var outcome = assertInstanceOf(Refused.class, check(finding, reader),
                "a line past the file is refused");

        assertAll(
                () -> assertTrue(outcome.detail().contains(finding.findingId()), "the refusal names the finding"),
                () -> assertTrue(outcome.detail().contains("beyond the last line 3"), "the refusal names the cause"),
                () -> verify(reader));
    }

    @Test
    @DisplayName("a file without a final newline accepts its last line")
    void fileWithoutFinalNewlineAcceptsLastLine() {
        var finding = qgate("d".repeat(40), "src/App.java", 2);
        CommitFileReader reader = createMock(CommitFileReader.class);
        expect(reader.readAtCommit("d".repeat(40), "src/App.java")).andReturn(Optional.of(bytes("one\ntwo")));
        replay(reader);

        var outcome = check(finding, reader);

        assertAll(
                () -> assertInstanceOf(Accepted.class, outcome, "the last unterminated line is accepted"),
                () -> verify(reader));
    }

    @Test
    @DisplayName("a security ingress on an absent path is refused the same way")
    void securityIngressAbsentIsRefused() {
        var head = "e".repeat(40);
        var finding = securityAudit(head, "src/App.java", 1, new Security.Ingress("src/Missing.java", 1));
        CommitFileReader reader = createMock(CommitFileReader.class);
        expect(reader.readAtCommit(head, "src/App.java")).andReturn(Optional.of(bytes("one\n")));
        expect(reader.readAtCommit(head, "src/Missing.java")).andReturn(Optional.empty());
        replay(reader);

        var outcome = assertInstanceOf(Refused.class, check(finding, reader),
                "an absent ingress is refused");

        assertAll(
                () -> assertTrue(outcome.detail().contains(finding.findingId()), "the refusal names the finding"),
                () -> assertTrue(outcome.detail().contains("security.ingress"), "the refusal names the ingress"),
                () -> verify(reader));
    }

    @Test
    @DisplayName("a security ingress line beyond the last line is refused")
    void securityIngressLineBeyondLastIsRefused() {
        var head = "f".repeat(40);
        var finding = securityAudit(head, "src/App.java", 1, new Security.Ingress("src/In.java", 3));
        CommitFileReader reader = createMock(CommitFileReader.class);
        expect(reader.readAtCommit(head, "src/App.java")).andReturn(Optional.of(bytes("one\n")));
        expect(reader.readAtCommit(head, "src/In.java")).andReturn(Optional.of(bytes("one\ntwo\n")));
        replay(reader);

        var outcome = assertInstanceOf(Refused.class, check(finding, reader),
                "an ingress past the file is refused");

        assertAll(
                () -> assertTrue(outcome.detail().contains(finding.findingId()), "the refusal names the finding"),
                () -> assertTrue(outcome.detail().contains("security.ingress"), "the refusal names the ingress"),
                () -> verify(reader));
    }

    @Test
    @DisplayName("a file deleted in the working tree after raised_at_head is filed")
    void fileDeletedInWorkingTreeIsFiled() {
        var finding = qgate("1".repeat(40), "src/DeletedAfterReview.java", 1);
        CommitFileReader reader = createMock(CommitFileReader.class);
        expect(reader.readAtCommit("1".repeat(40), "src/DeletedAfterReview.java"))
                .andReturn(Optional.of(bytes("kept at the raised head\n")));
        replay(reader);

        var outcome = check(finding, reader);

        assertAll(
                () -> assertInstanceOf(Accepted.class, outcome, "the commit object grounds the finding"),
                () -> verify(reader));
    }

    @Test
    @DisplayName("a finding without file_path is filed without reading a file")
    void findingWithoutFilePathIsFiled() {
        var finding = qgate("2".repeat(40), null, null);
        CommitFileReader reader = createMock(CommitFileReader.class);
        replay(reader);

        var outcome = check(finding, reader);

        assertAll(
                () -> assertInstanceOf(Accepted.class, outcome, "an unlocated finding is accepted"),
                () -> verify(reader));
    }

    @Test
    @DisplayName("a source outside the model sources is not grounding-checked")
    void nonModelSourceIsNotChecked() {
        var finding = CoreGenerators.findings().next().toBuilder()
                .source(FindingSourceKind.ANALYSIS)
                .findingType(null)
                .provider("sonar")
                .security(null)
                .submittedSeverity(null)
                .raisedAtHead(null)
                .build();
        CommitFileReader reader = createMock(CommitFileReader.class);
        replay(reader);

        var outcome = check(finding, reader);

        assertAll(
                () -> assertInstanceOf(Accepted.class, outcome, "an analysis finding is not checked"),
                () -> verify(reader));
    }

    @Test
    @DisplayName("an accepted finding carries the server's introduced_by, never the one the submission held")
    void acceptedFindingCarriesTheAttribution() {
        var head = "3".repeat(40);
        var submitted = qgate(head, "src/App.java", 2);
        CommitFileReader reader = createMock(CommitFileReader.class);
        expect(reader.readAtCommit(head, "src/App.java")).andReturn(Optional.of(bytes("one\ntwo\n"))).times(2);
        var fix = RemediationFixes.FixCommit.builder().remediation(new RemediationRound(RemediationClass.ANALYSIS, 1))
                .commitSha(head).recordedAt(submitted.createdAt()).state(RemediationFixes.CommitState.RESOLVED).build();
        FixDiffReader git = createMock(FixDiffReader.class);
        expect(git.mergeBase(head, head)).andReturn(new FixDiffReader.Read<>(head));
        expect(git.diff(head, head, List.of("src/App.java"))).andReturn(new FixDiffReader.Read<>(List.of()));
        expect(git.diff(head + "^", head, List.of("src/App.java"))).andReturn(new FixDiffReader.Read<>(List.of(
                FixDiffReader.ChangedFile.builder().path("src/App.java").changeKind(FixDiffReader.ChangeKind.MODIFIED)
                        .linesAdded(1).linesRemoved(1).hunks(List.of(new FixDiffReader.Hunk(2, 1, 2, 1))).build())));
        replay(reader, git);

        var attributed = assertInstanceOf(Accepted.class, FindingGrounding.check(submitted, reader,
                new RemediationFixes(List.of(fix), List.of()), git), "the located finding is accepted");
        var without = assertInstanceOf(Accepted.class, check(submitted, reader),
                "the finding of a plan without a fix is accepted");

        assertAll(
                () -> assertNotNull(submitted.introducedBy(), "the submission holds an introduced_by"),
                () -> assertEquals(new Finding.IntroducedBy(RemediationClass.ANALYSIS, 1, head),
                        attributed.finding().introducedBy(), "the fix of the line is written with the record"),
                () -> assertNull(without.finding().introducedBy(), "without a fix the record names none"),
                () -> verify(reader, git));
    }

    @Test
    @DisplayName("a located finding without a raised_at_head is filed with introduced_by null and reported unread")
    void locatedFindingWithoutAHeadIsFiledUnattributed() {
        var submitted = CoreGenerators.findings().next().toBuilder().source(FindingSourceKind.ANALYSIS)
                .findingType(null).provider("sonar").security(null).submittedSeverity(null).filePath("src/App.java")
                .line(2).raisedAtHead(null).build();
        CommitFileReader reader = createMock(CommitFileReader.class);
        var fix = RemediationFixes.FixCommit.builder().remediation(new RemediationRound(RemediationClass.ANALYSIS, 1))
                .commitSha("3".repeat(40)).recordedAt(submitted.createdAt())
                .state(RemediationFixes.CommitState.RESOLVED).build();
        FixDiffReader git = createMock(FixDiffReader.class);
        replay(reader, git);

        var accepted = assertInstanceOf(Accepted.class, FindingGrounding.check(submitted, reader,
                new RemediationFixes(List.of(fix), List.of()), git), "the finding is filed all the same");

        assertAll(
                () -> assertNull(accepted.finding().introducedBy(), "the record names no introducing fix"),
                () -> assertInstanceOf(FixAttribution.Unread.class, accepted.attribution(),
                        "the missing head is reported as unread"),
                () -> verify(reader, git));
    }

    @Test
    @DisplayName("line counting follows the LF line endings and a missing final newline")
    void lineCountRule() {
        assertAll(
                () -> assertEquals(0, FindingGrounding.countLines(bytes("")), "an empty file has no lines"),
                () -> assertEquals(1, FindingGrounding.countLines(bytes("one")), "an unterminated line counts"),
                () -> assertEquals(1, FindingGrounding.countLines(bytes("one\n")), "a final newline adds no line"),
                () -> assertEquals(2, FindingGrounding.countLines(bytes("one\ntwo")), "two lines without final newline"),
                () -> assertEquals(2, FindingGrounding.countLines(bytes("one\r\ntwo\r\n")),
                        "CRLF counts as one line ending"));
    }
}
