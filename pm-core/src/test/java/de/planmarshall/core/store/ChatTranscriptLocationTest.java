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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.ChatRecord.Scope;
import de.planmarshall.core.store.ChatRecord.ScopeType;
import de.planmarshall.core.store.ChatRecord.Subject;
import de.planmarshall.core.store.ChatRecord.SubjectKind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The transcript location resolver: every chat subject maps to the one directory the chat record store keeps its
 * record in, through the one mapping and no second one; no location lies in a ledger or in a source directory, and a
 * decision of the machine scope has none (PM-WF-24).
 */
@EnableGeneratorController
@DisplayName("Chat transcript location")
class ChatTranscriptLocationTest {

    private static final String PLAN_ID = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();

    private static final String EPIC_ID = "epic-" + CoreGenerators.lowerCaseWords(2, 8).next();

    private static final String ENTRY_ID = "ent-" + "%08x".formatted(Generators.integers(0, Integer.MAX_VALUE).next());

    private static final String PROJECT_ID = "project-" + Generators.integers(1_000, 999_999).next();

    private static final String DECISION_ID = "D-%04d".formatted(Generators.integers(1, 9999).next());

    @TempDir
    Path root;

    @ParameterizedTest(name = "{0}")
    @MethodSource("locationRows")
    @DisplayName("each subject maps to the chat directory of the chat record store")
    void eachSubjectMapsToTheChatRecordDirectory(String description, Subject subject, Scope scope,
            String expected) {
        var chatId = CoreGenerators.chatIds().next();
        var location = ChatTranscriptLocation.of(subject, scope);
        var chatRecordDirectory = new ChatRecordStore(root).chatDirectory(subject, scope);
        var expectedFile = root.resolve(expected).resolve("turns-" + chatId.value() + ".jsonl").normalize();

        assertAll(
                () -> assertEquals(expected, location.relativeDirectory(),
                        "the relative directory should be the stated location"),
                () -> assertEquals(ChatRecordStore.relativeDirectory(subject, scope), location.relativeDirectory(),
                        "the resolver should reuse the chat record store mapping"),
                () -> assertEquals(chatRecordDirectory, location.directory(root),
                        "the transcript directory should be the chat record directory"),
                () -> assertEquals(expectedFile, location.transcriptPath(root, chatId),
                        "the transcript file should live in the chat directory"));
    }

