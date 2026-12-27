/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.screening;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.HarnessIntegrationTable;
import de.planmarshall.core.store.ProtectedDiffAcceptance;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.workflow.screening.PullRequestFlags.Flag;
import de.planmarshall.workflow.screening.PullRequestFlags.Reason;

/**
 * The server's rule over the changed files of a pull request of another author (Model Work § A Pull Request That
 * Changes an Instruction File, § A Pull Request That Changes a Protected Path). The paths are the contract: the names a
 * harness, a forge, an editor or git reads.
 */
@EnableGeneratorController
@DisplayName("Flags of a foreign pull request")
class PullRequestFlagsTest {

    private static final Path FILE = Path.of(FlaggedChanges.FILE_NAME);

    static Stream<String> instructionFileNames() {
        return HarnessIntegrationTable.instructionFiles().stream().filter(name -> !name.contains("*"));
    }

    private static PullRequestChange change(String... paths) {
        return new PullRequestChange(List.of(paths), true, null);
    }

    private static List<Flag> flags(PullRequestChange change, Map<String, String> diffs) {
        return PullRequestFlags.flags(change, diffs, List.of());
    }

    @Nested
    @DisplayName("over instruction files")
    class Instructions {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.workflow.screening.PullRequestFlagsTest#instructionFileNames")
        @DisplayName("finds the file of every harness at the root and at any depth, in any case")
        void everyHarness(String name) {
            for (var path : List.of(name, "a/b/" + name, "a/" + name.toLowerCase(Locale.ROOT),
                    "a/" + name.toUpperCase(Locale.ROOT))) {
                assertTrue(InstructionFiles.isInstructionFile(path), "each spelling should name the file");
            }
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {".claude/rules/style.md", "module/.claude/rules/deep/er/style.md",
                ".CLAUDE/Rules/STYLE.MD", "a\\CLAUDE.md"})
        @DisplayName("finds a rule file below the directory pattern and a path with the other separator")
        void directoryPattern(String path) {
            assertEquals(List.of(path), InstructionFiles.among(List.of(path)), "the rule file should be found");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"sub/.claude", "sub/.claude/rules", ".claude", ".claude/rules", "a/b/.CLAUDE/Rules",
                "a\\.claude\\rules", "sub/.claude/rules/"})
        @DisplayName("flags a directory of the patterns itself at any depth: a link or a submodule is that path alone")
        void directoryItself(String path) {
            var diff = Generators.letterStrings(10, 40).next();

            assertTrue(flags(change("src/Main.java", path), Map.of(path, diff))
                    .contains(new Flag(Reason.INSTRUCTION_FILE, path, diff)), "the directory should be flagged");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"sub/.claude-notes", "sub/.claude/rules.txt", "sub/.claude/rulesets", "sub/x.claude",
                "sub/claude/rules", "rules", "sub/rules"})
        @DisplayName("leaves a path that only starts or ends like such a directory (the matched control)")
        void directoryOfAnotherName(String path) {
            assertEquals(List.of(), flags(change(path), Map.of()), "another name should raise no flag");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"src/Main.java", "MY-CLAUDE.md", "CLAUDE.md.txt", "docs/CLAUDE.md/readme.txt",
                ".claude/rules/style.txt", "claude/rules/style.md"})
        @DisplayName("leaves a file no harness loads (the matched control)")
        void ordinaryFiles(String path) {
            assertFalse(InstructionFiles.isInstructionFile(path), "an ordinary file should not be found");
        }

        @Test
        @DisplayName("matches a decomposed spelling and the long s, which a case-insensitive file system folds")
        void foldsAsAFileSystemDoes() {
            assertAll("folded names",
                    () -> assertTrue(InstructionFiles.isInstructionFile("é/AGENTS.md"
                                    .transform(path -> Normalizer.normalize(path, Normalizer.Form.NFD))),
                            "a decomposed directory should not hide the file"),
                    () -> assertTrue(InstructionFiles.isInstructionFile("AGENT\u017F.md"),
                            "the long s should be read as an s"));
        }

        @Test
        @DisplayName("flags the pull request with the file and its diff, and none for ordinary files")
        void flagsWithTheDiff() {
            var diff = Generators.letterStrings(10, 40).next();

            assertAll("one flag for the instruction file",
                    () -> assertEquals(List.of(new Flag(Reason.INSTRUCTION_FILE, "sub/AGENTS.md", diff)),
                            flags(change("src/Main.java", "sub/AGENTS.md"), Map.of("sub/AGENTS.md", diff)),
                            "the file should be flagged with its diff"),
                    () -> assertEquals(List.of(), flags(change("src/Main.java", "README.md"), Map.of()),
                            "ordinary files should raise no flag"));
        }
    }

    @Nested
    @DisplayName("over protected paths")
    class Protected {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {".github/workflows/build.yml", ".gitlab-ci.yml", ".claude/settings.json",
                ".vscode/tasks.json", ".envrc", ".husky/pre-commit"})
        @DisplayName("flags a path of each family: forge CI, harness configuration, editor, shell, hook")
        void everyFamily(String path) {
            var diff = Generators.letterStrings(10, 40).next();

            assertEquals(List.of(new Flag(Reason.PROTECTED_PATH, path, diff)),
                    flags(change("src/Main.java", path), Map.of(path, diff)), "the path should be flagged");
        }

        @Test
        @DisplayName("flags a file of the project's own hooks directory, also inside .marshall")
        void projectHooksDirectory() {
            var path = "tools/hooks/pre-push";
            var inTeamConfiguration = ".marshall/hooks/pre-push";

            assertAll("the hooks git runs",
                    () -> assertEquals(1, flags(new PullRequestChange(List.of(path), true, "tools/hooks"), Map.of())
                            .size(), "the project's hook should be flagged"),
                    () -> assertEquals(1, flags(new PullRequestChange(List.of(inTeamConfiguration), true,
                            ".marshall/hooks"), Map.of()).size(), "a hook in .marshall should be flagged"),
                    () -> assertEquals(List.of(), flags(new PullRequestChange(List.of(".marshall/project.yml"), true,
                            ".marshall/hooks"), Map.of()), "the configuration beside the hooks is no hook"),
                    () -> assertEquals(List.of(), flags(change(path), Map.of()),
                            "without the setting it is an ordinary file"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {".github", ".gitlab", ".vscode", ".VSCode", ".github/", "./.gitlab"})
        @DisplayName("flags a directory above a protected path: a link or a submodule is that path alone")
        void directoryAbove(String path) {
            var diff = Generators.letterStrings(10, 40).next();

            assertTrue(flags(change("src/Main.java", path), Map.of(path, diff))
                    .contains(new Flag(Reason.PROTECTED_PATH, path, diff)), "the directory should be flagged");
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"tools, tools/hooks", "a/b, a/b/c/hooks", "tools, tools\\hooks", ".marshall, .marshall/hooks"})
        @DisplayName("flags a directory above the project's hooks directory")
        void directoryAboveTheHooks(String path, String hooks) {
            assertAll("the directory above the hooks",
                    () -> assertEquals(List.of(new Flag(Reason.PROTECTED_PATH, path, null)),
                            flags(new PullRequestChange(List.of(path), true, hooks), Map.of()),
                            "the directory should be flagged"),
                    () -> assertEquals(List.of(), flags(change(path), Map.of()),
                            "without the setting it is an ordinary path"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {".githubs", ".git", ".vscode-notes", "docs/.vscode", "src/.github", "tool", "tools/x"})
        @DisplayName("leaves a path that only starts like such a directory or lies elsewhere (the matched control)")
        void noDirectoryAbove(String path) {
            assertEquals(List.of(), flags(new PullRequestChange(List.of(path), true, "tools/hooks"), Map.of()),
                    "another path should raise no flag");
        }

        @Test
        @DisplayName("leaves the team configuration to its open question, but not a path that climbs out of it")
        void teamConfiguration() {
            assertAll("the team configuration",
                    () -> assertEquals(List.of(), flags(change(".marshall/project.yml"), Map.of()),
                            "the rule should not decide the open question"),
                    () -> assertEquals(1, flags(change(".marshall/../.husky/pre-commit"), Map.of()).size(),
                            "a climbing path should stay flagged"));
        }

        @Test
        @DisplayName("flags a cut list of changed files, because a flagged file may be missing from it")
        void cutList() {
            assertEquals(List.of(new Flag(Reason.CHANGED_FILES_INCOMPLETE, null, null)),
                    flags(new PullRequestChange(List.of("src/Main.java"), false, null), Map.of()),
                    "a cut list should be flagged");
        }
    }

    @Nested
    @DisplayName("over a renamed file, whose changed paths are the new and the old one")
    class Renamed {

        @ParameterizedTest(name = "{0}")
        @CsvSource({".github/workflows/build.yml, PROTECTED_PATH", "sub/CLAUDE.md, INSTRUCTION_FILE"})
        @DisplayName("flags the old path of a file renamed away, and an acceptance covers the diff shown for it")
        void renamedAway(String oldPath, Reason reason) {
            var diff = "rename from " + oldPath + "\nrename to docs/moved.txt";
            var change = change("docs/moved.txt", oldPath);

            var flags = flags(change, Map.of(oldPath, diff));

            assertAll("the file renamed away",
                    () -> assertEquals(List.of(new Flag(reason, oldPath, diff)), flags, "the old path is flagged"),
                    () -> assertEquals(List.of(), PullRequestFlags.flags(change, Map.of(oldPath, diff),
                            new FlaggedChanges("abc", flags).acceptances()), "the shown rename should be covered"));
        }

        @Test
        @DisplayName("leaves a rename between two ordinary files (the matched control)")
        void ordinaryRename() {
            assertEquals(List.of(), flags(change("docs/new.md", "docs/old.md"), Map.of()),
                    "an ordinary rename should raise no flag");
        }
    }

    @Nested
    @DisplayName("after an acceptance")
    class Accepted {

        @Test
        @DisplayName("covers exactly the shown diff and flags a later changed one again")
        void coversTheShownDiff() {
            var path = ".github/workflows/build.yml";
            var shown = Generators.letterStrings(10, 40).next();
            var accepted = new FlaggedChanges("abc", flags(change(path), Map.of(path, shown))).acceptances();

            assertAll("the acceptance",
                    () -> assertEquals(List.of(), PullRequestFlags.flags(change(path), Map.of(path, shown), accepted),
                            "the shown diff should be covered"),
                    () -> assertEquals(1, PullRequestFlags.flags(change(path), Map.of(path, shown + "+"), accepted)
                            .size(), "another diff should be flagged again"),
                    () -> assertEquals(1, PullRequestFlags.flags(change(path, "CLAUDE.md"),
                                    Map.of(path, shown, "CLAUDE.md", shown), accepted).size(),
                            "another file with that diff should be flagged"),
                    () -> assertEquals(1, PullRequestFlags.flags(change(path), Map.of(), accepted).size(),
                            "an unknown diff should be flagged"));
        }

        @Test
        @DisplayName("covers no file whose diff the operator was not shown")
        void noDiffNoCover() {
            var changes = new FlaggedChanges("abc", flags(change("CLAUDE.md"), Map.of()));

            assertEquals(List.<ProtectedDiffAcceptance>of(), changes.acceptances(),
                    "a flag without a diff should give no cover");
        }

        @Test
        @DisplayName("refuses a flagged file without its path and a cut list with one")
        void flagShape() {
            assertAll("the shape of a flag",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Flag(Reason.INSTRUCTION_FILE, null, null), "a file needs its path"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Flag(Reason.CHANGED_FILES_INCOMPLETE, "a", null), "a cut list has no path"));
        }
    }

    @Nested
    @DisplayName("in their stored file")
    class Stored {

        @Test
        @DisplayName("are read back as they were written, a missing diff included")
        void roundTrip() {
            var changes = new FlaggedChanges(Generators.letterStrings(5, 40).next(), List.of(
                    new Flag(Reason.CHANGED_FILES_INCOMPLETE, null, null),
                    new Flag(Reason.INSTRUCTION_FILE, "CLAUDE.md", null),
                    new Flag(Reason.PROTECTED_PATH, ".envrc", "+a \"quoted\" line\n-b")));

            assertEquals(changes, FlaggedChanges.read(FILE, changes.write()), "the file should be read back equal");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "{\"format_version\":1,\"head_sha\":\"a\",\"flags\":[]}",
                "{\"format_version\":1,\"head_sha\":\"a\"}",
                "{\"format_version\":1,\"head_sha\":\"a\",\"flags\":[],\"more\":1}",
                "{\"format_version\":1,\"head_sha\":\"a\",\"flags\":[{\"reason\":\"other\",\"path\":\"a\",\"diff\":null}]}",
                "{\"format_version\":1,\"head_sha\":\"a\",\"flags\":[{\"reason\":\"protected_path\",\"path\":null,\"diff\":null}]}",
                "{\"format_version\":1,\"head_sha\":\"a\",\"flags\":[{\"reason\":\"protected_path\",\"path\":\"a\",\"diff\":null,\"x\":1}]}",
                "{\"format_version\":2,\"head_sha\":\"a\",\"flags\":[]}"})
        @DisplayName("are refused where the document is not theirs (the wire format is the contract)")
        void refusals(String document) {
            var bytes = document.getBytes(StandardCharsets.UTF_8);

            assertThrows(StoreRefusal.class, () -> FlaggedChanges.read(FILE, bytes),
                    "a document of another shape should be refused");
        }
    }
}
