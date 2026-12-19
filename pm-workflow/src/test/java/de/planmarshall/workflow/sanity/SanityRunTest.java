/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.sanity;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;
import de.planmarshall.workflow.sanity.SanityRun.AddedLine;
import de.planmarshall.workflow.sanity.SanityRun.Answer;
import de.planmarshall.workflow.sanity.SanityRun.FileAdditions;
import de.planmarshall.workflow.sanity.SanityRun.GitInput;
import de.planmarshall.workflow.sanity.SanityRun.Input;
import de.planmarshall.workflow.sanity.SanityRun.ItemDecisions;
import de.planmarshall.workflow.sanity.SanityRun.LedgerInput;

/**
 * The sanity-check run engine (Phase Workflows § Sanity Check, Steps; State Catalogue § Sanity Check): item keys are
 * stable across a line shift, a decided item is filtered while a fix-answered item stays, an unreadable input ends the
 * run indeterminate within the server-rule retry budget, and the extension-point registry registers a contributed step
 * while refusing a duplicate or unknown step id.
 */
@EnableGeneratorController
@DisplayName("The sanity-check run engine")
class SanityRunTest {

    private static Input input(GitInput git) {
        return Input.minimal(git, new LedgerInput(List.of(), null));
    }

    private static SanityItem markerItem(String identity, String evidence) {
        return SanityItem.of("markers", identity, MarkersStep.KIND, evidence, true);
    }

    private static SanityStep stepReturning(Input expectedInput, SanityItem item) {
        SanityStep step = createMock(SanityStep.class);
        expect(step.id()).andReturn(item.step()).anyTimes();
        expect(step.run(expectedInput)).andReturn(SanityStepResult.items(item.step(), List.of(item)));
        replay(step);
        return step;
    }

    private static Input withDecision(Input input, String key, Answer answer) {
        ItemDecisions decisions = createMock(ItemDecisions.class);
        expect(decisions.answer(key)).andReturn(Optional.of(answer));
        replay(decisions);
        return input.toBuilder().decisions(decisions).build();
    }

    @Test
    @DisplayName("an item key is stable across a line shift")
    void itemKeyIsStableAcrossLineShift() {
        var first = runMarkers("src/Main.java", new AddedLine(5, "// TODO fix this"));
        var shifted = runMarkers("src/Main.java", new AddedLine(40, "// TODO fix this"));

        assertAll("The item key ignores the line number",
                () -> assertEquals(1, first.items().size(), "the first run finds one item"),
                () -> assertEquals(1, shifted.items().size(), "the shifted run finds one item"),
                () -> assertEquals(first.items().getFirst().key(), shifted.items().getFirst().key(),
                        "the item key is equal across line shifts"),
                () -> assertEquals("markers:marker:" + SanityRun.digest("src/Main.java") + ":TODO:"
                        + SanityRun.digest("// TODO fix this"),
                        first.items().getFirst().key(), "the item key carries no line number"),
                () -> assertEquals("src/Main.java:5 TODO", first.items().getFirst().evidence(),
                        "the evidence names the line"));
    }

    private static SanityStepResult runMarkers(String path, AddedLine line) {
        var input = input(new GitInput(List.of(new FileAdditions(path, List.of(line))), List.of(), null));
        return SanityRun.run(List.of(new MarkersStep()), input).stepResults().getFirst();
    }

    @Test
    @DisplayName("a decided item is filtered from the run")
    void decidedItemIsFiltered() {
        var item = markerItem("marker:src/Main.java:TODO:abc", "src/Main.java:1 TODO");
        var input = withDecision(input(new GitInput(List.of(), List.of(), null)), item.key(), Answer.ACCEPT);

        var result = SanityRun.run(List.of(stepReturning(input, item)), input);

        assertAll("The accepted item is filtered out",
                () -> assertEquals(SanityRun.State.CLEAN, result.state(), "a decided item is filtered from the run"),
                () -> assertTrue(result.question().isEmpty(), "the question carries no decided item"),
                () -> assertTrue(result.stepResults().getFirst().items().isEmpty(),
                        "the step result carries no decided item"));
    }

