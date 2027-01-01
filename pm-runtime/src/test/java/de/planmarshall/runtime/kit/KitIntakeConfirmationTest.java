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
import static de.planmarshall.runtime.kit.KitIntakeFixture.proposal;
import static de.planmarshall.runtime.kit.KitIntakeFixture.skillFiles;
import static de.planmarshall.runtime.kit.KitIntakeFixture.write;
import static de.planmarshall.runtime.kit.KitItemFixtures.QUARKUS_LABELS;
import static de.planmarshall.runtime.kit.KitItemFixtures.id;
import static de.planmarshall.runtime.kit.KitItemFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.kit.ItemLabels;
import de.planmarshall.core.kit.KitVocabulary;
import de.planmarshall.core.kit.LicenceReadFrom;

/**
 * The labels and the confirmation of the kit's intake (Kits § Intake, steps 5 and 6): the labeller's proposal is held
 * against the vocabulary and the machine's ecosystems, and only the operator's confirmation writes the item.
 */
@EnableGeneratorController
@DisplayName("Kit intake: the labeller's proposal and the operator's confirmation")
class KitIntakeConfirmationTest {

    private KitIntakeFixture fixture;
    private final String itemId = id("sk");
    private final String provides = "standards:" + word();
    private final Map<String, String> files = skillFiles();
    private Path directory;

    @TempDir
    Path base;

    @TempDir
    Path outside;

    @BeforeEach
    void createFixture() {
        fixture = new KitIntakeFixture(base).rulesAccept().screenerClean();
        directory = write(outside.resolve(word()), files);
    }

    /** @return an ecosystem of the compiled vocabulary that the fixture's machine does not have */
    private static String foreignEcosystem() {
        return KitVocabulary.seed().ecosystems().stream()
                .filter(name -> !KitIntakeFixture.MACHINE_ECOSYSTEM.equals(name)
                        && !KitVocabulary.GENERAL.equals(name))
                .findFirst().orElseThrow();
    }

    private static Set<String> fileNames(Path directory) throws IOException {
        try (var entries = Files.list(directory)) {
            return entries.map(entry -> entry.getFileName().toString()).collect(Collectors.toSet());
        }
    }

    private KitIntakeStep.Proposed proposed(KitIntakeStep step) {
        return assertInstanceOf(KitIntakeStep.Proposed.class, step, "the item should wait for confirmation");
    }

    private KitIntakeStep.Proposed added(KitIntake intake) {
        return proposed(intake.add(directoryRequest(itemId, directory)));
    }

    private void assertRefused(KitIntakeStep step, String reason) {
        var waiting = proposed(step);
        assertAll(
                () -> assertEquals(Optional.of(reason), waiting.refusalValue()
                        .map(KitIntakeStep.ConfirmationRefusal::reason), "the confirmation is refused"),
                () -> fixture.assertOnlyTheAreaWritten(itemId));
    }

    @Test
    @DisplayName("the labeller's schema holds the machine's ecosystems, 'general' and their technologies only")
    void schema() {
        var foreign = foreignEcosystem();
        var vocabulary = KitVocabulary.seed();

        added(fixture.labellerSilent().start());
        var schema = fixture.schemas.getFirst();

        assertAll(
                () -> assertEquals(Set.of(KitIntakeFixture.MACHINE_ECOSYSTEM, KitVocabulary.GENERAL),
                        schema.ecosystems(), "only the machine's ecosystems are offered"),
                () -> assertTrue(schema.technologies().containsAll(
                                vocabulary.technologiesOfEcosystem(KitIntakeFixture.MACHINE_ECOSYSTEM)),
                        "the ecosystem's technologies are offered"),
                () -> assertFalse(vocabulary.technologiesOfEcosystem(foreign).isEmpty(),
                        "the control ecosystem has technologies"),
                () -> assertTrue(vocabulary.technologiesOfEcosystem(foreign).stream()
                        .noneMatch(schema.technologies()::contains), "no foreign technology is offered"),
                () -> assertEquals(vocabulary.concerns(), schema.concerns(), "every concern is offered"));
    }

