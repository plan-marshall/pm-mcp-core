/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArgument;
import static org.easymock.EasyMock.replay;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.cuioss.test.generator.Generators;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.spi.ChatCorePort;
import de.planmarshall.core.spi.EpicLedgerResolverPort;
import de.planmarshall.core.store.ArchiveTombstone;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.ChatTurn;
import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionRecordCodec;
import de.planmarshall.core.store.DecompositionDraft;
import de.planmarshall.core.store.DecompositionDraftCodec;
import de.planmarshall.core.store.DecompositionDraftStore;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeaderCodec;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueRowCodec;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.EpicRegisterItem;
import de.planmarshall.core.store.EpicRegisterItemCodec;
import de.planmarshall.core.store.EpicRegisterStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.OutlineCodec;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.OutlineStore;
import de.planmarshall.core.store.OutlineStoreFile;
import de.planmarshall.core.store.PendingEntryCodec;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.PlanTaskCodec;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskWriter;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.QuestionRecordCodec;
import de.planmarshall.core.store.ReferencesCodec;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesStore;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.ReviewDraft;
import de.planmarshall.core.store.ReviewDraftCodec;
import de.planmarshall.core.store.ReviewDraftStore;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.SourceManifestCodec;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * Writes the stores a chat's core is rendered from below one runtime base directory, with the store codecs, so the
 * tests of the core read real stores. The ledger of an epic lies below {@code ledger/<epic_id>} of the base, which the
 * resolver mock of {@link #stores()} answers.
 */
public final class ChatCoreFixtures {

    /** The phase the fixture plan is in: a value of the status schema. */
    public static final String PHASE = "phase-5-execute";

    /** The instance version in force of the fixture plan. */
    public static final int VERSION = 3;

    /** The file of a plan's description below its directory, the name of the filesystem layout. */
    private static final String REQUEST = "request.md";

    /** The file of an entry's description below its source directory. */
    private static final String DESCRIPTION_FILE = "description.md";

    /** The status of an archived plan below its archive entry, the name of the filesystem layout. */
    private static final String ARCHIVED_STATUS = "mcp/status.json";

    /** The empty JSON object a raw member of a schema holds when it carries nothing. */
    private static final String EMPTY_OBJECT = "{}";

    private final Path base;
    private final String projectId;
    private final Instant at;

    /**
     * @param base the runtime base directory of the test
     * @param at   the instant the fixture records carry
     */
    public ChatCoreFixtures(Path base, Instant at) {
        this.base = base;
        this.at = at;
        this.projectId = "project-" + word();
    }

    /** @return the project store of the fixture */
    public ProjectStore project() {
        return new ProjectStore(base, projectId);
    }

    /** @return what locates the stores, with a resolver that answers {@code ledger/<epic_id>} and no archive */
    public ChatCore.Stores stores() {
        EpicLedgerResolverPort ledgers = createMock(EpicLedgerResolverPort.class);
        expect(ledgers.ledgerDirectory(anyString())).andAnswer(() -> ledger(getCurrentArgument(0))).anyTimes();
        expect(ledgers.existingArchivedDirectory(anyString())).andReturn(Optional.empty()).anyTimes();
        LockManager locks = createMock(LockManager.class);
        replay(ledgers, locks);
        return new ChatCore.Stores(project(), ledgers, locks);
    }

    /**
     * @param clock the clock of the core
     * @return a core over the fixture's stores
     */
    public ChatCore core(Clock clock) {
        return new ChatCore(stores(), clock);
    }

    /**
     * @param subject the subject of the chat
     * @return a chat of the subject with a generated id, in the subject's scope
     */
    public static ChatCorePort.Chat chat(ChatSubject subject) {
        return new ChatCorePort.Chat(CoreGenerators.chatIds().next(), subject.recordSubject(), subject.recordScope());
    }

    /** @return a generated plan id */
    public static String planId() {
        return "plan-" + word();
    }

    /**
     * Writes a plan with its status, its description and its tasks.
     *
     * @param description the content of {@code request.md}; {@code null} writes none
     * @param tasks       the number of tasks
     * @return the plan id
     */
    public String plan(@Nullable String description, int tasks) {
        var planId = planId();
        var scope = JournalScope.plan(base, projectId, planId);
        write(new WorkflowStatusStore(scope).store(), WorkflowStatusCodec.write(status(planId).build()));
        if (description != null) {
            write(scope.resolve(REQUEST), description.getBytes(UTF_8));
        }
        for (var number = 1; number <= tasks; number++) {
            task(planId, number);
        }
        return planId;
    }

    /**
     * Writes the accepted outline of a plan, one deliverable per title, numbered from 1.
     *
     * @param planId the plan
     * @param titles the titles of the deliverables
     */
    public void outline(String planId, List<String> titles) {
        var deliverables = new ArrayList<OutlineRecord.Deliverable>();
        for (var title : titles) {
            // AC-1 is an acceptance criterion id in the grammar of the outline schema; the path is a fixture path.
            deliverables.add(new OutlineRecord.Deliverable(deliverables.size() + 1, title, sentence(),
                    OutlineRecord.ChangeType.FEATURE, OutlineRecord.ExecutionMode.AUTOMATED, word(), word(), List.of(),
                    sentence(), List.of(OutlineRecord.Profile.IMPLEMENTATION),
                    List.of(new OutlineRecord.AffectedFile("src/main/java/%s.java".formatted(word()),
                            OutlineRecord.FileIntent.WRITE_NEW, null)),
                    sentence(), List.of(new OutlineRecord.Verification(sentence(), sentence())), List.of("AC-1")));
        }
        var revision = new OutlineStore.Revision(1, at, "TASK-001",
                new OutlineRecord(sentence(), sentence(), deliverables));
        write(new OutlineStoreFile(planScope(planId)).store(), OutlineCodec.write(OutlineStore.first(revision)));
    }

    /**
     * Writes the references of a plan before any capture: declared files and no realized one.
     *
     * @param planId   the plan
     * @param declared the number of declared files
     */
    public void references(String planId, int declared) {
        var files = new ArrayList<String>();
        for (var index = 0; index < declared; index++) {
            files.add("src/main/java/%s%d.java".formatted(word(), index));
        }
        write(new ReferencesStore(planScope(planId)).store(), ReferencesCodec.write(ReferencesRecord.builder()
                .declaredFiles(files).derivedFiles(ReferencesRecord.Derived.empty()).unplannedChanges(List.of())
                .realizedFiles(List.of()).realizedRenames(List.of())
                .realizedState(ReferencesRecord.RealizedState.notCaptured()).build()));
    }

    /**
     * Writes one task of a plan.
     *
     * @param planId the plan
     * @param number the number of the task
     */
    public void task(String planId, int number) {
        task(planId, number, Generators.letterStrings(50, 60).next());
    }

    /**
     * Writes one task of a plan with a given title.
     *
     * @param planId the plan
     * @param number the number of the task
     * @param title  the title of the task
     */
    public void task(String planId, int number, String title) {
        var task = PlanTaskRecord.builder().taskId("TASK-%03d".formatted(number)).deliverableId("D1")
                .title(title).profile(PlanTaskRecord.Profile.IMPLEMENTATION)
                .status(PlanTaskRecord.Status.PENDING).dependsOn(List.of()).derivationDependsOn(List.of())
                .skills(List.of()).targetFiles(List.of())
                .verification(new PlanTaskRecord.Verification(List.of(word()), List.of(word()), false))
                .steps(List.of(PlanTaskRecord.Step.builder().stepNumber(1).description(word())
                        .status(PlanTaskRecord.StepStatus.PENDING).build()))
                .build();
        write(JournalScope.plan(base, projectId, planId).resolve(PlanTaskWriter.storePath(task.taskId())),
                PlanTaskCodec.write(task));
    }

    /**
     * Writes an ended plan into the archive.
     *
     * @param outcome the outcome of the plan
     * @return the plan id
     */
    public String endedPlan(PlanOutcome outcome) {
        return endedPlan(outcome, List.of());
    }

    /**
     * Writes an ended plan with its re-planning records into the archive.
     *
     * @param outcome the outcome of the plan
     * @param replans the re-planning records of the plan
     * @return the plan id
     */
    public String endedPlan(PlanOutcome outcome, List<ReplanRecord> replans) {
        var planId = planId();
        var status = status(planId).phase(outcome.phase()).outcome(outcome).replans(replans).build();
        write(archived(planId).resolve(ARCHIVED_STATUS), WorkflowStatusCodec.write(status));
        return planId;
    }

    /**
     * Writes a plan that ended and is still in its live directory, before the archive took it.
     *
     * @param outcome the outcome of the plan
     * @return the plan id
     */
    public String endedLivePlan(PlanOutcome outcome) {
        var planId = planId();
        write(new WorkflowStatusStore(planScope(planId)).store(),
                WorkflowStatusCodec.write(status(planId).phase(outcome.phase()).outcome(outcome).build()));
        return planId;
    }

    /**
     * Writes the tombstone of an ended plan the cleanup deleted.
     *
     * @param outcome the outcome the plan had
     * @return the plan id
     */
    public String deletedPlan(PlanOutcome outcome) {
        var planId = planId();
        // The file name is the one of the filesystem layout, the job id one in the grammar of a cleanup job.
        write(archived(planId).resolve("deleted.json"), ArchiveTombstone.write(ArchiveTombstone.plan(planId, null,
                outcome.wireName(), at, at, "cln-%04d".formatted(Generators.integers(0, 9999).next()))));
        return planId;
    }

    /**
     * Creates the archive entry of a plan that holds neither a status nor a tombstone.
     *
     * @return the plan id
     */
    public String archiveEntryWithoutRecord() {
        var planId = planId();
        try {
            Files.createDirectories(archived(planId));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return planId;
    }

    /**
     * Writes an epic's header into its ledger.
     *
     * @param header the header
     * @return the epic id
     */
    public String epic(EpicHeader header) {
        write(ledger(header.epicId()).resolve(EpicHeaderStore.FILE_NAME), EpicHeaderCodec.write(header));
        return header.epicId();
    }

    /**
     * Writes generated queue rows of an epic.
     *
     * @param epicId the epic
     * @param count  the number of rows
     */
    public void rows(String epicId, int count) {
        for (var index = 0; index < count; index++) {
            row(epicId, CoreGenerators.epicQueueRows().next());
        }
    }

    /**
     * Writes one queue row of an epic.
     *
     * @param epicId the epic
     * @param row    the row
     */
    public void row(String epicId, EpicQueueRow row) {
        write(ledger(epicId).resolve(EpicQueueStore.DIRECTORY_NAME).resolve(row.planId() + EpicQueueStore.FILE_SUFFIX),
                EpicQueueRowCodec.write(row));
    }

    /**
     * Writes the register of an epic.
     *
     * @param epicId the epic
     * @param items  the items, one line each
     */
    public void register(String epicId, List<EpicRegisterItem> items) {
        write(ledger(epicId).resolve(EpicRegisterStore.FILE_NAME),
                lines(items.stream().map(EpicRegisterItemCodec::write).toList()));
    }

    /**
     * Writes the decomposition draft of an epic.
     *
     * @param epicId the epic
     * @param draft  the draft
     */
    public void decompositionDraft(String epicId, DecompositionDraft draft) {
        write(JournalScope.epic(base, projectId, epicId).pathBase().resolve(DecompositionDraftStore.FILE_NAME),
                DecompositionDraftCodec.write(draft));
    }

    /**
     * Writes the review draft of an epic.
     *
     * @param epicId the epic
     * @param draft  the draft
     */
    public void reviewDraft(String epicId, ReviewDraft draft) {
        write(JournalScope.epic(base, projectId, epicId).pathBase().resolve(ReviewDraftStore.FILE_NAME),
                ReviewDraftCodec.write(draft));
    }

    /**
     * Writes a question a server state asked in a plan, the one part of its decision.
     *
     * @param planId     the plan
     * @param questionId the question, which names the decision
     * @param decision   what the decision carries
     */
    public void question(String planId, String questionId, QuestionRecord.Decision decision) {
        questions(new QuestionLog(planScope(planId)),
                List.of(asked(questionId, questionId).decision(decision).build()));
    }

    /**
     * @param questionId  the question
     * @param questionSet the first question of its set, which names the decision
     * @return the asked line of a question a server state asked, with an empty envelope, to complete and build
     */
    public QuestionRecord.QuestionRecordBuilder asked(String questionId, String questionSet) {
        // The envelope is a JSON object as the question schema demands; its content is no subject of the core.
        return QuestionRecord.builder().event(QuestionEvent.ASKED).questionId(questionId)
                .questionClass(QuestionRecord.QuestionClass.CLARIFICATION).origin(QuestionRecord.Origin.SERVER)
                .sourceEntity(word()).questionSet(questionSet).revision(1).envelope(EMPTY_OBJECT).at(at);
    }

    /**
     * Writes the lines of a question log.
     *
     * @param log   the log of a plan, an epic, the workspace or a pending entry
     * @param lines the lines, oldest first
     */
    public void questions(QuestionLog log, List<QuestionRecord> lines) {
        write(log.store(), lines(lines.stream().map(QuestionRecordCodec::write).toList()));
    }

    /**
     * Writes the records of a decision log.
     *
     * @param log   the log of a plan, an epic, the workspace or a pending entry
     * @param taken the records, oldest first
     */
    public void decisions(DecisionLog log, List<DecisionRecord> taken) {
        write(log.store(), lines(taken.stream().map(DecisionRecordCodec::write).toList()));
    }

    /**
     * @param planId the plan
     * @return the journal scope of the plan below the fixture's base
     */
    public JournalScope planScope(String planId) {
        return JournalScope.plan(base, projectId, planId);
    }

    /**
     * @param epicId the epic
     * @return the journal scope of the epic below the fixture's base
     */
    public JournalScope epicScope(String epicId) {
        return JournalScope.epic(base, projectId, epicId);
    }

    /** @return the journal scope of the workspace below the fixture's base */
    public JournalScope workspaceScope() {
        return JournalScope.workspace(base, projectId);
    }

    /**
     * Writes a decision record of a plan.
     *
     * @param planId the plan
     * @param taken  the record
     */
    public void decision(String planId, DecisionRecord taken) {
        decisions(new DecisionLog(planScope(planId)), List.of(taken));
    }

    /**
     * Writes a pending entry with one description and further sources.
     *
     * @param description the description as written
     * @param trust       the trust of the description
     * @param further     the number of further sources, each a trusted document
     * @return the entry id
     */
    public EntryId entry(String description, SourceManifest.Trust trust, int further) {
        var entryId = newEntryId();
        var entries = new PendingEntryStore(JournalScope.workspace(base, projectId));
        var sources = new ArrayList<SourceManifest.Source>();
        sources.add(source(entries, entryId, SourceManifest.Kind.DESCRIPTION, trust, DESCRIPTION_FILE, description));
        for (var index = 0; index < further; index++) {
            sources.add(source(entries, entryId, SourceManifest.Kind.DOCUMENTS, SourceManifest.Trust.TRUSTED,
                    "document-%d.md".formatted(index), word()));
        }
        return entry(entries, entryId, sources);
    }

    /**
     * Writes a pending entry with several descriptions, each a trusted source of its own.
     *
     * @param descriptions the descriptions as written, in the manifest's order
     * @return the entry id
     */
    public EntryId entry(List<String> descriptions) {
        var entryId = newEntryId();
        var entries = new PendingEntryStore(workspaceScope());
        var sources = new ArrayList<SourceManifest.Source>();
        for (var description : descriptions) {
            sources.add(source(entries, entryId, SourceManifest.Kind.DESCRIPTION, SourceManifest.Trust.TRUSTED,
                    "description-%d.md".formatted(sources.size()), description));
        }
        return entry(entries, entryId, sources);
    }

    /**
     * Writes a pending entry whose manifest names a description in a directory that the sources do not hold.
     *
     * @return the entry id
     */
    public EntryId entryWithoutDescriptionFile() {
        var entryId = newEntryId();
        var bytes = sentence().getBytes(UTF_8);
        var source = SourceManifest.Source.builder().sourceId("source_" + word())
                .kind(SourceManifest.Kind.DESCRIPTION).reference(word()).origin("from-" + word())
                .trust(SourceManifest.Trust.TRUSTED)
                .files(List.of(new SourceManifest.SourceFile("%s/%s".formatted(word(), DESCRIPTION_FILE), bytes.length,
                        StoreDigest.of(bytes).sha256())))
                .addedAt(at).build();
        return entry(new PendingEntryStore(workspaceScope()), entryId, List.of(source));
    }

    /**
     * Writes a pending entry that has no source yet: neither a manifest nor a sources directory.
     *
     * @return the entry id
     */
    public EntryId entryWithoutSources() {
        var entryId = newEntryId();
        write(new PendingEntryStore(workspaceScope()).store(entryId), PendingEntryCodec.write(pending(entryId)));
        return entryId;
    }

    private EntryId entry(PendingEntryStore entries, EntryId entryId, List<SourceManifest.Source> sources) {
        write(entries.store(entryId), PendingEntryCodec.write(pending(entryId)));
        write(entries.sourcesStore(entryId), SourceManifestCodec.write(new SourceManifest(1, sources)));
        return entryId;
    }

    private PendingEntryRecord pending(EntryId entryId) {
        // The bootstrap state is a state id of the start process and its facts and options are empty JSON objects.
        return PendingEntryRecord.builder().entryId(entryId).kind(PendingEntryRecord.Kind.PLAN).createdAt(at)
                .updatedAt(at).bootstrap(PendingEntryRecord.Bootstrap.builder().state("start.ready")
                .callStack(List.of()).facts(EMPTY_OBJECT).options(EMPTY_OBJECT).build())
                .build();
    }

    /**
     * Writes a pending entry whose description the manifest names through a linked directory of the sources
     * directory, so the file itself lies outside it.
     *
     * @param description the description as written, outside the sources directory
     * @return the entry id
     */
    public EntryId entryThroughLink(String description) {
        var entryId = newEntryId();
        var entries = new PendingEntryStore(JournalScope.workspace(base, projectId));
        try {
            var outside = Files.createDirectories(base.resolve("outside-" + word()));
            Files.createDirectories(entries.sourcesDirectory(entryId));
            Files.createSymbolicLink(entries.sourcesDirectory(entryId).resolve("linked"), outside);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var sources = List.of(source(entries, entryId, SourceManifest.Kind.DESCRIPTION, SourceManifest.Trust.TRUSTED,
                "linked/" + DESCRIPTION_FILE, description));
        return entry(entries, entryId, sources);
    }

    /**
     * Appends a line to a plan's question log that no reader accepts, so the read reports it as refused.
     *
     * @param planId the plan
     */
    public void refusedQuestionLine(String planId) {
        var log = new QuestionLog(JournalScope.plan(base, projectId, planId)).read().store();
        try {
            Files.writeString(log, "{\"not\":\"a question line\"}\n", StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Records messages of the operator in a chat's transcript.
     *
     * @param chat  the chat
     * @param texts the messages, oldest first
     * @return the recorded turns, oldest first
     */
    public List<ChatTurn> messages(ChatCorePort.Chat chat, List<String> texts) {
        var transcript = new ChatTranscriptStore(project().root());
        var turns = new ArrayList<ChatTurn>();
        for (var text : texts) {
            turns.add(transcript.recordMessage(chat.chatId(), chat.subject(), chat.scope(), text, null));
        }
        return turns;
    }

    /**
     * Records an answered reply of the role in a chat's transcript.
     *
     * @param chat      the chat
     * @param text      the reply
     * @param untrusted whether the reply holds untrusted content
     * @return the answered turn
     */
    public ChatTurn reply(ChatCorePort.Chat chat, String text, boolean untrusted) {
        var transcript = new ChatTranscriptStore(project().root());
        var started = transcript.startReply(chat.chatId(), chat.subject(), chat.scope(), untrusted);
        return transcript.writeTurn(chat.chatId(), chat.subject(), chat.scope(),
                started.toBuilder().status(ChatTurn.Status.ANSWERED).text(text).build());
    }

    /**
     * Starts a reply of the role in a chat's transcript and leaves it streaming.
     *
     * @param chat the chat
     * @return the streaming turn
     */
    public ChatTurn streamingReply(ChatCorePort.Chat chat) {
        return new ChatTranscriptStore(project().root()).startReply(chat.chatId(), chat.subject(), chat.scope(), false);
    }

    private SourceManifest.Source source(PendingEntryStore entries, EntryId entryId, SourceManifest.Kind kind,
            SourceManifest.Trust trust, String file, String content) {
        var bytes = content.getBytes(UTF_8);
        write(entries.sourcesDirectory(entryId).resolve(file), bytes);
        return SourceManifest.Source.builder().sourceId("source_" + word()).kind(kind).reference(word())
                .origin("from-" + word()).trust(trust)
                .files(List.of(new SourceManifest.SourceFile(file, bytes.length, StoreDigest.of(bytes).sha256())))
                .addedAt(at)
                .verdict(trust == SourceManifest.Trust.UNTRUSTED ? SourceManifest.Verdict.CLEAN : null).build();
    }

    private WorkflowStatus.WorkflowStatusBuilder status(String planId) {
        return WorkflowStatus.builder().scopeType(JournalScopeType.PLAN).scopeId(planId)
                .title(Generators.letterStrings(10, 40).next()).phase(PHASE).state("execute.run")
                .callStack(List.of()).instanceVersion(VERSION).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of()).createdAt(at)
                .phaseEnteredAt(at).updatedAt(at).retained(Map.of());
    }

    private Path archived(String planId) {
        return project().directory(ProjectStore.Directory.ARCHIVE).resolve(planId);
    }

    private static EntryId newEntryId() {
        return new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
    }

    private static String sentence() {
        return Generators.letterStrings(20, 40).next();
    }

    private Path ledger(String epicId) {
        return base.resolve("ledger").resolve(epicId);
    }

    private static byte[] lines(List<byte[]> documents) {
        var out = new ByteArrayOutputStream();
        for (var document : documents) {
            out.writeBytes(document);
            out.write('\n');
        }
        return out.toByteArray();
    }

    private static String word() {
        return CoreGenerators.lowerCaseWords(6, 12).next();
    }

    private static void write(Path file, byte[] content) {
        try {
            Files.createDirectories(file.getParent());
            Files.write(file, content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
