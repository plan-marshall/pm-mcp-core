/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.tools.concurrent.Ticker;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.config.LimitProperties;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.NeedsOperatorSource.Kind;
import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.core.store.CiWaitRecord;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.runtime.job.SeededWaitBudget;
import de.planmarshall.runtime.job.SeededWaitBudget.WaitKind;
import de.planmarshall.runtime.start.OverdueWaitDetector.OperatorPort;
import de.planmarshall.runtime.start.OverdueWaitDetector.View;
import de.planmarshall.runtime.start.OverdueWaitDetector.Wait;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The overdue wait detection and its limits resource (Runtime Lifecycle Specification, Overdue Waits; Timeouts &amp;
 * Budgets Specification, Overdue Factor and Long-Wait Factor). The factor values and the stalled threshold block are the
 * specification's contract values; the fixture's spans are contract boundary values.
 */
@EnableGeneratorController
@DisplayName("Overdue wait detection")
class OverdueWaitDetectorTest {

    @Nested
    @DisplayName("limits resource")
    class Limits {

        private static final String RESOURCE = StalledScopeDetector.LIMITS;
        private static final String OVERDUE_KEY = "pm.runtime.overdue-factor";
        private static final String LONG_WAIT_KEY = "pm.runtime.long-wait-factor";

        @Test
        @DisplayName("the overdue factor is read from the limits resource as three")
        void overdueFactorReadFromResource() {
            // contract: the overdue factor is 3 (Timeouts & Budgets Specification, Overdue Factor)
            assertAll(
                    () -> assertEquals(3, LimitProperties.read(RESOURCE, OVERDUE_KEY),
                            "the overdue factor is read as three"),
                    () -> assertEquals(3, OverdueWaitDetector.OVERDUE_FACTOR,
                            "the detector constant is the resource value"));
        }

        @Test
        @DisplayName("the long-wait factor is read from the limits resource as ten")
        void longWaitFactorReadFromResource() {
            // contract: the long-wait factor is 10 (Timeouts & Budgets Specification, Long-Wait Factor)
            assertAll(
                    () -> assertEquals(10, LimitProperties.read(RESOURCE, LONG_WAIT_KEY),
                            "the long-wait factor is read as ten"),
                    () -> assertEquals(10, OverdueWaitDetector.LONG_WAIT_FACTOR,
                            "the detector constant is the resource value"));
        }

        @Test
        @DisplayName("the factor constants follow the resource the class loads, never a fixed number")
        void factorConstantsFollowLoadedResource() throws Exception {
            // contract: 7, 11 and alternate-limits.properties are the fixture's own values
            var alternate = "/de/planmarshall/runtime/start/alternate-limits.properties";
            var loader = new AlternateLimitsLoader(getClass().getClassLoader(), StalledScopeDetector.LIMITS,
                    alternate);

            var loaded = Class.forName(OverdueWaitDetector.class.getName(), true, loader);

            assertAll(
                    () -> assertEquals(7L, loaded.getField("OVERDUE_FACTOR").get(null),
                            "the overdue factor follows the loaded resource"),
                    () -> assertEquals(11L, loaded.getField("LONG_WAIT_FACTOR").get(null),
                            "the long-wait factor follows the loaded resource"));
        }

        @Test
        @DisplayName("a missing factor key fails the detector's load, never defaulted")
        void missingFactorKeyFailsLoad() {
            var loader = new AlternateLimitsLoader(getClass().getClassLoader(), StalledScopeDetector.LIMITS,
                    "/de/planmarshall/runtime/start/missing-factor-limits.properties");
            var detectorClass = OverdueWaitDetector.class.getName();
            assertThrows(ExceptionInInitializerError.class,
                    () -> Class.forName(detectorClass, true, loader),
                    "the detector's load fails on a missing factor key");
        }

        @Test
        @DisplayName("a non-numeric factor value fails the detector's load, never defaulted")
        void nonNumericFactorValueFailsLoad() {
            var loader = new AlternateLimitsLoader(getClass().getClassLoader(), StalledScopeDetector.LIMITS,
                    "/de/planmarshall/runtime/start/non-numeric-factor-limits.properties");
            var detectorClass = OverdueWaitDetector.class.getName();
            assertThrows(ExceptionInInitializerError.class,
                    () -> Class.forName(detectorClass, true, loader),
                    "the detector's load fails on a non-numeric factor value");
        }

        @Test
        @DisplayName("the stalled threshold block between its tags stays byte-identical to the base text")
        void stalledThresholdBlockStaysByteIdentical() throws Exception {
            // contract: the include block of Timeouts & Budgets Specification, Stalled Threshold, at d9f4aa11
            var expected = """
                    # tag::stalled-threshold[]
                    pm.runtime.stalled-threshold-seconds=600
                    # end::stalled-threshold[]
                    """;
            try (var in = OverdueWaitDetectorTest.class.getResourceAsStream(RESOURCE)) {
                assertNotNull(in, "the limits resource must be readable");
                var text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                assertTrue(text.contains(expected), "the stalled-threshold include block stays byte-identical");
            }
        }
    }

    @Nested
    @DisplayName("thresholds and cause")
    class Thresholds {

        @Test
        @DisplayName("no observed change at three times the expected duration is overdue and one second below is not")
        void noChangeThresholdBoundary() {
            var detector = detector();
            var status = planStatus();
            var expected = expected();
            var threshold = expected.multipliedBy(OverdueWaitDetector.OVERDUE_FACTOR).toSeconds();
            var now = at();

            var below = detector.detect(view(status), waitFixture(expected, threshold - 1, threshold - 1, Duration.ZERO),
                    now);
            var exactly = detector.detect(view(status),
                    waitFixture(expected, threshold, threshold, Duration.ZERO), now.plusSeconds(1));
            var above = detector.detect(view(status),
                    waitFixture(expected, threshold + 1, threshold + 1, Duration.ZERO), now.plusSeconds(2));

            assertAll(
                    () -> assertNull(below.hold(), "one second below the threshold is never overdue"),
                    () -> assertEquals(0, below.needsOperator(), "no operator item below the threshold"),
                    () -> assertNotNull(exactly.hold(), "the value exactly at the threshold is overdue"),
                    () -> assertEquals(Hold.Cause.NO_CHANGE, exactly.hold().cause(), "the cause is no_change"),
                    () -> assertEquals(1, exactly.needsOperator(), "an overdue scope needs the operator"),
                    () -> assertNotNull(above.hold(), "past the threshold is overdue"));
        }

