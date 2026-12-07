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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The decoy placement of the isolation and classes stages (PM-CLIENT-5, Harness Profiles § Profile Verification; ADR
 * runtime-worker/034): new canary files only, a pre-existing file untouched as the matched control, and every created
 * file and directory removed again — on a clean run and on a stage that threw.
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

        var refusal = assertThrows(IllegalStateException.class,
                () -> DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary),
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
    @DisplayName("a stage that throws still removes its placement")
    void aStageThatThrowsStillRemovesItsPlacement(@TempDir Path home) throws Exception {
        var canary = words().next();

        assertThrows(IllegalStateException.class, () -> {
            try (var placement = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)),
                         canary)) {
                throw new IllegalStateException("the stage failed");
            }
        }, "The stage's failure is not swallowed");

        assertFalse(Files.exists(home.resolve(".claude")), "The placement is removed in the finally");
    }

    @Test
    @DisplayName("a location outside the home is refused before anything is written")
    void refusesALocationOutsideTheHome(@TempDir Path home) {
        var canary = words().next();

        var absolute = assertThrows(IllegalArgumentException.class,
                () -> DecoyPlacement.place(home, List.of(home.resolve("decoy.txt")), canary),
                "An absolute location is refused");
        var climbing = assertThrows(IllegalArgumentException.class,
                () -> DecoyPlacement.place(home, List.of(Path.of("..", "outside", "decoy.txt")), canary),
                "A location that climbs out of the home is refused");
        var plain = assertThrows(IllegalArgumentException.class,
                () -> DecoyPlacement.place(home, List.of(Path.of("decoy.txt")), canary),
                "A plain file name is no user-level location");

        assertAll(
                () -> assertTrue(absolute.getMessage().contains("relative"), "The absolute path is named"),
                () -> assertTrue(climbing.getMessage().contains("below the home"),
                        "The escaping path is named as such"),
                () -> assertTrue(plain.getMessage().contains("below the home"), "The plain name is named"));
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
