/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingCodec;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.FixBalance;
import de.planmarshall.core.findings.FixBalance.Size;
import de.planmarshall.core.findings.FixDiffReader;
import de.planmarshall.core.findings.FixDiffReader.ChangeKind;
import de.planmarshall.core.findings.FixDiffReader.ChangedFile;
import de.planmarshall.core.findings.FixDiffReader.Read;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.store.ChangeLedgerRecord.ChangeOrigin;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.WorkflowStatus.PolicyCounter;
import de.planmarshall.core.store.WorkflowStatus.RoundRecord;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The balance of a plan read from its directory ({@link PlanFixBalance}): every figure from the store that holds it, and
 * a store that cannot be read making its own figures unknown and no other ones.
 */
// The store file names, the policy class and the revisions are contract literals of these tests.
@EnableGeneratorController
@DisplayName("Fix balance of a plan directory")
class PlanFixBalanceTest {

    private static final String BASE = "0".repeat(40);
    private static final String FIX = "1".repeat(40);
    private static final String REPLAYED = "2".repeat(40);
    private static final String REPLACED = "3".repeat(40);
    private static final String HEAD = "f".repeat(40);
    private static final RemediationRound ROUND = new RemediationRound(RemediationClass.BUILD_FAILURE, 1);

    @TempDir
    Path base;

    private Path plan;
    private ProjectStore store;
    private PlanFixBalance balances;
    private Size fixSize;
    private Size landed;

    @BeforeEach
    void writePlan() throws IOException {
        store = new ProjectStore(base, "project-" + CoreGenerators.lowerCaseWords(3, 10).next());
        plan = store.directory(ProjectStore.Directory.ARCHIVE).resolve("plan-" + CoreGenerators.lowerCaseWords(3, 8)
                .next());
        Files.createDirectories(plan.resolve("mcp"));
        fixSize = new Size(Generators.integers(1, 90).next(), Generators.integers(1, 90).next());
        landed = new Size(Generators.integers(100, 900).next(), Generators.integers(1, 90).next());
        balances = new PlanFixBalance(store, git(), _ -> false);

        var finding = CoreGenerators.findings().next().toBuilder().source(FindingSourceKind.QGATE).findingType(null)
                .security(null).submittedSeverity(null).disposition(null).suppressReason(null).findingId("F-1");
        writeLines("findings.jsonl",
                FindingCodec.write(finding.resolution(Resolution.PENDING).introducedBy(null).build()),
                FindingCodec.write(finding.resolution(Resolution.FIXED).introducedBy(null).build()),
                FindingCodec.write(finding.findingId("F-2").resolution(Resolution.PENDING).introducedBy(
                        new Finding.IntroducedBy(ROUND.remediationClass(), ROUND.round(), FIX)).build()));
        writeLines("change-ledger.jsonl", fixRow(FIX));
        writeStatus(new RoundRecord(1, List.of("F-1"), Map.of(), FIX));
        writeReferences(RealizedState.builder().state(ReferencesRecord.State.MEASURED).baseRef(BASE)
                .baseCommitsBehind(0).capturedAt(Instant.EPOCH).head(HEAD).filesTotal(1).insertionsTotal(1)
                .deletionsTotal(1).build());
    }

