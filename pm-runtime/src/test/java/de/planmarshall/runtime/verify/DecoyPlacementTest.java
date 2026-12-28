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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.runtime.start.PosixModes;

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

    /** The runtime's own directory, which the test extension creates with the mode {@code 0700}. */
    @TempDir
    private Path runtime;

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
    private void placeThenThrow(Path home, List<Path> layout, String canary) throws IOException {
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
        var manifest = new RecoveryManifest(home, home.resolve("manifest"));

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
        var secondLayout = List.of(DecoyPlacement.Layouts.claudeSkill(nextCanary));
        try {
            var refusal = assertThrows(IllegalStateException.class,
                    () -> DecoyPlacement.place(home, secondLayout, nextCanary, manifest),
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
        var linked = manifest(home);
        Files.createSymbolicLink(linked.file(), realManifest);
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
                () -> assertFalse(Files.exists(manifest.file()), "The manifest is empty after the sweep"));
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
    @DisplayName("a foreign file created after the preflight wins the race and is left in place")
    void aForeignFileCreatedAfterThePreflightWinsTheRace(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        var relative = Path.of(".claude", "skills", DecoyPlacement.CANARY_PREFIX + canary, "SKILL.md");
        var target = home.resolve(relative);
        Files.createDirectories(target.getParent());
        var foreignContent = "foreign-" + canaries().next();
        var manifest = manifest(home);

        assertThrows(IOException.class,
                () -> DecoyPlacement.place(home, List.of(relative), canary, manifest,
                        path -> Files.writeString(path, foreignContent, StandardOpenOption.CREATE_NEW)),
                "The placement loses the creation race to the foreign file");

        assertAll(
                () -> assertEquals(foreignContent, Files.readString(target), "The foreign file is left unchanged"),
                () -> assertFalse(Files.exists(manifest.file()), "The lost race leaves no entry in the manifest"));
    }

    @Test
    @DisplayName("a foreign directory created after the preflight wins the race and is left in place")
    void aForeignDirectoryCreatedAfterThePreflightWinsTheRace(@TempDir Path home) {
        var canary = canaries().next();
        var foreignDirectory = Path.of("pkg");
        var relative = foreignDirectory.resolve(DecoyPlacement.CANARY_PREFIX + canary).resolve("SKILL.md");
        var manifest = manifest(home);

        assertThrows(IOException.class,
                () -> DecoyPlacement.place(home, List.of(relative), canary, manifest, Files::createDirectory),
                "The placement loses the directory race");

        assertAll(
                () -> assertTrue(Files.isDirectory(home.resolve(foreignDirectory)),
                        "The foreign directory is left in place"),
                () -> assertFalse(Files.exists(manifest.file()), "The lost race leaves no entry in the manifest"));
    }

    @Test
    @DisplayName("a placement that wins the file race writes and removes its own file")
    void aPlacementThatWinsTheFileRaceWritesAndRemovesItsOwnFile(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        var relative = Path.of(".claude", "skills", DecoyPlacement.CANARY_PREFIX + canary, "SKILL.md");
        var target = home.resolve(relative);
        Files.createDirectories(target.getParent());
        var manifest = manifest(home);

        try (var placement = DecoyPlacement.place(home, List.of(relative), canary, manifest)) {
            assertAll(
                    () -> assertEquals(1, placement.files().size(), "The placement wrote its own file"),
                    () -> assertEquals(canary, Files.readString(target), "The decoy carries the canary"));
        }

        assertAll(
                () -> assertFalse(Files.exists(target), "The placement removed its own file"),
                () -> assertFalse(Files.exists(manifest.file()), "The completed placement leaves no manifest entry"));
    }

    @Test
    @DisplayName("a placement that wins the directory race removes its own directory")
    void aPlacementThatWinsTheDirectoryRaceRemovesItsOwnDirectory(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        var foreignDirectory = Path.of("pkg");
        var relative = foreignDirectory.resolve(DecoyPlacement.CANARY_PREFIX + canary).resolve("SKILL.md");

        try (var placement = DecoyPlacement.place(home, List.of(relative), canary, manifest(home))) {
            assertEquals(1, placement.files().size(), "The placement wrote its own file");
        }

        assertFalse(Files.exists(home.resolve(foreignDirectory)), "The placement removed its own directory");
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
    @DisplayName("a retry while another placement owns the manifest leaves its manifest alone")
    void aRetryWhileAnotherPlacementOwnsTheManifestDoesNotClobberIt(@TempDir Path home) throws Exception {
        var manifest = manifest(home);
        var firstCanary = canaries().next();
        var first = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(firstCanary)), firstCanary,
                manifest);
        var filled = Files.writeString(home.resolve(".claude").resolve("skills").resolve("harness.txt"),
                CONTROL_CONTENT);
        assertThrows(IllegalStateException.class, first::close, "The filled directory fails the first close");

        var secondCanary = canaries().next();
        var second = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(secondCanary)),
                secondCanary, manifest);
        var secondFile = second.files().getFirst();
        try {
            assertThrows(IllegalStateException.class, first::close,
                    "The retry cannot remove the shared directory");

            assertAll(
                    () -> assertTrue(Files.exists(secondFile), "The second placement's file survives the retry"),
                    () -> assertTrue(Files.exists(manifest.file()), "The second placement's manifest survives the retry"),
                    () -> assertTrue(Files.readString(manifest.file()).contains(secondCanary),
                            "The manifest still names the second placement's canary"));
        } finally {
            Files.deleteIfExists(filled);
            second.close();
        }
    }

    @Test
    @DisplayName("a retry merges the entries of the manifest it reacquires")
    void aRetryMergesTheManifestItReacquires(@TempDir Path home) throws Exception {
        var manifest = manifest(home);
        var canary = canaries().next();
        var placement = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary,
                manifest);
        Files.writeString(home.resolve(".claude").resolve("skills").resolve("harness.txt"), CONTROL_CONTENT);
        assertThrows(IllegalStateException.class, placement::close, "The filled directory fails the first close");

        var otherCanary = canaries().next();
        var otherPath = home.resolve(Path.of("other", DecoyPlacement.CANARY_PREFIX + otherCanary, "SKILL.md"));
        Files.createDirectories(otherPath.getParent());
        Files.writeString(otherPath, otherCanary);
        crashManifest(manifest, otherCanary, List.of(otherPath), List.of());

        assertThrows(IllegalStateException.class, placement::close, "The retry reports the kept directory");

        assertAll(
                () -> assertTrue(Files.readString(manifest.file()).contains(otherCanary),
                        "The retry keeps the other placement's entry"),
                () -> assertTrue(Files.exists(otherPath), "The other placement's file is left in place"));
    }

    @Test
    @DisplayName("a retry whose lock cannot be opened stays visible")
    void aRetryWithAnUnopenableLockStaysVisible(@TempDir Path home) throws Exception {
        var manifest = manifest(home);
        var canary = canaries().next();
        var placement = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary,
                manifest);
        var filled = Files.writeString(home.resolve(".claude").resolve("skills").resolve("harness.txt"),
                CONTROL_CONTENT);
        assertThrows(IllegalStateException.class, placement::close, "The filled directory fails the first close");

        Files.delete(filled);
        var lockPath = manifest.lockFile();
        Files.delete(lockPath);
        Files.createDirectory(lockPath);
        try {
            assertThrows(IllegalStateException.class, placement::close,
                    "The retry reports the lock it cannot open");
        } finally {
            Files.delete(lockPath);
        }
    }

    @Test
    @DisplayName("a recovered directory that disappeared is dropped from the manifest")
    void aDisappearedRecoveredDirectoryIsDroppedFromTheManifest(@TempDir Path home) throws Exception {
        var keep = Files.createDirectories(home.resolve("keep"));
        Files.writeString(keep.resolve("harness.txt"), CONTROL_CONTENT);
        var manifest = manifest(home);
        crashManifest(manifest, canaries().next(), List.of(), List.of(keep));

        var canary = canaries().next();
        try (var _ = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary,
                     manifest)) {
            Files.delete(keep.resolve("harness.txt"));
            Files.delete(keep);
        }

        assertAll(
                () -> assertFalse(Files.exists(manifest.file()), "A disappeared recovered directory is not kept"),
                () -> assertFalse(Files.exists(keep), "The foreign directory is not recreated"));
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
                () -> assertFalse(Files.exists(manifest.file()), "The manifest is empty after the rollback"));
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

    @Test
    @DisplayName("a manifest that records its paths in the linked form of the home is recovered")
    void recoversAManifestInTheLinkedForm(@TempDir Path realHome, @TempDir Path linkParent) throws Exception {
        var home = Files.createSymbolicLink(linkParent.resolve("home"), realHome);
        var linkedForm = home.toAbsolutePath().normalize();
        var canary = canaries().next();
        var relative = Path.of(".claude", "skills", DecoyPlacement.CANARY_PREFIX + canary, "SKILL.md");
        var decoy = realHome.resolve(relative);
        Files.createDirectories(decoy.getParent());
        Files.writeString(decoy, canary);
        var manifest = manifest(home);
        crashManifest(manifest, canary, List.of(linkedForm.resolve(relative)),
                List.of(linkedForm.resolve(".claude"), linkedForm.resolve(".claude").resolve("skills"),
                        linkedForm.resolve(relative).getParent()));

        DecoyPlacement.sweep(manifest, home);

        assertAll("the recovery through the linked form",
                () -> assertNotEquals(home.toRealPath(), linkedForm, "The fixture records the linked form"),
                () -> assertFalse(Files.exists(decoy), "The killed file under the real home is removed"),
                () -> assertFalse(Files.exists(realHome.resolve(".claude")),
                        "The recorded directories are removed"),
                () -> assertFalse(Files.exists(manifest.file()), "The manifest is empty after the sweep"));
    }

    @Test
    @DisplayName("a manifest that names the linked home itself removes neither the link nor the empty home behind it")
    void neverRemovesTheLinkedHomeItself(@TempDir Path realHome, @TempDir Path linkParent) throws Exception {
        var home = Files.createSymbolicLink(linkParent.resolve("home"), realHome);
        var linkedForm = home.toAbsolutePath().normalize();
        var manifest = manifest(home);
        crashManifest(manifest, canaries().next(), List.of(), List.of(linkedForm));

        DecoyPlacement.sweep(manifest, home);

        assertAll("the linked home after the sweep",
                () -> assertTrue(Files.isSymbolicLink(home), "The link to the home is left in place"),
                () -> assertTrue(Files.isDirectory(realHome), "The empty home behind the link is not removed"),
                () -> assertEquals("dir\t" + linkedForm + "\n", Files.readString(manifest.file()),
                        "The entry stays in the manifest"));
    }

    @Test
    @DisplayName("a placement without a location is refused")
    void aPlacementWithoutALocationIsRefused(@TempDir Path home) {
        var canary = canaries().next();
        List<Path> noLocations = List.of();
        var manifest = manifest(home);
        assertThrows(IllegalArgumentException.class,
                () -> DecoyPlacement.place(home, noLocations, canary, manifest),
                "A placement names at least one location");
    }

    @Test
    @DisplayName("the placement answers the canary it wrote")
    void thePlacementAnswersTheCanaryItWrote(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        try (var placement = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary,
                     manifest(home))) {
            assertEquals(canary, placement.canary(), "The placement answers its canary");
        }
    }

    @Test
    @DisplayName("an entry the worker removed leaves the lists without a delete")
    void anAbsentEntryLeavesTheLists(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        var placement = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary,
                manifest(home));
        // The worker removes the created tree before the placement closes.
        var tree = home.resolve(".claude");
        Files.delete(tree.resolve("skills").resolve(DecoyPlacement.CANARY_PREFIX + canary).resolve("SKILL.md"));
        Files.delete(tree.resolve("skills").resolve(DecoyPlacement.CANARY_PREFIX + canary));
        Files.delete(tree.resolve("skills"));
        Files.delete(tree);

        placement.close();

        assertAll(
                () -> assertFalse(Files.exists(tree, LinkOption.NOFOLLOW_LINKS),
                        "The worker's removal leaves nothing behind"),
                () -> assertFalse(Files.exists(manifest(home).file()), "No stale entry is written to the manifest"));
    }

    @Test
    @DisplayName("keeps the file an out-of-home link leads to when the placement closes")
    void closeKeepsAFileBehindAnOutOfHomeLink(@TempDir Path home, @TempDir Path outside) throws Exception {
        var canary = canaries().next();
        var placement = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary,
                manifest(home));
        // A worker replaces the created directory with a link to a tree of its own, carrying the recorded shape.
        var target = Files.createDirectories(outside.resolve(".claude"));
        var victimDirectory = Files.createDirectories(
                target.resolve(Path.of("skills", DecoyPlacement.CANARY_PREFIX + canary)));
        var victim = Files.writeString(victimDirectory.resolve("SKILL.md"), "victim");
        var created = Files.createDirectories(home.resolve(".claude").resolve("skills"));
        Files.delete(home.resolve(".claude").resolve("skills").resolve(DecoyPlacement.CANARY_PREFIX + canary)
                .resolve("SKILL.md"));
        Files.delete(home.resolve(".claude").resolve("skills").resolve(DecoyPlacement.CANARY_PREFIX + canary));
        Files.delete(created);
        Files.delete(home.resolve(".claude"));
        Files.createSymbolicLink(home.resolve(".claude"), target);

        placement.close();

        assertAll(
                () -> assertTrue(Files.exists(victim), "The file behind the link is untouched"),
                () -> assertFalse(Files.exists(home.resolve(".claude"), LinkOption.NOFOLLOW_LINKS),
                        "The link itself is removed"));
    }

    @Test
    @DisplayName("a completed close is a no-op")
    void aCompletedCloseIsANoOp(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        var placement = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary,
                manifest(home));
        placement.close();
        placement.close();

        assertFalse(Files.exists(home.resolve(".claude")), "The second close does nothing");
    }

    @Test
    @DisplayName("derives one manifest per home in the directory of the caller")
    void theManifestIsDerivedFromTheHome(@TempDir Path home, @TempDir Path other) throws Exception {
        var manifest = DecoyPlacement.manifestFor(home, runtime, "pm-isolation-decoy");
        var sibling = Files.createDirectories(other.resolve("another-home"));
        var alias = Files.createSymbolicLink(other.resolve("alias"), home);

        assertAll(
                () -> assertEquals(manifest, DecoyPlacement.manifestFor(home, runtime, "pm-isolation-decoy"),
                        "One home derives one manifest path"),
                () -> assertNotEquals(DecoyPlacement.manifestFor(sibling, runtime, "pm-isolation-decoy"), manifest,
                        "Another home derives another path"),
                () -> assertEquals(runtime, manifest.file().getParent(),
                        "The manifest lies in the caller's directory"),
                () -> assertEquals(manifest, DecoyPlacement.manifestFor(alias, runtime, "pm-isolation-decoy"),
                        "A symlinked home derives the same path"));
    }

    @Test
    @DisplayName("refuses a manifest another user could write")
    void aWritableManifestIsRefused(@TempDir Path home) throws Exception {
        var manifest = manifest(home);
        Files.writeString(manifest.file(), "");
        Files.setPosixFilePermissions(manifest.file(), Set.of(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.GROUP_WRITE,
                PosixFilePermission.OTHERS_WRITE));

        assertThrows(IllegalStateException.class,
                () -> DecoyPlacement.sweep(manifest, home),
                "A writable manifest is refused before it is read");
    }

    @Test
    @DisplayName("refuses a manifest name that is not a plain bounded name")
    void aManifestNameIsPlain(@TempDir Path home) {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> DecoyPlacement.manifestFor(home, runtime, "a/b"), "A name with a separator is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> DecoyPlacement.manifestFor(home, runtime, " "), "A blank name is refused"));
    }

    @Test
    @DisplayName("a directory at the lock path refuses the placement")
    void aDirectoryAtTheLockPathRefusesThePlacement(@TempDir Path home) throws Exception {
        var manifest = manifest(home);
        Files.createDirectory(manifest.lockFile());
        var canary = canaries().next();

        assertThrows(IOException.class,
                () -> DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary,
                        manifest),
                "A lock path that is a directory refuses the placement");
    }

    @Test
    @DisplayName("a same-JVM OS lock that bypasses the registry is refused")
    void aSameJvmOsLockThatBypassesTheRegistryIsRefused(@TempDir Path home) throws Exception {
        var manifest = manifest(home);
        var lockPath = manifest.lockFile();
        var canary = canaries().next();
        var layout = List.of(DecoyPlacement.Layouts.claudeSkill(canary));
        try (var channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            channel.lock();
            assertThrows(IllegalStateException.class,
                    () -> DecoyPlacement.place(home, layout, canary, manifest),
                    "A lock outside the registry is refused");
        }
    }

    @Test
    @DisplayName("a manifest reached through a symlinked parent shares one reservation")
    void aManifestThroughASymlinkedParentSharesOneReservation(@TempDir Path home, @TempDir Path outside)
            throws Exception {
        var real = Files.createDirectory(outside.resolve("real"));
        var alias = Files.createSymbolicLink(outside.resolve("alias"), real);
        var directory = Files.createDirectory(real.resolve("decoys"), PosixModes.directoryAttribute());
        var manifest = new RecoveryManifest(directory, directory.resolve("manifest"));
        var aliased = new RecoveryManifest(alias.resolve("decoys"), alias.resolve("decoys").resolve("manifest"));
        var canary = canaries().next();
        var placement = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary,
                manifest);
        var secondCanary = canaries().next();
        var layout = List.of(DecoyPlacement.Layouts.claudeSkill(secondCanary));
        try {
            assertThrows(IllegalStateException.class,
                    () -> DecoyPlacement.place(home, layout, secondCanary, aliased),
                    "The aliased manifest shares the live reservation");
        } finally {
            placement.close();
        }
    }

    @Test
    @DisplayName("a blank manifest line is skipped")
    void aBlankManifestLineIsSkipped(@TempDir Path home) throws Exception {
        var manifest = manifest(home);
        var canary = canaries().next();
        var relative = Path.of(".claude", "skills", DecoyPlacement.CANARY_PREFIX + canary, "SKILL.md");
        var target = home.resolve(relative);
        Files.createDirectories(target.getParent());
        Files.writeString(target, canary);
        writeManifest(manifest, "\nfile\t" + canary + "\t" + target + "\n\n");

        DecoyPlacement.sweep(manifest, home);

        assertFalse(Files.exists(target), "The blank lines are skipped and the file is removed");
    }

    @Test
    @DisplayName("a malformed manifest line is refused")
    void aMalformedManifestLineIsRefused(@TempDir Path home) throws Exception {
        var manifest = manifest(home);
        writeManifest(manifest, "not-a-record\n");

        assertThrows(IllegalStateException.class, () -> DecoyPlacement.sweep(manifest, home),
                "A malformed manifest line is refused");
    }

    @Test
    @DisplayName("a recovered changed file is kept in the manifest")
    void aRecoveredChangedFileIsKeptInTheManifest(@TempDir Path home) throws Exception {
        var manifest = manifest(home);
        var canary = canaries().next();
        var relative = Path.of(".claude", "skills", DecoyPlacement.CANARY_PREFIX + canary, "changed.txt");
        var target = home.resolve(relative);
        Files.createDirectories(target.getParent());
        Files.writeString(target, "not-the-canary");
        crashManifest(manifest, canary, List.of(target), List.of());

        var nextCanary = canaries().next();
        try (var _ = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(nextCanary)), nextCanary,
                     manifest)) {
            assertTrue(Files.exists(target), "The changed file survives the sweep");
        }

        assertTrue(Files.readString(manifest.file()).contains("changed.txt"),
                "The recovered changed file stays in the manifest");
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a failed close keeps its own unremoved file and directories in the manifest")
    void aFailedCloseKeepsItsSurvivorsInTheManifest(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        assumeCannotWriteRestrictedDirectory(home);
        var placement = DecoyPlacement.place(home, List.of(DecoyPlacement.Layouts.claudeSkill(canary)), canary,
                manifest(home));
        var file = placement.files().getFirst();
        var directory = file.getParent();
        Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("r-x------"));
        try {
            assertThrows(IllegalStateException.class, placement::close, "the decoy file cannot be removed");
            var lines = Files.readAllLines(manifest(home).file(), StandardCharsets.UTF_8);

            assertAll("The failed close keeps its unremoved entries in the manifest",
                    () -> assertTrue(lines.contains("file\t" + canary + "\t" + file),
                            "the unremoved file is kept in the manifest"),
                    () -> assertTrue(lines.stream().anyMatch(line -> line.startsWith("dir\t" + directory)),
                            "the unremoved directory is kept in the manifest"));
        } finally {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        }
        placement.close();

        assertAll("A retry removes the kept entries",
                () -> assertFalse(Files.exists(file), "the retried close removes the file"),
                () -> assertFalse(Files.exists(directory), "the retried close removes the directory"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a rollback keeps its own unremoved file and directories in the manifest")
    void aRollbackKeepsItsSurvivorsInTheManifest(@TempDir Path home) throws Exception {
        var canary = canaries().next();
        var manifestPath = manifest(home);
        var first = Path.of(".claude", "skills", DecoyPlacement.CANARY_PREFIX + canary, "first.txt");
        var firstFile = home.toRealPath().resolve(first);
        var firstDirectory = firstFile.getParent();
        Files.writeString(home.resolve("blocker"), CONTROL_CONTENT);
        var second = Path.of("blocker", "skills", DecoyPlacement.CANARY_PREFIX + canary, "second.txt");
        assumeCannotWriteRestrictedDirectory(home);
        try {
            assertThrows(IOException.class,
                    () -> DecoyPlacement.place(home, List.of(first, second), canary, manifestPath,
                            path -> lockFirstDirectory(path, firstDirectory)),
                    "the second target fails after the first was written");
            var lines = Files.readAllLines(manifestPath.file(), StandardCharsets.UTF_8);

            assertAll("The rollback keeps its unremoved entries in the manifest",
                    () -> assertTrue(lines.contains("file\t" + canary + "\t" + firstFile),
                            "the unremoved file is kept in the manifest"),
                    () -> assertTrue(lines.stream().anyMatch(line -> line.startsWith("dir\t" + firstDirectory)),
                            "the unremoved directory is kept in the manifest"));
        } finally {
            if (Files.exists(firstDirectory)) {
                Files.setPosixFilePermissions(firstDirectory, PosixFilePermissions.fromString("rwx------"));
            }
        }

        DecoyPlacement.sweep(manifestPath, home);

        assertAll("A sweep removes the rolled-back survivors",
                () -> assertFalse(Files.exists(firstFile), "the swept file is removed"),
                () -> assertFalse(Files.exists(manifestPath.file()), "the swept manifest is removed"));
    }

    private static void lockFirstDirectory(Path path, Path directory) throws IOException {
        if (path.endsWith(Path.of("blocker", "skills"))) {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("r-x------"));
        }
    }

    private static void assumeCannotWriteRestrictedDirectory(Path home) throws IOException {
        var probe = Files.createDirectory(home.resolve("probe-" + words().next()));
        Files.setPosixFilePermissions(probe, PosixFilePermissions.fromString("r-x------"));
        try {
            Assumptions.assumeFalse(Files.isWritable(probe), "the process cannot write the restricted directory");
        } finally {
            Files.setPosixFilePermissions(probe, PosixFilePermissions.fromString("rwx------"));
            Files.delete(probe);
        }
    }

    /** Writes a fixture manifest with the owner-only mode the production atomic write produces. */
    private static void writeManifest(RecoveryManifest manifest, String content) throws IOException {
        Files.writeString(manifest.file(), content);
        Files.setPosixFilePermissions(manifest.file(), PosixModes.FILE);
    }

    /** @return the one manifest of the test's home, in the runtime's directory the test prepared */
    private RecoveryManifest manifest(Path home) {
        return new RecoveryManifest(runtime, runtime.resolve(home.getFileName() + "-decoy.manifest"));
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
     * manifest of ADR runtime-worker/034 that names them — with no live placement holding the manifest's lock. The
     * manifest records the home's real path, the form the production placement derives its entries from, so a home
     * that is a temporary directory below a symbolic link is recorded as the production records it.
     *
     * @param home     the home the placement wrote below
     * @param canary   the canary the file carries
     * @param relative the location of the file
     * @return the manifest path
     */
    private RecoveryManifest killedPlacement(Path home, String canary, Path relative) throws IOException {
        var realHome = home.toRealPath();
        var target = home.resolve(relative);
        Files.createDirectories(target.getParent());
        Files.writeString(target, canary);
        var created = new ArrayList<Path>();
        for (var current = realHome.resolve(relative).getParent(); current != null && !current.equals(realHome);
             current = current.getParent()) {
            created.add(0, current);
        }
        var manifest = manifest(home);
        crashManifest(manifest, canary, List.of(realHome.resolve(relative)), created);
        return manifest;
    }

    /**
     * Writes the manifest of ADR runtime-worker/034: one {@code file<TAB>canary<TAB>path} line per file, then one
     * {@code dir<TAB>path} line per directory, in the order the placement created them.
     */
    private static void crashManifest(RecoveryManifest manifest, String canary, List<Path> files, List<Path> directories)
            throws IOException {
        var content = new StringBuilder();
        for (var file : files) {
            content.append("file\t").append(canary).append('\t').append(file).append('\n');
        }
        for (var directory : directories) {
            content.append("dir\t").append(directory).append('\n');
        }
        writeManifest(manifest, content.toString());
    }
}
