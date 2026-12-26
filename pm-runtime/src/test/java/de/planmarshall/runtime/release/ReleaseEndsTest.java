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
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.easymock.IMocksControl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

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
import de.planmarshall.core.store.ReleaseRecord.Ending;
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

    private static final String FAILURE = "the status cannot be read";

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
                CoreGenerators.punctuatedTexts(3, 40).next(), Channel.WEB, "dev-0123456789ab", List.of());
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
    @DisplayName("lists the plans and epics that live, and no job")
    void listsPlansAndEpics() {
        expect(liveWork.of(projectId)).andReturn(List.of(epic, new Item(Kind.JOB, "b-0123456789abcdef"), plan));
        ports.replay();

        assertEquals(List.of(new Ending(ReleaseRecord.Kind.EPIC, epic.id()),
                new Ending(ReleaseRecord.Kind.PLAN, plan.id())), ends.live(projectId), "a job is no scope to end");
        ports.verify();
    }

    @Test
    @DisplayName("ends a plan and an epic released with the operator's act, and touches nothing else")
    void endsAPlanAndAnEpic() {
        expect(plans.endPlan(endOf(plan))).andReturn(ScopeEnd.Result.ended());
        expect(epics.release(releaseOf(epic))).andReturn(ScopeEnd.Result.ended());
        ports.replay();

        assertAll("the ends",
                () -> assertEquals(Optional.empty(), ends.endPlan(plan.id(), release), "the plan is not left"),
                () -> assertEquals(Optional.empty(), ends.endEpic(epic.id(), release), "the epic is not left"));
        ports.verify();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Cause.class, names = {"ALREADY_ENDED", "UNKNOWN_SCOPE"})
    @DisplayName("a plan and an epic that ended meanwhile need no end")
    void endedMeanwhile(Cause cause) {
        expect(plans.endPlan(endOf(plan))).andReturn(ScopeEnd.Result.refused(cause));
        expect(epics.release(releaseOf(epic))).andReturn(ScopeEnd.Result.refused(cause));
        ports.replay();

        assertAll("the ends",
                () -> assertEquals(Optional.empty(), ends.endPlan(plan.id(), release), "the plan is not left"),
                () -> assertEquals(Optional.empty(), ends.endEpic(epic.id(), release), "the epic is not left"));
        ports.verify();
    }

    private static Stream<RuntimeException> failures() {
        return Stream.of(new UncheckedIOException(FAILURE, new IOException("damaged")),
                new IllegalStateException(FAILURE));
    }

    @ParameterizedTest
    @MethodSource("failures")
    @DisplayName("names a plan or an epic that did not end, with the refusal or the failure")
    void namesWhatIsLeft(RuntimeException failure) {
        expect(plans.endPlan(endOf(plan))).andReturn(ScopeEnd.Result.refused(Cause.NOT_OFFERED));
        expect(epics.release(releaseOf(epic))).andThrow(failure);
        ports.replay();

        assertAll("what is left",
                () -> assertEquals(Optional.of(new NotEnded("plan", plan.id(), "not_offered")),
                        ends.endPlan(plan.id(), release), "the plan is named with the refusal"),
                () -> assertEquals(Optional.of(new NotEnded("epic", epic.id(), FAILURE)),
                        ends.endEpic(epic.id(), release), "the epic is named with the failure"));
        ports.verify();
    }
}
