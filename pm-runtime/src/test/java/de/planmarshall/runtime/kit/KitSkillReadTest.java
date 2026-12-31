/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import static de.planmarshall.runtime.kit.KitIntakeFixture.directoryRequest;
import static de.planmarshall.runtime.kit.KitIntakeFixture.skillFiles;
import static de.planmarshall.runtime.kit.KitIntakeFixture.write;
import static de.planmarshall.runtime.kit.KitItemFixtures.QUARKUS_LABELS;
import static de.planmarshall.runtime.kit.KitItemFixtures.id;
import static de.planmarshall.runtime.kit.KitItemFixtures.word;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.easymock.EasyMock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.runtime.kit.KitIntakePorts.SkillRules;
import de.planmarshall.runtime.kit.KitSkillRead.Result;

/**
 * The read of a registered skill (Kits § The Machine Registry; Kits § Intake): a file changed, missing or added, or
 * content level 1 refuses, refuses the read and writes the status {@code refused}; an unchanged skill is served and the
 * revision stays; a concurrent writer's entry and the intake window leave the entry as it was rendered.
 */
@EnableGeneratorController
@DisplayName("Kit registered skill read")
class KitSkillReadTest {

    private static final KitIntakePorts.ToolBounds BOUNDS = new KitIntakePorts.ToolBounds(256, 2048);

    @TempDir
    Path base;

    @TempDir
    Path outside;

    private KitIntakeFixture fixture;
    private final String itemId = id("sk");
    private final String provides = "standards:" + word();

    @BeforeEach
    void createFixture() {
        fixture = new KitIntakeFixture(base);
        primeRulesAccepting();
    }

    private void primeRulesAccepting() {
        expect(fixture.rules.check(anyString(), anyObject()))
                .andReturn(new SkillRules.Reading(List.of(), word(), List.of())).anyTimes();
        replay(fixture.rules);
    }

