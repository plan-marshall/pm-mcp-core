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
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The queue row {@code queue/<plan_id>.json} of the git-tracked epic ledger (Store Schemas § Queue Row): one row per
 * staged plan, keyed by the plan's {@code plan_id}.
 * <p>
 * Every member is the member of the schema file {@code de/planmarshall/core/store/queue-row.schema.json} in that
 * file's order, with the bounds the file states; {@code EpicQueueRowSchemaParityTest} holds the record and the file
 * together. The members {@code intake}, {@code follow_up}, {@code disposition}, {@code origin} and
 * {@code promoted_from} are the only optional ones; a member the file does not declare — {@code regrounded_at_sha} and
 * {@code reground_verdict} among them — is refused by the closed schema and by the codec.
 * <p>
 * The type carries no writer. A consumer changes a group of members through the copy method of that group
 * ({@link #withStatus(Status, Instant)}, {@link #withHeld(Held, Instant)}, {@link #withStaging(List, DeclaredSurface,
 * Instant)}, {@link #withPosition(int, Instant)} and {@link #disposed(Disposition, Instant)}), and
 * {@link EpicQueueStore} writes the result under the epic lock. {@code position} is the store's: only the store's
 * {@code create} assigns it, and only the re-order of a re-cut changes it; the staging caller never states it.
 * <p>
 * What a row waits for (a prerequisite, a lock, the scope, an overlap) is derived on read and never stored; the row
 * carries no wait state. The status partition and the one derived fact the specification states beside it are on
 * {@link Status}.
 *
 * @param formatVersion   the format version of the document; 1
 * @param planId          the row's identity and the name of its file, in the plan-id grammar
 * @param ordinal         the display-only epic-local ordinal, 1 to 69 characters; never addressed
 * @param position        the order in which rows are admitted, 0 to {@link Integer#MAX_VALUE}, unique within the epic by
 *                        read-side invariant
 * @param workstreamId    the workstream the row belongs to; {@code null} while it belongs to none
 * @param status          the row's state in the closed plan vocabulary
 * @param held            why the row cannot start, or {@code null} while it is not held
 * @param prerequisites   the plan ids of the rows of this epic the start waits for, unique
 * @param declaredSurface the row's expected surface, as the staging check wrote it
 * @param specSection     the anchor of the row's section in the plan specification
 * @param doneWhen        the row's observable completion criterion, 10 to 300 characters
 * @param intake          the message that staged the row from another epic; {@code null} for a row of this epic
 * @param followUp        the re-planning that staged the row; {@code null} for a staged row of a plan
 * @param disposition     what the row's work left behind; {@code null} while it carries none
 * @param origin          the chat and the turn of the proposal that staged the row (PM-WF-24); {@code null} for a row no
 *                        chat led to
 * @param promotedFrom    the register item and the review draft a review's commit promoted the row from; {@code null}
 *                        for a row no review promoted
 * @param stagedAt        when the row was staged
 * @param startedAt       when the plan of the row was started; {@code null} before
 * @param updatedAt       the row's last write
 * @since 0.1
 */
@Builder
public record EpicQueueRow(int formatVersion, String planId, String ordinal, int position,
@Nullable String workstreamId, Status status, @Nullable Held held, List<String> prerequisites,
DeclaredSurface declaredSurface, String specSection, String doneWhen, @Nullable Intake intake,
@Nullable FollowUp followUp, @Nullable Disposition disposition, @Nullable ChatOrigin origin,
@Nullable PromotedFrom promotedFrom, Instant stagedAt, @Nullable Instant startedAt, Instant updatedAt) {

    /** The one format version of the queue-row document. */
    public static final int FORMAT_VERSION = 1;

    /** The grammar of the plan id, the schema file's pattern. */
    static final Pattern PLAN_ID = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");

    /**
     * The greatest length of an {@code ordinal}, in characters: the prefix {@code PLAN-} and the longest plan id, so
     * the ordinal of every valid plan id is admitted.
     */
    public static final int ORDINAL_MAX_LENGTH = 69;

    /** The grammar of a workstream id, the schema file's pattern. */
    static final Pattern WORKSTREAM_ID = Pattern.compile("^[a-z0-9][a-z0-9-]{0,62}[a-z0-9]$");

    /** The grammar of a hold reason, the schema file's pattern. */
    static final Pattern HELD_REASON = Pattern.compile("^[a-z][a-z0-9_]*$");

    /** The grammar of the spec section anchor, the schema file's pattern. */
    static final Pattern SPEC_SECTION = Pattern.compile("^[a-z0-9][a-z0-9_-]{0,127}$");

    /** The grammar of a message id, the schema file's pattern. */
    @SuppressWarnings("java:S6353") // the schema file's pattern character for character; the parity test pins it
    static final Pattern MESSAGE_ID = Pattern.compile("^msg-[0-9]{4,}$");

    /** The grammar of a follow-up id, the schema file's pattern. */
    @SuppressWarnings("java:S6353") // the schema file's pattern character for character; the parity test pins it
    static final Pattern FOLLOW_UP_ID = Pattern.compile("^FU-[0-9]+$");

    /**
     * @throws IllegalArgumentException if a member is out of its bound or its invariant is broken
     * @throws NullPointerException     if a non-nullable value is {@code null}
     */
    public EpicQueueRow {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("'format_version' is %d: %d".formatted(FORMAT_VERSION, formatVersion));
        }
        if (position < 0) {
            throw new IllegalArgumentException("'position' is at least 0: " + position);
        }
        Objects.requireNonNull(planId, "planId");
        if (!PLAN_ID.matcher(planId).matches()) {
            throw new IllegalArgumentException("'plan_id' is not a plan id: " + planId);
        }
        Objects.requireNonNull(ordinal, "ordinal");
        var ordinalLength = ordinal.codePointCount(0, ordinal.length());
        if (ordinalLength < 1 || ordinalLength > ORDINAL_MAX_LENGTH) {
            throw new IllegalArgumentException("an 'ordinal' is 1 to %d characters: %d".formatted(ORDINAL_MAX_LENGTH, ordinalLength));
        }
        if (workstreamId != null && !WORKSTREAM_ID.matcher(workstreamId).matches()) {
            throw new IllegalArgumentException("'workstream_id' is not a workstream id: " + workstreamId);
        }
        Objects.requireNonNull(status, "status");
        prerequisites = List.copyOf(Objects.requireNonNull(prerequisites, "prerequisites"));
        var seen = new HashSet<String>();
        for (var prerequisite : prerequisites) {
            Objects.requireNonNull(prerequisite, "prerequisite");
            if (!PLAN_ID.matcher(prerequisite).matches()) {
                throw new IllegalArgumentException("a 'prerequisites' entry is not a plan id: " + prerequisite);
            }
            if (!seen.add(prerequisite)) {
                throw new IllegalArgumentException("'prerequisites' holds '%s' twice".formatted(prerequisite));
            }
        }
        Objects.requireNonNull(declaredSurface, "declaredSurface");
        Objects.requireNonNull(specSection, "specSection");
        if (!SPEC_SECTION.matcher(specSection).matches()) {
            throw new IllegalArgumentException("'spec_section' is not an anchor: " + specSection);
        }
        Objects.requireNonNull(doneWhen, "doneWhen");
        var doneWhenLength = doneWhen.codePointCount(0, doneWhen.length());
        if (doneWhenLength < 10 || doneWhenLength > 300) {
            throw new IllegalArgumentException("a 'done_when' is 10 to 300 characters: " + doneWhenLength);
        }
        Objects.requireNonNull(stagedAt, "stagedAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
    }

    /**
     * @param newStatus  the state the row moves to
     * @param updatedAt  the instant of the write
     * @return this row with the moved status and the write's instant
     */
    public EpicQueueRow withStatus(Status newStatus, Instant updatedAt) {
        return new EpicQueueRow(formatVersion, planId, ordinal, position, workstreamId, newStatus, held, prerequisites,
                declaredSurface, specSection, doneWhen, intake, followUp, disposition, origin,
                promotedFrom, stagedAt, startedAt, updatedAt);
    }

    /**
     * @param newHeld    the hold, or {@code null} to clear it
     * @param updatedAt  the instant of the write
     * @return this row with the hold and the write's instant
     */
    public EpicQueueRow withHeld(@Nullable Held newHeld, Instant updatedAt) {
        return new EpicQueueRow(formatVersion, planId, ordinal, position, workstreamId, status, newHeld, prerequisites,
                declaredSurface, specSection, doneWhen, intake, followUp, disposition, origin,
                promotedFrom, stagedAt, startedAt, updatedAt);
    }

    /**
     * @param newPrerequisites   the plan ids the start waits for, unique
     * @param newDeclaredSurface the row's expected surface
     * @param updatedAt          the instant of the write
     * @return this row with the staging members and the write's instant
     */
    public EpicQueueRow withStaging(List<String> newPrerequisites, DeclaredSurface newDeclaredSurface,
            Instant updatedAt) {
        return new EpicQueueRow(formatVersion, planId, ordinal, position, workstreamId, status, held,
                newPrerequisites, newDeclaredSurface, specSection, doneWhen, intake, followUp, disposition, origin,
                promotedFrom, stagedAt, startedAt, updatedAt);
    }

    /**
     * @param newPosition the order the re-order assigned
     * @param updatedAt   the instant of the write
     * @return this row at the new position and with the write's instant
     */
    public EpicQueueRow withPosition(int newPosition, Instant updatedAt) {
        return new EpicQueueRow(formatVersion, planId, ordinal, newPosition, workstreamId, status, held, prerequisites,
                declaredSurface, specSection, doneWhen, intake, followUp, disposition, origin,
                promotedFrom, stagedAt, startedAt, updatedAt);
    }

    /**
     * @param newDisposition what the row's work left behind
     * @param updatedAt      the instant of the write
     * @return this row with the disposition and the write's instant
     */
    public EpicQueueRow disposed(Disposition newDisposition, Instant updatedAt) {
        return new EpicQueueRow(formatVersion, planId, ordinal, position, workstreamId, status, held, prerequisites,
                declaredSurface, specSection, doneWhen, intake, followUp, newDisposition, origin, promotedFrom, stagedAt,
                startedAt, updatedAt);
    }

    /**
     * The closed plan vocabulary of a row, partitioned as the specification states it (Model Work § Git-Distributed
     * Epic Ledger): twelve statuses, each set by an act the specification names. The act of {@link #TRANSFERRED}, the
     * cross-epic transfer, is not built, so no class of this repository sets that status; an act of the engine or the
     * operator sets every other one. A status the specification names no act for is no member; {@code parked},
     * {@code superseded}, {@code split} and {@code resolved} left the vocabulary for that reason (ADR
     * core-store/176), and a row file that carries one of them is refused like any unknown status.
     *
     * @since 0.1
     */
    public enum Status {
        /** Staged and not started; launchability is derived, never a status. */
        STAGED("staged", Partition.LIVE),
        /** The plan of the row was started. */
        RUNNING("running", Partition.LIVE),
        /** The operator pauses the plan. */
        PAUSING("pausing", Partition.LIVE),
        /** The plan is paused. */
        PAUSED("paused", Partition.LIVE),
        /** The plan ended handed back; the landing reconciliation observes its pull request. */
        HANDED_BACK("handed_back", Partition.LIVE),
        /** The pull request of the plan merged. */
        MERGED("merged", Partition.TERMINAL_SHIPPED),
        /** The plan's outcome was {@code no_change}. */
        COMPLETED("completed", Partition.TERMINAL_SHIPPED),
        /** The plan ended returned; the work may be staged again as a new row. */
        RETURNED("returned", Partition.TERMINAL_CLOSED_UNSHIPPED),
        /** The plan's outcome was {@code cancelled}. */
        CANCELLED("cancelled", Partition.TERMINAL_CLOSED_UNSHIPPED),
        /** The plan ended abandoned, aborted, or its pull request closed without the merge. */
        ABANDONED("abandoned", Partition.TERMINAL_CLOSED_UNSHIPPED),
        /** The row was withdrawn and no successor carries it. */
        RETIRED("retired", Partition.TERMINAL_CLOSED_UNSHIPPED),
        /** The row moved to another epic's ledger; no act of this repository sets it yet (ADR core-store/176). */
        TRANSFERRED("transferred", Partition.TERMINAL_CLOSED_UNSHIPPED);

        private final String wireName;
        private final Partition partition;

        Status(String wireName, Partition partition) {
            this.wireName = wireName;
            this.partition = partition;
        }

        /** @return the name of the value in the schema file and the document */
        public String wireName() {
            return wireName;
        }

        /** @return the partition of the closed plan vocabulary the status belongs to */
        public Partition partition() {
            return partition;
        }

        /** @return whether the status counts toward the epic's {@code parallelization_scope} */
        public boolean countsTowardParallelizationScope() {
            return this == RUNNING || this == PAUSING || this == PAUSED;
        }
    }

    /**
     * The partition of the closed plan vocabulary (Model Work § Git-Distributed Epic Ledger).
     *
     * @since 0.1
     */
    public enum Partition {
        /** A row that is still working. */
        LIVE("live"),
        /** A row whose plan's pull request merged. */
        TERMINAL_SHIPPED("terminal.shipped"),
        /** A row that ended without shipping. */
        TERMINAL_CLOSED_UNSHIPPED("terminal.closed_unshipped");

        private final String wireName;

        Partition(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the partition in the specification */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * Why a row cannot start (Store Schemas § Queue Row, {@code held}).
     *
     * @param reason the hold reason in the schema file's grammar
     * @param at     when the hold was written
     * @since 0.1
     */
    public record Held(String reason, Instant at) {

        /**
         * @throws IllegalArgumentException if the reason is out of its pattern
         * @throws NullPointerException     if a member is {@code null}
         */
        public Held {
            Objects.requireNonNull(reason, "reason");
            if (!HELD_REASON.matcher(reason).matches()) {
                throw new IllegalArgumentException("a hold 'reason' is a reason code: " + reason);
            }
            Objects.requireNonNull(at, "at");
        }
    }

    /**
     * The row's expected surface, as the staging check wrote it (Store Schemas § Queue Row,
     * {@code declared_surface}).
     *
     * @param paths   the paths the row expects to touch, each at least one character
     * @param modules the modules the row expects to touch, each at least one character
     * @since 0.1
     */
    public record DeclaredSurface(List<String> paths, List<String> modules) {

        /**
         * @throws IllegalArgumentException if a path or a module is empty
         * @throws NullPointerException     if a value is {@code null}
         */
        public DeclaredSurface {
            paths = nonEmpty(Objects.requireNonNull(paths, "paths"), "paths");
            modules = nonEmpty(Objects.requireNonNull(modules, "modules"), "modules");
        }

        private static List<String> nonEmpty(List<String> values, String member) {
            for (var value : values) {
                Objects.requireNonNull(value, member);
                if (value.isEmpty()) {
                    throw new IllegalArgumentException("a '%s' entry is at least 1 character".formatted(member));
                }
            }
            return List.copyOf(values);
        }
    }

    /**
     * The message that staged the row from another epic (Store Schemas § Queue Row, {@code intake}).
     *
     * @param sourceEpic     the epic the message came from
     * @param sourcePlanId   the plan the message came from
     * @param sourceLocation where in the source the work sits
     * @param messageId      the intake message the row answers
     * @since 0.1
     */
    @Builder
    public record Intake(String sourceEpic, String sourcePlanId, String sourceLocation, String messageId) {

        /**
         * @throws IllegalArgumentException if a member is out of its pattern
         * @throws NullPointerException     if a member is {@code null}
         */
        public Intake {
            requirePattern(sourceEpic, PLAN_ID, "'source_epic'");
            requirePattern(sourcePlanId, PLAN_ID, "'source_plan_id'");
            Objects.requireNonNull(sourceLocation, "sourceLocation");
            requirePattern(messageId, MESSAGE_ID, "'message_id'");
        }
    }

    /**
     * The re-planning that staged the row (Store Schemas § Queue Row, {@code follow_up}).
     *
     * @param sourcePlanId the plan whose re-planning staged the row
     * @param followUpId   the follow-up record
     * @param kind         why the row exists
     * @param splitRef     for a split, the preserved ref the started plan's branch begins from; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record FollowUp(String sourcePlanId, String followUpId, Kind kind, @Nullable String splitRef) {

        /**
         * @throws IllegalArgumentException if a member is out of its pattern
         * @throws NullPointerException     if a non-nullable member is {@code null}
         */
        public FollowUp {
            requirePattern(sourcePlanId, PLAN_ID, "'source_plan_id'");
            requirePattern(followUpId, FOLLOW_UP_ID, "'follow_up_id'");
            Objects.requireNonNull(kind, "kind");
        }

        /** Why a re-planning staged the row (Store Schemas § Queue Row, {@code follow_up.kind}).
         *
         * @since 0.1
         */
        public enum Kind {
            /** The row is one part of a split plan. */
            SPLIT("split"),
            /** The row carries work the re-planning deferred. */
            DEFERRED("deferred"),
            /** The row is a prerequisite the re-planning found. */
            PREREQUISITE("prerequisite");

            private final String wireName;

            Kind(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the schema file and the document */
            public String wireName() {
                return wireName;
            }
        }
    }

    /**
     * The review promotion that wrote the row (Store Schemas § Queue Row, {@code promoted_from}): the register item
     * and the review draft, by its last write. A review's commit writes the row before the item becomes
     * {@code promoted}; after a crash between the two writes it recognises its own row by this member and promotes
     * the item, and refuses a row of the plan id another writer staged.
     *
     * @param itemId         the register item the row was promoted from
     * @param draftUpdatedAt the last write of the review draft whose commit wrote the row
     * @since 0.1
     */
    public record PromotedFrom(String itemId, Instant draftUpdatedAt) {

        /**
         * @throws IllegalArgumentException if the item id is out of its pattern
         * @throws NullPointerException     if a member is {@code null}
         */
        public PromotedFrom {
            requirePattern(itemId, EpicRegisterItem.ITEM_ID, "'item_id'");
            Objects.requireNonNull(draftUpdatedAt, "draftUpdatedAt");
        }
    }

    /**
     * What the row's work left behind (Store Schemas § Queue Row, {@code disposition}).
     *
     * @param kind      what happened to the work
     * @param messageId the {@code intake_confirmed} message the disposition answers
     * @param at        when the disposition was written
     * @since 0.1
     */
    public record Disposition(Kind kind, String messageId, Instant at) {

        /**
         * @throws IllegalArgumentException if a member is out of its pattern
         * @throws NullPointerException     if a member is {@code null}
         */
        public Disposition {
            Objects.requireNonNull(kind, "kind");
            requirePattern(messageId, MESSAGE_ID, "'message_id'");
            Objects.requireNonNull(at, "at");
        }

        /** What happened to the row's work (Store Schemas § Queue Row, {@code disposition.kind}).
         *
         * @since 0.1
         */
        public enum Kind {
            /** The row moved to another epic. */
            TRANSFERRED("transferred"),
            /** The work was re-scoped. */
            RE_SCOPED("re-scoped"),
            /** The work was left alone. */
            LEFT_ALONE("left_alone");

            private final String wireName;

            Kind(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the schema file and the document */
            public String wireName() {
                return wireName;
            }
        }
    }

    private static void requirePattern(String value, Pattern pattern, String member) {
        Objects.requireNonNull(value, member);
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("%s is not in its grammar: %s".formatted(member, value));
        }
    }
}