    @Test
    @DisplayName("a subject and scope combination outside the mapping is refused")
    void invalidCombinationIsRefused() {
        var plan = new Subject(SubjectKind.PLAN, "plan-a");
        var workspace = new Scope(ScopeType.WORKSPACE, null);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> ChatTranscriptLocation.of(plan, workspace),
                        "an invalid subject and scope pair should be refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> ChatTranscriptLocation.of(null, workspace),
                        "a null subject should be refused"),
                () -> assertThrows(NullPointerException.class, () -> ChatTranscriptLocation.of(plan, null),
                        "a null scope should be refused"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("locationRows")
    @DisplayName("a store root inside the ledger tree .marshall is refused for every subject")
    void locationInTheLedgerTreeIsRefused(String description, Subject subject, Scope scope, String expected) {
        // The directory name is the contract: the git-tracked tree of a checkout that holds the ledgers.
        var ledgerTree = root.resolve(".marshall");
        var location = ChatTranscriptLocation.of(subject, scope);
        var chatId = CoreGenerators.chatIds().next();

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> location.directory(ledgerTree),
                        "a directory in the ledger tree should be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> location.transcriptPath(ledgerTree, chatId),
                        "a transcript in the ledger tree should be refused"));
    }

    @Test
    @DisplayName("an epic's location at or below the epic's ledger directory is refused, beside it is resolved")
    void locationBelowAnEpicLedgerIsRefused() {
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var location = ChatTranscriptLocation.of(new Subject(SubjectKind.EPIC, epicId),
                new Scope(ScopeType.EPIC, epicId));
        var checkout = root.resolve(CoreGenerators.lowerCaseWords(4, 8).next());
        var ledger = checkout.resolve("ledgers").resolve(epicId);
        var storeAsLedger = root.resolve("epics").resolve(epicId);
        var chatAsLedger = storeAsLedger.resolve("chat");

        assertAll(
                () -> assertEquals(root.resolve("epics/" + epicId + "/chat"), location.directoryOutside(root, ledger),
                        "a location beside the ledger should resolve"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> location.directoryOutside(root, storeAsLedger),
                        "a location below the ledger should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> location.directoryOutside(root, chatAsLedger),
                        "the ledger directory itself should be refused"));
    }

    @EnabledOnOs({OS.LINUX, OS.MAC})
    @Test
    @DisplayName("a link below the store root that leads into a ledger is refused, one that leads elsewhere is not")
    void linkBelowTheRootIsFollowed() throws Exception {
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var subject = new Subject(SubjectKind.EPIC, epicId);
        var scope = new Scope(ScopeType.EPIC, epicId);
        var location = ChatTranscriptLocation.of(subject, scope);
        // The directory names are the contract: the git-tracked tree of a checkout that holds the ledgers.
        var tracked = Files.createDirectories(root.resolve("checkout").resolve(".marshall").resolve("epics"));
        var ledgers = Files.createDirectories(root.resolve("ledgers"));
        var trackedRoot = Files.createDirectories(root.resolve("tracked"));
        var linkedRoot = Files.createDirectories(root.resolve("linked"));
        Files.createSymbolicLink(trackedRoot.resolve("epics"), tracked);
        Files.createSymbolicLink(linkedRoot.resolve("epics"), ledgers);
        var records = new ChatRecordStore(trackedRoot);
        var linkedLedger = ledgers.resolve(epicId);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> location.directory(trackedRoot),
                        "a link into the ledger tree should be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> records.chatDirectory(subject, scope),
                        "a record behind such a link should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> location.directoryOutside(linkedRoot, linkedLedger),
                        "a link into the given ledger should be refused"),
                () -> assertEquals(linkedRoot.resolve("epics/" + epicId + "/chat"),
                        location.directoryOutside(linkedRoot, tracked.resolve(epicId)),
                        "a link beside the given ledger should resolve"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("locationRows")
    @DisplayName("no location is reachable by a source file of an entry, a plan or an epic")
    void noLocationIsReadableAsASource(String description, Subject subject, Scope scope, String expected) {
        var workspace = JournalScope.workspace(root, PROJECT_ID);
        var store = workspace.pathBase();
        var transcript = ChatTranscriptLocation.of(subject, scope)
                .transcriptPath(store, CoreGenerators.chatIds().next());
        // The digest is a fixture in the manifest's form: 64 hexadecimal digits.
        var digest = "0".repeat(64);
        // An entry's sources are its store's; a plan's are written below the plan under the same name; an epic's
        // are its ledger's, placed here where the epic's own store directory lies, the nearest a ledger could be.
        var sourceDirectories = Stream.of(
                new PendingEntryStore(workspace).sourcesDirectory(new EntryId(ENTRY_ID)),
                JournalScope.plan(root, PROJECT_ID, PLAN_ID).pathBase().resolve(PendingEntryStore.SOURCES),
                new EpicSources(JournalScope.epic(root, PROJECT_ID, EPIC_ID).pathBase()).directory());

        assertAll(sourceDirectories.<Executable>map(sources -> () -> {
            var fromSources = sources.relativize(transcript).toString().replace('\\', '/');
            assertFalse(transcript.startsWith(sources), "the transcript should lie outside the sources");
            assertThrows(IllegalArgumentException.class,
                    () -> new SourceManifest.SourceFile(fromSources, 1, digest),
                    "a source file naming the transcript should be refused");
        }));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("decisionRows")
    @DisplayName("a decision's transcript lies with the decision, in the scope that asked it")
    void decisionLiesInItsScope(String description, JournalScopeType type, String scopeId, EntryId entryId,
            String expected) {
        var location = ChatTranscriptLocation.ofDecision(DECISION_ID, type, scopeId, entryId);

        assertAll(
                () -> assertEquals(expected, location.relativeDirectory(), "the decision should lie in its scope"),
                () -> assertEquals(new Subject(SubjectKind.DECISION, DECISION_ID), location.subject(),
                        "the subject should be the decision"));
    }

    @ParameterizedTest
    @EnumSource(value = JournalScopeType.class, names = {"MACHINE", "LESSONS"})
    @DisplayName("a decision of the machine scope or the lesson store has no location: it offers no chat")
    void machineScopeDecisionHasNoLocation(JournalScopeType type) {
        var refusal = assertThrows(IllegalArgumentException.class,
                () -> ChatTranscriptLocation.ofDecision(DECISION_ID, type, null, null),
                "a machine-scope decision should have no location");

        assertTrue(refusal.getMessage().contains("takes no operator decision"),
                "the refusal should state its reason");
    }

    @Test
    @DisplayName("a pending entry named with a plan's decision is refused")
    void entryOutsideTheWorkspaceIsRefused() {
        var entry = new EntryId(ENTRY_ID);

        assertThrows(IllegalArgumentException.class,
                () -> ChatTranscriptLocation.ofDecision(DECISION_ID, JournalScopeType.PLAN, PLAN_ID, entry),
                "an entry outside the workspace scope should be refused");
    }

    static Stream<Arguments> decisionRows() {
        return Stream.of(
                Arguments.of("a plan's decision", JournalScopeType.PLAN, PLAN_ID, null, "plans/" + PLAN_ID + "/chat"),
                Arguments.of("an epic's decision", JournalScopeType.EPIC, EPIC_ID, null, "epics/" + EPIC_ID + "/chat"),
                Arguments.of("a setup decision", JournalScopeType.WORKSPACE, null, null, "workspace/chat"),
                Arguments.of("a start's decision", JournalScopeType.WORKSPACE, null, new EntryId(ENTRY_ID),
                        "pending/" + ENTRY_ID + "/chat"));
    }

    static Stream<Arguments> locationRows() {
        var planId = PLAN_ID;
        var epicId = EPIC_ID;
        var entryId = ENTRY_ID;
        var decisionId = DECISION_ID;
        var itemId = CoreGenerators.epicRegisterItems().next().itemId();
        return Stream.of(
                Arguments.of("plan", new Subject(SubjectKind.PLAN, planId), new Scope(ScopeType.PLAN, planId),
                        "plans/" + planId + "/chat"),
                Arguments.of("epic", new Subject(SubjectKind.EPIC, epicId), new Scope(ScopeType.EPIC, epicId),
                        "epics/" + epicId + "/chat"),
                Arguments.of("decomposition draft", new Subject(SubjectKind.DECOMPOSITION_DRAFT, epicId),
                        new Scope(ScopeType.EPIC, epicId), "epics/" + epicId + "/chat"),
                Arguments.of("register", new Subject(SubjectKind.REGISTER, epicId + ".findings"),
                        new Scope(ScopeType.EPIC, epicId), "epics/" + epicId + "/chat"),
                Arguments.of("register item", new Subject(SubjectKind.REGISTER_ITEM, itemId),
                        new Scope(ScopeType.EPIC, epicId), "epics/" + epicId + "/chat"),
                Arguments.of("decision in a plan", new Subject(SubjectKind.DECISION, decisionId),
                        new Scope(ScopeType.PLAN, planId), "plans/" + planId + "/chat"),
                Arguments.of("workspace decision", new Subject(SubjectKind.DECISION, decisionId),
                        new Scope(ScopeType.WORKSPACE, null), "workspace/chat"),
                Arguments.of("decision in an entry", new Subject(SubjectKind.DECISION, decisionId),
                        new Scope(ScopeType.ENTRY, entryId), "pending/" + entryId + "/chat"),
                Arguments.of("plan entry", new Subject(SubjectKind.START_PLAN, entryId),
                        new Scope(ScopeType.WORKSPACE, null), "pending/" + entryId + "/chat"),
                Arguments.of("ended plan", new Subject(SubjectKind.ENDED_PLAN, planId),
                        new Scope(ScopeType.WORKSPACE, null), "archive/" + planId + "/chat"),
                Arguments.of("ended epic", new Subject(SubjectKind.ENDED_EPIC, epicId),
                        new Scope(ScopeType.WORKSPACE, null), "epics/" + epicId + "/chat"));
    }
}
