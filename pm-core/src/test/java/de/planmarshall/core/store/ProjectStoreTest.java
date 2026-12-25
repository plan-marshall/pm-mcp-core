/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.ProjectStore.Creation;
import de.planmarshall.core.store.ProjectStore.Directory;
import de.planmarshall.core.store.StoreRefusal.Outcome;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The per-project machine store (PM-ARCH-1, PM-IMPL-2): its directories resolve below
 * {@code <PM_MCP_BASE>/projects/<project_id>/}, its creation under the workspace lock writes {@code store.json} once,
 * and a read of its identity tells a store that does not exist from an identity record that cannot be read, never
 * answering either as an empty record. The store file and directory names are the layout contract, and the project
 * id is the one of the golden identity document; roots, names and other project ids are generated.
 */
@EnableGeneratorController
@DisplayName("Project store")
class ProjectStoreTest {

    // Project id of the golden identity document ProjectStoreIdentityCodecTest.ENROLLED.
    private static final String PROJECT = "pm-mcp-core";

    @TempDir
    Path base;

    private ProjectStore store;
    private RecordingLockManager locks;
    private ProjectStoreIdentity identity;

    private static String name(String prefix) {
        return prefix + CoreGenerators.lowerCaseWords(3, 12).next();
    }

    private static String root() {
        return "/" + name("home-") + "/" + name("git-");
    }

    @BeforeEach
    void createStore() {
        store = new ProjectStore(base, PROJECT);
        locks = new RecordingLockManager();
        identity = ProjectStoreIdentityCodecTest.identity(PROJECT, root());
    }

    private Creation create(ProjectStoreIdentity created) {
        try (var transaction = locks.openTransaction()) {
            return store.create(transaction, created);
        }
    }

    @Nested
    @DisplayName("its paths")
    class Paths {

        @Test
        @DisplayName("the store and its identity record lie below projects/<project_id>/ of the base directory")
        void root() {
            var root = base.toAbsolutePath().normalize().resolve("projects").resolve(PROJECT);

            assertAll(
                    () -> assertEquals(root, store.root(), "the store should lie below projects/"),
                    () -> assertEquals(root.resolve("store.json"), store.identityFile(),
                            "the identity should be store.json"),
                    () -> assertEquals(PROJECT, store.projectId(), "the store should name its project"),
                    () -> assertEquals(LockKey.workspace(base, PROJECT), store.lockKey(),
                            "the store should use the workspace lock"));
        }

        @Test
        @DisplayName("every directory resolves below the store by its name (layout contract)")
        void directories() {
            var names = Arrays.stream(Directory.values()).map(directory -> store.directory(directory)).toList();

            assertEquals(Stream.of("plans", "archive", "workspace", "epics", "pending", "locks", "queue", "jobs",
                    "git-metadata")
                    .map(store.root()::resolve).toList(), names, "the directories should resolve by name");
        }

        @Test
        @DisplayName("a project id outside the identifier grammar never becomes a path")
        void invalidProjectId() {
            var traversal = "../" + name("other-");
            assertThrows(IllegalArgumentException.class, () -> new ProjectStore(base, traversal),
                    "a traversing project id should fail");
        }
    }

    @Nested
    @DisplayName("its creation")
    class Creating {

        @Test
        @DisplayName("creates every directory and writes the identity, under the workspace lock")
        void createsStore() {
            Creation creation;
            try (var transaction = locks.openTransaction()) {
                creation = store.create(transaction, identity);

                assertTrue(transaction.holds(LockKey.workspace(base, PROJECT)), "the workspace lock is held");
            }

            assertAll(
                    () -> assertEquals(Creation.CREATED, creation, "the store should be created"),
                    () -> assertArrayEquals(ProjectStoreIdentityCodec.write(identity),
                            Files.readAllBytes(store.identityFile()), "the identity should be written"),
                    () -> assertTrue(Arrays.stream(Directory.values())
                                    .allMatch(directory -> Files.isDirectory(store.directory(directory))),
                            "every directory should exist"),
                    () -> assertEquals(new ProjectStore.Present(identity), store.readIdentity(),
                            "the identity should be read back"));
        }

