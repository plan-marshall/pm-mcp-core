/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.buildsystem;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.ProjectEnrolment.Argv;

/**
 * The rendering of a {@code mutation} template: the three change placeholders, the module group of a module-scoped or
 * whole-tree job, the literal job placeholders, and every refusal of a template, change list or changed class.
 *
 * @since 0.1
 */
@DisplayName("MutationTemplateRenderer")
class MutationTemplateRendererTest {

    private static final String JOB_DIR = "/tmp/job-7";

    @Test
    @DisplayName("renders sorted distinct changed classes, the module group and the literal placeholders")
    void rendersChangedClassesAndModuleGroup() {
        var template = new Argv(List.of(
                new Argv.Literal("mutation"),
                new Argv.ChangeGroup(List.of("-Dtarget={changed_classes}")),
                new Argv.ModuleGroup(List.of("-pl", "{module}", "-am")),
                new Argv.Literal("{job_dir}/report"),
                new Argv.Literal("-Dworkers={workers}")));
        var input = new MutationRenderInput(
                "b/src/main/java/com/acme/B.java:5-6,a/src/main/java/com/acme/A.java:1-2",
                List.of("a/src/main/java", "b/src/main/java"), JOB_DIR, 4);

        var scoped = rendered(MutationTemplateRenderer.render(template, "core-module", input));
        var wholeTree = rendered(MutationTemplateRenderer.render(template, null, input));

        assertAll(
                () -> assertEquals(List.of("mutation", "-Dtarget=com.acme.A,com.acme.B", "-pl", "core-module",
                                "-am", JOB_DIR + "/report", "-Dworkers=4"), scoped.arguments(),
                        "The module-scoped vector keeps template element order"),
                () -> assertEquals(List.of("mutation", "-Dtarget=com.acme.A,com.acme.B", JOB_DIR + "/report",
                                "-Dworkers=4"), wholeTree.arguments(),
                        "A whole-tree job omits the module-argument group"));
    }

    @Test
    @DisplayName("renders sorted entries for changed_ranges and sorted distinct paths for changed_files")
    void rendersChangedRangesAndFiles() {
        var rangesTemplate = new Argv(List.of(
                new Argv.Literal("mutation"),
                new Argv.ChangeGroup(List.of("-Dchanges={changed_ranges}"))));
        var filesTemplate = new Argv(List.of(
                new Argv.Literal("mutation"),
                new Argv.ChangeGroup(List.of("-Dfiles={changed_files}"))));
        var input = new MutationRenderInput(
                "b/B.java:3-3,a/A.java:5-6,a/A.java:1-2", List.of(), JOB_DIR, 1);

        var ranges = rendered(MutationTemplateRenderer.render(rangesTemplate, null, input));
        var files = rendered(MutationTemplateRenderer.render(filesTemplate, null, input));

        assertAll(
                () -> assertEquals(List.of("mutation", "-Dchanges=a/A.java:1-2,a/A.java:5-6,b/B.java:3-3"),
                        ranges.arguments(), "The ranges are sorted by path, start and end"),
                () -> assertEquals(List.of("mutation", "-Dfiles=a/A.java,b/B.java"), files.arguments(),
                        "The files are sorted and distinct paths"));
    }

    @Test
    @DisplayName("derives ASCII binary class names below the longest matching normalized source root")
    void rendersClassesBelowLongestNormalizedRoot() {
        var template = changedClassesTemplate();
        var longest = new MutationRenderInput(
                "src/main/java/com/acme/_A$1.java:1-2", List.of("src\\main\\java\\", "src", ".", "$unused"), JOB_DIR,
                2);

        var rendered = rendered(MutationTemplateRenderer.render(template, null, longest));

        assertEquals(List.of("mutation", "-Dtarget=com.acme._A$1"), rendered.arguments(),
                "The longest root wins and the class name is valid");
    }

