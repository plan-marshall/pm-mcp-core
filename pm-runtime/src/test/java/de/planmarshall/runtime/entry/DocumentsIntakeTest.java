/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.entry;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.spi.RemovalRequest;
import de.planmarshall.core.spi.TrackedPathPort;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.PendingEntryStore.Integrity;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.SourceManifest.Kind;
import de.planmarshall.core.store.SourceManifest.Source;
import de.planmarshall.core.store.SourceManifest.SourceFile;
import de.planmarshall.core.store.SourceManifest.Trust;
import de.planmarshall.core.store.SourceManifestCodec;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.config.DocumentsMode;
import de.planmarshall.runtime.config.MachineConfigurationStore;
import de.planmarshall.runtime.entry.DocumentsCheck.Admitted;
import de.planmarshall.runtime.entry.DocumentsCheck.Pick;
import de.planmarshall.runtime.entry.DocumentsCheck.Refusal;
import de.planmarshall.runtime.entry.DocumentsCheck.Refused;
import de.planmarshall.runtime.entry.DocumentsCheck.Root;
import de.planmarshall.runtime.entry.DocumentsCheck.Roots;
import de.planmarshall.runtime.entry.DocumentsIntake.Ask;
import de.planmarshall.runtime.entry.DocumentsIntake.Decided;
import de.planmarshall.runtime.entry.DocumentsIntake.Failed;
import de.planmarshall.runtime.entry.DocumentsIntake.Outcome;
import de.planmarshall.runtime.entry.DocumentsIntake.Stored;
import de.planmarshall.runtime.entry.LoopbackOnly.Origin;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.test.AuditSinkDoubles;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The intake of documents as a source of a start (State Catalogue § Documents as a Source,
 * {@code source-documents.mode} and {@code source-documents.store}), on a pending entry of a workspace in a test base
 * with the lock manager of the runtime: a refused pick stores nothing, the mode is asked or decided by the machine's
 * value, a copy and a move store the documents with their manifest entry, the manifest verifies every stored file, a
 * pick marked as written by others is recorded third-party, and a move deletes an original only after the commit and
 * never a file git tracks.
 * <p>
 * The refusal codes, the reference {@code documents/<n>}, the origin names and the layout
 * {@code pending/<entry>/sources/documents/<n>/} are the contract. The project, the entry, the instant and the contents
 * are generated; the names of files and directories carry a fixed first letter, which fixes their order, and a
 * generated word.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Documents intake")
class DocumentsIntakeTest {

    @TempDir
    Path temp;

    private Path base;
    private Path checkout;
    private Path home;
    private Roots roots;

    private Instant now;
    private Clock clock;
    private EntryId entryId;
    private final AuditSink auditSink = AuditSinkDoubles.capturing();
    private final TrackedPathPort tracked = createStrictMock(TrackedPathPort.class);

    private FileLockManager lockManager;
    private JournalScope workspace;
    private PendingEntryStore store;
    private DocumentsIntake intake;

    @BeforeEach
    void createEntry() throws IOException {
        base = Files.createDirectory(temp.resolve("base"));
        checkout = Files.createDirectory(temp.resolve("checkout")).toRealPath();
        home = Files.createDirectory(temp.resolve("home")).toRealPath();
        roots = new Roots(checkout, home);
        now = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        clock = Clock.fixed(now, ZoneOffset.UTC);
        entryId = entryId();
        lockManager = new FileLockManager(auditSink);
        workspace = JournalScope.workspace(base, RuntimeGenerators.projectIds().next());
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        store = new PendingEntryStore(workspace);
        intake = new DocumentsIntake(store, tracked);
        inWorkspace(transaction -> {
            store.create(transaction, entry(entryId));
            return entryId;
        });
    }

    private static EntryId entryId() {
        return new EntryId("ent-" + Generators.strings("0123456789abcdef", 16, 16).next());
    }

    private static PendingEntryRecord entry(EntryId id) {
        // Contract literals: the start state of a bootstrap and the empty JSON objects of its facts and options
        return PendingEntryRecord.builder().entryId(id).kind(PendingEntryRecord.Kind.PLAN).createdAt(Instant.EPOCH)
                .updatedAt(Instant.EPOCH)
                .bootstrap(PendingEntryRecord.Bootstrap.builder().state("start.sources").callStack(List.of())
                        .facts("{}").options("{}").build())
                .build();
    }

    /** Runs the work in a workspace transaction and commits it. */
    private <T> T inWorkspace(Function<ScopeTransaction, T> work) {
        try (var lock = lockManager.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var transaction = ScopeTransaction.open(lock, workspace, auditSink, clock);
            var result = work.apply(transaction);
            transaction.commit();
            return result;
        }
    }

    /** @return a name that sorts by its fixture prefix and is otherwise generated */
    private static String name(String prefix) {
        return prefix + "-" + CoreGenerators.lowerCaseWords(4, 10).next();
    }

    private static Path write(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.write(file, Generators.letterStrings(1, 200).next().getBytes(UTF_8));
    }

    private Admitted checked(boolean byOthers, Path... paths) {
        return assertInstanceOf(Admitted.class, DocumentsCheck.check(roots, new Pick(List.of(paths), byOthers)),
                "the pick of the fixture should be admitted");
    }