    @Test
    @DisplayName("the confirmation says a licence from the source repository is not established for the artefact")
    void licenceReadFromInConfirmation() {
        var licence = KitLicence.builder().name("Apache-2.0").notice("Copyright " + word())
                .readFrom(LicenceReadFrom.SOURCE_REPOSITORY).build();
        var intake = fixture.labellerSilent().start();

        var waiting = proposed(intake.add(
                directoryRequest(itemId, directory).toBuilder().licence(licence).build()));

        var shown = waiting.intake().licence().orElseThrow();
        assertAll(
                () -> assertEquals(licence, shown, "the confirmation carries the stated licence"),
                () -> assertTrue(shown.confirmationText().contains("not established for the artefact"),
                        "the confirmation says it is not established for the artefact"),
                () -> assertFalse(KitLicence.builder().name("MIT").readFrom(LicenceReadFrom.ARTEFACT).build()
                                .confirmationText().contains("not established"),
                        "a licence read from the artefact is established"));
    }

    @Test
    @DisplayName("a valid proposal is shown beside the labels the author's frontmatter declares")
    void proposalShown() {
        var proposal = proposal();

        var intake = added(fixture.labellerProposes(proposal).start()).intake();

        assertAll(
                () -> assertEquals(Optional.of(proposal), intake.proposalValue(), "the proposal is shown"),
                () -> assertEquals(fixture.authorLabels, intake.authorLabels(),
                        "the author's labels stand beside it"),
                () -> assertTrue(intake.proposalProblems().isEmpty(), "a valid proposal has no problem"));
    }

    @Test
    @DisplayName("a proposal outside the schema, the grammar or the registry is dropped with its problems")
    void proposalInvalid() {
        var invalid = proposal().toBuilder()
                .labels(new ItemLabels(foreignEcosystem(), Set.of(), Set.of(), Set.of()))
                .provides("Not A Job").refines("standards:" + word()).overlaps(Set.of(id("no")))
                .technology(KitItemFixtures.technology("quarkus")).build();

        var intake = added(fixture.labellerProposes(invalid).start()).intake();

        assertAll(
                () -> assertTrue(intake.proposalValue().isEmpty(), "an invalid proposal is not shown"),
                () -> assertEquals(5, intake.proposalProblems().size(), "each defect is named once"));
    }

    @Test
    @DisplayName("a proposed technology with its detection rule is recorded with the confirmed item")
    void proposedTechnology() {
        var technology = KitItemFixtures.technology(id("t"));
        var labels = new ItemLabels("java", Set.of(technology.name()), Set.of("api"), Set.of());
        var proposal = proposal().toBuilder().labels(labels).technology(technology).build();
        var intake = fixture.labellerProposes(proposal).start();
        var waiting = added(intake);

        var step = intake.confirm(waiting, fixture.confirmation(labels, provides).toBuilder()
                .technology(technology).build());

        assertAll(
                () -> assertEquals(Optional.of(proposal), waiting.intake().proposalValue(),
                        "a new technology is a valid proposal"),
                () -> assertInstanceOf(KitIntakeStep.Recorded.class, step, "the item is recorded"),
                () -> assertTrue(fixture.vocabulary.read().vocabulary().technology(technology.name())
                        .isPresent(), "the vocabulary holds the technology"));
    }