    @Test
    @DisplayName("an accept_kind decision filters the item")
    void acceptKindDecisionIsFiltered() {
        var item = markerItem("marker:src/Main.java:TODO:abc", "src/Main.java:1 TODO");
        var input = withDecision(input(new GitInput(List.of(), List.of(), null)), item.key(), Answer.ACCEPT_KIND);

        var result = SanityRun.run(List.of(stepReturning(input, item)), input);

        assertAll("The accept_kind decision filters the item",
                () -> assertEquals(SanityRun.State.CLEAN, result.state(), "the run is clean after accept_kind"),
                () -> assertTrue(result.question().isEmpty(), "the question carries no accepted-kind item"));
    }

    @Test
    @DisplayName("a fix-answered item stays in the step result and never enters the question")
    void fixAnsweredItemStays() {
        var item = markerItem("marker:src/Main.java:TODO:abc", "src/Main.java:1 TODO");
        var input = withDecision(input(new GitInput(List.of(), List.of(), null)), item.key(), Answer.FIX);

        var result = SanityRun.run(List.of(stepReturning(input, item)), input);

        assertAll("The fix-answered item stays out of the question",
                () -> assertEquals(SanityRun.State.FIX_OPEN, result.state(),
                        "a fix-answered item reports the fix-outstanding state"),
                () -> assertTrue(result.question().isEmpty(), "the question carries no fix-answered item"),
                () -> assertEquals(List.of(item), result.stepResults().getFirst().items(),
                        "the fix-answered item stays in the step result"));
    }

    @Test
    @DisplayName("the question carries only the undecided item beside a fix-answered one")
    void questionCarriesOnlyUndecidedItems() {
        var undecided = markerItem("marker:src/Main.java:FIXME:abc", "src/Main.java:1 FIXME");
        var fixed = markerItem("marker:src/Main.java:TODO:def", "src/Main.java:2 TODO");
        var baseInput = input(new GitInput(List.of(), List.of(), null));
        ItemDecisions decisions = createMock(ItemDecisions.class);
        expect(decisions.answer(fixed.key())).andReturn(Optional.of(Answer.FIX));
        expect(decisions.answer(undecided.key())).andReturn(Optional.empty());
        replay(decisions);
        var input = baseInput.toBuilder().decisions(decisions).build();
        SanityStep step = createMock(SanityStep.class);
        expect(step.id()).andReturn("markers").anyTimes();
        expect(step.run(input)).andReturn(SanityStepResult.items("markers", List.of(undecided, fixed)));
        replay(step);

        var result = SanityRun.run(List.of(step), input);

        assertAll("Only the undecided item enters the question",
                () -> assertEquals(SanityRun.State.ITEMS, result.state(), "an undecided item leaves the run items"),
                () -> assertEquals(1, result.question().size(), "one question group is built"),
                () -> assertEquals(List.of(undecided), result.question().getFirst().items(),
                        "the fix-answered item is absent from the question"),
                () -> assertEquals(2, result.stepResults().getFirst().items().size(),
                        "both items stay in the step result"));
        verify(decisions);
        verify(step);
    }

    @Test
    @DisplayName("an unreadable input ends the run indeterminate")
    void unreadableInputEndsIndeterminate() {
        var input = input(GitInput.unreadable("the git read failed"));

        var result = SanityRun.run(List.of(new MarkersStep()), input);

        assertAll("The unreadable input ends the run indeterminate",
                () -> assertEquals(SanityRun.State.INDETERMINATE, result.state(),
                        "an unreadable input ends indeterminate"),
                () -> assertEquals("the git read failed", result.cause(), "the indeterminate run names the cause"),
                () -> assertEquals(SanityRun.SERVER_RULE_RETRY_BUDGET, result.retriesUsed(),
                        "the indeterminate step spends two retries"),
                () -> assertTrue(result.question().isEmpty(), "an indeterminate run asks no question"));
    }