    /**
     * Stores the pick in its own transaction and commits what was staged. A failed store staged nothing, and a
     * transaction without a target has nothing to commit, so it is closed uncommitted.
     */
    private Outcome stored(Admitted admitted, DocumentsMode mode, Origin origin) {
        try (var lock = lockManager.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var transaction = ScopeTransaction.open(lock, workspace, auditSink, clock);
            var outcome = intake.store(transaction, entryId, admitted, mode, origin, now);
            if (outcome instanceof Stored) {
                transaction.commit();
            }
            return outcome;
        }
    }

    private Stored storedSource(Admitted admitted, DocumentsMode mode, Origin origin) {
        return assertInstanceOf(Stored.class, stored(admitted, mode, origin), "the pick should be stored");
    }

    private SourceManifest manifest() {
        return store.readSources(entryId).orElseThrow();
    }

    /** @return the directory {@code pending/<entry>/sources/documents}, a contract path of the source directory */
    private Path documentsDirectory() {
        return workspace.resolve(PendingEntryStore.DIRECTORY).resolve(entryId.value()).resolve("sources")
                .resolve("documents");
    }

    private void assertNothingStored() {
        assertAll(
                () -> assertEquals(SourceManifest.empty(), manifest(), "the manifest of the entry is unchanged"),
                () -> assertFalse(Files.exists(documentsDirectory()), "no document is stored for the entry"));
    }

    /** @return the regular files of the entry's directory whose content is the given bytes */
    private List<Path> entryFilesHolding(byte[] content) throws IOException {
        var entry = workspace.resolve(PendingEntryStore.DIRECTORY).resolve(entryId.value());
        var holding = new ArrayList<Path>();
        try (var walk = Files.walk(entry)) {
            for (var file : walk.filter(Files::isRegularFile).toList()) {
                if (Arrays.equals(content, Files.readAllBytes(file))) {
                    holding.add(file);
                }
            }
        }
        return holding;
    }

