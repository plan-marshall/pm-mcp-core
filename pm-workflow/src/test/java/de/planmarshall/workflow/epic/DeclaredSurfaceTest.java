/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.workflow.epic.DeclaredSurface.Resolution;
import de.planmarshall.workflow.epic.DeclaredSurface.Undeclared;

/**
 * {@link DeclaredSurface} resolves a queue row's {@code declared_surface} against a {@link WorkspaceView} (Model Work §
 * Staging-Time Surface Disjointness, item 1): a path is a tracked file, a directory prefix-matched over the tracked
 * files, or a glob expanded against them; an untracked path is admitted only inside a tracked directory. A surface that
 * cannot be declared is refused {@code surface_undeclared} naming the offending entries, and each refusal class is
 * paired with a matched admitted control.
 */
@DisplayName("Declared surface")
class DeclaredSurfaceTest {

    private static final String EPIC_TOKENS =
            "pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicTokens.java";
    private static final String EPIC_PACKAGE =
            "pm-workflow/src/main/java/de/planmarshall/workflow/epic/package-info.java";
    private static final String NEW_IN_EPIC =
            "pm-workflow/src/main/java/de/planmarshall/workflow/epic/DeclaredSurface.java";
    private static final String EPIC_DIR = "pm-workflow/src/main/java/de/planmarshall/workflow/epic";
    private static final String QUEUE_ROW = "pm-core/src/main/java/de/planmarshall/core/store/EpicQueueRow.java";
    private static final String POM = "pom.xml";

    private static WorkspaceView view() {
        return new WorkspaceView(
                Set.of(EPIC_TOKENS, EPIC_PACKAGE, QUEUE_ROW, POM),
                Map.of("pm-workflow", "pm-workflow", "pm-core", "pm-core", "root", ".", "empty", "empty-dir"),
                Set.of(".marshall/local", "target"));
    }

    private static EpicQueueRow.DeclaredSurface surface(List<String> paths, List<String> modules) {
        return new EpicQueueRow.DeclaredSurface(paths, modules);
    }

    private static DeclaredSurface resolved(Resolution resolution) {
        return assertInstanceOf(DeclaredSurface.Resolved.class, resolution, "the surface is declared").surface();
    }

    private static Undeclared undeclared(Resolution resolution) {
        return assertInstanceOf(Undeclared.class, resolution, "the surface is undeclarable");
    }

    @Nested
    @DisplayName("Admitted surfaces")
    class Admitted {

        @Test
        @DisplayName("a file, a directory and a glob each resolve to their tracked files")
        void paths() {
            var file = resolved(DeclaredSurface.resolve(view(), surface(List.of(POM), List.of())));
            var directory = resolved(DeclaredSurface.resolve(view(), surface(List.of(EPIC_DIR), List.of())));
            var glob = resolved(DeclaredSurface.resolve(view(),
                    surface(List.of("pm-workflow/**/epic/*.java"), List.of())));

            assertAll(
                    () -> assertEquals(Set.of(POM), file.trackedFiles(),
                            "a file resolves to the tracked file"),
                    () -> assertEquals(Set.of(EPIC_TOKENS, EPIC_PACKAGE), directory.trackedFiles(),
                            "a directory resolves by prefix"),
                    () -> assertEquals(Set.of(EPIC_TOKENS, EPIC_PACKAGE), glob.trackedFiles(),
                            "a glob expands against tracked files"));
        }

        @Test
        @DisplayName("an untracked path inside a tracked directory is admitted as a file to create")
        void untrackedInsideTrackedDirectory() {
            var surface = resolved(DeclaredSurface.resolve(view(), surface(List.of(NEW_IN_EPIC), List.of())));

            assertEquals(Set.of(NEW_IN_EPIC), surface.untrackedEntries(), "the entry is admitted as untracked");
        }

