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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * The CI-wait record (PM-WF-13, PM-WATCH-GEN-64): the construction refusals, the observation transition and the
 * {@code Retry-After} cap. The cap {@code 3600} seconds and the zero boundary are the specification's contract values;
 * the durations and instants are generated.
 */
@EnableGeneratorController
@DisplayName("CI wait record")
class CiWaitRecordTest {

    private static Duration duration() {
        return Duration.ofSeconds(Generators.longs(0, 86_400).next());
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next());
    }

    private static CiWaitRecord sampleRecord() {
        var since = instant();
        var lastChange = since.plusSeconds(Generators.longs(0, 3_600).next());
        var observedAt = lastChange.plusSeconds(Generators.longs(0, 3_600).next());
        var retryAfter = Generators.booleans().next()
                ? observedAt.plusSeconds(Generators.longs(0, 3_600).next())
                : null;
        return CiWaitRecord.builder().expectedDuration(duration()).since(since).lastObservedChange(lastChange)
                .observedAt(observedAt).retryAfter(retryAfter).build();
    }

    @Nested
    @DisplayName("construction")
    class Construction {

        @Test
        @DisplayName("a negative expected duration is refused")
        void negativeDurationRefused() {
            var at = instant();

            var builder = CiWaitRecord.builder().expectedDuration(Duration.ofSeconds(-1)).since(at)
                    .lastObservedChange(at).observedAt(at);
            var refused = assertThrows(IllegalArgumentException.class, builder::build,
                    "a negative duration is refused at construction");

            assertTrue(refused.getMessage().contains("'ci_waits.expected_duration_seconds'"),
                    "the refusal names the member");
        }

        @Test
        @DisplayName("a zero expected duration is admitted (contract boundary)")
        void zeroDurationAdmitted() {
            var at = instant();

            var waitRecord = CiWaitRecord.builder().expectedDuration(Duration.ZERO).since(at).lastObservedChange(at)
                    .observedAt(at).build();

            assertEquals(Duration.ZERO, waitRecord.expectedDuration(), "zero is a legal duration");
        }

        @Test
        @DisplayName("a last observed change before the beginning is refused")
        void lastChangeBeforeBeginningRefused() {
            var since = instant();

            var builder = CiWaitRecord.builder().expectedDuration(duration()).since(since)
                    .lastObservedChange(since.minusSeconds(1)).observedAt(since);
            var refused = assertThrows(IllegalArgumentException.class, builder::build,
                    "a last change before the beginning is refused");

            assertTrue(refused.getMessage().contains("'ci_waits.last_change'"),
                    "the refusal names the member");
        }

        @Test
        @DisplayName("a deferral beyond the cap of 3600 seconds is refused")
        void deferralBeyondCapRefused() {
            var at = instant();

            var builder = CiWaitRecord.builder().expectedDuration(duration()).since(at).lastObservedChange(at)
                    .observedAt(at).retryAfter(at.plus(CiWaitRecord.RETRY_AFTER_CAP).plusSeconds(1));
            var refused = assertThrows(IllegalArgumentException.class, builder::build,
                    "a deferral beyond the cap is refused");

            assertAll(
                    () -> assertTrue(refused.getMessage().contains("'ci_waits.retry_after'"),
                            "the refusal names the member"),
                    () -> assertEquals(3_600L, CiWaitRecord.RETRY_AFTER_CAP.toSeconds(),
                            "the compiled cap is 3600 seconds"));
        }

        @Test
        @DisplayName("a deferral exactly at the cap of 3600 seconds is admitted (contract boundary)")
        void deferralAtCapAdmitted() {
            var at = instant();
            var cap = at.plus(CiWaitRecord.RETRY_AFTER_CAP);

            var waitRecord = CiWaitRecord.builder().expectedDuration(duration()).since(at).lastObservedChange(at)
                    .observedAt(at).retryAfter(cap).build();

            assertEquals(Optional.of(cap), waitRecord.deferral(), "the cap itself is honoured");
        }
    }

    @Nested
    @DisplayName("observation transition")
    class Observation {

        @Test
        @DisplayName("an observation without change leaves the last observed change exactly as it was")
        void observationWithoutChangeKeepsStamp() {
            var before = sampleRecord();
            var observedAt = before.observedAt().plusSeconds(Generators.integers(1, 600).next());

            var after = before.observe(observedAt, false);

            assertAll(
                    () -> assertEquals(before.lastObservedChange(), after.lastObservedChange(),
                            "a re-check that saw no change keeps the stamp"),
                    () -> assertEquals(observedAt, after.observedAt(), "the observation instant moves"),
                    () -> assertEquals(before.expectedDuration(), after.expectedDuration(),
                            "the expected duration is unchanged"),
                    () -> assertEquals(before.since(), after.since(), "the beginning is unchanged"));
        }

        @Test
        @DisplayName("an observation with a change moves the last observed change")
        void observationWithChangeMovesStamp() {
            var before = sampleRecord();
            var observedAt = before.observedAt().plusSeconds(Generators.integers(1, 600).next());

            var after = before.observe(observedAt, true);

            assertEquals(observedAt, after.lastObservedChange(), "a change moves the stamp to the observation");
        }

        @Test
        @DisplayName("a stated deferral within the cap is recorded and one beyond it is capped")
        void deferralIsCappedFromTheObservation() {
            var before = sampleRecord();
            var observedAt = before.observedAt().plusSeconds(Generators.integers(1, 600).next());
            var stated = observedAt.plus(CiWaitRecord.RETRY_AFTER_CAP).plusSeconds(Generators.integers(1, 600).next());

            var capped = before.observe(observedAt, false, stated);

            assertAll(
                    () -> assertEquals(Optional.of(observedAt.plus(CiWaitRecord.RETRY_AFTER_CAP)), capped.deferral(),
                            "a beyond-cap deferral is capped from the observation"),
                    () -> assertEquals(before.lastObservedChange(), capped.lastObservedChange(),
                            "the cap does not move the last observed change"));
        }

        @Test
        @DisplayName("a stated deferral below the cap is recorded exactly")
        void deferralBelowCapRecorded() {
            var before = sampleRecord();
            var observedAt = before.observedAt().plusSeconds(Generators.integers(1, 600).next());
            var stated = observedAt.plusSeconds(Generators.longs(1, 1_800).next());

            var observed = before.observe(observedAt, false, stated);

            assertAll(
                    () -> assertEquals(Optional.of(stated), observed.deferral(),
                            "a below-cap deferral is recorded exactly"),
                    () -> assertEquals(before.lastObservedChange(), observed.lastObservedChange(),
                            "a stated deferral leaves the last observed change unchanged"));
        }

        @Test
        @DisplayName("an observation before the previous observation is refused")
        void observationBeforePreviousRefused() {
            var before = sampleRecord();
            var earlier = before.observedAt().minusSeconds(Generators.integers(1, 600).next());

            var refused = assertThrows(IllegalArgumentException.class, () -> before.observe(earlier, true),
                    "a regressing observation is refused");

            assertTrue(refused.getMessage().contains("'ci_waits.observed_at'"), "the refusal names the member");
        }

        @Test
        @DisplayName("an observation that states no deferral clears the one in force")
        void observationClearsDeferral() {
            var at = instant();
            var before = CiWaitRecord.builder().expectedDuration(duration()).since(at).lastObservedChange(at)
                    .observedAt(at).retryAfter(at.plusSeconds(30)).build();
            var observedAt = at.plusSeconds(60);

            var after = before.observe(observedAt, false, null);

            assertFalse(after.deferral().isPresent(), "no stated deferral clears the deferral");
        }
    }
}
