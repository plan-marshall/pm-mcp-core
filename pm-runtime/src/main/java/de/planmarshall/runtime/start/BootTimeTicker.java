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

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import de.cuioss.tools.concurrent.Ticker;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.StructLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.VarHandle;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Supplier;
import lombok.experimental.UtilityClass;

/**
 * The sleep-counting monotonic clock of the stall clocks: the clock that counts while the machine sleeps, the
 * counterpart of the awake clock {@link Ticker} reads
 * (doc/specification/runtime-lifecycle/02-plan-pause-and-stalled-plans.adoc, Clock Gap).
 * <p>
 * No JDK API and no {@code cui-java-tools} class reads this clock, so it is one foreign downcall to
 * {@code clock_gettime(2)}: {@code CLOCK_BOOTTIME} on Linux and {@code CLOCK_MONOTONIC} on macOS, the two clocks the
 * specification names. {@code struct timespec} is two 64-bit members on both platforms. The method handle is loaded
 * once in {@link ClockBinding} and never carried on an instance, so a ticker stays a plain value; the {@link #create()}
 * probe answers {@link Optional#empty()} for a platform or a C library that offers no such clock, and the observer
 * then keeps no span rather than guessing. A non-zero return of the call is that same absence, never a figure.
 * <p>
 * The wall clock is never read here: the sleep is the divergence of this clock from the awake clock, not an instant.
 *
 * @since 0.1
 */
public final class BootTimeTicker extends Ticker {

    /** {@code CLOCK_BOOTTIME} on Linux: counts while the machine sleeps. */
    private static final int LINUX_CLOCK_BOOTTIME = 7;

    /** {@code CLOCK_MONOTONIC} on macOS: counts while the machine sleeps. */
    private static final int MACOS_CLOCK_MONOTONIC = 6;

    private static final String OS_NAME = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);

    private final int clockId;

    private BootTimeTicker(int clockId) {
        this.clockId = clockId;
    }

    /**
     * Creates the sleep-counting ticker of the running platform.
     *
     * @return the ticker, or empty when the platform or its C library offers no sleep-counting clock
     */
    public static Optional<BootTimeTicker> create() {
        var clockId = clockIdFor(OS_NAME);
        if (clockId.isEmpty() || !ClockBinding.available()) {
            return Optional.empty();
        }
        var ticker = new BootTimeTicker(clockId.getAsInt());
        return ticker.probe() ? Optional.of(ticker) : Optional.empty();
    }

    /**
     * @return the sleep-counting clock in nanoseconds, monotonic and never negative
     * @throws IllegalStateException if the C library refuses the call at run time
     */
    @Override
    public long read() {
        return ClockBinding.read(clockId);
    }

    private boolean probe() {
        try {
            ClockBinding.read(clockId);
            return true;
        } catch (IllegalStateException _) {
            return false;
        }
    }

    /** @return the sleep-counting clock id of the platform, or empty when the platform has none */
    static OptionalInt clockIdFor(String osName) {
        var name = osName.toLowerCase(Locale.ROOT);
        if (name.contains("linux")) {
            return OptionalInt.of(LINUX_CLOCK_BOOTTIME);
        }
        if (name.contains("mac") || name.contains("darwin")) {
            return OptionalInt.of(MACOS_CLOCK_MONOTONIC);
        }
        return OptionalInt.empty();
    }

    /**
     * The foreign binding of {@code clock_gettime}, loaded once. The downcall descriptor
     * {@code clock_gettime(jint, void*) -> jint} is the one registered in the reachability metadata of this module.
     */
    @UtilityClass
    static class ClockBinding {

        private static final StructLayout TIMESPEC = MemoryLayout.structLayout(
                JAVA_LONG.withName("tv_sec"),
                JAVA_LONG.withName("tv_nsec"));
        private static final Optional<MethodHandle> CLOCK_GETTIME = guardedLookup(Linker::nativeLinker);
        private static final VarHandle SECONDS = TIMESPEC.varHandle(MemoryLayout.PathElement.groupElement("tv_sec"));
        private static final VarHandle NANOS = TIMESPEC.varHandle(MemoryLayout.PathElement.groupElement("tv_nsec"));

        /**
         * Binds {@code clock_gettime} through the given linker, or answers empty when the linker refuses the binding.
         * A linker that cannot serve the downcall (another platform, a C library without the symbol, a refused native
         * access) is an absent clock, never a failed class initialisation.
         *
         * @param linkers the source of the native linker
         * @return the method handle of {@code clock_gettime}, or empty when the linker refuses it
         */
        @SuppressWarnings("java:S1181") // the specification names the guard: a linker refusal is an absent clock
        static Optional<MethodHandle> guardedLookup(Supplier<Linker> linkers) {
            try {
                var linker = linkers.get();
                return linker.defaultLookup().find("clock_gettime")
                        .map(symbol -> linker.downcallHandle(symbol,
                                FunctionDescriptor.of(JAVA_INT, JAVA_INT, ADDRESS)));
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (RuntimeException | LinkageError _) {
                return Optional.empty();
            }
        }

        private static boolean available() {
            return CLOCK_GETTIME.isPresent();
        }

        @SuppressWarnings("java:S1181") // MethodHandle.invokeExact declares Throwable; Errors are rethrown
        private static long read(int clockId) {
            var handle = CLOCK_GETTIME.orElseThrow(
                    () -> new IllegalStateException("The C library offers no clock_gettime"));
            try (var arena = Arena.ofConfined()) {
                var timespec = arena.allocate(TIMESPEC);
                int result;
                try {
                    result = (int) handle.invokeExact(clockId, timespec);
                    // cui-rewrite:disable InvalidExceptionUsageRecipe
                } catch (Throwable t) {
                    if (t instanceof Error e) {
                        throw e;
                    }
                    throw new IllegalStateException("clock_gettime(%d) failed".formatted(clockId), t);
                }
                if (result != 0) {
                    throw new IllegalStateException("clock_gettime(%d) returned %d".formatted(clockId, result));
                }
                var seconds = (long) SECONDS.get(timespec, 0L);
                var nanos = (long) NANOS.get(timespec, 0L);
                return seconds * 1_000_000_000L + nanos;
            }
        }
    }
}