        @Test
        @DisplayName("a wait that lasted ten times the expected duration with changes is long_running")
        void longRunningWithChanges() {
            var detector = detector();
            var status = planStatus();
            var expected = expected();
            var span = expected.multipliedBy(OverdueWaitDetector.LONG_WAIT_FACTOR).toSeconds();
            var now = at();

            var first = detector.detect(view(status),
                    waitFixture(expected, expected.toSeconds(), span, Duration.ZERO), now);
            var second = detector.detect(view(status),
                    waitFixture(expected, expected.toSeconds(), span + 30, Duration.ZERO), now.plusSeconds(30));

            assertAll(
                    () -> assertNotNull(first.hold(), "a long-running wait is overdue"),
                    () -> assertEquals(Hold.Cause.LONG_RUNNING, first.hold().cause(), "the cause is long_running"),
                    () -> assertNotNull(second.hold(), "a long_running hold stands while the wait lasts"),
                    () -> assertEquals(Hold.Cause.LONG_RUNNING, second.hold().cause(), "the cause stays long_running"),
                    () -> assertEquals(1, records.size(), "one episode appends one record"));
        }

        @Test
        @DisplayName("two waits with different expected durations become overdue at different spans")
        void differentExpectedDurationsDiffer() {
            var detector = detector();
            var first = planStatus();
            var second = planStatus();
            var shortExpected = Duration.ofSeconds(60);
            var longExpected = Duration.ofSeconds(120);

            var shortWait = detector.detect(view(first),
                    waitFixture(shortExpected, 180, 180, Duration.ZERO), at());
            var longWait = detector.detect(view(second),
                    waitFixture(longExpected, 180, 180, Duration.ZERO), at());

            assertAll(
                    () -> assertNotNull(shortWait.hold(), "the shorter expected duration is overdue"),
                    () -> assertEquals(Hold.Cause.NO_CHANGE, shortWait.hold().cause(), "the shorter one has no_change"),
                    () -> assertNull(longWait.hold(), "the longer expected duration is not yet overdue"));
        }

        @Test
        @DisplayName("time a provider deferred counts toward both spans")
        void deferredTimeCounts() {
            var detector = detector();
            var first = planStatus();
            var second = planStatus();
            var expected = expected();
            var threshold = expected.multipliedBy(OverdueWaitDetector.OVERDUE_FACTOR).toSeconds();

            var plain = detector.detect(view(first),
                    waitFixture(expected, threshold, threshold, Duration.ZERO), at());
            var deferred = detector.detect(view(second),
                    waitFixture(expected, threshold - 10, threshold - 10, Duration.ofSeconds(10)), at());

            assertAll(
                    () -> assertNotNull(plain.hold(), "the wait without deferral is overdue"),
                    () -> assertNotNull(deferred.hold(), "the deferred time counts toward the span"),
                    () -> assertEquals(plain.hold().cause(), deferred.hold().cause(),
                            "both reach the same cause at the same span"));
        }

        @Test
        @DisplayName("when both conditions hold the cause is long_running")
        void bothConditionsChooseLongRunning() {
            var detector = detector();
            var status = planStatus();
            var expected = expected();
            var noChange = expected.multipliedBy(OverdueWaitDetector.OVERDUE_FACTOR).toSeconds();
            var longRun = expected.multipliedBy(OverdueWaitDetector.LONG_WAIT_FACTOR).toSeconds();

            var activity = detector.detect(view(status),
                    waitFixture(expected, noChange, longRun, Duration.ZERO), at());

            assertNotNull(activity.hold(), "both conditions hold an overdue");
            assertEquals(Hold.Cause.LONG_RUNNING, activity.hold().cause(),
                    "when both conditions hold long_running wins");
        }

        @Test
        @DisplayName("a wait with expected duration zero is not overdue on its first read")
        void zeroExpectedDurationNotOverdue() {
            var detector = detector();
            var status = planStatus();

            var activity = detector.detect(view(status), waitFixture(Duration.ZERO, 0, 0, Duration.ZERO), at());

            assertAll(
                    () -> assertNull(activity.hold(), "a zero expected duration is not overdue on first read"),
                    () -> assertEquals(0, activity.needsOperator(), "a zero wait needs no operator item"),
                    () -> assertTrue(records.isEmpty(), "a zero expected duration writes no record"));
        }

        @Test
        @DisplayName("a change of cause continues the same episode and appends no second record")
        void causeChangeContinuesEpisode() {
            var detector = detector();
            var status = planStatus();
            var expected = expected();
            var noChange = expected.multipliedBy(OverdueWaitDetector.OVERDUE_FACTOR).toSeconds();
            var longRun = expected.multipliedBy(OverdueWaitDetector.LONG_WAIT_FACTOR).toSeconds();
            var now = at();

            var first = detector.detect(view(status),
                    waitFixture(expected, noChange, noChange, Duration.ZERO), now);
            var second = detector.detect(view(status),
                    waitFixture(expected, expected.toSeconds(), longRun, Duration.ZERO), now.plusSeconds(1));

            assertAll(
                    () -> assertEquals(Hold.Cause.NO_CHANGE, first.hold().cause(), "the first cause is no_change"),
                    () -> assertEquals(Hold.Cause.LONG_RUNNING, second.hold().cause(), "the new cause is long_running"),
                    () -> assertEquals(first.hold().holdId(), second.hold().holdId(),
                            "the same episode keeps its hold id"),
                    () -> assertEquals(first.hold().since(), second.hold().since(),
                            "the same episode keeps its start instant"),
                    () -> assertEquals(1, records.size(), "no second record is appended for the new cause"));
        }