    @Test
    @DisplayName("the confirmation writes the item active, its files into the skill directory, and ends the area")
    void recorded() {
        var intake = fixture.labellerProposes(proposal()).start();

        var step = intake.confirm(added(intake), fixture.confirmation(QUARKUS_LABELS, provides));

        var recorded = assertInstanceOf(KitIntakeStep.Recorded.class, step, "the item is recorded");
        var item = fixture.registry.read().registered().get(itemId);
        assertAll(
                () -> assertEquals(recorded.item(), item, "the registry holds the recorded item"),
                () -> assertEquals(KitStatus.active(), item.status(), "the item is written active"),
                () -> assertEquals(QUARKUS_LABELS, item.labels(), "the confirmed labels are recorded"),
                () -> assertEquals(provides, item.provides(), "the confirmed job is recorded"),
                () -> assertEquals(fixture.clock.instant(), item.recordedAt(), "the pin's time is recorded"),
                () -> assertFalse(item.verdicts().untrusted(), "a clean item is not untrusted"),
                () -> assertEquals(files.get(KitDigests.SKILL_FILE), Files.readString(
                                fixture.skillDirectory(itemId).resolve(KitDigests.SKILL_FILE)),
                        "the skill directory holds the file"),
                () -> assertEquals(files.keySet(), fileNames(fixture.skillDirectory(itemId)),
                        "the skill directory holds every file"),
                () -> assertFalse(Files.exists(fixture.area()), "the intake area is deleted"));
    }

    @Test
    @DisplayName("an ecosystem the machine lacks is refused (reason ecosystem_not_on_machine)")
    void ecosystemNotOnMachine() {
        var intake = fixture.labellerSilent().start();
        var labels = new ItemLabels(foreignEcosystem(), Set.of(), Set.of(), Set.of());

        var step = intake.confirm(added(intake), fixture.confirmation(labels, provides));

        assertRefused(step, "ecosystem_not_on_machine");
    }

    @Test
    @DisplayName("a label the vocabulary lacks, or a technology of another ecosystem, is refused (label_unknown)")
    void labelUnknown() {
        var intake = fixture.labellerSilent().start();
        var waiting = added(intake);

        var concern = intake.confirm(waiting, fixture.confirmation(
                new ItemLabels("java", Set.of(), Set.of(id("no")), Set.of()), provides));
        var technology = intake.confirm(waiting, fixture.confirmation(
                new ItemLabels("general", Set.of("quarkus"), Set.of(), Set.of()), provides));

        assertRefused(concern, "label_unknown");
        assertRefused(technology, "label_unknown");
    }

    @Test
    @DisplayName("a name another item took meanwhile is refused (reason name_taken)")
    void nameTaken() {
        var intake = fixture.labellerSilent().start();
        var waiting = added(intake);
        fixture.registry.add(KitItemFixtures.skill(itemId), fixture.registry.read().revision());

        var step = proposed(intake.confirm(waiting, fixture.confirmation(QUARKUS_LABELS, provides)));

        assertAll(
                () -> assertEquals(Optional.of("name_taken"), step.refusalValue()
                        .map(KitIntakeStep.ConfirmationRefusal::reason), "the name is taken meanwhile"),
                () -> assertFalse(Files.exists(fixture.skillDirectory(itemId)),
                        "no skill directory may be written"));
    }

    @Test
    @DisplayName("a job another available item does is refused (reason provides_conflict)")
    void providesConflict() {
        var holder = KitItemFixtures.skill(id("ho"));
        fixture.registry.add(holder, fixture.registry.read().revision());
        var intake = fixture.labellerSilent().start();

        var step = intake.confirm(added(intake), fixture.confirmation(QUARKUS_LABELS, holder.provides()));

        assertRefused(step, "provides_conflict");
    }

    @Test
    @DisplayName("a confirmation at another revision than the registry holds is refused and writes nothing")
    void revisionConflict() {
        var intake = fixture.labellerSilent().start();
        var stale = fixture.confirmation(QUARKUS_LABELS, provides).toBuilder().registryRevision(7L).build();

        var step = intake.confirm(added(intake), stale);

        assertRefused(step, KitIntakeRecorder.REVISION_CONFLICT);
    }

    @Test
    @DisplayName("a file of the area that changed after the screening is refused (reason content_changed)")
    void contentChanged() throws Exception {
        var intake = fixture.labellerSilent().start();
        var waiting = added(intake);
        Files.writeString(fixture.area().resolve("unscreened").resolve(KitDigests.SKILL_FILE), word());

        var step = intake.confirm(waiting, fixture.confirmation(QUARKUS_LABELS, provides));

        assertRefused(step, "content_changed");
    }

