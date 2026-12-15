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

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One event of the cleanup journal {@code state/cleanup.jsonl} (PM-ARCH-10; Store Schemas § Cleanup Journal): a job
 * with its items, the operator's decision, the deletion of one item and its failure, and the items kept or released. A
 * job's state, its summary counts and the kept list are the fold of its events; the journal is never rewritten.
 * <p>
 * Every member is the member of the schema file {@code de/planmarshall/core/store/cleanup-event.schema.json} in that
 * file's order; {@code CleanupEventSchemaParityTest} holds the record and the file together. The schema's conditional
 * {@code required} lists decide which members every event carries:
 * <ul>
 * <li>{@link Event#JOB}: the items of the job, at least one;</li>
 * <li>{@link Event#DECIDED}: the decision, the channel and the device, which is {@code null} outside the web channel;
 *     {@code unchecked} belongs to a delete and {@code remind_at} to a remind;</li>
 * <li>{@link Event#DELETED}, {@link Event#DELETE_FAILED}, {@link Event#KEPT}, {@link Event#RELEASED}: the item they
 *     name; {@code delete_failed} carries its reason, and a deleted item skipped as no longer due may carry
 *     {@code no_longer_due};</li>
 * <li>{@code channel} and {@code device_id} also belong to {@code kept} and {@code released}, which an operator act
 *     writes with its channel.</li>
 * </ul>
 * A member that belongs to another event only is refused, so a forged line cannot carry a state the schema does not
 * know. The two nested shapes — the item of a job and the reference of an item — are closed as well.
 *
 * @param formatVersion  the format version of the document; 1
 * @param event          the event of the cleanup journal
 * @param jobId          the cleanup job the event belongs to, {@code cln-} and at least four digits
 * @param at             when the event was appended
 * @param items          the items of the job; {@code job} events only, at least one
 * @param decision       the operator's decision; {@code decided} events only
 * @param unchecked      the items kept for good by a delete decision; {@code decided} with delete only
 * @param remindAt       when a remind decision comes back; {@code decided} with remind only
 * @param channel        the client channel of the operator act; {@code decided}, {@code kept} and {@code released}
 * @param deviceId       the paired web device, {@code dev-} and 12 hex digits, {@code null} outside the web channel;
 *                       required on {@code decided}
 * @param ref            the item the event is about; {@code deleted}, {@code delete_failed}, {@code kept} and
 *                       {@code released}
 * @param reason         the reason of a {@code delete_failed} event or of a deleted item no longer due; a wire name
 * @since 0.1
 */
@Builder(toBuilder = true)
public record CleanupEvent(int formatVersion, Event event, CleanupJobId jobId, Instant at, @Nullable List<Item> items,
@Nullable Decision decision, @Nullable List<ItemRef> unchecked, @Nullable Instant remindAt, @Nullable Channel channel,
@Nullable String deviceId, @Nullable ItemRef ref, @Nullable String reason) {

    /** The one format version of the cleanup-event document. */
    public static final int FORMAT_VERSION = 1;

    /** The grammar of a device id, the schema file's pattern character for character. */
    @SuppressWarnings("java:S6353") // the schema file's pattern character for character; the parity test pins it
    static final Pattern DEVICE_ID = Pattern.compile("^dev-[0-9a-f]{12}$");

    /** The grammar of a project identifier, the schema file's pattern character for character. */
    @SuppressWarnings("java:S6353") // the schema file's pattern character for character; the parity test pins it
    static final Pattern PROJECT_ID = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");

    /** The grammar of a reason, the schema file's pattern character for character. */
    @SuppressWarnings("java:S6353") // the schema file's pattern character for character; the parity test pins it
    static final Pattern REASON_FORM = Pattern.compile("^[a-z][a-z0-9_]*$");

    private static final Set<Event> JOB = Set.of(Event.JOB);
    private static final Set<Event> DECIDED = Set.of(Event.DECIDED);
    private static final Set<Event> ITEM_EVENTS = Set.of(Event.DELETED, Event.DELETE_FAILED, Event.KEPT, Event.RELEASED);
    private static final Set<Event> DECIDED_KEPT_RELEASED = Set.of(Event.DECIDED, Event.KEPT, Event.RELEASED);
    private static final Set<Event> DELETED_DELETE_FAILED = Set.of(Event.DELETED, Event.DELETE_FAILED);

    /**
     * @throws NullPointerException     if the event, the job id or the instant is {@code null}
     * @throws IllegalArgumentException if the format version is another one, a member is present on an event it does
     *                                  not belong to, an event lacks a member it requires, a job carries no item, an
     *                                  unchecked or remind member is set without its decision, a device or reason breaks
     *                                  its grammar, or an item breaks its own rules
     */
    public CleanupEvent {
        requireBase(formatVersion, event, jobId, at);
        items = checkedItems(event, items).orElse(null);
        requireDecision(event, decision, remindAt);
        unchecked = checkedUnchecked(event, decision, unchecked).orElse(null);
        requireAct(event, channel, deviceId);
        requireItemEvent(event, ref, reason);
    }

    private static void requireBase(int formatVersion, @Nullable Event event, @Nullable CleanupJobId jobId,
            @Nullable Instant at) {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("'format_version' is %d: %d".formatted(FORMAT_VERSION, formatVersion));
        }
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(jobId, "jobId");
        Objects.requireNonNull(at, "at");
    }

    private static Optional<List<Item>> checkedItems(Event event, @Nullable List<Item> items) {
        requiredOn(event, JOB, items, "items");
        onlyOn(event, JOB, items, "items");
        if (items == null) {
            return Optional.empty();
        }
        var copied = List.copyOf(items);
        if (copied.isEmpty()) {
            throw new IllegalArgumentException("'items' names at least one item");
        }
        return Optional.of(copied);
    }

    private static void requireDecision(Event event, @Nullable Decision decision, @Nullable Instant remindAt) {
        requiredOn(event, DECIDED, decision, "decision");
        onlyOn(event, DECIDED, decision, "decision");
        onlyOn(event, DECIDED, remindAt, "remind_at");
        if (remindAt != null && decision != Decision.REMIND) {
            throw new IllegalArgumentException("'remind_at' belongs to a remind decision");
        }
        if (decision == Decision.REMIND && remindAt == null) {
            throw new IllegalArgumentException("A remind decision carries 'remind_at'");
        }
    }

    private static Optional<List<ItemRef>> checkedUnchecked(Event event, @Nullable Decision decision,
            @Nullable List<ItemRef> unchecked) {
        onlyOn(event, DECIDED, unchecked, "unchecked");
        if (unchecked == null) {
            return Optional.empty();
        }
        if (decision != Decision.DELETE) {
            throw new IllegalArgumentException("'unchecked' belongs to a delete decision");
        }
        if (unchecked.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("'unchecked' holds no null item");
        }
        var copied = List.copyOf(unchecked);
        if (new LinkedHashSet<>(copied).size() != copied.size()) {
            throw new IllegalArgumentException("'unchecked' names an item once");
        }
        return Optional.of(copied);
    }

    private static void requireAct(Event event, @Nullable Channel channel, @Nullable String deviceId) {
        onlyOn(event, DECIDED_KEPT_RELEASED, channel, "channel");
        if (event == Event.DECIDED && channel == null) {
            throw new IllegalArgumentException("A decided event has 'channel'");
        }
        onlyOn(event, DECIDED_KEPT_RELEASED, deviceId, "device_id");
        if (deviceId != null && (channel != Channel.WEB || !DEVICE_ID.matcher(deviceId).matches())) {
            throw new IllegalArgumentException("A device id belongs to a web act and carries its grammar: " + deviceId);
        }
    }

    private static void requireItemEvent(Event event, @Nullable ItemRef ref, @Nullable String reason) {
        requiredOn(event, ITEM_EVENTS, ref, "ref");
        onlyOn(event, ITEM_EVENTS, ref, "ref");
        onlyOn(event, DELETED_DELETE_FAILED, reason, "reason");
        if (event == Event.DELETE_FAILED && reason == null) {
            throw new IllegalArgumentException("A delete_failed event has 'reason'");
        }
        if (reason != null && !REASON_FORM.matcher(reason).matches()) {
            throw new IllegalArgumentException("Not a reason: " + reason);
        }
    }

    /**
     * The event of the cleanup journal.
     *
     * @since 0.1
     */
    public enum Event {

        /** A job was opened with its items. */
        JOB("job"),
        /** The operator decided the job: delete, remind or ignore. */
        DECIDED("decided"),
        /** One item was deleted. */
        DELETED("deleted"),
        /** One item could not be deleted. */
        DELETE_FAILED("delete_failed"),
        /** One item was kept for good. */
        KEPT("kept"),
        /** One kept item was released and is due again at the next check. */
        RELEASED("released");

        private final String wireName;

        Event(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the document */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the schema file
         * @return the event; empty for an undeclared value
         */
        public static Optional<Event> of(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The operator's decision on a cleanup job.
     *
     * @since 0.1
     */
    public enum Decision {

        /** Delete the checked items and keep the unchecked ones for good. */
        DELETE("delete"),
        /** Delete nothing now and reopen the job after the reminder. */
        REMIND("remind"),
        /** Delete nothing and keep every item for good. */
        IGNORE("ignore");

        private final String wireName;

        Decision(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the document */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the schema file
         * @return the decision; empty for an undeclared value
         */
        public static Optional<Decision> of(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The channel of an operator act on the cleanup.
     *
     * @since 0.1
     */
    public enum Channel {

        /** The terminal client. */
        CLI("cli"),
        /** The web client. */
        WEB("web");

        private final String wireName;

        Channel(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the document */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the schema file
         * @return the channel; empty for an undeclared value
         */
        public static Optional<Channel> of(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The kind of a cleanup item.
     *
     * @since 0.1
     */
    public enum Kind {

        /** An archived plan. */
        PLAN("plan"),
        /** An archived epic's machine store. */
        EPIC("epic"),
        /** The logs of ended work. */
        JOB_LOG("job_log"),
        /** A read report. */
        REPORT("report"),
        /** The store of an unenrolled project. */
        UNENROLLED_PROJECT("unenrolled_project");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the document */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the schema file
         * @return the kind; empty for an undeclared value
         */
        public static Optional<Kind> of(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * Where the duration of a cleanup item came from.
     *
     * @since 0.1
     */
    public enum DurationSource {

        /** The project's own configured duration. */
        PROJECT("project"),
        /** The machine's configured duration. */
        MACHINE("machine"),
        /** The compiled default duration. */
        COMPILED_DEFAULT("compiled_default");

        private final String wireName;

        DurationSource(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the document */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the schema file
         * @return the duration source; empty for an undeclared value
         */
        public static Optional<DurationSource> of(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The reference of one cleanup item.
     *
     * @param kind      the kind of the item
     * @param id        the plan id, epic id, job id, report id or project id
     * @param projectId the project of the item; {@code null} for a report
     * @since 0.1
     */
    public record ItemRef(Kind kind, String id, @Nullable String projectId) {

        /** The greatest length of an item reference id, the registry's identifier limit. */
        public static final int MAX_ID_LENGTH = 64;

        /**
         * @throws NullPointerException     if the kind or the id is {@code null}
         * @throws IllegalArgumentException if the id is empty or longer than {@value #MAX_ID_LENGTH}, or the project
         *                                  id breaks its grammar
         */
        public ItemRef {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(id, "id");
            if (id.isEmpty()) {
                throw new IllegalArgumentException("'id' of an item reference is not empty");
            }
            if (id.length() > MAX_ID_LENGTH) {
                throw new IllegalArgumentException("'id' of an item reference is at most %d characters"
                        .formatted(MAX_ID_LENGTH));
            }
            if (projectId != null && !PROJECT_ID.matcher(projectId).matches()) {
                throw new IllegalArgumentException("Not a project identifier: " + projectId);
            }
        }
    }

    /**
     * One item of a cleanup job.
     *
     * @param ref            the reference of the item
     * @param title          the title shown to the operator; {@code null} where the item has none
     * @param outcome        the plan outcome or the epic's terminal reason; {@code null} otherwise
     * @param endedAt        when the item ended: archiving, reading, the job's end or unenrolment
     * @param sizeBytes      the size of the item in bytes, at least 0
     * @param durationDays   the duration in days, at least 7
     * @param durationSource where the duration came from
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Item(ItemRef ref, @Nullable String title, @Nullable String outcome, Instant endedAt, long sizeBytes,
    int durationDays, DurationSource durationSource) {

        /** The greatest length of an item outcome, the same limit as its title. */
        public static final int MAX_OUTCOME_LENGTH = 200;

        /**
         * @throws NullPointerException     if the ref, the ended instant or the duration source is {@code null}
         * @throws IllegalArgumentException if the title or outcome exceeds 200 characters, the size is negative or the
         *                                  duration lies below 7 days
         */
        public Item {
            Objects.requireNonNull(ref, "ref");
            Objects.requireNonNull(endedAt, "endedAt");
            Objects.requireNonNull(durationSource, "durationSource");
            if (title != null && title.codePointCount(0, title.length()) > 200) {
                throw new IllegalArgumentException("'title' has at most 200 characters");
            }
            if (outcome != null && outcome.codePointCount(0, outcome.length()) > MAX_OUTCOME_LENGTH) {
                throw new IllegalArgumentException("'outcome' has at most %d characters"
                        .formatted(MAX_OUTCOME_LENGTH));
            }
            if (sizeBytes < 0) {
                throw new IllegalArgumentException("'size_bytes' is not negative: " + sizeBytes);
            }
            if (durationDays < 7) {
                throw new IllegalArgumentException("'duration_days' is at least 7: " + durationDays);
            }
        }
    }

    private static void onlyOn(Event event, Set<Event> events, @Nullable Object member, String name) {
        if (member != null && !events.contains(event)) {
            throw new IllegalArgumentException("'%s' does not belong to a %s event".formatted(name, event.wireName()));
        }
    }

    private static void requiredOn(Event event, Set<Event> events, @Nullable Object member, String name) {
        onlyOn(event, events, member, name);
        if (member == null && events.contains(event) && !allowsNull(event, name)) {
            throw new IllegalArgumentException("A %s event has '%s'".formatted(event.wireName(), name));
        }
    }

    /** The members the schema requires of their event while allowing a {@code null}: device_id on decided. */
    private static boolean allowsNull(Event event, String name) {
        return event == Event.DECIDED && "device_id".equals(name);
    }
}
