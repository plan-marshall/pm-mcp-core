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

import static de.planmarshall.runtime.kit.KitItemFixtures.commit;
import static de.planmarshall.runtime.kit.KitItemFixtures.id;
import static de.planmarshall.runtime.kit.KitItemFixtures.skill;
import static de.planmarshall.runtime.kit.KitItemFixtures.word;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.config.ProjectKit;
import de.planmarshall.core.kit.KitAllowance;
import de.planmarshall.core.kit.KitChange;
import de.planmarshall.core.kit.KitLevelOperations;

/**
 * {@link CheckoutSkills} (Kits § The Project's Own Skills): the four skill directories of a checkout with their
 * harnesses, the source a lock names, the request of an adoption, the item's project, and a later commit. The directory
 * names, the harness profiles and the members of the lock are contracts; names, commits and texts are generated.
 */
@EnableGeneratorController
@DisplayName("Skills of a project's checkout")
class CheckoutSkillsTest {

    @TempDir
    Path temp;

    private final String name = id("skill-");
    private final String commit = commit();
    private Path checkout;

    @BeforeEach
    void setUp() throws IOException {
        checkout = Files.createDirectory(temp.toRealPath().resolve("checkout"));
    }

    private Path write(String directory) {
        return KitIntakeFixture.write(checkout.resolve(directory), KitIntakeFixture.skillFiles());
    }

    private void lock(String text) throws IOException {
        Files.writeString(checkout.resolve("skills-lock.json"), text, UTF_8);
    }

    private CheckoutSkills listed() {
        return CheckoutSkills.list(checkout, commit);
    }

    private CheckoutSkill only() {
        var skills = listed().skills();
        assertEquals(1, skills.size(), "one skill should be listed");
        return skills.getFirst();
    }

    @Nested
    @DisplayName("listing")
    class Listing {

        @ParameterizedTest(name = "{0}")
        @CsvSource({".claude/skills, claude", ".opencode/skills, opencode", ".agents/skills, antigravity codex",
                ".marshall/skills, ''"})
        @DisplayName("a skill of each directory is listed with the harnesses it belongs to")
        void perDirectory(String directory, String harnesses) {
            write(directory + "/" + name);

            var expected = harnesses.isEmpty() ? Set.<String>of() : Set.of(harnesses.split(" "));
            assertEquals(new CheckoutSkill(name, directory + "/" + name, expected, null), only(),
                    "the skill should carry its path and harnesses");
        }

        @Test
        @DisplayName("the skills of all directories are listed by their path, also two of one name")
        void allDirectories() {
            var other = id("other-");
            write(".claude/skills/" + name);
            write(".agents/skills/" + name);
            write(".marshall/skills/" + other);

            assertEquals(List.of(".agents/skills/" + name, ".claude/skills/" + name, ".marshall/skills/" + other),
                    listed().skills().stream().map(CheckoutSkill::path).toList(), "every skill should be listed");
        }

        @Test
        @DisplayName("a checkout without a skill directory, and a directory without a SKILL.md, list nothing")
        void nothingToList() throws Exception {
            var without = listed();
            Files.createDirectories(checkout.resolve(".claude/skills").resolve(name));
            Files.writeString(checkout.resolve(".claude/skills/README.md"), word());

            assertAll(
                    () -> assertEquals(List.of(), without.skills(), "no directory should list no skill"),
                    () -> assertEquals(List.of(), listed().skills(), "no SKILL.md should list no skill"));
        }

        @Test
        @DisplayName("a skill one harness directory links from another is one skill of both")
        void linkedSkill() throws Exception {
            var target = write(".agents/skills/" + name);
            Files.createDirectories(checkout.resolve(".claude/skills"));
            Files.createSymbolicLink(checkout.resolve(".claude/skills").resolve(name),
                    checkout.resolve(".claude/skills").relativize(target));

            assertEquals(new CheckoutSkill(name, ".agents/skills/" + name, Set.of("antigravity", "codex", "claude"),
                    null), only(), "the skill should be listed at its real path");
        }

