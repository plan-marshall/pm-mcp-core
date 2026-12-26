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

import static org.easymock.EasyMock.createStrictControl;
import static org.easymock.EasyMock.expect;
import static org.junit.jupiter.api.Assertions.assertEquals;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.List;
import org.easymock.IMocksControl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.service.LiveWork;
import de.planmarshall.core.service.LiveWork.Item;
import de.planmarshall.core.service.LiveWork.Kind;
import de.planmarshall.core.spi.EpicReleasePort;
import de.planmarshall.core.spi.EpicReleasePort.ReleaseRequest;
import de.planmarshall.core.spi.ScopeEnd;
import de.planmarshall.core.spi.ScopeEnd.Cause;
import de.planmarshall.core.spi.ScopeEnd.Channel;
import de.planmarshall.core.spi.ScopeEnd.Outcome;
import de.planmarshall.core.spi.ScopeEnd.PlanEnd;
import de.planmarshall.core.store.ReleaseRecord;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The ends of a released project's plans and epics (PM-MIG-5). The ports are strict mocks, and they are all the class
 * holds: a call beside the expected ones, such as the ledger end of an epic ({@code ScopeEnd.endEpic}), fails the
 * test, so a release writes no repository, no ledger and no queue row.
 */
@EnableGeneratorController
@DisplayName("The ends of a released project")
class ReleaseEndsTest {

    private String projectId;
    private Item plan;
    private Item epic;
    private ReleaseRecord release;
    private IMocksControl ports;
    private LiveWork liveWork;
    private ScopeEnd plans;
    private EpicReleasePort epics;
    private ReleaseEnds ends;

    @BeforeEach
    void createPorts() {
        projectId = RuntimeGenerators.projectIds().next();
        plan = new Item(Kind.PLAN, RuntimeGenerators.planIds().next());
        epic = new Item(Kind.EPIC, "epic-" + CoreGenerators.lowerCaseWords(3, 12).next());
        release = new ReleaseRecord(Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next()),
                CoreGenerators.punctuatedTexts(3, 40).next(), Channel.WEB, "dev-0123456789ab");
        ports = createStrictControl();
        liveWork = ports.createMock(LiveWork.class);
        plans = ports.createMock(ScopeEnd.class);
        epics = ports.createMock(EpicReleasePort.class);
        ends = new ReleaseEnds(liveWork, plans, epics);
    }

    private PlanEnd endOf(Item item) {
        return new PlanEnd(item.id(), Outcome.RELEASED, release.reason(), Channel.WEB, release.deviceId());
    }

    private ReleaseRequest releaseOf(Item item) {
        return new ReleaseRequest(item.id(), release.reason(), Channel.WEB, release.deviceId());
    }

    @Test
    @DisplayName("ends every plan released with the operator's reason, then every epic, and touches nothing else")
    void endsPlansThenEpics() {
        var secondPlan = new Item(Kind.PLAN, plan.id() + "-2");
        var job = new Item(Kind.JOB, "b-0123456789abcdef");
        expect(liveWork.of(projectId)).andReturn(List.of(epic, job, plan, secondPlan));
        expect(plans.endPlan(endOf(plan))).andReturn(ScopeEnd.Result.ended());
        expect(plans.endPlan(endOf(secondPlan))).andReturn(ScopeEnd.Result.ended());
        expect(epics.release(releaseOf(epic))).andReturn(ScopeEnd.Result.ended());
        expect(liveWork.of(projectId)).andReturn(List.of(job));
        ports.replay();

        var left = ends.end(projectId, release);

        assertEquals(List.of(), left, "every plan and epic ended");
        ports.verify();
    }

    @Test
    @DisplayName("ends a plan that a creation under way finished only after the first pass")
    void endsAStraggler() {
        var straggler = new Item(Kind.PLAN, plan.id() + "-late");
        expect(liveWork.of(projectId)).andReturn(List.of(plan));
        expect(plans.endPlan(endOf(plan))).andReturn(ScopeEnd.Result.ended());
        expect(liveWork.of(projectId)).andReturn(List.of(straggler));
        expect(plans.endPlan(endOf(straggler))).andReturn(ScopeEnd.Result.ended());
        expect(liveWork.of(projectId)).andReturn(List.of());
        ports.replay();

        assertEquals(List.of(), ends.end(projectId, release), "the late plan ended as well");
        ports.verify();
    }

    @Test
    @DisplayName("asks nothing of a project without live work")
    void nothingToEnd() {
        expect(liveWork.of(projectId)).andReturn(List.of());
        ports.replay();

        assertEquals(List.of(), ends.end(projectId, release), "nothing should be left to end");
        ports.verify();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Cause.class, names = {"ALREADY_ENDED", "UNKNOWN_SCOPE"})
    @DisplayName("a plan and an epic that ended meanwhile need no end")
    void endedMeanwhile(Cause cause) {
        expect(liveWork.of(projectId)).andReturn(List.of(plan, epic));
        expect(plans.endPlan(endOf(plan))).andReturn(ScopeEnd.Result.refused(cause));
        expect(epics.release(releaseOf(epic))).andReturn(ScopeEnd.Result.refused(cause));
        expect(liveWork.of(projectId)).andReturn(List.of());
        ports.replay();

        assertEquals(List.of(), ends.end(projectId, release), "an ended scope is not left");
        ports.verify();
    }

    @Test
    @DisplayName("names a plan that did not end, asks for it once and ends the others all the same")
    void namesWhatIsLeft() {
        var unreadable = new Item(Kind.PLAN, plan.id() + "-2");
        var failure = new UncheckedIOException("the status cannot be read", new IOException("damaged"));
        expect(liveWork.of(projectId)).andReturn(List.of(plan, unreadable, epic));
        expect(plans.endPlan(endOf(plan))).andReturn(ScopeEnd.Result.refused(Cause.NOT_OFFERED));
        expect(plans.endPlan(endOf(unreadable))).andThrow(failure);
        expect(epics.release(releaseOf(epic))).andReturn(ScopeEnd.Result.ended());
        expect(liveWork.of(projectId)).andReturn(List.of(plan, unreadable));
        ports.replay();

        var left = ends.end(projectId, release);

        assertEquals(List.of(new NotEnded("plan", plan.id(), "not_offered"),
                new NotEnded("plan", unreadable.id(), "the status cannot be read")), left, "both plans are named");
        ports.verify();
    }
}
