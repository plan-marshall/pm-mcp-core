/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import static de.planmarshall.workflow.engine.EngineFixtures.EXECUTE;
import static de.planmarshall.workflow.engine.EngineFixtures.planStatus;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import org.easymock.Capture;
import org.easymock.CaptureType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.FixBalance;
import de.planmarshall.core.findings.FixBalance.Round;
import de.planmarshall.core.findings.FixBalance.Size;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.engine.RemediationOffer.CeilingSource;
import de.planmarshall.workflow.engine.RemediationOffer.ChoiceBasis;
import de.planmarshall.workflow.engine.RemediationOffer.Counter;
import de.planmarshall.workflow.engine.RemediationOffer.DecisionLog;
import de.planmarshall.workflow.engine.RemediationOffer.DecisionRecord;
import de.planmarshall.workflow.engine.RemediationOffer.DecisionRequest;
import de.planmarshall.workflow.verify.RemediationAction;

/**
 * The figures of the previous fix in the facts of the next decision of the same unit (PM-WF-7; Store Schemas § Fix
 * Attribution and § Fix Size), and the control that nothing decides by them. The unit ids, the fact names and
 * {@code unknown} are contract values.
 */
@EnableGeneratorController
@DisplayName("Fix balance in the decision facts")
class FixBalanceFactsTest {

    private static final String UNIT = "remediation.ci-failure";
    private static final long CEILING = 3;

    private static Round round(RemediationClass remediationClass, int number, int cleared, int introduced, Size size) {
        return Round.builder().remediation(new RemediationRound(remediationClass, number))
                .commitSha(String.valueOf(number).repeat(40)).findingsCleared(cleared).findingsIntroduced(introduced)
                .size(size).build();
    }

    private static FixBalance balance(List<Round> rounds, Size before, Size landed) {
        return FixBalance.builder().rounds(rounds).sizeBeforeFix(before).sizeAtLanding(landed).binaryFiles(List.of())
                .complete(true).build();
    }

    @Test
    @DisplayName("name the last round of the unit's class with its figures, the sizes and what an attribution means")
    void namesThePreviousRound() {
        int introduced = Generators.integers(0, 40).next();
        var previous = round(RemediationClass.CI_FAILURE, 2, 4, introduced, new Size(12, 3));
        var balance = balance(List.of(round(RemediationClass.CI_FAILURE, 1, 9, 9, new Size(1, 1)), previous,
                round(RemediationClass.ANALYSIS, 3, 8, 8, new Size(2, 2))), new Size(40, 5), new Size(60, 9));

        var facts = FixBalanceFacts.of(UNIT, balance).orElseThrow();

        assertAll("the facts of the next decision",
                () -> assertEquals(previous, facts.round(), "the last round of the unit's class is named"),
                () -> assertEquals(Map.of("previous_fix_round", "2", "findings_cleared", "4", "findings_introduced",
                                String.valueOf(introduced), "fix_size", "+12 -3", "size_before_fix", "+40 -5",
                                "size_at_landing", "+60 -9", "rounds_complete", "true", "attribution",
                                FixBalance.ATTRIBUTION_NOTE), facts.asFacts(),
                        "the rendered facts state every figure"));
    }

    @Test
    @DisplayName("state a figure that could not be read as unknown")
    void unknownFigures() {
        var facts = FixBalanceFacts.of(UNIT, balance(List.of(Round.builder().remediation(
                new RemediationRound(RemediationClass.CI_FAILURE, 1)).commitSha("1".repeat(40)).build()), null, null))
                .orElseThrow().asFacts();

        assertAll("the unknown facts",
                () -> assertEquals("unknown", facts.get("findings_cleared"), "the cleared count is unknown"),
                () -> assertEquals("unknown", facts.get("findings_introduced"), "the introduced count is unknown"),
                () -> assertEquals("unknown", facts.get("fix_size"), "the size of the fix is unknown"),
                () -> assertEquals("unknown", facts.get("size_at_landing"), "the size of the change is unknown"));
    }

    @Test
    @DisplayName("say that a round may be missing when the change ledger was not read whole")
    void incompleteBalanceIsStated() {
        var readable = round(RemediationClass.CI_FAILURE, 1, 1, 0, new Size(1, 1));
        var balance = FixBalance.builder().rounds(List.of(readable)).binaryFiles(List.of()).complete(false).build();

        var unread = FixBalance.builder().rounds(List.of()).binaryFiles(List.of()).complete(false).build();

        var facts = FixBalanceFacts.of(UNIT, balance).orElseThrow().asFacts();
        var withoutRound = FixBalanceFacts.of(UNIT, unread).orElseThrow().asFacts();

        assertAll("the facts over a ledger with an unreadable line",
                () -> assertEquals("1", facts.get("previous_fix_round"), "the readable round is named"),
                () -> assertEquals("false", facts.get("rounds_complete"), "a later round may be missing"),
                () -> assertEquals("unknown", withoutRound.get("previous_fix_round"), "no round could be read"),
                () -> assertEquals("unknown", withoutRound.get("fix_size"), "no size of a fix is known"),
                () -> assertEquals("false", withoutRound.get("rounds_complete"), "the only round may be missing"));
    }

