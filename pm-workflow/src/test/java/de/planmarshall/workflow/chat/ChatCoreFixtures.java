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
     * Writes one task of a plan.
     *
     * @param planId the plan
     * @param number the number of the task
     */
    public void task(String planId, int number) {
        var task = PlanTaskRecord.builder().taskId("TASK-%03d".formatted(number)).deliverableId("D1")
                .title(Generators.letterStrings(50, 60).next()).profile(PlanTaskRecord.Profile.IMPLEMENTATION)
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
        var planId = planId();
        var status = status(planId).phase(outcome.phase()).outcome(outcome).build();
        write(project().directory(ProjectStore.Directory.ARCHIVE).resolve(planId).resolve("mcp/status.json"),
                WorkflowStatusCodec.write(status));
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
            EpicQueueRow row = CoreGenerators.epicQueueRows().next();
            write(ledger(epicId).resolve(EpicQueueStore.DIRECTORY_NAME)
                    .resolve(row.planId() + EpicQueueStore.FILE_SUFFIX), EpicQueueRowCodec.write(row));
        }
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
        // The envelope is a JSON object as the question schema demands; its content is no subject of the core.
        var asked = QuestionRecord.builder().event(QuestionEvent.ASKED).questionId(questionId)
                .questionClass(QuestionRecord.QuestionClass.CLARIFICATION).origin(QuestionRecord.Origin.SERVER)
                .sourceEntity(word()).questionSet(questionId).revision(1).decision(decision).envelope(EMPTY_OBJECT).at(at)
                .build();
        write(new QuestionLog(JournalScope.plan(base, projectId, planId)).store(),
                lines(List.of(QuestionRecordCodec.write(asked))));
    }

    /**
     * Writes a decision record of a plan.
     *
     * @param planId the plan
     * @param taken  the record
     */
    public void decision(String planId, DecisionRecord taken) {
        write(new DecisionLog(JournalScope.plan(base, projectId, planId)).store(),
                lines(List.of(DecisionRecordCodec.write(taken))));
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
        var entryId = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
        var entries = new PendingEntryStore(JournalScope.workspace(base, projectId));
        var sources = new ArrayList<SourceManifest.Source>();
        sources.add(source(entries, entryId, SourceManifest.Kind.DESCRIPTION, trust, DESCRIPTION_FILE, description));
        for (var index = 0; index < further; index++) {
            sources.add(source(entries, entryId, SourceManifest.Kind.DOCUMENTS, SourceManifest.Trust.TRUSTED,
                    "document-%d.md".formatted(index), word()));
        }
        // The bootstrap state is a state id of the start process and its facts and options are empty JSON objects.
        var entry = PendingEntryRecord.builder().entryId(entryId).kind(PendingEntryRecord.Kind.PLAN).createdAt(at)
                .updatedAt(at).bootstrap(PendingEntryRecord.Bootstrap.builder().state("start.ready")
                        .callStack(List.of()).facts(EMPTY_OBJECT).options(EMPTY_OBJECT).build())
                .build();
        write(entries.store(entryId), PendingEntryCodec.write(entry));
        write(entries.sourcesStore(entryId), SourceManifestCodec.write(new SourceManifest(1, sources)));
        return entryId;
    }

    /**
     * Writes a pending entry whose description the manifest names through a linked directory of the sources
     * directory, so the file itself lies outside it.
     *
     * @param description the description as written, outside the sources directory
     * @return the entry id
     */
    public EntryId entryThroughLink(String description) {
        var entryId = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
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
        var entry = PendingEntryRecord.builder().entryId(entryId).kind(PendingEntryRecord.Kind.PLAN).createdAt(at)
                .updatedAt(at).bootstrap(PendingEntryRecord.Bootstrap.builder().state("start.ready")
                        .callStack(List.of()).facts(EMPTY_OBJECT).options(EMPTY_OBJECT).build())
                .build();
        write(entries.store(entryId), PendingEntryCodec.write(entry));
        write(entries.sourcesStore(entryId), SourceManifestCodec.write(new SourceManifest(1, sources)));
        return entryId;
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
