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
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;


import org.jspecify.annotations.Nullable;

import lombok.Builder;

/**
 * One entry of {@code follow_ups[]} in a plan's status document (PM-WF-17): a follow-up plan a re-planning recorded,
 * with the deliverables it moved there. A follow-up of a plan without an epic is a recorded proposal the operator
 * starts as a new plan; one of an epic plan names the queue row staged for it.
 *
 * @param followUpId   the follow-up, {@code FU-} and digits
 * @param replanId     the re-planning that recorded it, {@code RP-} and digits
 * @param kind         what the follow-up is
 * @param title        its title, 1 to 200 characters
 * @param scope        its scope text, 1 to 2000 characters
 * @param deliverables the deliverables that moved to it, in the revision's order
 * @param splitRef     the preserved ref a split follow-up starts from; {@code null} for every other kind
 * @param epicRow      the plan id of the queue row staged for it in the plan's epic; {@code null} for a plan without
 *                     an epic, whose follow-up is a recorded proposal
 * @param recordedAt   when the record was written
 * @since 0.1
 */
@Builder(toBuilder = true)
public record FollowUpRecord(String followUpId, String replanId, Kind kind, String title, String scope,
List<MovedDeliverable> deliverables, @Nullable String splitRef, @Nullable String epicRow, Instant recordedAt) {

    /** The longest title the schema admits, in characters. */
    public static final int MAX_TITLE = 200;

    /** The longest scope text the schema admits, in characters. */
    public static final int MAX_SCOPE = 2000;

    private static final Pattern EPIC_ROW = Pattern.compile("[a-z0-9][a-z0-9-]{1,62}[a-z0-9]");

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if an identifier lies outside its grammar, or the title or the scope is empty
     *                                  or too long
     */
    public FollowUpRecord {
        ReplanRecord.requireMatch(ReplanRecord.FOLLOW_UP_ID, followUpId, "follow_up_id");
        ReplanRecord.requireMatch(ReplanRecord.REPLAN_ID, replanId, "replan_id");
        Objects.requireNonNull(kind, "kind");
        requireLength(title, "title", MAX_TITLE);
        requireLength(scope, "scope", MAX_SCOPE);
        deliverables = deliverables == null ? List.of() : List.copyOf(deliverables);
        if (epicRow != null) {
            ReplanRecord.requireMatch(EPIC_ROW, epicRow, "epic_row");
        }
        Objects.requireNonNull(recordedAt, "recordedAt");
    }

    private static void requireLength(String value, String member, int longest) {
        Objects.requireNonNull(value, member);
        if (value.isEmpty() || value.codePointCount(0, value.length()) > longest) {
            throw new IllegalArgumentException("'%s' has 1 to %d characters".formatted(member, longest));
        }
    }

    /**
     * What a follow-up plan is.
     *
     * @since 0.1
     */
    public enum Kind implements WireNamed {

        /** The second pull request of a split change, started from the preserved ref after this plan. */
        SPLIT("split"),

        /** Dropped work for a later plan. */
        DEFERRED("deferred"),

        /** A row this plan waits for; epic plans only. */
        PREREQUISITE("prerequisite");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    /**
     * A deliverable that moved to a follow-up plan.
     *
     * @param deliverableId the deliverable, {@code D} and digits
     * @param title         its title
     * @since 0.1
     */
    public record MovedDeliverable(String deliverableId, String title) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the id lies outside its grammar
         */
        public MovedDeliverable {
            ReplanRecord.requireMatch(ReplanRecord.DELIVERABLE_ID, deliverableId, "deliverable_id");
            Objects.requireNonNull(title, "title");
        }
    }
}
