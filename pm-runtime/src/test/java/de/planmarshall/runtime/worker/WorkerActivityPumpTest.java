/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.ToIntFunction;
import org.easymock.CaptureType;
import org.easymock.EasyMock;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.queue.ActivityEntry;
import de.planmarshall.core.queue.ActivityEventMapping;
import de.planmarshall.core.queue.ActivityJournal;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.role.RoleArtifact;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.ChatReplySink;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.ServedModels;
import de.planmarshall.runtime.job.JobLog;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.log.RuntimeLogMessages;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The pump reads a running worker's stream into its journal as the lines arrive and counts a line that matches no
 * mapping (Model Work § Output Read While the Worker Runs).
 * <p>
 * The task id, the generation, the project and plan ids, the two file paths and the text are generated; the pointer
 * document, the event kinds and the {@code off_track} end marker are the wire contract.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Worker activity pump")
class WorkerActivityPumpTest {

    private static final Instant AT = Instant.parse("2026-10-26T10:00:00Z");

    private static final String EVENTS = """
            {
              "kind_pointer": "/type",
              "kinds": {
                "text": { "match": ["assistant"], "text": "/message/content" },
                "tool_call": { "match": ["tool_use"], "tool": "/name", "target": ["/input/file_path"], "call_id": "/id" },
                "tool_result": { "match": ["tool_result"], "size": "/size", "is_error": "/failed", "call_id": "/call" },
                "file_changed": { "match": ["file"], "path": "/path" },
                "turn": { "match": ["result"], "stop_reason": "/stop_reason" }
              }
            }
            """;

    private String task;

    private String generation;

    private String project;

    private String plan;

    private String file;

    private String text;

    @BeforeEach
    void draw() {
        task = RuntimeGenerators.queueTaskIds().next();
        generation = RuntimeGenerators.jobIds(JobId.Kind.LLM).next();
        project = RuntimeGenerators.projectIds().next();
        plan = RuntimeGenerators.planIds().next();
        file = Generators.letterStrings(1, 12).next() + ".java";
        text = Generators.letterStrings(1, 30).next();
    }

    private static WorkerActivityPump pump(ActivityJournal journal) {
        return pump(journal, Map.of(), ServedModelWatch.recordingNothing());
    }

    private static WorkerActivityPump pump(ActivityJournal journal, Map<String, String> usagePointers,
            ServedModelWatch watch) {
        return pump(journal, usagePointers, watch, noSignals());
    }

    /**
     * @param protocol where the recorder reports an off-track signal
     */
    private static WorkerActivityPump pump(ActivityJournal journal, Map<String, String> usagePointers,
            ServedModelWatch watch, WorkerProtocol protocol) {
        return pump(journal, usagePointers, watch, protocol, OffTrackDetectorTest.role(Map.of()), null);
    }