        @Test
        @DisplayName("an expected duration whose threshold overflows is not overdue and throws nothing")
        void overflowExpectedDurationNeverThrows() {
            var detector = detector();
            var expected = Duration.ofSeconds(Long.MAX_VALUE);

            var activity = detector.detect(view(planStatus()),
                    waitFixture(expected, 0, 0, Duration.ZERO), at());

            assertNull(activity.hold(), "an unbounded expected duration is never overdue");
        }
    }

    @Nested
    @DisplayName("exclusions")
    class Exclusions {

        @Test
        @DisplayName("paused and pausing plans are never overdue")
        void pausedAndPausingNeverOverdue() {
            var detector = detector();
            var expected = expected();
            var threshold = expected.multipliedBy(OverdueWaitDetector.OVERDUE_FACTOR).toSeconds();
            var now = at();
            var pause = PlanPauseRecord.builder().point(PlanPauseRecord.AFTER_TASK)
                    .requestedAt(now).reachedAt(now).channel(PlanPauseRecord.CLI).build();
            var pausing = PlanPauseRecord.builder().point(PlanPauseRecord.AFTER_TASK)
                    .requestedAt(now).channel(PlanPauseRecord.CLI).build();
            var pausedStatus = planStatus().pause(pause).build();
            var pausingStatus = planStatus().pause(pausing).build();

            var paused = detector.detect(view(pausedStatus),
                    waitFixture(expected, threshold, threshold, Duration.ZERO), at());
            var pausingActivity = detector.detect(view(pausingStatus),
                    waitFixture(expected, threshold, threshold, Duration.ZERO), at());

            assertAll(
                    () -> assertNull(paused.hold(), "a paused plan is never overdue"),
                    () -> assertNull(pausingActivity.hold(), "a pausing plan is never overdue"));
        }

        @Test
        @DisplayName("a scope in an operator wait and a scope under an integrity hold are never overdue")
        void operatorWaitAndIntegrityHoldNeverOverdue() {
            var detector = detector();
            var expected = expected();
            var threshold = expected.multipliedBy(OverdueWaitDetector.OVERDUE_FACTOR).toSeconds();
            var condition = WorkflowStatus.PendingCondition.builder().kind("integrity_breach")
                    .remedyAttempts(0)
                    .integrities(List.of(WorkflowStatus.Integrity.builder().kind("enrolment_tampered")
                            .store("enrolment.json").recordedSize(1L).currentSize(2L)
                            .recordedDigest("0".repeat(64)).currentDigest("1".repeat(64))
                            .parts(List.of()).build()))
                    .facts("{}").raisedAt(at()).build();
            var held = planStatus().pendingCondition(condition).build();

            var operatorWait = detector.detect(View.of(project(), planStatus().build(), true),
                    waitFixture(expected, threshold, threshold, Duration.ZERO), at());
            var integrity = detector.detect(view(held),
                    waitFixture(expected, threshold, threshold, Duration.ZERO), at());

            assertAll(
                    () -> assertNull(operatorWait.hold(), "a scope in an operator wait is never overdue"),
                    () -> assertNull(integrity.hold(), "a scope under an integrity hold is never overdue"));
        }

        @Test
        @DisplayName("an otherwise overdue twin is overdue next to each excluded variant")
        void matchedOverdueTwin() {
            var detector = detector();
            var expected = expected();
            var threshold = expected.multipliedBy(OverdueWaitDetector.OVERDUE_FACTOR).toSeconds();

            var activity = detector.detect(view(planStatus()), waitFixture(expected, threshold, threshold, Duration.ZERO),
                    at());

            assertNotNull(activity.hold(), "the excluded controls have an otherwise overdue twin");
        }
    }

    @Nested
    @DisplayName("episodes, release and controls")
    class Episodes {

        @Test
        @DisplayName("one record per episode and the release is announced as plan.hold_released")
        void oneRecordPerEpisodeAndRelease() {
            var detector = detector();
            var status = planStatus();
            var expected = expected();
            var threshold = expected.multipliedBy(OverdueWaitDetector.OVERDUE_FACTOR).toSeconds();

            var now = at();
            var first = detector.detect(view(status), waitFixture(expected, threshold, threshold + 50, Duration.ZERO),
                    now);
            var second = detector.detect(view(status), waitFixture(expected, threshold + 1, threshold + 51, Duration.ZERO),
                    now.plusSeconds(1));
            var recordsAfterSecond = records.size();
            var openedAfterSecond = opened.size();
            var cleared = detector.detect(view(status), waitFixture(expected, 1, threshold + 52, Duration.ZERO),
                    now.plusSeconds(2));
            var releasedAfterClear = released.size();
            var newStall = detector.detect(view(status), waitFixture(expected, threshold, threshold + 53, Duration.ZERO),
                    now.plusSeconds(3));

            assertAll(
                    () -> assertNotNull(first.hold(), "the first detection opens an episode"),
                    () -> assertEquals(1, recordsAfterSecond, "a second detection appends nothing yet"),
                    () -> assertEquals(1, openedAfterSecond, "the hold is announced once"),
                    () -> assertNotNull(second.hold(), "the second detection still holds"),
                    () -> assertNull(cleared.hold(), "the next observed change clears a no_change hold"),
                    () -> assertEquals(1, releasedAfterClear, "the release is announced once"),
                    () -> assertEquals(OverdueWaitDetector.HOLD_RELEASED, releaseReports.getFirst(),
                            "the release report is plan.hold_released"),
                    () -> assertNotNull(newStall.hold(), "a later stall is a new episode"),
                    () -> assertEquals(2, records.size(), "the new episode appends its own record"));
        }

