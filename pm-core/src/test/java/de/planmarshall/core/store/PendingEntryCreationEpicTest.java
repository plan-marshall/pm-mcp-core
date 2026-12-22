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

import static de.planmarshall.core.store.QuestionRecordCodecTest.asked;
import static de.planmarshall.core.store.QuestionRecordCodecTest.delivered;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.PendingEntryRecord.Bootstrap;
import de.planmarshall.core.store.PendingEntryRecord.Kind;
import de.planmarshall.core.store.SourceManifest.Source;
import de.planmarshall.core.store.SourceManifest.SourceFile;
import de.planmarshall.core.store.SourceManifest.Trust;
import de.planmarshall.core.store.SourceManifest.Verdict;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The creation of an epic from a pending entry (Store Schemas § Pending Entry, Creation; Filesystem Layout § The Source
 * Directory): the entry's source directory is copied, verified, into {@code sources/} of the epic's ledger directory in
 * the shared epic worktree, the epic's machine scope takes the transcript, the question log and the decision store
 * alone, and a ledger that is populated already is completed when it agrees and refused when it differs. The project,
 * the ids, the content and the instants are generated; the store paths, the layout of the checkout and the worktree
 * and the member names are contracts.
 */
@EnableGeneratorController
@DisplayName("Pending entry creation of an epic")
class PendingEntryCreationEpicTest {

    private static final String PROJECT = "pm-mcp-core";

    // Layout contract: the shared epic worktree below the primary checkout, and the active ledger root inside it
    private static final String WORKTREE = ".marshall/local/worktrees/_epics";
    private static final String LEDGER_ROOT = ".marshall/epics";

    // Fixture paths: the stored files of the entry, one of them below a directory of the source directory
    private static final String DESCRIPTION_FILE = "description-1.md";
    private static final String FIRST_DOCUMENT = "documents/a-design.md";
    private static final String SECOND_DOCUMENT = "documents/b-notes.md";
    private static final String ISSUE_FILE = "issue.md";

    @TempDir
    Path temp;

    private Instant at;
    private Clock clock;
    private String epicId;
    private String chat;
    private String decision;
    private Map<String, byte[]> contents;

    private Path checkout;
    private Path worktree;
    private Path ledgerDirectory;
    private Path ledgerSources;
    private EpicLedgerResolver resolver;
    private JournalScope workspace;
    private JournalScope epic;
    private PendingEntryStore store;
    private PendingEntryCreation creation;
    private RecordingLockManager locks;
    private AuditSink audit;
    private EntryId entryId;
    private Path base;