    private KitItemRecord install(Map<String, String> files) {
        var directory = KitIntakeRecorder.skillDirectory(base, itemId);
        write(directory, files);
        Map<String, String> digests;
        try {
            digests = KitLevelOne.read(directory).digests();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var item = KitItemFixtures.skill(itemId).toBuilder().digests(digests).build();
        return fixture.registry.add(item, fixture.registry.read().revision()).registered().get(itemId);
    }

    private KitSkillRead reader() {
        return new KitSkillRead(base, fixture.registry, fixture.rules, BOUNDS);
    }

    private Result read() {
        return reader().read(itemId).orElseThrow();
    }

    private static String refusalReason(Result result) {
        return assertInstanceOf(Result.Refused.class, result, "the read should be refused").reason();
    }

    @Nested
    @DisplayName("The files on disk")
    class FilesOnDisk {

        @Test
        @DisplayName("an unchanged skill is served and the revision stays")
        void unchangedServed() {
            var item = install(skillFiles());
            var revision = fixture.registry.read().revision();

            var result = read();

            assertAll(
                    () -> assertEquals(item, assertInstanceOf(Result.Served.class, result,
                            "the registered skill is served").item(), "the served skill is the recorded item"),
                    () -> assertEquals(revision, fixture.registry.read().revision(),
                            "the revision stays unchanged"));
        }

        @Test
        @DisplayName("a changed file refuses the read and leaves the entry refused")
        void changedFile() throws Exception {
            install(skillFiles());
            var installed = KitIntakeRecorder.skillDirectory(base, itemId).resolve(KitDigests.SKILL_FILE);
            Files.writeString(installed, "# " + word() + "\n");

            var result = read();
            var recorded = fixture.registry.read().registered().get(itemId);

            assertAll(
                    () -> assertEquals(KitLevelOneReport.CONTENT_CHANGED, refusalReason(result),
                            "a changed file has the content_changed reason"),
                    () -> assertEquals(KitStatus.refused(KitLevelOneReport.CONTENT_CHANGED), recorded.status(),
                            "the entry records the refusal"),
                    () -> assertEquals("changed", assertInstanceOf(Result.Refused.class, result,
                                    "the read is refused by the content").report().findings().getFirst().rule(),
                            "the report names the changed file"));
        }

        @Test
        @DisplayName("a missing file refuses the read and leaves the entry refused")
        void missingFile() throws Exception {
            var files = new LinkedHashMap<>(skillFiles());
            install(files);
            var supporting = files.keySet().stream().filter(name -> !KitDigests.SKILL_FILE.equals(name))
                    .findFirst().orElseThrow();
            Files.delete(KitIntakeRecorder.skillDirectory(base, itemId).resolve(supporting));

            var result = read();

            assertAll(
                    () -> assertEquals(KitLevelOneReport.CONTENT_CHANGED, refusalReason(result),
                            "a missing file counts as changed"),
                    () -> assertEquals(KitStatus.refused(KitLevelOneReport.CONTENT_CHANGED),
                            fixture.registry.read().registered().get(itemId).status(), "the entry is refused"));
        }

        @Test
        @DisplayName("a missing SKILL.md counts as content changed, not bounds exceeded")
        void missingSkillFile() throws Exception {
            install(skillFiles());
            Files.delete(KitIntakeRecorder.skillDirectory(base, itemId).resolve(KitDigests.SKILL_FILE));

            var result = read();

            assertAll(
                    () -> assertEquals(KitLevelOneReport.CONTENT_CHANGED, refusalReason(result),
                            "a missing SKILL.md counts as changed"),
                    () -> assertEquals(KitStatus.refused(KitLevelOneReport.CONTENT_CHANGED),
                            fixture.registry.read().registered().get(itemId).status(), "the entry is refused"));
        }

        @Test
        @DisplayName("a missing directory counts as changed and refuses the entry")
        void missingDirectory() {
            install(skillFiles());
            KitIntakeRecorder.delete(KitIntakeRecorder.skillDirectory(base, itemId));

            var result = read();

            assertAll(
                    () -> assertEquals(KitLevelOneReport.CONTENT_CHANGED, refusalReason(result),
                            "a missing directory counts as changed"),
                    () -> assertEquals(KitStatus.refused(KitLevelOneReport.CONTENT_CHANGED),
                            fixture.registry.read().registered().get(itemId).status(), "the entry is refused"));
        }

        @Test
        @DisplayName("an added file refuses the read and leaves the entry refused")
        void addedFile() throws Exception {
            install(skillFiles());
            Files.writeString(KitIntakeRecorder.skillDirectory(base, itemId).resolve(word() + ".md"),
                    "# " + word() + "\n");

            var result = read();

            assertAll(
                    () -> assertEquals(KitLevelOneReport.CONTENT_CHANGED, refusalReason(result),
                            "an added file has the content_changed reason"),
                    () -> assertEquals(KitStatus.refused(KitLevelOneReport.CONTENT_CHANGED),
                            fixture.registry.read().registered().get(itemId).status(), "the entry is refused"));
        }

        @Test
        @DisplayName("content level 1 refuses refuses the read with the reason of level 1")
        void contentRefusedByLevelOne() throws Exception {
            install(skillFiles());
            Files.writeString(KitIntakeRecorder.skillDirectory(base, itemId).resolve(KitDigests.SKILL_FILE),
                    "<script>" + word() + "</script>\n");

            var result = read();

            assertAll(
                    () -> assertEquals(KitLevelOneReport.CONTENT_REFUSED, refusalReason(result),
                            "the level 1 reason is reported"),
                    () -> assertEquals(KitStatus.refused(KitLevelOneReport.CONTENT_REFUSED),
                            fixture.registry.read().registered().get(itemId).status(), "the entry is refused"));
        }

        @Test
        @DisplayName("a rule checker violation refuses the read with rule_violation")
        void ruleViolationRefused() {
            install(skillFiles());
            SkillRules rules = EasyMock.createMock(SkillRules.class);
            expect(rules.check(anyString(), anyObject())).andReturn(new SkillRules.Reading(
                    List.of(new SkillRules.Violation(KitDigests.SKILL_FILE, "frontmatter", null)), word(), List.of()))
                    .anyTimes();
            replay(rules);

            var result = new KitSkillRead(base, fixture.registry, rules, BOUNDS).read(itemId).orElseThrow();

            assertAll(
                    () -> assertEquals(KitLevelOneReport.RULE_VIOLATION, refusalReason(result),
                            "the rule checker reason is reported"),
                    () -> assertEquals(KitStatus.refused(KitLevelOneReport.RULE_VIOLATION),
                            fixture.registry.read().registered().get(itemId).status(), "the entry is refused"));
        }

        @Test
        @DisplayName("an unreadable directory refuses the read and writes no status")
        void unreadableDirectory() throws Exception {
            install(skillFiles());
            var directory = KitIntakeRecorder.skillDirectory(base, itemId);
            var revision = fixture.registry.read().revision();
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("---------"));
            try {
                var result = read();

                assertAll(
                        () -> assertEquals(KitLevelOneReport.FILE_UNREADABLE, refusalReason(result),
                                "an unreadable directory is refused"),
                        () -> assertEquals(revision, fixture.registry.read().revision(),
                                "no status is written"),
                        () -> assertEquals(KitStatus.active(),
                                fixture.registry.read().registered().get(itemId).status(), "the entry stays active"));
            } finally {
                Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
            }
        }

        @Test
        @DisplayName("a read-only skill directory refuses the read and writes no status")
        void readOnlyDirectory() throws Exception {
            install(skillFiles());
            var directory = KitIntakeRecorder.skillDirectory(base, itemId);
            var original = Files.getPosixFilePermissions(directory);
            var revision = fixture.registry.read().revision();
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("r--------"));
            try {
                var result = read();

                assertAll("The read-only skill directory",
                        () -> assertEquals(KitLevelOneReport.FILE_UNREADABLE, refusalReason(result),
                                "a directory without file metadata is refused"),
                        () -> assertEquals(revision, fixture.registry.read().revision(),
                                "no status is written for the read-only directory"),
                        () -> assertEquals(KitStatus.active(),
                                fixture.registry.read().registered().get(itemId).status(),
                                "the entry stays active for the read-only directory"));
            } finally {
                Files.setPosixFilePermissions(directory, original);
            }
        }