    @Test
    @DisplayName("an indeterminate step is re-run within the server-rule retry budget")
    void retriesWithinBudgetThenClean() {
        var input = input(new GitInput(List.of(), List.of(), null));
        SanityStep step = createMock(SanityStep.class);
        expect(step.id()).andReturn("ext-step").anyTimes();
        expect(step.run(input)).andReturn(SanityStepResult.indeterminate("ext-step", "unreadable")).once();
        expect(step.run(input)).andReturn(SanityStepResult.clean("ext-step")).once();
        replay(step);

        var result = SanityRun.run(List.of(step), input);

        assertAll("The step settles within the retry budget",
                () -> assertEquals(SanityRun.State.CLEAN, result.state(),
                        "a step that settles within the budget is clean"),
                () -> assertEquals(1, result.retriesUsed(), "the indeterminate step spends one retry"));
        verify(step);
    }

    @Test
    @DisplayName("the retry budget is spent after two retries and the run stays indeterminate")
    void retryBudgetIsSpent() {
        var input = input(new GitInput(List.of(), List.of(), null));
        SanityStep step = createMock(SanityStep.class);
        expect(step.id()).andReturn("ext-step").anyTimes();
        expect(step.run(input)).andReturn(SanityStepResult.indeterminate("ext-step", "still unreadable"))
                .times(1 + SanityRun.SERVER_RULE_RETRY_BUDGET);
        replay(step);

        var result = SanityRun.run(List.of(step), input);

        assertAll("The budget stops the re-runs",
                () -> assertEquals(SanityRun.State.INDETERMINATE, result.state(),
                        "the run stays indeterminate after the budget"),
                () -> assertEquals(SanityRun.SERVER_RULE_RETRY_BUDGET, result.retriesUsed(),
                        "the run spends exactly the server-rule retry budget"));
        verify(step);
    }

    @Test
    @DisplayName("the question groups the undecided items by step in step order")
    void questionGroupsByStep() {
        var input = input(new GitInput(List.of(new FileAdditions("a.java",
                List.of(new AddedLine(1, "// FIXME x")))), List.of(), null));
        var other = SanityItem.of("ext-other", "other", MarkersStep.KIND, "b:2 TODO", true);
        var otherInput = input.toBuilder().build();
        var otherStep = stepReturning(otherInput, other);
        var markerStep = new MarkersStep();

        var result = SanityRun.run(List.of(markerStep, otherStep), input);

        assertAll("The question groups every undecided item by step",
                () -> assertEquals(SanityRun.State.ITEMS, result.state(), "the run carries undecided items"),
                () -> assertEquals(2, result.question().size(), "the question holds one group per step"),
                () -> assertEquals("markers", result.question().get(0).step(),
                        "the question groups items by step order"),
                () -> assertEquals("ext-other", result.question().get(1).step(),
                        "the second group carries the second step"),
                () -> assertEquals("markers:marker:" + SanityRun.digest("a.java") + ":FIXME:"
                        + SanityRun.digest("// FIXME x"),
                        result.question().get(0).items().getFirst().key(),
                        "the question item carries its stable key"),
                () -> assertEquals("a.java:1 FIXME", result.question().get(0).items().getFirst().evidence(),
                        "the item evidence travels with the question"));
    }