    private static String sha256(byte[] content) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    }

    @Nested
    @DisplayName("a refused pick stores nothing")
    class RefusedPick {

        @Test
        @DisplayName("a pick the check refuses leaves the manifest and the source directory as they were")
        void refusedCheck() throws Exception {
            var existing = write(checkout.resolve(name("a")));
            var missing = checkout.resolve(name("m"));

            var checked = DocumentsCheck.check(roots, new Pick(List.of(existing, missing), false));

            assertEquals(new Refused(List.of(new Refusal(missing.toString(), "not_found"))), checked,
                    "the pick with a missing path is refused");
            assertNothingStored();
        }

        @Test
        @DisplayName("a document deleted between check and store fails not_found, and a move deletes no original")
        void deletedBetweenCheckAndStore() throws Exception {
            var kept = write(checkout.resolve(name("a")));
            var gone = write(checkout.resolve(name("b")));
            var admitted = checked(false, kept, gone);
            Files.delete(gone);
            replay(tracked);

            var outcome = stored(admitted, DocumentsMode.MOVE, Origin.TERMINAL_CLIENT);

            assertEquals(new Failed("not_found", List.of(new Refusal(gone.toString(), "not_found"))), outcome,
                    "the store fails with the gone document");
            assertNothingStored();
            assertTrue(Files.exists(kept), "a failed move deletes no original");
            verify(tracked);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a document replaced after the check by a link out of the roots fails not_found, never read")
        void replacedByALinkBetweenCheckAndStore() throws Exception {
            var file = write(checkout.resolve(name("a")));
            var admitted = checked(false, file);
            var outside = write(temp.resolve(name("o")).resolve(name("s")));
            var secret = Files.readAllBytes(outside);
            Files.delete(file);
            Files.createSymbolicLink(file, outside);
            replay(tracked);

            var outcome = stored(admitted, DocumentsMode.COPY, Origin.TERMINAL_CLIENT);

            assertEquals(new Failed("not_found", List.of(new Refusal(file.toString(), "not_found"))), outcome,
                    "the store never reads through the link");
            assertNothingStored();
            assertEquals(List.of(), entryFilesHolding(secret), "the outside content is nowhere in the entry");
            verify(tracked);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a document whose directory became a link out of the roots after the check fails outside_allowed")
        void parentReplacedByALinkBetweenCheckAndStore() throws Exception {
            var directory = checkout.resolve(name("d"));
            var file = write(directory.resolve(name("a")));
            var admitted = checked(false, file);
            var outside = write(temp.resolve(name("o")).resolve(file.getFileName()));
            var secret = Files.readAllBytes(outside);
            Files.delete(file);
            Files.delete(directory);
            Files.createSymbolicLink(directory, outside.getParent());
            replay(tracked);

            var outcome = stored(admitted, DocumentsMode.COPY, Origin.TERMINAL_CLIENT);

            assertEquals(new Failed("outside_allowed", List.of(new Refusal(file.toString(), "outside_allowed"))),
                    outcome, "a path that resolves elsewhere now is refused");
            assertNothingStored();
            assertEquals(List.of(), entryFilesHolding(secret), "the outside content is nowhere in the entry");
            verify(tracked);
        }

        @Test
        @DisplayName("a move from a device on the network fails loopback_only")
        void moveFromTheNetwork() throws Exception {
            var file = write(checkout.resolve(name("a")));
            var admitted = checked(false, file);
            replay(tracked);

            var outcome = stored(admitted, DocumentsMode.MOVE, Origin.NETWORK_DEVICE);

            assertEquals(new Failed("loopback_only", List.of()), outcome,
                    "a move from the network is loopback-only");
            assertNothingStored();
            assertTrue(Files.exists(file), "a refused move deletes no original");
            verify(tracked);
        }

        @Test
        @DisplayName("documents of the home directory from a device on the network fail loopback_only")
        void homeFromTheNetwork() throws Exception {
            var file = write(home.resolve(name("a")));
            var admitted = checked(false, file);
            replay(tracked);

            var outcome = stored(admitted, DocumentsMode.COPY, Origin.NETWORK_DEVICE);

            assertEquals(Root.HOME, admitted.root(), "the fixture is a pick of the home directory");
            assertEquals(new Failed("loopback_only", List.of()), outcome,
                    "documents outside the checkout are loopback-only");
            assertNothingStored();
            verify(tracked);
        }

        @Test
        @DisplayName("matched control: a copy of checkout documents from a device on the network is stored")
        void checkoutCopyFromTheNetwork() throws Exception {
            var file = write(checkout.resolve(name("a")));
            var admitted = checked(false, file);
            replay(tracked);

            var outcome = storedSource(admitted, DocumentsMode.COPY, Origin.NETWORK_DEVICE);

            assertAll(
                    () -> assertEquals(Optional.of(outcome.source()), manifest().source(outcome.source().sourceId()),
                            "the manifest holds the stored source"),
                    () -> assertTrue(Files.isRegularFile(documentsDirectory().resolve("1")
                            .resolve(file.getFileName())), "the document is stored for the entry"));
            verify(tracked);
        }
    }

    @Nested
    @DisplayName("the mode of a pick")
    class Mode {

        private MachineConfigurationStore configuration;

        @BeforeEach
        void openConfiguration() {
            configuration = new MachineConfigurationStore(MachineConfigurationStore.file(base), lockManager);
        }

        @Test
        @DisplayName("the machine value ask opens the wait with copy preselected")
        void askPreselectsCopy() {
            assertEquals(new Ask(DocumentsMode.COPY), DocumentsIntake.mode(DocumentsMode.ASK),
                    "the wait of the mode preselects copy");
        }

        @ParameterizedTest(name = "the stored mode {0} is decided")
        @EnumSource(value = DocumentsMode.class, names = {"COPY", "MOVE"})
        @DisplayName("a stored copy or move decides the mode and skips the wait")
        void storedModeIsDecided(DocumentsMode stored) {
            assertEquals(new Decided(stored), DocumentsIntake.mode(stored), "a stored mode skips the wait");
        }

        @Test
        @DisplayName("an answer with always writes the machine's value, so the next pick is decided")
        void answerAlwaysWritesTheMachineValue() {
            var before = configuration.read().documentsMode();

            var answer = DocumentsIntake.answer(configuration, DocumentsMode.MOVE, true);

            assertAll(
                    () -> assertEquals(DocumentsMode.ASK, before, "the machine asks before the answer"),
                    () -> assertEquals(DocumentsMode.MOVE, answer, "the answer is the mode of the pick"),
                    () -> assertEquals(DocumentsMode.MOVE, configuration.read().documentsMode(),
                            "the answer is the machine's value now"),
                    () -> assertEquals(new Decided(DocumentsMode.MOVE),
                            DocumentsIntake.mode(configuration.read().documentsMode()),
                            "the next pick skips the wait"));
        }

        @Test
        @DisplayName("an answer with always replaces an earlier machine value at its revision")
        void answerAlwaysReplacesAnEarlierValue() {
            DocumentsIntake.answer(configuration, DocumentsMode.MOVE, true);

            DocumentsIntake.answer(configuration, DocumentsMode.COPY, true);

            assertEquals(DocumentsMode.COPY, configuration.read().documentsMode(),
                    "the later answer is the machine's value");
        }

        @Test
        @DisplayName("an answer without always leaves the machine's value at ask")
        void answerOnceLeavesTheMachineValue() {
            var answer = DocumentsIntake.answer(configuration, DocumentsMode.COPY, false);

            assertAll(
                    () -> assertEquals(DocumentsMode.COPY, answer, "the answer is the mode of the pick"),
                    () -> assertEquals(DocumentsMode.ASK, configuration.read().documentsMode(),
                            "the machine still asks for the mode"),
                    () -> assertFalse(Files.exists(configuration.store()),
                            "an answer for once writes no configuration"));
        }

        @ParameterizedTest(name = "ask is no answer, always={0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("ask is no answer of the wait")
        void askIsNoAnswer(boolean always) {
            assertThrows(IllegalArgumentException.class,
                    () -> DocumentsIntake.answer(configuration, DocumentsMode.ASK, always),
                    "the answer of the mode is copy or move");
            assertFalse(Files.exists(configuration.store()), "a refused answer writes no configuration");
        }
    }

    @Nested
    @DisplayName("a copy")
    class Copy {

        @Test
        @DisplayName("stores the tree under documents/1, keeps the originals and records one trusted source")
        void storesTheTree() throws Exception {
            var directory = name("d");
            var nested = name("n");
            var top = write(checkout.resolve(directory).resolve(name("a")));
            var deep = write(checkout.resolve(directory).resolve(nested).resolve(name("b")));
            var topPath = directory + "/" + top.getFileName();
            var deepPath = directory + "/" + nested + "/" + deep.getFileName();
            replay(tracked);

            var outcome = storedSource(checked(false, checkout.resolve(directory)), DocumentsMode.COPY,
                    Origin.LOOPBACK_LISTENER);

            var source = outcome.source();
            assertAll(
                    () -> assertArrayEquals(Files.readAllBytes(top),
                            Files.readAllBytes(documentsDirectory().resolve("1").resolve(topPath)),
                            "the top file is stored with its content"),
                    () -> assertArrayEquals(Files.readAllBytes(deep),
                            Files.readAllBytes(documentsDirectory().resolve("1").resolve(deepPath)),
                            "the nested file is stored in its tree"),
                    () -> assertEquals(List.of(source), manifest().sources(), "the manifest has one source"),
                    () -> assertEquals(outcome.manifest(), manifest(), "the outcome carries the stored manifest"),
                    () -> assertEquals(Kind.DOCUMENTS, source.kind(), "the source is of the kind documents"),
                    () -> assertEquals("documents/1", source.reference(), "the reference is documents/1"),
                    () -> assertEquals("checkout", source.origin(), "the origin is the checkout root"),
                    () -> assertEquals(Trust.TRUSTED, source.trust(), "an unmarked source is trusted"),
                    () -> assertEquals(now, source.addedAt(), "the source is added at the given instant"),
                    () -> assertEquals(List.of("documents/1/" + topPath, "documents/1/" + deepPath),
                            source.files().stream().map(SourceManifest.SourceFile::path).toList(),
                            "the files are recorded below documents/1"),
                    () -> assertEquals(RemovalRequest.none(), outcome.removal(),
                            "a copy asks for no removal"));
            verify(tracked);
        }

        @Test
        @DisplayName("keeps every original as it was after the commit")
        void keepsTheOriginals() throws Exception {
            var file = write(checkout.resolve(name("a")));
            var content = Files.readAllBytes(file);
            replay(tracked);

            storedSource(checked(false, file), DocumentsMode.COPY, Origin.TERMINAL_CLIENT);

            assertArrayEquals(content, Files.readAllBytes(file), "the original of a copy stays as it was");
            verify(tracked);
        }

        @Test
        @DisplayName("a second store of the entry uses documents/2")
        void secondStoreUsesTheNextNumber() throws Exception {
            var first = write(checkout.resolve(name("a")));
            var second = write(home.resolve(name("b")));
            replay(tracked);
            var one = storedSource(checked(false, first), DocumentsMode.COPY, Origin.TERMINAL_CLIENT);

            var two = storedSource(checked(false, second), DocumentsMode.COPY, Origin.TERMINAL_CLIENT);

            assertAll(
                    () -> assertEquals("documents/2", two.source().reference(), "the second store is documents/2"),
                    () -> assertEquals("home", two.source().origin(), "the origin is the home root"),
                    () -> assertEquals(List.of(one.source(), two.source()), manifest().sources(),
                            "the manifest holds both sources in order"),
                    () -> assertTrue(Files.isRegularFile(documentsDirectory().resolve("1")
                            .resolve(first.getFileName())), "the first store stays under documents/1"),
                    () -> assertTrue(Files.isRegularFile(documentsDirectory().resolve("2")
                            .resolve(second.getFileName())), "the second file is under documents/2"));
            verify(tracked);
        }

        @Test
        @DisabledOnOs(OS.WINDOWS)
        @DisplayName("a store after a document with a line feed in its name ('a\\nb.md') uses documents/2")
        void aLineFeedInANameStillCountsItsNumber() throws Exception {
            // Contract literal: a line feed in a file name, which a pattern without DOTALL does not match past
            var first = write(checkout.resolve(name("a") + "\nb.md"));
            var second = write(home.resolve(name("b")));
            replay(tracked);
            var one = storedSource(checked(false, first), DocumentsMode.COPY, Origin.TERMINAL_CLIENT);

            var two = storedSource(checked(false, second), DocumentsMode.COPY, Origin.TERMINAL_CLIENT);

            assertAll(
                    () -> assertEquals("documents/1", one.source().reference(), "the first store is documents/1"),
                    () -> assertEquals("documents/1/" + first.getFileName(),
                            one.source().files().getFirst().path(), "the stored path keeps the line feed"),
                    () -> assertEquals("documents/2", two.source().reference(), "the second store is documents/2"),
                    () -> assertTrue(Files.isRegularFile(documentsDirectory().resolve("1")
                            .resolve(first.getFileName())), "the first store stays under documents/1"),
                    () -> assertTrue(Files.isRegularFile(documentsDirectory().resolve("2")
                            .resolve(second.getFileName())), "the second file is under documents/2"));
            verify(tracked);
        }
    }

    @Nested
    @DisplayName("the manifest of a stored pick")
    class Manifest {

        @Test
        @DisplayName("names the size and the SHA-256 of every stored file")
        void verifiesSizeAndDigest() throws Exception {
            var directory = name("d");
            var top = write(checkout.resolve(directory).resolve(name("a")));
            var deep = write(checkout.resolve(directory).resolve(name("n")).resolve(name("b")));
            var originals = List.of(Files.readAllBytes(top), Files.readAllBytes(deep));
            replay(tracked);

            var files = storedSource(checked(false, checkout.resolve(directory)), DocumentsMode.COPY,
                    Origin.TERMINAL_CLIENT).source().files();

            assertEquals(originals.size(), files.size(), "every document has its manifest file");
            for (var index = 0; index < files.size(); index++) {
                var file = files.get(index);
                var bytes = Files.readAllBytes(store.sourcesDirectory(entryId).resolve(file.path()));
                assertArrayEquals(originals.get(index), bytes, "the stored file is the picked document");
                assertEquals(bytes.length, file.size(), "the manifest names the stored size");
                assertEquals(sha256(bytes), file.sha256(), "the manifest names the stored SHA-256");
            }
            verify(tracked);
        }

        @Test
        @DisplayName("the entry verifies under the workspace lock after the commit")
        void entryVerifiesAfterTheCommit() throws Exception {
            var file = write(checkout.resolve(name("a")));
            replay(tracked);
            storedSource(checked(false, file), DocumentsMode.COPY, Origin.TERMINAL_CLIENT);

            Integrity integrity;
            try (var lock = lockManager.openTransaction()) {
                lock.acquire(workspace.lockKey());
                integrity = store.verify(lock, entryId, auditSink);
            }

            assertEquals(new Integrity.Verified(entryId), integrity, "the entry verifies after the store");
            verify(tracked);
        }

        @Test
        @DisplayName("a pick marked as written by others is recorded third_party, never screened, and round-trips")
        void byOthersIsThirdParty() throws Exception {
            var file = write(checkout.resolve(name("a")));
            replay(tracked);

            var outcome = storedSource(checked(true, file), DocumentsMode.COPY, Origin.TERMINAL_CLIENT);

            var read = manifest();
            var manifestFile = store.sourcesStore(entryId);
            assertAll(
                    () -> assertEquals(Trust.THIRD_PARTY, outcome.source().trust(),
                            "a source by others is third-party"),
                    () -> assertNull(outcome.source().verdict(), "a third-party source is never screened"),
                    () -> assertEquals(outcome.manifest(), read, "the stored manifest reads back as staged"),
                    () -> assertEquals(Optional.of(Trust.THIRD_PARTY),
                            read.source(outcome.source().sourceId()).map(Source::trust),
                            "the trust survives the stored manifest"),
                    () -> assertEquals(read, SourceManifestCodec.read(manifestFile, SourceManifestCodec.write(read)),
                            "the manifest round-trips through its codec"),
                    () -> assertTrue(new String(Files.readAllBytes(manifestFile), UTF_8).contains("third_party"),
                            "the manifest file names the wire trust"),
                    () -> assertTrue(read.holdsThirdPartyContent(), "the manifest holds third-party content"));
            verify(tracked);
        }

        @Test
        @DisplayName("matched control: an unmarked pick is recorded trusted and holds no third-party content")
        void unmarkedIsTrusted() throws Exception {
            var file = write(checkout.resolve(name("a")));
            replay(tracked);

            var outcome = storedSource(checked(false, file), DocumentsMode.COPY, Origin.TERMINAL_CLIENT);

            assertAll(
                    () -> assertEquals(Trust.TRUSTED, outcome.source().trust(), "an unmarked source is trusted"),
                    () -> assertNull(outcome.source().verdict(), "a trusted source carries no verdict"),
                    () -> assertFalse(manifest().holdsThirdPartyContent(),
                            "the manifest holds no third-party content"));
            verify(tracked);
        }
    }

    @Nested
    @DisplayName("a move")
    class Move {

        @Test
        @DisplayName("deletes a file git does not track where it was, after the commit and not before")
        void deletesAnUntrackedOriginalAfterTheCommit() throws Exception {
            var directory = name("d");
            var file = write(checkout.resolve(directory).resolve(name("a")));
            var content = Files.readAllBytes(file);
            var admitted = checked(false, file);
            expect(tracked.isTracked(directory + "/" + file.getFileName())).andReturn(false);
            replay(tracked);

            Outcome outcome;
            boolean existedBeforeTheCommit;
            try (var lock = lockManager.openTransaction()) {
                lock.acquire(workspace.lockKey());
                var transaction = ScopeTransaction.open(lock, workspace, auditSink, clock);
                outcome = intake.store(transaction, entryId, admitted, DocumentsMode.MOVE, Origin.TERMINAL_CLIENT,
                        now);
                existedBeforeTheCommit = Files.exists(file);
                transaction.commit();
            }

            var stored = assertInstanceOf(Stored.class, outcome, "the move should be stored");
            assertAll(
                    () -> assertTrue(existedBeforeTheCommit, "no original is deleted before the commit"),
                    () -> assertFalse(Files.exists(file), "the untracked original is deleted after it"),
                    () -> assertArrayEquals(content, Files.readAllBytes(documentsDirectory().resolve("1")
                            .resolve(directory).resolve(file.getFileName())), "the moved document is stored"),
                    () -> assertTrue(stored.removal().isEmpty(), "an untracked file needs no removal landing"));
            verify(tracked);
        }

        @Test
        @DisplayName("a stop before the commit leaves the originals in place")
        void aStopBeforeTheCommitDeletesNothing() throws Exception {
            var file = write(checkout.resolve(name("a")));
            var admitted = checked(false, file);
            expect(tracked.isTracked(file.getFileName().toString())).andReturn(false);
            replay(tracked);

            try (var lock = lockManager.openTransaction()) {
                lock.acquire(workspace.lockKey());
                var transaction = ScopeTransaction.open(lock, workspace, auditSink, clock);
                intake.store(transaction, entryId, admitted, DocumentsMode.MOVE, Origin.TERMINAL_CLIENT, now);
            }

            assertTrue(Files.exists(file), "a move that never commits deletes nothing");
            verify(tracked);
        }

        @Test
        @DisplayName("deletes a file of the home directory without asking whether git tracks it")
        void deletesAHomeOriginalWithoutAskingGit() throws Exception {
            var file = write(home.resolve(name("a")));
            var admitted = checked(false, file);
            replay(tracked);

            var stored = storedSource(admitted, DocumentsMode.MOVE, Origin.LOOPBACK_LISTENER);

            assertAll(
                    () -> assertFalse(Files.exists(file), "the original of home is deleted after the commit"),
                    () -> assertTrue(Files.isRegularFile(documentsDirectory().resolve("1")
                            .resolve(file.getFileName())), "the moved home document is stored"),
                    () -> assertEquals("home", stored.source().origin(), "the origin is the home root"),
                    () -> assertTrue(stored.removal().isEmpty(), "a home file needs no removal landing"));
            verify(tracked);
        }

        @Test
        @DisplayName("never deletes a file git tracks: it stays and the removal request names its checkout path")
        void leavesATrackedOriginalToTheRemovalLanding() throws Exception {
            var directory = name("d");
            var trackedFile = write(checkout.resolve(directory).resolve(name("a")));
            var untrackedFile = write(checkout.resolve(directory).resolve(name("b")));
            var trackedPath = directory + "/" + trackedFile.getFileName();
            var admitted = checked(false, trackedFile, untrackedFile);
            expect(tracked.isTracked(trackedPath)).andReturn(true);
            expect(tracked.isTracked(directory + "/" + untrackedFile.getFileName())).andReturn(false);
            replay(tracked);

            var stored = storedSource(admitted, DocumentsMode.MOVE, Origin.TERMINAL_CLIENT);

            assertAll(
                    () -> assertTrue(Files.exists(trackedFile), "the tracked original still exists"),
                    () -> assertFalse(Files.exists(untrackedFile), "the untracked original beside it is deleted"),
                    () -> assertEquals(List.of(trackedPath), stored.removal().paths(),
                            "the removal names the tracked checkout path"),
                    () -> assertEquals(Map.of(trackedPath, StoreDigest.of(Files.readAllBytes(trackedFile)).sha256()),
                            stored.removal().digests(), "the digest is the one of the tracked file's content"),
                    () -> assertEquals(stored.source().files().stream()
                                    .filter(file -> file.path().endsWith("/" + trackedPath)).map(SourceFile::sha256)
                                    .toList(), List.copyOf(stored.removal().digests().values()),
                            "the request's digest equals the stored copy's"),
                    () -> assertEquals(2, stored.source().files().size(), "both documents are stored"));
            verify(tracked);
        }

        @Test
        @EnabledOnOs(OS.LINUX)
        @DisplayName("a tracked original the removal cannot name (a backslash in its name) fails not_readable with"
                + " nothing staged")
        void aTrackedPathTheRemovalRefusesStagesNothing() throws Exception {
            // Contract: a backslash is a legal character of a Linux file name and none of a removal path
            var named = CoreGenerators.lowerCaseWords(4, 10).next() + "\\" + CoreGenerators.lowerCaseWords(4, 10).next()
                    + ".md";
            var file = write(checkout.resolve(named));
            var admitted = checked(false, file);
            expect(tracked.isTracked(named)).andReturn(true);
            replay(tracked);

            Outcome outcome;
            try (var lock = lockManager.openTransaction()) {
                lock.acquire(workspace.lockKey());
                var transaction = ScopeTransaction.open(lock, workspace, auditSink, clock);
                outcome = intake.store(transaction, entryId, admitted, DocumentsMode.MOVE, Origin.TERMINAL_CLIENT,
                        now);
                assertThrows(IllegalStateException.class, transaction::commit,
                        "the failed store staged no target to commit");
            }

            var failed = assertInstanceOf(Failed.class, outcome, "the move should fail as a whole");
            assertAll(
                    () -> assertEquals("not_readable", failed.cause(), "the cause is not_readable"),
                    () -> assertEquals(List.of("not_readable"),
                            failed.refusals().stream().map(Refusal::cause).toList(),
                            "the one refusal is not_readable"),
                    () -> assertTrue(failed.refusals().getFirst().path().contains(named),
                            "the refusal names the refused path"),
                    () -> assertTrue(Files.exists(file), "a failed move deletes no original"));
            assertNothingStored();
            verify(tracked);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a directory with a file and a link to it, untracked: the one original is deleted after the commit")
        void deletesTheOneOriginalOfAFileAndItsLink() throws Exception {
            var directory = name("d");
            var file = write(checkout.resolve(directory).resolve(name("a")));
            var link = Files.createSymbolicLink(checkout.resolve(directory).resolve(name("l")), file);
            var admitted = checked(false, checkout.resolve(directory));
            expect(tracked.isTracked(directory + "/" + file.getFileName())).andReturn(false).times(2);
            replay(tracked);

            var stored = storedSource(admitted, DocumentsMode.MOVE, Origin.TERMINAL_CLIENT);

            assertAll(
                    () -> assertFalse(Files.exists(file), "the untracked original is deleted after it"),
                    () -> assertEquals(List.of("documents/1/" + directory + "/" + file.getFileName(),
                                    "documents/1/" + directory + "/" + link.getFileName()),
                            stored.source().files().stream().map(SourceManifest.SourceFile::path).toList(),
                            "the file and the link are stored as documents"),
                    () -> assertTrue(stored.removal().isEmpty(), "an untracked file needs no removal landing"));
            verify(tracked);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a directory with a file and a link to it, tracked: the removal names the original exactly once")
        void namesTheOneTrackedOriginalOfAFileAndItsLinkOnce() throws Exception {
            var directory = name("d");
            var file = write(checkout.resolve(directory).resolve(name("a")));
            Files.createSymbolicLink(checkout.resolve(directory).resolve(name("l")), file);
            var trackedPath = directory + "/" + file.getFileName();
            var admitted = checked(false, checkout.resolve(directory));
            expect(tracked.isTracked(trackedPath)).andReturn(true).times(2);
            replay(tracked);

            var stored = storedSource(admitted, DocumentsMode.MOVE, Origin.TERMINAL_CLIENT);

            assertAll(
                    () -> assertEquals(List.of(trackedPath), stored.removal().paths(),
                            "the removal names the original exactly once"),
                    () -> assertTrue(Files.exists(file), "the tracked original still exists"),
                    () -> assertEquals(2, stored.source().files().size(), "both documents are stored"));
            verify(tracked);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("an original that cannot be deleted is logged MOVED_DOCUMENT_NOT_DELETED and stays stored")
        void logsAnOriginalThatCannotBeDeleted() throws Exception {
            var parent = Files.createDirectory(home.resolve(name("d")));
            var file = write(parent.resolve(name("a")));
            var admitted = checked(false, file);
            replay(tracked);
            var writable = Files.getPosixFilePermissions(parent);
            // Contract literal: the POSIX permission string of a directory nothing can be deleted from
            Files.setPosixFilePermissions(parent, PosixFilePermissions.fromString("r-xr-xr-x"));
            try {
                assumeFalse(Files.isWritable(parent), "a superuser deletes from every directory");

                var stored = storedSource(admitted, DocumentsMode.MOVE, Origin.TERMINAL_CLIENT);

                assertAll(
                        () -> assertTrue(Files.exists(file), "the original that cannot be deleted stays"),
                        () -> assertTrue(Files.isRegularFile(store.sourcesDirectory(entryId)
                                        .resolve(stored.source().files().getFirst().path())),
                                "the document is stored all the same"));
                LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        RuntimeLogMessages.WARN.MOVED_DOCUMENT_NOT_DELETED.resolveIdentifierString());
                LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, file.toString());
            } finally {
                Files.setPosixFilePermissions(parent, writable);
            }
            verify(tracked);
        }

        @Test
        @DisplayName("an original changed between the store and the commit is kept with its new content and logged"
                + " MOVED_DOCUMENT_NOT_DELETED; the entry holds the earlier content")
        void keepsAnOriginalChangedBeforeTheCommit() throws Exception {
            var file = write(home.resolve(name("a")));
            var content = Files.readAllBytes(file);
            var changed = (new String(content, UTF_8) + Generators.letterStrings(1, 40).next()).getBytes(UTF_8);
            var admitted = checked(false, file);
            replay(tracked);

            Outcome outcome;
            try (var lock = lockManager.openTransaction()) {
                lock.acquire(workspace.lockKey());
                var transaction = ScopeTransaction.open(lock, workspace, auditSink, clock);
                outcome = intake.store(transaction, entryId, admitted, DocumentsMode.MOVE, Origin.TERMINAL_CLIENT,
                        now);
                Files.write(file, changed);
                transaction.commit();
            }

            var stored = assertInstanceOf(Stored.class, outcome, "the move should be stored");
            assertAll(
                    () -> assertArrayEquals(changed, Files.readAllBytes(file),
                            "the changed original is kept as it is now"),
                    () -> assertArrayEquals(content, Files.readAllBytes(store.sourcesDirectory(entryId)
                                    .resolve(stored.source().files().getFirst().path())),
                            "the entry holds the content that was read"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    RuntimeLogMessages.WARN.MOVED_DOCUMENT_NOT_DELETED.resolveIdentifierString());
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, file.toString());
            verify(tracked);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("an original replaced by a link between the store and the commit is kept, the link and its"
                + " target, and logged MOVED_DOCUMENT_NOT_DELETED")
        void keepsAnOriginalReplacedByALinkBeforeTheCommit() throws Exception {
            var file = write(home.resolve(name("a")));
            var content = Files.readAllBytes(file);
            var admitted = checked(false, file);
            replay(tracked);

            Path target;
            Outcome outcome;
            try (var lock = lockManager.openTransaction()) {
                lock.acquire(workspace.lockKey());
                var transaction = ScopeTransaction.open(lock, workspace, auditSink, clock);
                outcome = intake.store(transaction, entryId, admitted, DocumentsMode.MOVE, Origin.TERMINAL_CLIENT,
                        now);
                // The target holds the stored content: a link is kept whatever it leads to
                target = Files.write(home.resolve(name("t")), content);
                Files.delete(file);
                Files.createSymbolicLink(file, target);
                transaction.commit();
            }

            var kept = target;
            assertInstanceOf(Stored.class, outcome, "the move should be stored");
            assertAll(
                    () -> assertTrue(Files.isSymbolicLink(file), "the link in the original's place is kept"),
                    () -> assertArrayEquals(content, Files.readAllBytes(kept), "the target of the link is kept"));
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    RuntimeLogMessages.WARN.MOVED_DOCUMENT_NOT_DELETED.resolveIdentifierString());
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, file.toString());
            verify(tracked);
        }

        @Test
        @DisabledOnOs(OS.WINDOWS)
        @DisplayName("an original whose directory lost every permission before the commit is kept and logged"
                + " MOVED_DOCUMENT_NOT_DELETED")
        void logsAnOriginalThatCannotBeReached() throws Exception {
            var parent = Files.createDirectory(home.resolve(name("d")));
            var file = write(parent.resolve(name("a")));
            var admitted = checked(false, file);
            replay(tracked);
            var searchable = Files.getPosixFilePermissions(parent);

            Outcome outcome;
            try (var lock = lockManager.openTransaction()) {
                lock.acquire(workspace.lockKey());
                var transaction = ScopeTransaction.open(lock, workspace, auditSink, clock);
                outcome = intake.store(transaction, entryId, admitted, DocumentsMode.MOVE, Origin.TERMINAL_CLIENT,
                        now);
                // Contract literal: the POSIX permission string of a directory nothing below can be reached in
                Files.setPosixFilePermissions(parent, PosixFilePermissions.fromString("---------"));
                try {
                    assumeFalse(Files.isReadable(file), "a superuser reaches into every directory");
                    transaction.commit();
                } finally {
                    Files.setPosixFilePermissions(parent, searchable);
                }
            }

            assertInstanceOf(Stored.class, outcome, "the move should be stored");
            assertTrue(Files.isRegularFile(file), "the original that cannot be reached stays");
            LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                    RuntimeLogMessages.WARN.MOVED_DOCUMENT_NOT_DELETED.resolveIdentifierString());
            LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN, file.toString());
            verify(tracked);
        }

        @Test
        @DisplayName("an original someone else deleted between the store and the commit logs no warning")
        void anOriginalGoneBeforeTheCommitLogsNothing() throws Exception {
            var file = write(home.resolve(name("a")));
            var content = Files.readAllBytes(file);
            var admitted = checked(false, file);
            replay(tracked);

            Outcome outcome;
            try (var lock = lockManager.openTransaction()) {
                lock.acquire(workspace.lockKey());
                var transaction = ScopeTransaction.open(lock, workspace, auditSink, clock);
                outcome = intake.store(transaction, entryId, admitted, DocumentsMode.MOVE, Origin.TERMINAL_CLIENT,
                        now);
                Files.delete(file);
                transaction.commit();
            }

            var stored = assertInstanceOf(Stored.class, outcome, "the move should be stored");
            assertAll(
                    () -> assertFalse(Files.exists(file), "the deleted original stays deleted"),
                    () -> assertArrayEquals(content, Files.readAllBytes(store.sourcesDirectory(entryId)
                                    .resolve(stored.source().files().getFirst().path())),
                            "the entry holds the content that was read"));
            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, DocumentsIntake.class);
            verify(tracked);
        }

        @Test
        @DisplayName("matched control: a move whose originals are deleted logs no warning")
        void aCleanMoveLogsNothing() throws Exception {
            var file = write(home.resolve(name("a")));
            replay(tracked);

            storedSource(checked(false, file), DocumentsMode.MOVE, Origin.TERMINAL_CLIENT);

            LogAsserts.assertNoLogMessagePresent(TestLogLevel.WARN, DocumentsIntake.class);
            verify(tracked);
        }
    }

    @Nested
    @DisplayName("refuses a call that is no store")
    class NoStore {

        @Test
        @DisplayName("the mode ask is decided before the store")
        void askIsNoMode() throws Exception {
            var admitted = checked(false, write(checkout.resolve(name("a"))));
            replay(tracked);

            assertThrows(IllegalArgumentException.class,
                    () -> stored(admitted, DocumentsMode.ASK, Origin.TERMINAL_CLIENT),
                    "documents are stored by copy or by move");
            assertNothingStored();
            verify(tracked);
        }

        @Test
        @DisplayName("an entry that does not exist")
        void unknownEntry() throws Exception {
            var admitted = checked(false, write(checkout.resolve(name("a"))));
            var unknown = new EntryId(entryId.value() + "0");
            replay(tracked);

            assertThrows(IllegalArgumentException.class,
                    () -> inWorkspace(transaction -> intake.store(transaction, unknown, admitted, DocumentsMode.COPY,
                            Origin.TERMINAL_CLIENT, now)),
                    "the store names an existing pending entry");
            assertNothingStored();
            verify(tracked);
        }
    }
}