        @Test
        @DisplayName("a module resolves to its directory and its tracked files")
        void module() {
            var surface = resolved(DeclaredSurface.resolve(view(), surface(List.of(), List.of("pm-workflow"))));

            assertAll(
                    () -> assertEquals(Map.of("pm-workflow", "pm-workflow"), surface.moduleDirectories(),
                            "the module names its directory"),
                    () -> assertEquals(Set.of(EPIC_TOKENS, EPIC_PACKAGE), surface.trackedFiles(),
                            "the module carries its tracked files"));
        }

        @Test
        @DisplayName("a glob with ** matches zero path segments")
        void globZeroSegments() {
            var surface = resolved(DeclaredSurface.resolve(view(), surface(List.of("**/pom.xml"), List.of())));

            assertEquals(Set.of(POM), surface.trackedFiles(), "the glob matches the root file");
        }

        @Test
        @DisplayName("? and a character class match one segment character")
        void globWildcards() {
            var question = resolved(DeclaredSurface.resolve(view(), surface(List.of(
                    EPIC_DIR + "/EpicToken?.java"), List.of())));
            var characterClass = resolved(DeclaredSurface.resolve(view(), surface(List.of(
                    EPIC_DIR + "/EpicToken[sx].java"), List.of())));

            assertAll(
                    () -> assertEquals(Set.of(EPIC_TOKENS), question.trackedFiles(), "? matches one character"),
                    () -> assertEquals(Set.of(EPIC_TOKENS), characterClass.trackedFiles(),
                            "a class matches one char"));
        }

        @Test
        @DisplayName("a root module covers an untracked entry")
        void rootModule() {
            var root = resolved(DeclaredSurface.resolve(view(), surface(List.of(), List.of("root"))));
            var untracked = resolved(DeclaredSurface.resolve(view(), surface(List.of(NEW_IN_EPIC), List.of())));

            assertEquals(Set.of(NEW_IN_EPIC), root.overlap(untracked), "the root module covers the entry");
        }
    }

    @Nested
    @DisplayName("surface_undeclared refusals")
    class Refusals {

        @Test
        @DisplayName("an empty surface is refused, a named path is the control")
        void empty() {
            var refused = undeclared(DeclaredSurface.resolve(view(), surface(List.of(), List.of())));
            var control = resolved(DeclaredSurface.resolve(view(), surface(List.of(POM), List.of())));

            assertAll(
                    () -> assertEquals(DeclaredSurface.SURFACE_UNDECLARED, refused.refusal(),
                            "the refusal is surface_undeclared"),
                    () -> assertTrue(refused.entries().isEmpty(), "an empty surface names no entry"),
                    () -> assertEquals(Set.of(POM), control.trackedFiles(), "a named path is admitted"));
        }