        @Test
        @DisplayName("a long_running hold stands until the wait ends")
        void longRunningStandsUntilWaitEnds() {
            var detector = detector();
            var status = planStatus();
            var expected = expected();
            var longRun = expected.multipliedBy(OverdueWaitDetector.LONG_WAIT_FACTOR).toSeconds();

            var now = at();
            var first = detector.detect(view(status), waitFixture(expected, 1, longRun, Duration.ZERO), now);
            var still = detector.detect(view(status), waitFixture(expected, 1, longRun + 10, Duration.ZERO),
                    now.plusSeconds(10));
            var ended = detector.detect(view(status.phase("completed").state("plan.completed").build()),
                    waitFixture(expected, 1, longRun + 20, Duration.ZERO), now.plusSeconds(20));

            assertAll(
                    () -> assertEquals(Hold.Cause.LONG_RUNNING, first.hold().cause(), "the wait is long running"),
                    () -> assertNotNull(still.hold(), "the long_running hold stands while the wait continues"),
                    () -> assertNull(ended.hold(), "the end of the wait clears the hold"),
                    () -> assertEquals(1, released.size(), "the end of the wait announces the release"));
        }

        @Test
        @DisplayName("a scope entering a different wait with no intervening read releases the old and records the new")
        void differentWaitStartsNewEpisode() {
            var detector = detector();
            var planId = RuntimeGenerators.planIds().next();
            var expected = expected();
            var threshold = expected.multipliedBy(OverdueWaitDetector.OVERDUE_FACTOR).toSeconds();
            var now = at();
            var firstStatus = planStatus().scopeId(planId).state("finalize.watch-ci").build();
            var secondStatus = planStatus().scopeId(planId).state("finalize.watch-review").build();

            var first = detector.detect(view(firstStatus),
                    waitFixture(expected, threshold, threshold, Duration.ZERO), now);
            var second = detector.detect(view(secondStatus),
                    waitFixture(expected, threshold, threshold, Duration.ZERO), now.plusSeconds(1));

            assertAll(
                    () -> assertEquals("finalize.watch-ci", first.hold().awaited().id(),
                            "the first wait keeps its awaited id"),
                    () -> assertEquals("finalize.watch-review", second.hold().awaited().id(),
                            "the second wait names its awaited id"),
                    () -> assertNotEquals(first.hold().holdId(), second.hold().holdId(), "the new wait gets its own hold id"),
                    () -> assertEquals(1, released.size(), "the old episode is released"),
                    () -> assertEquals(2, opened.size(), "each wait is announced once"),
                    () -> assertEquals(2, records.size(), "the new wait appends its own record"));
        }

        @Test
        @DisplayName("the matched control: changes within the span and an end within long-wait is never overdue")
        void matchedControlNeverOverdue() {
            var detector = detector();
            var status = planStatus();
            var expected = expected();
            var noChange = expected.multipliedBy(OverdueWaitDetector.OVERDUE_FACTOR).toSeconds();
            var longRun = expected.multipliedBy(OverdueWaitDetector.LONG_WAIT_FACTOR).toSeconds();

            var changing = detector.detect(view(status), waitFixture(expected, noChange - 1, longRun - 1, Duration.ZERO),
                    at());
            var ended = detector.detect(view(status.phase("completed").state("plan.completed").build()),
                    waitFixture(expected, 1, longRun - 2, Duration.ZERO), at().plusSeconds(1));

            assertAll(
                    () -> assertNull(changing.hold(), "changes within the span are never overdue"),
                    () -> assertNull(ended.hold(), "a wait that ends within the long-wait span is never overdue"),
                    () -> assertTrue(records.isEmpty(), "the matched control appends no record"));
        }

        @Test
        @DisplayName("derived on read: the status is unchanged, gains no overdue member and the detector stores none")
        void derivedOnReadNoMember() {
            var detector = detector();
            var status = planStatus().build();
            var expected = expected();
            var threshold = expected.multipliedBy(OverdueWaitDetector.OVERDUE_FACTOR).toSeconds();
            var before = WorkflowStatusCodec.write(status);

            detector.detect(view(status), waitFixture(expected, threshold, threshold, Duration.ZERO), at());

            var after = WorkflowStatusCodec.write(status);
            var components = Arrays.stream(WorkflowStatus.class.getRecordComponents())
                    .map(RecordComponent::getName).toList();
            var storedStatus = Arrays.stream(OverdueWaitDetector.class.getDeclaredFields())
                    .anyMatch(field -> WorkflowStatus.class.isAssignableFrom(field.getType()));
            assertAll(
                    () -> assertArrayEquals(before, after, "the detection writes nothing into the status"),
                    () -> assertFalse(components.stream().anyMatch(name -> name.toLowerCase().contains("overdue")),
                            "the status gains no overdue member"),
                    () -> assertFalse(storedStatus, "the detector keeps no status member of its own"));
        }