    /**
     * @param protocol the protocol the recorder reports a signal to
     * @param role     the served role, whose off-track thresholds the detector reads
     * @param observer the runtime's file-change observation; {@code null} when the attempt is not observed
     */
    private static WorkerActivityPump pump(ActivityJournal journal, Map<String, String> usagePointers,
            ServedModelWatch watch, WorkerProtocol protocol, RoleArtifact role,
            @Nullable FileChangeObserver observer) {
        var mapping = ActivityEventMapping.of(
                JsonDocument.parse(EVENTS.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow();
        var mapper = new ActivityEventMapper(mapping, usagePointers);
        return pump(journal, mapper, watch, protocol, role, observer, _ -> 1);
    }

    /** @param attempts the attempt the facts of a task name; {@code 0} for a task that is not open */
    private static WorkerActivityPump pump(ActivityJournal journal, ActivityEventMapper mapper, ServedModelWatch watch,
            WorkerProtocol protocol, RoleArtifact role, @Nullable FileChangeObserver observer,
            ToIntFunction<String> attempts) {
        return new WorkerActivityPump(mapper, recorder(journal, protocol, role, attempts), watch, observer);
    }

    private static ActivityRecorder recorder(ActivityJournal journal, WorkerProtocol protocol, RoleArtifact role,
            ToIntFunction<String> attempts) {
        WorkerTaskActivity tasks = queueTaskId -> facts(attempts.applyAsInt(queueTaskId), role);
        return new ActivityRecorder(journal, tasks, protocol, new OffTrackDetector(), InstantSource.fixed(AT));
    }

    private static Optional<WorkerTaskActivity.TaskActivity> facts(int attempt, RoleArtifact role) {
        return attempt == 0 ? Optional.empty()
                : Optional.of(new WorkerTaskActivity.TaskActivity(attempt, role, Set.of(), List.of()));
    }

    /** Seeds the journal with the compiled edit-churn threshold of one path, without evaluating a signal. */
    private static void seedEditChurn(ActivityJournal journal, String task, String path) {
        seedEditChurn(journal, task, path, RoleArtifact.OffTrackSignal.EDIT_CHURN.compiledThreshold());
    }

    private static void seedEditChurn(ActivityJournal journal, String task, String path, double count) {
        for (var index = 1; index <= count; index++) {
            journal.appendNext(task, seq -> ActivityEntry.builder().seq(seq).attempt(1)
                    .source(ActivityEntry.Source.RUNTIME).kind(ActivityEntry.Kind.FILE_CHANGED).path(path)
                    .at(AT).build());
        }
    }

    /** @return the protocol double whose first off-track report fails, and which takes every later one */
    private static WorkerProtocol offTrackFailingOnce(String message) {
        WorkerProtocol mock = createMock(WorkerProtocol.class);
        mock.offTrack(anyObject(WorkerProtocol.OffTrackReport.class));
        expectLastCall().andThrow(new IllegalStateException(message)).once();
        mock.offTrack(anyObject(WorkerProtocol.OffTrackReport.class));
        expectLastCall().anyTimes();
        replay(mock);
        return mock;
    }

    private static List<ActivityEntry> attemptEnds(List<ActivityEntry> entries) {
        return entries.stream().filter(entry -> entry.kind() == ActivityEntry.Kind.ATTEMPT_END).toList();
    }

    /** @return an EasyMock protocol with no expectation: the pump raises no signal in these fixtures */
    private static WorkerProtocol noSignals() {
        WorkerProtocol mock = createMock(WorkerProtocol.class);
        replay(mock);
        return mock;
    }

    private static void append(Path log, String line) {
        try {
            Files.writeString(log, line + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException("the fixture log cannot be written", e);
        }
    }

    @Test
    @DisplayName("a tool call and its result are journaled with the harness's id of the call")
    void keepsTheCallId(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        var callId = "call_" + Generators.letterStrings(4, 16).next();
        append(log, "{\"type\":\"tool_use\",\"id\":\"" + callId + "\",\"name\":\"read_file\"}");
        append(log, "{\"type\":\"tool_result\",\"call\":\"" + callId + "\",\"size\":3}");

        pump(journal).pump(task, generation, 1, new JobLog(log));

        assertEquals(List.of(callId, callId), journal.entries(task).stream().map(ActivityEntry::callId).toList(),
                "the call and its result carry one id");
    }

    @Test
    @DisplayName("only the lines gained since the previous pass are appended, and an unmatched line is counted")
    void pumpsNewLines(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        append(log, "{\"type\":\"assistant\",\"message\":{\"content\":\"" + text + "\"}}");
        append(log, "{\"type\":\"unknown\"}");
        append(log, "{\"type\":\"tool_use\",\"name\":\"read_file\",\"input\":{\"file_path\":\"" + file + "\"}}");
        var pump = pump(journal);

        var first = pump.pump(task, generation, 1, new JobLog(log));
        append(log, "{\"type\":\"file\",\"path\":\"" + file + "\"}");
        var second = pump.pump(task, generation, 1, new JobLog(log));
        var unmapped = pump.unmappedLines();
        var end = pump.finish(task, generation, QueueTaskRecord.AttemptEnd.OFF_TRACK);

        assertAll(
                () -> assertEquals(2, first, "first pass appends the two mapped lines"),
                () -> assertEquals(1, second, "second pass appends only the file line"),
                () -> assertEquals(4, journal.entries(task).size(),
                        "the journal holds the mapped entries and the end"),
                () -> assertEquals(1, unmapped, "one line matches no event mapping"),
                () -> assertEquals(1, end.unmappedLines(), "the attempt end reports the same unmatched count"),
                () -> assertEquals(ActivityEntry.Kind.ATTEMPT_END, end.kind(),
                        "the end entry carries the attempt end kind"),
                () -> assertEquals("off_track", end.end(), "the end marker is the off-track reason"),
                () -> assertEquals(0, pump.unmappedLines(), "finishing clears the unmapped line counter"));
    }

    @Test
    @DisplayName("the repeating signal is evaluated while the attempt has no baseline")
    void repeatingSignalIsEvaluatedWithoutABaseline(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        var call = "{\"type\":\"tool_use\",\"name\":\"read_file\",\"input\":{\"file_path\":\"" + file + "\"}}";
        append(log, call);
        append(log, call);
        append(log, call);
        var role = OffTrackDetectorTest.role(Map.of(RoleArtifact.OffTrackSignal.REPEATING,
                new RoleArtifact.OffTrackSetting(3.0, RoleArtifact.OffTrackAction.NUDGE)));
        var reports = new AtomicReference<WorkerProtocol.OffTrackReport>();
        WorkerProtocol protocol = createMock(WorkerProtocol.class);
        protocol.offTrack(anyObject(WorkerProtocol.OffTrackReport.class));
        expectLastCall().andAnswer(() -> {
            reports.set((WorkerProtocol.OffTrackReport) EasyMock.getCurrentArguments()[0]);
            return null;
        }).anyTimes();
        replay(protocol);
        WorkTreeStatus status = createNiceMock(WorkTreeStatus.class);
        expect(status.porcelainLines()).andStubReturn(Optional.empty());
        replay(status);
        var pump = pump(journal, Map.of(), ServedModelWatch.recordingNothing(), protocol, role,
                new FileChangeObserver(status));

        pump.pump(task, generation, 1, new JobLog(log));

        assertAll(
                () -> assertNotNull(reports.get(), "The repeating signal survives a missing baseline"),
                () -> assertEquals("repeating", reports.get().signal(), "The reported signal is repeating"));
    }

    @Test
    @DisplayName("each model change writes its model_differs entry before the line's own entry")
    void servedModelChanges(@TempDir Path base) {
        var launch = "launch-" + Generators.letterStrings(3, 12).next();
        var first = "first-" + Generators.letterStrings(3, 12).next();
        var second = "second-" + Generators.letterStrings(3, 12).next();
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        append(log, line(launch));
        append(log, line(first));
        append(log, line(first));
        append(log, line(second));
        var pump = pump(journal, Map.of("model", "/message/model"), new ServedModelWatch(launch));

        pump.pump(task, generation, 1, new JobLog(log));

        var entries = journal.entries(task);
        var models = entries.stream().filter(entry -> entry.kind() == ActivityEntry.Kind.MODEL_DIFFERS).toList();
        assertAll(
                () -> assertEquals(2, models.size(), "the two changes write two entries"),
                () -> assertEquals(launch, models.getFirst().launchModel(), "the first entry names the launch model"),
                () -> assertEquals(first, models.getFirst().servedModel(), "the first entry names the first fallback"),
                () -> assertEquals(second, models.get(1).servedModel(), "the second entry names the second fallback"),
                () -> assertEquals(ActivityEntry.Kind.MODEL_DIFFERS, entries.get(1).kind(),
                        "the change is written before the line's own entry"),
                () -> assertEquals(ActivityEntry.Kind.MODEL_DIFFERS, entries.get(4).kind(),
                        "the second change precedes its line too"),
                () -> assertEquals(6, entries.size(), "the four lines and the two changes are appended"));
    }

    @Test
    @DisplayName("a mapper without the model pointer writes no model_differs entry")
    void noModelPointer(@TempDir Path base) {
        var model = Generators.letterStrings(3, 12).next();
        var launch = "launch-" + Generators.letterStrings(3, 12).next();
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        append(log, line(model));
        var pump = pump(journal, Map.of(), new ServedModelWatch(launch));

        pump.pump(task, generation, 1, new JobLog(log));

        assertEquals(1, journal.entries(task).size(), "only the line's own entry is written");
    }

    private static String line(String model) {
        return "{\"type\":\"assistant\",\"message\":{\"content\":\""
                + Generators.letterStrings(1, 30).next() + "\",\"model\":\"" + model + "\"}}";
    }

    /** @param replies the reply of a chat the pump feeds */
    private static WorkerActivityPump pump(ActivityJournal journal, WorkerActivityPump.ReplyFeed replies) {
        var mapper = new ActivityEventMapper(ActivityEventMapping.of(
                JsonDocument.parse(EVENTS.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow(), Map.of());
        var recorder = recorder(journal, noSignals(), OffTrackDetectorTest.role(Map.of()), _ -> 1);
        return new WorkerActivityPump(mapper, recorder, ServedModelWatch.recordingNothing(), null, replies);
    }

    private static String textLine(String content) {
        return "{\"type\":\"assistant\",\"message\":{\"content\":\"" + content.replace("\"", "\\\"") + "\"}}";
    }

    @Test
    @DisplayName("a credential in the place of a model identifier reaches the watch masked (the label: contract)")
    void aModelIdentifierReachesTheWatchMasked(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        var secret = Generators.letterStrings(8, 16).next();
        var watch = new ServedModelWatch("launch-" + Generators.letterStrings(3, 12).next());
        append(log, line("password=" + secret));
        var pump = pump(journal, Map.of("model", "/message/model"), watch);

        pump.pump(task, generation, 1, new JobLog(log));

        var models = journal.entries(task).stream()
                .filter(entry -> entry.kind() == ActivityEntry.Kind.MODEL_DIFFERS).toList();
        assertAll("a credential where the model identifier stands",
                () -> assertEquals(ServedModels.of(List.of("password=" + SecretRedactor.REDACTED)), watch.served(),
                        "the watch holds the masked identifier"),
                () -> assertEquals(1, models.size(), "the change writes its one entry"),
                () -> assertEquals("password=" + SecretRedactor.REDACTED, models.getFirst().servedModel(),
                        "the journal holds the masked identifier"));
    }

    @Test
    @DisplayName("an open quote behind a credential label in one event swallows no later event (the label: contract)")
    void anOpenQuoteSwallowsNoLaterEvent(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        var second = Generators.letterStrings(12, 30).next();
        var third = Generators.letterStrings(12, 30).next();
        // The command of the first event opens a quote behind a credential label; the last event holds the next quote.
        append(log, "{\"type\":\"tool_use\",\"name\":\"bash\",\"input\":{\"file_path\":"
                + "\"grep \\\"password='\\\" config.txt\"}}");
        append(log, textLine(second));
        append(log, textLine(third));
        append(log, textLine("it is done' and more"));
        var pump = pump(journal);

        var appended = pump.pump(task, generation, 1, new JobLog(log));

        var entries = journal.entries(task);
        assertAll("a stream with an open quote behind a credential label",
                () -> assertEquals(4, appended, "every event of the stream is appended"),
                () -> assertEquals(List.of(ActivityEntry.Kind.TOOL_CALL, ActivityEntry.Kind.TEXT,
                                ActivityEntry.Kind.TEXT, ActivityEntry.Kind.TEXT),
                        entries.stream().map(ActivityEntry::kind).toList(), "each event keeps its own kind"),
                () -> assertEquals(List.of(second, third, "it is done' and more"),
                        entries.stream().skip(1).map(ActivityEntry::text).toList(),
                        "the events behind the quote keep their text"),
                () -> assertEquals("grep \"password='" + SecretRedactor.REDACTED, entries.getFirst().tool().target(),
                        "the open value is masked in its own event"),
                () -> assertEquals(0, pump.unmappedLines(), "no event is counted as unmapped"));
    }

    @Test
    @DisplayName("the END line of a key block in one event masks no event before it (the PEM marker: contract)")
    void anEndMarkerMasksNoEarlierEvent(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        var second = Generators.letterStrings(12, 30).next();
        append(log, textLine(text));
        var pump = pump(journal);
        pump.pump(task, generation, 1, new JobLog(log));
        append(log, textLine(second));
        append(log, textLine("the file ends with -----END PRIVATE KEY----- and no more"));

        var appended = pump.pump(task, generation, 1, new JobLog(log));

        assertAll("a later pass whose last event names an END line",
                () -> assertEquals(2, appended, "both events of the pass are appended"),
                () -> assertEquals(second, journal.entries(task).get(1).text(), "the event before it keeps its text"),
                () -> assertEquals(0, pump.unmappedLines(), "no event is counted as unmapped"));
    }

    @Test
    @DisplayName("a reply piece with a quoted credential reaches the sink whole, the journal holds it masked (contract)")
    void aReplyPieceReachesTheSinkWhole(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        var secret = Generators.letterStrings(12, 20).next();
        // The quotes of the credential are escaped in the line: a mask laid on the line would cut its JSON document.
        var piece = "use password=\"" + secret + " " + secret + "\" for it ";
        append(log, textLine(piece));
        append(log, "{\"type\":\"tool_use\",\"name\":\"read_file\",\"input\":{\"file_path\":\"" + file + "\"}}");
        var pieces = EasyMock.<String>newCapture(CaptureType.ALL);
        var steps = EasyMock.<ActivityEntry.Kind>newCapture(CaptureType.ALL);
        ChatReplySink reply = createMock(ChatReplySink.class);
        reply.text(EasyMock.capture(pieces));
        expectLastCall().anyTimes();
        reply.step(EasyMock.capture(steps));
        expectLastCall().anyTimes();
        replay(reply);
        var asked = new AtomicReference<String>();
        var pump = pump(journal, queueTaskId -> {
            asked.set(queueTaskId);
            return Optional.of(reply);
        });

        pump.pump(task, generation, 1, new JobLog(log));

        var entries = journal.entries(task);
        assertAll("a reply piece that holds a quoted credential",
                () -> assertEquals(List.of(piece), pieces.getValues(), "the sink takes the piece as it was written"),
                () -> assertEquals(List.of(ActivityEntry.Kind.TOOL_CALL), steps.getValues(),
                        "the sink takes the kind of the other line"),
                () -> assertEquals(task, asked.get(), "the reply is asked for by the task of the lines"),
                () -> assertEquals(2, entries.size(), "the journal holds an entry for each line"),
                () -> assertEquals("use password=\"" + SecretRedactor.REDACTED + "\" for it ", entries.getFirst().text(),
                        "the journal entry holds the masked text"),
                () -> assertTrue(entries.stream().noneMatch(entry -> String.valueOf(entry).contains(secret)),
                        "no journal entry holds the credential"));
    }

    // The event types and pointers are those of the profile of this test; the label form is one the redactor masks.
    @Test
    @DisplayName("a credential in a tool's name or in the path of a changed file reaches no journal entry")
    void aCredentialInANameOrAPathIsMasked(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        var secret = Generators.letterStrings(12, 20).next();
        append(log, "{\"type\":\"tool_use\",\"name\":\"run password=" + secret + "\",\"input\":{}}");
        append(log, "{\"type\":\"file\",\"path\":\"src/password=" + secret + "\"}");
        var pump = pump(journal, _ -> Optional.empty());

        pump.pump(task, generation, 1, new JobLog(log));

        var entries = journal.entries(task);
        assertAll("the members a mapped line gives beside its text",
                () -> assertEquals(List.of(ActivityEntry.Kind.TOOL_CALL, ActivityEntry.Kind.FILE_CHANGED),
                        entries.stream().map(ActivityEntry::kind).toList(), "both lines are mapped to entries"),
                () -> assertEquals("run password=" + SecretRedactor.REDACTED, entries.getFirst().tool().name(),
                        "the tool name is masked in the journal"),
                () -> assertEquals("src/password=" + SecretRedactor.REDACTED, entries.getLast().path(),
                        "the path is masked in the journal"),
                () -> assertTrue(entries.stream().noneMatch(entry -> String.valueOf(entry).contains(secret)),
                        "no journal entry holds the credential"));
    }

    // The padding fills a value up to its bound (2000 code points of a text, 1000 characters of a target and a path), so
    // the cut falls behind the password and before the "@" that makes the URL recognisable: contract of the bounds.
    @Test
    @DisplayName("a credential the cut of a value would leave unrecognisable is masked before the cut")
    void aValueIsMaskedBeforeItIsCut(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        var secret = Generators.letterStrings(12, 20).next();
        var url = " https://u:" + secret + "@host.example/x";
        var head = " https://u:".length() + secret.length();
        append(log, textLine("x".repeat(ActivityEntry.TEXT_BOUND - head) + url));
        append(log, "{\"type\":\"tool_use\",\"name\":\"read_file\",\"input\":{\"file_path\":\""
                + "x".repeat(1000 - head) + url + "\"}}");
        append(log, "{\"type\":\"file\",\"path\":\"" + "x".repeat(ActivityEntry.PATH_BOUND - head) + url + "\"}");
        var pump = pump(journal, _ -> Optional.empty());

        pump.pump(task, generation, 1, new JobLog(log));

        var entries = journal.entries(task);
        assertAll("the values of three lines that end behind their bound",
                () -> assertEquals(3, entries.size(), "the journal holds an entry for each line"),
                () -> assertFalse(String.valueOf(entries.getFirst().text()).contains(secret),
                        "the text holds no credential"),
                () -> assertFalse(String.valueOf(entries.get(1).tool()).contains(secret),
                        "the tool target holds no credential"),
                () -> assertFalse(String.valueOf(entries.getLast().path()).contains(secret),
                        "the path holds no credential"));
    }

    @Test
    @DisplayName("a key block spread over the texts of one read is masked in each of them (the PEM markers: contract)")
    void aKeyBlockOverSeveralEventsIsMasked(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        var first = Generators.letterStrings(12, 20).next();
        var second = Generators.letterStrings(21, 30).next();
        var third = Generators.letterStrings(31, 40).next();
        var after = Generators.letterStrings(41, 50).next();
        // An escape sequence within the marker, as a harness that colours its output writes it (JSON escape).
        append(log, textLine("-----BEGIN PRIVATE\\u001b[0m KEY----- " + first));
        append(log, textLine(second));
        append(log, "{\"type\":\"tool_use\",\"name\":\"read_file\",\"input\":{\"file_path\":\"" + file + "\"}}");
        append(log, textLine(third + " -----END PRIVATE KEY----- " + after));
        append(log, textLine(after));
        var pump = pump(journal, _ -> Optional.empty());

        pump.pump(task, generation, 1, new JobLog(log));

        var entries = journal.entries(task);
        var stored = String.valueOf(entries);
        assertAll("a key block whose lines are events of their own",
                () -> assertEquals(5, entries.size(), "the journal holds an entry for each line"),
                () -> assertFalse(stored.contains(first), "the line of the marker is masked"),
                () -> assertFalse(stored.contains(second), "the body between the markers is masked"),
                () -> assertFalse(stored.contains(third), "the body before the end marker is masked"),
                () -> assertEquals(SecretRedactor.REDACTED + " " + after, entries.get(3).text(),
                        "the text behind the end marker stays"),
                () -> assertEquals(after, entries.getLast().text(), "a text behind the block is unchanged"));
    }

    @Test
    @DisplayName("a key block marker split across two text blocks masks its body in the journal (PEM: contract)")
    void aKeyBlockMarkerSplitAcrossBlocksMasksTheBody(@TempDir Path base) {
        var journal = blockJournal(base, plainLocks());
        var log = base.resolve("worker.log");
        var body = Generators.letterStrings(12, 30).next();
        var after = Generators.letterStrings(4, 12).next();
        append(log, "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"-----BEGIN PRIVATE \\u001b[\"},"
                + "{\"type\":\"text\",\"text\":\"0mKEY----- " + body + " -----END PRIVATE KEY----- " + after
                + "\"}]}}");
        var pump = blockPump(journal, null);

        pump.pump(task, generation, 1, new JobLog(log));

        var texts = journal.entries(task).stream().filter(entry -> entry.kind() == ActivityEntry.Kind.TEXT)
                .map(ActivityEntry::text).toList();
        assertAll("a key block marker split across two blocks",
                () -> assertEquals(2, texts.size(), "the line gives both text entries"),
                () -> assertFalse(String.valueOf(texts).contains(body), "the body is masked in the journal"),
                () -> assertEquals(SecretRedactor.REDACTED + " " + after, texts.get(1),
                        "the text behind the end marker stays"));
    }

    @Test
    @DisplayName("a key block whose begin and end lie in two reads is masked in both (the PEM markers: contract)")
    void aKeyBlockOverTwoReadsIsMasked(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        var first = Generators.letterStrings(12, 20).next();
        var second = Generators.letterStrings(21, 30).next();
        var third = Generators.letterStrings(31, 40).next();
        var after = Generators.letterStrings(41, 50).next();
        append(log, textLine("-----BEGIN PRIVATE KEY----- " + first));
        var pump = pump(journal, _ -> Optional.empty());
        pump.pump(task, generation, 1, new JobLog(log));
        append(log, textLine(second));
        pump.pump(task, generation, 1, new JobLog(log));
        append(log, textLine(third + " -----END PRIVATE KEY----- " + after));
        append(log, textLine(after));

        pump.pump(task, generation, 1, new JobLog(log));

        var entries = journal.entries(task);
        var stored = String.valueOf(entries);
        assertAll("a key block whose lines three reads of the log hand on",
                () -> assertEquals(4, entries.size(), "the journal holds an entry for each line"),
                () -> assertFalse(stored.contains(first), "the half of the first read is masked"),
                () -> assertFalse(stored.contains(second), "the body of the second read is masked"),
                () -> assertFalse(stored.contains(third), "the half of the last read is masked"),
                () -> assertEquals(SecretRedactor.REDACTED + " " + after, entries.get(2).text(),
                        "the text behind the end marker stays"),
                () -> assertEquals(after, entries.getLast().text(), "a text behind the block is unchanged"));
    }

    @Test
    @DisplayName("a pass repeated after a failed append masks the same half of a key block (the PEM markers: contract)")
    void aRepeatedPassMasksTheSameHalf(@TempDir Path base) {
        var real = new FileLockManager(_ -> {
        });
        var failNext = new AtomicBoolean();
        LockTransaction failing = createNiceMock(LockTransaction.class);
        failing.acquire(anyObject());
        expectLastCall().andThrow(new IllegalStateException("busy")).anyTimes();
        replay(failing);
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction())
                .andAnswer(() -> failNext.getAndSet(false) ? failing : real.openTransaction()).anyTimes();
        replay(locks);
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan), locks);
        var log = base.resolve("worker.log");
        var first = Generators.letterStrings(12, 20).next();
        var second = Generators.letterStrings(21, 30).next();
        var after = Generators.letterStrings(41, 50).next();
        append(log, textLine("-----BEGIN PRIVATE KEY----- " + first));
        var pump = pump(journal, _ -> Optional.empty());
        pump.pump(task, generation, 1, new JobLog(log));
        append(log, textLine(second + " -----END PRIVATE KEY----- " + after));
        append(log, textLine(after));
        var retried = new JobLog(log);
        failNext.set(true);

        assertThrows(IllegalStateException.class, () -> pump.pump(task, generation, 1, retried),
                "the first append of the second read fails");
        pump.pump(task, generation, 1, retried);

        var entries = journal.entries(task);
        assertAll("the second read of a key block, appended by the repeated pass",
                () -> assertEquals(3, entries.size(), "the journal holds an entry for each line"),
                () -> assertFalse(String.valueOf(entries).contains(second), "the second half is masked"),
                () -> assertEquals(SecretRedactor.REDACTED + " " + after, entries.get(1).text(),
                        "the text behind the end marker stays"),
                () -> assertEquals(after, entries.getLast().text(), "the block is closed behind the line"));
    }

    @Test
    @DisplayName("matched control: a key block an attempt left open masks nothing of the next attempt (PEM: contract)")
    void anOpenKeyBlockEndsWithItsAttempt(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        var body = Generators.letterStrings(12, 20).next();
        var later = Generators.letterStrings(21, 30).next();
        append(log, textLine("-----BEGIN PRIVATE KEY----- " + body));
        var pump = pump(journal, _ -> Optional.empty());
        pump.pump(task, generation, 1, new JobLog(log));
        append(log, textLine(later));
        pump.pump(task, generation, 1, new JobLog(log));
        pump.finish(task, generation, QueueTaskRecord.AttemptEnd.CLOSED);
        append(log, textLine(later));

        pump.pump(task, generation, 2, new JobLog(log));

        var texts = journal.entries(task).stream().filter(entry -> entry.kind() == ActivityEntry.Kind.TEXT)
                .map(ActivityEntry::text).toList();
        assertAll("a block that never closes",
                () -> assertEquals(SecretRedactor.REDACTED, texts.get(1), "it masks the texts of its attempt"),
                () -> assertEquals(later, texts.getLast(), "the next attempt's text is readable"));
    }

    @Test
    @DisplayName("the text behind the end of a key block stays when a credential quote holds the end marker (contract)")
    void theTextBehindAKeyBlockStaysBesideAQuotedCredential(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        var body = Generators.letterStrings(12, 20).next();
        var after = Generators.letterStrings(21, 30).next();
        append(log, textLine("-----BEGIN PRIVATE KEY----- " + body));
        append(log, textLine("password=\"" + body + " -----END PRIVATE KEY-----\" " + after));
        var pump = pump(journal, _ -> Optional.empty());

        pump.pump(task, generation, 1, new JobLog(log));

        var entries = journal.entries(task);
        assertAll("a text that ends a key block inside a credential quote",
                () -> assertEquals(2, entries.size(), "the journal holds an entry for each line"),
                () -> assertFalse(String.valueOf(entries).contains(body), "the body of the block is masked"),
                () -> assertTrue(String.valueOf(entries.getLast().text()).endsWith(after),
                        "the text behind the block stays"));
    }

    @Test
    @DisplayName("a piece whose sink threw is fed once: the repeated pass goes on behind its line")
    void aPieceWhoseSinkThrewIsFedOnce(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        var next = Generators.letterStrings(12, 30).next();
        append(log, textLine(text));
        append(log, textLine(next));
        var refusal = Generators.letterStrings(12, 30).next();
        var pieces = EasyMock.<String>newCapture(CaptureType.ALL);
        ChatReplySink reply = createMock(ChatReplySink.class);
        reply.text(EasyMock.capture(pieces));
        expectLastCall().andThrow(new IllegalStateException(refusal)).once();
        reply.text(EasyMock.capture(pieces));
        expectLastCall().anyTimes();
        replay(reply);
        var pump = pump(journal, _ -> Optional.of(reply));
        var jobLog = new JobLog(log);

        var thrown = assertThrows(IllegalStateException.class, () -> pump.pump(task, generation, 1, jobLog),
                "the failure of the sink reaches the caller");
        var repeated = pump.pump(task, generation, 1, jobLog);

        assertAll("a pass repeated after the sink threw",
                () -> assertEquals(refusal, thrown.getMessage(), "the failure is the sink's own"),
                () -> assertEquals(1, repeated, "the repeated pass appends the line behind it"),
                () -> assertEquals(List.of(text, next), pieces.getValues(), "each piece is fed once, in its order"),
                () -> assertEquals(List.of(text, next), journal.entries(task).stream().map(ActivityEntry::text).toList(),
                        "the journal holds each line once"));
    }

    @Test
    @DisplayName("an attempt whose tail cannot be read stays open until it can")
    void anUnreadableTailKeepsTheAttemptOpen(@TempDir Path base) throws Exception {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        // A directory at the log's place: a read of it fails for a reason that may heal, unlike a missing log.
        Files.createDirectories(log);
        var pump = pump(journal);

        assertAll(
                () -> assertEquals(0, pump.pump(task, generation, 1, new JobLog(log)),
                        "an unreadable log appends nothing"),
                () -> assertFalse(pump.close(generation, new JobLog(log)).isPresent(),
                        "an unread tail writes no attempt end"),
                () -> assertTrue(journal.entries(task).isEmpty(), "no line is attributed to the task"));

        Files.delete(log);
        append(log, "{\"type\":\"assistant\",\"message\":{\"content\":\"" + text + "\"}}");
        var healed = pump.close(generation, new JobLog(log));

        assertAll(
                () -> assertTrue(healed.isPresent(), "the healed tail closes the attempt"),
                () -> assertEquals(2, journal.entries(task).size(), "the healed attempt carries its line and end"));
    }

    /** A hand-over while the log cannot be read (Model Work § Output Read While the Worker Runs). */
    @Nested
    @DisplayName("Hand-over with an unreadable log")
    class UnreadableHandover {

        private ActivityJournal journal;

        private Path log;

        private WorkerActivityPump pump;

        private String next;

        @BeforeEach
        void startTheFirstTask(@TempDir Path base) {
            journal = ActivityJournal.ofScope(base, project,
                    new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan), new FileLockManager(_ -> {
                    }));
            log = base.resolve("worker.log");
            pump = pump(journal);
            next = idOtherThan(List.of(task));
            line("first");
            assertEquals(1, pump.pump(task, generation, 1, new JobLog(log)), "the first line is the first task's");
            line("tail");
        }

        private static String idOtherThan(List<String> used) {
            var id = RuntimeGenerators.queueTaskIds().next();
            while (used.contains(id)) {
                id = RuntimeGenerators.queueTaskIds().next();
            }
            return id;
        }

        private void line(String content) {
            append(log, "{\"type\":\"assistant\",\"message\":{\"content\":\"" + content + "\"}}");
        }

        /** Takes every permission from the log: its content cannot be read, its length can. */
        private void lock() throws IOException {
            assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"),
                    "the locked log needs POSIX permissions");
            Files.setPosixFilePermissions(log, PosixFilePermissions.fromString("---------"));
            assumeFalse(Files.isReadable(log), "a privileged user reads the locked log");
        }

        private void unlock() throws IOException {
            Files.setPosixFilePermissions(log, PosixFilePermissions.fromString("rw-------"));
        }

        private List<String> texts(String queueTask) {
            return journal.entries(queueTask).stream().filter(entry -> entry.kind() == ActivityEntry.Kind.TEXT)
                    .map(ActivityEntry::text).toList();
        }

        @Test
        @DisplayName("the lines before the hand-over stay with the old task and the lines after it are the new one's")
        void theLengthAtTheHandoverSeparatesTheTasks() throws Exception {
            lock();
            assertFalse(pump.begin(next, generation, 1, new JobLog(log)), "the old tail cannot be read yet");
            assertEquals(0, pump.pump(next, generation, 1, new JobLog(log)), "a locked log appends nothing");
            unlock();
            line("reply");

            assertEquals(1, pump.pump(next, generation, 1, new JobLog(log)), "the new task gets its one line");

            assertAll("each line lies under the task that wrote it",
                    () -> assertEquals(List.of("first", "tail"), texts(task), "the old task keeps its own lines"),
                    () -> assertEquals(1, attemptEnds(journal.entries(task)).size(), "the old attempt ends once"),
                    () -> assertEquals(List.of("reply"), texts(next), "the new task starts with its first line"));
        }

        @Test
        @DisplayName("two hand-overs during one unreadable phase give each task its own lines")
        void everyHandoverKeepsItsOwnLength() throws Exception {
            var third = idOtherThan(List.of(task, next));
            lock();
            pump.begin(next, generation, 1, new JobLog(log));
            unlock();
            line("second");
            lock();
            pump.begin(third, generation, 1, new JobLog(log));
            unlock();
            line("third");

            pump.pump(third, generation, 1, new JobLog(log));

            assertAll("each of the three tasks holds its own lines",
                    () -> assertEquals(List.of("first", "tail"), texts(task), "the first task keeps its lines"),
                    () -> assertEquals(List.of("second"), texts(next), "the second task keeps its line"),
                    () -> assertEquals(1, attemptEnds(journal.entries(next)).size(), "the second attempt ends once"),
                    () -> assertEquals(List.of("third"), texts(third), "the third task keeps its line"));
        }

        @Test
        @DisplayName("a new task that closes before the log can be read keeps its lines and its end")
        void aCloseAfterTheHandoverClosesBoth() throws Exception {
            lock();
            pump.begin(next, generation, 1, new JobLog(log));
            unlock();
            line("reply");

            var end = pump.close(generation, new JobLog(log));

            assertAll("both attempts are closed with their own lines",
                    () -> assertTrue(end.isPresent(), "the close answers the end of the new task"),
                    () -> assertEquals(List.of("first", "tail"), texts(task), "the old task keeps its own lines"),
                    () -> assertEquals(1, attemptEnds(journal.entries(task)).size(), "the old attempt ends once"),
                    () -> assertEquals(List.of("reply"), texts(next), "the new task keeps its line"),
                    () -> assertEquals(1, attemptEnds(journal.entries(next)).size(), "the new attempt ends once"));
        }

        @Test
        @DisplayName("a new task whose first append is refused is still closed with its lines and its end")
        void aRefusedAppendKeepsTheNewTask() throws Exception {
            var refused = pumpServing(queueTaskId -> queueTaskId.equals(next) ? 0 : 1);
            var jobLog = new JobLog(log);
            refused.pump(task, generation, 1, jobLog);
            lock();
            refused.begin(next, generation, 1, jobLog);
            unlock();
            line("reply");

            assertThrows(TaskNotOpenException.class, () -> refused.pump(next, generation, 1, jobLog),
                    "the task that closed meanwhile refuses the append");
            refused.close(generation, jobLog);

            assertAll("the refused append loses neither the line nor the end",
                    () -> assertEquals(List.of("reply"), texts(next), "the line stays with its task"),
                    () -> assertEquals(1, attemptEnds(journal.entries(next)).size(), "the attempt ends once"));
        }

        @Test
        @DisplayName("the end of a second attempt does not count the unmatched lines of the first")
        void theUnmatchedLinesStayWithTheirAttempt() throws Exception {
            var served = new AtomicInteger(1);
            var counting = pumpServing(_ -> served.get());
            append(log, "{\"type\":\"unknown\"}");
            counting.pump(task, generation, 1, new JobLog(log));
            lock();
            served.set(2);
            counting.begin(task, generation, 2, new JobLog(log));

            var end = counting.finish(task, generation, QueueTaskRecord.AttemptEnd.CLOSED);

            assertAll("the end belongs to the second attempt alone",
                    () -> assertEquals(2, end.attempt(), "the end names the second attempt"),
                    () -> assertEquals(0, end.unmappedLines(), "the second attempt had no unmatched line"));
        }

        /** @param attempts the attempt the facts of a task name; {@code 0} for a task that is not open */
        private WorkerActivityPump pumpServing(ToIntFunction<String> attempts) {
            var mapper = new ActivityEventMapper(ActivityEventMapping.of(
                    JsonDocument.parse(EVENTS.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow(), Map.of());
            return pump(journal, mapper, ServedModelWatch.recordingNothing(), noSignals(),
                    OffTrackDetectorTest.role(Map.of()), null, attempts);
        }

        @Test
        @DisplayName("matched control: a key block the old task left open masks nothing of the task handed over (PEM)")
        void anOpenKeyBlockEndsAtTheHandover() {
            line("-----BEGIN PRIVATE KEY----- body");
            pump.pump(task, generation, 1, new JobLog(log));
            pump.offered(next, new JobLog(log));
            line("reply");

            pump.pump(next, generation, 1, new JobLog(log));

            assertAll("a block that the attempt before left open",
                    () -> assertEquals(SecretRedactor.REDACTED, texts(task).getLast(), "the old task's key is masked"),
                    () -> assertEquals(List.of("reply"), texts(next), "the new task's text is readable"));
        }

        @Test
        @DisplayName("the hand-over of a task that is never begun still ends the lines of the task before")
        void anOfferThatIsNeverBegunKeepsItsBoundary() {
            var third = idOtherThan(List.of(task, next));
            pump.offered(next, new JobLog(log));
            line("lost");
            pump.offered(third, new JobLog(log));
            line("third");

            pump.pump(third, generation, 1, new JobLog(log));

            assertAll("the lines of the task never begun lie under no other task",
                    () -> assertEquals(List.of("first", "tail"), texts(task), "the old task gets no foreign line"),
                    () -> assertEquals(List.of("third"), texts(third), "the third task gets its own line only"),
                    () -> assertTrue(journal.entries(next).isEmpty(), "no attempt is known for the second task"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            RuntimeLogMessages.WARN.WORKER_LINES_NOT_ATTRIBUTABLE.format(1, next, third)));
        }

        @Test
        @DisplayName("a close after the hand-over of a task that is never begun reads up to that hand-over")
        void aCloseHonoursAnOfferThatIsNeverBegun() {
            var third = idOtherThan(List.of(task, next));
            pump.offered(next, new JobLog(log));
            line("lost");

            pump.close(generation, new JobLog(log));
            pump.offered(third, new JobLog(log));
            line("third");
            pump.pump(third, generation, 1, new JobLog(log));

            assertAll("the close gives the old task its own lines only",
                    () -> assertEquals(List.of("first", "tail"), texts(task), "the old task gets no foreign line"),
                    () -> assertEquals(1, attemptEnds(journal.entries(task)).size(), "the old attempt ends once"),
                    () -> assertEquals(List.of("third"), texts(third), "the third task gets its own line only"));
        }

        @Test
        @DisplayName("a task nobody announced starts at the present end of the log after one that was never begun")
        void anUnannouncedTaskTakesNoForeignLine() {
            var third = idOtherThan(List.of(task, next));
            pump.offered(next, new JobLog(log));
            line("lost");
            pump.close(generation, new JobLog(log));

            pump.begin(third, generation, 1, new JobLog(log));
            line("third");
            pump.pump(third, generation, 1, new JobLog(log));

            assertEquals(List.of("third"), texts(third), "the third task gets its own line only");
        }

        @Test
        @DisplayName("a pass before the facts of a worker's first task can be read passes over no line")
        void thePassBeforeTheFirstTasksFactsKeepsItsLines() {
            var fresh = pump(journal);
            var own = log.resolveSibling("fresh.log");
            append(own, "{\"type\":\"assistant\",\"message\":{\"content\":\"start\"}}");
            fresh.offered(next, new JobLog(own));
            append(own, "{\"type\":\"assistant\",\"message\":{\"content\":\"reply\"}}");

            var closed = fresh.closePrevious(generation, new JobLog(own));
            fresh.pump(next, generation, 1, new JobLog(own));

            assertAll("the lines written before the facts were there are the first task's",
                    () -> assertTrue(closed, "no attempt lies before the first task"),
                    () -> assertEquals(List.of("start", "reply"), texts(next), "the first task has every line"));
        }

        @Test
        @DisplayName("a task that is handed over again before it is begun starts at its first hand-over")
        void aRepeatedOfferOfAWaitingTaskKeepsItsLines() {
            pump.offered(next, new JobLog(log));
            line("reply");
            pump.closePrevious(generation, new JobLog(log));
            pump.offered(next, new JobLog(log));

            pump.pump(next, generation, 1, new JobLog(log));

            assertAll("the second hand-over cuts nothing off",
                    () -> assertEquals(List.of("first", "tail"), texts(task), "the old task keeps its own lines"),
                    () -> assertEquals(1, attemptEnds(journal.entries(task)).size(), "the old attempt ends once"),
                    () -> assertEquals(List.of("reply"), texts(next), "the new task gets its first line"));
        }

        @Test
        @DisplayName("a begun task whose facts are gone keeps its lines and its end behind an unreadable tail")
        void aBegunTaskWithoutItsFactsIsClosed() throws Exception {
            lock();
            pump.begin(next, generation, 1, new JobLog(log));
            unlock();
            line("reply");

            pump.closePrevious(generation, new JobLog(log));
            pump.close(generation, new JobLog(log));

            assertAll("both attempts are closed with their own lines",
                    () -> assertEquals(List.of("first", "tail"), texts(task), "the old task keeps its own lines"),
                    () -> assertEquals(List.of("reply"), texts(next), "the new task keeps its line"),
                    () -> assertEquals(1, attemptEnds(journal.entries(next)).size(), "the new attempt ends once"));
        }

        @Test
        @DisplayName("a close decided before a hand-over leaves the attempt of the new task open")
        void aLateCloseLeavesTheNewTaskOpen() {
            var offers = pump.offers();
            pump.offered(next, new JobLog(log));
            pump.begin(next, generation, 1, new JobLog(log));

            var late = pump.close(generation, new JobLog(log), offers);
            var due = pump.close(generation, new JobLog(log), pump.offers());

            assertAll("only the close that knows the hand-over ends the attempt",
                    () -> assertTrue(late.isEmpty(), "the late close ends nothing"),
                    () -> assertTrue(due.isPresent(), "the close in time ends the attempt"),
                    () -> assertEquals(1, attemptEnds(journal.entries(next)).size(), "the new attempt ends once"));
        }

        @Test
        @DisplayName("control: a task that is handed over again keeps its attempt and its count")
        void aRepeatedOfferChangesNothing() {
            append(log, "{\"type\":\"unknown\"}");
            pump.pump(task, generation, 1, new JobLog(log));
            pump.offered(task, new JobLog(log));
            line("more");
            pump.pump(task, generation, 1, new JobLog(log));
            pump.offered(task, new JobLog(log));

            var end = pump.finish(task, generation, QueueTaskRecord.AttemptEnd.CLOSED);

            assertAll("the attempt goes on over the repeated hand-over",
                    () -> assertEquals(List.of("first", "tail", "more"), texts(task), "every line stays with the task"),
                    () -> assertEquals(1, attemptEnds(journal.entries(task)).size(), "the attempt ends once"),
                    () -> assertEquals(1, end.unmappedLines(), "the unmatched line is counted"));
        }

        @Test
        @DisplayName("control: a close after a repeated hand-over reads the task's lines to the end")
        void aCloseAfterARepeatedOfferReadsToTheEnd() {
            pump.offered(task, new JobLog(log));
            line("more");

            var end = pump.close(generation, new JobLog(log));

            assertAll("the repeated hand-over cuts nothing off",
                    () -> assertTrue(end.isPresent(), "the close answers the end of the attempt"),
                    () -> assertEquals(List.of("first", "tail", "more"), texts(task), "every line stays with the task"));
        }

        @Test
        @DisplayName("a hand-over with a length bounds the lines in doubt of the one before it")
        void aLaterLengthBoundsTheDoubt() throws Exception {
            var third = idOtherThan(List.of(task, next));
            var aside = log.resolveSibling("aside.log");
            Files.move(log, aside);
            Files.createDirectory(log);
            pump.begin(next, generation, 1, new JobLog(log));
            Files.delete(log);
            Files.move(aside, log);
            pump.offered(third, new JobLog(log));
            line("reply");

            pump.pump(third, generation, 1, new JobLog(log));

            assertAll("only the lines before the known length are in doubt",
                    () -> assertEquals(List.of("reply"), texts(third), "the third task gets its first line"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            RuntimeLogMessages.WARN.WORKER_LINES_NOT_ATTRIBUTABLE.format(1, task, next)));
        }

        @Test
        @DisplayName("without a length at the hand-over the lines in doubt are given to neither task and are named")
        void linesInDoubtAreGivenToNeither() throws Exception {
            var aside = log.resolveSibling("aside.log");
            Files.move(log, aside);
            // A directory at the log's place has neither a content nor a length of the log.
            Files.createDirectory(log);
            pump.begin(next, generation, 1, new JobLog(log));
            Files.delete(log);
            Files.move(aside, log);
            line("reply");

            assertEquals(0, pump.pump(next, generation, 1, new JobLog(log)), "a line in doubt is not appended");
            line("later");
            assertEquals(1, pump.pump(next, generation, 1, new JobLog(log)), "a later line is the new task's");

            assertAll("the lines in doubt lie under no task",
                    () -> assertEquals(List.of("first"), texts(task), "the old task gets no line in doubt"),
                    () -> assertEquals(1, attemptEnds(journal.entries(task)).size(), "the old attempt ends once"),
                    () -> assertEquals(List.of("later"), texts(next), "the new task gets no line in doubt"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            RuntimeLogMessages.WARN.WORKER_LINES_NOT_ATTRIBUTABLE.format(2, task, next)));
        }
    }

    @Test
    @DisplayName("a second finish of an attempt whose first finish threw after the append writes no second end")
    void aRetriedFinishAppendsTheEndOnce(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var failure = Generators.letterStrings(8, 24).next();
        var end = Generators.enumValues(QueueTaskRecord.AttemptEnd.class).next();
        // At the threshold of edit_churn, so the end's own append raises the signal and its report throws once
        // — after the journal committed the entry.
        seedEditChurn(journal, task, file);
        var pump = pump(journal, Map.of(), ServedModelWatch.recordingNothing(), offTrackFailingOnce(failure));

        var thrown = assertThrows(IllegalStateException.class, () -> pump.finish(task, generation, end),
                "the report of the end's signal fails");
        var endsAfterTheFailure = attemptEnds(journal.entries(task));
        var retried = pump.finish(task, generation, end);
        var ends = attemptEnds(journal.entries(task));
        var next = RuntimeGenerators.queueTaskIds().next();
        pump.finish(next, generation, end);

        assertAll(
                () -> assertEquals(failure, thrown.getMessage(), "the failure is the report's own"),
                () -> assertEquals(1, endsAfterTheFailure.size(), "the failed finish committed the end"),
                () -> assertEquals(1, ends.size(), "the retry appends no second attempt end"),
                () -> assertEquals(ends.getFirst().seq(), retried.seq(), "the retry answers the committed end"),
                () -> assertEquals(end.wireName(), retried.end(), "the answered end keeps the requested end"),
                () -> assertEquals(1, attemptEnds(journal.entries(next)).size(),
                        "the next task's finish appends its own end"));
    }

    @Test
    @DisplayName("a report that fails at the attempt end is not delivered again by a retry")
    void reportFailingAtTheAttemptEndIsNotDeliveredAgain(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var failure = Generators.letterStrings(8, 24).next();
        var end = Generators.enumValues(QueueTaskRecord.AttemptEnd.class).next();
        seedEditChurn(journal, task, file);
        WorkerProtocol protocol = createMock(WorkerProtocol.class);
        protocol.offTrack(anyObject(WorkerProtocol.OffTrackReport.class));
        expectLastCall().andThrow(new IllegalStateException(failure)).once();
        replay(protocol);
        var pump = pump(journal, Map.of(), ServedModelWatch.recordingNothing(), protocol);

        var thrown = assertThrows(IllegalStateException.class, () -> pump.finish(task, generation, end),
                "the report of the end's signal fails");
        var retried = pump.finish(task, generation, end);
        var ends = attemptEnds(journal.entries(task));

        EasyMock.verify(protocol);
        assertAll("a report that failed at the attempt end",
                () -> assertEquals(failure, thrown.getMessage(), "the failure is the report's own"),
                () -> assertEquals(1, ends.size(), "the retry appends no second attempt end"),
                () -> assertEquals(ends.getFirst().seq(), retried.seq(), "the retry answers the committed end"));
    }

    @Test
    @DisplayName("a pending report that always throws does not keep finish from appending the attempt end")
    void aPendingReportThatAlwaysThrowsStillLetsFinishAppendTheEnd(@TempDir Path base) {
        var journal = blockJournal(base, plainLocks());
        var log = base.resolve("worker.log");
        var failure = Generators.letterStrings(8, 24).next();
        seedEditChurn(journal, task, file, RoleArtifact.OffTrackSignal.EDIT_CHURN.compiledThreshold() - 1);
        append(log, "{\"message\":{\"content\":[{\"type\":\"file\",\"path\":\"" + file + "\"}]}}");
        WorkerProtocol protocol = createMock(WorkerProtocol.class);
        protocol.offTrack(anyObject(WorkerProtocol.OffTrackReport.class));
        expectLastCall().andThrow(new IllegalStateException(failure)).anyTimes();
        replay(protocol);
        var pump = blockPump(journal, _ -> Optional.empty(), null, protocol);
        var jobLog = new JobLog(log);

        assertThrows(IllegalStateException.class, () -> pump.pump(task, generation, 1, jobLog),
                "the report of the committed entry fails");
        var thrown = assertThrows(IllegalStateException.class,
                () -> pump.finish(task, generation, QueueTaskRecord.AttemptEnd.CLOSED),
                "the pending report keeps failing during finish");
        var ends = attemptEnds(journal.entries(task));

        assertAll("a finish with a pending report that keeps failing",
                () -> assertEquals(failure, thrown.getMessage(), "the pending report's failure is propagated"),
                () -> assertEquals(1, ends.size(), "the end is appended despite the failing report"),
                () -> assertEquals("closed", ends.getFirst().end(), "the end names the requested reason"));
    }

    @Test
    @DisplayName("a close after a finish that threw after the append answers the committed end and writes no second")
    void aCloseAfterAFailedFinishAppendsTheEndOnce(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = new JobLog(base.resolve("worker.log"));
        var failure = Generators.letterStrings(8, 24).next();
        var end = Generators.enumValues(QueueTaskRecord.AttemptEnd.class).next();
        // At the threshold of edit_churn, so the end's own append raises the signal and its report throws once
        // — after the journal committed the entry.
        seedEditChurn(journal, task, file);
        var pump = pump(journal, Map.of(), ServedModelWatch.recordingNothing(), offTrackFailingOnce(failure));
        pump.pump(task, generation, 1, log);

        var thrown = assertThrows(IllegalStateException.class, () -> pump.finish(task, generation, end),
                "the report of the end's signal fails");
        var closed = pump.close(generation, log);
        var ends = attemptEnds(journal.entries(task));
        var next = RuntimeGenerators.queueTaskIds().next();
        pump.finish(next, generation, end);

        assertAll(
                () -> assertEquals(failure, thrown.getMessage(), "the failure is the report's own"),
                () -> assertEquals(1, ends.size(), "the close appends no second attempt end"),
                () -> assertTrue(closed.isPresent(), "the close answers an end entry"),
                () -> assertEquals(ends.getFirst().seq(), closed.orElseThrow().seq(),
                        "the close answers the committed end"),
                () -> assertEquals(end.wireName(), closed.orElseThrow().end(),
                        "the answered end keeps the finish's end"),
                () -> assertEquals(1, attemptEnds(journal.entries(next)).size(),
                        "the next task's finish appends its own end"));
    }

    @Test
    @DisplayName("the close path keeps the closing attempt's served models readable")
    void closePathKeepsServedModelsReadable(@TempDir Path base) {
        var launch = "launch-" + Generators.letterStrings(3, 12).next();
        var fallback = "fallback-" + Generators.letterStrings(3, 12).next();
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        var watch = new ServedModelWatch(launch);
        var pump = pump(journal, Map.of("model", "/message/model"), watch);
        append(log, line(fallback));
        pump.pump(task, generation, 1, new JobLog(log));

        pump.close(generation, new JobLog(log));
        var closing = watch.served();
        var next = RuntimeGenerators.queueTaskIds().next();
        pump.pump(next, generation, 1, new JobLog(log));

        assertAll(
                () -> assertEquals(ServedModels.of(List.of(fallback)), closing,
                        "the close keeps the served models readable"),
                () -> assertEquals(ServedModels.unmeasured(), watch.served(),
                        "the next attempt starts over from the launch model"));
    }

    @Test
    @DisplayName("a retry with a different end appends its own end, not the earlier one")
    void retryWithAnotherEndAppendsItsOwn(@TempDir Path base) {
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = new JobLog(base.resolve("worker.log"));
        var failure = Generators.letterStrings(8, 24).next();
        seedEditChurn(journal, task, file);
        var pump = pump(journal, Map.of(), ServedModelWatch.recordingNothing(), offTrackFailingOnce(failure));
        pump.pump(task, generation, 1, log);

        var thrown = assertThrows(IllegalStateException.class,
                () -> pump.finish(task, generation, QueueTaskRecord.AttemptEnd.CLOSED),
                "the report of the end's signal fails");
        var retried = pump.finish(task, generation, QueueTaskRecord.AttemptEnd.DRAIN);
        var ends = attemptEnds(journal.entries(task));

        assertAll(
                () -> assertEquals(failure, thrown.getMessage(), "the failure is the report's own"),
                () -> assertEquals(2, ends.size(), "the named-other end is appended as its own"),
                () -> assertEquals("drain", retried.end(), "the retry answers its own end"),
                () -> assertEquals("drain", ends.getLast().end(), "the last end is the retry's"));
    }

    @Test
    @DisplayName("a no-model line commits no pending change, so the retried batch writes one model_differs")
    void noModelLineCommitsNoPendingChange(@TempDir Path base) {
        var launch = "launch-" + Generators.letterStrings(3, 12).next();
        var fallback = "fallback-" + Generators.letterStrings(3, 12).next();
        var real = new FileLockManager(_ -> {
        });
        LockTransaction failing = createNiceMock(LockTransaction.class);
        failing.acquire(anyObject());
        expectLastCall().andThrow(new IllegalStateException("busy")).once();
        replay(failing);
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(failing).once();
        expect(locks.openTransaction()).andDelegateTo(real).anyTimes();
        replay(locks);
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan), locks);
        var log = base.resolve("worker.log");
        var pump = pump(journal, Map.of("model", "/message/model"), new ServedModelWatch(launch));
        append(log, "{\"type\":\"unknown\"}");
        pump.pump(task, generation, 1, new JobLog(log));
        append(log, "{\"type\":\"unknown\"}");
        append(log, line(fallback));
        var retried = new JobLog(log);

        assertThrows(IllegalStateException.class, () -> pump.pump(task, generation, 1, retried),
                "the first write of the batch fails");
        pump.pump(task, generation, 1, retried);

        var models = journal.entries(task).stream()
                .filter(entry -> entry.kind() == ActivityEntry.Kind.MODEL_DIFFERS).toList();
        assertAll(
                () -> assertEquals(1, models.size(), "the retried batch writes one model_differs"),
                () -> assertEquals(fallback, models.getFirst().servedModel(),
                        "the one entry names the fallback model"));
    }

    @Test
    @DisplayName("each task through one pump records the fallback model once")
    void eachTaskRecordsTheFallbackOnce(@TempDir Path base) {
        var launch = "launch-" + Generators.letterStrings(3, 12).next();
        var fallback = "fallback-" + Generators.letterStrings(3, 12).next();
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        var pump = pump(journal, Map.of("model", "/message/model"), new ServedModelWatch(launch));
        var next = RuntimeGenerators.queueTaskIds().next();

        append(log, line(fallback));
        pump.pump(task, generation, 1, new JobLog(log));
        pump.pump(next, generation, 1, new JobLog(log));
        append(log, line(fallback));
        pump.pump(next, generation, 1, new JobLog(log));

        assertAll(
                () -> assertEquals(1, journal.entries(task).stream()
                                .filter(entry -> entry.kind() == ActivityEntry.Kind.MODEL_DIFFERS).count(),
                        "the first task records the fallback once"),
                () -> assertEquals(1, journal.entries(next).stream()
                                .filter(entry -> entry.kind() == ActivityEntry.Kind.MODEL_DIFFERS).count(),
                        "the second task records the fallback again"));
    }

    @Test
    @DisplayName("the closing attempt's served models stay readable until the next attempt begins")
    void closingAttemptServedModelsStayReadable(@TempDir Path base) {
        var launch = "launch-" + Generators.letterStrings(3, 12).next();
        var fallback = "fallback-" + Generators.letterStrings(3, 12).next();
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan),
                new FileLockManager(_ -> {
                }));
        var log = base.resolve("worker.log");
        var watch = new ServedModelWatch(launch);
        var pump = pump(journal, Map.of("model", "/message/model"), watch);
        append(log, line(fallback));
        pump.pump(task, generation, 1, new JobLog(log));

