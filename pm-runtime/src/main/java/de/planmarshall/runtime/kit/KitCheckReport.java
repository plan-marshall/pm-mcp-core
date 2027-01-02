/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.runtime.kit.ReleaseLookup.Result;

/**
 * What {@code kit check} reports (PM-SKILL-6): per registered item a newer commit or release of its source, or why none
 * is known, and how old the recorded pin is. The report is computed from lookups that were already made; it looks
 * nothing up and changes no item. An item of the release is not reported, because only a release changes it.
 *
 * @param entries one entry per registered item, in the order of the ids
 * @since 0.1
 */
public record KitCheckReport(List<Entry> entries) {

    /** What is known about a newer pin of an item. */
    public enum Outcome {

        /** The source has a newer commit or release. */
        NEWER("newer"),

        /** The source was asked and has nothing newer. */
        CURRENT("current"),

        /** The lookup failed, so nothing is known. */
        FAILED("failed"),

        /** The operator recorded that the source announces no releases. */
        NO_RELEASE_SOURCE("no_release_source"),

        /** No lookup was made for the item, so nothing is known. */
        NOT_LOOKED_UP("not_looked_up");

        private final String wire;

        Outcome(String wire) {
            this.wire = wire;
        }

        /** @return the outcome's wire name */
        public String wire() {
            return wire;
        }
    }

    /**
     * What the check found for one item.
     *
     * @param outcome the outcome
     * @param newer   the newer commit or release; {@code null} unless the outcome is {@link Outcome#NEWER}
     * @param failure why the lookup failed; {@code null} unless the outcome is {@link Outcome#FAILED}
     * @since 0.1
     */
    public record Finding(Outcome outcome, @Nullable String newer, Result.@Nullable Failed failure) {

        /**
         * @throws NullPointerException     if the outcome is {@code null}
         * @throws IllegalArgumentException if a member is present without its outcome, or absent with it
         */
        public Finding {
            Objects.requireNonNull(outcome, "outcome");
            if ((outcome == Outcome.NEWER) != (newer != null) || (outcome == Outcome.FAILED) != (failure != null)) {
                throw new IllegalArgumentException("The members do not fit the outcome " + outcome);
            }
        }

        /** @return the finding of an item whose source has nothing newer */
        public static Finding current() {
            return new Finding(Outcome.CURRENT, null, null);
        }

        private static Finding of(Result result) {
            return switch (result) {
                case Result.Newer newer -> new Finding(Outcome.NEWER, newer.release(), null);
                case Result.None _ -> current();
                case Result.Failed failed -> new Finding(Outcome.FAILED, null, failed);
            };
        }

        private static Finding withoutLookup(KitSource source) {
            var statedNone = source.kind().statesReleaseUrl() && source.releaseUrlValue().isEmpty();
            return new Finding(statedNone ? Outcome.NO_RELEASE_SOURCE : Outcome.NOT_LOOKED_UP, null, null);
        }
    }

    /**
     * The report of one item.
     *
     * @param item           the item as it is recorded
     * @param recordedPinAge how long ago its pin was recorded
     * @param finding        what the check found
     * @since 0.1
     */
    public record Entry(KitItemRecord item, Duration recordedPinAge, Finding finding) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Entry {
            Objects.requireNonNull(item, "item");
            Objects.requireNonNull(recordedPinAge, "recordedPinAge");
            Objects.requireNonNull(finding, "finding");
        }
    }

    /**
     * @throws NullPointerException if the entries are {@code null}
     */
    public KitCheckReport {
        entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
    }

    /**
     * @param registry  the registry the items were read from
     * @param results   the result per item that was looked up, by the item's id
     * @param checkedAt when the check ran; the age of a pin whose lookup states none is measured against it
     * @return the report
     * @throws IllegalArgumentException if a result belongs to no registered item
     */
    public static KitCheckReport of(KitRegistry registry, Map<String, Result> results, Instant checkedAt) {
        Objects.requireNonNull(checkedAt, "checkedAt");
        var items = registry.registered();
        if (!items.keySet().containsAll(results.keySet())) {
            throw new IllegalArgumentException("A result belongs to no registered item: " + results.keySet());
        }
        var entries = new ArrayList<Entry>();
        for (var item : items.values()) {
            var result = results.get(item.id());
            entries.add(result == null
                    ? new Entry(item, age(item, checkedAt), Finding.withoutLookup(item.source()))
                    : new Entry(item, age(result, item, checkedAt), Finding.of(result)));
        }
        return new KitCheckReport(entries);
    }

    private static Duration age(Result result, KitItemRecord item, Instant checkedAt) {
        return switch (result) {
            case Result.Newer(_, var recordedPinAge, _) -> recordedPinAge;
            case Result.None(var recordedPinAge) -> recordedPinAge;
            case Result.Failed _ -> age(item, checkedAt);
        };
    }

    private static Duration age(KitItemRecord item, Instant checkedAt) {
        var age = Duration.between(item.recordedAt(), checkedAt);
        return age.isNegative() ? Duration.ZERO : age;
    }
}
