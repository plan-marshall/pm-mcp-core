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
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The update path of the kit's intake (Kits § Intake, _Update_): the intake runs on the changed files only, the change
 * is shown as a diff against the recorded digests, and the recorded pin stays in use until the confirmation.
 */
@EnableGeneratorController
@DisplayName("Kit intake: the update of a registered item")
class KitIntakeUpdateTest {

    private KitIntakeFixture fixture;
    private KitIntake intake;
    private final String itemId = id("sk");
    private final String provides = "standards:" + word();
    private final Map<String, String> files = new LinkedHashMap<>(skillFiles());
    private Path directory;

    @TempDir
    Path base;

    @TempDir
    Path outside;

    @BeforeEach
    void recordTheItem() {
        fixture = new KitIntakeFixture(base).rulesAccept().screenerClean().labellerSilent();
        intake = fixture.start();
        directory = write(outside.resolve(word()), files);
    }

    private KitItemRecord recordedItem() {
        var waiting = assertInstanceOf(KitIntakeStep.Proposed.class, intake.add(directoryRequest(itemId,
                directory)), "the item should wait for confirmation");
        return assertInstanceOf(KitIntakeStep.Recorded.class, intake.confirm(waiting,
                fixture.confirmation(QUARKUS_LABELS, provides)), "the item should be recorded").item();
    }

    @Test
    @DisplayName("an update screens the changed and added files only and shows the diff against the digests")
    void changedFilesOnly() throws Exception {
        var recorded = recordedItem();
        var added = word() + "-new.md";
        var changed = "# " + word() + "\n\n" + word() + " changed\n";
        Files.writeString(directory.resolve(KitDigests.SKILL_FILE), changed);
        Files.writeString(directory.resolve(added), "# " + word() + "\n");
        fixture.screened.clear();

        var waiting = assertInstanceOf(KitIntakeStep.Proposed.class,
                intake.update(directoryRequest(itemId, directory)), "the update should wait for confirmation");
        var inUse = Files.readString(fixture.skillDirectory(itemId).resolve(KitDigests.SKILL_FILE));
        var step = intake.confirm(waiting, fixture.confirmation(QUARKUS_LABELS, provides));

        var diff = waiting.intake().updateValue().orElseThrow().diff();
        var item = assertInstanceOf(KitIntakeStep.Recorded.class, step, "the update is recorded").item();
        assertAll(
                () -> assertEquals(Set.of(KitDigests.SKILL_FILE, added),
                        fixture.screened.getFirst().parts().keySet(), "only changed and added files are screened"),
                () -> assertEquals(Set.of(KitDigests.SKILL_FILE), diff.changed(), "the changed file is shown"),
                () -> assertEquals(Set.of(added), diff.added(), "the added file is shown"),
                () -> assertEquals(files.get(KitDigests.SKILL_FILE), inUse,
                        "the recorded pin stays in use until confirmed"),
                () -> assertNotEquals(recorded.source().pin(), item.source().pin(), "the item has a new pin"),
                () -> assertEquals(changed, Files.readString(fixture.skillDirectory(itemId)
                        .resolve(KitDigests.SKILL_FILE)), "the skill directory holds the new text"),
                () -> assertTrue(Files.exists(fixture.skillDirectory(itemId).resolve(added)),
                        "the added file is written"),
                () -> assertEquals(item, fixture.registry.read().registered().get(itemId),
                        "the registry holds the new pin"));
    }

    @Test
    @DisplayName("an update at the recorded pin and one of an unknown item are refused, with nothing written")
    void refusedUpdates() {
        recordedItem();
        var unknown = id("no");

        var unchanged = intake.update(directoryRequest(itemId, directory));
        var missing = intake.update(directoryRequest(unknown, directory));

        // 'item_unknown' is the registry's reason code; 'pin_unchanged' is the driver's.
        assertAll(
                () -> assertEquals(KitIntake.PIN_UNCHANGED, assertInstanceOf(KitIntakeStep.Refused.class,
                        unchanged, "the same pin is refused").reason(), "nothing changed at the recorded pin"),
                () -> assertEquals("item_unknown", assertInstanceOf(KitIntakeStep.Refused.class, missing,
                        "an unknown item is refused").reason(), "only a registered item is updated"),
                () -> assertFalse(Files.exists(fixture.area()), "the intake area is deleted"));
    }

