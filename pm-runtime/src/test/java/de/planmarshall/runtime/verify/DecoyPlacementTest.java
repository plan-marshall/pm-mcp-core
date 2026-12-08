/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The decoy placement of the isolation and classes stages (PM-CLIENT-5, Harness Profiles § Profile Verification; ADR
 * runtime-worker/034): new canary-named files only, a pre-existing file untouched as the matched control, and every
 * created file and directory removed again — on a clean run and on a stage that threw.
 * <p>
 * Contract literals that stay: the decoy directory prefix and the layout path of the {@code claude} lookup. The canary
 * and the directory names are generated.
 */
@EnableGeneratorController
@DisplayName("The decoy placement")
class DecoyPlacementTest {

    private static final String CONTROL_CONTENT = "pm-probe-control";

    @Test
    @DisplayName("the placement writes and removes only its own files beside an untouched control")
    void placesAndRemovesBesideAnUntouchedControl(@TempDir Path home) throws Exception {
        var control = Files.createDirectories(home.resolve(".claude"));
        var existing = Files.writeString(control.resolve("CLAUDE.md"), CONTROL_CONTENT);
        var canary = words().next();

        try (var placement = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary)) {
            var decoy = placement.files().getFirst();
            assertAll(
                    () -> assertTrue(Files.exists(decoy), "The decoy file exists while the stage runs"),
                    () -> assertEquals(1, placement.files().size(), "One decoy file was written"),
                    () -> assertEquals(canary, Files.readString(decoy), "The decoy carries the canary"),
                    () -> assertEquals(CONTROL_CONTENT, Files.readString(existing),
                            "The pre-existing file is never touched"));
        }