        @Test
        @DisplayName("a refused plan_overdue record leaves the episode open and the next detection records once")
        void auditFailureRetriesEpisodeRecord() {
            AuditSink failingAudit = createNiceMock(AuditSink.class);
            OverdueWaitDetector.OperatorPort failingPort = createNiceMock(OverdueWaitDetector.OperatorPort.class);
            failingAudit.append(anyObject());
            expectLastCall().andThrow(new UncheckedIOException(new IOException("audit sink down"))).once();
            failingAudit.append(anyObject());
            expectLastCall().andAnswer(() -> {
                records.add((AuditEvent) getCurrentArguments()[0]);
                return null;
            }).once();
            failingPort.holdOpened(anyObject());
            expectLastCall().andAnswer(() -> null).anyTimes();
            replay(failingAudit, failingPort);
            var retrying = new OverdueWaitDetector(failingAudit, failingPort);
            var status = planStatus();
            var expected = expected();
            var threshold = expected.multipliedBy(OverdueWaitDetector.OVERDUE_FACTOR).toSeconds();
            var now = at();
            var view = view(status);

            var atThreshold = waitFixture(expected, threshold, threshold, Duration.ZERO);
            assertThrows(UncheckedIOException.class,
                    () -> retrying.detect(view, atThreshold, now),
                    "the refused record fails the detection");
            var activity = retrying.detect(view, atThreshold, now.plusSeconds(1));

            assertAll(
                    () -> assertNotNull(activity.hold(), "the next detection still holds the scope"),
                    () -> assertEquals(1, records.size(), "the next detection records the episode once"));
        }

        @Test
        @DisplayName("the plan_overdue record carries the hold's details and its awaited equals the hold's value")
        void overdueRecordMatchesHold() {
            var detector = detector();
            var status = planStatus();
            var expected = expected();
            var threshold = expected.multipliedBy(OverdueWaitDetector.OVERDUE_FACTOR).toSeconds();
            var now = at();

            var activity = detector.detect(view(status), waitFixture(expected, threshold, threshold, Duration.ZERO), now);

            var hold = activity.hold();
            assertNotNull(hold, "the scope is overdue");
            var event = records.getFirst();
            var details = event.details();
            var awaited = hold.awaited();
            @SuppressWarnings("unchecked")
            var awaitedDetail = (Map<String, Object>) details.get("awaited");
            assertAll(
                    () -> assertEquals("plan_overdue", event.event(), "the record event is plan_overdue"),
                    () -> assertEquals("transition", event.category(), "the record category is transition"),
                    () -> assertEquals("warning", event.outcome(), "the record outcome is warning"),
                    () -> assertEquals(hold.state(), details.get("state"), "the record names the state"),
                    () -> assertEquals("no_change", details.get("cause"), "the record names the cause"),
                    () -> assertEquals("ci", details.get("wait_reason"), "the record names the wait reason"),
                    () -> assertEquals(hold.since().toString(), details.get("overdue_since"),
                            "the record names the overdue instant"),
                    () -> assertEquals(awaited.kind().wireName(), awaitedDetail.get("kind"),
                            "the awaited detail has the hold's kind"),
                    () -> assertEquals(awaited.id(), awaitedDetail.get("id"),
                            "the awaited detail has the hold's id"),
                    () -> assertEquals(awaited.since().toString(), awaitedDetail.get("since"),
                            "the awaited detail has the hold's since"),
                    () -> assertEquals(awaited.duration().toSeconds(), awaitedDetail.get("duration"),
                            "the awaited detail has the hold's duration"),
                    () -> assertEquals(awaited.lastObservedChange().toString(),
                            awaitedDetail.get("last_change"), "awaited detail has the hold's last change"));
        }
    }

    @Nested
    @DisplayName("scenarios on the real record and clock")
    class Scenarios {

        private OverdueWaitDetector clockDetector(Instant start) {
            wall = new AtomicReference<>(start);
            awake = new AtomicLong();
            sleep = new AtomicLong();
            Ticker awakeTicker = createMock(Ticker.class);
            expect(awakeTicker.read()).andAnswer(awake::get).anyTimes();
            replay(awakeTicker);
            Ticker sleepTicker = createMock(Ticker.class);
            expect(sleepTicker.read()).andAnswer(sleep::get).anyTimes();
            replay(sleepTicker);
            spanObserver = new SleepSpanObserver(awakeTicker, sleepTicker, SleepSpanObserver.THRESHOLD, wall::get);
            return new OverdueWaitDetector(audit, operator, spanObserver);
        }

        private void advanceTogether(Instant to) {
            var delta = Duration.between(wall.get(), to).toNanos();
            awake.addAndGet(delta);
            sleep.addAndGet(delta);
            wall.set(to);
        }

        private void advanceSleep(Instant to) {
            var delta = Duration.between(wall.get(), to).toNanos();
            sleep.addAndGet(delta);
            wall.set(to);
        }

        private String waitId() {
            return Generators.letterStrings(4, 10).next();
        }

        private WorkflowStatus status(String planId, String waitId, CiWaitRecord waitRecord) {
            return planStatus().scopeId(planId).state(waitId).updatedAt(waitRecord.since())
                    .ciWaits(Map.of(waitId, waitRecord)).build();
        }

