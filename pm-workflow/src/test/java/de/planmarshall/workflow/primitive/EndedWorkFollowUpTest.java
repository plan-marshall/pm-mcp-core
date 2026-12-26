/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.ChatOrigin;
import de.planmarshall.core.store.ChatRecordStore;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.chat.ChatSubject;
import de.planmarshall.workflow.chat.EndedWorkChat;
import de.planmarshall.workflow.primitive.ChatApplyPrimitive.ApplyResult;
import de.planmarshall.workflow.primitive.StartGate.Act;
import de.planmarshall.workflow.primitive.StartGate.ConfigFacts;
import de.planmarshall.workflow.primitive.StartGate.LifecycleState;
import de.planmarshall.workflow.primitive.StartGate.Integration;
import de.planmarshall.workflow.primitive.StartGate.ProjectFacts;
import de.planmarshall.workflow.setup.MachineOnboarding;
import de.planmarshall.workflow.task.TestLocks;

/**
 * The follow-up from a chat about ended work (PM-WF-24): an accepted description opens the start of a new plan with
 * the description stored, the entry names the ended work, {@code start.open} answers {@code follow_up}, and the
 * archive is byte-identical before and after.
 */
@EnableGeneratorController
@DisplayName("The follow-up from a chat about ended work")
class EndedWorkFollowUpTest {

    // The role name is the contract: the planning role of a chat about ended work.
    private static final String REPLAN = "replan";

    @TempDir
    Path base;

    private Instant now;
    private JournalScope workspace;
    private PendingEntryStore entries;
    private EndedWorkFollowUp followUp;
    private ChatOrigin origin;
    private String planId;
    private String epicId;

    @BeforeEach
    void createAnArchive() throws IOException {
        now = Instant.ofEpochSecond(Generators.longs(1_900_000_000L, 2_000_000_000L).next());
        workspace = JournalScope.workspace(base, "project-" + Generators.integers(1_000, 999_999).next());
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        entries = new PendingEntryStore(workspace);
        followUp = new EndedWorkFollowUp(workspace, new TestLocks(), createNiceMock(AuditSink.class),
                Clock.fixed(now, ZoneOffset.UTC));
        origin = CoreGenerators.chatOrigins().next();
        planId = "plan-" + CoreGenerators.lowerCaseWords(4, 12).next();
        epicId = CoreGenerators.epicHeaders().next().epicId();
        // The paths are the ones of the filesystem layout: an archived plan and an ended epic's ledger copy.
        write(workspace.pathBase().resolve("archive").resolve(planId).resolve("mcp/status.json"));
        write(workspace.pathBase().resolve("archive").resolve(planId).resolve("mcp/journal.jsonl"));
        write(workspace.pathBase().resolve("epics").resolve(epicId).resolve("mcp/status.json"));
    }

