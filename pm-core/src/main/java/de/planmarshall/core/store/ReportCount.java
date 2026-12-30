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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One published figure of a quality report with the population it was counted over (PM-WF-30, Store Schemas § Quality
 * Report Record). A figure that is not there says why: it was withheld, not measured, or had nothing to measure. A
 * zero is only published where every store that was expected was read, and it names its reason.
 *
 * @param value          the figure; {@code null} when there is none
 * @param population     how many records it was counted over
 * @param state          what kind of figure it is
 * @param withheldReason why it is withheld; {@code null} in every other state
 * @param zeroReason     why it is zero; {@code null} for every other value
 * @param storesReached  how many stores were read; {@code null} for a figure of one store
 * @param storesExpected how many stores should have been read; {@code null} with {@code storesReached}
 * @param strata         the figures per version of the instrument, for a figure withheld because the versions differ
 * @since 0.1
 */
@Builder(toBuilder = true)
public record ReportCount(@Nullable Long value, long population, State state, @Nullable String withheldReason,
@Nullable ZeroReason zeroReason, @Nullable Integer storesReached, @Nullable Integer storesExpected,
List<Stratum> strata) {

    /** The reason of a figure whose records different versions of the instrument produced. */
    public static final String VERSIONS_DIFFER = "instrument_versions_differ";

    /** The kinds of a figure. */
    public enum State {
        /** Counted over the whole population. */
        MEASURED("measured"),
        /** Known and not published. */
        WITHHELD("withheld"),
        /** There was something to measure, and nothing measured it. */
        UNMEASURED("unmeasured"),
        /** The population is empty. */
        UNMEASURABLE("unmeasurable"),
        /** A lower bound: a part of the population could not be read. */
        FLOOR("floor");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the value of the document */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the document
         * @return the state, empty for an unknown value
         */
        public static Optional<State> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** Why a figure is zero, the strongest reason last: it is the one a sum of zeros keeps. */
    public enum ZeroReason {
        /** What was counted ran and found nothing. */
        FIRED("fired"),
        /** It ran and may only record, never block. */
        NO_BLOCK("no_block"),
        /** The rules of the process keep the figure at zero. */
        DISCIPLINARY("disciplinary"),
        /** It cannot reach what the figure counts. */
        STRUCTURAL("structural"),
        /** It ran and hands out no count. */
        NO_COUNT("no_count"),
        /** What could have found something was switched off or not admitted. */
        GATED("gated"),
        /** It was handed nothing to look at. */
        STARVED("starved");

        private final String wireName;

        ZeroReason(String wireName) {
            this.wireName = wireName;
        }

        /** @return the value of the document */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the document
         * @return the reason, empty for an unknown value
         */
        public static Optional<ZeroReason> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The figure over the records one version of the instrument produced.
     *
     * @param version the producer and its version
     * @param count   the figure, which has no strata of its own
     */
    public record Stratum(String version, ReportCount count) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the version is blank or the figure has strata itself
         */
        public Stratum {
            Objects.requireNonNull(count, "count");
            if (version.isBlank() || !count.strata().isEmpty()) {
                throw new IllegalArgumentException("a stratum names its version and has no strata of its own");
            }
        }
    }

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the parts contradict each other
     */
    public ReportCount {
        Objects.requireNonNull(state, "state");
        strata = List.copyOf(strata);
        require(population >= 0 && (value == null || value >= 0), "a figure and its population are not negative");
        require((storesReached == null) == (storesExpected == null),
                "the stores reached and the stores expected are given together");
        require(storesReached == null || storesExpected == null
                || storesReached >= 0 && storesReached <= storesExpected, "no more stores are reached than expected");
        require((state == State.UNMEASURABLE) == (population == 0) || state == State.WITHHELD
                || state == State.FLOOR, "an empty population, and only that, is unmeasurable");
        require((state == State.WITHHELD) == (withheldReason != null),
                "a withheld figure, and only that, has a reason");
        require(value == null || state == State.MEASURED || state == State.FLOOR,
                "only a measured figure and a lower bound have a value");
        require(state != State.MEASURED || value != null && Objects.equals(storesReached, storesExpected),
                "a measured figure has a value and reached every store");
        require(state != State.FLOOR || value == null || value > 0, "a lower bound is never a zero");
        require((value != null && value == 0) == (zeroReason != null), "a zero, and only that, has a zero reason");
        require(strata.isEmpty() || VERSIONS_DIFFER.equals(withheldReason),
                "only a figure withheld for its versions has strata");
    }

    private static void require(boolean holds, String rule) {
        if (!holds) {
            throw new IllegalArgumentException(rule);
        }
    }

    /**
     * @param value      a count
     * @param population the population it was counted over
     * @param zeroReason why it is zero, when it is
     * @return the measured figure; {@code unmeasurable} over an empty population
     */
    public static ReportCount measured(long value, long population, ZeroReason zeroReason) {
        if (population == 0) {
            return unmeasurable();
        }
        return new ReportCount(value, population, State.MEASURED, null, value == 0 ? zeroReason : null, null, null,
                List.of());
    }

    /** @return the figure over an empty population */
    public static ReportCount unmeasurable() {
        return new ReportCount(null, 0, State.UNMEASURABLE, null, null, null, null, List.of());
    }

    /**
     * @param population what was there to measure
     * @return the figure nothing measured; {@code unmeasurable} over an empty population
     */
    public static ReportCount unmeasured(long population) {
        return population == 0 ? unmeasurable()
                : new ReportCount(null, population, State.UNMEASURED, null, null, null, null, List.of());
    }

    /**
     * @param population the population
     * @param reason     why the figure is withheld
     * @return the withheld figure
     */
    public static ReportCount withheld(long population, String reason) {
        return new ReportCount(null, population, State.WITHHELD, reason, null, null, null, List.of());
    }

    /**
     * @param value      the lower bound; a zero is none and leaves the figure without a value
     * @param population the population that could be read
     * @return the lower bound
     */
    public static ReportCount floor(long value, long population) {
        return new ReportCount(value == 0 ? null : value, population, State.FLOOR, null, null, null, null, List.of());
    }

    /**
     * @param reached  how many stores were read
     * @param expected how many should have been read
     * @return this figure over those stores; a lower bound when one is missing, so a zero is lost then
     */
    public ReportCount over(int reached, int expected) {
        var isBound = reached < expected && state != State.WITHHELD;
        var counted = isBound ? floor(Objects.requireNonNullElse(value, 0L), population) : this;
        return counted.toBuilder().storesReached(reached).storesExpected(expected).build();
    }

    /**
     * Adds figures of the same kind over separate populations. A withheld figure adds neither a value nor its
     * population to one that has a value; an unmeasured one makes the sum a lower bound.
     *
     * @param counts the figures
     * @return their sum; {@code unmeasurable} for none
     */
    public static ReportCount sum(List<ReportCount> counts) {
        if (counts.size() == 1) {
            return counts.getFirst();
        }
        var known = counts.stream().filter(count -> count.state != State.WITHHELD).toList();
        var withValue = known.stream().filter(count -> count.state == State.MEASURED || count.state == State.FLOOR)
                .toList();
        var withheld = counts.stream().filter(count -> count.state == State.WITHHELD).toList();
        ReportCount sum;
        if (!withValue.isEmpty()) {
            sum = sumOfKnown(known, withValue);
        } else if (withheld.isEmpty()) {
            sum = unmeasured(population(known));
        } else {
            sum = withheld(population(withheld), Objects.requireNonNull(withheld.getFirst().withheldReason));
        }
        var reached = counts.stream().map(ReportCount::storesReached).filter(Objects::nonNull).toList();
        return reached.isEmpty() ? sum : sum.over(reached.stream().mapToInt(Integer::intValue).sum(),
                counts.stream().map(ReportCount::storesExpected).filter(Objects::nonNull)
                        .mapToInt(Integer::intValue).sum());
    }

    private static ReportCount sumOfKnown(List<ReportCount> known, List<ReportCount> withValue) {
        var value = withValue.stream().map(ReportCount::value).filter(Objects::nonNull).mapToLong(Long::longValue)
                .sum();
        if (known.stream().anyMatch(count -> count.state == State.UNMEASURED || count.state == State.FLOOR)) {
            return floor(value, population(known));
        }
        return measured(value, population(known), withValue.stream().map(ReportCount::zeroReason)
                .filter(Objects::nonNull).max(ZeroReason::compareTo).orElse(ZeroReason.FIRED));
    }

    private static long population(List<ReportCount> counts) {
        return counts.stream().mapToLong(ReportCount::population).sum();
    }

    /**
     * A figure one producer contributes to a sum: a step, a reviewer or an instrument, in the version it had then.
     *
     * @param producer who produced the records
     * @param version  the version of the producer
     * @param count    the figure over them
     */
    public record Share(String producer, String version, ReportCount count) {

        /** @throws NullPointerException if a component is {@code null} */
        public Share {
            Objects.requireNonNull(producer, "producer");
            Objects.requireNonNull(version, "version");
            Objects.requireNonNull(count, "count");
        }

        /** @return the producer and its version, as the strata of a sum name them */
        public String label() {
            return producer + "@" + version;
        }
    }

    /**
     * Adds the figures of several producers. Records two versions of one producer made are never pooled: the sum is
     * then withheld and holds one figure per producer and version, each with its own population. The population of a
     * withheld one stays out of the total here too, unless all of them are.
     *
     * @param shares the figures with who produced them
     * @return the sum
     */
    public static ReportCount sumByProducer(List<Share> shares) {
        var versions = new HashMap<String, String>();
        var isSplit = false;
        for (var share : shares) {
            var other = versions.putIfAbsent(share.producer, share.version);
            isSplit |= !share.count.strata.isEmpty() || other != null && !other.equals(share.version);
        }
        if (!isSplit) {
            return sum(shares.stream().map(Share::count).toList());
        }
        var byLabel = new TreeMap<String, List<ReportCount>>();
        for (var share : shares) {
            if (share.count.strata.isEmpty()) {
                byLabel.computeIfAbsent(share.label(), _ -> new ArrayList<>()).add(share.count);
            }
            share.count.strata.forEach(part -> byLabel.computeIfAbsent(part.version, _ -> new ArrayList<>())
                    .add(part.count));
        }
        var strata = byLabel.entrySet().stream().map(entry -> new Stratum(entry.getKey(), sum(entry.getValue())))
                .toList();
        var counts = strata.stream().map(Stratum::count).toList();
        var known = counts.stream().filter(count -> count.state != State.WITHHELD).toList();
        return withheld(population(known.isEmpty() ? counts : known), VERSIONS_DIFFER)
                .toBuilder().strata(strata).build();
    }
}