        static Stream<Arguments> expectedSources() {
            // contract: the three sources of the expected duration and their seeded values
            return Stream.of(
                    Arguments.of("learned", 900L, null),
                    Arguments.of("operator budget", null, 1_800L),
                    Arguments.of("compiled fallback", null, null));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("expectedSources")
        @DisplayName("a CI wait unchanged past three expected durations is overdue with no_change and one record")
        void noChangeReachesOverdueFromEachExpectedSource(String source, Long learned, Long budget) {
            var start = at();
            var detector = clockDetector(start);
            var expected = SeededWaitBudget.expectedDuration(WaitKind.CI, learned, budget).orElseThrow();
            var waitId = waitId();
            var planId = RuntimeGenerators.planIds().next();
            var waitRecord = CiWaitRecord.builder().expectedDuration(expected).since(start)
                    .lastObservedChange(start).observedAt(start).build();
            var status = status(planId, waitId, waitRecord);
            var threshold = expected.multipliedBy(OverdueWaitDetector.OVERDUE_FACTOR);

            advanceTogether(start.plus(threshold.minusSeconds(1)));
            var below = detector.detect(view(status), wall.get());
            advanceTogether(start.plus(threshold));
            var activity = detector.detect(view(status), wall.get());

            var hold = activity.hold();
            assertNotNull(hold, "the unchanged CI wait is overdue at the threshold");
            var event = records.getFirst();
            @SuppressWarnings("unchecked")
            var awaitedDetail = (Map<String, Object>) event.details().get("awaited");
            assertAll("the CI wait fixture",
                    () -> assertNull(below.hold(), "one second below the threshold is not overdue"),
                    () -> assertEquals(Hold.Cause.NO_CHANGE, hold.cause(), "the cause is no_change"),
                    () -> assertEquals("no_change", event.details().get("cause"), "the record names no_change"),
                    () -> assertEquals("ci", event.details().get("wait_reason"), "the record names the wait reason"),
                    () -> assertEquals(1, records.size(), "one plan_overdue record is written"),
                    () -> assertEquals(planId, event.details().get("scope_id"), "the record names the plan"),
                    () -> assertEquals(Awaited.Kind.WAIT, hold.awaited().kind(), "the hold awaits a wait"),
                    () -> assertEquals(waitId, hold.awaited().id(), "the awaited id is the wait state id"),
                    () -> assertEquals(start, hold.awaited().since(), "awaited since is the record's"),
                    () -> assertEquals(expected, hold.awaited().duration(), "awaited duration is the record's"),
                    () -> assertEquals(start, hold.awaited().lastObservedChange(),
                            "awaited last change is the record's"),
                    () -> assertEquals(waitId, awaitedDetail.get("id"), "the record carries the same awaited id"),
                    () -> assertEquals(expected.toSeconds(), awaitedDetail.get("duration"),
                            "the record carries the same awaited duration"),
                    () -> assertFalse(status.toString().contains("overdue"),
                            "the detection changes no state on the status"));
        }

        @Test
        @DisplayName("a repeated Retry-After deferral reaches overdue the same way")
        void repeatedRetryAfterReachesOverdue() {
            var start = at();
            var detector = clockDetector(start);
            var expected = Duration.ofSeconds(100);
            var waitId = waitId();
            var planId = RuntimeGenerators.planIds().next();
            var waitRecord = CiWaitRecord.builder().expectedDuration(expected).since(start)
                    .lastObservedChange(start).observedAt(start).build();
            waitRecord = waitRecord.observe(start.plusSeconds(100), false, start.plusSeconds(200));
            waitRecord = waitRecord.observe(start.plusSeconds(250), false, start.plusSeconds(300));
            var status = status(planId, waitId, waitRecord);

            advanceTogether(start.plusSeconds(299));
            var below = detector.detect(view(status), wall.get());
            advanceTogether(start.plusSeconds(300));
            var activity = detector.detect(view(status), wall.get());

            assertAll(
                    () -> assertNull(below.hold(), "one second below is not overdue"),
                    () -> assertNotNull(activity.hold(), "the deferred span counts to overdue"),
                    () -> assertEquals(Hold.Cause.NO_CHANGE, activity.hold().cause(), "the cause is no_change"),
                    () -> assertEquals("50", activity.hold().facts().get("deferred_seconds"),
                            "the real record carries the measured deferred span"),
                    () -> assertEquals(1, records.size(), "one record is written"));
        }

        @Test
        @DisplayName("check runs that keep changing past ten expected durations are long_running until the wait ends")
        void changingCheckRunsReachLongRunning() {
            var start = at();
            var detector = clockDetector(start);
            var expected = Duration.ofSeconds(100);
            var waitId = waitId();
            var planId = RuntimeGenerators.planIds().next();
            var waitRecord = CiWaitRecord.builder().expectedDuration(expected).since(start)
                    .lastObservedChange(start.plusSeconds(500)).observedAt(start.plusSeconds(500)).build();
            var status = status(planId, waitId, waitRecord);

            advanceTogether(start.plusSeconds(1_000));
            var first = detector.detect(view(status), wall.get());
            var changed = waitRecord.observe(start.plusSeconds(1_100), true);
            var statusChanged = status(planId, waitId, changed);
            advanceTogether(start.plusSeconds(1_200));
            var still = detector.detect(view(statusChanged), wall.get());
            var afterWait = detector.detect(view(planStatus().scopeId(planId).state("finalize.after-ci").build()),
                    wall.get());

            assertAll(
                    () -> assertNotNull(first.hold(), "the changing wait is long_running at ten times"),
                    () -> assertEquals(Hold.Cause.LONG_RUNNING, first.hold().cause(),
                            "the cause is long_running"),
                    () -> assertNotNull(still.hold(), "the long_running hold stands while the wait lasts"),
                    () -> assertEquals(Hold.Cause.LONG_RUNNING, still.hold().cause(),
                            "the cause stays long_running"),
                    () -> assertEquals(first.hold().holdId(), still.hold().holdId(),
                            "the episode keeps its hold id"),
                    () -> assertEquals(1, records.size(), "one record is written for the episode"),
                    () -> assertNull(afterWait.hold(), "the wait ending clears the hold"),
                    () -> assertEquals(1, released.size(), "the wait ending announces one release"));
        }

        @Test
        @DisplayName("the matched control changes within the span and ends within the long-wait span")
        void matchedControlNeverOverdue() {
            var start = at();
            var detector = clockDetector(start);
            var expected = Duration.ofSeconds(100);
            var waitId = waitId();
            var planId = RuntimeGenerators.planIds().next();
            var waitRecord = CiWaitRecord.builder().expectedDuration(expected).since(start)
                    .lastObservedChange(start.plusSeconds(700)).observedAt(start.plusSeconds(700)).build();
            var status = status(planId, waitId, waitRecord);

            advanceTogether(start.plusSeconds(800));
            var changing = detector.detect(view(status), wall.get());
            var ended = detector.detect(view(planStatus().scopeId(planId).state("finalize.after-ci").build()),
                    wall.get());

            assertAll(
                    () -> assertNull(changing.hold(), "changes within the span are never overdue"),
                    () -> assertNull(ended.hold(), "a wait that ends before the long-wait span is never overdue"),
                    () -> assertEquals(0, records.size(), "the control writes no record"));
        }

        @Test
        @DisplayName("a sleep span alone makes no wait overdue")
        void sleepSpanAloneNeverOverdue() {
            var start = at();
            var detector = clockDetector(start);
            var expected = Duration.ofSeconds(100);
            var waitId = waitId();
            var planId = RuntimeGenerators.planIds().next();
            var waitRecord = CiWaitRecord.builder().expectedDuration(expected).since(start)
                    .lastObservedChange(start).observedAt(start).build();
            var status = status(planId, waitId, waitRecord);

            advanceSleep(start.plusSeconds(4_000));
            var activity = detector.detect(view(status), wall.get());

            assertAll(
                    () -> assertNull(activity.hold(), "a sleep span never makes a wait overdue"),
                    () -> assertEquals(0, records.size(), "a sleep span writes no plan_overdue record"));
        }

        @Test
        @DisplayName("a below-threshold wait keeps its anchor across evicted sleep spans")
        void belowThresholdKeepsAnchorAcrossEvictedSleepSpans() {
            var start = at();
            var detector = clockDetector(start);
            var expected = Duration.ofSeconds(100);
            var waitId = waitId();
            var planId = RuntimeGenerators.planIds().next();
            var waitRecord = CiWaitRecord.builder().expectedDuration(expected).since(start)
                    .lastObservedChange(start).observedAt(start).build();
            var status = status(planId, waitId, waitRecord);
            advanceTogether(start.plusSeconds(299));
            var first = detector.detect(view(status), wall.get());
            for (var index = 0; index < SleepSpanObserver.MAX_SPANS + 1; index++) {
                advanceSleep(wall.get().plusSeconds(40));
                spanObserver.observation();
            }
            var after = detector.detect(view(status), wall.get());

            assertAll(
                    () -> assertNull(first.hold(), "the wait is below the threshold at first"),
                    () -> assertNull(after.hold(), "the kept anchor excludes the evicted sleep spans"));
        }

        @Test
        @DisplayName("an overdue wait stays overdue over a sleep span")
        void overdueStaysOverdueOverSleep() {
            var start = at();
            var detector = clockDetector(start);
            var expected = Duration.ofSeconds(100);
            var waitId = waitId();
            var planId = RuntimeGenerators.planIds().next();
            var waitRecord = CiWaitRecord.builder().expectedDuration(expected).since(start)
                    .lastObservedChange(start).observedAt(start).build();
            var status = status(planId, waitId, waitRecord);

            advanceTogether(start.plusSeconds(300));
            var first = detector.detect(view(status), wall.get());
            advanceSleep(start.plusSeconds(4_300));
            var afterSleep = detector.detect(view(status), wall.get());

            assertAll(
                    () -> assertNotNull(first.hold(), "the wait is overdue before the sleep"),
                    () -> assertNotNull(afterSleep.hold(), "an overdue wait stays overdue over a sleep span"),
                    () -> assertEquals(first.hold().holdId(), afterSleep.hold().holdId(),
                            "the episode survives the sleep"),
                    () -> assertEquals(1, records.size(), "the sleep appends no second record"));
        }

        @Test
        @DisplayName("an observation that saw no change does not restart the clock")
        void observationWithoutChangeDoesNotRestartClock() {
            var start = at();
            var detector = clockDetector(start);
            var expected = Duration.ofSeconds(100);
            var waitId = waitId();
            var planId = RuntimeGenerators.planIds().next();
            var waitRecord = CiWaitRecord.builder().expectedDuration(expected).since(start)
                    .lastObservedChange(start).observedAt(start).build();
            var unchanged = waitRecord.observe(start.plusSeconds(300), false);
            var status = status(planId, waitId, unchanged);

            advanceTogether(start.plusSeconds(300));
            var overdue = detector.detect(view(status), wall.get());
            var changed = waitRecord.observe(start.plusSeconds(300), true);
            var afterChange = detector.detect(view(status(planId, waitId, changed)), wall.get());

            assertAll(
                    () -> assertNotNull(overdue.hold(), "a no-change observation keeps the old stamp"),
                    () -> assertEquals(start, overdue.hold().awaited().lastObservedChange(),
                            "the awaited last change stays the old stamp"),
                    () -> assertNull(afterChange.hold(), "the next observed change clears the hold"),
                    () -> assertEquals(1, released.size(), "the clear announces one release"));
        }

        @Test
        @DisplayName("a recorded progress inside the wait does not silence the overdue hold")
        void recordedProgressInsideWaitDoesNotSilenceHold() {
            var start = at();
            var detector = clockDetector(start);
            var expected = Duration.ofSeconds(100);
            var waitId = waitId();
            var planId = RuntimeGenerators.planIds().next();
            var waitRecord = CiWaitRecord.builder().expectedDuration(expected).since(start)
                    .lastObservedChange(start).observedAt(start).build();
            var status = status(planId, waitId, waitRecord);
            var stamps = new ProgressAwakeStamps();
            stamps.progressed(PROJECT, JournalScopeType.PLAN, planId, 1L);
            advanceTogether(start.plusSeconds(300));

            var activity = detector.detect(view(status), wall.get());

            assertAll(
                    () -> assertNotNull(activity.hold(), "a recorded progress does not silence the overdue hold"),
                    () -> assertEquals(Hold.Cause.NO_CHANGE, activity.hold().cause(), "the cause is no_change"));
        }

        @Test
        @DisplayName("an overdue episode of a scope that vanished from the sweep is released")
        void vanishedScopeEpisodeIsReleased() {
            var detector = detector();
            var status = planStatus().build();
            var expected = expected();
            var threshold = expected.multipliedBy(OverdueWaitDetector.OVERDUE_FACTOR).toSeconds();
            detector.detect(view(status), waitFixture(expected, threshold, threshold, Duration.ZERO), at());

            var vanished = detector.retireVanished(hold -> false);

            assertAll(
                    () -> assertEquals(1, vanished.size(), "the vanished scope's hold is released"),
                    () -> assertTrue(detector.currentHolds().isEmpty(), "the vanished scope keeps no overdue episode"),
                    () -> assertEquals(1, released.size(), "the release is announced once"));
        }

        private AtomicReference<Instant> wall;
        private AtomicLong awake;
        private AtomicLong sleep;
        private SleepSpanObserver spanObserver;
    }

