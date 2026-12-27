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

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;

import de.planmarshall.core.service.LiveWork;
import de.planmarshall.core.spi.EpicReleasePort;
import de.planmarshall.core.spi.ScopeEnd;
import de.planmarshall.core.store.ReleaseRecord;
import de.planmarshall.core.store.ReleaseRecord.Ending;
import de.planmarshall.core.store.ReleaseRecord.Kind;

/**
 * The ends of a released project's plans and epics (PM-MIG-5; Credentials &amp; Enrolment § Releasing Ends Work as the
 * Operator Ends It, steps 3 and 4): a plan that has not ended, whatever its state, ends with the outcome
 * {@code released} and the operator's reason through the plan end of the engine, an epic through
 * {@link EpicReleasePort}. {@link ProjectRelease} decides which are asked for, and in which order.
 * <p>
 * The class holds these two ports and the listing of the live work, and nothing that reaches a repository, a ledger or
 * a queue row. What the ends write is the engine's, inside the machine store.
 *
 * @since 0.1
 */
public final class ReleaseEnds {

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
     * @param projectId the released project
     * @return its plans and epics that have not ended
     */
    List<Ending> live(String projectId) {
        return liveWork.of(projectId).stream().flatMap(item -> switch (item.kind()) {
            case PLAN -> Stream.of(new Ending(Kind.PLAN, item.id()));
            case EPIC -> Stream.of(new Ending(Kind.EPIC, item.id()));
            case JOB -> Stream.empty();
        }).toList();
    }

    /**
     * @param planId  a plan of the project
     * @param release the operator's act
     * @return the plan and why it did not end; empty when it ended
     */
    Optional<NotEnded> endPlan(String planId, ReleaseRecord release) {
        return ended(Kind.PLAN, planId, () -> plans.endPlan(ScopeEnd.PlanEnd.builder().planId(planId)
                .outcome(ScopeEnd.Outcome.RELEASED).reason(release.reason()).channel(release.channel())
                .deviceId(release.deviceId()).build()));
    }

    /**
     * @param epicId  an epic of the project
     * @param release the operator's act
     * @return the epic and why it did not end; empty when it ended
     */
    Optional<NotEnded> endEpic(String epicId, ReleaseRecord release) {
        return ended(Kind.EPIC, epicId, () -> epics.release(EpicReleasePort.ReleaseRequest.builder().epicId(epicId)
                .reason(release.reason()).channel(release.channel()).deviceId(release.deviceId()).build()));
    }

    /** An item that ended meanwhile, or whose directory is gone, needs no end; every other refusal leaves it. */
    private static Optional<NotEnded> ended(Kind kind, String id, Supplier<ScopeEnd.Result> end) {
        return NotEnded.after(kind.wireName(), id, () -> switch (end.get()) {
            case ScopeEnd.Ended _ -> Optional.empty();
            case ScopeEnd.Refused(var cause) when cause == ScopeEnd.Cause.ALREADY_ENDED
                    || cause == ScopeEnd.Cause.UNKNOWN_SCOPE -> Optional.empty();
            case ScopeEnd.Refused(var cause) -> Optional.of(cause.wireName());
        });
    }
}
