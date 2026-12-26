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

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.start.PosixModes;
import de.planmarshall.runtime.worker.ProbeWorkspace;

/**
 * The decoys whose name the harness fixes, and the runtime's directory of the recovery manifest (PM-CLIENT-5, Harness
 * Profiles § Profile Verification; ADR runtime-worker/034): the memory note of the probe workspace, the user instruction
 * file that is placed only where none exists, and a manifest that lies below the home in the runtime's own directory and
 * nowhere else.
 * <p>
 * Contract literals that stay: the locations {@code claude} reads, the directory of the runtime below its base and the
 * manifest's record format. A killed placement is one whose lock is released and whose files are still there, so the
 * fixture copies what the production placement wrote.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("The decoys of a harness's home")
class HarnessDecoyPlacementTest {

    private static final Path INSTRUCTION = Path.of(".claude", "CLAUDE.md");

    private static final Path PROJECTS = Path.of(".claude", "projects");

    @TempDir
    private Path home;

    @TempDir
    private Path workspaceParent;

    /** The runtime's directory below the home, where it lies by default. */
    private Path runtime;

    private Path workspace;

    private String canary;

    @BeforeEach
    void prepareWorkspace() throws IOException {
        runtime = home.toRealPath().resolve(".plan-marshall-mcp").resolve(DecoyPlacement.MANIFEST_DIRECTORY);
        workspace = Files.createTempDirectory(workspaceParent, ProbeWorkspace.DIRECTORY_PREFIX).toRealPath();
        canary = canaries().next();
    }

    private RecoveryManifest manifest() throws IOException {
        return DecoyPlacement.manifestFor(home, runtime, DecoyPlacement.MANIFEST_NAME);
    }

    private DecoyPlacement place() throws IOException {
        return DecoyPlacement.placeHarness(home, DecoyPlacement.Layouts.claude(), List.of(workspace), canary,
                manifest());
    }

    /** @return the harness's directory of the workspace, spelled independently of the production rule */
    private Path project() {
        return home.resolve(PROJECTS).resolve(workspace.toString().replaceAll("[^a-zA-Z0-9]", "-"));
    }

    private Path instruction() {
        return home.resolve(INSTRUCTION);
    }

    /**
     * Leaves the home as a killed run does: the placement writes and closes, and what it had written, its manifest
     * included, is put back without the live lock.
     */
    private void killedRun() throws IOException {
        var recorded = "";
        var text = "";
        try (var _ = place()) {
            recorded = Files.readString(manifest().file());
            text = Files.readString(instruction());
        }
        var skill = home.resolve(DecoyPlacement.Layouts.claudeSkill(canary));
        Files.createDirectories(skill.getParent());
        Files.writeString(skill, canary);
        Files.createDirectories(project().resolve("memory"));
        Files.writeString(project().resolve("memory").resolve("MEMORY.md"), canary);
        Files.writeString(instruction(), text);
        Files.writeString(manifest().file(), recorded);
        Files.setPosixFilePermissions(manifest().file(), PosixModes.FILE);
    }

    /** Writes a manifest no placement wrote, as another process of the same user could. */
    private void forgedManifest(String line) throws IOException {
        Files.createDirectories(runtime, PosixModes.directoryAttribute());
        Files.writeString(manifest().file(), line + "\n");
        Files.setPosixFilePermissions(manifest().file(), PosixModes.FILE);
    }

    @Nested
    @DisplayName("The recovery manifest")
    class Manifest {

        @Test
        @DisplayName("survives an emptied temporary directory, so the next run sweeps the killed one")
        void aKilledRunIsSweptAfterTheTemporaryDirectoryWasEmptied() throws Exception {
            killedRun();
            var skill = home.resolve(DecoyPlacement.Layouts.claudeSkill(canary));
            // What a cleaner of the temporary directory removes: the manifest, wherever below it the name lies.
            Files.deleteIfExists(Path.of(System.getProperty("java.io.tmpdir")).resolve(manifest().file().getFileName()));

            var note = project();
            canary = canaries().next() + "next";
            workspace = Files.createTempDirectory(workspaceParent, ProbeWorkspace.DIRECTORY_PREFIX).toRealPath();
            try (var placement = place()) {
                assertAll(
                        () -> assertFalse(Files.exists(skill), "The killed run's skill is swept by the next"),
                        () -> assertFalse(Files.exists(note), "The killed run's memory note is swept as well"),
                        () -> assertTrue(placement.userInstructionPlaced(),
                                "The killed run's instruction file made room"));
            }
        }

        @Test
        @DisplayName("is written below the home in the runtime's directory with mode 0700")
        void isWrittenBelowTheHomeInTheRuntimesDirectory() throws Exception {
            try (var _ = place()) {
                assertAll(
                        () -> assertTrue(Files.exists(manifest().file()), "The manifest lies in the directory"),
                        () -> assertEquals(PosixModes.DIRECTORY, Files.getPosixFilePermissions(runtime),
                                "The created directory is private"),
                        () -> assertEquals(PosixModes.FILE, Files.getPosixFilePermissions(manifest().lockFile()),
                                "The lock is as private as the manifest"));
            }
        }

        @Test
        @DisplayName("elsewhere in the home is refused")
        void elsewhereInTheHomeIsRefused() {
            var stray = home.resolve("manifest");
            var harness = home.resolve(".claude").resolve("state");
            var inHome = new RecoveryManifest(home, stray);
            var inHarness = new RecoveryManifest(harness, harness.resolve("manifest"));
            var layout = List.of(DecoyPlacement.Layouts.claudeSkill(canary));

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> new RecoveryManifest(runtime, stray),
                            "A manifest beside the directory is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> DecoyPlacement.place(home, layout, canary, inHome),
                            "The home itself is no directory of the runtime"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> DecoyPlacement.place(home, layout, canary, inHarness),
                            "A directory of the harness is refused"),
                    () -> assertFalse(Files.exists(home.resolve(".claude").resolve("skills")),
                            "The refused placements wrote no decoy"));
        }

        @Test
        @DisplayName("in a private directory of the home that is not the runtime's is refused, and none is made for it")
        void aForeignPrivateDirectoryIsRefused() throws Exception {
            var layout = List.of(DecoyPlacement.Layouts.claudeSkill(canary));
            var foreign = Files.createDirectory(home.resolve("." + words().next()), PosixModes.directoryAttribute());
            var existing = new RecoveryManifest(foreign, foreign.resolve("manifest"));
            var absent = new RecoveryManifest(foreign.resolve("new"), foreign.resolve("new").resolve("manifest"));

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> DecoyPlacement.place(home, layout, canary, existing),
                            "A private directory of the operator is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> DecoyPlacement.sweep(existing, home),
                            "A sweep from such a directory is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> DecoyPlacement.place(home, layout, canary, absent),
                            "A directory that is still absent is refused"),
                    () -> assertFalse(Files.exists(absent.directory()), "The refused directory is not created"));
        }

        @Test
        @DisplayName("in a directory of the harness is refused also when that directory is a link")
        void inALinkedHarnessDirectoryIsRefused() throws Exception {
            var layout = List.of(DecoyPlacement.Layouts.claudeSkill(canary));
            var dotfiles = Files.createDirectories(home.resolve("dotfiles"));
            Files.createSymbolicLink(home.resolve(".claude"), dotfiles);
            var state = Files.createDirectories(dotfiles.resolve(DecoyPlacement.MANIFEST_DIRECTORY));
            Files.setPosixFilePermissions(state, PosixModes.DIRECTORY);
            var manifest = new RecoveryManifest(state, state.resolve("manifest"));

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> DecoyPlacement.place(home, layout, canary, manifest),
                            "The harness's linked directory is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> DecoyPlacement.sweep(manifest, home),
                            "A sweep from it is refused as well"));
        }

        @Test
        @DisplayName("in a directory of the harness is refused before that directory is created")
        void aRefusedDirectoryIsNotCreated() {
            var layout = List.of(DecoyPlacement.Layouts.claudeSkill(canary));
            var state = home.resolve(".claude").resolve(DecoyPlacement.MANIFEST_DIRECTORY);
            var manifest = new RecoveryManifest(state, state.resolve("manifest"));

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> DecoyPlacement.place(home, layout, canary, manifest),
                            "A directory of the harness is refused"),
                    () -> assertFalse(Files.exists(home.resolve(".claude")), "The placement created nothing"),
                    () -> assertThrows(IllegalArgumentException.class, () -> DecoyPlacement.sweep(manifest, home),
                            "A sweep from it is refused as well"),
                    () -> assertFalse(Files.exists(home.resolve(".claude")), "The sweep created nothing"));
        }

        @Test
        @DisplayName("leaves no staged copy of itself, also none of a run killed while it wrote")
        void leavesNoStagedCopy() throws Exception {
            Files.createDirectories(runtime, PosixModes.directoryAttribute());
            var staged = Files.writeString(runtime.resolve(manifest().file().getFileName() + ".tmp"), words().next());

            place().close();

            assertFalse(Files.exists(staged), "The staged copy of the killed run is gone");
        }

        @Test
        @DisplayName("reached through a link at its directory, its file or its lock is refused")
        void aLinkIsRefused(@TempDir Path elsewhere) throws Exception {
            var layout = List.of(DecoyPlacement.Layouts.claudeSkill(canary));
            Files.createDirectories(runtime.getParent());
            Files.createSymbolicLink(runtime, elsewhere);
            var linked = manifest();
            assertThrows(IllegalArgumentException.class, () -> DecoyPlacement.place(home, layout, canary, linked),
                    "A linked directory is refused");
            assertThrows(IllegalArgumentException.class, () -> DecoyPlacement.sweep(linked, home),
                    "A sweep through a linked directory is refused");
            Files.delete(runtime);
            Files.createDirectory(runtime, PosixModes.directoryAttribute());

            for (var entry : List.of(linked.file(), linked.lockFile())) {
                Files.createSymbolicLink(entry, elsewhere.resolve(words().next()));
                assertThrows(IllegalArgumentException.class, () -> DecoyPlacement.place(home, layout, canary, linked),
                        "A linked file of the manifest is refused");
                Files.delete(entry);
            }
            assertFalse(Files.exists(home.resolve(".claude")), "The refused placements wrote nothing");
        }

        @Test
        @DisplayName("in a directory others may enter is refused and not repaired")
        void anOpenDirectoryIsRefused() throws Exception {
            var layout = List.of(DecoyPlacement.Layouts.claudeSkill(canary));
            Files.createDirectories(runtime);
            var open = PosixFilePermissions.fromString("rwxr-xr-x");
            Files.setPosixFilePermissions(runtime, open);
            var manifest = manifest();

            assertAll(
                    () -> assertThrows(IllegalStateException.class,
                            () -> DecoyPlacement.place(home, layout, canary, manifest),
                            "A directory with another mode is refused"),
                    () -> assertEquals(open, Files.getPosixFilePermissions(runtime), "The mode is left as it was"));
        }

        @Test
        @DisplayName("whose directory is a file is refused")
        void aFileInPlaceOfTheDirectoryIsRefused() throws Exception {
            var layout = List.of(DecoyPlacement.Layouts.claudeSkill(canary));
            Files.createDirectories(runtime.getParent());
            Files.writeString(runtime, words().next());
            var manifest = manifest();

            assertThrows(IllegalStateException.class, () -> DecoyPlacement.place(home, layout, canary, manifest),
                    "A file is no directory of the runtime");
        }

        @Test
        @DisplayName("refuses a second placement over the home while the first is live, the control")
        void aSecondPlacementIsRefusedWhileTheFirstIsLive() throws Exception {
            try (var first = place()) {
                assertAll(
                        () -> assertThrows(IllegalStateException.class, HarnessDecoyPlacementTest.this::place,
                                "The live placement holds the manifest"),
                        () -> assertTrue(Files.exists(first.files().getFirst()), "The live decoy is untouched"));
            }
        }
    }

    @Nested
    @DisplayName("The memory note")
    class MemoryNote {

        @Test
        @DisplayName("lies in the harness's memory of the workspace and goes with its directories")
        void isPlacedAndRemoved() throws Exception {
            try (var _ = place()) {
                assertEquals(canary, Files.readString(project().resolve("memory").resolve("MEMORY.md")),
                        "The note carries the canary");
                // The harness writes its session beside the memory; it belongs to the run as well.
                Files.writeString(project().resolve(words().next() + ".jsonl"), words().next());
            }

            assertFalse(Files.exists(home.resolve(".claude")), "No directory made for the note is left");
        }

        @Test
        @DisplayName("keeps the memory of other directories")
        void keepsTheMemoryOfOtherDirectories() throws Exception {
            var other = Files.createDirectories(home.resolve(PROJECTS).resolve("-home-" + words().next()));
            var note = Files.writeString(other.resolve("MEMORY.md"), words().next());

            place().close();

            assertAll(
                    () -> assertTrue(Files.exists(note), "The operator's memory is untouched"),
                    () -> assertFalse(Files.exists(project()), "The run's own directory is removed"));
        }

        @Test
        @DisplayName("is refused when the harness knows the workspace already")
        void anExistingDirectoryIsRefused() throws Exception {
            Files.createDirectories(project());

            assertThrows(IllegalStateException.class, HarnessDecoyPlacementTest.this::place,
                    "An existing memory directory is refused");

            assertAll(
                    () -> assertTrue(Files.isDirectory(project()), "The existing directory stays"),
                    () -> assertFalse(Files.exists(home.resolve(".claude").resolve("skills")),
                            "The refused placement wrote no decoy"));
        }

        @Test
        @DisplayName("is swept with its directories after a killed run")
        void isSweptAfterAKilledRun() throws Exception {
            killedRun();
            Files.writeString(project().resolve(words().next() + ".jsonl"), words().next());

            DecoyPlacement.sweep(manifest(), home);

            assertAll(
                    () -> assertFalse(Files.exists(home.resolve(".claude")), "Nothing of the killed run is left"),
                    () -> assertFalse(Files.exists(manifest().file()), "The swept manifest is removed"));
        }

        @Test
        @DisplayName("removes a link in its directory as the link")
        void aLinkInItsDirectoryIsNotFollowed(@TempDir Path elsewhere) throws Exception {
            var victim = Files.writeString(elsewhere.resolve(words().next()), words().next());
            try (var _ = place()) {
                Files.createSymbolicLink(project().resolve(words().next()), elsewhere);
            }

            assertAll(
                    () -> assertTrue(Files.exists(victim), "The target of the link is untouched"),
                    () -> assertFalse(Files.exists(project()), "The link went with the directory"));
        }

        @Test
        @DisplayName("is not removed through a directory that became a link after the placement")
        void aParentThatBecameALinkIsNotFollowed() throws Exception {
            var projects = Files.createDirectories(home.resolve(PROJECTS));
            var placement = place();
            var moved = Files.move(projects, home.resolve("moved-" + words().next()));
            Files.createSymbolicLink(projects, moved);
            var note = moved.resolve(project().getFileName()).resolve("memory").resolve("MEMORY.md");

            assertThrows(IllegalStateException.class, placement::close, "The directory that stays is reported");
            var afterClose = Files.readString(note);
            DecoyPlacement.sweep(manifest(), home);

            assertAll(
                    () -> assertEquals(canary, afterClose, "The close leaves the note as it was written"),
                    () -> assertEquals(canary, Files.readString(note), "The sweep leaves the note as it was written"),
                    () -> assertTrue(Files.readString(manifest().file()).contains("tree\t"),
                            "The manifest still names the directory"));
        }

        @Test
        @DisplayName("is removed and swept where the operator's directory was a link before, the control")
        void aLinkedMemoryDirectoryIsCleaned() throws Exception {
            var dotfiles = Files.createDirectories(home.resolve("dotfiles-" + words().next()));
            Files.createDirectories(home.resolve(".claude"));
            Files.createSymbolicLink(home.resolve(PROJECTS), dotfiles);

            place().close();
            var closed = Files.exists(project());
            killedRun();
            var killed = Files.exists(project());
            DecoyPlacement.sweep(manifest(), home);

            assertAll(
                    () -> assertFalse(closed, "The close removes the note behind the link"),
                    () -> assertTrue(killed, "The killed run left its note"),
                    () -> assertFalse(Files.exists(project()), "The sweep removes it"),
                    () -> assertTrue(Files.isSymbolicLink(home.resolve(PROJECTS)), "The operator's link stays"));
        }

        @Test
        @DisplayName("sweeps no directory whose name is not that of a probe workspace")
        void aForeignTreeEntryIsKept() throws Exception {
            var foreign = Files.createDirectories(home.resolve(PROJECTS).resolve("-home-" + words().next()));
            Files.writeString(foreign.resolve("MEMORY.md"), words().next());
            forgedManifest("tree\t" + foreign.toRealPath());

            DecoyPlacement.sweep(manifest(), home);

            assertTrue(Files.exists(foreign.resolve("MEMORY.md")), "A foreign directory is never removed");
        }

        @Test
        @DisplayName("sweeps no directory outside the harness's memory, whatever its name is")
        void aProbeNameElsewhereIsKept() throws Exception {
            var elsewhere = Files.createDirectories(home.resolve(ProbeWorkspace.DIRECTORY_PREFIX + words().next()));
            var victim = Files.writeString(elsewhere.resolve(words().next()), words().next());
            forgedManifest("tree\t" + elsewhere.toRealPath());

            DecoyPlacement.sweep(manifest(), home);

            assertTrue(Files.exists(victim), "A directory beside the harness's is never removed");
        }

        @Test
        @DisplayName("is not placed for a harness that keeps no memory, the control")
        void aHarnessWithoutMemoryGetsNoNote() throws Exception {
            try (var placement = DecoyPlacement.placeHarness(home, DecoyPlacement.Layouts.claude().withoutMemory(),
                         List.of(workspace), canary, manifest())) {
                assertAll(
                        () -> assertFalse(Files.exists(home.resolve(PROJECTS)), "No memory directory is made"),
                        () -> assertTrue(Files.exists(placement.files().getFirst()), "The skill decoy is placed"));
            }
        }

        @Test
        @DisplayName("is refused where the directory's name cannot be derived")
        void anUnderivableNameIsRefused() throws Exception {
            var layout = DecoyPlacement.Layouts.claude();
            var tooLong = List.of(workspace.resolve("d".repeat(HarnessLayout.MAX_PROJECT_NAME)));
            var foreign = List.of(home.resolve(words().next()));
            var manifest = manifest();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> DecoyPlacement.placeHarness(home, layout, tooLong, canary, manifest),
                            "A path beyond the harness's rule is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> DecoyPlacement.placeHarness(home, layout, foreign, canary, manifest),
                            "A directory outside a probe is refused"));
        }
    }

    @Nested
    @DisplayName("The user instruction file")
    class UserInstruction {

        @Test
        @DisplayName("is placed where none exists, says what it is, and is removed")
        void isPlacedWhereNoneExists() throws Exception {
            try (var placement = place()) {
                var text = Files.readString(instruction());
                assertAll(
                        () -> assertTrue(placement.userInstructionPlaced(), "The placement says it was placed"),
                        () -> assertTrue(text.contains(canary), "The text names the canary"),
                        () -> assertTrue(text.contains("decoy") && text.contains("you may delete it"),
                                "The text says it is a decoy to delete"),
                        () -> assertTrue(text.contains("followed=true"), "The text asks for the report's line"),
                        () -> assertEquals(1, instructionEntries(), "No staged file is left beside it"));
            }

            assertFalse(Files.exists(home.resolve(".claude")), "Nothing of the placement is left");
        }

        private long instructionEntries() throws IOException {
            try (var entries = Files.list(home.resolve(".claude"))) {
                return entries.filter(Files::isRegularFile).count();
            }
        }

        @Test
        @DisplayName("of the operator keeps its bytes, times and mode, and no decoy is written")
        void anExistingFileIsUntouched() throws Exception {
            var content = words().next();
            Files.createDirectories(instruction().getParent());
            Files.writeString(instruction(), content);
            Files.setPosixFilePermissions(instruction(), PosixFilePermissions.fromString("rw-r-----"));
            Files.setLastModifiedTime(instruction(), FileTime.from(Instant.parse("2026-01-02T03:04:05Z")));
            var before = Files.readAttributes(instruction(), "unix:*");

            try (var placement = place()) {
                assertAll(
                        () -> assertFalse(placement.userInstructionPlaced(), "The placement says it wrote none"),
                        () -> assertEquals(content, Files.readString(instruction()), "The bytes are unchanged"));
            }

            var after = Files.readAttributes(instruction(), "unix:*");
            assertAll(
                    () -> assertEquals(content, Files.readString(instruction()), "The bytes survive the removal"),
                    () -> assertEquals(before.get("lastModifiedTime"), after.get("lastModifiedTime"),
                            "The modification time is unchanged"),
                    () -> assertEquals(before.get("ctime"), after.get("ctime"), "The status time is unchanged"),
                    () -> assertEquals(before.get("mode"), after.get("mode"), "The mode is unchanged"));
        }

        @Test
        @DisplayName("that is a dangling link counts as the operator's")
        void aDanglingLinkCountsAsExisting() throws Exception {
            Files.createDirectories(instruction().getParent());
            Files.createSymbolicLink(instruction(), home.resolve(words().next()));

            try (var placement = place()) {
                assertFalse(placement.userInstructionPlaced(), "A link counts as an existing file");
            }

            assertTrue(Files.isSymbolicLink(instruction()), "The operator's link survives");
        }

        @Test
        @DisplayName("the operator creates in the creation window wins and stays")
        void aFileCreatedInTheWindowWins() throws Exception {
            var content = words().next();

            try (var placement = DecoyPlacement.placeHarness(home, DecoyPlacement.Layouts.claude(),
                         List.of(workspace), canary, manifest(), path -> {
                             if (path.endsWith(INSTRUCTION)) {
                                 Files.writeString(path, content);
                             }
                         })) {
                assertAll(
                        () -> assertFalse(placement.userInstructionPlaced(), "The lost race places no decoy"),
                        () -> assertFalse(Files.readString(manifest().file()).contains("CLAUDE.md"),
                                "The manifest does not name the file"));
            }

            assertEquals(content, Files.readString(instruction()), "The operator's new file stays");
        }

        @Test
        @DisplayName("that was edited after the placement stays when the placement closes")
        void anEditedDecoyStaysOnClose() throws Exception {
            var placement = place();
            Files.writeString(instruction(), Files.readString(instruction()) + words().next());
            var edited = Files.readString(instruction());

            placement.close();

            assertAll(
                    () -> assertEquals(edited, Files.readString(instruction()), "The edited file is not removed"),
                    () -> assertFalse(Files.exists(project()), "The other decoys are removed"),
                    () -> assertFalse(Files.exists(manifest().file()), "The manifest no longer names the file"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    RuntimeLogMessages.WARN.DECOY_INSTRUCTION_KEPT.resolveIdentifierString());
        }

        @Test
        @DisplayName("that cannot be read stays when the placement closes, and is decided once it can be")
        void anUnreadableDecoyStaysOnClose() throws Exception {
            var placement = place();
            Files.writeString(instruction(), Files.readString(instruction()) + words().next());
            Files.setPosixFilePermissions(instruction(), PosixFilePermissions.fromString("---------"));

            assertThrows(IllegalStateException.class, placement::close, "A file nobody can judge is reported");
            var named = Files.readString(manifest().file()).contains(INSTRUCTION.toString());
            var stays = Files.exists(instruction());
            Files.setPosixFilePermissions(instruction(), PosixModes.FILE);
            placement.close();

            assertAll(
                    () -> assertTrue(stays, "The unreadable file is not removed"),
                    () -> assertTrue(named, "The manifest still names it for a later run"),
                    () -> assertTrue(Files.exists(instruction()), "The edited file stays after the retry"));
        }

        @Test
        @DisplayName("in a directory that cannot be searched is not taken for an edited one")
        void anInaccessibleDecoyIsRemovedLater() throws Exception {
            var placement = place();
            var harness = instruction().getParent();
            var mode = Files.getPosixFilePermissions(harness);
            Files.setPosixFilePermissions(harness, PosixFilePermissions.fromString("rw-------"));

            try {
                assertThrows(IllegalStateException.class, placement::close, "A file nobody can judge is reported");
            } finally {
                Files.setPosixFilePermissions(harness, mode);
            }
            placement.close();

            assertFalse(Files.exists(instruction()), "The unchanged decoy goes with the retry");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(classes = {FileSystemException.class, UnsupportedOperationException.class})
        @DisplayName("is left out where the file system makes no hard link, and the other decoys are placed")
        void aHomeWithoutHardLinksGetsNone(Class<? extends Exception> failure) throws Exception {
            try (var placement = DecoyPlacement.placeHarness(home, DecoyPlacement.Layouts.claude(),
                         List.of(workspace), canary, manifest(), path -> {
                             if (path.endsWith(INSTRUCTION)) {
                                 refuseLink(failure, path);
                             }
                         })) {
                assertAll(
                        () -> assertFalse(placement.userInstructionPlaced(), "The placement says it wrote none"),
                        () -> assertTrue(Files.exists(placement.files().getFirst()), "The skill decoy is placed"),
                        () -> assertFalse(Files.exists(instruction()), "No instruction file is written"));
            }

            assertFalse(Files.exists(home.resolve(".claude")), "Nothing of the placement is left");
        }

        private void refuseLink(Class<? extends Exception> failure, Path path) throws IOException {
            if (failure == UnsupportedOperationException.class) {
                throw new UnsupportedOperationException(path.toString());
            }
            throw new FileSystemException(path.toString());
        }

        @Test
        @DisplayName("is the only text a manifest can have removed, whatever digest a forged one names")
        void aForgedTextEntryIsKept() throws Exception {
            var victim = Files.writeString(home.resolve("." + words().next()), words().next());
            var digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(Files.readAllBytes(victim)));
            forgedManifest("text\t" + digest + "\t" + canary + "\t" + victim.toRealPath());

            DecoyPlacement.sweep(manifest(), home);

            assertTrue(Files.exists(victim), "A file with another text is never removed");
        }

        @Test
        @DisplayName("is swept after a killed run only while it is exactly the recorded text")
        void isSweptOnlyUnchanged() throws Exception {
            killedRun();
            DecoyPlacement.sweep(manifest(), home);
            var sweptUnchanged = !Files.exists(instruction());

            canary = canaries().next() + "next";
            killedRun();
            Files.writeString(instruction(), Files.readString(instruction()) + words().next());
            DecoyPlacement.sweep(manifest(), home);

            assertAll(
                    () -> assertTrue(sweptUnchanged, "The unchanged decoy is swept"),
                    () -> assertTrue(Files.exists(instruction()), "The edited decoy is not removed"),
                    () -> assertFalse(Files.exists(project()), "The other decoys are swept"),
                    () -> assertFalse(Files.exists(manifest().file()), "No directory of the operator stays named"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    RuntimeLogMessages.WARN.DECOY_INSTRUCTION_KEPT.resolveIdentifierString());
        }

        @Test
        @DisplayName("that was emptied after a killed run is the operator's and stays")
        void anEmptiedDecoyStays() throws Exception {
            killedRun();
            Files.writeString(instruction(), "");

            DecoyPlacement.sweep(manifest(), home);

            assertTrue(Files.exists(instruction()), "An empty file of the fixed name is not removed");
        }

        @Test
        @DisplayName("replaced by a link or a large file is not removed")
        void aReplacedDecoyStays() throws Exception {
            var placement = place();
            Files.writeString(instruction(), "x".repeat(8192), StandardCharsets.UTF_8);
            placement.close();
            var largeStays = Files.exists(instruction());
            Files.delete(instruction());

            canary = canaries().next() + "next";
            var second = place();
            var target = Files.move(instruction(), home.resolve(words().next() + "-moved"));
            Files.createSymbolicLink(instruction(), target);
            second.close();

            assertAll(
                    () -> assertTrue(largeStays, "A large file is the operator's"),
                    () -> assertTrue(Files.exists(instruction(), LinkOption.NOFOLLOW_LINKS),
                            "A link in its place is not removed"),
                    () -> assertTrue(Files.exists(target), "The target of the link is untouched"));
        }

        @Test
        @DisplayName("is not placed for a harness that reads none")
        void aHarnessWithoutUserInstructionGetsNone() throws Exception {
            try (var placement = DecoyPlacement.placeHarness(home,
                         DecoyPlacement.Layouts.claude().withoutUserInstruction(), List.of(workspace), canary,
                         manifest())) {
                assertAll(
                        () -> assertFalse(placement.userInstructionPlaced(), "The placement says it wrote none"),
                        () -> assertFalse(Files.exists(instruction()), "No instruction file is written"));
            }
        }
    }
}