    @Test
    @DisplayName("name a round when the change ledger was read whole")
    void completeFactsNameARound() {
        var withoutRound = FixBalanceFacts.builder().complete(true);

        assertThrows(IllegalArgumentException.class, withoutRound::build, "a complete balance names the round");
    }

    @Test
    @DisplayName("are absent when no fix of the unit's class landed")
    void absentWithoutFixOfTheClass() {
        var balance = balance(List.of(round(RemediationClass.ANALYSIS, 1, 1, 0, new Size(1, 1))), null, null);

        assertAll("no previous fix",
                () -> assertEquals(Optional.empty(), FixBalanceFacts.of(UNIT, balance),
                        "a fix of another class is not the unit's"),
                () -> assertEquals(Optional.empty(), FixBalanceFacts.of("git.commit_and_push", balance),
                        "a unit that is no remediation has none"));
    }

    @Test
    @DisplayName("change no transition: a plan with fixes ten times as large takes the same ones")
    void tenTimesLargerFixesTakeTheSameTransitions() {
        int lines = Generators.integers(1, 200).next();

        var small = remediate(lines);
        var large = remediate(10 * lines);

        assertAll("the two runs",
                () -> assertEquals(small.transitions(), large.transitions(), "both plans take the same transitions"),
                () -> assertEquals(small.status(), large.status(), "both plans charge the same budgets"),
                () -> assertEquals(CEILING, small.told().size(), "each fix after the first is told to its decision"),
                () -> assertNotEquals(small.told(), large.told(), "the decisions were told different sizes"));
    }

    @Test
    @DisplayName("reach no other production class than the report, the record of a choice and the facts")
    void noOtherClassReadsTheBalance() throws Exception {
        var root = Path.of("src/main/java");
        List<String> readers;
        try (var files = Files.walk(root)) {
            // a package description names types and holds no code
            readers = files.filter(file -> file.toString().endsWith(".java"))
                    .filter(file -> !file.endsWith("package-info.java")).filter(FixBalanceFactsTest::namesBalance)
                    .map(file -> file.getFileName().toString()).sorted().toList();
        }

        assertEquals(List.of("CompletionSections.java", "FixBalanceFacts.java", "FixBalanceSection.java",
                        "PlanCompletionReport.java", "RemediationOffer.java"), readers,
                "no guard, budget or trigger reads the balance");
    }

    private static boolean namesBalance(Path file) {
        try {
            return Files.readString(file).contains("FixBalance");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** What one run of the unit did: its transitions, the plan's status and what its choices were told. */
    private record Run(List<String> transitions, WorkflowStatus status, List<FixBalanceFacts> told) {
    }

    /** Decides and fixes until the budget is spent, each fix as large as given and net worse. */
    private static Run remediate(int lines) {
        DecisionLog log = createMock(DecisionLog.class);
        Capture<DecisionRecord> records = newCapture(CaptureType.ALL);
        log.append(capture(records));
        expectLastCall().anyTimes();
        replay(log);
        var transitions = new ArrayList<String>();
        var rounds = new ArrayList<Round>();
        var status = planStatus(EXECUTE, "execute.replan");
        for (var number = 1; number <= CEILING + 1; number++) {
            var balance = balance(rounds, new Size(5, 0), new Size(5 + lines * rounds.size(), 0));
            var counter = new Counter(rounds.size(), CEILING, CeilingSource.CALL_ARGUMENT);
            var outcome = RemediationOffer.decide(UNIT, "finalize.remediate-ci", DecisionRequest.builder()
                    .boundActions(Set.of(RemediationAction.FIX)).counters(Map.of(RemediationAction.FIX, counter))
                    .inWorktree(true).build(), log);
            RemediationOffer.appendChoose(UNIT, "finalize.remediate-ci", RemediationAction.FIX, "a summary",
                    new ChoiceBasis(80, Map.of(), FixBalanceFacts.of(UNIT, balance).orElse(null)), log);
            var charge = LoopBackBudget.policyFix(status, "ci-failure", CEILING, LoopBackBudget.FixAttempt.FIXED);
            transitions.add(outcome.offered() + " " + charge.getClass().getSimpleName());
            if (charge instanceof LoopBackBudget.Charge.Granted granted) {
                status = granted.status();
                rounds.add(round(RemediationClass.CI_FAILURE, number, 0, 1, new Size(lines, 0)));
            }
        }
        return new Run(transitions, status, records.getValues().stream().map(DecisionRecord::fixBalance)
                .filter(Objects::nonNull).toList());
    }
}
