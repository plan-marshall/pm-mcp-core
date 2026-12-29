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

import org.junit.jupiter.api.Nested;
import de.planmarshall.core.log.CoreLogMessages;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.LogAsserts;
import org.junit.jupiter.api.io.TempDir;
import java.time.ZoneOffset;
import java.time.Clock;
import java.nio.file.Files;
import java.io.IOException;
import org.easymock.CaptureType;
import static org.easymock.EasyMock.newCapture;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.WorkflowStatus.Integrity;
import de.planmarshall.core.store.WorkflowStatus.Integrity.GitPart;

/**
 * The raise of the condition {@code integrity_breach} and its list of causes (PLAN-CL-17 D5): one raise sets the
 * condition or adds a cause, a cause held twice stays once, and the list round-trips through the codec. The digests
 * are SHA-256 wire values, so repeat literals are the contract here.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Integrity breach raise and cause list")
class IntegrityBreachRaiseTest {

    private static final Instant AT = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    private static final Instant LATER = AT.plusSeconds(Generators.longs(1, 3_600).next());
    private static final String RECORDED = Generators.strings("0123456789abcdef", 64, 64).next();
    private static final String CURRENT = distinctDigest(RECORDED);
    private static final long RECORDED_SIZE = Generators.longs(10, 1_000).next();
    private static final long CURRENT_SIZE = Generators.longs(10, 1_000).next();
    private static final Path FILE = Path.of("/base/projects/p/plans/workflow-engine/mcp/status.json");

    private static String distinctDigest(String other) {
        var digest = Generators.strings("0123456789abcdef", 64, 64).next();
        while (digest.equals(other)) {
            digest = Generators.strings("0123456789abcdef", 64, 64).next();
        }
        return digest;
    }

    private static Integrity storeCause() {
        return Integrity.builder()
                .kind("store_tampered")
                .store("mcp/status.json")
                .recordedSize(RECORDED_SIZE)
                .currentSize(CURRENT_SIZE)
                .recordedDigest(RECORDED)
                .currentDigest(CURRENT)
                .parts(List.of())
                .build();
    }

    private static Integrity gitCause() {
        return Integrity.builder()
                .kind("git_metadata_changed")
                .parts(List.of(new GitPart("config", RECORDED, CURRENT, null),
                        new GitPart("hooks/pre-commit", RECORDED, CURRENT, "0755")))
                .build();
    }

    private static WorkflowStatus status() {
        return WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId("workflow-engine")
                .phase("phase-5-execute")
                .state("execute.run")
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .slots(Map.of())
                .createdAt(AT)
                .phaseEnteredAt(AT)
                .updatedAt(AT)
                .retained(Map.of())
                .build();
    }

    @Test
    @DisplayName("a raise on a scope without a condition sets the breach with its cause")
    void raiseSetsBreachOnCleanScope() {
        var raised = IntegrityBreachRaise.raised(status(), storeCause(), AT);

        var condition = raised.condition().orElseThrow();
        assertEquals("integrity_breach", condition.kind(), "the kind is the integrity breach");
        assertEquals(List.of(storeCause()), condition.integrities(), "the cause list holds the raised cause");
        assertTrue(condition.facts().contains("store_tampered"), "the facts name the cause kind");
        assertTrue(condition.facts().contains("mcp/status.json"), "the facts name the breached store");
    }

    @Test
    @DisplayName("a second cause of another kind joins the list and the first stays")
    void secondCauseJoinsList() {
        var first = IntegrityBreachRaise.raised(status(), storeCause(), AT);
        var second = IntegrityBreachRaise.raised(first, gitCause(), LATER);

        var condition = second.condition().orElseThrow();
        assertEquals(List.of(storeCause(), gitCause()), condition.integrities(),
                "both causes are held in raise order");
        assertEquals(AT, condition.raisedAt(), "the raise instant of the first cause is kept");
    }

    @Test
    @DisplayName("a cause raised twice is held once")
    void duplicateCauseHeldOnce() {
        var first = IntegrityBreachRaise.raised(status(), storeCause(), AT);
        var second = IntegrityBreachRaise.raised(first, storeCause(), LATER);

        assertEquals(first, second, "the second raise of the same cause changes nothing");
        assertEquals(1, second.condition().orElseThrow().integrities().size(),
                "the cause appears exactly once in the list");
    }

    @Test
    @DisplayName("a cause raised again with fresh facts refreshes in place and never duplicates")
    void duplicateCauseWithFreshFactsRefreshes() {
        var fresher = Integrity.builder()
                .kind("store_tampered")
                .store("mcp/status.json")
                .recordedSize(RECORDED_SIZE)
                .currentSize(CURRENT_SIZE + 1)
                .recordedDigest(RECORDED)
                .currentDigest(distinctDigest(CURRENT))
                .parts(List.of())
                .build();
        var first = IntegrityBreachRaise.raised(status(), storeCause(), AT);

        var second = IntegrityBreachRaise.raised(first, fresher, LATER);

        assertEquals(List.of(fresher), second.condition().orElseThrow().integrities(),
                "the refreshed cause replaces the held one exactly once");
        var gitFirst = IntegrityBreachRaise.raised(status(), gitCause(), AT);
        var gitFresher = Integrity.builder()
                .kind("git_metadata_changed")
                .parts(List.of(new GitPart("config", RECORDED, distinctDigest(CURRENT), null)))
                .build();
        var gitSecond = IntegrityBreachRaise.raised(gitFirst, gitFresher, LATER);
        assertEquals(List.of(gitFresher), gitSecond.condition().orElseThrow().integrities(),
                "a second git change refreshes the one git cause");
    }

    @Test
    @DisplayName("a cause without its kind is refused with the integrity member named")
    void kindLessCauseRefused() {
        var raised = IntegrityBreachRaise.raised(status(), storeCause(), AT);
        var document = new String(WorkflowStatusCodec.write(raised), UTF_8)
                .replace("\"kind\":\"store_tampered\",", "");

        var bytes = document.getBytes(UTF_8);
        var thrown = assertThrows(StoreRefusal.class,
                () -> WorkflowStatusCodec.read(FILE, bytes),
                "a kind-less cause is refused");

        assertTrue(thrown.getMessage().contains("integrity"), "the refusal names the integrity member");
    }

    @Test
    @DisplayName("a git part without its path is refused with the parts member named")
    void pathLessPartRefused() {
        var raised = IntegrityBreachRaise.raised(status(), gitCause(), AT);
        var document = new String(WorkflowStatusCodec.write(raised), UTF_8)
                .replace("\"path\":\"config\",", "");

        var bytes = document.getBytes(UTF_8);
        var thrown = assertThrows(StoreRefusal.class,
                () -> WorkflowStatusCodec.read(FILE, bytes),
                "a path-less part is refused");

        assertTrue(thrown.getMessage().contains("parts"), "the refusal names the parts member");
    }

    @Test
    @DisplayName("a raise replaces another condition of the scope")
    void raiseReplacesOtherCondition() {
        var other = status().toBuilder()
                .pendingCondition(WorkflowStatus.PendingCondition.builder()
                        .kind("precondition_unmet")
                        .remedyAttempts(1)
                        .integrities(List.of())
                        .facts("{\"reason\":\"grant_missing\"}")
                        .raisedAt(AT)
                        .build())
                .build();

        var raised = IntegrityBreachRaise.raised(other, gitCause(), LATER);

        assertEquals(List.of(gitCause()), raised.condition().orElseThrow().integrities(),
                "the breach replaces the other condition");
    }

    @Test
    @DisplayName("the cause list round-trips through the codec")
    void causeListRoundTrips() {
        var raised = IntegrityBreachRaise.raised(status(), storeCause(), AT);
        var withGit = IntegrityBreachRaise.raised(raised, gitCause(), LATER);

        var read = WorkflowStatusCodec.read(FILE, WorkflowStatusCodec.write(withGit));

        assertEquals(withGit.condition(), read.condition(), "the condition survives the codec round trip");
    }

    @Test
    @DisplayName("a cause of an unknown kind is refused with the member named")
    void unknownCauseKindRefused() {
        var raised = IntegrityBreachRaise.raised(status(), storeCause(), AT);
        var document = new String(WorkflowStatusCodec.write(raised), UTF_8)
                .replace("store_tampered", "store_forged");

        var bytes = document.getBytes(UTF_8);
        var thrown = assertThrows(StoreRefusal.class,
                () -> WorkflowStatusCodec.read(FILE, bytes),
                "an unknown integrity kind is refused");

        assertTrue(thrown.getMessage().contains("integrity"), "the refusal names the integrity member");
    }

    @Test
    @DisplayName("a matching scope raises nothing: no condition is invented")
    void matchingScopeRaisesNothing() {
        var clean = status();

        assertTrue(clean.condition().isEmpty(), "a clean scope carries no condition at all");
        assertEquals(clean, IntegrityBreachRaise.raised(clean, null, AT),
                "raising no cause leaves the clean scope unchanged");
    }

    /** Raises over the stored status of a plan; the condition kinds and wait reasons are the contract's literals. */
    @Nested
    @DisplayName("over a stored condition")
    class OverAStoredCondition {

        @TempDir
        Path base;

        private JournalScope scope;
        private MetricsStore metrics;
        private final RecordingLockManager locks = new RecordingLockManager();

        private void store(String kind, String facts) throws IOException {
            scope = JournalScope.plan(base, "project-a", "workflow-engine");
            metrics = new MetricsStore(scope);
            Files.createDirectories(scope.journalFile().getParent());
            var held = status().toBuilder().pendingCondition(WorkflowStatus.PendingCondition.builder().kind(kind)
                    .remedyAttempts(0).integrities(List.of()).facts(facts).raisedAt(AT).build()).build();
            try (var lock = locks.openTransaction()) {
                lock.acquire(scope.lockKey());
                var write = ScopeTransaction.open(lock, scope, AuditSinkDoubles.capturing(newCapture(CaptureType.ALL)),
                        Clock.fixed(AT, ZoneOffset.UTC));
                new WorkflowStatusStore(scope).write(write, held);
                metrics.append(write, HoldWaitRowsTest.row(WaitReason.CI, AT.minusSeconds(60), 60_000));
                write.commit();
            }
        }

        private boolean raise(Instant at) {
            try (var lock = locks.openTransaction()) {
                lock.acquire(scope.lockKey());
                return IntegrityBreachRaise.raise(lock, scope,
                        AuditSinkDoubles.capturing(newCapture(CaptureType.ALL)), Clock.fixed(at, ZoneOffset.UTC),
                        gitCause(), at);
            }
        }

        private WorkflowStatus.PendingCondition stored() {
            return new WorkflowStatusStore(scope).read().orElseThrow().condition().orElseThrow();
        }

        @Test
        @DisplayName("a breach that replaces a condition hold writes the condition_hold row up to the raise")
        void replacedHoldLeavesItsRow() throws Exception {
            store("precondition_unmet", "{}");

            assertTrue(raise(LATER), "the breach is raised over the condition");

            assertEquals(HoldWaitRowsTest.row(WaitReason.CONDITION_HOLD, AT, LATER.toEpochMilli() - AT.toEpochMilli()),
                    metrics.snapshot().waitRows().getLast(), "the row spans the replaced hold");
            assertEquals("integrity_breach", stored().kind(), "the breach is the condition now");
        }

        @Test
        @DisplayName("a second cause of a standing breach and a condition that is no hold write no row")
        void noHoldNoRow() throws Exception {
            store("job_incomplete", "{}");

            raise(LATER);

            assertEquals(1, metrics.snapshot().waitRows().size(), "a condition without an act leaves no row");
        }

        @Test
        @DisplayName("a breach over edited metrics is raised, leaves the edit as it is and logs the lost row")
        void editedMetricsStayAsTheyAre() throws Exception {
            store("precondition_unmet", "{}");
            var edited = Files.readString(metrics.store()).replace("\"ci\"", "\"git\"");
            Files.writeString(metrics.store(), edited);

            assertTrue(raise(LATER), "the breach is raised beside the edited file");

            assertEquals(edited, Files.readString(metrics.store()), "the edit is left for the digest check");
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    CoreLogMessages.WARN.HOLD_WAIT_UNRECORDED.resolveIdentifierString());
        }
    }
}