        @Test
        @DisplayName("an unsearchable skills directory refuses the read and writes no status")
        void unsearchableSkillsDirectory() throws Exception {
            install(skillFiles());
            var parent = KitIntakeRecorder.skillDirectory(base, itemId).getParent();
            var original = Files.getPosixFilePermissions(parent);
            var revision = fixture.registry.read().revision();
            Files.setPosixFilePermissions(parent, PosixFilePermissions.fromString("---------"));
            try {
                var result = read();

                assertAll("The unsearchable skills directory",
                        () -> assertEquals(KitLevelOneReport.FILE_UNREADABLE, refusalReason(result),
                                "an unsearchable parent directory is refused"),
                        () -> assertEquals(revision, fixture.registry.read().revision(),
                                "no status is written for the unsearchable parent"),
                        () -> assertEquals(KitStatus.active(),
                                fixture.registry.read().registered().get(itemId).status(),
                                "the entry stays active for the unsearchable parent"));
            } finally {
                Files.setPosixFilePermissions(parent, original);
            }
        }
    }

    @Nested
    @DisplayName("A refusal and its entry")
    class RefusalAndEntry {

        @Test
        @DisplayName("a refused skill whose files are restored by hand is still refused")
        void restoredFilesStillRefused() throws Exception {
            var item = install(skillFiles());
            var installed = KitIntakeRecorder.skillDirectory(base, itemId).resolve(KitDigests.SKILL_FILE);
            var original = Files.readAllBytes(installed);
            Files.writeString(installed, "# " + word() + "\n");
            read();
            Files.write(installed, original);
            var restored = KitLevelOne.read(KitIntakeRecorder.skillDirectory(base, itemId)).digests();

            var result = read();

            assertAll(
                    () -> assertEquals(item.digests(), restored, "the restored files match the recorded digests"),
                    () -> assertEquals(KitLevelOneReport.CONTENT_CHANGED, refusalReason(result),
                            "the recorded refusal reason is kept"),
                    () -> assertEquals(KitStatus.refused(KitLevelOneReport.CONTENT_CHANGED),
                            fixture.registry.read().registered().get(itemId).status(), "the item stays refused"));
        }

        @Test
        @DisplayName("a second read of a refused item writes nothing")
        void secondReadWritesNothing() throws Exception {
            install(skillFiles());
            Files.writeString(KitIntakeRecorder.skillDirectory(base, itemId).resolve(KitDigests.SKILL_FILE),
                    "# " + word() + "\n");
            read();
            var revision = fixture.registry.read().revision();
            var before = Files.readAllBytes(base.resolve("kit/registry.json"));

            var result = read();

            assertAll(
                    () -> assertInstanceOf(Result.Refused.class, result, "the read still refuses"),
                    () -> assertEquals(revision, fixture.registry.read().revision(),
                            "a second read leaves the revision"),
                    () -> assertTrue(Arrays.equals(before,
                                    Files.readAllBytes(base.resolve("kit/registry.json"))),
                            "a second read leaves the document"));
        }

        @Test
        @DisplayName("the refusal loses the pin of an update_available item")
        void refusalLosesTheNewPin() throws Exception {
            var item = install(skillFiles());
            var newer = new KitSource(KitSourceKind.GIT, item.source().location(), item.source().subpath(),
                    KitItemFixtures.commit(), null);
            fixture.registry.changeStatus(itemId, KitStatus.updateAvailable(newer), fixture.registry.read().revision());
            Files.writeString(KitIntakeRecorder.skillDirectory(base, itemId).resolve(KitDigests.SKILL_FILE),
                    "# " + word() + "\n");

            read();

            var status = fixture.registry.read().registered().get(itemId).status();
            assertAll(
                    () -> assertEquals(KitStatus.State.REFUSED, status.state(), "the status is refused"),
                    () -> assertNull(status.newSource(), "the update pin is gone"));
        }

        @Test
        @DisplayName("a concurrent change of the entry keeps the other writer's entry")
        void concurrentEntryKept() throws Exception {
            var item = install(skillFiles());
            var changedDigests = new LinkedHashMap<>(item.digests());
            changedDigests.put(KitDigests.SKILL_FILE, KitVerdictCache.digest(("# " + word() + "\n").getBytes(UTF_8)));
            var other = item.toBuilder().digests(changedDigests).build();
            Files.writeString(KitIntakeRecorder.skillDirectory(base, itemId).resolve(KitDigests.SKILL_FILE),
                    "# " + word() + "\n");
            SkillRules rules = EasyMock.createMock(SkillRules.class);
            expect(rules.check(anyString(), anyObject())).andAnswer(() -> {
                fixture.registry.update(other, fixture.registry.read().revision());
                return new SkillRules.Reading(List.of(), word(), List.of());
            });
            replay(rules);

            var result = new KitSkillRead(base, fixture.registry, rules, BOUNDS).read(itemId).orElseThrow();

            assertAll(
                    () -> assertInstanceOf(Result.Refused.class, result, "the read still refuses"),
                    () -> assertEquals(other, fixture.registry.read().registered().get(itemId),
                            "the other writer's entry stands"));
        }

        @Test
        @DisplayName("a stale marker of an ended process does not suppress the refusal write")
        void staleMarkerIsIgnored() {
            var item = install(skillFiles());
            var updatedDigests = new LinkedHashMap<>(item.digests());
            updatedDigests.put(KitDigests.SKILL_FILE,
                    KitVerdictCache.digest(("# " + word() + "\n").getBytes(UTF_8)));
            var updated = item.toBuilder().digests(updatedDigests).build();
            fixture.registry.update(updated, fixture.registry.read().revision());
            var marker = KitIntakeRecorder.inProgressMarker(base, itemId);
            try {
                Files.createDirectories(marker.getParent());
                Files.createDirectories(KitIntakeRecorder.area(base, "intake"));
                Files.writeString(marker, "999999999\n-\nintake");
                var result = read();

                assertAll(
                        () -> assertInstanceOf(Result.Refused.class, result,
                                "the read refuses with a stale marker"),
                        () -> assertEquals(KitStatus.refused(KitLevelOneReport.CONTENT_CHANGED),
                                fixture.registry.read().registered().get(itemId).status(),
                                "the stale marker lets the refusal be written"));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } finally {
                try {
                    Files.deleteIfExists(marker);
                } catch (IOException _) {
                    // the test's temp directory is removed by JUnit
                }
            }
        }

        @Test
        @DisplayName("a read in a locked intake window refuses and leaves the entry as the intake recorded it")
        void intakeWindowWritesNothing() {
            var item = install(skillFiles());
            var updatedDigests = new LinkedHashMap<>(item.digests());
            updatedDigests.put(KitDigests.SKILL_FILE,
                    KitVerdictCache.digest(("# " + word() + "\n").getBytes(UTF_8)));
            var updated = item.toBuilder().digests(updatedDigests).build();
            var revision = fixture.registry.update(updated, fixture.registry.read().revision()).revision();
            var marker = KitIntakeRecorder.inProgressMarker(base, itemId);
            Process holder = null;
            try {
                Files.createDirectories(marker.getParent());
                Files.createDirectories(KitIntakeRecorder.area(base, "intake"));
                Files.writeString(marker, "999999999\n-\nintake");
                holder = KitIntakeMarkerProcess.lock(marker);
                var result = read();

                assertAll(
                        () -> assertInstanceOf(Result.Refused.class, result, "the read refuses in the window"),
                        () -> assertEquals(revision, fixture.registry.read().revision(),
                                "the intake's revision stands"),
                        () -> assertEquals(updated, fixture.registry.read().registered().get(itemId),
                                "the entry stays as the intake recorded it"));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            } finally {
                if (holder != null) {
                    KitIntakeMarkerProcess.unlock(holder);
                }
                try {
                    Files.deleteIfExists(marker);
                } catch (IOException _) {
                    // the test's temp directory is removed by JUnit
                }
            }
        }
    }

    @Nested
    @DisplayName("The way back through the intake")
    class WayBack {

        private KitIntake intake;
        private Path directory;

        @BeforeEach
        void startIntake() {
            fixture = new KitIntakeFixture(base);
            fixture.rulesAccept().screenerClean().labellerSilent();
            intake = fixture.start();
            directory = write(outside.resolve(id("a")), skillFiles());
            var waiting = assertInstanceOf(KitIntakeStep.Proposed.class,
                    intake.add(directoryRequest(itemId, directory)), "the skill waits for confirmation");
            assertInstanceOf(KitIntakeStep.Recorded.class,
                    intake.confirm(waiting, fixture.confirmation(QUARKUS_LABELS, provides)), "the skill is recorded");
        }

        private Result readWithFixture() {
            return new KitSkillRead(base, fixture.registry, fixture.rules, BOUNDS).read(itemId).orElseThrow();
        }

        @Test
        @DisplayName("a confirmation writes the marker before its registry write and clears it after failure")
        void confirmationKeepsTheMarkerDuringCommit() throws Exception {
            var installed = KitIntakeRecorder.skillDirectory(base, itemId).resolve(KitDigests.SKILL_FILE);
            Files.writeString(installed, "# " + word() + "\n");
            var waiting = assertInstanceOf(KitIntakeStep.Proposed.class,
                    intake.update(directoryRequest(itemId, directory)), "the active item reaches the confirmation");
            var seen = new AtomicBoolean();
            var otherProcessSeen = new AtomicBoolean();
            var readDuring = new AtomicReference<Result>();
            var statusDuring = new AtomicReference<KitStatus>();
            fixture.storeWritesBeforeTheFailure = 0;
            fixture.nextStoreWriteFails = true;
            fixture.beforeStoreWriteFails = () -> {
                seen.set(KitIntakeRecorder.intakeInProgress(base, itemId));
                otherProcessSeen.set(KitIntakeMarkerProcess.probe(base, itemId));
                readDuring.set(new KitSkillRead(base, fixture.registry, fixture.rules, BOUNDS).read(itemId).orElseThrow());
                statusDuring.set(fixture.registry.read().registered().get(itemId).status());
            };

            var step = intake.confirm(waiting, fixture.confirmation(QUARKUS_LABELS, provides));

            assertAll("The intake marker",
                    () -> assertTrue(seen.get(), "the marker is present during the commit"),
                    () -> assertTrue(otherProcessSeen.get(), "another process sees the marker live"),
                    () -> assertInstanceOf(Result.Refused.class, readDuring.get(),
                            "a read in the window refuses without writing"),
                    () -> assertEquals(KitStatus.active(), statusDuring.get(),
                            "the entry stays as the intake recorded it"),
                    () -> assertInstanceOf(KitIntakeStep.Proposed.class, step, "the failed confirmation waits"),
                    () -> assertFalse(KitIntakeRecorder.intakeInProgress(base, itemId),
                            "the marker is cleared after the failure"));
        }

        @Test
        @DisplayName("same-JVM probes racing a confirmation start leave the marker locked for other processes")
        void concurrentProbesDuringConfirmationStart() throws Exception {
            var installed = KitIntakeRecorder.skillDirectory(base, itemId).resolve(KitDigests.SKILL_FILE);
            Files.writeString(installed, "# " + word() + "\n");
            var waiting = assertInstanceOf(KitIntakeStep.Proposed.class,
                    intake.update(directoryRequest(itemId, directory)), "the item reaches the confirmation");
            fixture.nextStoreWriteFails = true;
            var running = new AtomicBoolean(true);
            var started = new CountDownLatch(1);
            var probes = Thread.ofPlatform().name("kit-marker-probe").start(() -> {
                started.countDown();
                while (running.get()) {
                    KitIntakeRecorder.intakeInProgress(base, itemId);
                    Thread.yield();
                }
            });
            var otherProcessLive = new AtomicBoolean();
            try {
                started.await();
                fixture.beforeStoreWriteFails = () -> otherProcessLive.set(KitIntakeMarkerProcess.probe(base, itemId));
                var step = intake.confirm(waiting, fixture.confirmation(QUARKUS_LABELS, provides));

                assertAll("The racing probes",
                        () -> assertInstanceOf(KitIntakeStep.Proposed.class, step, "the failed confirmation waits"),
                        () -> assertTrue(otherProcessLive.get(), "another process sees the marker live"));
            } finally {
                running.set(false);
                probes.join(30_000);
            }
        }

        @Test
        @DisplayName("a marker left after a failed confirmation does not suppress a later refusal write")
        void leftoverMarkerOfFailedConfirmationIsStale() throws Exception {
            var installed = KitIntakeRecorder.skillDirectory(base, itemId).resolve(KitDigests.SKILL_FILE);
            Files.writeString(installed, "# " + word() + "\n");
            var waiting = assertInstanceOf(KitIntakeStep.Proposed.class,
                    intake.update(directoryRequest(itemId, directory)), "the item reaches the confirmation");
            fixture.nextStoreWriteFails = true;
            assertInstanceOf(KitIntakeStep.Proposed.class,
                    intake.confirm(waiting, fixture.confirmation(QUARKUS_LABELS, provides)), "the confirmation fails");
            var marker = KitIntakeRecorder.inProgressMarker(base, itemId);
            var started = ProcessHandle.current().info().startInstant().map(Object::toString).orElse("-");
            Files.createDirectories(marker.getParent());
            Files.createDirectories(KitIntakeRecorder.area(base, fixture.intakeId));
            Files.writeString(marker, ProcessHandle.current().pid() + "\n" + started + "\n" + fixture.intakeId);
            Files.writeString(installed, "# " + word() + "\n");

            var result = readWithFixture();
            var otherProcessLive = KitIntakeMarkerProcess.probe(base, itemId);

            assertAll("The leftover marker",
                    () -> assertInstanceOf(Result.Refused.class, result, "the read refuses the changed skill"),
                    () -> assertFalse(KitIntakeRecorder.intakeInProgress(base, itemId), "the leftover marker is stale"),
                    () -> assertFalse(otherProcessLive, "another process sees the leftover marker stale"),
                    () -> assertEquals(KitStatus.refused(KitLevelOneReport.CONTENT_CHANGED),
                            fixture.registry.read().registered().get(itemId).status(),
                            "the refusal is written despite the leftover marker"));
        }

        @Test
        @DisplayName("kit update makes a refused item active again, also after its files were restored by hand")
        void updateMakesActiveAgain() throws Exception {
            var installed = KitIntakeRecorder.skillDirectory(base, itemId).resolve(KitDigests.SKILL_FILE);
            var original = Files.readAllBytes(installed);
            Files.writeString(installed, "# " + word() + "\n");
            readWithFixture();
            Files.write(installed, original);
            var recorded = fixture.registry.read().registered().get(itemId);
            var restored = KitLevelOne.read(KitIntakeRecorder.skillDirectory(base, itemId)).digests();

            assertAll("The restored files",
                    () -> assertEquals(recorded.digests(), restored, "the restored files match the recorded digests"));

            var waiting = assertInstanceOf(KitIntakeStep.Proposed.class,
                    intake.update(directoryRequest(itemId, directory)), "the refused item reaches the confirmation");
            var item = assertInstanceOf(KitIntakeStep.Recorded.class,
                    intake.confirm(waiting, fixture.confirmation(QUARKUS_LABELS, provides)),
                    "the confirmation records the item").item();

            assertEquals(KitStatus.active(), item.status(), "the confirmation makes the item active");
        }
    }
}