        @Test
        @DisplayName("nothing that a link leads to outside of the checkout is listed")
        void linkOutOfTheCheckout() throws Exception {
            var outside = KitIntakeFixture.write(temp.resolve("outside").resolve(name), KitIntakeFixture.skillFiles());
            Files.createDirectories(checkout.resolve(".claude/skills"));
            Files.createSymbolicLink(checkout.resolve(".claude/skills").resolve(name), outside);
            Files.createDirectories(checkout.resolve(".opencode"));
            Files.createSymbolicLink(checkout.resolve(".opencode/skills"), outside.getParent());
            var linkedFile = Files.createDirectories(checkout.resolve(".agents/skills").resolve(name));
            Files.createSymbolicLink(linkedFile.resolve("SKILL.md"), outside.resolve("SKILL.md"));
            Files.createDirectories(checkout.resolve(".marshall/skills"));
            Files.createSymbolicLink(checkout.resolve(".marshall/skills/broken"), temp.resolve("missing"));

            assertEquals(List.of(), listed().skills(), "no link should lead out of the checkout");
        }

        @Test
        @DisplayName("a link to the checkout itself is no skill, although the checkout has a SKILL.md")
        void linkToTheRoot() throws Exception {
            Files.writeString(checkout.resolve("SKILL.md"), word());
            Files.createDirectories(checkout.resolve(".claude/skills"));
            Files.createSymbolicLink(checkout.resolve(".claude/skills").resolve(name), checkout);

            assertEquals(List.of(), listed().skills(), "the checkout should be no skill of itself");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {".claude", ".claude/skills", ".claude/skills/closed"})
        @DisplayName("a directory that cannot be entered fails the listing instead of hiding its skills")
        void closedDirectory(String directory) throws Exception {
            write(".claude/skills/closed");
            write(".agents/skills/" + name);
            var closed = checkout.resolve(directory);
            Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("---------"));
            try {
                assumeFalse(Files.isExecutable(closed), "a superuser may enter every directory");

                assertThrows(UncheckedIOException.class, () -> CheckoutSkills.list(checkout, commit),
                        "the unreadable directory should be reported");
            } finally {
                Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("rwx------"));
            }
        }

        @Test
        @DisplayName("a failure of the file system that no content explains is reported and hides no skill")
        void otherFailure() throws Exception {
            write(".agents/skills/" + name);
            // A name above the limit of the file system is a failure that is neither a missing entry nor a refused access.
            Files.createSymbolicLink(checkout.resolve(".agents/skills/unknown"), Path.of("x".repeat(300)));

            assertThrows(UncheckedIOException.class, () -> CheckoutSkills.list(checkout, commit),
                    "the failure should be reported");
        }

        @Test
        @DisplayName("a file in the place of a directory and links in a circle hide no other skill")
        void brokenContent() throws Exception {
            Files.writeString(checkout.resolve(".claude"), word());
            Files.createDirectories(checkout.resolve(".opencode/skills"));
            Files.createSymbolicLink(checkout.resolve(".opencode/skills/circle"), Path.of("circle"));
            Files.createSymbolicLink(checkout.resolve(".opencode/skills/there"), Path.of("back"));
            Files.createSymbolicLink(checkout.resolve(".opencode/skills/back"), Path.of("there"));
            Files.createSymbolicLink(checkout.resolve(".opencode/skills/deeper"), Path.of("deeper/inside"));
            write(".agents/skills/" + name);

            assertEquals(name, only().name(), "the readable skill should be listed");
        }

        @Test
        @DisplayName("a checkout that does not exist and a commit that is no full id are refused")
        void invalidCheckout() {
            var missing = checkout.resolve(word());
            var shortened = commit.substring(0, 12);

            assertAll(
                    () -> assertThrows(UncheckedIOException.class, () -> CheckoutSkills.list(missing, commit),
                            "a missing checkout should be reported"),
                    () -> assertThrows(IllegalArgumentException.class, () -> CheckoutSkills.list(checkout, shortened),
                            "a short commit should be refused"));
        }
    }

    @Nested
    @DisplayName("source of a lock")
    class Lock {

        @Test
        @DisplayName("a skill the lock names carries its source, and one it does not name carries none")
        void namedByTheLock() throws Exception {
            var locked = commit();
            var other = id("other-");
            write(".agents/skills/" + name);
            write(".claude/skills/" + other);
            lock("""
                    {"version": 2, "skills": {"%s": {"sourceType": "github", "source": "acme/skills",
                     "commit": "%s", "skillPath": "skills/%s/SKILL.md"}}}
                    """.formatted(name, locked, name));

            var skills = listed().skills();

            assertAll(
                    () -> assertEquals(Optional.of(new KitImport.Request(name, new KitSource(KitSourceKind.GIT,
                                    "github.com/acme/skills", "skills/" + name, locked, null))),
                            skills.getFirst().installedFromValue(), "the locked source should be named"),
                    () -> assertEquals(Optional.empty(), skills.getLast().installedFromValue(),
                            "the other skill should name no source"));
        }

        @Test
        @DisplayName("a skill linked under another name is listed and looked up in the lock by the name of its entry")
        void linkedUnderAnotherName() throws Exception {
            var target = write("tools/" + id("own-"));
            Files.createDirectories(checkout.resolve(".claude/skills"));
            Files.createSymbolicLink(checkout.resolve(".claude/skills").resolve(name), target);
            lock("{\"version\": 2, \"skills\": {\"%s\": {\"sourceType\": \"github\"}}}".formatted(name));

            var skill = only();

            assertAll(
                    () -> assertEquals(name, skill.name(), "the entry's name is the one the harness knows"),
                    () -> assertEquals(checkout.toRealPath().relativize(target.toRealPath()).toString(), skill.path(),
                            "the path should be the real one"),
                    () -> assertTrue(skill.installedFromValue().isPresent(), "the lock's entry should be found"),
                    () -> assertEquals(name, listed().adoption(skill, id("project-")).itemId(),
                            "the adopted item should have that name"));
        }

        @Test
        @DisplayName("a skill of several names has its directory's own one, else the first, and the lock may name any")
        void severalNames() throws Exception {
            var target = write("tools/x-" + name);
            var first = "a-" + name;
            var last = "z-" + name;
            for (var link : List.of(".claude/skills/" + last, ".agents/skills/" + first)) {
                Files.createDirectories(checkout.resolve(link).getParent());
                Files.createSymbolicLink(checkout.resolve(link), target);
            }
            lock("{\"version\": 2, \"skills\": {\"%s\": {\"sourceType\": \"github\"}}}".formatted(last));
            var linkedOnly = only();
            Files.createDirectories(checkout.resolve(".opencode/skills"));
            Files.createSymbolicLink(checkout.resolve(".opencode/skills/x-" + name), target);

            assertAll(
                    () -> assertEquals(first, linkedOnly.name(), "the first name should be taken"),
                    () -> assertTrue(linkedOnly.installedFromValue().isPresent(), "the lock names the other one"),
                    () -> assertEquals("x-" + name, only().name(), "the directory's own name comes before"),
                    () -> assertTrue(only().installedFromValue().isPresent(), "the lock's entry should still be found"));
        }

        @Test
        @DisplayName("a skill whose entry names no usable source carries the refusal of the entry")
        void unusableEntry() throws Exception {
            write(".agents/skills/" + name);
            lock("{\"version\": 2, \"skills\": {\"%s\": {\"sourceType\": \"github\"}}}".formatted(name));

            var entry = only().installedFromValue().orElseThrow();

            assertEquals(KitRefusal.Reason.PIN_MISSING, assertInstanceOf(KitImport.Refused.class, entry,
                    "the entry should be refused").reason(), "the refusal should be the entry's own");
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "{", "{\"version\": 1, \"skills\": {}}"})
        @DisplayName("a lock that cannot be read is reported beside the skills")
        void malformedLock(String text) throws Exception {
            write(".agents/skills/" + name);
            lock(text);

            assertAll(
                    () -> assertTrue(listed().lockDefectValue().isPresent(), "the defect should be reported"),
                    () -> assertEquals(Optional.empty(), only().installedFromValue(), "the skill should be listed"));
        }

        @Test
        @DisplayName("a lock that links into a directory nobody can enter is a defect and stops no listing")
        void lockInClosedDirectory() throws Exception {
            write(".agents/skills/" + name);
            var closed = Files.createDirectory(checkout.resolve(word()));
            Files.createSymbolicLink(checkout.resolve("skills-lock.json"), Files.writeString(closed.resolve("lock.json"),
                    "{\"version\": 2, \"skills\": {}}"));
            Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("---------"));
            try {
                assumeFalse(Files.isExecutable(closed), "a superuser may enter every directory");

                var listing = listed();

                assertAll(
                        () -> assertTrue(listing.lockDefectValue().isPresent(), "the defect should be reported"),
                        () -> assertEquals(1, listing.skills().size(), "the skill should be listed"));
            } finally {
                Files.setPosixFilePermissions(closed, PosixFilePermissions.fromString("rwx------"));
            }
        }

        @Test
        @DisplayName("no lock is no defect; one that links out of the checkout or is too large is one")
        void lockOutOfBounds() throws Exception {
            var without = listed().lockDefectValue();
            var file = checkout.resolve("skills-lock.json");
            Files.createSymbolicLink(file, Files.writeString(temp.resolve("lock.json"),
                    "{\"version\": 2, \"skills\": {}}"));
            var linked = listed().lockDefectValue();
            Files.delete(file);
            Files.write(file, new byte[KitImport.MAX_BYTES + 1]);
            var large = listed().lockDefectValue();

            assertAll(
                    () -> assertEquals(Optional.empty(), without, "no lock should be no defect"),
                    () -> assertTrue(linked.isPresent(), "a link out should be a defect"),
                    () -> assertTrue(large.isPresent(), "a lock above the bound is a defect"));
        }
    }

    @Nested
    @DisplayName("adoption")
    class Adoption {

        private final String project = id("project-");

        @Test
        @DisplayName("the request names the checkout at its commit, the skill's path and the project as origin")
        void request() {
            write(".claude/skills/" + name);
            var listed = listed();

            var request = listed.adoption(listed.skills().getFirst(), project);

            assertEquals(KitIntakeRequest.builder().itemId(name).kind(KitItemKind.SKILL)
                            .origin(new KitOrigin("project:" + project)).sourceKind(KitSourceKind.CHECKOUT)
                            .location(checkout.toString()).subpath(".claude/skills/" + name).pin(commit).build(), request,
                    "the request should state every member");
        }

        @Test
        @DisplayName("a skill of another listing and a text that is no project id are refused")
        void invalidAdoption() {
            write(".claude/skills/" + name);
            var listed = listed();
            var skill = listed.skills().getFirst();
            var foreign = new CheckoutSkill(id("foreign-"), "elsewhere", Set.of(), null);

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> listed.adoption(foreign, project),
                            "a skill of no listing should be refused"),
                    () -> assertThrows(KitRefusal.class, () -> listed.adoption(skill, "No Project"),
                            "a text outside the grammar should be refused"));
        }

        @Test
        @DisplayName("an adopted skill is an item of its project, which another project is refused")
        void anotherProject() {
            write(".claude/skills/" + name);
            var listed = listed();
            var fixture = new KitIntakeFixture(temp.resolve("base")).rulesAccept().screenerClean()
                    .labellerProposes(KitIntakeFixture.proposal());
            var intake = fixture.start();
            var proposed = assertInstanceOf(KitIntakeStep.Proposed.class,
                    intake.add(listed.adoption(listed.skills().getFirst(), project)), "the intake should propose labels");
            var recorded = assertInstanceOf(KitIntakeStep.Recorded.class, intake.confirm(proposed,
                    fixture.confirmation(KitItemFixtures.QUARKUS_LABELS, null)), "the item should be recorded");
            var none = ProjectKit.ofItems(List.of());
            var registry = recorded.registry();
            var java = Set.of("java");

            var refused = KitLevelOperations.allow(none, KitAllowance.of(name),
                    registry.offerTo(id("project-other-"), java));
            var allowed = KitLevelOperations.allow(none, KitAllowance.of(name), registry.offerTo(project, java));

            assertAll(
                    () -> assertEquals("checkout:" + checkout + "@" + commit, recorded.item().source().text(),
                            "the source should be the checkout"),
                    () -> assertEquals(KitChange.Reason.ITEM_NOT_REGISTERED,
                            assertInstanceOf(KitChange.Refused.class, refused, "it should be refused").reason(),
                            "the other project should not have the item"),
                    () -> assertEquals(new KitChange.Changed(ProjectKit.ofItems(List.of(name))), allowed,
                            "its own project may switch it on"));
        }
    }

    @Nested
    @DisplayName("later commit")
    class LaterCommit {

        private final String later = commit();

        private KitItemRecord adopted(String path) {
            var directory = write(path);
            try {
                return skill(name, KitSourceKind.CHECKOUT).toBuilder().origin(KitOrigin.project(id("project-")))
                        .source(source(path, commit)).digests(KitLevelOne.read(directory).digests()).build();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private KitSource source(String path, String at) {
            return new KitSource(KitSourceKind.CHECKOUT, checkout.toString(), path, at, null);
        }

        private Optional<KitStatus> statusAt(String at, KitItemRecord item) {
            return CheckoutSkills.list(checkout, at).statusOf(item);
        }

        @Test
        @DisplayName("a later commit that changes the skill marks it with its source at that commit")
        void changedSkill() throws Exception {
            var path = ".claude/skills/" + name;
            var item = adopted(path);
            Files.writeString(checkout.resolve(path).resolve("SKILL.md"), word());

            var status = statusAt(later, item).orElseThrow();

            assertAll(
                    () -> assertEquals(KitStatus.updateAvailable(source(path, later)), status,
                            "the update should name the later commit"),
                    () -> assertEquals("update_available", status.state().wire(), "the state is the specified one"),
                    () -> assertEquals(Optional.empty(), statusAt(later, item.toBuilder().status(status).build()),
                            "the same status should not be set again"));
        }

        @Test
        @DisplayName("a file added in a directory below the skill or as a link is a change as well")
        void changedStructure() throws Exception {
            var path = ".claude/skills/" + name;
            var item = adopted(path);
            Files.createDirectory(checkout.resolve(path).resolve(word()));

            assertEquals(Optional.of(KitStatus.updateAvailable(source(path, later))), statusAt(later, item),
                    "an entry the intake would refuse is a change");
        }

        @Test
        @DisplayName("a later commit that leaves the skill as it is, and the recorded commit, change nothing")
        void unchangedSkill() throws Exception {
            var path = ".agents/skills/" + name;
            var item = adopted(path);
            var same = statusAt(later, item);
            Files.writeString(checkout.resolve(path).resolve("SKILL.md"), word());

            assertAll(
                    () -> assertEquals(Optional.empty(), same, "an equal skill should stay active"),
                    () -> assertEquals(Optional.empty(), statusAt(commit, item),
                            "the recorded commit is no later one"));
        }

        @Test
        @DisplayName("a skill that is as recorded again is active again")
        void changedBack() {
            var path = ".claude/skills/" + name;
            var item = adopted(path);
            var marked = item.toBuilder().status(KitStatus.updateAvailable(source(path, later))).build();

            assertEquals(Optional.of(KitStatus.active()), statusAt(commit(), marked),
                    "the update should no longer be offered");
        }

        @Test
        @DisplayName("a removed skill, a refused item and an item from elsewhere keep their status")
        void keptStatus() throws Exception {
            var path = ".claude/skills/" + name;
            var item = adopted(path);
            var refused = item.toBuilder().status(KitStatus.refused(word())).build();
            var elsewhere = skill(name, KitSourceKind.CHECKOUT);
            var repository = skill(name);
            Files.writeString(checkout.resolve(path).resolve("SKILL.md"), word());

            assertAll(
                    () -> assertEquals(Optional.empty(), statusAt(later, refused), "a refused item should stay refused"),
                    () -> assertEquals(Optional.empty(), statusAt(later, elsewhere), "another checkout is not read"),
                    () -> assertEquals(Optional.empty(), statusAt(later, repository), "a repository is not read"));
            Files.delete(checkout.resolve(path).resolve("SKILL.md"));
            assertEquals(Optional.empty(), statusAt(later, item), "a removed skill has nothing to update to");
        }
    }
}
