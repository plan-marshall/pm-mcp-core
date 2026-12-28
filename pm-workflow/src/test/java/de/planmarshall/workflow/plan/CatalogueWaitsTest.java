/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateBehavior.AskForm;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.plan.StateWaits.StateWait;

/**
 * What the states of a plan wait for. The state ids are those of the state catalogue and the primitive ids those of the
 * building blocks, contracts both, so they stay literals.
 */
@DisplayName("The waits of the catalogue's states")
class CatalogueWaitsTest {

    private static final Path CATALOGUE = Path.of("../doc/specification/state-catalogue");
    private static final String SOME_STATE = "phase.some-state";
    private static final String COMPOSITE = "composite.some-primitive";

    private static final String UNIT = """
            ---
            name: waits-fixture
            description: A unit written for the tests of the state waits.
            type: workflow
            icon: workflow.default
            modification_date: 2026-12-26
            version: 0.1.0
            author: plan-marshall
            ---
            workflow waits.fixture version 1 format 1
            scope plan
            start setup.wait

            state setup.wait
                link next skip_wait ()
                    do setup.skip
                        done -> setup.left

            state setup.left terminal left indeterminate
            """;

    private static StateWait job(String stateId, String primitiveId) {
        return CatalogueWaits.of(stateId, new StateBehavior.JobStep(primitiveId, false, List.of()),
                _ -> Optional.empty());
    }

    private static StateWait composite(String stateId, @Nullable AwaitedEvent event) {
        return CatalogueWaits.of(stateId, new StateBehavior.JobStep(COMPOSITE, true, List.of()),
                _ -> Optional.ofNullable(event));
    }

    @Test
    @DisplayName("a state rests by its behaviour: for the operator, for a model, or not at all")
    void behaviourTellsTheWait() {
        var model = StateBehavior.ModelJob.builder().entityKind("task").roleName("implementer").askForm(AskForm.NONE)
                .consultRoles(List.of()).transitions(List.of()).build();

        assertAll("the wait by behaviour",
                () -> assertEquals(StateWait.forReason(WaitReason.OPERATOR_WAIT),
                        CatalogueWaits.of(SOME_STATE, new StateBehavior.InteractiveLinks(List.of()),
                                _ -> Optional.empty()), "a state with links waits for the operator"),
                () -> assertEquals(StateWait.forReason(WaitReason.OPERATOR_WAIT),
                        CatalogueWaits.of(SOME_STATE, new StateBehavior.QuestionWait("review", List.of()),
                                _ -> Optional.empty()), "a question waits for the operator"),
                () -> assertEquals(StateWait.forReason(WaitReason.MODEL_JOB),
                        CatalogueWaits.of(SOME_STATE, model, _ -> Optional.empty()), "a model state waits for a model"),
                () -> assertEquals(StateWait.NONE,
                        CatalogueWaits.of(SOME_STATE, new StateBehavior.AutoStep("git.commit", List.of()),
                                _ -> Optional.empty()), "an auto step is the runtime's own work"));
    }

    @Test
    @DisplayName("control: a plan in adjudicate.vote waits for model_job; the state id is the contract")
    void theVotesOfAQuorumWaitForAModel() {
        var votes = StateBehavior.ModelJob.builder().entityKind("decision").roleName("vote").askForm(AskForm.NONE)
                .consultRoles(List.of()).transitions(List.of()).build();

        var wait = CatalogueWaits.of("adjudicate.vote", votes, _ -> Optional.of(AwaitedEvent.TASK_SETTLED));

        assertAll("the wait of the votes",
                () -> assertEquals(StateWait.forReason(WaitReason.MODEL_JOB), wait,
                        "the votes of a quorum wait for models"),
                () -> assertFalse(WaitReason.MODEL_JOB.deliberate(), "a wait for models is not deliberate"));
    }

    @ParameterizedTest
    @CsvSource({"build.verify,BUILD", "git.push,GIT", "ci.await-checks,CI"})
    @DisplayName("a job waits by the group of its primitive")
    void primitiveGroupTellsTheWait(String primitiveId, WaitReason reason) {
        assertEquals(StateWait.forReason(reason), job(SOME_STATE, primitiveId), "the primitive's group is the reason");
    }

    static Stream<String> buildStatesOfTheCatalogue() {
        return CatalogueWaits.STATES.entrySet().stream().filter(state -> state.getValue() == WaitReason.BUILD)
                .map(Map.Entry::getKey).sorted();
    }

    @Test
    @DisplayName("the catalogue names the three composite build states; the ids are the contract")
    void theCatalogueNamesItsBuildStates() {
        assertEquals(List.of("execute.verify-sweep", "finalize.pre-push-quality-gate", "land.verify-sweep"),
                buildStatesOfTheCatalogue().toList(), "the build states of the catalogue");
    }

    @ParameterizedTest
    @MethodSource("buildStatesOfTheCatalogue")
    @DisplayName("a composite state of the catalogue that runs several builds says so")
    void theCompositeBuildStatesRunSeveralJobs(String stateId) {
        assertEquals(StateWait.ofSeveralJobs(WaitReason.BUILD), composite(stateId, AwaitedEvent.JOB_SETTLED),
                "the state runs several builds and has no writer");
    }

