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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.tools.concurrent.Ticker;
import java.lang.foreign.Linker;
import java.lang.invoke.MethodHandle;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

/**
 * The sleep-counting clock of the stall clocks (Runtime Lifecycle Specification, Clock Gap): one foreign downcall to
 * {@code clock_gettime}, present on Linux and macOS, and a real reading that advances over a real pause without
 * diverging from the awake clock.
 * <p>
 * That a real suspend and wake moves the two real clocks apart is not shown by any automated test; these tests show
 * only that both clocks advance over an awake pause and stay together. The specification's Clock-gap tests run on test
 * clocks.
 */
@EnableGeneratorController
@DisplayName("Boot time ticker")
class BootTimeTickerTest {

    private static final long PAUSE_NANOS = 50 * 1_000_000L;

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("the sleep-counting clock is present on Linux and macOS")
    void isPresentOnSupportedPlatforms() {
        assertTrue(BootTimeTicker.create().isPresent(), "Linux and macOS must offer the clock");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("one real reading of each clock advances both over a real pause and diverges far below the 30-second threshold")
    void realClocksAdvanceOverAPause() {
        var boot = BootTimeTicker.create();
        assertTrue(boot.isPresent(), "Linux and macOS must offer the sleep-counting clock");
        var awake = new Ticker();
        var awakeBefore = awake.read();
        var bootBefore = boot.get().read();
        var pauseStart = awake.read();
        while (awake.read() - pauseStart < PAUSE_NANOS) {
            LockSupport.parkNanos(1_000_000L);
        }
        var awakeAfter = awake.read();
        var bootAfter = boot.get().read();

        assertAll(
                () -> assertTrue(awakeAfter - awakeBefore >= PAUSE_NANOS,
                        "the awake clock must advance by the pause"),
                () -> assertTrue(bootAfter - bootBefore >= PAUSE_NANOS,
                        "the sleep clock must advance by the pause"),
                () -> assertTrue(Math.abs((bootAfter - bootBefore) - (awakeAfter - awakeBefore))
                        < SleepSpanObserver.THRESHOLD.toNanos(),
                        "the divergence must stay far below the threshold"));
    }

    @Test
    @DisplayName("the clock id is Linux CLOCK_BOOTTIME, macOS CLOCK_MONOTONIC, and none elsewhere")
    void mapsThePlatformClockId() {
        assertAll(
                () -> assertEquals(OptionalInt.of(7), BootTimeTicker.clockIdFor("Linux"),
                        "Linux must use CLOCK_BOOTTIME"),
                () -> assertEquals(OptionalInt.of(6), BootTimeTicker.clockIdFor("Mac OS X"),
                        "macOS must use CLOCK_MONOTONIC"),
                () -> assertEquals(OptionalInt.of(6), BootTimeTicker.clockIdFor("Darwin"),
                        "Darwin must use CLOCK_MONOTONIC"),
                () -> assertEquals(OptionalInt.empty(), BootTimeTicker.clockIdFor("Windows 11"),
                        "an unknown platform must have no clock"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("the sleep-counting reading never goes backward")
    void readingIsMonotonic() {
        var boot = BootTimeTicker.create().orElseThrow();
        var first = boot.read();
        var second = boot.read();

        assertTrue(second >= first, "the reading must be monotonic");
    }

    @Test
    @DisplayName("a linker refusal is an absent clock, not a failed class initialisation")
    void treatsALinkerRefusalAsAnAbsentClock() throws ReflectiveOperationException {
        var lookup = BootTimeTicker.ClockBinding.class.getDeclaredMethod("guardedLookup", Supplier.class);
        lookup.setAccessible(true);
        Supplier<Linker> refusing = () -> {
            throw new UnsupportedOperationException("no native linker");
        };

        @SuppressWarnings("unchecked")
        var handle = (Optional<MethodHandle>) lookup.invoke(null, refusing);

        assertTrue(handle.isEmpty(), "a refusing linker must yield no clock handle");
    }
}
