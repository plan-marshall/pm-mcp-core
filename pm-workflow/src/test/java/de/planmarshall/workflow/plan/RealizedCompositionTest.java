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

import static de.planmarshall.workflow.plan.PlanFixtures.composer;
import static de.planmarshall.workflow.plan.PlanFixtures.request;
import static de.planmarshall.workflow.plan.PlanFixtures.start;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.spi.WorktreeGitRead.DiffEntry;
import de.planmarshall.core.spi.WorktreeGitRead.Result;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.finalize.FootprintResolver;
import de.planmarshall.workflow.plan.PlanInstanceHeader.Lane;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The realized composition in the transaction that enters {@code execute.verify-sweep}
 * ({@link PlanInstanceComposer#composeRealized}): the version of the event {@code realized} over the footprint the real
 * {@link FootprintResolver} answers from a double of its git port, the footprint that is not measured, and the
 * recomposition after a loop-back.
 */
@EnableGeneratorController
@DisplayName("Realized composition entering the sweep")
class RealizedCompositionTest {

    private static final InstancePosition AT_START = InstancePosition.at("finalize.push-barrier");
    private static final String SIMPLIFY = "default:finalize-step-simplify";
    private static final String HEAD = WorkflowGenerators.commitShas().next();
    private static final String BASE_REF = WorkflowGenerators.commitShas().next();
    private static final Instant AT = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());

    private static PlanFacts facts() {
        return PlanFacts.builder().lane(Lane.DEEP).configuration("integrations.sonar", "sonarcloud")
                .configuration("derived.push_remote", "origin").build();
    }

    private static FootprintResolver.Resolution resolved(String... paths) {
        WorktreeGitRead git = createMock(WorktreeGitRead.class);
        expect(git.mergeBase("main")).andReturn(Result.of(BASE_REF));
        expect(git.commitsBehind("main")).andReturn(Result.of(0));
        expect(git.diffNameStatus(BASE_REF))
                .andReturn(Result.of(List.of(paths).stream().map(path -> new DiffEntry('A', path, null)).toList()));
        expect(git.statusPorcelain()).andReturn(Result.of(""));
        expect(git.diffNumstat(BASE_REF)).andReturn(Result.of(""));
        replay(git);
        return FootprintResolver.resolve(git, null, "main", HEAD, AT);
    }

    private static FootprintResolver.Resolution unmeasured() {
        WorktreeGitRead git = createMock(WorktreeGitRead.class);
        expect(git.mergeBase("main")).andReturn(Result.failed("git missing"));
        replay(git);
        return FootprintResolver.resolve(git, null, "main", HEAD, AT);
    }

    private static PlanInstance instance(CompositionResult result) {
        return assertInstanceOf(CompositionResult.Composed.class, result, "the composition yields an instance")
                .instance();
    }

    private static PlanInstance startVersion() {
        return instance(composer().compose(start(facts())));
    }

    private static List<PrunedElement> noCodeDelta(PlanInstance instance) {
        return instance.header().pruned().stream().filter(prune -> prune.reason() == PruneReason.NO_CODE_DELTA)
                .toList();
    }

    private static String documentation() {
        return "doc/" + WorkflowGenerators.identifiers(1, 12).next() + ".adoc";
    }

    private static String code() {
        return "src/main/java/" + WorkflowGenerators.identifiers(1, 12).next() + ".java";
    }

    @Test
    @DisplayName("composes the realized version over the resolver's footprint, not the one of the request")
    void composesOverTheResolvedFootprint() {
        var footprint = resolved(documentation());
        var requested = PlanFacts.builder().lane(Lane.DEEP).configuration("integrations.sonar", "sonarcloud")
                .configuration("derived.push_remote", "origin").realizedFootprint(List.of(code())).build();

        var realized = instance(composer().composeRealized(
                request(CompositionEvent.REALIZED, requested, startVersion(), List.of(), AT_START), footprint));

        assertAll("The realized version",
                () -> assertTrue(footprint.measured(), "the resolver measured the footprint"),
                () -> assertEquals(CompositionEvent.REALIZED, realized.header().event(),
                        "the header records the realized event"),
                () -> assertEquals(facts().withRealizedFootprint(footprint.realizedFiles())
                                .realizedFootprintDigest().orElseThrow(),
                        realized.header().inputs().realizedFootprintDigest(),
                        "the digest is over the resolver's footprint"),
                () -> assertFalse(noCodeDelta(realized).isEmpty(),
                        "a documentation-only footprint prunes by code delta"),
                () -> assertFalse(realized.header().steps().phase6().contains(SIMPLIFY),
                        "simplify leaves the Phase 6 steps"));
    }

    @Test
    @DisplayName("supplies a footprint that is not measured as absent, so nothing is pruned")
    void unmeasuredFootprintIsAbsent() {
        var requested = PlanFacts.builder().lane(Lane.DEEP).configuration("integrations.sonar", "sonarcloud")
                .configuration("derived.push_remote", "origin").realizedFootprint(List.of(documentation())).build();

        var realized = instance(composer().composeRealized(
                request(CompositionEvent.REALIZED, requested, startVersion(), List.of(), AT_START), unmeasured()));

        assertAll("The unmeasured footprint",
                () -> assertEquals(List.of(), noCodeDelta(realized), "an absent footprint prunes nothing"),
                () -> assertTrue(realized.header().steps().phase6().contains(SIMPLIFY),
                        "simplify stays among the Phase 6 steps"),
                () -> assertNull(realized.header().inputs().realizedFootprintDigest(),
                        "no footprint digest is recorded"));
    }

    @Test
    @DisplayName("composes again after a loop-back added a task: the new version follows the footprint then")
    void recomposesAfterALoopBack() {
        var documentation = documentation();
        var first = instance(composer().composeRealized(
                request(CompositionEvent.REALIZED, facts(), startVersion(), List.of(), AT_START),
                resolved(documentation)));
        var afterLoopBack = resolved(documentation, code());

        var second = instance(composer().composeRealized(
                request(CompositionEvent.REALIZED, facts(), first, List.of(), AT_START), afterLoopBack));

        assertAll("The recomposition",
                () -> assertEquals(first.header().version() + 1, second.header().version(),
                        "the recomposition is the next version"),
                () -> assertNotEquals(first.header().inputs().realizedFootprintDigest(),
                        second.header().inputs().realizedFootprintDigest(),
                        "the digest follows the new footprint"),
                () -> assertEquals(List.of(), noCodeDelta(second), "the added code file ends the prune"),
                () -> assertTrue(second.header().steps().phase6().contains(SIMPLIFY),
                        "simplify is back among the Phase 6 steps"));
    }

    @Test
    @DisplayName("refuses another event than realized")
    void refusesAnotherEvent() {
        var composer = composer();
        var request = request(CompositionEvent.REPLAN, facts(), startVersion(), List.of(), AT_START);
        var footprint = resolved(documentation());

        assertThrows(IllegalArgumentException.class, () -> composer.composeRealized(request, footprint),
                "only the event realized is composed here");
    }
}