    @Test
    @DisplayName("a state that does not wait runs no jobs to wait for")
    void aStateThatDoesNotWaitRunsNoJobs() {
        assertThrows(IllegalArgumentException.class, () -> new StateWait(false, null, true),
                "a passing state with jobs is refused");
    }

    @Test
    @DisplayName("a job nothing names waits for an unknown reason, never for none")
    void anUnnamedJobIsUnknown() {
        assertAll("the unknown waits",
                () -> assertEquals(StateWait.UNKNOWN, job(SOME_STATE, "merge.acquire-lease"),
                        "a primitive of no known group is unknown"),
                () -> assertEquals(StateWait.UNKNOWN, composite(SOME_STATE, null),
                        "an unregistered composite job is unknown"));
    }

    @ParameterizedTest
    @EnumSource(AwaitedEvent.class)
    @DisplayName("a composite job waits by the event its primitive awaits")
    void awaitedEventTellsTheWait(AwaitedEvent event) {
        var expected = switch (event) {
            case NONE -> StateWait.NONE;
            case TIME -> StateWait.forReason(WaitReason.SERVER_RETRY);
            case OPERATOR_WAIVER, OPERATOR_ACT, QUESTION_ANSWER -> StateWait.forReason(WaitReason.OPERATOR_WAIT);
            case TASK_SETTLED, MODEL_SUBMIT -> StateWait.forReason(WaitReason.MODEL_JOB);
            case JOB_SETTLED -> StateWait.ofSeveralJobs(null);
            case EXTERNAL_STATE -> StateWait.UNKNOWN;
        };

        assertEquals(expected, composite(SOME_STATE, event), "the awaited event tells the reason");
    }

    @Test
    @DisplayName("a state the catalogue names keeps its reason whatever runs in it")
    void theNamedStateWins() {
        assertAll("the named states",
                () -> assertEquals(StateWait.forReason(WaitReason.PREREQUISITE),
                        composite("replan.await-prerequisite", AwaitedEvent.TIME),
                        "a prerequisite wait is no server retry"),
                () -> assertEquals(StateWait.forReason(WaitReason.MERGE_MUTEX),
                        job("finalize.merge-lease", "merge.acquire-lease"), "the merge lease waits for other work"));
    }

    @Test
    @DisplayName("every named state is a state of the state catalogue")
    void everyNamedStateIsInTheCatalogue() {
        var states = new TreeSet<String>();
        var heading = Pattern.compile("`([a-z][a-z0-9-]*\\.[a-z][a-z0-9-]*)`");
        try (var files = Files.list(CATALOGUE)) {
            for (var file : files.filter(path -> path.toString().endsWith(".adoc")).toList()) {
                heading.matcher(Files.readString(file)).results().forEach(match -> states.add(match.group(1)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        var missing = new TreeSet<>(CatalogueWaits.STATES.keySet());
        missing.removeAll(states);

        assertAll("the named states",
                () -> assertFalse(states.isEmpty(), "the catalogue names its states"),
                () -> assertEquals(new TreeSet<String>(), missing, "no named state is unknown to the catalogue"));
    }

    @Test
    @DisplayName("the lookup reads each composed unit once and does not know the state of an unread one")
    void lookupReadsTheUnitOfTheLine() {
        var definition = PlanFixtures.parse("waits-fixture.pmwf", UNIT, UnitOrigin.DEFAULT);
        InstanceUnits units = createMock(InstanceUnits.class);
        expect(units.planUnit(1)).andReturn(Optional.of(definition)).once();
        expect(units.planUnit(2)).andReturn(Optional.empty()).once();
        expect(units.composedUnit(1, "phase-plan")).andReturn(Optional.of(definition)).once();
        expect(units.composedUnit(1, "ask.fixture")).andReturn(Optional.empty()).once();
        expect(units.subUnit(1, "ask.fixture")).andReturn(Optional.of(definition)).once();
        replay(units);
        var waits = StateWaits.over(units, _ -> Optional.empty());
        var operator = StateWait.forReason(WaitReason.OPERATOR_WAIT);

        assertAll("the lookup",
                () -> assertEquals(operator, waits.of(entered(1, "setup.wait")), "the plan unit holds the state"),
                () -> assertEquals(StateWait.NONE, waits.of(entered(1, "setup.left")), "a terminal state waits for none"),
                () -> assertEquals(operator, waits.of(entered(1, "setup.wait", "phase-plan")),
                        "a phase is read from its composed file"),
                () -> assertEquals(operator, waits.of(entered(1, "setup.wait", "phase-plan", "ask.fixture")),
                        "a sub-unit is read by its digest"),
                () -> assertEquals(StateWait.UNKNOWN, waits.of(entered(1, "setup.gone")),
                        "a state the unit lacks is unknown"),
                () -> assertEquals(StateWait.UNKNOWN, waits.of(entered(2, "setup.wait")),
                        "a state of an unread unit is unknown"));
        verify(units);
    }

    private static PlanHistoryLine entered(int version, String node, String... callPath) {
        return new PlanHistoryLine(PlanHistoryLine.FORMAT_VERSION, 1, PlanHistoryLine.Event.ENTERED, node,
                List.of(callPath), null, null, null, null, version, Instant.parse("2026-12-01T08:00:00Z"));
    }
}