    private static byte[] fixRow(String commit) {
        return ChangeLedgerCodec.write(ChangeLedgerRecord.builder().kind(Kind.COMMIT).worktreeSha("a".repeat(64))
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).commitSha(commit)
                .changedPaths(List.of("a.txt")).changeOrigin(ChangeOrigin.REMEDIATION_FIX).remediation(ROUND)
                .recordedAt(Instant.EPOCH).build());
    }

    private FixDiffReader git() {
        FixDiffReader git = createMock(FixDiffReader.class);
        expect(git.mergeBase(FIX, FIX)).andReturn(new Read<>(FIX)).anyTimes();
        expect(git.mergeBase(FIX, HEAD)).andReturn(new Read<>(FIX)).anyTimes();
        expect(git.mergeBase(BASE, HEAD)).andReturn(new Read<>(BASE)).anyTimes();
        expect(git.diff(FIX + "^", FIX, List.of())).andReturn(new Read<>(List.of(changed(fixSize)))).anyTimes();
        expect(git.mergeBase(REPLACED, REPLACED)).andReturn(new Read<>(REPLACED)).anyTimes();
        expect(git.mergeBase(REPLACED, HEAD)).andReturn(new Read<>(BASE)).anyTimes();
        expect(git.mergeBase(BASE, FIX + "^")).andReturn(new Read<>(BASE)).anyTimes();
        expect(git.mergeBase(BASE, REPLAYED + "^")).andReturn(new Read<>(BASE)).anyTimes();
        expect(git.mergeBase(REPLAYED, REPLAYED)).andReturn(new Read<>(REPLAYED)).anyTimes();
        expect(git.mergeBase(REPLAYED, HEAD)).andReturn(new Read<>(REPLAYED)).anyTimes();
        expect(git.diff(REPLAYED + "^", REPLAYED, List.of())).andReturn(new Read<>(List.of(changed(landed))))
                .anyTimes();
        expect(git.diff(BASE, REPLAYED + "^", List.of())).andReturn(new Read<>(List.of(changed(fixSize)))).anyTimes();
        expect(git.mergeBase(HEAD, HEAD)).andReturn(new Read<>(HEAD)).anyTimes();
        expect(git.diff(HEAD, HEAD, List.of())).andReturn(new Read<>(List.of())).anyTimes();
        expect(git.diff(BASE, HEAD, List.of())).andReturn(new Read<>(List.of(changed(landed)))).anyTimes();
        expect(git.diff(BASE, FIX + "^", List.of())).andReturn(new Read<>(List.of())).anyTimes();
        replay(git);
        return git;
    }

    private static ChangedFile changed(Size size) {
        return ChangedFile.builder().path("a.txt").changeKind(ChangeKind.MODIFIED).linesAdded(size.linesAdded())
                .linesRemoved(size.linesRemoved()).build();
    }

    private void writeLines(String file, byte[]... documents) throws IOException {
        var block = new ByteArrayOutputStream();
        for (var document : documents) {
            block.writeBytes(document);
            block.write('\n');
        }
        Files.write(plan.resolve(file), block.toByteArray());
    }

    private void writeStatus(RoundRecord... rounds) throws IOException {
        var counter = PolicyCounter.builder().fixUsed(1).rounds(List.of(rounds)).build();
        Files.write(plan.resolve("mcp/status.json"), WorkflowStatusCodec.write(WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN).scopeId("fix-balance").phase("phase-5-execute")
                .state("execute.deliverable-build").callStack(List.of())
                .policyCounters(Map.of("build-failure", counter)).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of())
                .createdAt(Instant.EPOCH).phaseEnteredAt(Instant.EPOCH).updatedAt(Instant.EPOCH).retained(Map.of())
                .build()));
    }

    private void writeReferences(RealizedState state) throws IOException {
        Files.write(plan.resolve("references.json"), ReferencesCodec.write(ReferencesRecord.builder()
                .declaredFiles(List.of()).derivedFiles(ReferencesRecord.Derived.empty()).unplannedChanges(List.of())
                .realizedFiles(List.of()).realizedRenames(List.of()).realizedState(state).build()));
    }

    @Test
    @DisplayName("is derived from the ledgers, the round records and the capture of the plan")
    void readsEveryStore() {
        var balance = balances.read(plan);

        assertAll("the balance of the plan",
                () -> assertEquals(List.of(FixBalance.Round.builder().remediation(ROUND).commitSha(FIX)
                                .findingsCleared(1).findingsIntroduced(1).size(fixSize).build()), balance.rounds(),
                        "the round states what its records hold"),
                () -> assertEquals(landed, balance.sizeAtLanding(), "the size is read against the captured base"),
                () -> assertEquals(new Size(0, 0), balance.sizeBeforeFix(), "an empty change before the fix is measured"),
                () -> assertTrue(balance.complete(), "every line of the ledger was read"));
    }

    @Test
    @DisplayName("names the replayed commit of a round after a rebase and measures the sizes with it")
    void replayedFixNamesTheCurrentCommit() throws Exception {
        // the head holds the replayed commit and no longer the one the rebase replaced
        writeLines("change-ledger.jsonl", fixRow(REPLACED), fixRow(REPLAYED));

        var balance = balances.read(plan);

        assertAll("the balance after a replaying rebase",
                () -> assertEquals(List.of(REPLAYED), balance.rounds().stream().map(FixBalance.Round::commitSha)
                        .toList(), "the row names the current commit"),
                () -> assertEquals(landed, balance.rounds().getFirst().size(), "the current commit is measured"),
                () -> assertEquals(fixSize, balance.sizeBeforeFix(), "the size before is read at its parent"));
    }

    @Test
    @DisplayName("tells a plan that changed nothing from one whose capture was taken after the merge")
    void baseThatHoldsTheHead() throws Exception {
        writeReferences(RealizedState.builder().state(ReferencesRecord.State.MEASURED).baseRef(HEAD)
                .baseCommitsBehind(0).capturedAt(Instant.EPOCH).head(HEAD).filesTotal(0).insertionsTotal(0)
                .deletionsTotal(0).build());
        var merged = balances.read(plan);
        Files.delete(plan.resolve("change-ledger.jsonl"));
        var unchanged = balances.read(plan);

        assertAll("the two plans whose base is their head",
                () -> assertNull(merged.sizeAtLanding(), "the committed change is not measured as empty"),
                () -> assertNull(merged.sizeBeforeFix(), "the size before the fix is unknown as well"),
                () -> assertEquals(new Size(0, 0), unchanged.sizeAtLanding(), "a plan without a commit is empty"));
    }

    @Test
    @DisplayName("of a plan that took over commits and whose base holds the head has two unknown sizes")
    void takenOverCommitsLeaveBothSizesUnknown() throws Exception {
        writeReferences(RealizedState.builder().state(ReferencesRecord.State.MEASURED).baseRef(HEAD)
                .baseCommitsBehind(0).capturedAt(Instant.EPOCH).head(HEAD).filesTotal(0).insertionsTotal(0)
                .deletionsTotal(0).build());
        Files.delete(plan.resolve("change-ledger.jsonl"));
        var asked = new ArrayList<Path>();

        var adopted = new PlanFixBalance(store, git(), directory -> asked.add(directory)).read(plan);
        var own = balances.read(plan);

        assertAll("a plan of the lane adopt or land beside one of another lane",
                () -> assertNull(adopted.sizeAtLanding(), "the size at the landing is unknown"),
                () -> assertNull(adopted.sizeBeforeFix(), "the size before the fix is unknown"),
                () -> assertEquals(List.of(plan), asked, "the ownership is asked for the plan"),
                () -> assertEquals(new Size(0, 0), own.sizeAtLanding(), "control: an own plan changed nothing"),
                () -> assertEquals(new Size(0, 0), own.sizeBeforeFix(), "control: both sizes are equal"));
    }

    @Test
    @DisplayName("is read against the revisions it is given, as a decision during the plan needs it")
    void readsAgainstGivenRevisions() throws Exception {
        Files.delete(plan.resolve("references.json"));

        assertEquals(landed, balances.read(plan, BASE, HEAD).sizeAtLanding(), "the given revisions are measured");
    }

    @Test
    @DisplayName("leaves out a round record whose number no fix can have")
    void roundBeyondTheRangeIsLeftOut() throws Exception {
        writeStatus(new RoundRecord(1L + Integer.MAX_VALUE, List.of("F-1"), Map.of(), FIX));

        assertNull(balances.read(plan).rounds().getFirst().findingsCleared(), "the fix has no round record");
    }

    @Test
    @DisplayName("of a directory without a store is a plan without a fix whose sizes are unknown")
    void planWithoutStores() throws Exception {
        for (var file : List.of("findings.jsonl", "change-ledger.jsonl", "mcp/status.json", "references.json")) {
            Files.delete(plan.resolve(file));
        }

        var balance = balances.read(plan);

        assertAll("a plan without a record",
                () -> assertEquals(List.of(), balance.rounds(), "no ledger holds no fix"),
                () -> assertNull(balance.sizeAtLanding(), "without a capture the size is unknown"),
                () -> assertTrue(balance.complete(), "an absent ledger is no unreadable one"));
    }

    @Test
    @DisplayName("over an unreadable status, findings ledger or capture leaves the figures of that store unknown")
    void unreadableStoresAreUnknown() throws Exception {
        Files.writeString(plan.resolve("mcp/status.json"), "{");
        var withoutStatus = balances.read(plan).rounds().getFirst();
        writeStatus(new RoundRecord(1, List.of("F-1"), Map.of(), FIX));
        Files.writeString(plan.resolve("findings.jsonl"), "{}\n", StandardOpenOption.APPEND);
        var withoutFindings = balances.read(plan).rounds().getFirst();
        writeReferences(RealizedState.notCaptured());
        var withoutCapture = balances.read(plan);

        assertAll("the unreadable stores",
                () -> assertNull(withoutStatus.findingsCleared(), "no round record gives no cleared count"),
                () -> assertEquals(1, withoutStatus.findingsIntroduced(), "the findings ledger still answers"),
                () -> assertNull(withoutFindings.findingsCleared(), "a refused finding leaves the count unknown"),
                () -> assertNull(withoutFindings.findingsIntroduced(), "the introduced count is unknown as well"),
                () -> assertEquals(fixSize, withoutFindings.size(), "the size does not need the findings"),
                () -> assertNull(withoutCapture.sizeAtLanding(), "without a capture the size is unknown"));
    }

    @Test
    @DisplayName("over a torn or an unreadable change ledger is not complete")
    void tornLedgerIsNotComplete() throws Exception {
        var ledger = plan.resolve("change-ledger.jsonl");
        Files.writeString(ledger, "{\"kind\":", StandardOpenOption.APPEND);
        var torn = balances.read(plan);
        Files.delete(ledger);
        Files.createDirectory(ledger);
        var unreadable = balances.read(plan);

        assertAll("the change ledger that was not read whole",
                () -> assertEquals(1, torn.rounds().size(), "the readable fix is listed"),
                () -> assertFalse(torn.complete(), "the torn line may be a fix"),
                () -> assertFalse(unreadable.complete(), "an unreadable ledger is no plan without a fix"),
                () -> assertNull(unreadable.sizeBeforeFix(), "the first fix is not known"));
    }
}