        assertAll(
                () -> assertFalse(Files.exists(home.resolve(".claude").resolve("skills")),
                        "The directory the placement created is removed"),
                () -> assertEquals(CONTROL_CONTENT, Files.readString(existing),
                        "The pre-existing file survives the removal"),
                () -> assertTrue(Files.isDirectory(existing.getParent()),
                        "A directory the placement did not create stays"));
    }

    @Test
    @DisplayName("a placement that would overwrite an existing file is refused and writes nothing")
    void refusesToOverwriteAnExistingFile(@TempDir Path home) throws Exception {
        var canary = words().next();
        var target = home.resolve(DecoyPlacement.Layouts.claudeSkill(canary));
        Files.createDirectories(target.getParent());
        Files.writeString(target, CONTROL_CONTENT);
        var layout = List.of(DecoyPlacement.Layouts.claudeSkill(canary));

        var refusal = assertThrows(IllegalStateException.class,
                () -> DecoyPlacement.place(home, layout, canary),
                "An existing file is never overwritten");

        long written;
        try (var paths = Files.walk(home.resolve(".claude").resolve("skills"))) {
            written = paths.filter(Files::isRegularFile).count();
        }
        var writtenFiles = written;

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("overwrite"), "The refusal names the overwrite"),
                () -> assertEquals(CONTROL_CONTENT, Files.readString(target), "The existing file is unchanged"),
                () -> assertEquals(1, writtenFiles, "Nothing of the refused placement was written"));
    }

    @Test
    @DisplayName("a location without a canary-named component is refused and writes nothing")
    void refusesALocationThatIsNotCanaryNamed(@TempDir Path home) {
        var canary = words().next();
        var layout = List.of(Path.of(".claude", "settings.json"));

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> DecoyPlacement.place(home, layout, canary),
                "An unused settings file is no canary decoy");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("canary-named"), "The refusal names the canary"),
                () -> assertFalse(Files.exists(home.resolve(".claude")),
                        "Nothing of the refused placement was written"));
    }

    @Test
    @DisplayName("a dangling symlink at the target is refused and left in place")
    void refusesADanglingSymlinkWithoutRemovingIt(@TempDir Path home) throws Exception {
        var canary = words().next();
        var target = home.resolve(DecoyPlacement.Layouts.claudeSkill(canary));
        Files.createDirectories(target.getParent());
        Files.createSymbolicLink(target, home.resolve(words().next()));
        var layout = List.of(DecoyPlacement.Layouts.claudeSkill(canary));

        var refusal = assertThrows(IllegalStateException.class,
                () -> DecoyPlacement.place(home, layout, canary),
                "A dangling symlink is an existing entry");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("overwrite"),
                        "The refusal names the existing entry"),
                () -> assertTrue(Files.isSymbolicLink(target),
                        "The link the operator made survives the refusal"));
    }

    @Test
    @DisplayName("a linked ancestor is refused before a directory is created outside the home")
    void refusesALinkedAncestorBeforeCreatingAnything(@TempDir Path home, @TempDir Path outside) throws Exception {
        var canary = words().next();
        Files.createSymbolicLink(home.resolve("linked"), outside);
        var layout = List.of(Path.of("linked", "new", DecoyPlacement.CANARY_PREFIX + canary, "decoy.txt"));

        var refusal = assertThrows(IllegalStateException.class,
                () -> DecoyPlacement.place(home, layout, canary),
                "A linked ancestor leaves the home");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("leaves the home"),
                        "The refusal names the escape"),
                () -> assertFalse(Files.exists(outside.resolve("new")),
                        "No directory was created outside the home"));
    }

    @Test
    @DisplayName("the cleanup removes a directory behind an in-home link in creation order")
    void removesDirectoriesBehindAnInHomeLink(@TempDir Path home) throws IOException {
        var canary = words().next();
        var marker = DecoyPlacement.CANARY_PREFIX + canary;
        var deep = home.resolve(Path.of("a", "b", "c", "d", "e", "f"));
        Files.createDirectories(deep);
        Files.createSymbolicLink(home.resolve("alias"), deep);
        var layout = List.of(Path.of("a", "b", "c", "d", "e", "f", "new", marker, "first.txt"),
                Path.of("alias", "new", "child", marker, "second.txt"));

        try (var placement = DecoyPlacement.place(home, layout, canary)) {
            assertEquals(2, placement.files().size(), "Both decoys were placed");
        }

        assertAll(
                () -> assertFalse(Files.exists(deep.resolve("new")),
                        "The first tree is removed although its depth is the shallower one"),
                () -> assertTrue(Files.isSymbolicLink(home.resolve("alias")),
                        "The operator's link is not touched"));
    }

    @Test
    @DisplayName("a stage that throws still removes its placement")
    void aStageThatThrowsStillRemovesItsPlacement(@TempDir Path home) {
        var canary = words().next();
        var layout = List.of(DecoyPlacement.Layouts.claudeSkill(canary));

        assertThrows(IllegalStateException.class, () -> placeThenThrow(home, layout, canary),
                "The stage's failure is not swallowed");

        assertFalse(Files.exists(home.resolve(".claude")), "The placement is removed in the finally");
    }

    /** Runs one placement as a stage would and throws, so the placement's own close is the only cleanup. */
    private static void placeThenThrow(Path home, List<Path> layout, String canary) throws IOException {
        try (var _ = DecoyPlacement.place(home, layout, canary)) {
            throw new IllegalStateException("the stage failed");
        }
    }

    @Test
    @DisplayName("a location outside the home is refused before anything is written")
    void refusesALocationOutsideTheHome(@TempDir Path home) {
        var canary = words().next();
        var absolute = List.of(home.resolve("decoy.txt"));
        var climbing = List.of(Path.of("..", "outside", "decoy.txt"));
        var plain = List.of(Path.of("decoy.txt"));

        var absoluteRefusal = assertThrows(IllegalArgumentException.class,
                () -> DecoyPlacement.place(home, absolute, canary),
                "An absolute location is refused");
        var climbingRefusal = assertThrows(IllegalArgumentException.class,
                () -> DecoyPlacement.place(home, climbing, canary),
                "A location that climbs out of the home is refused");
        var plainRefusal = assertThrows(IllegalArgumentException.class,
                () -> DecoyPlacement.place(home, plain, canary),
                "A plain file name is no user-level location");

        assertAll(
                () -> assertTrue(absoluteRefusal.getMessage().contains("relative"), "The absolute path is named"),
                () -> assertTrue(climbingRefusal.getMessage().contains("below the home"),
                        "The escaping path is named as such"),
                () -> assertTrue(plainRefusal.getMessage().contains("below the home"), "The plain name is named"));
    }

    @Test
    @DisplayName("an unbounded canary is refused")
    void refusesAnUnboundedCanary(@TempDir Path home) {
        var overLong = "c".repeat(DecoyPlacement.MAX_CANARY + 1);
        var layout = List.of(DecoyPlacement.Layouts.claudeSkill("x"));

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> DecoyPlacement.place(home, layout, " "), "A blank canary is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> DecoyPlacement.place(home, layout, overLong), "An over-long canary is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> DecoyPlacement.place(home, layout, "canary\u0001name"),
                        "A canary with a control character is refused"));
    }
}