    @BeforeEach
    void createScopes() throws IOException {
        QuestionRecordCodecTest.reseed();
        at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 2_000_000_000L).next());
        clock = Clock.fixed(at, ZoneOffset.UTC);
        epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 12).next();
        chat = Generators.letterStrings(10, 40).next();
        decision = Generators.letterStrings(10, 40).next();
        contents = new LinkedHashMap<>();
        contents.put(DESCRIPTION_FILE, ("d " + Generators.letterStrings(10, 40).next()).getBytes(UTF_8));
        contents.put(FIRST_DOCUMENT, ("a " + Generators.letterStrings(10, 40).next()).getBytes(UTF_8));
        contents.put(SECOND_DOCUMENT, ("b " + Generators.letterStrings(10, 40).next()).getBytes(UTF_8));
        contents.put(ISSUE_FILE, ("i " + Generators.letterStrings(10, 40).next()).getBytes(UTF_8));
        entryId = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
        var root = temp.toRealPath();
        base = root.resolve("base");
        checkout = root.resolve("checkout");
        // The shared epic worktree exists before any epic is created; its ledger root does not
        worktree = Files.createDirectories(checkout.resolve(WORKTREE));
        ledgerDirectory = worktree.resolve(LEDGER_ROOT).resolve(epicId);
        ledgerSources = ledgerDirectory.resolve("sources");
        resolver = new EpicLedgerResolver(worktree);
        workspace = JournalScope.workspace(base, PROJECT);
        epic = JournalScope.epic(base, PROJECT, epicId);
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        Files.createDirectories(epic.journalFile().getParent());
        store = new PendingEntryStore(workspace);
        creation = new PendingEntryCreation(workspace, resolver);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
    }

    private PendingEntryRecord entry() {
        return PendingEntryRecord.builder().entryId(entryId).kind(Kind.EPIC).createdAt(at).updatedAt(at)
                .bootstrap(Bootstrap.builder().state("start.ready").callStack(List.of()).facts("{}").options("{}")
                        .build())
                .build();
    }

    private SourceFile stored(String path) {
        var content = contents.get(path);
        return new SourceFile(path, content.length, StoreDigest.of(content).sha256());
    }

    /** Creates the entry with a description, two third-party documents, an issue, a transcript and its stores. */
    private SourceManifest prepareEntry() throws IOException {
        var origin = CoreGenerators.lowerCaseWords(3, 12).next();
        var manifest = new SourceManifest(3, List.of(
                new Source("source_" + CoreGenerators.lowerCaseWords(3, 12).next() + "_d",
                        SourceManifest.Kind.DESCRIPTION, "the operator", origin, Trust.TRUSTED,
                        List.of(stored(DESCRIPTION_FILE)), at, null, null),
                new Source("source_" + CoreGenerators.lowerCaseWords(3, 12).next() + "_f",
                        SourceManifest.Kind.DOCUMENTS, CoreGenerators.lowerCaseWords(3, 12).next(), origin,
                        Trust.THIRD_PARTY, List.of(stored(SECOND_DOCUMENT), stored(FIRST_DOCUMENT)), at, null, null),
                new Source("source_" + CoreGenerators.lowerCaseWords(3, 12).next() + "_i", SourceManifest.Kind.ISSUE,
                        "https://github.com/example/repo/issues/" + Generators.integers(1, 100_000).next(), origin,
                        Trust.UNTRUSTED, List.of(stored(ISSUE_FILE)), at, Verdict.CLEAN, null)));
        inWorkspace(transaction -> store.create(transaction, entry()));
        inWorkspace(transaction -> store.replaceSources(transaction, entryId, manifest));
        for (var content : contents.entrySet()) {
            var file = store.sourcesDirectory(entryId).resolve(content.getKey());
            Files.createDirectories(file.getParent());
            Files.write(file, content.getValue());
        }
        Files.createDirectories(store.chatDirectory(entryId));
        Files.writeString(store.chatDirectory(entryId).resolve("session.md"), chat, UTF_8);
        inWorkspace(transaction -> QuestionLog.ofEntry(workspace, entryId)
                .append(transaction, List.of(asked("Q-001", "Q-001"), delivered("Q-001", 1))));
        Files.writeString(workspace.resolve(PendingEntryStore.directoryPath(entryId) + "/"
                + PendingEntryStore.DECISION_LOG), decision, UTF_8);
        return manifest;
    }

    private void inWorkspace(Consumer<ScopeTransaction> work) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            var write = ScopeTransaction.open(transaction, workspace, audit, clock);
            work.accept(write);
            write.commit();
        }
    }

    /** Runs the move in one lock session of the two keys; without the commits it is the creation a crash cut off. */
    private PendingEntryCreation.Moved move(PendingEntryCreation moving, JournalScope target, boolean commit) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            transaction.acquire(target.lockKey());
            var workspaceWrite = ScopeTransaction.open(transaction, workspace, audit, clock);
            var targetWrite = ScopeTransaction.open(transaction, target, audit, clock);
            var moved = moving.move(workspaceWrite, targetWrite, entryId);
            if (commit) {
                targetWrite.commit();
                workspaceWrite.commit();
            }
            return moved;
        }
    }

    private PendingEntryCreation.Moved moveIntoEpic() {
        return move(creation, epic, true);
    }

    private static String sha256(byte[] content) throws NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    }

    /** @return every regular file below a directory by its path relative to it, names joined with a slash */
    private static Map<String, byte[]> filesBelow(Path directory) throws IOException {
        var files = new TreeMap<String, byte[]>();
        try (var walk = Files.walk(directory)) {
            for (var file : walk.filter(candidate -> Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS))
                    .toList()) {
                files.put(directory.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
            }
        }
        return files;
    }

    private Set<String> expectedLedgerFiles() {
        var names = new TreeSet<>(contents.keySet());
        names.add(SourceManifestCodec.FILE_NAME);
        return names;
    }

    @Nested
    @DisplayName("the ledger copy")
    class LedgerCopy {

        @Test
        @DisplayName("an epic target copies every file and sources.json into .marshall/epics/<epic>/sources of the worktree")
        void copiesTheSourceDirectoryIntoTheLedger() throws Exception {
            prepareEntry();
            var entryManifest = Files.readAllBytes(store.sourcesStore(entryId));

            moveIntoEpic();

            var checks = new ArrayList<Executable>();
            checks.add(() -> assertEquals(ledgerSources, resolver.ledgerDirectory(epicId).resolve("sources"),
                    "the resolver should answer the layout's directory"));
            checks.add(() -> assertEquals(expectedLedgerFiles(), filesBelow(ledgerSources).keySet(),
                    "the ledger should hold the manifest's files alone"));
            checks.add(() -> assertArrayEquals(entryManifest,
                    Files.readAllBytes(ledgerSources.resolve("sources.json")),
                    "the manifest should be copied byte for byte"));
            for (var content : contents.entrySet()) {
                checks.add(() -> assertArrayEquals(content.getValue(),
                        Files.readAllBytes(ledgerSources.resolve(content.getKey())),
                        "a copied file should hold the entry's bytes"));
            }
            checks.add(() -> assertEquals(List.of(ledgerSources), listed(ledgerDirectory),
                    "no staged file should stay beside the sources"));
            assertAll("the ledger copy", checks);
        }

        @Test
        @DisplayName("the copy of every file verifies against the size and SHA-256 of the manifest")
        void everyCopiedFileVerifiesAgainstTheManifest() throws Exception {
            var manifest = prepareEntry();

            moveIntoEpic();

            var checks = new ArrayList<Executable>();
            for (var source : manifest.sources()) {
                for (var file : source.files()) {
                    var copied = ledgerSources.resolve(file.path());
                    checks.add(() -> assertEquals(file.size(), Files.size(copied),
                            "a copied file should have the manifest's size"));
                    checks.add(() -> assertEquals(file.sha256(), sha256(Files.readAllBytes(copied)),
                            "a copied file should have the manifest's digest"));
                }
            }
            checks.add(() -> assertEquals(Optional.of(manifest), new EpicSources(ledgerDirectory).read(),
                    "the verified ledger should read as the manifest"));
            assertAll("every copied file", checks);
        }

        @Test
        @DisplayName("no file of the copy appears under the primary checkout's .marshall/epics")
        void writesNothingIntoThePrimaryCheckout() throws Exception {
            prepareEntry();

            moveIntoEpic();

            assertAll(
                    () -> assertTrue(Files.isRegularFile(ledgerSources.resolve("sources.json")),
                            "the copy should be in the shared epic worktree"),
                    () -> assertFalse(Files.exists(checkout.resolve(LEDGER_ROOT), LinkOption.NOFOLLOW_LINKS),
                            "the primary checkout should hold no ledger"),
                    () -> assertEquals(List.of(checkout.resolve(".marshall").resolve("local")),
                            listed(checkout.resolve(".marshall")),
                            "the checkout should hold the worktrees alone"));
        }

        @Test
        @DisplayName("a new reader on the ledger returns the same sources and their bytes after a restart")
        void aNewReaderReturnsTheSameSources() throws Exception {
            var manifest = prepareEntry();
            moveIntoEpic();
            creation.finish(entryId);

            var restarted = new EpicSources(new EpicLedgerResolver(worktree).ledgerDirectory(epicId));
            var read = restarted.read();

            var checks = new ArrayList<Executable>();
            checks.add(() -> assertEquals(Optional.of(manifest), read,
                    "the restarted reader should return the manifest"));
            for (var source : manifest.sources()) {
                for (var file : source.files()) {
                    checks.add(() -> assertArrayEquals(contents.get(file.path()), restarted.content(file),
                            "the restarted reader should return the bytes"));
                }
            }
            assertAll("the reader after a restart", checks);
        }

        @Test
        @DisplayName("the header's source list of the ledger is written to epic.json beside the copy and read back")
        void theHeaderListsTheLedgerSources() throws Exception {
            var manifest = prepareEntry();
            var sources = moveIntoEpic().headerSources();
            var generated = CoreGenerators.epicHeaders().next();
            var header = new EpicHeader(generated.formatVersion(), epicId, generated.title(), generated.createdAt(),
                    sources, generated.intent(), generated.workstreams(), generated.parallelizationScope(),
                    generated.autoStart(), generated.overlapMaxFiles(), generated.lifecycle(),
                    generated.terminalReason(), generated.archivedAt(), generated.completionReview());
            var headers = new EpicHeaderStore(ledgerDirectory, epic.lockKey(), locks);

            headers.create(header);

            var read = new EpicHeaderStore(ledgerDirectory, epic.lockKey(), locks).read().orElseThrow();
            assertAll(
                    () -> assertEquals(header, read, "the header should be read back equal"),
                    () -> assertEquals(manifest.sources().stream().map(Source::sourceId).toList(),
                            read.sources().stream().map(EpicHeader.Source::sourceId).toList(),
                            "the header should list every source of the entry"),
                    () -> assertEquals(Optional.of(manifest), new EpicSources(ledgerDirectory).read(),
                            "the header beside the sources should not disturb them"));
        }
    }

    @Nested
    @DisplayName("the epic's machine scope")
    class MachineScope {

        @Test
        @DisplayName("the epic's scope takes the transcript, questions and decisions, no sources/ and no request.md")
        void takesTheTranscriptAndNoSource() throws Exception {
            var manifest = prepareEntry();

            var moved = moveIntoEpic();
            var discarded = creation.finish(entryId);

            assertAll(
                    () -> assertEquals(new PendingEntryCreation.Moved(3, 4, 1, 2, 1,
                                    EpicSources.headerSources(manifest)), moved,
                            "the move should count the ledger's files"),
                    () -> assertEquals(chat, Files.readString(epic.pathBase().resolve("chat/session.md")),
                            "the transcript should be copied with its content"),
                    () -> assertEquals(decision, Files.readString(epic.pathBase().resolve("decision-log.jsonl")),
                            "the decision store should be copied with its content"),
                    () -> assertEquals(List.of(asked("Q-001", "Q-001"), delivered("Q-001", 1)),
                            new QuestionLog(epic).read().records(),
                            "the question records should move into the epic"),
                    () -> assertFalse(Files.exists(epic.pathBase().resolve("sources"), LinkOption.NOFOLLOW_LINKS),
                            "the epic's machine scope should keep no source"),
                    () -> assertFalse(Files.exists(epic.pathBase().resolve("request.md"), LinkOption.NOFOLLOW_LINKS),
                            "no request document should be composed for an epic"),
                    () -> assertTrue(discarded, "the entry directory should exist until the last act"),
                    () -> assertFalse(Files.exists(store.entryDirectory(entryId)),
                            "the entry's directory should be gone last"),
                    () -> assertEquals(Optional.empty(), store.read(entryId), "the entry's record should be gone"));
        }

        @Test
        @DisplayName("a plan target of a creation built with the resolver still takes sources/ and request.md")
        void aPlanTargetStillTakesItsSources() throws Exception {
            var manifest = prepareEntry();
            var plan = JournalScope.plan(base, PROJECT, "plan-" + CoreGenerators.lowerCaseWords(3, 12).next());
            Files.createDirectories(plan.journalFile().getParent());

            var moved = move(creation, plan, true);

            var checks = new ArrayList<Executable>();
            checks.add(() -> assertEquals(new PendingEntryCreation.Moved(3, 4, 1, 2, 1, List.of()), moved,
                    "the move should carry every member of the entry"));
            checks.add(() -> assertArrayEquals(SourceManifestCodec.write(manifest),
                    Files.readAllBytes(plan.pathBase().resolve("sources/sources.json")),
                    "the manifest should be copied into the plan"));
            for (var content : contents.entrySet()) {
                checks.add(() -> assertArrayEquals(content.getValue(),
                        Files.readAllBytes(plan.pathBase().resolve("sources").resolve(content.getKey())),
                        "a stored file should be copied into the plan"));
            }
            checks.add(() -> assertTrue(Files.readString(plan.pathBase().resolve("request.md"))
                            .startsWith("# Request\n\n" + new String(contents.get(DESCRIPTION_FILE), UTF_8)),
                    "the composed request should open with the description"));
            checks.add(() -> assertFalse(Files.exists(worktree.resolve(".marshall"), LinkOption.NOFOLLOW_LINKS),
                    "a plan should write nothing into the epic worktree"));
            assertAll("a plan target", checks);
        }
    }

    @Nested
    @DisplayName("refusals of the entry's source directory")
    class EntryRefusals {

        @Test
        @DisplayName("a file of the source directory the manifest does not name refuses the move, as for a plan")
        void refusesAFileWithoutManifestEntry() throws Exception {
            prepareEntry();
            var unnamed = CoreGenerators.lowerCaseWords(3, 12).next() + ".md";
            Files.writeString(store.sourcesDirectory(entryId).resolve(unnamed),
                    Generators.letterStrings(10, 40).next(), UTF_8);

            var refusal = assertThrows(StoreRefusal.class, PendingEntryCreationEpicTest.this::moveIntoEpic,
                    "a file no manifest entry names should refuse the move");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains(unnamed), "the refusal should name the file"),
                    () -> assertFalse(Files.exists(ledgerSources, LinkOption.NOFOLLOW_LINKS),
                            "nothing should be written into the ledger"),
                    () -> assertFalse(Files.exists(epic.pathBase().resolve("chat")),
                            "nothing should be written into the epic's scope"),
                    () -> assertTrue(store.read(entryId).isPresent(), "the refused entry should stay in place"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a symbolic link in the source directory refuses the move, as for a plan")
        void refusesASymbolicLink() throws Exception {
            prepareEntry();
            var outside = Files.write(temp.resolve("outside.md"), contents.get(ISSUE_FILE));
            var linked = store.sourcesDirectory(entryId).resolve(ISSUE_FILE);
            Files.delete(linked);
            Files.createSymbolicLink(linked, outside);

            var refusal = assertThrows(StoreRefusal.class, PendingEntryCreationEpicTest.this::moveIntoEpic,
                    "a linked source should refuse the move");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains("symbolic link"),
                            "the refusal should name the link"),
                    () -> assertFalse(Files.exists(ledgerSources, LinkOption.NOFOLLOW_LINKS),
                            "nothing should be written into the ledger"),
                    () -> assertTrue(store.read(entryId).isPresent(), "the refused entry should stay in place"));
        }

        @Test
        @DisplayName("a stored file that differs from its manifest entry leaves a ledger without a manifest")
        void aDifferingFileLeavesNoManifest() throws Exception {
            prepareEntry();
            Files.writeString(store.sourcesDirectory(entryId).resolve(ISSUE_FILE),
                    Generators.letterStrings(50, 60).next(), UTF_8);

            assertThrows(StoreRefusal.class, PendingEntryCreationEpicTest.this::moveIntoEpic,
                    "a differing source file should refuse the move");

            assertAll(
                    () -> assertFalse(Files.exists(ledgerSources.resolve("sources.json")),
                            "the manifest is written last, so it is absent"),
                    () -> assertFalse(Files.exists(ledgerSources.resolve(ISSUE_FILE)),
                            "the differing file should not reach the ledger"),
                    () -> assertEquals(Optional.empty(), new EpicSources(ledgerDirectory).read(),
                            "a ledger without a manifest reads as no sources"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a link inside the transcript refuses the move before a file is written into the ledger")
        void aRefusedTranscriptLeavesTheLedgerEmpty() throws Exception {
            prepareEntry();
            var linkName = CoreGenerators.lowerCaseWords(3, 12).next() + ".md";
            var outside = Files.writeString(temp.resolve(CoreGenerators.lowerCaseWords(3, 12).next()), chat, UTF_8);
            Files.createSymbolicLink(store.chatDirectory(entryId).resolve(linkName), outside);

            var refusal = assertThrows(StoreRefusal.class, PendingEntryCreationEpicTest.this::moveIntoEpic,
                    "a link inside the transcript should refuse the move");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains(linkName),
                            "the refusal should name the linked transcript file"),
                    () -> assertFalse(Files.exists(ledgerSources, LinkOption.NOFOLLOW_LINKS),
                            "nothing should be written into the ledger"),
                    () -> assertFalse(Files.exists(epic.pathBase().resolve("chat")),
                            "nothing should be written into the epic's scope"),
                    () -> assertTrue(store.read(entryId).isPresent(), "the refused entry should stay in place"));
        }

        @Test
        @DisplayName("a creation built without the ledger resolver refuses the epic and writes no ledger")
        void refusesWithoutTheResolver() throws Exception {
            prepareEntry();
            var plansOnly = new PendingEntryCreation(workspace);

            var refusal = assertThrows(IllegalArgumentException.class, () -> move(plansOnly, epic, true),
                    "a creation of plans alone should refuse an epic");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains("built without the resolver"),
                            "the reason should name the missing ledger resolver"),
                    () -> assertTrue(refusal.getMessage().contains(entryId.toString()),
                            "the reason should name the entry"),
                    () -> assertFalse(Files.exists(worktree.resolve(".marshall"), LinkOption.NOFOLLOW_LINKS),
                            "nothing should be written into the epic worktree"),
                    () -> assertFalse(Files.exists(epic.pathBase().resolve("chat")),
                            "nothing should be written into the epic's scope"));
        }
    }

    @Nested
    @DisplayName("a ledger that is populated already")
    class PopulatedLedger {

        @Test
        @DisplayName("a creation cut after the ledger copy is completed by its repetition, which rewrites no file")
        void aRepeatedCopyOverAnIdenticalLedgerChangesNothing() throws Exception {
            var manifest = prepareEntry();
            move(creation, epic, false);
            var before = filesBelow(ledgerSources);
            var keysBefore = fileKeys();
            var scopeBefore = Files.exists(epic.pathBase().resolve("chat/session.md"));

            var moved = moveIntoEpic();

            var after = filesBelow(ledgerSources);
            assertAll(
                    () -> assertFalse(scopeBefore, "the cut creation should not have written the scope"),
                    () -> assertEquals(expectedLedgerFiles(), before.keySet(),
                            "the cut creation should have left the whole copy"),
                    () -> assertEquals(before.keySet(), after.keySet(), "the repetition should add no file"),
                    () -> assertTrue(before.entrySet().stream()
                                    .allMatch(file -> Arrays.equals(file.getValue(), after.get(file.getKey()))),
                            "the repetition should keep every file's bytes"),
                    () -> assertEquals(keysBefore, fileKeys(), "the repetition should rewrite no file"),
                    () -> assertEquals(4, moved.sourceFiles(), "the repetition should count the ledger's files"),
                    () -> assertEquals(Optional.of(manifest), new EpicSources(ledgerDirectory).read(),
                            "the completed ledger should read as the manifest"),
                    () -> assertEquals(chat, Files.readString(epic.pathBase().resolve("chat/session.md")),
                            "the repetition should write the epic's scope"));
        }

        @Test
        @DisplayName("a ledger cut before its manifest is completed by the repetition")
        void aPartialLedgerIsCompleted() throws Exception {
            var manifest = prepareEntry();
            Files.createDirectories(ledgerSources);
            Files.write(ledgerSources.resolve(DESCRIPTION_FILE), contents.get(DESCRIPTION_FILE));

            moveIntoEpic();

            assertAll(
                    () -> assertEquals(expectedLedgerFiles(), filesBelow(ledgerSources).keySet(),
                            "the repetition should complete the copy"),
                    () -> assertEquals(Optional.of(manifest), new EpicSources(ledgerDirectory).read(),
                            "the completed ledger should read as the manifest"));
        }

        @Test
        @DisplayName("a ledger that holds a file of the manifest with another content refuses the move")
        void refusesAFileOfAnotherContent() throws Exception {
            prepareEntry();
            var other = Generators.letterStrings(50, 60).next().getBytes(UTF_8);
            Files.createDirectories(ledgerSources);
            Files.write(ledgerSources.resolve(ISSUE_FILE), other);

            var refusal = assertThrows(StoreRefusal.class, PendingEntryCreationEpicTest.this::moveIntoEpic,
                    "a ledger file of another content should refuse");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains(ISSUE_FILE),
                            "the refusal should name the differing file"),
                    () -> assertArrayEquals(other, Files.readAllBytes(ledgerSources.resolve(ISSUE_FILE)),
                            "the ledger's file should not be overwritten"),
                    () -> assertFalse(Files.exists(ledgerSources.resolve("sources.json")),
                            "no manifest should be written into the ledger"),
                    () -> assertFalse(Files.exists(epic.pathBase().resolve("chat")),
                            "nothing should be written into the epic's scope"),
                    () -> assertTrue(store.read(entryId).isPresent(), "the refused entry should stay in place"));
        }

        @Test
        @DisplayName("a ledger that holds a manifest of another content refuses the move")
        void refusesAManifestOfAnotherContent() throws Exception {
            prepareEntry();
            var other = SourceManifestCodec.write(SourceManifest.empty());
            Files.createDirectories(ledgerSources);
            Files.write(ledgerSources.resolve("sources.json"), other);

            assertThrows(StoreRefusal.class, PendingEntryCreationEpicTest.this::moveIntoEpic,
                    "a ledger manifest of another content should refuse");

            assertArrayEquals(other, Files.readAllBytes(ledgerSources.resolve("sources.json")),
                    "the ledger's manifest should not be overwritten");
        }

        @Test
        @DisplayName("a ledger sources/ that holds a file the manifest does not name refuses the move")
        void refusesAFileTheManifestDoesNotName() throws Exception {
            prepareEntry();
            var unnamed = CoreGenerators.lowerCaseWords(3, 12).next() + ".md";
            Files.createDirectories(ledgerSources);
            Files.writeString(ledgerSources.resolve(unnamed), Generators.letterStrings(10, 40).next(), UTF_8);

            var refusal = assertThrows(StoreRefusal.class, PendingEntryCreationEpicTest.this::moveIntoEpic,
                    "an unnamed file of the ledger should refuse the move");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains(unnamed), "the refusal should name the file"),
                    () -> assertEquals(Set.of(unnamed), filesBelow(ledgerSources).keySet(),
                            "nothing should be written into the ledger"),
                    () -> assertFalse(Files.exists(epic.pathBase().resolve("chat")),
                            "nothing should be written into the epic's scope"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a ledger sources/ that is a symbolic link refuses the move and nothing is written through it")
        void refusesALinkedSourceDirectory() throws Exception {
            prepareEntry();
            var elsewhere = Files.createDirectory(temp.resolve("elsewhere"));
            Files.createDirectories(ledgerDirectory);
            Files.createSymbolicLink(ledgerSources, elsewhere);

            var refusal = assertThrows(StoreRefusal.class, PendingEntryCreationEpicTest.this::moveIntoEpic,
                    "a linked ledger source directory should refuse");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains("symbolic link"),
                            "the refusal should name the link"),
                    () -> assertEquals(List.of(), listed(elsewhere), "nothing should be written through the link"),
                    () -> assertFalse(Files.exists(epic.pathBase().resolve("chat")),
                            "nothing should be written into the epic's scope"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a link inside the ledger's sources/ refuses the move, whether or not the manifest names it")
        void refusesALinkInsideTheLedger() throws Exception {
            prepareEntry();
            var outside = Files.write(temp.resolve("outside-ledger.md"), contents.get(ISSUE_FILE));
            Files.createDirectories(ledgerSources);
            Files.createSymbolicLink(ledgerSources.resolve(ISSUE_FILE), outside);

            assertThrows(StoreRefusal.class, PendingEntryCreationEpicTest.this::moveIntoEpic,
                    "a link inside the ledger's sources should refuse");

            assertFalse(Files.exists(ledgerSources.resolve("sources.json")),
                    "no manifest should be written into the ledger");
        }

        private Map<String, Object> fileKeys() throws IOException {
            var keys = new TreeMap<String, Object>();
            for (var name : filesBelow(ledgerSources).keySet()) {
                var attributes = Files.readAttributes(ledgerSources.resolve(name), BasicFileAttributes.class,
                        LinkOption.NOFOLLOW_LINKS);
                keys.put(name, String.valueOf(attributes.fileKey()) + "@" + attributes.lastModifiedTime());
            }
            return keys;
        }
    }

    private static List<Path> listed(Path directory) throws IOException {
        try (var files = Files.list(directory)) {
            return files.sorted().collect(Collectors.toList());
        }
    }
}