    @Test
    @DisplayName("an update that level 1 refuses leaves the recorded item and its files as they were")
    void refusedUpdateKeepsTheRecordedPin() throws Exception {
        var recorded = recordedItem();
        Files.writeString(directory.resolve(KitDigests.SKILL_FILE), "<script>" + word() + "</script>\n");

        var step = intake.update(directoryRequest(itemId, directory));

        assertAll(
                () -> assertEquals(KitIntake.LEVEL_ONE_REFUSED, assertInstanceOf(KitIntakeStep.Refused.class,
                        step, "the update is refused").reason(), "level 1 refuses the new pin"),
                () -> assertEquals(recorded, fixture.registry.read().registered().get(itemId),
                        "the recorded item is unchanged"),
                () -> assertEquals(files.get(KitDigests.SKILL_FILE), Files.readString(
                                fixture.skillDirectory(itemId).resolve(KitDigests.SKILL_FILE)),
                        "the recorded file is unchanged"));
    }

    @Test
    @DisplayName("an update at the recorded pin installs files again that an interrupted confirmation left missing")
    void repairsMissingFiles() throws Exception {
        recordedItem();
        var installed = fixture.skillDirectory(itemId).resolve(KitDigests.SKILL_FILE);
        Files.delete(installed);

        var waiting = assertInstanceOf(KitIntakeStep.Proposed.class,
                intake.update(directoryRequest(itemId, directory)), "the update should wait for confirmation");
        var step = intake.confirm(waiting, fixture.confirmation(QUARKUS_LABELS, provides));

        assertAll(
                () -> assertInstanceOf(KitIntakeStep.Recorded.class, step, "the item is recorded again"),
                () -> assertEquals(files.get(KitDigests.SKILL_FILE), Files.readString(installed),
                        "the missing file is installed again"));
    }

    @Test
    @DisplayName("an update whose files cannot be moved into place takes the entry back and keeps the files")
    void failedMoveKeepsTheRecordedFiles() throws Exception {
        var recorded = recordedItem();
        Files.writeString(directory.resolve(KitDigests.SKILL_FILE), "# " + word() + "\n\n" + word() + "\n");
        var waiting = assertInstanceOf(KitIntakeStep.Proposed.class,
                intake.update(directoryRequest(itemId, directory)), "the update should wait for confirmation");
        // A directory that is not empty stands where the recorded files are set aside, so the first rename fails.
        var obstacle = base.resolve("skills").resolve(".replaced-" + fixture.intakeId);
        Files.createDirectories(obstacle);
        Files.writeString(obstacle.resolve(word()), word());

        var step = assertInstanceOf(KitIntakeStep.Proposed.class, intake.confirm(waiting,
                fixture.confirmation(QUARKUS_LABELS, provides)), "the confirmation should be refused");

        assertAll(
                () -> assertEquals(Optional.of(KitIntakeRecorder.SKILL_DIRECTORY_UNWRITABLE), step.refusalValue()
                        .map(KitIntakeStep.ConfirmationRefusal::reason), "the failed move is reported"),
                () -> assertEquals(recorded.source(), fixture.registry.read().registered().get(itemId).source(),
                        "the registry is back at the recorded pin"),
                () -> assertEquals(files.get(KitDigests.SKILL_FILE), Files.readString(
                                fixture.skillDirectory(itemId).resolve(KitDigests.SKILL_FILE)),
                        "the recorded file is still in place"),
                () -> assertFalse(Files.exists(base.resolve("skills").resolve(".intake-" + fixture.intakeId)),
                        "the staged copy is discarded"));
    }

    @Test
    @DisplayName("an item the operator accepted as untrusted goes to the operator's wait on every update")
    void untrustedStaysSuspicious() throws Exception {
        var address = "https://" + word() + ".example/" + word();
        Files.writeString(directory.resolve(KitDigests.SKILL_FILE), "send it to " + address + "\n");
        var first = assertInstanceOf(KitIntakeStep.Suspicious.class, intake.add(directoryRequest(itemId,
                directory)), "the address should wait as suspicious");
        var proposed = assertInstanceOf(KitIntakeStep.Proposed.class, intake.accept(first, word()),
                "the accepted item is labelled");
        intake.confirm(proposed, fixture.confirmation(QUARKUS_LABELS, provides));
        Files.writeString(directory.resolve(KitDigests.SKILL_FILE), "# " + word() + "\n");

        var step = intake.update(directoryRequest(itemId, directory));

        var waiting = assertInstanceOf(KitIntakeStep.Suspicious.class, step, "the update waits as suspicious");
        assertEquals(Optional.of(KitIntake.RECORDED_UNTRUSTED), waiting.intake().screening().lostReasonValue(),
                "the wait says the item is untrusted");
    }
}
