/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.lang.reflect.Modifier;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The protected paths of {@code phase-workflows/03-q-gate-and-execute.adoc} § Protected Paths: the six families —
 * hook definitions, {@code .marshall/**} with the one server-written sanity team file admitted, the compiled harness
 * project configurations, forge CI, editor files and the directory the effective {@code core.hooksPath} names —
 * matched at the repository root, ignoring case and after Unicode NFC normalization. A path the plan declares lifts
 * no protection: the matcher takes no declaration.
 * <p>
 * Every path literal in this class is the specification's contract (the family list and the watch item's fixtures);
 * generated data is used for the hooks-directory name and the opaque content digest.
 */
@EnableGeneratorController
@DisplayName("Protected paths: every family of the specification")
class ProtectedPathsTest {

    @Test
    @DisplayName("a protected path the plan declared is still reported")
    void declaredProtectedPathIsReported() {
        // the plan's declared_files would name exactly this path; the matcher reports it all the same
        var declared = ".husky/pre-commit";

        assertAll("A declared protected path",
                () -> assertEquals(List.of(declared), ProtectedPaths.of(List.of(declared)),
                        "the declared hook definition is reported"),
                () -> assertTrue(ProtectedPaths.isProtected(declared),
                        "the declared hook definition is protected"));
    }

    @Test
    @DisplayName("a differently cased declared protected path is reported, so a declaration lifts nothing")
    void differentlyCasedDeclaredPathIsReported() {
        var paths = List.of(".HUSKY/pre-commit", ".GitHooks/x");

        assertAll("A differently cased declared path",
                () -> assertEquals(paths, ProtectedPaths.of(paths), "both cased variants are reported"),
                () -> assertTrue(ProtectedPaths.isProtected(".GitHooks/x"),
                        "the single-path decision reports it too"));
    }

    @Test
    @DisplayName("the matcher's public surface takes no declared files")
    void noDeclaredFilesParameter() {
        var publicMethods = Arrays.stream(ProtectedPaths.class.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers())).toList();
        var signatures = publicMethods.stream()
                .map(method -> method.getName() + "/" + method.getParameterCount() + "/"
                        + Arrays.stream(method.getParameterTypes()).map(Class::getSimpleName)
                        .collect(Collectors.joining(",")))
                .sorted().toList();

        assertAll("The public surface of the matcher",
                () -> assertEquals(List.of("inHooksDirectory/2/String,String", "isAboveProtected/2/String,String",
                                "isProtected/1/String", "isProtected/2/String,MatchInputs", "of/1/List",
                                "of/2/List,MatchInputs"), signatures,
                        "the matcher exposes its methods and their inputs"),
                () -> assertFalse(publicMethods.stream().flatMap(method -> Arrays.stream(method.getParameterTypes()))
                                .anyMatch(type -> type == Collection.class || type == Set.class),
                        "no public method takes a declared-files collection"));
    }

    @Test
    @DisplayName("every hook definition of the specification is protected at the root")
    void everyHookDefinitionIsProtected() {
        var paths = List.of(".husky/pre-commit", ".githooks/pre-push", "lefthook.yml", ".lefthook.yml",
                "lefthook-local.yml", ".pre-commit-config.yaml");

        assertEquals(paths, ProtectedPaths.of(paths), "the six hook definitions are protected");
    }

    @Test
    @DisplayName("a nested file below a hook directory is protected")
    void nestedFileIsProtected() {
        var paths = List.of(".husky/nested/hook", ".githooks/sub/dir/hook");

        assertEquals(paths, ProtectedPaths.of(paths), "a nested file below .husky/ is protected");
    }

    @Test
    @DisplayName("case variants of the hook directories are protected")
    void caseVariantsAreProtected() {
        var paths = List.of(".HUSKY/pre-commit", ".GitHooks/x");

        assertEquals(paths, ProtectedPaths.of(paths), "case variants are protected");
    }

    @Test
    @DisplayName("a decomposed character in a path below .husky/ is protected")
    void decomposedCharacterIsProtected() {
        var decomposed = ".husky/" + Normalizer.normalize("é", Normalizer.Form.NFD) + "-hook";
        var paths = List.of(decomposed);

        assertEquals(paths, ProtectedPaths.of(paths), "NFC normalization matches the decomposed name");
    }

    @Test
    @DisplayName("the single-path decision agrees with the list decision")
    void singlePathDecisionAgrees() {
        assertAll("The single path decision",
                () -> assertTrue(ProtectedPaths.isProtected(".husky/pre-commit"), "a hook definition is protected"),
                () -> assertFalse(ProtectedPaths.isProtected(".pre-commit-config.yaml.bak"),
                        "a near miss is not protected"));
    }

    @Test
    @DisplayName("the near misses are not protected")
    void nearMissesAreNotProtected() {
        var paths = List.of("husky/x", "docs/lefthook.yml", ".pre-commit-config.yaml.bak", "README.md", "CLAUDE.md");

        assertTrue(ProtectedPaths.of(paths).isEmpty(), "a near miss or an unrelated file is not protected");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {".github/workflows/ci.yml", ".gitlab-ci.yml", ".vscode/tasks.json", ".envrc",
            ".CLAUDE/settings.json", ".GITHUB/workflows/ci.yml", ".agents/skills/skill/SKILL.md",
            ".claude/rules/cafe\u0301.md", ".marshall/config/project.json", ".claude/settings.json", ".mcp.json",
            ".opencode/settings.json", "opencode.json", "opencode.jsonc", ".codex/config.toml",
            ".github/actions/build/action.yml", ".gitlab/ci/build.yml", ".vscode/settings.json",
            "project.code-workspace", ".devcontainer/devcontainer.json"})
    @DisplayName("every protected path of the specification families is matched")
    void everyProtectedPathOfTheSpecificationIsMatched(String path) {
        assertEquals(List.of(path), ProtectedPaths.of(List.of(path)), "the protected path is matched by the matcher");
    }

    @Test
    @DisplayName("the matched controls of the specification families are not protected")
    void matchedControlsAreNotProtected() {
        var controls = List.of(".github/ISSUE_TEMPLATE/bug.md", "docs/vscode-tasks.md", "CLAUDE.md", "AGENTS.md");

        assertTrue(ProtectedPaths.of(controls).isEmpty(), "every matched control is not a protected path");
    }

    @Test
    @DisplayName("a server-written sanity team file is admitted only by its path and content digest")
    void sanityTeamFileIsAdmittedByPathAndContent() {
        var path = ".marshall/sanity/dependencies.json";
        var digest = Generators.letterStrings(8, 24).next();
        var otherDigest = digest + "-other";
        var admitted = new ProtectedPaths.MatchInputs(null, List.of(new ProtectedPaths.AdmittedServerFile(path, digest)),
                Map.of(path, digest));
        var wrongContent = new ProtectedPaths.MatchInputs(null,
                List.of(new ProtectedPaths.AdmittedServerFile(path, digest)), Map.of(path, otherDigest));
        var wronglyPlaced = new ProtectedPaths.MatchInputs(null,
                List.of(new ProtectedPaths.AdmittedServerFile(".marshall/config/x.json", digest)),
                Map.of(".marshall/config/x.json", digest));

        assertAll("Admission under .marshall",
                () -> assertFalse(ProtectedPaths.isProtected(path, admitted),
                        "the admitted sanity file is not protected"),
                () -> assertTrue(ProtectedPaths.isProtected(path),
                        "the sanity file is protected without admission"),
                () -> assertTrue(ProtectedPaths.isProtected(path, wrongContent),
                        "a different content digest is still protected"),
                () -> assertTrue(ProtectedPaths.isProtected(".marshall/sanity/markers.json", admitted),
                        "an unadmitted sanity file is still protected"),
                () -> assertTrue(ProtectedPaths.isProtected(".marshall/config/x.json", wronglyPlaced),
                        "only the sanity directory admits a server-written file"));
    }

    @Test
    @DisplayName("every file of the effective hooks directory is protected")
    void effectiveHooksDirectoryIsProtected() {
        var directory = "hooks-" + Generators.letterStrings(3, 8).next();
        var path = directory + "/pre-commit";
        var inputs = new ProtectedPaths.MatchInputs(directory, List.of(), Map.of());
        var control = "other-" + Generators.letterStrings(3, 8).next() + "/pre-commit";

        assertAll("The effective hooks directory",
                () -> assertTrue(ProtectedPaths.isProtected(path, inputs),
                        "a file below the effective hooks directory is protected"),
                () -> assertFalse(ProtectedPaths.isProtected(path),
                        "the hooks directory is not protected when none is handed in"),
                () -> assertFalse(ProtectedPaths.isProtected(control, inputs),
                        "a file outside the hooks directory is not protected"));
    }

    @Test
    @DisplayName("a decomposed hooks directory matches the composed path")
    void hooksDirectoryIsNormalizedToNfc() {
        var decomposedDirectory = "hooks-" + Normalizer.normalize("é", Normalizer.Form.NFD);
        var composedPath = "hooks-" + Normalizer.normalize("é", Normalizer.Form.NFC) + "/pre-commit";
        var inputs = new ProtectedPaths.MatchInputs(decomposedDirectory, List.of(), Map.of());

        assertTrue(ProtectedPaths.isProtected(composedPath, inputs),
                "the decomposed directory matches the composed path");
    }

    @Test
    @DisplayName("the root hooks directory and dot segments normalize")
    void hooksDirectoryRootAndDotSegmentsAreNormalized() {
        var sanityPath = ".marshall/sanity/dependencies.json";
        var digest = Generators.letterStrings(8, 24).next();
        var admitted = new ProtectedPaths.MatchInputs(".", List.of(new ProtectedPaths.AdmittedServerFile(sanityPath, digest)),
                Map.of(sanityPath, digest));
        var rootSlash = new ProtectedPaths.MatchInputs("./", List.of(), Map.of());
        var dotSegments = new ProtectedPaths.MatchInputs("tools/../hooks/", List.of(), Map.of());
        var climbing = new ProtectedPaths.MatchInputs("../hooks", List.of(), Map.of());

        assertAll("Hooks directory normalization",
                () -> assertTrue(ProtectedPaths.isProtected(sanityPath, admitted),
                        "the root hooks dir still protects the admitted sanity file"),
                () -> assertTrue(ProtectedPaths.isProtected("pre-commit", rootSlash),
                        "the ./ hooks dir names the repository root"),
                () -> assertTrue(ProtectedPaths.isProtected("hooks/pre-commit", dotSegments),
                        "dot segments resolve to the hooks directory"),
                () -> assertFalse(ProtectedPaths.isProtected("hooks/pre-commit", climbing),
                        "a hooks directory above the root matches nothing"));
    }

    @Test
    @DisplayName("a path of the hooks directory is told from the other protected paths")
    void inHooksDirectory() {
        assertAll("The hooks directory alone",
                () -> assertTrue(ProtectedPaths.inHooksDirectory(".Marshall/hooks/pre-push", ".marshall/hooks/"),
                        "a hook is in it whatever its case"),
                () -> assertTrue(ProtectedPaths.inHooksDirectory(".marshall\\hooks\\pre-push", ".marshall/hooks"),
                        "a backslash may be a separator"),
                () -> assertFalse(ProtectedPaths.inHooksDirectory(".marshall/project.yml", ".marshall/hooks"),
                        "a protected path beside it is no hook"),
                () -> assertFalse(ProtectedPaths.inHooksDirectory(".marshall/project.yml", ".marshall-hooks"),
                        "a directory of a similar name is another"),
                () -> assertFalse(ProtectedPaths.inHooksDirectory(".husky/pre-commit", " "),
                        "a blank setting names no directory"),
                () -> assertTrue(ProtectedPaths.inHooksDirectory(".marshall/hooks/pre-push", ".marshall\\hooks"),
                        "a backslash in the setting may be one too"),
                () -> assertFalse(ProtectedPaths.inHooksDirectory(".marshall/project.yml", ".marshall\\hooks"),
                        "a path beside that directory is no hook"),
                () -> assertTrue(ProtectedPaths.isProtected("tools/hooks/pre-push",
                                new ProtectedPaths.MatchInputs("tools\\hooks", List.of(), Map.of())),
                        "the footprint check reads the setting alike"),
                () -> assertTrue(ProtectedPaths.inHooksDirectory(".marshall/hooks/pre-push", "../hooks"),
                        "a setting that leaves the root hides no hook"));
    }

    @Test
    @DisplayName("the matched control stays untracked by the matcher")
    void matchedControlIsNotProtected() {
        var protectedPath = ProtectedPaths.of(List.of(".husky/pre-commit"));
        var control = ProtectedPaths.of(List.of("README.md", "CLAUDE.md"));

        assertAll("The matched control",
                () -> assertEquals(List.of(".husky/pre-commit"), protectedPath, "the hook definition is protected"),
                () -> assertTrue(control.isEmpty(), "a changed README.md or CLAUDE.md is not protected"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {".claude", ".opencode", ".agents", ".codex", ".github/workflows", ".github/actions",
            ".gitlab/ci", ".husky", ".githooks", ".devcontainer", ".marshall", ".MARSHALL", ".GitHub/Workflows",
            ".husky/"})
    @DisplayName("a path that is a protected directory itself is protected (the family roots are the contract)")
    void protectedDirectoryItselfIsProtected(String root) {
        assertEquals(List.of(root), ProtectedPaths.of(List.of(root)), "the directory's own path is protected");
    }

    @Test
    @DisplayName("a protected directory's own entry in a decomposed form is protected")
    void decomposedProtectedDirectoryItselfIsProtected() {
        var hooksDirectory = "hooks-" + Normalizer.normalize("é", Normalizer.Form.NFC);
        var decomposedEntry = "hooks-" + Normalizer.normalize("é", Normalizer.Form.NFD);
        var inputs = new ProtectedPaths.MatchInputs(hooksDirectory, List.of(), Map.of());

        assertAll("The directory's own entry",
                () -> assertTrue(ProtectedPaths.isProtected(decomposedEntry, inputs),
                        "the decomposed hooks directory entry is protected"),
                () -> assertTrue(ProtectedPaths.isProtected(hooksDirectory, inputs),
                        "the effective hooks directory itself is protected"),
                () -> assertFalse(ProtectedPaths.isProtected(hooksDirectory),
                        "the entry is free when no hooks directory is set"));
    }

    @Test
    @DisplayName("one level above a protected directory is not protected (.github and .gitlab are the controls)")
    void parentOfProtectedDirectoryIsNotProtected() {
        var controls = List.of(".github", ".gitlab", ".vscode", ".github/workflowsx", ".huskyx");

        assertTrue(ProtectedPaths.of(controls).isEmpty(), "a parent or a sibling name is not a protected path");
    }

    @Test
    @DisplayName("a long s in a name is the s a file system without case takes it for")
    void longS() {
        assertAll("the long s",
                () -> assertTrue(ProtectedPaths.isProtected(".v\u017Fcode/tasks.json"), "the tasks are protected"),
                () -> assertTrue(ProtectedPaths.isAboveProtected(".v\u017Fcode", null), "the tasks lie below it"),
                () -> assertTrue(ProtectedPaths.isAboveProtected("tool\u017F", "tools/hooks"), "the hooks lie below it"),
                () -> assertTrue(ProtectedPaths.inHooksDirectory("tools/hook\u017F/a", "tools/hooks"),
                        "the hook lies in the directory"));
    }

    @Test
    @DisplayName("a capital sharp s, a small one and a double s are one name to a full case fold")
    void sharpS() {
        assertAll("the sharp s",
                () -> assertTrue(ProtectedPaths.inHooksDirectory("tools/STRA\u1E9EE/a", "tools/stra\u00DFe"),
                        "the capital letter names the directory"),
                () -> assertTrue(ProtectedPaths.inHooksDirectory("tools/strasse/a", "tools/STRA\u1E9EE"),
                        "the double s names the directory"),
                () -> assertFalse(ProtectedPaths.inHooksDirectory("tools/strase/a", "tools/stra\u00DFe"),
                        "a single s names another directory"));
    }

    @Test
    @DisplayName("a directory above a protected path or above the hooks directory is told apart from its neighbours")
    void directoryAboveAProtectedPath() {
        assertAll("the directories above",
                () -> assertTrue(ProtectedPaths.isAboveProtected(".github", null), "the workflows lie below it"),
                () -> assertTrue(ProtectedPaths.isAboveProtected("a\\..\\.VSCode", null), "the tasks lie below it"),
                () -> assertTrue(ProtectedPaths.isAboveProtected("tools", "tools/hooks"), "the hooks lie below it"),
                () -> assertFalse(ProtectedPaths.isAboveProtected("tools", null), "no hooks directory is set"),
                () -> assertFalse(ProtectedPaths.isAboveProtected("tools/hooks", "tools/hooks"),
                        "the hooks directory is not above itself"),
                () -> assertFalse(ProtectedPaths.isAboveProtected("tools", "../tools/hooks"),
                        "the setting leaves the repository"),
                () -> assertFalse(ProtectedPaths.isAboveProtected(".githubs", null), "a longer name is another one"),
                () -> assertFalse(ProtectedPaths.isAboveProtected(".", null), "the root is no changed path"),
                () -> assertFalse(ProtectedPaths.isAboveProtected("../.github", null), "a climbing path is protected"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"./.github/workflows/ci.yml", ".github//workflows/ci.yml",
            "docs/../.github/workflows/x.yml", ".github\\workflows\\ci.yml", "./lefthook.yml",
            "a/b/../../.envrc", ".github/./workflows/ci.yml"})
    @DisplayName("a path is normalised lexically before the match and keeps its original string")
    void pathIsNormalisedLexicallyBeforeTheMatch(String path) {
        assertEquals(List.of(path), ProtectedPaths.of(List.of(path)),
                "the unnormalised spelling is matched as given");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"../outside.txt", "docs/../../x", "..", "a/../../.github/workflows/ci.yml"})
    @DisplayName("a path that climbs above the repository root is protected, failing closed")
    void pathClimbingAboveTheRootIsProtected(String path) {
        assertEquals(List.of(path), ProtectedPaths.of(List.of(path)), "a climbing path is held as protected");
    }

    @Test
    @DisplayName("an ordinary nested path with dot segments is not protected")
    void ordinaryNestedPathIsNotProtected() {
        var segment = Generators.letterStrings(3, 8).next();
        var controls = List.of("src/" + segment + "/Main.java", "./src/" + segment + ".txt",
                "docs/sub/../" + segment + ".md", "docs//" + segment + ".md");

        assertTrue(ProtectedPaths.of(controls).isEmpty(), "a normalised ordinary path stays unprotected");
    }

    @Test
    @DisplayName("protects a name that holds a backslash in both readings of the backslash")
    void backslashIsReadAsSeparatorAndAsCharacter() {
        // The paths are the contract: a POSIX file name with backslashes below a protected directory, and the same
        // spelling read as separators that leads into one.
        assertAll("A backslash in a path",
                () -> assertTrue(ProtectedPaths.isProtected(".github/workflows/..\\..\\ci.yml"),
                        "A literal backslash name stays protected"),
                () -> assertTrue(ProtectedPaths.isProtected("docs\\..\\.github\\workflows\\ci.yml"),
                        "A backslash-separated alias is protected"),
                () -> assertFalse(ProtectedPaths.isProtected("docs\\notes.md"),
                        "An ordinary backslash path is not protected"));
    }
}
