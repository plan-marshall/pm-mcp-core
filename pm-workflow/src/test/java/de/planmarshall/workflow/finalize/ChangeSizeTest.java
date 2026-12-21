/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The writer of the change-size capture (Store Schemas, The Size of a Plan's Change): the parse of a
 * {@code git diff --numstat -M} output into the size, the head rule, and the update of {@code realized_state} that leaves
 * the capture's own members as they are.
 * <p>
 * The fixture repository of {@link GitFixture} is created in a scratch directory and measured by git itself, so the
 * numbers the writer reports are compared with the ones git prints for the same tree. The writer's own class reads no
 * git; only this test runs the {@code git} job whose output a caller would hand over.
 */
@EnableGeneratorController
@DisplayName("ChangeSize")
class ChangeSizeTest {

    @Nested
    @DisplayName("the numstat parse")
    class Parse {

        @Test
        @DisplayName("sums an added, a deleted and a renamed file")
        void sumsAddedDeletedAndRenamed() {
            var added = Generators.integers(1, 400).next();
            var removed = Generators.integers(1, 400).next();
            var deleted = Generators.integers(1, 400).next();
            var numstat = row(added, removed, WorkflowGenerators.identifiers(3, 10).next() + ".java") + row(0, 0,
                    WorkflowGenerators.identifiers(3, 10).next() + ".md") + row(0, deleted,
                    WorkflowGenerators.identifiers(3, 10).next() + ".txt");

            var size = ChangeSize.fromNumstat(numstat, aCommit());

            assertAll(
                    () -> assertEquals(3, size.filesTotal(), "the three lines are three files"),
                    () -> assertEquals(added, size.insertionsTotal(), "the insertions are the parsed sum"),
                    () -> assertEquals(removed + deleted, size.deletionsTotal(), "the deletions are the parsed sum"),
                    () -> assertTrue(size.measured(), "a parsed size is a measurement"));
        }

        @Test
        @DisplayName("counts a binary file as one file and adds no lines")
        void countsABinaryFileWithoutLines() {
            var added = Generators.integers(1, 400).next();
            var numstat = row(added, 0, WorkflowGenerators.identifiers(3, 10).next() + ".java")
                    + "-\t-\t" + WorkflowGenerators.identifiers(3, 10).next() + ".png\n";

            var size = ChangeSize.fromNumstat(numstat, aCommit());

            assertAll(
                    () -> assertEquals(2, size.filesTotal(), "the binary file counts as a file"),
                    () -> assertEquals(added, size.insertionsTotal(), "the binary file adds no lines"),
                    () -> assertEquals(0, size.deletionsTotal(), "the binary file deletes no lines"));
        }

        @Test
        @DisplayName("reads a CRLF output like an LF one")
        void readsCrLf() {
            var added = Generators.integers(1, 400).next();
            var path = WorkflowGenerators.identifiers(3, 10).next() + ".java";
            var head = aCommit();

            var lf = ChangeSize.fromNumstat(row(added, 1, path), head);
            var crlf = ChangeSize.fromNumstat(row(added, 1, path).replace("\n", "\r\n"), head);

            assertEquals(lf, crlf, "the CRLF twin carries the same size");
        }

        @Test
        @DisplayName("counts an empty diff as a measured zero, never as absent")
        void countsAnEmptyDiffAsMeasuredZero() {
            var size = ChangeSize.fromNumstat("", aCommit());

            assertAll(
                    () -> assertEquals(0, size.filesTotal(), "an empty diff measures zero files"),
                    () -> assertEquals(0, size.insertionsTotal(), "an empty diff measures no insertion"),
                    () -> assertEquals(0, size.deletionsTotal(), "an empty diff measures no deletion"),
                    () -> assertTrue(size.measured(), "the zero is a measurement, not an absence"));
        }

        @Test
        @DisplayName("refuses a line that is not a numstat line")
        void refusesANonNumstatLine() {
            var line = WorkflowGenerators.identifiers(3, 10).next() + ".java";

            assertThrows(IllegalArgumentException.class, () -> parse(line),
                    "a path without the two counts is refused");
        }

        @Test
        @DisplayName("refuses a half binary line")
        void refusesAHalfBinaryLine() {
            var line = row(1, 0, WorkflowGenerators.identifiers(3, 10).next() + ".png").replace("1\t", "-\t");

            assertThrows(IllegalArgumentException.class, () -> parse(line),
                    "one binary column without the other is refused");
        }

        @Test
        @DisplayName("refuses a count that is not a number")
        void refusesANonNumericCount() {
            var line = row(1, 0, WorkflowGenerators.identifiers(3, 10).next() + ".java").replace("1\t", "x\t");

            assertThrows(IllegalArgumentException.class, () -> parse(line),
                    "a word in a count column is refused");
        }

        @Test
        @DisplayName("refuses a negative count")
        void refusesANegativeCount() {
            var line = row(-1, 0, WorkflowGenerators.identifiers(3, 10).next() + ".java");

            assertThrows(IllegalArgumentException.class, () -> parse(line),
                    "a negative count is refused");
        }

        @Test
        @DisplayName("refuses a head that is not a full commit name")
        void refusesAShortHead() {
            var head = WorkflowGenerators.identifiers(7, 7).next();

            assertThrows(IllegalArgumentException.class, () -> ChangeSize.fromNumstat("", head),
                    "a head that is not forty hex digits is refused");
        }
    }

    @Nested
    @DisplayName("the size value")
    class Value {

        @Test
        @DisplayName("carries no size while the state is not measured")
        void unmeasuredCarriesNoSize() {
            var size = ChangeSize.unmeasured();

            assertAll(
                    () -> assertNull(size.head(), "an absent size has no head"),
                    () -> assertNull(size.filesTotal(), "an absent size has no file count"),
                    () -> assertNull(size.insertionsTotal(), "an absent size has no insertions"),
                    () -> assertNull(size.deletionsTotal(), "an absent size has no deletions"),
                    () -> assertFalse(size.measured(), "an absent size is not a measurement"));
        }

        @Test
        @DisplayName("refuses a size that is only partly present")
        void refusesAPartialSize() {
            var head = aCommit();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ChangeSize(head, 1, null, 2), "a partial size is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> loneHead(head), "a lone head is refused"));
        }

        @Test
        @DisplayName("refuses a negative total")
        void refusesANegativeTotal() {
            var head = aCommit();

            assertThrows(IllegalArgumentException.class, () -> new ChangeSize(head, -1, 0, 0),
                    "a negative file count is refused");
        }
    }

    @Nested
    @DisplayName("the realized_state update")
    class Update {

        @Test
        @DisplayName("writes the four members and leaves the capture's members alone")
        void keepsTheCaptureMembers() {
            var captured = capturedState();
            var size = new ChangeSize(aCommit(), 4, 12, 3);

            var updated = size.applyTo(captured);

            assertAll(
                    () -> assertEquals(captured.cause(), updated.cause(),
                            "the cause is left as captured"),
                    () -> assertEquals(captured.baseRef(), updated.baseRef(),
                            "the base reference is left as captured"),
                    () -> assertEquals(captured.baseCommitsBehind(), updated.baseCommitsBehind(),
                            "the commits behind are left as captured"),
                    () -> assertEquals(captured.capturedAt(), updated.capturedAt(),
                            "the capture instant is left as captured"),
                    () -> assertEquals(captured.state(), updated.state(),
                            "the state is left as captured"),
                    () -> assertEquals(size.head(), updated.head(),
                            "the head is the measured commit"),
                    () -> assertEquals(4, updated.filesTotal(),
                            "the file count is written"),
                    () -> assertEquals(12, updated.insertionsTotal(),
                            "the insertions are written"),
                    () -> assertEquals(3, updated.deletionsTotal(),
                            "the deletions are written"));
        }

        @Test
        @DisplayName("writes no size for unresolved and not_captured")
        void writesNoSizeForAnUnmeasuredState() {
            for (var state : List.of(ReferencesRecord.RealizedState.unresolvedPending(),
                    ReferencesRecord.RealizedState.notCaptured())) {
                var updated = ChangeSize.unmeasured().applyTo(state);

                assertAll(
                        () -> assertNull(updated.head(), "the head stays absent"),
                        () -> assertNull(updated.filesTotal(), "the files stay absent"),
                        () -> assertNull(updated.insertionsTotal(), "the insertions stay absent"),
                        () -> assertNull(updated.deletionsTotal(), "the deletions stay absent"));
            }
        }

        @Test
        @DisplayName("replaces a size an earlier capture wrote")
        void replacesAnEarlierSize() {
            var earlier = capturedState();
            var earlierSize = new ChangeSize(aCommit(), 9, 30, 10);
            earlier = earlierSize.applyTo(earlier);
            var size = new ChangeSize(aCommit(), 1, 1, 1);

            var updated = size.applyTo(earlier);

            assertEquals(List.of(1, 1, 1), List.of(updated.filesTotal(),
                            updated.insertionsTotal(), updated.deletionsTotal()),
                    "the new size replaces the earlier one");
        }

        @Test
        @DisplayName("refuses a measured size written into an unmeasured state")
        void refusesAMeasuredSizeForAnUnmeasuredState() {
            var size = new ChangeSize(aCommit(), 1, 1, 1);
            var state = ReferencesRecord.RealizedState.notCaptured();

            assertThrows(IllegalArgumentException.class, () -> size.applyTo(state),
                    "a measured size needs the measured state");
        }

        @Test
        @DisplayName("refuses an absent size written into the measured state")
        void refusesAnAbsentSizeForTheMeasuredState() {
            var state = capturedState();

            assertThrows(IllegalArgumentException.class, () -> ChangeSize.unmeasured().applyTo(state),
                    "the measured state carries a size");
        }

        @Test
        @DisplayName("refuses null instead of returning an update")
        void refusesNullState() {
            assertThrows(NullPointerException.class, () -> ChangeSize.unmeasured().applyTo(null),
                    "a null realized state is refused");
        }
    }

    @Nested
    @DisplayName("the git fixture")
    class GitFixture {

        @TempDir
        Path repository;

        private String keep;

        @Test
        @DisplayName("equals the numbers git prints for the same repository")
        void equalsTheNumbersGitPrints() throws Exception {
            var base = commitBase();
            commitChange();

            var head = gitOutput("rev-parse", "HEAD").trim();
            var numstat = gitOutput("diff", "--numstat", "-M", base + "..." + head);
            var shortstat = gitOutput("diff", "--shortstat", "-M", base + "..." + head);
            var files = shortstat(shortstat, "files changed");
            var insertions = shortstat(shortstat, "insertions(+)");
            var deletions = shortstat(shortstat, "deletions(-)");

            var size = ChangeSize.fromNumstat(numstat, head);

            assertAll(
                    () -> assertEquals(List.of(5, 3, 2), List.of(files, insertions, deletions),
                            "the fixture changes five files by three lines"),
                    () -> assertEquals(files, size.filesTotal(), "the files equal the shortstat count"),
                    () -> assertEquals(insertions, size.insertionsTotal(),
                            "the insertions equal the shortstat count"),
                    () -> assertEquals(deletions, size.deletionsTotal(),
                            "the deletions equal the shortstat count"),
                    () -> assertEquals(head, size.head(), "the measured commit is the fixture head"),
                    () -> assertEquals(5, numstat.lines().filter(line -> !line.isEmpty()).count(),
                            "the numstat names the five files"),
                    () -> assertTrue(numstat.contains("-\t-"), "the fixture holds a binary file"));
        }

        /** @return the base commit of the fixture repository */
        private String commitBase() throws IOException {
            git("init", "-q", "-b", "main", ".");
            keep = text(2);
            Files.writeString(repository.resolve("keep.txt"), keep, UTF_8);
            Files.writeString(repository.resolve("gone.txt"), text(2), UTF_8);
            Files.writeString(repository.resolve("renamed.txt"), text(2), UTF_8);
            git("add", "-A");
            git("-c", "user.name=Fixture", "-c", "user.email=fixture@example.org", "-c", "commit.gpgSign=false",
                    "commit", "-q", "-m", "base");
            return gitOutput("rev-parse", "HEAD").trim();
        }

        private void commitChange() throws IOException {
            Files.writeString(repository.resolve("keep.txt"), keep + text(1), UTF_8);
            Files.delete(repository.resolve("gone.txt"));
            git("mv", "renamed.txt", "renamed-new.txt");
            Files.writeString(repository.resolve("added.txt"), text(2), UTF_8);
            Files.write(repository.resolve("picture.png"), new byte[]{0, 1, 2, 3, 4, 5, (byte) 0x80, (byte) 0xff});
            git("add", "-A");
            git("-c", "user.name=Fixture", "-c", "user.email=fixture@example.org", "-c", "commit.gpgSign=false",
                    "commit", "-q", "-m", "change");
        }

        private String gitOutput(String... arguments) {
            var command = new ArrayList<String>();
            command.add("git");
            command.addAll(List.of(arguments));
            var builder = new ProcessBuilder(command).directory(repository.toFile());
            builder.redirectErrorStream(true);
            // The fixture is isolated from the developer's configuration: a signing key or a system policy is no input.
            builder.environment().put("GIT_CONFIG_NOSYSTEM", "1");
            builder.environment().put("GIT_CONFIG_GLOBAL", repository.resolve("gitconfig-none").toString());
            try {
                var process = builder.start();
                var output = new String(process.getInputStream().readAllBytes(), UTF_8);
                var exit = process.waitFor();
                if (exit != 0) {
                    throw new IllegalStateException("git exited with " + exit + ": " + output);
                }
                return output;
            } catch (IOException exception) {
                throw new UncheckedIOException("cannot run git in the scratch directory", exception);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted while running git", exception);
            }
        }

        private void git(String... arguments) {
            gitOutput(arguments);
        }
    }

    private static int shortstat(String text, String kind) {
        for (var part : text.trim().split(", ")) {
            if (part.contains(kind)) {
                return Integer.parseInt(part.substring(0, part.indexOf(' ')));
            }
        }
        return 0;
    }

    private static ChangeSize parse(String numstat) {
        return ChangeSize.fromNumstat(numstat, aCommit());
    }

    private static ChangeSize loneHead(String head) {
        return ChangeSize.builder().head(head).build();
    }

    private static ReferencesRecord.RealizedState capturedState() {
        return ReferencesRecord.RealizedState.builder()
                .state(ReferencesRecord.State.MEASURED)
                .baseRef(aCommit())
                .baseCommitsBehind(Generators.integers(0, 40).next())
                .capturedAt(Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next()))
                .build();
    }

    private static String row(int added, int removed, String path) {
        return added + "\t" + removed + "\t" + path + "\n";
    }

    /** @return a full commit name, the schema's forty lowercase hex digits */
    private static String aCommit() {
        var text = new StringBuilder(40);
        for (var index = 0; index < 40; index++) {
            text.append(Character.forDigit(Generators.integers(0, 15).next(), 16));
        }
        return text.toString();
    }

    private static String text(int lines) {
        var text = new StringBuilder();
        for (var index = 0; index < lines; index++) {
            text.append(Generators.letterStrings(1, 12).next()).append('\n');
        }
        return text.toString();
    }
}