        pump.finish(task, generation, QueueTaskRecord.AttemptEnd.CLOSED);
        var closing = watch.served();
        var next = RuntimeGenerators.queueTaskIds().next();
        pump.pump(next, generation, 1, new JobLog(log));
        var afterRestart = watch.served();

        assertAll(
                () -> assertEquals(ServedModels.of(List.of(fallback)), closing,
                        "the closing attempt's served models are readable"),
                () -> assertEquals(ServedModels.unmeasured(), afterRestart,
                        "the next attempt starts over from the launch model"));
    }

    @Test
    @DisplayName("a release that throws after the end was written still appends one attempt end")
    void aReleaseFailureAfterTheEndAppendsOneEnd(@TempDir Path base) {
        var closes = new AtomicInteger();
        LockTransaction transaction = createNiceMock(LockTransaction.class);
        transaction.close();
        expectLastCall().andAnswer(() -> {
            if (closes.getAndIncrement() == 0) {
                throw new IllegalStateException("unlock failed");
            }
            return null;
        }).anyTimes();
        replay(transaction);
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(transaction).anyTimes();
        replay(locks);
        var journal = ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan), locks);
        var pump = pump(journal, Map.of(), ServedModelWatch.recordingNothing());
        var end = QueueTaskRecord.AttemptEnd.CLOSED;

        var thrown = assertThrows(IllegalStateException.class, () -> pump.finish(task, generation, end),
                "the release failure reaches the caller");
        var retried = pump.finish(task, generation, end);

        assertAll(
                () -> assertEquals("unlock failed", thrown.getMessage(), "the failure is the release's"),
                () -> assertEquals(1, attemptEnds(journal.entries(task)).size(),
                        "the failed release wrote one end"),
                () -> assertEquals(1, journal.entries(task).stream()
                                .filter(entry -> entry.kind() == ActivityEntry.Kind.ATTEMPT_END
                                        && entry.attempt() == 1).count(),
                        "the retry appends no second end"),
                () -> assertEquals(journal.entries(task).getLast().seq(), retried.seq(),
                        "the retry answers the committed end"));
    }

    private static final String BLOCK_EVENTS = """
            {
              "kind_pointer": "/type",
              "blocks": { "pointer": "/message/content", "kind_pointer": "/type" },
              "kinds": {
                "text": { "match": ["text"], "text": "/text" },
                "tool_call": { "match": ["tool_use"], "tool": "/name", "target": ["/input/path"], "call_id": "/id" },
                "tool_result": { "match": ["tool_result"], "size": "/size", "is_error": "/failed", "call_id": "/id" },
                "file_changed": { "match": ["file"], "path": "/path" },
                "turn": { "match": ["result"], "stop_reason": "/stop_reason" }
              }
            }
            """;

    private static ActivityEventMapper blockMapper() {
        return new ActivityEventMapper(ActivityEventMapping.of(
                        JsonDocument.parse(BLOCK_EVENTS.getBytes(StandardCharsets.UTF_8), "events")).orElseThrow(),
                Map.of());
    }

    private static WorkerActivityPump blockPump(ActivityJournal journal, WorkerActivityPump.ReplyFeed replies,
            @Nullable FileChangeObserver observer) {
        return blockPump(journal, replies, observer, noSignals());
    }

    private static WorkerActivityPump blockPump(ActivityJournal journal, WorkerActivityPump.ReplyFeed replies,
            @Nullable FileChangeObserver observer, WorkerProtocol protocol) {
        var role = OffTrackDetectorTest.role(Map.of());
        var recorder = new ActivityRecorder(journal,
                queueTaskId -> facts(1, role), protocol, new OffTrackDetector(), InstantSource.fixed(AT));
        return new WorkerActivityPump(blockMapper(), recorder, ServedModelWatch.recordingNothing(), observer, replies);
    }

    private static WorkerActivityPump blockPump(ActivityJournal journal, FileChangeObserver observer) {
        return blockPump(journal, _ -> Optional.empty(), observer);
    }

    private ActivityJournal blockJournal(Path base, LockManager locks) {
        return ActivityJournal.ofScope(base, project,
                new QueueTaskRecord.Scope(QueueTaskRecord.ScopeType.PLAN, plan), locks);
    }

    private static LockManager plainLocks() {
        return new FileLockManager(_ -> {
        });
    }

    @Test
    @DisplayName("a line of several blocks appends its entries in the order of the line")
    void lineOfSeveralBlocksAppendsInOrder(@TempDir Path base) {
        var journal = blockJournal(base, plainLocks());
        var log = base.resolve("worker.log");
        append(log, "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"" + text
                + "\"},{\"type\":\"tool_use\",\"id\":\"c1\",\"name\":\"read_file\",\"input\":{\"path\":\""
                + file + "\"}},{\"type\":\"tool_result\",\"id\":\"c1\",\"size\":7,\"failed\":false}]}}");
        var pump = blockPump(journal, null);

        pump.pump(task, generation, 1, new JobLog(log));

        var entries = journal.entries(task);
        assertAll("the entries of one line",
                () -> assertEquals(3, entries.size(), "the line gives three entries"),
                () -> assertEquals(List.of(ActivityEntry.Kind.TEXT, ActivityEntry.Kind.TOOL_CALL,
                                ActivityEntry.Kind.TOOL_RESULT), entries.stream().map(ActivityEntry::kind).toList(),
                        "the entries stand in the order of the blocks"),
                () -> assertEquals(text, entries.getFirst().text(), "the text block is journaled"),
                () -> assertEquals("read_file", entries.get(1).tool().name(), "the tool call is journaled"),
                () -> assertEquals(file, entries.get(1).tool().target(), "the tool target is journaled"),
                () -> assertEquals("c1", entries.get(1).callId(), "the call keeps its id"),
                () -> assertEquals(7, entries.get(2).result().bytes(), "the result keeps its size"),
                () -> assertEquals("c1", entries.get(2).callId(), "the result keeps the call id"));
    }

    @Test
    @DisplayName("an append that fails in the middle of a line resumes behind the last entry written")
    void failedMidLineAppendResumesBehindTheLastEntry(@TempDir Path base) {
        var real = plainLocks();
        var opens = new AtomicInteger();
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andAnswer(() -> {
            if (opens.getAndIncrement() == 1) {
                throw new IllegalStateException("busy");
            }
            return real.openTransaction();
        }).anyTimes();
        replay(locks);
        var journal = blockJournal(base, locks);
        var log = base.resolve("worker.log");
        append(log, "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"" + text
                + "\"},{\"type\":\"tool_use\",\"id\":\"c1\",\"name\":\"read_file\",\"input\":{\"path\":\""
                + file + "\"}},{\"type\":\"tool_result\",\"id\":\"c1\",\"size\":7,\"failed\":false}]}}");
        var pump = blockPump(journal, _ -> Optional.empty(), null);
        var jobLog = new JobLog(log);

        assertThrows(IllegalStateException.class, () -> pump.pump(task, generation, 1, jobLog),
                "the second entry of the line fails to append");
        pump.pump(task, generation, 1, jobLog);

        var entries = journal.entries(task);
        assertAll("the retried line",
                () -> assertEquals(3, entries.size(), "none of the entries stands twice"),
                () -> assertEquals(List.of(ActivityEntry.Kind.TEXT, ActivityEntry.Kind.TOOL_CALL,
                                ActivityEntry.Kind.TOOL_RESULT), entries.stream().map(ActivityEntry::kind).toList(),
                        "the entries keep the order of the line"),
                () -> assertEquals(text, entries.getFirst().text(), "the first entry was written once"));
    }

    @Test
    @DisplayName("the reply of a chat gets each text once and the steps of its line in order")
    void replyGetsEachTextOnce(@TempDir Path base) {
        var journal = blockJournal(base, plainLocks());
        var log = base.resolve("worker.log");
        var second = Generators.letterStrings(1, 30).next();
        append(log, "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"" + text
                + "\"},{\"type\":\"tool_use\",\"name\":\"read_file\",\"input\":{}},{\"type\":\"text\",\"text\":\""
                + second + "\"}]}}");
        var pieces = EasyMock.<String>newCapture(CaptureType.ALL);
        ChatReplySink reply = createMock(ChatReplySink.class);
        reply.text(EasyMock.capture(pieces));
        expectLastCall().once();
        reply.step(ActivityEntry.Kind.TOOL_CALL);
        expectLastCall().once();
        replay(reply);
        var pump = blockPump(journal, _ -> Optional.of(reply), null);

        pump.pump(task, generation, 1, new JobLog(log));

        assertAll("the reply of a line of blocks",
                () -> assertEquals(List.of(text + "\n" + second), pieces.getValues(),
                        "the texts of the blocks are joined and fed once, kept apart"),
                () -> EasyMock.verify(reply));
    }

    @Test
    @DisplayName("a label at the start of the second text block reaches the reply masked (blocks: contract)")
    void replyMaskOfBlocksApartMasksTheLabel(@TempDir Path base) {
        var journal = blockJournal(base, plainLocks());
        var log = base.resolve("worker.log");
        var secret = Generators.letterStrings(12, 20).next();
        append(log, "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"done\"},"
                + "{\"type\":\"text\",\"text\":\"password=" + secret + "\"}]}}");
        var pieces = EasyMock.<String>newCapture(CaptureType.ALL);
        ChatReplySink reply = createMock(ChatReplySink.class);
        reply.text(EasyMock.capture(pieces));
        expectLastCall().once();
        replay(reply);
        var pump = blockPump(journal, _ -> Optional.of(reply), null);

        pump.pump(task, generation, 1, new JobLog(log));

        var piece = pieces.getValues().getFirst();
        assertAll("the reply text with blocks kept apart",
                () -> assertEquals("done\npassword=" + SecretRedactor.REDACTED, piece,
                        "the blocks are kept apart in the reply text and the label is masked"),
                () -> EasyMock.verify(reply));
    }

    @Test
    @DisplayName("a credential split across two text blocks reaches the reply and journal masked")
    void replyAndJournalMaskASplitCredential(@TempDir Path base) {
        var journal = blockJournal(base, plainLocks());
        var log = base.resolve("worker.log");
        var secret = Generators.letterStrings(12, 20).next();
        append(log, "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"pass\"},"
                + "{\"type\":\"text\",\"text\":\"word=" + secret + "\"}]}}");
        var pieces = EasyMock.<String>newCapture(CaptureType.ALL);
        ChatReplySink reply = createMock(ChatReplySink.class);
        reply.text(EasyMock.capture(pieces));
        expectLastCall().once();
        replay(reply);
        var pump = blockPump(journal, _ -> Optional.of(reply), null);

        pump.pump(task, generation, 1, new JobLog(log));

        var piece = pieces.getValues().getFirst();
        var entries = journal.entries(task);
        assertAll("a split credential over two blocks",
                () -> assertEquals("pass\nword=" + SecretRedactor.REDACTED, piece,
                        "the reply text masks the value before the block line end"),
                () -> assertFalse(piece.contains(secret), "the reply text carries no secret"),
                () -> assertFalse(String.valueOf(entries).contains(secret), "the journal holds no secret"),
                () -> EasyMock.verify(reply));
    }

    @Test
    @DisplayName("a key block marker split across two blocks leaves the next text masked")
    void splitKeyBlockMarkerKeepsContinuationMasked(@TempDir Path base) {
        var journal = blockJournal(base, plainLocks());
        var log = base.resolve("worker.log");
        var body = Generators.letterStrings(12, 30).next();
        append(log, "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"-----BEGIN PRIVATE \"},"
                + "{\"type\":\"text\",\"text\":\"KEY----- \"}]}}");
        append(log, "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"" + body + "\"}]}}");
        var pump = blockPump(journal, null);

        pump.pump(task, generation, 1, new JobLog(log));

        var entries = journal.entries(task);
        assertAll("the split begin marker leaves the block open",
                () -> assertEquals(3, entries.size(), "both blocks and the next text are entries"),
                () -> assertEquals(SecretRedactor.REDACTED, entries.getLast().text(),
                        "the text of the next line is masked behind the split marker"),
                () -> assertFalse(String.valueOf(entries).contains(body), "the journal holds no body"));
    }

    @Test
    @DisplayName("a lock close failure after the write does not repeat the entry on the retry")
    void lockCleanupFailureAfterCommitDoesNotRepeatTheEntry(@TempDir Path base) {
        LockTransaction first = createNiceMock(LockTransaction.class);
        LockTransaction second = createNiceMock(LockTransaction.class);
        second.close();
        expectLastCall().andThrow(new UncheckedIOException(new IOException("close failed"))).once();
        replay(first, second);
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(first).once();
        expect(locks.openTransaction()).andReturn(second).once();
        replay(locks);
        var journal = blockJournal(base, locks);
        var log = base.resolve("worker.log");
        append(log, "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"" + text
                + "\"},{\"type\":\"tool_use\",\"name\":\"read_file\",\"input\":{}}]}}");
        var pump = blockPump(journal, null);
        var jobLog = new JobLog(log);

        assertThrows(UncheckedIOException.class, () -> pump.pump(task, generation, 1, jobLog),
                "the lock cleanup of the second entry fails after its write");
        pump.pump(task, generation, 1, jobLog);

        var entries = journal.entries(task);
        assertAll("the retry after a lock cleanup failure",
                () -> assertEquals(2, entries.size(), "the journal holds no repeated entry"),
                () -> assertEquals(List.of(ActivityEntry.Kind.TEXT, ActivityEntry.Kind.TOOL_CALL),
                        entries.stream().map(ActivityEntry::kind).toList(),
                        "the entries keep the order of the line"));
    }

    @Test
    @DisplayName("a signal detected before lock cleanup failed is delivered on the retry")
    void signalBeforeLockCleanupFailureIsDeliveredOnRetry(@TempDir Path base) {
        var real = new FileLockManager(_ -> {
        });
        var threshold = RoleArtifact.OffTrackSignal.EDIT_CHURN.compiledThreshold();
        LockTransaction closeFailing = createNiceMock(LockTransaction.class);
        closeFailing.close();
        expectLastCall().andThrow(new UncheckedIOException(new IOException("close failed"))).once();
        replay(closeFailing);
        var opens = new AtomicInteger();
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andAnswer(() -> opens.incrementAndGet() == threshold
                ? closeFailing : real.openTransaction()).anyTimes();
        replay(locks);
        var journal = blockJournal(base, locks);
        seedEditChurn(journal, task, file, threshold - 1);
        var log = base.resolve("worker.log");
        append(log, "{\"message\":{\"content\":[{\"type\":\"file\",\"path\":\"" + file + "\"}]}}");
        var reports = new AtomicReference<WorkerProtocol.OffTrackReport>();
        var reportFailure = Generators.letterStrings(8, 24).next();
        WorkerProtocol protocol = createMock(WorkerProtocol.class);
        protocol.offTrack(anyObject(WorkerProtocol.OffTrackReport.class));
        expectLastCall().andThrow(new IllegalStateException(reportFailure)).once();
        protocol.offTrack(anyObject(WorkerProtocol.OffTrackReport.class));
        expectLastCall().andAnswer(() -> {
            reports.set((WorkerProtocol.OffTrackReport) EasyMock.getCurrentArguments()[0]);
            return null;
        }).once();
        replay(protocol);
        var pump = blockPump(journal, _ -> Optional.empty(), null, protocol);
        var jobLog = new JobLog(log);

        assertThrows(UncheckedIOException.class, () -> pump.pump(task, generation, 1, jobLog),
                "the lock cleanup of the file entry fails after the write");
        pump.pump(task, generation, 1, jobLog);
        pump.pump(task, generation, 1, jobLog);

        var harness = journal.entries(task).stream()
                .filter(entry -> entry.source() == ActivityEntry.Source.HARNESS).toList();
        assertAll("the signal of the committed entry",
                () -> assertNotNull(reports.get(), "the signal is delivered on the later retry"),
                () -> assertEquals("edit_churn", reports.get().signal(), "the signal is the one detected"),
                () -> assertEquals(1, harness.size(), "the retry appends no second entry"));
    }

    @Test
    @DisplayName("a pending report that always throws does not keep the pump from reading the next line")
    void aPendingReportThatAlwaysThrowsDoesNotKeepThePumpFromReading(@TempDir Path base) {
        var journal = blockJournal(base, plainLocks());
        var log = base.resolve("worker.log");
        var failure = Generators.letterStrings(8, 24).next();
        seedEditChurn(journal, task, file, RoleArtifact.OffTrackSignal.EDIT_CHURN.compiledThreshold() - 1);
        append(log, "{\"message\":{\"content\":[{\"type\":\"file\",\"path\":\"" + file + "\"}]}}");
        WorkerProtocol protocol = createMock(WorkerProtocol.class);
        protocol.offTrack(anyObject(WorkerProtocol.OffTrackReport.class));
        expectLastCall().andThrow(new IllegalStateException(failure)).anyTimes();
        replay(protocol);
        var pump = blockPump(journal, _ -> Optional.empty(), null, protocol);
        var jobLog = new JobLog(log);

        assertThrows(IllegalStateException.class, () -> pump.pump(task, generation, 1, jobLog),
                "the report of the committed entry fails");
        append(log, "not json");
        var appended = pump.pump(task, generation, 1, jobLog);

        assertAll("a pending report that keeps failing",
                () -> assertEquals(0, appended, "the unmapped line appends no entry"),
                () -> assertEquals(1, pump.unmappedLines(), "the next line is read and counted"));
    }

    @Test
    @DisplayName("a retried batch does not re-register a later line's path before its take")
    void retriedBatchDoesNotReregisterLaterLinesPath(@TempDir Path base) {
        var real = new FileLockManager(_ -> {
        });
        var opens = new AtomicInteger();
        LockTransaction failing = createNiceMock(LockTransaction.class);
        failing.acquire(anyObject());
        expectLastCall().andThrow(new IllegalStateException("busy")).once();
        replay(failing);
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction())
                .andAnswer(() -> opens.getAndIncrement() == 2 ? failing : real.openTransaction()).anyTimes();
        replay(locks);
        var journal = blockJournal(base, locks);
        var digestCalls = new AtomicInteger();
        WorkTreeStatus status = createNiceMock(WorkTreeStatus.class);
        expect(status.porcelainLines()).andStubReturn(Optional.of(List.of(" M " + file)));
        expect(status.digest(file)).andStubAnswer(() -> Optional.of("d" + digestCalls.incrementAndGet()));
        replay(status);
        var observer = new FileChangeObserver(status);
        var log = base.resolve("worker.log");
        append(log, "{\"message\":{\"content\":[{\"type\":\"tool_result\",\"id\":\"c1\",\"size\":7,"
                + "\"failed\":false}]}}");
        append(log, "{\"message\":{\"content\":[{\"type\":\"file\",\"path\":\"" + file
                + "\"},{\"type\":\"tool_result\",\"id\":\"c2\",\"size\":8,\"failed\":false}]}}");
        var pump = blockPump(journal, observer);
        var jobLog = new JobLog(log);

        assertThrows(IllegalStateException.class, () -> pump.pump(task, generation, 1, jobLog),
                "the second line fails between its two entries");
        pump.pump(task, generation, 1, jobLog);

        var runtime = journal.entries(task).stream()
                .filter(entry -> entry.source() == ActivityEntry.Source.RUNTIME).toList();
        var harness = journal.entries(task).stream()
                .filter(entry -> entry.source() == ActivityEntry.Source.HARNESS).toList();
        assertAll("the retried batch observation",
                () -> assertEquals(1, runtime.size(), "the later write to the path is observed"),
                () -> assertEquals(ActivityEntry.Kind.FILE_CHANGED, runtime.getFirst().kind(),
                        "the runtime entry records the changed file"),
                () -> assertEquals(List.of(ActivityEntry.Kind.TOOL_RESULT, ActivityEntry.Kind.FILE_CHANGED,
                                ActivityEntry.Kind.TOOL_RESULT), harness.stream().map(ActivityEntry::kind).toList(),
                        "the harness entries keep their order"));
    }

    @Test
    @DisplayName("a retried batch does not re-register the paths of a line whose take ran")
    void retriedBatchDoesNotReregisterCommittedLinesPaths(@TempDir Path base) {
        var real = new FileLockManager(_ -> {
        });
        var opens = new AtomicInteger();
        LockTransaction failing = createNiceMock(LockTransaction.class);
        failing.acquire(anyObject());
        expectLastCall().andThrow(new IllegalStateException("busy")).once();
        replay(failing);
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction())
                .andAnswer(() -> opens.getAndIncrement() == 3 ? failing : real.openTransaction()).anyTimes();
        replay(locks);
        var journal = blockJournal(base, locks);
        var digestCalls = new AtomicInteger();
        WorkTreeStatus status = createNiceMock(WorkTreeStatus.class);
        expect(status.porcelainLines()).andStubReturn(Optional.of(List.of(" M " + file)));
        expect(status.digest(file)).andStubAnswer(() -> Optional.of("d" + digestCalls.incrementAndGet()));
        replay(status);
        var observer = new FileChangeObserver(status);
        var log = base.resolve("worker.log");
        append(log, "{\"message\":{\"content\":[{\"type\":\"tool_result\",\"id\":\"c1\",\"size\":7,"
                + "\"failed\":false},{\"type\":\"file\",\"path\":\"" + file + "\"}]}}");
        append(log, "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"" + text
                + "\"},{\"type\":\"tool_result\",\"id\":\"c2\",\"size\":8,\"failed\":false}]}}");
        var pump = blockPump(journal, observer);
        var jobLog = new JobLog(log);

        assertThrows(IllegalStateException.class, () -> pump.pump(task, generation, 1, jobLog),
                "the second line fails between its two entries");
        pump.pump(task, generation, 1, jobLog);

        var paths = journal.entries(task).stream().map(ActivityEntry::path).filter(file::equals).toList();
        var runtime = journal.entries(task).stream()
                .filter(entry -> entry.source() == ActivityEntry.Source.RUNTIME).toList();
        assertAll("the retried batch observation",
                () -> assertEquals(2, paths.size(), "the harness entry and the runtime entry both stand"),
                () -> assertEquals(1, runtime.size(), "the second write to the path is observed"),
                () -> assertEquals(ActivityEntry.Kind.FILE_CHANGED, runtime.getFirst().kind(),
                        "the runtime entry records the changed file"));
    }

    @Test
    @DisplayName("an off-track report after the commit does not repeat the entry on the retry")
    void reportThrowingAfterCommitDoesNotRepeatTheEntry(@TempDir Path base) {
        var journal = blockJournal(base, plainLocks());
        var log = base.resolve("worker.log");
        var failure = Generators.letterStrings(8, 24).next();
        seedEditChurn(journal, task, file);
        append(log, "{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"" + text
                + "\"},{\"type\":\"file\",\"path\":\"" + file + "\"}]}}");
        var pump = blockPump(journal, _ -> Optional.empty(), null, offTrackFailingOnce(failure));
        var jobLog = new JobLog(log);

        var thrown = assertThrows(IllegalStateException.class, () -> pump.pump(task, generation, 1, jobLog),
                "the report of the second entry fails after the commit");
        pump.pump(task, generation, 1, jobLog);

        var harness = journal.entries(task).stream()
                .filter(entry -> entry.source() == ActivityEntry.Source.HARNESS).toList();
        assertAll("the retried line after a failed report",
                () -> assertEquals(failure, thrown.getMessage(), "the failure is the report's own"),
                () -> assertEquals(List.of(ActivityEntry.Kind.TEXT, ActivityEntry.Kind.FILE_CHANGED),
                        harness.stream().map(ActivityEntry::kind).toList(),
                        "each entry of the line stands once"),
                () -> assertEquals(2, harness.size(), "no entry is appended twice after the report failed"));
    }

    @Test
    @DisplayName("a key block opened past the entry bound still masks the following line")
    void keyBlockOpenedPastTheEntryBoundStillMasks(@TempDir Path base) {
        var journal = blockJournal(base, plainLocks());
        var log = base.resolve("worker.log");
        var body = Generators.letterStrings(12, 30).next();
        var blocks = new StringBuilder("{\"message\":{\"content\":[");
        for (var index = 0; index < ActivityEventMapper.MAX_ENTRIES_PER_LINE; index++) {
            blocks.append(index > 0 ? "," : "")
                    .append("{\"type\":\"tool_use\",\"name\":\"t").append(index).append("\",\"input\":{}}");
        }
        blocks.append(",{\"type\":\"text\",\"text\":\"-----BEGIN PRIVATE KEY----- ").append(body).append("\"}]}}");
        append(log, blocks.toString());
        append(log, "{\"type\":\"text\",\"text\":\"" + body + "\"}");
        var pump = blockPump(journal, null);

        pump.pump(task, generation, 1, new JobLog(log));

        var stored = String.valueOf(journal.entries(task));
        assertFalse(stored.contains(body), "the body behind a dropped begin marker is masked");
    }

    @Test
    @DisplayName("a reply gets the line text even when the entry bound drops every text entry")
    void replyGetsTheTextBehindTheEntryBound(@TempDir Path base) {
        var journal = blockJournal(base, plainLocks());
        var log = base.resolve("worker.log");
        var blocks = new StringBuilder("{\"message\":{\"content\":[");
        for (var index = 0; index < ActivityEventMapper.MAX_ENTRIES_PER_LINE; index++) {
            blocks.append(index > 0 ? "," : "")
                    .append("{\"type\":\"tool_use\",\"name\":\"t").append(index).append("\",\"input\":{}}");
        }
        blocks.append(",{\"type\":\"text\",\"text\":\"").append(text).append("\"}]}}");
        append(log, blocks.toString());
        var pieces = EasyMock.<String>newCapture(CaptureType.ALL);
        ChatReplySink reply = createMock(ChatReplySink.class);
        reply.text(EasyMock.capture(pieces));
        expectLastCall().once();
        reply.step(anyObject(ActivityEntry.Kind.class));
        expectLastCall().times(ActivityEventMapper.MAX_ENTRIES_PER_LINE);
        replay(reply);
        var pump = blockPump(journal, _ -> Optional.of(reply), null);

        pump.pump(task, generation, 1, new JobLog(log));

        assertAll("the reply of a line whose text entry was dropped",
                () -> assertEquals(List.of(text), pieces.getValues(), "the whole text is fed once"),
                () -> EasyMock.verify(reply));
    }

    @Test
    @DisplayName("a line counts as unmapped only when its blocks gave no entry")
    void unmappedOnlyWhenTheLineGaveNothing(@TempDir Path base) {
        var journal = blockJournal(base, plainLocks());
        var log = base.resolve("worker.log");
        append(log, "{\"message\":{\"content\":[{\"type\":\"tool_use\",\"input\":{}},{\"type\":\"text\",\"text\":\""
                + text + "\"}]}}");
        append(log, "{\"message\":{\"content\":[{\"type\":\"unknown\"}]}}");
        var pump = blockPump(journal, null);

        pump.pump(task, generation, 1, new JobLog(log));

        assertAll(
                () -> assertEquals(1, pump.unmappedLines(), "only the line that gave nothing is counted"),
                () -> assertEquals(1, journal.entries(task).size(), "the line with a block gives its entry"));
    }
}
