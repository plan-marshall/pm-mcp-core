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

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.canaries;
import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The decoy placement of the isolation and classes stages (PM-CLIENT-5, Harness Profiles § Profile Verification; ADR
 * runtime-worker/034): new canary-named files only, a pre-existing file untouched as the matched control, and every
 * created file and directory removed again — on a clean run and on a stage that threw. A killed placement leaves a
 * manifest the next placement sweeps, removing only the canary files it names and nothing that changed.
 * <p>
 * Contract literals that stay: the decoy directory prefix, the layout path of the {@code claude} lookup and the
 * manifest's own record format of ADR runtime-worker/034 (the crash fixture writes it). The canary and the directory
 * names are generated.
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
        var canary = canaries().next();

        try (var placement = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary,
                     manifest(home))) {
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
        var canary = canaries().next();
        var target = home.resolve(DecoyPlacement.Layouts.claudeSkill(canary));
        Files.createDirectories(target.getParent());
        Files.writeString(target, CONTROL_CONTENT);
        var layout = List.of(DecoyPlacement.Layouts.claudeSkill(canary));
        var manifest = manifest(home);

        var refusal = assertThrows(IllegalStateException.class,
                () -> DecoyPlacement.place(home, layout, canary, manifest),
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
        var canary = canaries().next();
        var layout = List.of(Path.of(".claude", "settings.json"));
        var manifest = manifest(home);

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> DecoyPlacement.place(home, layout, canary, manifest),
                "An unused settings file is no canary decoy");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("canary-named"), "The refusal names the canary"),
                () -> assertFalse(Files.exists(home.resolve(".claude")),
                        "Nothing of the refused placement was written"));
    }

    @Test
    @DisplayName("a dangling symlink at the target is refused and left in place")
    void refusesADanglingSymlinkWithoutRemovingIt(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        var target = home.resolve(DecoyPlacement.Layouts.claudeSkill(canary));
        Files.createDirectories(target.getParent());
        Files.createSymbolicLink(target, home.resolve(words().next()));
        var layout = List.of(DecoyPlacement.Layouts.claudeSkill(canary));
        var manifest = manifest(home);

        var refusal = assertThrows(IllegalStateException.class,
                () -> DecoyPlacement.place(home, layout, canary, manifest),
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
        var canary = canaries().next();
        Files.createSymbolicLink(home.resolve("linked"), outside);
        var layout = List.of(Path.of("linked", "new", DecoyPlacement.CANARY_PREFIX + canary, "decoy.txt"));
        var manifest = manifest(home);

        var refusal = assertThrows(IllegalStateException.class,
                () -> DecoyPlacement.place(home, layout, canary, manifest),
                "A linked ancestor leaves the home");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("leaves the home"),
                        "The refusal names the escape"),
                () -> assertFalse(Files.exists(outside.resolve("new")),
                        "No directory was created outside the home"));
    }

    @Test
    @DisplayName("the cleanup removes a directory behind an in-home link in creation order")
    void removesDirectoriesBehindAnInHomeLink(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        var marker = DecoyPlacement.CANARY_PREFIX + canary;
        var deep = home.resolve(Path.of("a", "b", "c", "d", "e", "f"));
        Files.createDirectories(deep);
        Files.createSymbolicLink(home.resolve("alias"), deep);
        var layout = List.of(Path.of("a", "b", "c", "d", "e", "f", "new", marker, "first.txt"),
                Path.of("alias", "new", "child", marker, "second.txt"));

        try (var placement = DecoyPlacement.place(home, layout, canary, manifest(home))) {
            assertEquals(2, placement.files().size(), "Both decoys were placed");
        }

        assertAll(
                () -> assertFalse(Files.exists(deep.resolve("new")),
                        "The first tree is removed despite its shallower depth"),
                () -> assertTrue(Files.isSymbolicLink(home.resolve("alias")),
                        "The operator's link is not touched"));
    }

    @Test
    @DisplayName("a stage that throws still removes its placement")
    void aStageThatThrowsStillRemovesItsPlacement(@TempDir Path home) {
        var canary = canaries().next();
        var layout = List.of(DecoyPlacement.Layouts.claudeSkill(canary));

        assertThrows(IllegalStateException.class, () -> placeThenThrow(home, layout, canary),
                "The stage's failure is not swallowed");

        assertFalse(Files.exists(home.resolve(".claude")), "The placement is removed in the finally");
    }

    /** Runs one placement as a stage would and throws, so the placement's own close is the only cleanup. */
    private static void placeThenThrow(Path home, List<Path> layout, String canary) throws IOException {
        try (var _ = DecoyPlacement.place(home, layout, canary, manifest(home))) {
            throw new IllegalStateException("the stage failed");
        }
    }

    @Test
    @DisplayName("a location outside the home is refused before anything is written")
    void refusesALocationOutsideTheHome(@TempDir Path home) {
        var canary = canaries().next();
        var absolute = List.of(home.resolve("decoy.txt"));
        var climbing = List.of(Path.of("..", "outside", "decoy.txt"));
        var plain = List.of(Path.of("decoy.txt"));
        var manifest = manifest(home);

        var absoluteRefusal = assertThrows(IllegalArgumentException.class,
                () -> DecoyPlacement.place(home, absolute, canary, manifest),
                "An absolute location is refused");
        var climbingRefusal = assertThrows(IllegalArgumentException.class,
                () -> DecoyPlacement.place(home, climbing, canary, manifest),
                "A location that climbs out of the home is refused");
        var plainRefusal = assertThrows(IllegalArgumentException.class,
                () -> DecoyPlacement.place(home, plain, canary, manifest),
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
        var manifest = manifest(home);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> DecoyPlacement.place(home, layout, " ", manifest), "A blank canary is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> DecoyPlacement.place(home, layout, overLong, manifest),
                        "An over-long canary is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> DecoyPlacement.place(home, layout, "canary\u0001name", manifest),
                        "A canary with a control character is refused"));
    }

    @Test
    @DisplayName("a manifest inside the home is refused")
    void refusesAManifestInsideTheHome(@TempDir Path home) {
        var canary = canaries().next();
        var layout = List.of(DecoyPlacement.Layouts.claudeSkill(canary));
        var manifest = home.resolve("manifest");

        assertThrows(IllegalArgumentException.class,
                () -> DecoyPlacement.place(home, layout, canary, manifest),
                "The manifest never lies in the home beside the decoys");
    }

    @Test
    @DisplayName("a second placement over a live manifest is refused and the live file survives")
    void aSecondPlacementOverALiveManifestIsRefused(@TempDir Path home) throws Exception {
        var manifest = manifest(home);
        var canary = canaries().next();
        var placement = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary,
                manifest);
        var decoy = placement.files().getFirst();
        var nextCanary = canaries().next();
        try {
            var refusal = assertThrows(IllegalStateException.class,
                    () -> DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(nextCanary)),
                            nextCanary, manifest),
                    "A live manifest refuses a second placement");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains("in use"),
                            "The refusal names the live manifest"),
                    () -> assertTrue(Files.exists(decoy), "The live placement's file survives the refusal"),
                    () -> assertEquals(canary, Files.readString(decoy), "The live decoy keeps its canary"));
        } finally {
            placement.close();
        }
    }

    @Test
    @DisplayName("an explicit sweep over a live manifest is refused and the live file survives")
    void anExplicitSweepOverALiveManifestIsRefused(@TempDir Path home) throws Exception {
        var manifest = manifest(home);
        var canary = canaries().next();
        var placement = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary,
                manifest);
        var decoy = placement.files().getFirst();
        try {
            var refusal = assertThrows(IllegalStateException.class,
                    () -> DecoyPlacement.sweep(manifest, home),
                    "A live manifest refuses an explicit sweep");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains("in use"),
                            "The refusal names the live manifest"),
                    () -> assertTrue(Files.exists(decoy), "The live placement's file survives the refusal"));
        } finally {
            placement.close();
        }
    }

    @Test
    @DisplayName("the next placement removes only the killed manifest's canary file")
    void recoversAKilledPlacementAndLeavesTheControlsUntouched(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        var killed = Path.of(".claude", "skills", DecoyPlacement.CANARY_PREFIX + canary, "SKILL.md");
        var manifest = killedPlacement(home, canary, killed);
        var decoy = home.resolve(killed);
        var existing = Files.writeString(home.resolve(".claude").resolve("CLAUDE.md"), CONTROL_CONTENT);
        var unnamed = Files.writeString(home.resolve("unnamed.txt"), CONTROL_CONTENT);

        var nextCanary = canaries().next();
        try (var _ = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(nextCanary)), nextCanary,
                     manifest)) {
            assertAll(
                    () -> assertFalse(Files.exists(decoy), "The killed placement's canary file is removed"),
                    () -> assertFalse(Files.exists(decoy.getParent()),
                            "The killed placement's canary directory is removed too"),
                    () -> assertEquals(CONTROL_CONTENT, Files.readString(existing),
                            "The pre-existing file is untouched"),
                    () -> assertEquals(CONTROL_CONTENT, Files.readString(unnamed),
                            "A file the manifest does not name is untouched"));
        }
    }

    @Test
    @DisplayName("a changed canary file is never removed")
    void aChangedCanaryFileIsNeverRemoved(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        var relative = Path.of(".claude", "skills", DecoyPlacement.CANARY_PREFIX + canary, "SKILL.md");
        var manifest = killedPlacement(home, canary, relative);
        var decoy = home.resolve(relative);
        var changed = canaries().next();
        Files.writeString(decoy, changed);

        DecoyPlacement.sweep(manifest, home);

        assertAll(
                () -> assertTrue(Files.exists(decoy), "A changed file is never removed"),
                () -> assertEquals(changed, Files.readString(decoy), "The changed content is left as it is"));
    }

    @Test
    @DisplayName("an empty canary file a killed creation left is recovered")
    void recoversAnInterruptedCreation(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        var relative = Path.of(".claude", "skills", DecoyPlacement.CANARY_PREFIX + canary, "SKILL.md");
        var manifest = killedPlacement(home, canary, relative);
        var decoy = home.resolve(relative);
        Files.writeString(decoy, "");

        DecoyPlacement.sweep(manifest, home);

        assertFalse(Files.exists(decoy), "An empty canary file is recovered");
    }

    @Test
    @DisplayName("a manifest that is a symbolic link is refused")
    void refusesALinkedManifest(@TempDir Path home, @TempDir Path outside) throws Exception {
        var canary = canaries().next();
        var realManifest = Files.writeString(outside.resolve("manifest"), "dir\t" + home.resolve("x") + "\n");
        var linked = home.resolveSibling(home.getFileName() + "-linked-manifest");
        Files.createSymbolicLink(linked, realManifest);
        var layout = List.of(DecoyPlacement.Layouts.claudeSkill(canary));

        assertThrows(IllegalArgumentException.class,
                () -> DecoyPlacement.place(home, layout, canary, linked),
                "A linked manifest is refused");
    }

    @Test
    @DisplayName("an explicit sweep removes the manifest's canary files")
    void anExplicitSweepRemovesTheManifestFiles(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        var relative = Path.of(".claude", "skills", DecoyPlacement.CANARY_PREFIX + canary, "SKILL.md");
        var manifest = killedPlacement(home, canary, relative);
        var decoy = home.resolve(relative);

        DecoyPlacement.sweep(manifest, home);

        assertAll(
                () -> assertFalse(Files.exists(decoy), "The sweep removes the manifest's canary file"),
                () -> assertFalse(Files.exists(manifest), "The manifest is empty after the sweep"));
    }

    @Test
    @DisplayName("an entry outside the home is never removed, even when it resolves inside")
    void anEntryOutsideTheHomeIsNeverRemoved(@TempDir Path home, @TempDir Path outside) throws Exception {
        var canary = canaries().next();
        var real = Files.createDirectories(home.resolve("real").resolve(DecoyPlacement.CANARY_PREFIX + canary));
        Files.createSymbolicLink(outside.resolve("alias"), home.resolve("real"));
        var forged = outside.resolve("alias").resolve(DecoyPlacement.CANARY_PREFIX + canary).resolve("forged.txt");
        Files.writeString(forged, canary);
        var control = real.resolve("control.txt");
        Files.writeString(control, canary);
        var manifest = manifest(home);
        crashManifest(manifest, canary, List.of(forged, control), List.of());

        DecoyPlacement.sweep(manifest, home);

        assertAll(
                () -> assertTrue(Files.exists(forged), "A forged entry outside the home is never removed"),
                () -> assertEquals(canary, Files.readString(forged), "The forged file is left unchanged"),
                () -> assertFalse(Files.exists(control), "The matched control inside the home is removed"));
    }

    @Test
    @DisplayName("an in-home symlink retargeted outside the home is never followed")
    void anInHomeSymlinkRetargetedOutsideTheHomeIsNeverRemoved(@TempDir Path home, @TempDir Path outside)
            throws Exception {
        var canary = canaries().next();
        Files.createSymbolicLink(home.resolve("alias"), outside);
        var foreign = Files.createDirectories(outside.resolve(DecoyPlacement.CANARY_PREFIX + canary));
        var retargeted = foreign.resolve("retargeted.txt");
        Files.writeString(retargeted, canary);
        var controlDir = Files.createDirectories(home.resolve(DecoyPlacement.CANARY_PREFIX + canary));
        var control = controlDir.resolve("control.txt");
        Files.writeString(control, canary);
        var manifest = manifest(home);
        crashManifest(manifest, canary, List.of(home.resolve("alias").resolve(DecoyPlacement.CANARY_PREFIX + canary)
                .resolve("retargeted.txt"), control), List.of());

        DecoyPlacement.sweep(manifest, home);

        assertAll(
                () -> assertTrue(Files.exists(retargeted), "A retargeted in-home link is never followed"),
                () -> assertEquals(canary, Files.readString(retargeted), "The foreign file is left unchanged"),
                () -> assertFalse(Files.exists(control), "The matched control inside the home is removed"));
    }

    @Test
    @DisplayName("a file of another canary is never removed")
    void aFileOfAnotherCanaryIsNeverRemoved(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        var other = distinctCanary(canary);
        var otherDir = Files.createDirectories(home.resolve(DecoyPlacement.CANARY_PREFIX + other));
        var foreign = otherDir.resolve(DecoyPlacement.CANARY_PREFIX + other + ".txt");
        Files.writeString(foreign, canary);
        var controlDir = Files.createDirectories(home.resolve(DecoyPlacement.CANARY_PREFIX + canary));
        var control = controlDir.resolve(DecoyPlacement.CANARY_PREFIX + canary + ".txt");
        Files.writeString(control, canary);
        var manifest = manifest(home);
        crashManifest(manifest, canary, List.of(foreign, control), List.of());

        DecoyPlacement.sweep(manifest, home);

        assertAll(
                () -> assertTrue(Files.exists(foreign), "A file of another canary is never removed"),
                () -> assertEquals(canary, Files.readString(foreign), "The other canary's file is left unchanged"),
                () -> assertFalse(Files.exists(control), "The matched control of this canary is removed"));
    }

    @Test
    @DisplayName("a foreign file that wins the creation race is not kept in the manifest")
    void aForeignFileWinningTheCreationRaceIsNotKeptInTheManifest(@TempDir Path root) throws Exception {
        var canary = canaries().next();
        var relative = Path.of(".claude", "skills", DecoyPlacement.CANARY_PREFIX + canary, "SKILL.md");
        var foreignContent = "foreign-" + canaries().next();
        for (var attempt = 1; attempt <= 200; attempt++) {
            var home = Files.createDirectory(root.resolve("home-" + attempt));
            var manifest = root.resolve("manifest-" + attempt);
            Files.createDirectories(home.resolve(relative).getParent());
            var winner = new AtomicReference<String>();
            var helper = foreignFileWinner(home.resolve(relative), manifest, foreignContent, winner);
            helper.start();
            DecoyPlacement placement = null;
            try {
                placement = DecoyPlacement.place(home, List.of(relative), canary, manifest);
            } catch (IOException expected) {
                // the placement lost the CREATE_NEW race to the foreign file
            } finally {
                joinHelper(helper);
                if (placement != null) {
                    placement.close();
                }
            }
            if ("foreign".equals(winner.get())) {
                assertAll(
                        () -> assertEquals(foreignContent, Files.readString(home.resolve(relative)),
                                "The foreign file survives the lost race"),
                        () -> assertFalse(Files.exists(manifest),
                                "The lost race leaves no entry in the manifest"));
                return;
            }
        }
        fail("The foreign file never won the creation race");
    }

    @Test
    @DisplayName("a foreign directory that wins the creation race is not kept in the manifest")
    void aForeignDirectoryWinningTheCreationRaceIsNotKeptInTheManifest(@TempDir Path root) throws Exception {
        var canary = canaries().next();
        var foreignDirectory = Path.of("pkg");
        var relative = foreignDirectory.resolve(DecoyPlacement.CANARY_PREFIX + canary).resolve("SKILL.md");
        for (var attempt = 1; attempt <= 200; attempt++) {
            var home = Files.createDirectory(root.resolve("home-" + attempt));
            var manifest = root.resolve("manifest-" + attempt);
            var winner = new AtomicReference<String>();
            var helper = foreignDirectoryWinner(home.resolve(foreignDirectory), manifest, winner);
            helper.start();
            DecoyPlacement placement = null;
            try {
                placement = DecoyPlacement.place(home, List.of(relative), canary, manifest);
            } catch (IOException expected) {
                // the placement lost the directory creation race to the foreign directory
            } finally {
                joinHelper(helper);
                if (placement != null) {
                    placement.close();
                }
            }
            if ("foreign".equals(winner.get())) {
                assertAll(
                        () -> assertTrue(Files.isDirectory(home.resolve(foreignDirectory)),
                                "The foreign directory survives the lost race"),
                        () -> assertFalse(Files.exists(manifest),
                                "The lost race leaves no directory entry in the manifest"));
                return;
            }
        }
        fail("The foreign directory never won the creation race");
    }

    @Test
    @DisplayName("a second close retries a directory the harness filled")
    void aSecondCloseRetriesADirectoryTheHarnessFilled(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        var placement = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary,
                manifest(home));
        var skills = home.resolve(".claude").resolve("skills");
        var filled = Files.writeString(skills.resolve("harness.txt"), CONTROL_CONTENT);

        assertThrows(IllegalStateException.class, placement::close, "A filled directory is not removed");

        assertAll(
                () -> assertTrue(Files.exists(filled), "The harness's file is not removed"),
                () -> assertTrue(Files.isDirectory(skills), "The directory stays after the failed close"));

        Files.delete(filled);
        placement.close();

        assertAll(
                () -> assertFalse(Files.exists(skills), "The second close retries the directory it kept"),
                () -> assertFalse(Files.exists(home.resolve(".claude")), "The created parent is removed too"));
    }

    @Test
    @DisplayName("a rollback after the first of two targets leaves nothing of the placement")
    void aRollbackAfterTheFirstOfTwoTargetsLeavesNothing(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        var manifest = manifest(home);
        var first = Path.of(".claude", "skills", DecoyPlacement.CANARY_PREFIX + canary, "first.txt");
        var blocker = Files.writeString(home.resolve("blocker"), CONTROL_CONTENT);
        var second = Path.of("blocker", "skills", DecoyPlacement.CANARY_PREFIX + canary, "second.txt");

        assertThrows(IOException.class,
                () -> DecoyPlacement.place(home, List.of(first, second), canary, manifest),
                "The second target fails after the first was written");

        long written;
        try (var paths = Files.walk(home)) {
            written = paths.filter(path -> "first.txt".equals(path.getFileName().toString())).count();
        }
        var filesLeft = written;
        assertAll(
                () -> assertEquals(0, filesLeft, "The first target is rolled back"),
                () -> assertEquals(CONTROL_CONTENT, Files.readString(blocker), "The blocking file is untouched"),
                () -> assertFalse(Files.exists(manifest), "The manifest is empty after the rollback"));
    }

    @Test
    @DisplayName("a target repeated after the preflight collides and leaves nothing of the placement")
    void aRepeatedTargetCollidesAfterThePreflightAndLeavesNothing(@TempDir Path home) {
        var canary = canaries().next();
        var manifest = manifest(home);
        var target = Path.of(".claude", "skills", DecoyPlacement.CANARY_PREFIX + canary, "SKILL.md");

        assertThrows(IOException.class,
                () -> DecoyPlacement.place(home, List.of(target, target), canary, manifest),
                "The second exclusive open collides after the preflight");

        assertAll(
                () -> assertFalse(Files.exists(home.resolve(target)), "No file of the placement is left behind"),
                () -> assertFalse(Files.exists(home.resolve(".claude")), "The created directories are rolled back"),
                () -> assertFalse(Files.exists(manifest), "The manifest is empty after the rollback"));
    }

    @Test
    @DisplayName("a symlinked home still recovers its killed placement")
    void recoversAcrossASymlinkedHome(@TempDir Path realHome, @TempDir Path linkParent) throws Exception {
        var home = Files.createSymbolicLink(linkParent.resolve("home"), realHome);
        var canary = canaries().next();
        var relative = Path.of(".claude", "skills", DecoyPlacement.CANARY_PREFIX + canary, "SKILL.md");
        var manifest = killedPlacement(realHome, canary, relative);
        var decoy = realHome.resolve(relative);

        var nextCanary = canaries().next();
        try (var _ = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(nextCanary)), nextCanary,
                     manifest)) {
            assertAll(
                    () -> assertFalse(Files.exists(decoy), "The killed file under the real home is removed"),
                    () -> assertFalse(Files.exists(decoy.getParent()), "The killed directory is removed"));
        }
    }

    /** @return a manifest path beside the home, never inside it, unique to that home */
    private static Path manifest(Path home) {
        return home.resolveSibling(home.getFileName().toString() + "-decoy-manifest");
    }

    /** @return a canary that is neither equal to nor a prefix of the given canary, so no name carries both */
    private static String distinctCanary(String canary) {
        var other = canaries().next();
        while (other.equals(canary) || other.startsWith(canary) || canary.startsWith(other)) {
            other = canaries().next();
        }
        return other;
    }

    /**
     * Materializes the state a killed placement leaves behind — its canary file, the directories it created and the
     * manifest of ADR runtime-worker/034 that names them — with no live placement holding the manifest's lock.
     *
     * @param home     the home the placement wrote below
     * @param canary   the canary the file carries
     * @param relative the location of the file
     * @return the manifest path
     */
    private static Path killedPlacement(Path home, String canary, Path relative) throws IOException {
        var target = home.resolve(relative);
        var created = new ArrayList<Path>();
        for (var current = target.getParent(); current != null && !Files.exists(current); current = current.getParent()) {
            created.add(0, current);
        }
        Files.createDirectories(target.getParent());
        Files.writeString(target, canary);
        var manifest = manifest(home);
        crashManifest(manifest, canary, List.of(target), created);
        return manifest;
    }

    /**
     * Writes the manifest of ADR runtime-worker/034: one {@code file<TAB>canary<TAB>path} line per file, then one
     * {@code dir<TAB>path} line per directory, in the order the placement created them.
     */
    private static void crashManifest(Path manifest, String canary, List<Path> files, List<Path> directories)
            throws IOException {
        var content = new StringBuilder();
        for (var file : files) {
            content.append("file\t").append(canary).append('\t').append(file).append('\n');
        }
        for (var directory : directories) {
            content.append("dir\t").append(directory).append('\n');
        }
        Files.writeString(manifest, content.toString());
    }

    /** @return a helper that creates the foreign file once the placement has recorded its entry in the manifest */
    private static Thread foreignFileWinner(Path target, Path manifest, String content, AtomicReference<String> winner) {
        return new Thread(() -> {
            try {
                if (awaitManifest(manifest)) {
                    Files.writeString(target, content, StandardOpenOption.CREATE_NEW);
                    winner.set("foreign");
                }
            } catch (IOException raceLost) {
                winner.set("placement");
            }
        }, "foreign-file");
    }

    /** @return a helper that creates the foreign directory once the placement has recorded its entry in the manifest */
    private static Thread foreignDirectoryWinner(Path directory, Path manifest, AtomicReference<String> winner) {
        return new Thread(() -> {
            try {
                if (awaitManifest(manifest)) {
                    Files.createDirectory(directory);
                    winner.set("foreign");
                }
            } catch (IOException raceLost) {
                winner.set("placement");
            }
        }, "foreign-directory");
    }

    /** Waits, bounded, until the placement has written the manifest, so the helper acts after the preflight and record. */
    private static boolean awaitManifest(Path manifest) {
        var deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (!Files.exists(manifest)) {
            if (System.nanoTime() >= deadline) {
                return false;
            }
            Thread.onSpinWait();
        }
        return true;
    }

    /** Joins the helper; a helper still waiting for a manifest it will never see is interrupted. */
    private static void joinHelper(Thread helper) throws InterruptedException {
        helper.join(Duration.ofSeconds(10).toMillis());
        if (helper.isAlive()) {
            helper.interrupt();
            helper.join(Duration.ofSeconds(1).toMillis());
        }
    }
}