    @Test
    @DisplayName("maps a dot root to an empty prefix that matches every changed path")
    void rendersClassesBelowDotRoot() {
        var input = new MutationRenderInput("com/acme/A.java:1-1", List.of("."), JOB_DIR, 1);

        var rendered = rendered(MutationTemplateRenderer.render(changedClassesTemplate(), null, input));

        assertEquals(List.of("mutation", "-Dtarget=com.acme.A"), rendered.arguments(),
                "A dot source root matches the path without a prefix");
    }

    @Test
    @DisplayName("skips package-info.java and module-info.java while rendering changed classes")
    void skipsInfoFilesWhenRenderingChangedClasses() {
        var input = new MutationRenderInput(
                "com/acme/package-info.java:1-1,module-info.java:2-2,com/acme/A.java:3-3",
                List.of("."), JOB_DIR, 1);

        var rendered = rendered(MutationTemplateRenderer.render(changedClassesTemplate(), null, input));

        assertEquals(List.of("mutation", "-Dtarget=com.acme.A"), rendered.arguments(),
                "Only the ordinary class remains in the rendered vector");
    }

    @Test
    @DisplayName("refuses a change list that consists only of package-info.java or module-info.java")
    void refusesInfoFilesOnly() {
        var input = new MutationRenderInput("com/acme/package-info.java:1-1,module-info.java:2-2",
                List.of("."), JOB_DIR, 1);

        var refusal = refused(MutationTemplateRenderer.render(changedClassesTemplate(), null, input));

        assertEquals("no changed class can be rendered", refusal.reason(),
                "No ordinary class remains to render");
    }

    @Test
    @DisplayName("refuses a template that breaks the shared argument template rules")
    void refusesATemplateBreakingTheRules() {
        var refusal = refused(MutationTemplateRenderer.render(Argv.of("mutation"), null, input("a/A.java:1-1")));

        assertTrue(refusal.reason().startsWith("the template breaks the argument template rules: "),
                "The refusal names the broken template rules");
    }