    @Test
    @DisplayName("a contributed step is registered and a duplicate or unknown id is refused")
    void registryRegistersContributedStepAndRefusesDuplicates() {
        var builtIn = stepWithId("markers");
        var secondBuiltIn = stepWithId("added-lines");
        var contributed = stepWithId("ext-team-check");
        var registry = new SanityStepRegistry(List.of(builtIn, secondBuiltIn, contributed));

        assertAll("The contributed step is registered",
                () -> assertEquals(List.of("markers", "added-lines", "ext-team-check"),
                        registry.steps().stream().map(SanityStep::id).toList(),
                        "the contributed step is registered by id"),
                () -> assertTrue(registry.step("ext-team-check").isPresent(),
                        "the contributed step resolves by its id"),
                () -> assertEquals(List.of(contributed), registry.ordered(List.of("ext-team-check")),
                        "the unit order resolves the contributed step"));
        var duplicateSteps = List.of(stepWithId("markers"), stepWithId("markers"));
        var invalidIdSteps = List.of(stepWithId("Not A Step Id"));
        var unregisteredStepIds = List.of("no-such-step");
        assertAll("Registration refuses bad ids",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SanityStepRegistry(duplicateSteps),
                        "a duplicate step id is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new SanityStepRegistry(invalidIdSteps),
                        "an unknown step id is refused at registration"),
                () -> assertThrows(IllegalArgumentException.class, () -> registry.ordered(unregisteredStepIds),
                        "an unregistered step id is refused"));
    }

    @Test
    @DisplayName("an accept_kind decision does not filter an item whose step supports no accept_kind")
    void acceptKindNotHonouredWhenNotSupported() {
        var identity = "marker:" + WorkflowGenerators.identifiers(4, 12).next();
        var item = SanityItem.of("markers", identity, MarkersStep.KIND, "src/Main.java:1 TODO", false);
        var input = withDecision(input(new GitInput(List.of(), List.of(), null)), item.key(), Answer.ACCEPT_KIND);

        var result = SanityRun.run(List.of(stepReturning(input, item)), input);

        assertAll("An unsupported accept_kind does not filter the item",
                () -> assertEquals(SanityRun.State.ITEMS, result.state(),
                        "the item stays undecided when accept_kind is unsupported"),
                () -> assertEquals(1, result.question().size(), "the item is asked in the question"));
    }

    @Test
    @DisplayName("a step result with a key outside its step prefix is refused")
    void keyOutsideStepPrefixIsRefused() {
        var input = input(new GitInput(List.of(), List.of(), null));
        var foreign = SanityItem.builder().step("markers")
                .key(WorkflowGenerators.identifiers(4, 12).next())
                .kind(MarkersStep.KIND).evidence("src/Main.java:1 TODO").acceptKind(true).build();
        var step = stepReturning(input, foreign);
        var steps = List.of(step);

        var thrown = assertThrows(IllegalArgumentException.class,
                () -> SanityRun.run(steps, input), "a key without the step prefix is refused");

        assertTrue(thrown.getMessage().contains("prefixed"),
                "the refusal names the missing step prefix");
    }

    @Test
    @DisplayName("two steps returning one key are refused as not unique across steps")
    void duplicateKeyAcrossStepsIsRefused() {
        var input = input(new GitInput(List.of(), List.of(), null));
        var identity = "marker:" + WorkflowGenerators.identifiers(4, 12).next();
        var first = SanityItem.of("ext-a", identity, MarkersStep.KIND, "a:1 TODO", true);
        var second = SanityItem.of("ext-a", identity, MarkersStep.KIND, "b:1 TODO", true);
        SanityStep a = createMock(SanityStep.class);
        expect(a.id()).andReturn("ext-a").anyTimes();
        expect(a.run(input)).andReturn(SanityStepResult.items("ext-a", List.of(first, second)));
        replay(a);
        var steps = List.of(a);

        var thrown = assertThrows(IllegalArgumentException.class,
                () -> SanityRun.run(steps, input), "a repeated key is refused");

        assertTrue(thrown.getMessage().contains("unique"),
                "the refusal names the uniqueness rule");
    }

    private static SanityStep stepWithId(String id) {
        SanityStep step = createMock(SanityStep.class);
        expect(step.id()).andReturn(id).anyTimes();
        replay(step);
        return step;
    }

    @Test
    @DisplayName("the default registry holds the four shipped steps in unit order")
    void defaultRegistryHoldsShippedSteps() {
        var registry = SanityStepRegistry.defaults();
        var ids = registry.steps().stream().map(SanityStep::id).toList();

        assertAll("The default registry holds the shipped steps",
                () -> assertEquals(4, ids.size(), "the defaults hold four shipped steps"),
                () -> assertEquals(ids.stream().distinct().toList(), ids, "the default steps carry distinct ids"),
                () -> ids.forEach(id -> assertEquals(id, registry.step(id).orElseThrow().id(),
                        "each default step resolves by its id")),
                () -> assertEquals(ids, registry.ordered(ids).stream().map(SanityStep::id).toList(),
                        "the unit order resolves the defaults in order"),
                () -> assertEquals("ext-point-sanity-check-step", SanityStepRegistry.EXTENSION_POINT,
                        "the registry names the extension point"));
    }
}