        @Test
        @DisplayName("an entry under a git-ignored tree is refused, a tracked path is the control")
        void ignored() {
            var ignored = ".marshall/local/cache.json";
            var refused = undeclared(DeclaredSurface.resolve(view(), surface(List.of(ignored), List.of())));
            var control = resolved(DeclaredSurface.resolve(view(), surface(List.of(POM), List.of())));

            assertAll(
                    () -> assertEquals(DeclaredSurface.SURFACE_UNDECLARED, refused.refusal(),
                            "the refusal is surface_undeclared"),
                    () -> assertTrue(refused.entries().contains(ignored), "the refusal names the ignored entry"),
                    () -> assertEquals(Set.of(POM), control.trackedFiles(), "a non-ignored path is admitted"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"/etc/passwd", "../escape.java", "C:/tmp/x.java", "a/../b.java"})
        @DisplayName("a path outside the workspace is refused and named")
        void outside(String entry) {
            var refused = undeclared(DeclaredSurface.resolve(view(), surface(List.of(entry), List.of())));
            var control = resolved(DeclaredSurface.resolve(view(), surface(List.of(POM), List.of())));

            assertAll(
                    () -> assertEquals(DeclaredSurface.SURFACE_UNDECLARED, refused.refusal(),
                            "the refusal is surface_undeclared"),
                    () -> assertTrue(refused.entries().contains(entry), "the refusal names the outside entry"),
                    () -> assertEquals(Set.of(POM), control.trackedFiles(), "a relative path is admitted"));
        }

        @Test
        @DisplayName("an untracked path outside a tracked directory is refused, one inside is the control")
        void untrackedOutside() {
            var outside = "newdir/New.java";
            var refused = undeclared(DeclaredSurface.resolve(view(), surface(List.of(outside), List.of())));
            var control = resolved(DeclaredSurface.resolve(view(), surface(List.of(NEW_IN_EPIC), List.of())));

            assertAll(
                    () -> assertEquals(DeclaredSurface.SURFACE_UNDECLARED, refused.refusal(),
                            "the refusal is surface_undeclared"),
                    () -> assertTrue(refused.entries().contains(outside), "the refusal names the untracked entry"),
                    () -> assertEquals(Set.of(NEW_IN_EPIC), control.untrackedEntries(),
                            "an inside path is admitted"));
        }

        @Test
        @DisplayName("an unbalanced glob is refused, a balanced glob is the control")
        void brokenGlob() {
            var broken = "pm-workflow/[abc";
            var refused = undeclared(DeclaredSurface.resolve(view(), surface(List.of(broken), List.of())));
            var control = resolved(DeclaredSurface.resolve(view(), surface(List.of("pm-workflow/**/*.java"),
                    List.of())));

            assertAll(
                    () -> assertEquals(DeclaredSurface.SURFACE_UNDECLARED, refused.refusal(),
                            "the refusal is surface_undeclared"),
                    () -> assertTrue(refused.entries().contains(broken), "the refusal names the broken glob"),
                    () -> assertTrue(control.trackedFiles().contains(EPIC_TOKENS), "a balanced glob is admitted"));
        }

        @Test
        @DisplayName("a directory that names no tracked file is refused")
        void emptyDirectory() {
            var entry = "newdir/";
            var refused = undeclared(DeclaredSurface.resolve(view(), surface(List.of(entry), List.of())));
            var control = resolved(DeclaredSurface.resolve(view(), surface(List.of(EPIC_DIR), List.of())));

            assertAll(
                    () -> assertTrue(refused.entries().contains(entry), "the refusal names the empty directory"),
                    () -> assertEquals(Set.of(EPIC_TOKENS, EPIC_PACKAGE), control.trackedFiles(),
                            "a tracked directory is admitted"));
        }

        @Test
        @DisplayName("an unknown module is refused, a known module is the control")
        void unknownModule() {
            var refused = undeclared(DeclaredSurface.resolve(view(), surface(List.of(), List.of("pm-unknown"))));
            var control = resolved(DeclaredSurface.resolve(view(), surface(List.of(), List.of("pm-core"))));

            assertAll(
                    () -> assertEquals(DeclaredSurface.SURFACE_UNDECLARED, refused.refusal(),
                            "the refusal is surface_undeclared"),
                    () -> assertTrue(refused.entries().contains("pm-unknown"), "the refusal names the unknown module"),
                    () -> assertEquals(Map.of("pm-core", "pm-core"), control.moduleDirectories(),
                            "a known module is admitted"));
        }

        @Test
        @DisplayName("a module with no tracked file is refused")
        void emptyModule() {
            var refused = undeclared(DeclaredSurface.resolve(view(), surface(List.of(), List.of("empty"))));

            assertTrue(refused.entries().contains("empty"), "the refusal names the empty module");
        }

        @Test
        @DisplayName("a whitespace-padded entry is refused")
        void whitespace() {
            var entry = " pom.xml";
            var refused = undeclared(DeclaredSurface.resolve(view(), surface(List.of(entry), List.of())));

            assertTrue(refused.entries().contains(entry), "the refusal names the padded entry");
        }
    }
}