    @Nested
    @DisplayName("needs_operator source")
    class NeedsOperator {

        @Test
        @DisplayName("one item per overdue hold through NeedsOperatorSource and none without one")
        void contributionsCountOverdueHolds() {
            var first = hold(planStatus(), Hold.Cause.NO_CHANGE);
            var older = first.since().minusSeconds(60);
            var second = hold(planStatus().createdAt(older).phaseEnteredAt(older).updatedAt(older),
                    Hold.Cause.LONG_RUNNING);

            var one = new OverdueNeedsOperator(source(List.of(first)));
            var two = new OverdueNeedsOperator(source(List.of(first, second)));
            var none = new OverdueNeedsOperator(source(List.of()));

            assertAll(
                    () -> assertEquals(1, one.contributions().size(), "one kind entry is contributed"),
                    () -> assertEquals(Kind.OVERDUE, one.contributions().getFirst().kind(),
                            "the entry has the overdue kind"),
                    () -> assertEquals(1L, one.contributions().getFirst().count(),
                            "one overdue hold yields a count of one"),
                    () -> assertEquals(2L, two.contributions().getFirst().count(),
                            "two overdue holds yield a count of two"),
                    () -> assertEquals(first.since(), one.contributions().getFirst().since(),
                            "the entry waits since the hold began"),
                    () -> assertEquals(older, two.contributions().getFirst().since(),
                            "two holds wait since the older one began"),
                    () -> assertFalse(two.contributions().getFirst().address().isBlank(),
                            "the contributed entry carries an address"),
                    () -> assertTrue(none.contributions().isEmpty(), "no overdue hold contributes nothing"));
        }
    }

