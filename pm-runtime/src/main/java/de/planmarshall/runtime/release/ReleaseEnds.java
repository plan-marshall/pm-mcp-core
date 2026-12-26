/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.release;

import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import de.planmarshall.core.service.LiveWork;
import de.planmarshall.core.spi.EpicReleasePort;
import de.planmarshall.core.spi.ScopeEnd;
import de.planmarshall.core.store.ReleaseRecord;
import de.planmarshall.core.store.StoreRefusal;

/**
 * The ends of a released project's plans and epics (PM-MIG-5; Credentials &amp; Enrolment § Releasing Ends Work as the
 * Operator Ends It, steps 3 and 4): every plan that has not ended, whatever its state, ends with the outcome
 * {@code released} and the operator's reason through the plan end of the engine, and then every epic that has not ended
 * through {@link EpicReleasePort}.
 * <p>
 * The class holds these two ports and the listing of the live work, and nothing that reaches a repository, a ledger or
 * a queue row. What the ends write is the engine's, inside the machine store.
 *
 * @since 0.1
 */
public final class ReleaseEnds {

    private static final Comparator<LiveWork.Item> PLANS_FIRST = Comparator.comparing(LiveWork.Item::kind);

    private final LiveWork liveWork;
    private final ScopeEnd plans;
    private final EpicReleasePort epics;

    /**
     * @param liveWork the listing of the project's plans and epics that have not ended
     * @param plans    the plan end of the engine
     * @param epics    the epic release of the engine
     */
    public ReleaseEnds(LiveWork liveWork, ScopeEnd plans, EpicReleasePort epics) {
        this.liveWork = Objects.requireNonNull(liveWork, "liveWork");
        this.plans = Objects.requireNonNull(plans, "plans");
        this.epics = Objects.requireNonNull(epics, "epics");
    }

    /**
     * Ends every plan and epic of the project that has not ended. The live work is listed again after each pass, so a
     * plan whose creation was under way when the release was recorded is ended as well; each item is asked to end once.
     * One that cannot be ended does not keep the others.
     *
     * @param projectId the released project
     * @param release   the operator's act
     * @return the plans and epics that did not end; empty when all did
     */
    public List<NotEnded> end(String projectId, ReleaseRecord release) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(release, "release");
        var asked = new HashSet<LiveWork.Item>();
        var left = new ArrayList<NotEnded>();
        for (var pass = notAsked(projectId, asked); !pass.isEmpty(); pass = notAsked(projectId, asked)) {
            for (var item : pass) {
                asked.add(item);
                end(item, release).ifPresent(left::add);
            }
        }
        return List.copyOf(left);
    }

    private List<LiveWork.Item> notAsked(String projectId, Set<LiveWork.Item> asked) {
        return liveWork.of(projectId).stream()
                .filter(item -> item.kind() != LiveWork.Kind.JOB && !asked.contains(item))
                .sorted(PLANS_FIRST).toList();
    }

    private Optional<NotEnded> end(LiveWork.Item item, ReleaseRecord release) {
        return switch (item.kind()) {
            case PLAN -> ended(item, () -> plans.endPlan(ScopeEnd.PlanEnd.builder().planId(item.id())
                    .outcome(ScopeEnd.Outcome.RELEASED).reason(release.reason()).channel(release.channel())
                    .deviceId(release.deviceId()).build()));
            case EPIC -> ended(item, () -> epics.release(EpicReleasePort.ReleaseRequest.builder().epicId(item.id())
                    .reason(release.reason()).channel(release.channel()).deviceId(release.deviceId()).build()));
            case JOB -> Optional.empty();
        };
    }

    /** An item that ended meanwhile, or whose directory is gone, needs no end; every other refusal leaves it. */
    private static Optional<NotEnded> ended(LiveWork.Item item, Supplier<ScopeEnd.Result> end) {
        try {
            return switch (end.get()) {
                case ScopeEnd.Ended _ -> Optional.empty();
                case ScopeEnd.Refused(var cause) when cause == ScopeEnd.Cause.ALREADY_ENDED
                        || cause == ScopeEnd.Cause.UNKNOWN_SCOPE -> Optional.empty();
                case ScopeEnd.Refused(var cause) -> Optional.of(
                        new NotEnded(item.kind().code(), item.id(), cause.wireName()));
            };
        } catch (StoreRefusal | UncheckedIOException e) {
            return Optional.of(NotEnded.of(item.kind().code(), item.id(), e));
        }
    }
}