    @Test
    @DisplayName("a technology the operator accepts stays when the item is then refused; the content is checked first")
    void acceptedTechnologyStays() throws Exception {
        var technology = KitItemFixtures.technology(id("t"));
        var labels = new ItemLabels("java", Set.of(technology.name()), Set.of("api"), Set.of());
        var intake = fixture.labellerSilent().start();
        var waiting = added(intake);
        var stale = fixture.confirmation(labels, provides).toBuilder().technology(technology)
                .registryRevision(7L).build();
        var original = Files.readString(fixture.area().resolve("unscreened").resolve(KitDigests.SKILL_FILE));
        Files.writeString(fixture.area().resolve("unscreened").resolve(KitDigests.SKILL_FILE), word());

        var changed = intake.confirm(waiting, stale);
        var afterContent = fixture.vocabulary.read().vocabulary().technology(technology.name()).isPresent();
        Files.writeString(fixture.area().resolve("unscreened").resolve(KitDigests.SKILL_FILE), original);
        var conflict = intake.confirm(waiting, stale);

        assertRefused(changed, "content_changed");
        assertRefused(conflict, KitIntakeRecorder.REVISION_CONFLICT);
        assertAll(
                () -> assertFalse(afterContent, "a changed file is refused before any write"),
                () -> assertTrue(fixture.vocabulary.read().vocabulary().technology(technology.name())
                        .isPresent(), "the accepted technology stays"),
                () -> assertFalse(Files.exists(base.resolve("skills").resolve(".intake-" + fixture.intakeId)),
                        "no staged copy is left behind"));
    }

    @Test
    @DisplayName("a shipped item's job is taken over only by an item that names it as replaced")
    void replacesShipped() {
        var shippedId = id("sh");
        fixture.shipped.add(KitItemFixtures.shipped(shippedId, provides));
        var intake = fixture.labellerSilent().start();
        var waiting = added(intake);

        var conflict = intake.confirm(waiting, fixture.confirmation(QUARKUS_LABELS, provides));
        var wrong = intake.confirm(waiting, fixture.confirmation(QUARKUS_LABELS, provides).toBuilder()
                .replaces(id("no")).build());
        var step = intake.confirm(waiting, fixture.confirmation(QUARKUS_LABELS, provides).toBuilder()
                .replaces(shippedId).build());

        assertAll(
                () -> assertEquals(Optional.of("provides_conflict"), proposed(conflict).refusalValue()
                        .map(KitIntakeStep.ConfirmationRefusal::reason), "the shipped item holds the job"),
                () -> assertEquals(Optional.of("replacement_invalid"), proposed(wrong).refusalValue()
                        .map(KitIntakeStep.ConfirmationRefusal::reason), "an unknown item is not replaced"),
                () -> assertInstanceOf(KitIntakeStep.Recorded.class, step, "the replacement is recorded"),
                () -> assertTrue(fixture.registry.read().available().stream()
                        .noneMatch(item -> item.id().equals(shippedId)), "the shipped item is replaced"));
    }

    @Test
    @DisplayName("a rejection at the confirmation ends with nothing written")
    void rejected() {
        var intake = fixture.labellerProposes(proposal()).start();

        var step = intake.reject(added(intake).intake());

        assertEquals(new KitIntakeStep.Rejected(fixture.intakeId), step, "the intake ends as rejected");
        assertTrue(fixture.registry.read().registered().isEmpty(), "the registry stays empty");
        fixture.assertNothingWritten(itemId);
    }

    @Test
    @DisplayName("the labels of the vocabulary's four axes are held against the schema, never invented")
    void proposalOfUnknownLabels() {
        var invented = proposal().toBuilder()
                .labels(new ItemLabels("java", Set.of(id("no")), Set.of("api"), Set.of())).build();

        var intake = added(fixture.labellerProposes(invented).start()).intake();

        assertEquals(List.of(1, true), List.of(intake.proposalProblems().size(),
                intake.proposalValue().isEmpty()), "an invented technology drops the proposal");
    }
}
