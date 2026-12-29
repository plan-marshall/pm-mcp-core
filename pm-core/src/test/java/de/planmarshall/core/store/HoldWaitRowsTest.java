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

import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.store.MetricsRow.Phase;
import de.planmarshall.core.store.WorkflowStatus.PendingCondition;

/**
 * The rows of a hold that ended outside the engine, and which conditions are such a hold. The phase, the condition kinds
 * and the facts are the contract's literals.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Hold wait rows")
class HoldWaitRowsTest {

    private static final String PHASE = "phase-5-execute";

    @TempDir
    Path base;

    private Instant since;
    private Duration held;
    private JournalScope scope;
    private MetricsStore metrics;

    /** @return a row of the phase the tests of a hold use */
    static WaitRow row(WaitReason reason, Instant startedAt, long durationMs) {
        return WaitRow.builder().phase(Phase.PHASE_5_EXECUTE).waitReason(reason).deliberate(reason.deliberate())
                .durationMs(durationMs).startedAt(startedAt).build();
    }

    @BeforeEach
    void createScope() throws Exception {
        since = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        held = Duration.ofSeconds(Generators.longs(3_600, 86_400).next());
        scope = JournalScope.plan(base, "project-a", "plan-a");
        metrics = new MetricsStore(scope);
        Files.createDirectories(scope.journalFile().getParent());
    }

    private List<WaitRow> rows(List<SleepSpan> spans) {
        return HoldWaitRows.of(scope, WaitReason.STALLED, PHASE, since, since.plus(held), spans);
    }

    private void assertLossIsLogged() {
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                CoreLogMessages.WARN.HOLD_WAIT_UNRECORDED.resolveIdentifierString());
    }

    @Test
    @DisplayName("a hold gives one row, and a sleep inside it is a row of its own")
    void rowsOfAHold() {
        var slept = new SleepSpan(since.plusSeconds(600), Duration.ofSeconds(300), since.plusSeconds(900));

        assertAll("the rows of the hold",
                () -> assertEquals(List.of(row(WaitReason.STALLED, since, held.toMillis())), rows(List.of()),
                        "the hold is one row over its whole span"),
                () -> assertEquals(List.of(WaitReason.STALLED, WaitReason.ASLEEP, WaitReason.STALLED),
                        rows(List.of(slept)).stream().map(WaitRow::waitReason).toList(),
                        "the sleep is cut out of the hold"));
    }

    @Test
    @DisplayName("an epic, an unknown phase and a hold that ends where it began give no row")
    void noRow() {
        var epic = JournalScope.epic(base, "project-a", "epic-a");
        var end = since.plus(held);

        assertAll("the holds without a row",
                () -> assertEquals(List.of(), HoldWaitRows.of(epic, WaitReason.STALLED, PHASE, since, end, List.of()),
                        "an epic has no phase to record under"),
                () -> assertEquals(List.of(),
                        HoldWaitRows.of(scope, WaitReason.STALLED, "aborted", since, end, List.of()),
                        "the metrics do not know the phase"),
                () -> assertEquals(List.of(),
                        HoldWaitRows.of(scope, WaitReason.STALLED, PHASE, since, since, List.of()),
                        "a hold without a duration has no row"));
    }

    @Test
    @DisplayName("metrics that are no document give no row, and the loss is logged")
    void unreadableMetrics() throws Exception {
        Files.writeString(metrics.store(), "{");

        assertEquals(List.of(), rows(List.of()), "nothing can be added to a broken file");
        assertLossIsLogged();
    }

    @Test
    @DisplayName("metrics that differ from their recorded digest give no row, and the loss is logged")
    void editedMetrics() throws Exception {
        try (var lock = new RecordingLockManager().openTransaction()) {
            lock.acquire(scope.lockKey());
            var write = ScopeTransaction.open(lock, scope, AuditSinkDoubles.capturing(newCapture(CaptureType.ALL)),
                    Clock.fixed(since, ZoneOffset.UTC));
            metrics.append(write, row(WaitReason.CI, since, 1_000));
            write.commit();
        }
        assertEquals(1, rows(List.of()).size(), "the file as it was written takes the row");
        Files.writeString(metrics.store(), Files.readString(metrics.store()).replace("\"ci\"", "\"git\""));

        assertEquals(List.of(), rows(List.of()), "an edited file is left for the digest check");
        assertLossIsLogged();
    }

    @ParameterizedTest(name = "{0} {1}: {2}")
    @DisplayName("a condition is a hold when only the operator clears it")
    @CsvSource(delimiter = '|', textBlock = """
            precondition_unmet    | {}                                            | true
            footprint_violation   | {"kind":"protected_path"}                     | true
            footprint_violation   | {"paths":["a","b"],"kind":"baseline_dirty"}   | true
            footprint_violation   | {"kind":"boundary"}                           | false
            footprint_violation   | {"cause":{"kind":"protected_path"}}           | false
            footprint_violation   | {"kind":7}                                    | false
            footprint_violation   | {}                                            | false
            footprint_violation   | {broken}                                      | false
            job_incomplete        | {"kind":"protected_path"}                     | false
            config_drift          | {}                                            | false
            guard_indeterminate   | {}                                            | false
            """)
    void conditionsThatAreAHold(String kind, String facts, boolean hold) {
        var condition = PendingCondition.builder().kind(kind).remedyAttempts(0).integrities(List.of()).facts(facts)
                .raisedAt(since).build();

        assertEquals(hold, condition.awaitsOperator(), "only an act of the operator makes it a hold");
    }
}