    private static void write(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, Generators.letterStrings(20, 200).next(), StandardCharsets.UTF_8);
    }

    /** Every file below a directory with its content, the chat directories left out: they are no archived record. */
    private Map<String, String> archivedRecord(String directory) throws IOException {
        var root = workspace.pathBase().resolve(directory);
        var files = new TreeMap<String, String>();
        try (var walk = Files.walk(root)) {
            for (var file : walk.filter(Files::isRegularFile)
                    .filter(file -> !root.relativize(file).toString().contains("/chat/")).toList()) {
                files.put(root.relativize(file).toString(), Files.readString(file, StandardCharsets.UTF_8));
            }
        }
        return files;
    }

    private long pendingEntries() throws IOException {
        try (var entryDirectories = Files.list(workspace.resolve(PendingEntryStore.DIRECTORY))) {
            return entryDirectories.count();
        }
    }

    static Stream<Arguments> endedWork() {
        return Stream.of(Arguments.of("an ended plan", false, false), Arguments.of("an ended epic", true, false),
                Arguments.of("an ended epic and one plan of it", true, true));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("endedWork")
    @DisplayName("opens a start whose entry carries the description and names the ended work; the archive is unchanged")
    void opensAStartThatNamesTheEndedWork(String description, boolean epic, boolean withPlan) throws Exception {
        ChatSubject subject = epic ? new ChatSubject.EndedEpic(epicId) : new ChatSubject.EndedPlan(planId);
        @Nullable String planOfEpic = withPlan ? "plan-" + CoreGenerators.lowerCaseWords(4, 12).next() : null;
        var text = EndedWorkChat.proposal(subject, planOfEpic, Generators.letterStrings(20, 200).next());
        var chats = new ChatRecordStore(workspace.pathBase());
        var open = chats.open(subject.recordSubject(), subject.recordScope(), REPLAN);
        var transcripts = new ChatTranscriptStore(workspace.pathBase());
        transcripts.recordMessage(open.chatId(), open.subject(), open.scope(),
                Generators.letterStrings(5, 40).next(), null);
        var archiveBefore = archivedRecord("archive");
        var epicsBefore = archivedRecord("epics");

        var result = followUp.apply(subject, CoreGenerators.lowerCaseWords(2, 8).next(), text, origin);

        var entryId = new EntryId(result.entryId());
        var entry = entries.read(entryId).orElseThrow();
        var sources = entries.readSources(entryId).orElseThrow().sources();
        var stored = Files.readString(entries.sourcesDirectory(entryId).resolve("description-1.md"),
                StandardCharsets.UTF_8);
        assertAll(
                () -> assertEquals(ApplyResult.Status.APPLIED, result.status(), "the follow-up should be applied"),
                () -> assertEquals(archiveBefore, archivedRecord("archive"), "the archive should be byte-identical"),
                () -> assertEquals(epicsBefore, archivedRecord("epics"), "the ended epic should be unchanged"),
                () -> assertEquals(PendingEntryRecord.Kind.PLAN, entry.kind(), "the follow-up should start a plan"),
                // The state id and the file name are contracts of the start process.
                () -> assertEquals("start.sources", entry.bootstrap().state(), "the entry should rest at the sources"),
                () -> assertEquals(1, sources.size(), "the entry should hold its one description"),
                () -> assertEquals(SourceManifest.Kind.DESCRIPTION, sources.getFirst().kind(),
                        "the stored source should be a description"),
                () -> assertEquals(origin, sources.getFirst().chatOrigin(), "the source should record the chat"),
                () -> assertEquals(text, stored, "the entry should carry the accepted description"),
                () -> assertTrue(stored.contains(epic ? epicId : planId), "the entry should name the ended work"),
                () -> assertTrue(planOfEpic == null || stored.contains(planOfEpic),
                        "the entry should name the plan of the epic"),
                () -> assertTrue(chats.current(subject.recordSubject(), subject.recordScope()).orElseThrow().isOpen(),
                        "the chat should go on after the follow-up"),
                // The directories are the ones of the filesystem layout: the record in mcp/, the chat beside it.
                () -> assertEquals(workspace.pathBase().resolve(epic ? "epics" : "archive")
                                .resolve(epic ? epicId : planId).resolve("chat"),
                        transcripts.transcriptPath(open.chatId(), open.subject(), open.scope()).getParent(),
                        "the transcript should lie beside the archive entry"),
                () -> assertFalse(transcripts.transcriptPath(open.chatId(), open.subject(), open.scope())
                                .startsWith(workspace.pathBase().resolve(epic ? "epics" : "archive")
                                        .resolve(epic ? epicId : planId).resolve("mcp")),
                        "the transcript should lie outside the archived record"));
    }

    @Test
    @DisplayName("start.open answers follow_up for the entry and leads to start.sources; a closed gate still refuses")
    void startOpenAnswersFollowUp() {
        var subject = new ChatSubject.EndedPlan(planId);
        var text = EndedWorkChat.proposal(subject, null, Generators.letterStrings(20, 200).next());
        var entryId = new EntryId(followUp.apply(subject, CoreGenerators.lowerCaseWords(2, 8).next(), text, origin)
                .entryId());
        // The onboarding and project facts are fixture values of a machine and a project that are ready.
        var onboarded = MachineOnboarding.builder().firstRunCompleted(true).state("onboard.completed")
                .pendingSteps(List.of()).completedSteps(Set.of("language", "harnesses")).build();
        var notOnboarded = MachineOnboarding.builder().firstRunCompleted(false).state("onboard.harnesses")
                .pendingSteps(List.of("harnesses")).completedSteps(Set.of("language")).build();
        var project = ProjectFacts.builder().enrolled(true).setupComplete(true)
                .integrations(List.of(new Integration("git", true))).build();

        var decision = StartGate.openFollowUp(entryId, onboarded, project, ConfigFacts.clean(),
                LifecycleState.ADMITTED);
        var refused = StartGate.openFollowUp(entryId, notOnboarded, project, ConfigFacts.clean(),
                LifecycleState.ADMITTED);

        var opened = assertInstanceOf(StartGate.FollowUp.class, decision, "the gate should answer the follow-up");
        assertAll(
                () -> assertEquals(entryId, opened.entryId(), "the outcome should name the entry"),
                // The outcome and the state id are the contract of the state catalogue's start.open.
                () -> assertEquals("follow_up", StartGate.FollowUp.OUTCOME, "the outcome should be follow_up"),
                () -> assertEquals("start.sources", StartGate.FollowUp.NEXT_STATE, "it should lead to the sources"),
                () -> assertEquals(StartGate.FollowUp.NEXT_STATE, entries.read(entryId).orElseThrow().bootstrap()
                        .state(), "the entry should rest where the outcome leads"),
                () -> assertInstanceOf(StartGate.Ready.class, StartGate.open(Act.START_PLAN, onboarded, project,
                        ConfigFacts.clean(), LifecycleState.ADMITTED), "an ordinary start should still answer ready"),
                () -> assertEquals(StartGate.MACHINE_NOT_ONBOARDED,
                        assertInstanceOf(StartGate.Refused.class, refused, "a closed gate should refuse").reason(),
                        "the refusal should be the gate's"));
    }

    @Test
    @DisplayName("the primitive answers applied with the fact entry_id, through the paths of this repository")
    void appliedNamesTheEntry() {
        var subject = new ChatSubject.EndedEpic(epicId);
        var text = EndedWorkChat.proposal(subject, null, Generators.letterStrings(20, 200).next());
        var primitive = new ChatApplyPrimitive(ChatApplyPaths.of(followUp,
                new EpicChatApplyPath(createNiceMock(EpicChatApplyPath.Epics.class)),
                createNiceMock(ChatApplyPrimitive.ApplyPort.class)));

        var executed = primitive.execute(null, ChatApplyPrimitive.Params.builder().subject(subject)
                .proposalId(CoreGenerators.lowerCaseWords(2, 8).next()).change(text).origin(origin).build());

        var entryId = executed.updatedFacts().get(ChatApplyPrimitive.ENTRY_ID_FACT);
        assertAll(
                () -> assertEquals(ChatApplyPrimitive.Outcome.APPLIED, executed.outcome(), "the result is applied"),
                () -> assertTrue(entries.read(new EntryId(String.valueOf(entryId))).isPresent(),
                        "the fact should name the entry that was created"));
    }

    @Test
    @DisplayName("an accepted change of a live plan's chat goes to the plan's path and to no other")
    void planChangeGoesToThePlansPath() {
        var subject = new ChatSubject.Plan(planId);
        var proposalId = CoreGenerators.lowerCaseWords(2, 8).next();
        var change = Generators.letterStrings(20, 200).next();
        ChatApplyPrimitive.ApplyPort plans = createStrictMock(ChatApplyPrimitive.ApplyPort.class);
        // The result is only passed on, so any refusal text serves.
        var answered = ApplyResult.refused(Generators.letterStrings(5, 20).next());
        expect(plans.apply(subject, proposalId, change, origin)).andReturn(answered).once();
        replay(plans);

        var result = ChatApplyPaths.of(followUp,
                new EpicChatApplyPath(createNiceMock(EpicChatApplyPath.Epics.class)), plans)
                .apply(subject, proposalId, change, origin);

        verify(plans);
        assertEquals(answered, result, "the plan's path should answer the change");
    }

    /** A decision a task raised; its id has the format of the decision log. */
    private static ChatSubject.Decision decision(ChatSubject about) {
        return new ChatSubject.Decision("D-0001", about, ChatSubject.Raiser.TASK,
                CoreGenerators.lowerCaseWords(4, 12).next());
    }

    @Test
    @DisplayName("a revision accepted in a decision's chat goes to the plan's path, of no other decision")
    void decisionOfAPlanGoesToThePlansPath() {
        var ofPlan = decision(new ChatSubject.Plan(planId));
        var ofEpic = decision(new ChatSubject.Epic(epicId));
        var proposalId = CoreGenerators.lowerCaseWords(2, 8).next();
        var change = Generators.letterStrings(20, 200).next();
        ChatApplyPrimitive.ApplyPort plans = createStrictMock(ChatApplyPrimitive.ApplyPort.class);
        expect(plans.apply(ofPlan, proposalId, change, origin)).andReturn(ApplyResult.queued()).once();
        replay(plans);
        var paths = ChatApplyPaths.of(followUp,
                new EpicChatApplyPath(createNiceMock(EpicChatApplyPath.Epics.class)), plans);

        var revision = paths.apply(ofPlan, proposalId, change, origin);
        var other = paths.apply(ofEpic, proposalId, change, origin);

        verify(plans);
        assertAll(
                () -> assertEquals(ApplyResult.queued(), revision, "the plan's path should take the revision"),
                // The finding is the contract of the apply paths.
                () -> assertEquals(ApplyResult.refused("no_apply_path"), other,
                        "a decision of an epic should have no path"));
    }

    @Test
    @DisplayName("a repeated apply of one accepted proposal answers the start it opened; another text opens its own")
    void repeatedApplyOpensOneStart() throws Exception {
        var subject = new ChatSubject.EndedPlan(planId);
        var proposalId = CoreGenerators.lowerCaseWords(2, 8).next();
        var text = EndedWorkChat.proposal(subject, null, Generators.letterStrings(20, 200).next());
        var first = followUp.apply(subject, proposalId, text, origin);

        var repeated = followUp.apply(subject, proposalId, text, origin);
        var afterRepeat = pendingEntries();
        var otherText = followUp.apply(subject, proposalId,
                EndedWorkChat.proposal(subject, null, Generators.letterStrings(201, 300).next()), origin);

        assertAll(
                () -> assertEquals(first, repeated, "the repeat should answer the first start"),
                () -> assertEquals(1, afterRepeat, "the repeat should open no second start"),
                () -> assertNotEquals(first.entryId(), otherText.entryId(), "another text should open its own start"));
    }

    /** Creates the start of a follow-up and stops after its record and manifest are applied, its description not. */
    private EntryId stoppedStart(String text) {
        var stopped = new IllegalStateException(Generators.letterStrings(5, 20).next());
        try (var lock = new TestLocks().openTransaction()) {
            lock.acquire(workspace.lockKey());
            var transaction = ScopeTransaction.open(lock, workspace, createNiceMock(AuditSink.class),
                    Clock.fixed(now, ZoneOffset.UTC), (step, target) -> {
                        if (step == ScopeTransaction.Step.APPLY && target == 1) {
                            throw stopped;
                        }
                    });
            var entryId = entries.allocate(transaction);
            var entry = PendingEntryRecord.builder().entryId(entryId).kind(PendingEntryRecord.Kind.PLAN).createdAt(now)
                    .updatedAt(now).bootstrap(PendingEntryRecord.Bootstrap.builder().state("start.sources")
                    .callStack(List.of()).facts("{}").options("{}").build())
                    .build();
            StartSources.createWithDescription(transaction, entries, entry, text, origin, now);
            assertThrows(IllegalStateException.class, transaction::commit, "the write should stop half way");
            return entryId;
        }
    }

    @Test
    @DisplayName("an apply repeated after a write that stopped completes the first start before it answers it")
    void stoppedWriteIsCompletedBeforeItIsAnswered() {
        var subject = new ChatSubject.EndedPlan(planId);
        var text = EndedWorkChat.proposal(subject, null, Generators.letterStrings(20, 200).next());
        var entryId = stoppedStart(text);
        var description = entries.sourcesDirectory(entryId).resolve("description-1.md");
        var before = Files.exists(description);

        var repeated = followUp.apply(subject, CoreGenerators.lowerCaseWords(2, 8).next(), text, origin);

        assertAll(
                () -> assertFalse(before, "the stopped write should lack the description"),
                () -> assertEquals(ApplyResult.applied(entryId.value()), repeated, "the first start should be answered"),
                () -> assertEquals(text, Files.readString(description), "the description should be there by then"),
                () -> assertFalse(Files.exists(workspace.journalFile()), "the stopped write should be completed"));
    }

    @Test
    @DisplayName("a stopped write that cannot be completed is refused and answers no start")
    void brokenWriteIsRefused() throws Exception {
        var subject = new ChatSubject.EndedPlan(planId);
        var proposalId = CoreGenerators.lowerCaseWords(2, 8).next();
        var text = EndedWorkChat.proposal(subject, null, Generators.letterStrings(20, 200).next());
        var entryId = stoppedStart(text);
        var manifest = entries.sourcesStore(entryId);
        // The staged file of the description lies beside its target; without it the write cannot go on.
        try (var files = Files.list(entries.sourcesDirectory(entryId))) {
            for (var staged : files.filter(file -> !file.equals(manifest)).toList()) {
                Files.delete(staged);
            }
        }

        assertAll(
                () -> assertThrows(StoreRefusal.class, () -> followUp.apply(subject, proposalId, text, origin),
                        "a broken write should be refused"),
                () -> assertEquals(1, pendingEntries(), "no second start should be opened"));
    }

    /** What makes an entry no start a repeated apply could answer. */
    enum Damage {
        MANIFEST_IS_NO_JSON, MANIFEST_IS_A_DANGLING_LINK, RECORD_IS_MISSING
    }

    @EnabledOnOs({OS.LINUX, OS.MAC})
    @ParameterizedTest
    @EnumSource(Damage.class)
    @DisplayName("an entry that is damaged is not answered and does not keep a follow-up from being applied")
    void damagedEntryKeepsNothing(Damage damage) throws Exception {
        var subject = new ChatSubject.EndedPlan(planId);
        var proposalId = CoreGenerators.lowerCaseWords(2, 8).next();
        var text = EndedWorkChat.proposal(subject, null, Generators.letterStrings(20, 200).next());
        var first = followUp.apply(subject, proposalId, text, origin);
        var damaged = new EntryId(first.entryId());
        var manifest = entries.sourcesStore(damaged);
        switch (damage) {
            case MANIFEST_IS_NO_JSON -> Files.writeString(manifest, Generators.letterStrings(5, 20).next());
            case MANIFEST_IS_A_DANGLING_LINK -> {
                Files.delete(manifest);
                Files.createSymbolicLink(manifest, base.resolve("missing"));
            }
            case RECORD_IS_MISSING -> Files.delete(entries.store(damaged));
        }

        var second = followUp.apply(subject, proposalId, text, origin);

        assertAll(
                () -> assertEquals(ApplyResult.Status.APPLIED, second.status(), "the follow-up should be applied"),
                () -> assertNotEquals(first.entryId(), second.entryId(), "a damaged start should not be answered"));
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of("a description that does not name the ended work", true,
                        Generators.letterStrings(20, 200).next(), EndedWorkChat.SUBJECT_NOT_NAMED),
                Arguments.of("a blank description", true, " ", EndedWorkChat.INVALID_DESCRIPTION),
                Arguments.of("a subject that is no ended work", false, Generators.letterStrings(20, 200).next(),
                        EndedWorkChat.NOT_ENDED_WORK));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusals")
    @DisplayName("is refused with its finding and creates no entry")
    void refusedCreatesNothing(String description, boolean ended, String text, String finding) throws Exception {
        ChatSubject subject = ended ? new ChatSubject.EndedPlan(planId) : new ChatSubject.Plan(planId);
        var archiveBefore = archivedRecord("archive");

        var result = followUp.apply(subject, CoreGenerators.lowerCaseWords(2, 8).next(), text, origin);

        assertAll(
                () -> assertEquals(ApplyResult.refused(finding), result, "the follow-up should be refused"),
                () -> assertEquals(archiveBefore, archivedRecord("archive"), "the archive should be unchanged"),
                () -> assertEquals(0, pendingEntries(), "no pending entry should be created"));
    }

    @Test
    @DisplayName("a subject kind without an apply path is refused with no_apply_path")
    void kindWithoutAPathIsRefused() {
        var paths = ChatApplyPaths.ofEndedWork(followUp);

        var result = paths.apply(new ChatSubject.Plan(planId), CoreGenerators.lowerCaseWords(2, 8).next(),
                Generators.letterStrings(20, 60).next(), origin);

        // The finding is the contract of the apply paths.
        assertEquals(ApplyResult.refused("no_apply_path"), result, "a kind without a path should be refused");
    }

    @Test
    @DisplayName("a description that holds the plan's id inside another word, with no naming line, names nothing")
    void idInsideAnotherWordNamesNothing() {
        var subject = new ChatSubject.EndedPlan(planId);
        var text = Generators.letterStrings(5, 20).next() + planId + Generators.letterStrings(5, 20).next();

        var result = followUp.apply(subject, CoreGenerators.lowerCaseWords(2, 8).next(), text, origin);

        assertAll(
                () -> assertEquals(ApplyResult.refused(EndedWorkChat.SUBJECT_NOT_NAMED), result,
                        "the follow-up should be refused as not naming the work"),
                () -> assertEquals(0, pendingEntries(), "no entry should be created"));
    }

    @Test
    @DisplayName("the chat proposes a follow-up alone: no lesson is among its proposals")
    void noLessonIsOffered() {
        assertAll(
                // The proposal name is the contract of the apply paths' table.
                () -> assertEquals(EndedWorkChat.PROPOSALS, Set.of("follow_up"), "a follow-up is the one proposal"),
                () -> assertTrue(EndedWorkChat.isEndedWork(new ChatSubject.EndedEpic(epicId)),
                        "an ended epic should be ended work"),
                () -> assertFalse(EndedWorkChat.isEndedWork(new ChatSubject.Epic(epicId)),
                        "a running epic should be no ended work"));
    }
}