    @Test
    @DisplayName("refuses a mutation job without change input")
    void refusesMissingInput() {
        var refusal = refused(MutationTemplateRenderer.render(changedClassesTemplate(), null, null));

        assertEquals("the mutation job carries no change list", refusal.reason(),
                "The refusal names the missing change list");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("malformedChangeLists")
    @DisplayName("refuses every malformed change list entry naming the failure")
    void refusesMalformedChangeList(String name, String changes, String expectedReason) {
        var refusal = refused(MutationTemplateRenderer.render(changedFilesTemplate(), null, input(changes)));

        assertAll(
                () -> assertTrue(refusal.reason().startsWith("the change list cannot be rendered: "),
                        "The refusal names the unrenderable change list"),
                () -> assertTrue(refusal.reason().contains(expectedReason),
                        "The refusal names the malformed change entry"));
    }

    static Stream<Arguments> malformedChangeLists() {
        return Stream.of(
                Arguments.of("Blank change list", "   ", "the change list is empty"),
                Arguments.of("Empty entry", "a/A.java:1-1,", "an entry is empty"),
                Arguments.of("No colon", "a/A.java", "an entry is not <path>:<start>-<end>"),
                Arguments.of("Two colons", "a/A.java:1-2:3", "an entry is not <path>:<start>-<end>"),
                Arguments.of("No range dash", "a/A.java:1", "an entry is not <path>:<start>-<end>"),
                Arguments.of("Two range dashes", "a/A.java:1-2-3", "an entry is not <path>:<start>-<end>"),
                Arguments.of("Non-numeric start", "a/A.java:one-2", "a line range is not an integer"),
                Arguments.of("Non-numeric end", "a/A.java:1-two", "a line range is not an integer"),
                Arguments.of("Start below one", "a/A.java:0-2", "a line range is not a valid range"),
                Arguments.of("End before start", "a/A.java:3-2", "a line range is not a valid range"),
                Arguments.of("Control character path", "a/\tA.java:1-1",
                        "a path is not printable ASCII without a comma or a colon"),
                Arguments.of("Non-ASCII path", "a/\u00e9A.java:1-1",
                        "a path is not printable ASCII without a comma or a colon"));
    }

    @Test
    @DisplayName("refuses a changed file outside every production source root")
    void refusesFileOutsideSourceRoots() {
        var input = new MutationRenderInput("other/A.java:1-1", List.of("src/main/java"), JOB_DIR, 1);

        var refusal = refused(MutationTemplateRenderer.render(changedClassesTemplate(), null, input));

        assertEquals("a changed file lies outside every source root", refusal.reason(),
                "The refusal names the unmatched source root");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"com/acme/A", "com/acme/A.", "com/acme/.A"})
    @DisplayName("refuses a changed path that names no class")
    void refusesChangedPathWithoutClassName(String path) {
        var input = new MutationRenderInput(path + ":1-1", List.of("."), JOB_DIR, 1);

        var refusal = refused(MutationTemplateRenderer.render(changedClassesTemplate(), null, input));

        assertEquals("a changed file names no class", refusal.reason(),
                "The refusal names the missing class file extension");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"com/acme-x/A.java", "com/1acme/A.java", "com/acme/A-B.java",
            "com/acme/-A.java"})
    @DisplayName("refuses a changed path that is not a valid ASCII binary class name")
    void refusesPathWithInvalidClassName(String path) {
        var input = new MutationRenderInput(path + ":1-1", List.of("."), JOB_DIR, 1);

        var refusal = refused(MutationTemplateRenderer.render(changedClassesTemplate(), null, input));

        assertEquals("a changed path is not a valid ASCII binary class name", refusal.reason(),
                "The refusal names the invalid binary class name");
    }

    @Test
    @DisplayName("validates the rendered and refused result values")
    void validatesResultValues() {
        var arguments = List.of("--target=A");
        List<String> withNull = Arrays.asList("--target=A", null);

        assertAll(
                () -> assertEquals(arguments, new MutationTemplateRenderer.Rendered(arguments).arguments(),
                        "The rendered result keeps its argument list"),
                () -> assertThrows(NullPointerException.class, () -> new MutationTemplateRenderer.Rendered(null),
                        "A rendered result needs an argument list"),
                () -> assertThrows(NullPointerException.class, () -> new MutationTemplateRenderer.Rendered(withNull),
                        "A rendered result refuses a null argument"),
                () -> assertEquals("broken", new MutationTemplateRenderer.Refused("broken").reason(),
                        "The refused result keeps its reason"),
                () -> assertThrows(NullPointerException.class, () -> new MutationTemplateRenderer.Refused(null),
                        "A refused result needs a reason"),
                () -> assertThrows(IllegalArgumentException.class, () -> new MutationTemplateRenderer.Refused(" "),
                        "A refused result refuses a blank reason"));
    }

    private static Argv changedClassesTemplate() {
        return new Argv(List.of(
                new Argv.Literal("mutation"),
                new Argv.ChangeGroup(List.of("-Dtarget={changed_classes}"))));
    }

    private static Argv changedFilesTemplate() {
        return new Argv(List.of(
                new Argv.Literal("mutation"),
                new Argv.ChangeGroup(List.of("-Dfiles={changed_files}"))));
    }

    private static MutationRenderInput input(String changes) {
        return new MutationRenderInput(changes, List.of(), JOB_DIR, 1);
    }

    private static MutationTemplateRenderer.Rendered rendered(MutationTemplateRenderer.Result result) {
        return assertInstanceOf(MutationTemplateRenderer.Rendered.class, result,
                "The render result carries arguments");
    }

    private static MutationTemplateRenderer.Refused refused(MutationTemplateRenderer.Result result) {
        return assertInstanceOf(MutationTemplateRenderer.Refused.class, result,
                "The render result is a refusal");
    }
}
