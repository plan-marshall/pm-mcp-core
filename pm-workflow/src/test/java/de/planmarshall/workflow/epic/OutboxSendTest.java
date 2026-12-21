/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeaderCodec;
import de.planmarshall.core.store.EpicInbox;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.MessageEvent;
import de.planmarshall.core.store.MessageLog;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.epic.OutboxSend.Refused;
import de.planmarshall.workflow.epic.OutboxSend.Sent;
import org.jspecify.annotations.Nullable;

/**
 * The plan-scope outbox link: a message into the inbox of the epic the plan's {@code origin.epic_id} names, offered only
 * under the {@code orchestrated} linkage; the validation of kind, summary and body; the refusal of a text holding a
 * hidden character with nothing written; and two sends of one plan yielding two distinct message ids.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Outbox send")
class OutboxSendTest {

    private static final Instant AT = Instant.parse("2026-12-13T08:00:00Z");

    @TempDir
    Path base;

    private String project;
    private String epicId;
    private String planId;
    private Path activeRoot;
    private Path archivedRoot;
    private ProjectStore store;
    private LockManager locks;
    private AuditSink auditSink;
    private OutboxSend outbox;

    @BeforeEach
    void createOutbox() throws IOException {
        project = CoreGenerators.lowerCaseWords(4, 12).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(4, 12).next();
        planId = "plan-" + CoreGenerators.lowerCaseWords(4, 12).next();
        activeRoot = base.resolve(".marshall").resolve("epics");
        archivedRoot = base.resolve(".marshall").resolve("archived-epics");
        Files.createDirectories(activeRoot);
        Files.createDirectories(archivedRoot);
        store = new ProjectStore(base, project);
        LockTransaction transaction = createNiceMock(LockTransaction.class);
        expect(transaction.holds(anyObject())).andReturn(true).anyTimes();
        replay(transaction);
        LockManager mockedLocks = createNiceMock(LockManager.class);
        expect(mockedLocks.openTransaction()).andReturn(transaction).anyTimes();
        replay(mockedLocks);
        locks = mockedLocks;
        auditSink = createNiceMock(AuditSink.class);
        replay(auditSink);
        outbox = new OutboxSend(store, activeRoot, archivedRoot, locks, auditSink,
                Clock.fixed(AT, ZoneOffset.UTC));
    }

    private Path epicDirectory() {
        return activeRoot.resolve(epicId);
    }

    private Path inboxFile() {
        return epicDirectory().resolve("inbox.jsonl");
    }

    private void writeEpicHeader(Path root, String directoryName, String id, EpicHeader.Lifecycle lifecycle)
            throws IOException {
        var directory = root.resolve(directoryName);
        Files.createDirectories(directory);
        Files.write(directory.resolve("epic.json"), EpicHeaderCodec.write(EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(id)
                .title("epic " + id)
                .createdAt(AT)
                .sources(List.of())
                .workstreams(List.of())
                .parallelizationScope(1)
                .autoStart(false)
                .overlapMaxFiles(0)
                .lifecycle(lifecycle)
                .terminalReason(lifecycle == EpicHeader.Lifecycle.TERMINAL ? EpicHeader.TerminalReason.COMPLETED
                        : null)
                .build()));
    }

    private void writePlanStatus(@Nullable String originEpicId) throws IOException {
        var file = new WorkflowStatusStore(store.planScope(planId)).store();
        Files.createDirectories(file.getParent());
        Files.write(file, WorkflowStatusCodec.write(WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(planId)
                .phase("phase-5-execute")
                .state("execute.run")
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .createdAt(AT)
                .phaseEnteredAt(AT)
                .updatedAt(AT)
                .retained(originEpicId == null ? Map.of()
                        : Map.of("origin", "{\"epic_id\":\"" + originEpicId + "\"}"))
                .build()));
    }

    private MessageLog.Fold inbox() {
        return new EpicInbox(epicDirectory(), LockKey.epic(base, project, epicId), locks).fold();
    }

    @Test
    @DisplayName("a message is appended to the epic's inbox with the plan as its sender")
    void sendsIntoTheInbox() throws Exception {
        writeEpicHeader(activeRoot, epicId, epicId, EpicHeader.Lifecycle.ACTIVE);
        writePlanStatus(epicId);

        var result = outbox.send(planId, "blocker_report", "the plan is blocked", "the body");

        var sent = assertInstanceOf(Sent.class, result, "the outbox message is sent");
        var fold = inbox();
        assertAll("the sent message",
                () -> assertEquals(1, fold.messages().size(), "the inbox holds one message"),
                () -> assertEquals(sent.messageId(), fold.messages().getFirst().messageId(),
                        "the returned id is the stored one"),
                () -> assertEquals(MessageEvent.Scope.PLAN,
                        fold.messages().getFirst().events().getFirst().sender().scope(),
                        "the sender's scope is the plan"),
                () -> assertEquals(planId, fold.messages().getFirst().events().getFirst().sender().id(),
                        "the sender is the sending plan"),
                () -> assertEquals("blocker_report", fold.messages().getFirst().events().getFirst().kind().wireName(),
                        "the kind is the sent one"));
    }

    @Test
    @DisplayName("two sends of one plan yield two distinct message ids, also over a new instance")
    void distinctIds() throws Exception {
        writeEpicHeader(activeRoot, epicId, epicId, EpicHeader.Lifecycle.ACTIVE);
        writePlanStatus(epicId);

        var first = assertInstanceOf(Sent.class, outbox.send(planId, "process_finding", "a", "b"),
                "the first message is sent");
        var second = assertInstanceOf(Sent.class, outbox.send(planId, "process_finding", "c", "d"),
                "the second message is sent");
        var restarted = assertInstanceOf(Sent.class, new OutboxSend(store, activeRoot, archivedRoot, locks, auditSink,
                Clock.fixed(AT, ZoneOffset.UTC)).send(planId, "process_finding", "e", "f"),
                "the restarted instance sends");

        assertAll("the distinct ids",
                () -> assertNotEquals(first.messageId(), second.messageId(), "the first two ids differ"),
                () -> assertNotEquals(second.messageId(), restarted.messageId(), "the restarted send differs too"),
                () -> assertEquals(3, inbox().messages().size(), "the inbox holds three message events"));
    }

    @Test
    @DisplayName("a hidden character in the summary or the body is refused and nothing is written")
    void hiddenCharactersRefused() throws Exception {
        writeEpicHeader(activeRoot, epicId, epicId, EpicHeader.Lifecycle.ACTIVE);
        writePlanStatus(epicId);

        var inSummary = assertInstanceOf(Refused.class,
                outbox.send(planId, "blocker_report", "a zero width\u200Bspace", "a body"),
                "the summary holds a hidden character");
        var inBody = assertInstanceOf(Refused.class,
                outbox.send(planId, "blocker_report", "a summary", "a right to left\u202Eoverride"),
                "the body holds a hidden character");
        var refusedNothingWritten = !Files.exists(inboxFile());
        var controlSummary = assertInstanceOf(Sent.class,
                outbox.send(planId, "blocker_report", "a zero widthspace", "a body"),
                "the same summary without the character is sent");
        var controlBody = assertInstanceOf(Sent.class,
                outbox.send(planId, "blocker_report", "a summary", "a right to leftoverride"),
                "the same body without the character is sent");

        assertAll("the hidden characters",
                () -> assertTrue(inSummary.hiddenCharacters(), "the summary refusal is the hidden-character one"),
                () -> assertEquals(OutboxSend.INVALID_LINK_ARGS, inSummary.code(), "the code is invalid_link_args"),
                () -> assertEquals("summary", inSummary.field(), "the refusal names the summary"),
                () -> assertEquals(12, inSummary.position(), "the position is the zero-width space's"),
                () -> assertEquals("format", inSummary.characterClass(),
                        "the refusal names the hidden-character class"),
                () -> assertTrue(inBody.hiddenCharacters(), "the body refusal is the hidden-character one"),
                () -> assertEquals("body", inBody.field(), "the refusal names the body"),
                () -> assertTrue(refusedNothingWritten, "the two refusals write nothing"),
                () -> assertNotEquals(controlSummary.messageId(), controlBody.messageId(),
                        "the two controls are written with their own ids"),
                () -> assertEquals(2, inbox().messages().size(), "both controls reach the inbox"));
    }

    @Test
    @DisplayName("the kind, the summary and the body are validated against their bounds")
    void bounds() throws Exception {
        writeEpicHeader(activeRoot, epicId, epicId, EpicHeader.Lifecycle.ACTIVE);
        writePlanStatus(epicId);

        assertAll("the bounds",
                () -> assertEquals("kind", assertInstanceOf(Refused.class,
                                outbox.send(planId, "unknown_kind", "a", "b"), "an unknown kind is refused").field(),
                        "an unknown kind is refused"),
                () -> assertEquals("summary", assertInstanceOf(Refused.class,
                                outbox.send(planId, "blocker_report", "x".repeat(201), "b"),
                                "a long summary is refused").field(),
                        "a summary above 200 characters is refused"),
                () -> assertEquals("body", assertInstanceOf(Refused.class,
                                outbox.send(planId, "blocker_report", "a", ""), "an empty body is refused").field(),
                        "an empty body is refused"),
                () -> assertEquals("body", assertInstanceOf(Refused.class,
                                outbox.send(planId, "blocker_report", "a", "x".repeat(16385)),
                                "a long body is refused").field(),
                        "a body above 16384 characters is refused"),
                () -> assertEquals("summary", assertInstanceOf(Refused.class,
                                outbox.send(planId, "blocker_report", "a\nb", "c"),
                                "a multi-line summary is refused").field(),
                        "a summary holding a line feed is refused"),
                () -> assertEquals("summary", assertInstanceOf(Refused.class,
                                outbox.send(planId, "blocker_report", "a\u2028b", "c"),
                                "a separator summary is refused").field(),
                        "a summary holding a line separator is refused"),
                () -> assertInstanceOf(Sent.class,
                        outbox.send(planId, "landing_notification", "x".repeat(200), "y".repeat(16384)),
                        "the bounds' ceilings are accepted"));
    }

    @Test
    @DisplayName("the link is not offered to a plan that names no epic")
    void notOfferedWithoutOrigin() throws Exception {
        writeEpicHeader(activeRoot, epicId, epicId, EpicHeader.Lifecycle.ACTIVE);
        writePlanStatus(null);

        var refused = assertInstanceOf(Refused.class,
                outbox.send(planId, "blocker_report", "a summary", "a body"), "the link is not offered");

        assertAll("the unoffered link",
                () -> assertEquals(OutboxSend.NOT_OFFERED, refused.code(), "the link is not offered"),
                () -> assertFalse(Files.exists(inboxFile()), "the inbox file is not written"));
    }

    @Test
    @DisplayName("the link is not offered under a detached or an indeterminate linkage")
    void notOfferedUnderOtherLinkages() throws Exception {
        writeEpicHeader(archivedRoot, epicId + "-26-12-11", epicId, EpicHeader.Lifecycle.TERMINAL);
        writePlanStatus(epicId);

        var detached = assertInstanceOf(Refused.class,
                outbox.send(planId, "blocker_report", "a summary", "a body"), "the detached epic refuses");

        var otherEpic = "epic-" + CoreGenerators.lowerCaseWords(4, 12).next();
        writePlanStatus(otherEpic);
        var indeterminate = assertInstanceOf(Refused.class,
                outbox.send(planId, "blocker_report", "a summary", "a body"), "the unknown epic refuses");

        assertAll("the other linkages",
                () -> assertEquals(OutboxSend.NOT_OFFERED, detached.code(), "a detached epic takes no append"),
                () -> assertTrue(detached.reason().contains("detached"), "the reason names the detached linkage"),
                () -> assertEquals(OutboxSend.NOT_OFFERED, indeterminate.code(),
                        "an indeterminate epic takes no append"),
                () -> assertTrue(indeterminate.reason().contains("indeterminate"),
                        "the reason names the indeterminate linkage"));
    }

    @Test
    @DisplayName("an unreadable plan status leaves the link unoffered")
    void unreadableStatus() throws Exception {
        writeEpicHeader(activeRoot, epicId, epicId, EpicHeader.Lifecycle.ACTIVE);
        var file = new WorkflowStatusStore(store.planScope(planId)).store();
        Files.createDirectories(file.getParent());
        Files.writeString(file, "not a status");

        var refused = assertInstanceOf(Refused.class,
                outbox.send(planId, "blocker_report", "a summary", "a body"), "the unreadable origin refuses");

        assertEquals(OutboxSend.NOT_OFFERED, refused.code(), "an unreadable origin leaves the link unoffered");
    }
}
