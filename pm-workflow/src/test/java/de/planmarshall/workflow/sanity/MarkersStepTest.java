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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.SanityTeamFiles;
import de.planmarshall.workflow.sanity.SanityRun.AddedLine;
import de.planmarshall.workflow.sanity.SanityRun.FileAdditions;
import de.planmarshall.workflow.sanity.SanityRun.GitInput;
import de.planmarshall.workflow.sanity.SanityRun.Input;
import de.planmarshall.workflow.sanity.SanityRun.LedgerInput;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The {@code markers} step (Phase Workflows § Sanity Check, Steps, {@code markers}): every marker literal of the
 * specification is found on an added line, an accepted marker kind is no item, and the call and skip markers refuse the
 * negative controls {@code exit(}, {@code benefit(} and overlapping dotted skip calls.
 */
@EnableGeneratorController
@DisplayName("The markers sanity-check step")
class MarkersStepTest {

    private static Input input(String path, String line, SanityTeamFiles.Markers markers) {
        return Input.builder().git(new GitInput(List.of(new FileAdditions(path,
                List.of(new AddedLine(1, line)))), List.of(), null))
                .baseline(SanityTeamFiles.Dependencies.empty()).markers(markers).ledger(new LedgerInput(List.of(), null))
                .redactionValues(List.of()).build();
    }

    private static List<String> expectedMarkers() {
        // The literal list of Phase Workflows § Sanity Check, Steps (`markers`), with the 2026-12-16 and
        // 2026-12-29 additions.
        return List.of("TODO", "FIXME", "@SuppressWarnings", "NOSONAR", "noinspection", "noqa", "type: ignore",
                "pylint: disable", "eslint-disable", "@ts-ignore", "@ts-expect-error", "nosemgrep", "nosem",
                "Stryker disable", "@DoNotMutate", "@CoverageIgnore", "pragma: no mutate", "@Disabled", "@Ignore",
                "pytest.mark.skip", "pytest.mark.xfail", "pytest.skip(", "unittest.skip", "it.skip", "test.skip",
                "describe.skip", "xit(", "xdescribe(", "it.only", "test.only", "describe.only", "fit(", "fdescribe(");
    }

    static Stream<Arguments> markers() {
        return MarkersStep.MARKERS.stream().map(Arguments::of);
    }

    @Test
    @DisplayName("a redaction value in a marker file path never appears in the item")
    void markerPathValueIsRedacted() {
        var secret = "marker-path-secret-77";
        var input = Input.builder().git(new GitInput(List.of(new FileAdditions("dir/" + secret + "/a.java",
                List.of(new AddedLine(1, "// TODO fix")))), List.of(), null))
                .baseline(SanityTeamFiles.Dependencies.empty()).markers(SanityTeamFiles.Markers.empty())
                .ledger(new LedgerInput(List.of(), null)).redactionValues(List.of(secret)).build();

        var result = new MarkersStep().run(input);

        assertAll("The marker path value is redacted",
                () -> assertEquals(SanityStepResult.State.ITEMS, result.state(),
                        "the marker occurrence is an item"),
                () -> assertTrue(result.items().stream().noneMatch(item -> item.key().contains(secret)),
                        "the marker key never carries the value"),
                () -> assertTrue(result.items().stream().noneMatch(item -> item.evidence().contains(secret)),
                        "the marker evidence never carries the value"),
                () -> assertTrue(result.items().stream().anyMatch(item -> item.evidence().contains("[redacted]")),
                        "the marker evidence names the redacted path"));
    }

    @Test
    @DisplayName("two identical affected lines in one file give two distinct items")
    void duplicateAffectedLinesGiveDistinctItems() {
        var input = Input.builder().git(new GitInput(List.of(new FileAdditions("a.java",
                List.of(new AddedLine(1, "// TODO one"), new AddedLine(2, "// TODO one")))), List.of(), null))
                .baseline(SanityTeamFiles.Dependencies.empty()).markers(SanityTeamFiles.Markers.empty())
                .ledger(new LedgerInput(List.of(), null)).redactionValues(List.of()).build();

        var result = new MarkersStep().run(input);

        assertAll("The duplicate lines give distinct items",
                () -> assertEquals(SanityStepResult.State.ITEMS, result.state(),
                        "the duplicate marker lines give items"),
                () -> assertEquals(2, result.items().size(), "one item per occurrence"),
                () -> assertEquals(2, result.items().stream().map(SanityItem::key).distinct().count(),
                        "the duplicate lines carry distinct keys"));
    }

    @Test
    @DisplayName("the step's marker list is the specification's literal list")
    void markerListMatchesSpecification() {
        assertEquals(MarkersStep.MARKERS, expectedMarkers(), "the marker list matches the specification");
    }

    @ParameterizedTest
    @MethodSource("markers")
    @DisplayName("each marker literal of the specification is found on an added line")
    void eachMarkerIsFound(String marker) {
        var path = Generators.letterStrings(4, 12).next() + ".java";
        var result = new MarkersStep().run(input(path, "// " + marker + " rest", SanityTeamFiles.Markers.empty()));

        assertAll("The marker occurrence is an item",
                () -> assertEquals(SanityStepResult.State.ITEMS, result.state(),
                        "the marker occurrence is found"),
                () -> assertTrue(result.items().stream().anyMatch(item -> item.key().contains(marker)),
                        "the matching marker item is present"),
                () -> assertEquals(1, result.items().stream().filter(item -> item.key().contains(marker)).count(),
                        "each added line gives one item per marker"),
                () -> assertEquals(MarkersStep.KIND, result.items().getFirst().kind(), "the item kind is marker"),
                () -> assertTrue(result.items().getFirst().acceptKind(), "a marker item supports accept_kind"),
                () -> assertTrue(result.items().getFirst().evidence().contains(marker),
                        "the evidence names the marker"));
    }

    @Test
    @DisplayName("an accepted marker kind is no item")
    void acceptedMarkerKindIsNoItem() {
        var input = input("src/Main.java", "// @Disabled for now", new SanityTeamFiles.Markers(Set.of("@Disabled")));

        var result = new MarkersStep().run(input);

        assertAll("The accepted marker passes",
                () -> assertEquals(SanityStepResult.State.CLEAN, result.state(), "an accepted kind passes"),
                () -> assertTrue(result.items().isEmpty(), "the accepted marker gives no item"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"nosemgrep", "nosem", "Stryker disable", "@DoNotMutate", "@CoverageIgnore",
            "pragma: no mutate"})
    @DisplayName("an accepted new marker kind is no item")
    void acceptedNewMarkerKindIsNoItem(String marker) {
        var input = input("src/Main.java", "// " + marker + " rest", new SanityTeamFiles.Markers(Set.of(marker)));

        var result = new MarkersStep().run(input);

        assertAll("The accepted new marker passes",
                () -> assertEquals(SanityStepResult.State.CLEAN, result.state(), "an accepted new kind passes"),
                () -> assertTrue(result.items().isEmpty(), "the accepted new marker gives no item"));
    }

    @Test
    @DisplayName("a line with nosemgrep gives one item of nosemgrep and never a nosem item")
    void nosemgrepIsOneItemAndNotTwo() {
        var result = new MarkersStep().run(input("src/Main.java", "// nosemgrep rest", SanityTeamFiles.Markers.empty()));

        assertAll("Nosemgrep is one item and not two",
                () -> assertEquals(SanityStepResult.State.ITEMS, result.state(), "nosemgrep is one marker item"),
                () -> assertEquals(1, result.items().size(), "exactly one item for nosemgrep"),
                () -> assertTrue(result.items().getFirst().evidence().endsWith(" nosemgrep"),
                        "the item names nosemgrep on the line"));
    }

    @Test
    @DisplayName("a nosem word on a line is an item of its own")
    void nosemWordIsAnItem() {
        var result = new MarkersStep().run(input("src/Main.java", "int x = 1; // nosem", SanityTeamFiles.Markers.empty()));

        assertAll("A nosem word is an item",
                () -> assertEquals(SanityStepResult.State.ITEMS, result.state(), "a nosem word is an item"),
                () -> assertEquals(1, result.items().size(), "exactly one item for nosem"),
                () -> assertTrue(result.items().getFirst().evidence().endsWith(" nosem"),
                        "the item names nosem on the line"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"// xnosem", "// nosem_x", "// nosem2", "// my_nosem", "// nosemx"})
    @DisplayName("nosem inside word characters is no item")
    void nosemInsideWordCharactersIsNoItem(String line) {
        var result = new MarkersStep().run(input("src/Main.java", line, SanityTeamFiles.Markers.empty()));

        assertAll("A nosem inside a word is no item",
                () -> assertEquals(SanityStepResult.State.CLEAN, result.state(), "the word is no marker"),
                () -> assertTrue(result.items().isEmpty(), "the word gives no item"));
    }

    @Test
    @DisplayName("an unaccepted marker of the same line is still an item")
    void unacceptedMarkerStays() {
        var input = input("src/Main.java", "// @Disabled TODO", new SanityTeamFiles.Markers(Set.of("@Disabled")));

        var result = new MarkersStep().run(input);

        assertAll("Only the accepted kind passes",
                () -> assertEquals(SanityStepResult.State.ITEMS, result.state(),
                        "the unaccepted marker stays an item"),
                () -> assertEquals(1, result.items().size(), "only one item remains"),
                () -> assertTrue(result.items().getFirst().key().contains("TODO"), "the remaining item is TODO"));
    }

    @ParameterizedTest
    @MethodSource("negativeControls")
    @DisplayName("the call markers refuse exit( and benefit( as negative controls")
    void callMarkerNegativeControls(String line) {
        var result = new MarkersStep().run(input("src/Main.java", line, SanityTeamFiles.Markers.empty()));

        assertAll("The negative control is no item",
                () -> assertEquals(SanityStepResult.State.CLEAN, result.state(), "the negative control is no item"),
                () -> assertTrue(result.items().isEmpty(), "the negative control produces no item"));
    }

    static Stream<String> negativeControls() {
        return Stream.of("exit(0);", "benefit(myVar);", "profit(1);", "mexit(2);", "xfit(x);");
    }

    @Test
    @DisplayName("the key digests the redacted line, so it is the same for another redacted value")
    void keyHidesTheRedactedValue() {
        var secret = Generators.letterStrings(8, 12).next();
        var other = secret + Generators.letterStrings(1, 3).next();
        var path = Generators.letterStrings(4, 12).next() + ".java";
        var keys = Stream.of(secret, other).map(value -> new MarkersStep().run(Input.builder()
                .git(new GitInput(List.of(new FileAdditions(path, List.of(new AddedLine(1, "x = " + value + " // TODO")))),
                        List.of(), null))
                .baseline(SanityTeamFiles.Dependencies.empty()).markers(SanityTeamFiles.Markers.empty())
                .ledger(new LedgerInput(List.of(), null)).redactionValues(List.of(value)).build())
                .items().getFirst().key()).toList();

        assertEquals(keys.getFirst(), keys.getLast(), "the marker key hides the redacted value");
    }

    @Test
    @DisplayName("the key is the same when the line number shifts")
    void keyIsStableAcrossLineShift() {
        var path = Generators.letterStrings(4, 12).next() + ".py";
        var first = new MarkersStep().run(Input.builder().git(new GitInput(List.of(new FileAdditions(path,
                List.of(new AddedLine(2, "pytest.mark.skip")))), List.of(), null))
                .baseline(SanityTeamFiles.Dependencies.empty()).markers(SanityTeamFiles.Markers.empty())
                .ledger(new LedgerInput(List.of(), null)).redactionValues(List.of()).build());
        var shifted = new MarkersStep().run(Input.builder().git(new GitInput(List.of(new FileAdditions(path,
                List.of(new AddedLine(37, "pytest.mark.skip")))), List.of(), null))
                .baseline(SanityTeamFiles.Dependencies.empty()).markers(SanityTeamFiles.Markers.empty())
                .ledger(new LedgerInput(List.of(), null)).redactionValues(List.of()).build());

        assertEquals(first.items().getFirst().key(), shifted.items().getFirst().key(),
                "the marker key is stable across a line shift");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"pytest.skip()", "unittest.skip('x')"})
    @DisplayName("a dotted skip call raises one item and no overlapping test.skip item")
    void dottedSkipCallRaisesOneItem(String call) {
        var path = "src/"
                + WorkflowGenerators.identifiers(3, 10).next() + ".java";
        var result = new MarkersStep().run(input(path, "    " + call, SanityTeamFiles.Markers.empty()));

        assertAll("A dotted skip call gives one item",
                () -> assertEquals(SanityStepResult.State.ITEMS, result.state(), "the skip call is an item"),
                () -> assertEquals(1, result.items().size(), "exactly one item per occurrence"));
    }

    @Test
    @DisplayName("an unreadable git input is indeterminate")
    void unreadableGitInputIsIndeterminate() {
        var input = Input.builder().git(GitInput.unreadable("git read failed"))
                .baseline(SanityTeamFiles.Dependencies.empty()).markers(SanityTeamFiles.Markers.empty())
                .ledger(new LedgerInput(List.of(), null)).redactionValues(List.of()).build();

        var result = new MarkersStep().run(input);

        assertAll("The unreadable git input is indeterminate",
                () -> assertEquals(SanityStepResult.State.INDETERMINATE, result.state(),
                        "an unreadable git input is indeterminate"),
                () -> assertEquals("git read failed", result.cause(), "the cause names the unreadable input"));
    }
}