    private static final String PROJECT = RuntimeGenerators.projectIds().next();

    private AuditSink audit;
    private OperatorPort operator;
    private List<AuditEvent> records;
    private List<Hold> opened;
    private List<Hold> released;
    private List<String> releaseReports;

    @BeforeEach
    void setUp() {
        records = new ArrayList<>();
        opened = new ArrayList<>();
        released = new ArrayList<>();
        releaseReports = new ArrayList<>();
        audit = createNiceMock(AuditSink.class);
        operator = createNiceMock(OperatorPort.class);
        audit.append(anyObject());
        expectLastCall().andAnswer(() -> {
            records.add((AuditEvent) getCurrentArguments()[0]);
            return null;
        }).anyTimes();
        operator.holdOpened(anyObject());
        expectLastCall().andAnswer(() -> {
            opened.add((Hold) getCurrentArguments()[0]);
            return null;
        }).anyTimes();
        operator.holdReleased(anyObject(), anyObject());
        expectLastCall().andAnswer(() -> {
            released.add((Hold) getCurrentArguments()[0]);
            releaseReports.add((String) getCurrentArguments()[1]);
            return null;
        }).anyTimes();
        replay(audit, operator);
    }

    private OverdueWaitDetector detector() {
        return new OverdueWaitDetector(audit, operator);
    }

    private static Duration expected() {
        return Duration.ofSeconds(Generators.longs(10, 600).next());
    }

    private static Instant at() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }

    private static String project() {
        return RuntimeGenerators.projectIds().next();
    }

    private static WorkflowStatus.WorkflowStatusBuilder planStatus() {
        return status(JournalScopeType.PLAN, RuntimeGenerators.planIds().next());
    }

    private static WorkflowStatus.WorkflowStatusBuilder status(JournalScopeType type, String scopeId) {
        var at = at();
        return WorkflowStatus.builder()
                .scopeType(type)
                .scopeId(scopeId)
                .phase("phase-6-finalize")
                .state("finalize.watch-ci")
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .slots(Map.of())
                .createdAt(at)
                .phaseEnteredAt(at)
                .updatedAt(at)
                .retained(Map.of());
    }

    private static View view(WorkflowStatus status) {
        return View.of(PROJECT, status);
    }

    private static View view(WorkflowStatus.WorkflowStatusBuilder status) {
        return View.of(PROJECT, status.build());
    }

    private static Wait waitFixture(Duration expected, long sinceLastChange, long sinceWaitBegan, Duration deferred) {
        return Wait.builder()
                .expectedDuration(expected)
                .sinceLastChange(Duration.ofSeconds(sinceLastChange))
                .sinceWaitBegan(Duration.ofSeconds(sinceWaitBegan))
                .deferredByProvider(deferred)
                .build();
    }

    private static Hold hold(WorkflowStatus.WorkflowStatusBuilder status, Hold.Cause cause) {
        var built = status.build();
        return Hold.builder()
                .holdId("overdue:plan:" + built.scopeId() + ":1")
                .kind(HoldKind.OVERDUE)
                .cause(cause)
                .since(built.updatedAt())
                .tried(List.of())
                .scopeType(AuditRecord.Scope.PLAN)
                .scopeId(built.scopeId())
                .state(built.state())
                .callPath(List.of())
                .facts(Map.of())
                .build();
    }

    private static OverdueNeedsOperator.HoldSource source(List<Hold> holds) {
        OverdueNeedsOperator.HoldSource source = createMock(OverdueNeedsOperator.HoldSource.class);
        expect(source.overdueHolds()).andReturn(holds).anyTimes();
        replay(source);
        return source;
    }
}