        @Test
        @DisplayName("writes store.json once: a second creation leaves the recorded identity as it is")
        void writesOnce() throws Exception {
            create(identity);
            var recorded = Files.readAllBytes(store.identityFile());
            var renamed = new ProjectStoreIdentity(PROJECT, root(), name("renamed-"),
                    identity.createdAt().plusSeconds(Generators.longs(1, 100_000L).next()), null, null);

            var second = create(renamed);

            assertAll(
                    () -> assertEquals(Creation.EXISTED, second, "the second creation should find it"),
                    () -> assertArrayEquals(recorded, Files.readAllBytes(store.identityFile()),
                            "the recorded identity should stay"));
        }

        @Test
        @DisplayName("leaves an unreadable identity record as it is (torn wire document)")
        void keepsUnreadableRecord() throws Exception {
            var torn = "{\"format_version\":1";
            Files.createDirectories(store.root());
            Files.writeString(store.identityFile(), torn, UTF_8);

            var creation = create(identity);

            assertAll(
                    () -> assertEquals(Creation.EXISTED, creation, "the torn record should count as existing"),
                    () -> assertEquals(torn, Files.readString(store.identityFile(), UTF_8),
                            "the torn record should stay unchanged"));
        }

        @Test
        @DisplayName("refuses the identity of another project and writes nothing")
        void otherProject() {
            var other = ProjectStoreIdentityCodecTest.identity(name("project-"), root());

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> create(other),
                            "another project's identity should fail"),
                    () -> assertFalse(Files.exists(store.root()), "nothing should have been created"),
                    () -> assertEquals(0, locks.acquisitions().size(), "no lock should have been taken"));
        }
    }

    static Stream<Arguments> unreadableRecords() {
        return Stream.of(
                Arguments.of("an empty file", "", Outcome.UNREADABLE),
                Arguments.of("a torn record", "{\"format_version\":1,\"project_id\":\"pm-mcp-core\"",
                        Outcome.UNREADABLE),
                Arguments.of("an empty object with its version", "{\"format_version\":1}", Outcome.UNREADABLE),
                Arguments.of("a record outside the schema", ProjectStoreIdentityCodecTest.ENROLLED
                        .replace("\"unenrolled_at\":null", "\"unenrolled_at\":null,\"x\":1"), Outcome.UNREADABLE),
                Arguments.of("a newer format version", ProjectStoreIdentityCodecTest.ENROLLED
                        .replace("\"format_version\":1", "\"format_version\":2"), Outcome.FORMAT_NEWER));
    }

    @Nested
    @DisplayName("the read of its identity")
    class ReadingIdentity {

        @Test
        @DisplayName("of a store that does not exist is absent, naming the record")
        void absent() {
            assertEquals(new ProjectStore.Absent(store.identityFile()), store.readIdentity(),
                    "a missing store should be absent");
        }

        @Test
        @DisplayName("of a store directory without store.json is absent, never an empty record")
        void directoryWithoutRecord() throws Exception {
            Files.createDirectories(store.root());

            assertEquals(new ProjectStore.Absent(store.identityFile()), store.readIdentity(),
                    "a store without store.json should be absent");
        }

        @Test
        @DisplayName("matched control: an unenrolled identity is present with its unenrolment")
        void presentUnenrolled() throws Exception {
            Files.createDirectories(store.root());
            Files.writeString(store.identityFile(), ProjectStoreIdentityCodecTest.UNENROLLED, UTF_8);

            var read = assertInstanceOf(ProjectStore.Present.class, store.readIdentity(),
                    "an unenrolled identity should be present");

            assertEquals(ProjectStoreIdentityCodecTest.read(ProjectStoreIdentityCodecTest.UNENROLLED),
                    read.identity(), "the unenrolled identity should be read");
        }

        @Test
        @DisplayName("of a store.json of another project, restored into this store, is unreadable naming the mismatch")
        void foreignIdentity() throws Exception {
            var otherId = name("project-");
            var other = new ProjectStore(base, otherId);
            Files.createDirectories(other.root());
            Files.writeString(other.identityFile(), ProjectStoreIdentityCodecTest.ENROLLED, UTF_8);

            var read = assertInstanceOf(ProjectStore.Unreadable.class, other.readIdentity(),
                    "a foreign identity should be unreadable");

            assertAll(
                    () -> assertEquals(Outcome.UNREADABLE, read.refusal().outcome(),
                            "the refusal should be unreadable"),
                    () -> assertEquals(other.identityFile(), read.refusal().file(), "the refusal should name the file"),
                    () -> assertTrue(read.refusal().getMessage()
                                    .contains("project_id " + PROJECT + " is not the project " + otherId),
                            "the refusal should name the mismatch"));
        }

        @Test
        @DisplayName("matched control: the same store.json in the store of its own project is present")
        void ownIdentity() throws Exception {
            Files.createDirectories(store.root());
            Files.writeString(store.identityFile(), ProjectStoreIdentityCodecTest.ENROLLED, UTF_8);

            var read = assertInstanceOf(ProjectStore.Present.class, store.readIdentity(),
                    "its own identity should be present");

            assertEquals(ProjectStoreIdentityCodecTest.read(ProjectStoreIdentityCodecTest.ENROLLED), read.identity(),
                    "its own identity should be read");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.store.ProjectStoreTest#unreadableRecords")
        @DisplayName("of a store.json that cannot be read is unreadable with the refusal, never an empty record")
        void unreadable(String name, String content, Outcome outcome) throws Exception {
            Files.createDirectories(store.root());
            Files.writeString(store.identityFile(), content, UTF_8);

            var read = assertInstanceOf(ProjectStore.Unreadable.class, store.readIdentity(),
                    "the record should be unreadable");

            assertAll(
                    () -> assertEquals(outcome, read.refusal().outcome(), "the refusal should carry its outcome"),
                    () -> assertEquals(store.identityFile(), read.refusal().file(),
                            "the refusal should name the file"));
        }
    }

    @Nested
    @DisplayName("the write of its unenrolment record")
    class WritingUnenrolment {

        @Test
        @DisplayName("records the instant and the identity round-trips with it")
        void recordsTheInstant() {
            create(identity);
            var unenrolledAt = Instant.parse("2026-12-10T09:30:00Z");

            Optional<ProjectStoreIdentity> written;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(store.lockKey());
                written = store.writeUnenrolledAt(transaction, unenrolledAt);
            }

            assertAll(
                    () -> assertEquals(unenrolledAt, written.orElseThrow().unenrolledAt(),
                            "the answer should carry the instant"),
                    () -> assertEquals(unenrolledAt, ((ProjectStore.Present) store.readIdentity()).identity()
                            .unenrolledAt(), "the identity should round-trip with its unenrolment"),
                    () -> assertEquals(identity.projectRoot(), ((ProjectStore.Present) store.readIdentity()).identity()
                            .projectRoot(), "the rest of the identity should be kept"));
        }

        @Test
        @DisplayName("is cleared by a new enrolment, whose instant the identity records")
        void clearsTheInstant() {
            create(identity);
            var enrolledAt = Instant.parse("2026-12-11T09:30:00Z");
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(store.lockKey());
                store.writeUnenrolledAt(transaction, Instant.parse("2026-12-10T09:30:00Z"));
            }

            try (var transaction = locks.openTransaction()) {
                transaction.acquire(store.lockKey());
                store.startEnrolment(transaction, enrolledAt);
            }

            assertAll(
                    () -> assertNull(((ProjectStore.Present) store.readIdentity()).identity().unenrolledAt(),
                            "the identity should carry no unenrolment"),
                    () -> assertEquals(Optional.of(enrolledAt), store.enrolmentInForce(),
                            "the enrolment in force should be the new one"),
                    () -> assertEquals(identity.createdAt(), ((ProjectStore.Present) store.readIdentity()).identity()
                            .createdAt(), "the rest of the identity should be kept"));
        }

        @Test
        @DisplayName("writes nothing for a store whose identity record does not exist")
        void absentStore() {
            Optional<ProjectStoreIdentity> written;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(store.lockKey());
                written = store.writeUnenrolledAt(transaction, Instant.parse("2026-12-10T09:30:00Z"));
            }

            assertAll(
                    () -> assertTrue(written.isEmpty(), "a missing store has nothing to mark"),
                    () -> assertFalse(Files.exists(store.identityFile()), "no identity record should be created"));
        }

        @Test
        @DisplayName("refuses the identity of another project and writes nothing")
        void foreignIdentity() throws Exception {
            var otherId = name("project-");
            var other = new ProjectStore(base, otherId);
            Files.createDirectories(other.root());
            Files.writeString(other.identityFile(), ProjectStoreIdentityCodecTest.ENROLLED, UTF_8);
            var before = Files.readAllBytes(other.identityFile());

            assertThrows(StoreRefusal.class, () -> writeForeign(other), "a foreign identity is refused");

            assertArrayEquals(before, Files.readAllBytes(other.identityFile()), "the foreign identity should stay");
        }

        private void writeForeign(ProjectStore other) {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(other.lockKey());
                other.writeUnenrolledAt(transaction, Instant.parse("2026-12-10T09:30:00Z"));
            }
        }
    }

    @Nested
    @DisplayName("the enrolment in force")
    class EnrolmentInForce {

        private static final Instant LATER = Instant.parse("2027-01-10T09:30:00Z");

        private void continued(Instant at) {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(store.lockKey());
                store.continueEnrolment(transaction, at);
            }
        }

        private void unenrolled(Instant at) {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(store.lockKey());
                store.writeUnenrolledAt(transaction, at);
            }
        }

        private ProjectStoreIdentity named(@Nullable Instant enrolledAt) {
            return ProjectStoreIdentity.builder().projectId(PROJECT).projectRoot(root()).displayName(name("shown-"))
                    .createdAt(identity.createdAt()).enrolledAt(enrolledAt).build();
        }

        @Test
        @DisplayName("began with the creation of a store whose identity names no instant")
        void beginsWithTheCreation() {
            create(named(null));

            assertEquals(Optional.of(identity.createdAt()), store.enrolmentInForce(),
                    "a new store knows when its enrolment began");
        }

        @Test
        @DisplayName("goes on when the enrolment is written again, and begins anew behind an unenrolment")
        void goesOnUntilItEnds() {
            create(identity);

            continued(LATER);
            var goingOn = store.enrolmentInForce();
            unenrolled(LATER);
            var ended = store.enrolmentInForce();
            continued(LATER.minusSeconds(5));

            assertAll(
                    () -> assertEquals(Optional.of(identity.createdAt()), goingOn, "the enrolment should go on"),
                    () -> assertEquals(Optional.empty(), ended, "an unenrolled project has none in force"),
                    () -> assertEquals(Optional.of(LATER), store.enrolmentInForce(),
                            "a clock set back does not precede the end"));
        }

        @Test
        @DisplayName("is unknown to an absent, an unreadable and an earlier identity record, and to the last until enrolled")
        void isUnknown() throws Exception {
            var absent = store.enrolmentInForce();
            Files.createDirectories(store.root());
            Files.writeString(store.identityFile(), "{\"format_version\":1", UTF_8);
            var unreadable = store.enrolmentInForce();
            Files.write(store.identityFile(), ProjectStoreIdentityCodec.write(named(null)));
            var earlier = store.enrolmentInForce();

            continued(LATER);

            assertAll(
                    () -> assertEquals(Optional.empty(), absent, "an absent record cannot tell"),
                    () -> assertEquals(Optional.empty(), unreadable, "an unreadable record cannot tell"),
                    () -> assertEquals(Optional.empty(), earlier, "a record without the instant cannot tell"),
                    () -> assertEquals(Optional.of(LATER), store.enrolmentInForce(),
                            "the next enrolment should record it"));
        }

        @Test
        @DisplayName("is unknown where the identity record cannot be read at all")
        void isUnknownToARecordThatCannotBeRead() throws Exception {
            Files.createDirectories(store.identityFile());

            assertEquals(Optional.empty(), store.enrolmentInForce(), "a directory in its place tells nothing");
        }

        @Test
        @DisplayName("begins at the project's latest grant where the clock lies before it, so that grant ends too")
        void beginsNotBeforeTheLatestGrant() {
            create(identity);
            var workspace = JournalScope.workspace(base, PROJECT);
            var grant = CoreGenerators.grantRecords().next().toBuilder().at(LATER).build();
            var log = GrantLog.ofWorkspace(workspace);
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                Files.createDirectories(workspace.journalFile().getParent());
                var write = ScopeTransaction.open(transaction, workspace, AuditSinkDoubles.capturing(newCapture()),
                        Clock.fixed(LATER, ZoneOffset.UTC));
                log.append(write, grant);
                write.commit();
                store.startEnrolment(transaction, LATER.minusSeconds(60));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }

            assertAll(
                    () -> assertEquals(Optional.of(LATER), store.enrolmentInForce(), "the cut covers the grant"),
                    () -> assertEquals(List.of(grant), log.read().records(), "the line of the grant should stay"),
                    () -> assertEquals(List.of(), log.read().grantedUnder(store), "the grant should have ended"));
        }
    }
}
