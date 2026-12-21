/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.time.Instant;
import java.util.List;
import java.util.Objects;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesRecord.RealizedRename;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.ReferencesRecord.State;

/**
 * The one footprint resolver every reader of the realized footprint goes through (Operator decision 2026-12-11,
 * grilling pass 4, E-1): the live worktree when it exists, a fresh capture; else the persisted capture of the
 * references record; else {@code unresolved} with cause {@code pending}, never another tree's empty set.
 *
 * @since 0.1
 */
@UtilityClass
public final class FootprintResolver {

    /** Where the resolved footprint came from. */
    public enum Source {
        /** A fresh capture from the live worktree. */
        LIVE_WORKTREE("live_worktree"),
        /** The persisted capture of the references record. */
        PERSISTED_CAPTURE("persisted_capture"),
        /** No worktree and no persisted measured capture. */
        UNRESOLVED("unresolved");

        private final String wireName;

        Source(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the source */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The resolved realized footprint.
     *
     * @param source          where it came from
     * @param realizedFiles   the realized files
     * @param realizedRenames the rename pairs
     * @param realizedState   the state of the capture
     * @param reason          why the source answered this value
     * @since 0.1
     */
    @Builder
    public record Resolution(Source source, List<String> realizedFiles, List<RealizedRename> realizedRenames,
    RealizedState realizedState, String reason) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Resolution {
            Objects.requireNonNull(source, "source");
            realizedFiles = List.copyOf(Objects.requireNonNull(realizedFiles, "realizedFiles"));
            realizedRenames = List.copyOf(Objects.requireNonNull(realizedRenames, "realizedRenames"));
            Objects.requireNonNull(realizedState, "realizedState");
            Objects.requireNonNull(reason, "reason");
        }

        /** @return whether the resolved footprint is measured */
        public boolean measured() {
            return realizedState.state() == State.MEASURED;
        }
    }

    /**
     * Resolves the realized footprint: the live worktree when it exists (a fresh capture), else the persisted
     * capture, else {@code unresolved} with cause {@code pending}. A failed live capture or a live worktree without
     * a head is never measured and never falls back to a stale persisted capture.
     *
     * @param liveWorktree the port of the plan's live worktree, or {@code null} when no worktree exists
     * @param persisted    the persisted references record, or {@code null}
     * @param baseBranch   the base branch of a live capture
     * @param head         the commit a live capture measured, or {@code null} when no head is known
     * @param capturedAt   when a live capture is taken
     * @return the resolution
     * @throws NullPointerException if a required argument is {@code null}
     */
    public static Resolution resolve(@Nullable WorktreeGitRead liveWorktree,
            @Nullable ReferencesRecord persisted, String baseBranch, @Nullable String head, Instant capturedAt) {
        Objects.requireNonNull(baseBranch, "baseBranch");
        Objects.requireNonNull(capturedAt, "capturedAt");
        if (liveWorktree != null) {
            if (head == null) {
                return new Resolution(Source.UNRESOLVED, List.of(), List.of(), RealizedState.unresolvedPending(),
                        "live worktree present without a head; no fresh capture taken");
            }
            var outcome = FootprintCapture.capture(liveWorktree, baseBranch, head, capturedAt);
            return switch (outcome) {
                case FootprintCapture.Captured(FootprintCapture.Capture(var realizedFiles, var realizedRenames,
                        var realizedState)) -> new Resolution(Source.LIVE_WORKTREE, realizedFiles,
                        realizedRenames, realizedState, "fresh capture from the live worktree");
                case FootprintCapture.Failed(var reason) -> new Resolution(Source.UNRESOLVED, List.of(), List.of(),
                        RealizedState.unresolvedPending(), "live capture failed: " + reason);
            };
        }
        if (persisted != null) {
            var state = persisted.realizedState();
            if (state.state() == State.MEASURED) {
                return new Resolution(Source.PERSISTED_CAPTURE, persisted.realizedFiles(),
                        persisted.realizedRenames(), state, "persisted measured capture");
            }
            if (state.state() == State.UNRESOLVED) {
                return new Resolution(Source.UNRESOLVED, persisted.realizedFiles(),
                        persisted.realizedRenames(), state, "persisted unresolved capture");
            }
            return new Resolution(Source.UNRESOLVED, List.of(), List.of(), RealizedState.unresolvedPending(),
                    "the persisted capture is not_captured");
        }
        return new Resolution(Source.UNRESOLVED, List.of(), List.of(), RealizedState.unresolvedPending(),
                "no live worktree and no persisted capture");
    }
}
