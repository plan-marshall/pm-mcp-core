/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import de.planmarshall.core.store.EpicQueueRow;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Decides whether one queue row is launchable (Model Work § Server-Started Plans, _Admission_; watch PM-WATCH-DISP-22).
 * <p>
 * A row is launchable when it is {@code staged}, not {@code held}, its claim section is not {@code unreadable}, every
 * prerequisite row is in {@code terminal.shipped} and its landing is recorded, analysed and every re-cut that analysis
 * caused is applied, the row's plan does not exist yet, and the row's lock is not held. A row with no prerequisite edge
 * to a plan whose landing is still to be analysed is not held by it: only prerequisites' landings are read.
 * <p>
 * The landing, claim-section, lock and existing-plan facts are inputs of a small value type the caller fills; the
 * producers of those facts arrive later and the assembly fills them. Every wait reason is derived on read and never
 * stored.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicLaunchability {

    /** The detail naming an unreadable claim section, distinguished by the row read as {@code spec_unreadable}. */
    public static final String CLAIM_SECTION_UNREADABLE = "claim_section_unreadable";

    /** The detail naming a row whose plan already exists. */
    public static final String PLAN_EXISTS = "plan_exists";

    /** The parse state of a row's staged claim section. */
    public enum ClaimSectionState {
        /** The section parsed. */
        PARSED("parsed"),
        /** The section exists but does not parse. */
        UNREADABLE("unreadable"),
        /** The claim section exists and holds no content. */
        EMPTY("empty"),
        /** No parse state is recorded. */
        ABSENT("absent");

        private final String wireName;

        ClaimSectionState(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the state */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The landing facts of one prerequisite plan.
     *
     * @param recorded     whether the landing is recorded
     * @param analysed     whether the landing was analysed
     * @param recutApplied whether every re-cut the analysis caused was applied
     */
    public record LandingState(boolean recorded, boolean analysed, boolean recutApplied) {
    }

    /**
     * The derived-on-read facts the launchability check consumes.
     *
     * @param landings       the landing facts by plan id
     * @param claimSections  the claim-section parse states by plan id
     * @param lockedPlanIds  the plan ids whose lock is held
     * @param existingPlanIds the plan ids whose plan already exists
     */
    @Builder
    public record Facts(Map<String, LandingState> landings, Map<String, ClaimSectionState> claimSections,
    Set<String> lockedPlanIds, Set<String> existingPlanIds) {

        /** Normalizes absent collections to empty ones. */
        public Facts {
            landings = landings == null ? Map.of() : Map.copyOf(landings);
            claimSections = claimSections == null ? Map.of() : Map.copyOf(claimSections);
            lockedPlanIds = lockedPlanIds == null ? Set.of() : Set.copyOf(lockedPlanIds);
            existingPlanIds = existingPlanIds == null ? Set.of() : Set.copyOf(existingPlanIds);
        }

        /**
         * @param extras additional plan ids whose plan now exists
         * @return a copy whose existing-plan set also holds the extras
         */
        public Facts withExistingPlanIds(Set<String> extras) {
            var merged = new TreeSet<>(existingPlanIds);
            merged.addAll(extras);
            return new Facts(landings, claimSections, lockedPlanIds, merged);
        }
    }

    /** Why a row cannot start. */
    public enum WaitReason {
        /** A prerequisite is not shipped or its landing is not analysed. */
        DEPENDENCY("dependency"),
        /** A cross-plan lock the row would take is held. */
        LOCK("lock"),
        /** The epic's parallelization scope is full. */
        SCOPE("scope"),
        /** The row overlaps a running plan beyond the overlap limit. */
        OVERLAP("overlap"),
        /** The row is not staged, is held, or its section is unreadable. */
        HELD("held");

        private final String wireName;

        WaitReason(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wait reason's wire name */
        public String wireName() {
            return wireName;
        }
    }

    /** The verdict for one row. */
    public sealed interface Verdict permits EpicLaunchability.Launchable, EpicLaunchability.Waiting {
    }

    /** The row is launchable. */
    public record Launchable() implements Verdict {
    }

    /**
     * The row cannot start, with its derived reason.
     *
     * @param reason        the wait reason
     * @param namedPlanId   the plan the reason names, or {@code null}
     * @param detail        the finer detail, or {@code null}
     */
    public record Waiting(WaitReason reason, @Nullable String namedPlanId, @Nullable String detail)
            implements Verdict {
    }

    /**
     * Evaluates one row.
     *
     * @param row    the row
     * @param rows   all rows of the epic by plan id
     * @param facts  the caller-filled facts
     * @return the verdict
     */
    public static Verdict evaluate(EpicQueueRow row, Map<String, EpicQueueRow> rows, Facts facts) {
        Objects.requireNonNull(row, "row");
        Objects.requireNonNull(rows, "rows");
        Objects.requireNonNull(facts, "facts");
        var ownWait = ownWait(row, facts);
        if (ownWait != null) {
            return ownWait;
        }
        for (var prerequisiteId : row.prerequisites()) {
            var prerequisiteWait = prerequisiteWait(prerequisiteId, rows, facts);
            if (prerequisiteWait != null) {
                return prerequisiteWait;
            }
        }
        if (facts.lockedPlanIds().contains(row.planId())) {
            return new Waiting(WaitReason.LOCK, row.planId(), "lock_held");
        }
        return new Launchable();
    }

    private static @Nullable Waiting ownWait(EpicQueueRow row, Facts facts) {
        if (row.status() != EpicQueueRow.Status.STAGED) {
            return new Waiting(WaitReason.HELD, null, "not_staged:" + row.status().wireName());
        }
        if (facts.existingPlanIds().contains(row.planId())) {
            return new Waiting(WaitReason.HELD, null, PLAN_EXISTS);
        }
        if (row.held() != null) {
            return new Waiting(WaitReason.HELD, null, row.held().reason());
        }
        if (facts.claimSections().get(row.planId()) == ClaimSectionState.UNREADABLE) {
            return new Waiting(WaitReason.HELD, null, CLAIM_SECTION_UNREADABLE);
        }
        return null;
    }

    private static @Nullable Waiting prerequisiteWait(String prerequisiteId, Map<String, EpicQueueRow> rows,
            Facts facts) {
        var prerequisite = rows.get(prerequisiteId);
        if (prerequisite == null
                || prerequisite.status().partition() != EpicQueueRow.Partition.TERMINAL_SHIPPED) {
            return new Waiting(WaitReason.DEPENDENCY, prerequisiteId, "prerequisite_not_shipped");
        }
        var landing = facts.landings().get(prerequisiteId);
        if (landing == null || !landing.recorded()) {
            return new Waiting(WaitReason.DEPENDENCY, prerequisiteId, "landing_unrecorded");
        }
        if (!landing.analysed()) {
            return new Waiting(WaitReason.DEPENDENCY, prerequisiteId, "landing_unanalyzed");
        }
        if (!landing.recutApplied()) {
            return new Waiting(WaitReason.DEPENDENCY, prerequisiteId, "recut_pending");
        }
        return null;
    }
}
