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

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.easymock.CaptureType;
import org.easymock.EasyMock;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.EpicQueueRow.Status;
import de.planmarshall.core.store.MailboxDelivery.DeliveryState;
import de.planmarshall.core.store.MailboxDelivery.Liveness;
import de.planmarshall.core.store.MailboxDelivery.MailboxState;
import de.planmarshall.core.store.MailboxDelivery.Refused;
import de.planmarshall.core.store.MailboxDelivery.Sent;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The mailbox's delivery: a write only into an existing queue row's child plan that exists and is not archived, only
 * from the epic the plan's {@code origin.epic_id} names, refusing an unreadable or absent target status as
 * {@code target_undeliverable} and reporting liveness without withholding delivery to a deliverable target; the plan's
 * own read as {@code facts.mailbox}, fail-open when the mailbox is unreadable; and the {@code consumed} acknowledgement
 * under the mailbox's leaf lock.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Mailbox delivery")
class MailboxDeliveryTest {

    private static final Instant AT = Instant.parse("2026-12-13T08:00:00Z");

    @TempDir
    Path base;

    private String project;
    private String epicId;
    private String planId;
    private ProjectStore store;
    private RecordingLockManager locks;
    private EpicQueueStore queueRows;
    private MailboxDelivery delivery;
    private AuditSink auditSink;

    @BeforeEach
    void createDelivery() throws IOException {
        project = CoreGenerators.lowerCaseWords(4, 12).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(4, 12).next();
        planId = "plan-" + CoreGenerators.lowerCaseWords(4, 12).next();
        store = new ProjectStore(base, project);
        locks = new RecordingLockManager();
        var ledger = base.resolve("ledger").resolve(epicId);
        Files.createDirectories(ledger);
        queueRows = new EpicQueueStore(ledger, LockKey.epic(base, project, epicId), locks);
        delivery = new MailboxDelivery(store, queueRows, locks);
        auditSink = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
    }

    private Path mailboxFile() {
        return store.planScope(planId).pathBase().resolve("mcp").resolve("mailbox.jsonl");
    }

    private void createRow(String id) {
        var template = CoreGenerators.epicQueueRows().next();
        queueRows.create(position -> EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(id)
                .ordinal("PLAN-01")
                .position(position)
                .workstreamId(template.workstreamId())
                .status(Status.RUNNING)
                .held(template.held())
                .prerequisites(template.prerequisites())
                .declaredSurface(template.declaredSurface())
                .specSection(template.specSection())
                .doneWhen(template.doneWhen())
                .intake(template.intake())
                .followUp(template.followUp())
                .disposition(template.disposition())
                .stagedAt(template.stagedAt())
                .startedAt(template.startedAt())
                .updatedAt(template.updatedAt())
                .build());
    }

    private void writeStatus(boolean readable) throws IOException {
        var file = new WorkflowStatusStore(store.planScope(planId)).store();
        Files.createDirectories(file.getParent());
        if (!readable) {
            Files.writeString(file, "not a status", UTF_8);
            return;
        }
        Files.write(file, WorkflowStatusCodec.write(status(planId, epicId)));
    }

    private static WorkflowStatus status(String planId, @Nullable String epicId) {
        return WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(planId)
                .phase("phase-5-execute")
                .state("finalize.done")
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .createdAt(AT)
                .phaseEnteredAt(AT)
                .updatedAt(AT)
                .retained(epicId == null ? Map.of() : Map.of("origin", "{\"epic_id\":\"" + epicId + "\"}"))
                .build();
    }

    private Sent sent(String summary, @Nullable String body) {
        var result = delivery.send(auditSink, AT, epicId, planId, MessageEvent.Kind.ADVISORY, summary, body);
        assertInstanceOf(Sent.class, result, "the message is delivered: " + result);
        return (Sent) result;
    }

    @Test
    @DisplayName("a message is delivered to a running plan's mailbox and reports its liveness")
    void deliversAndReportsLiveness() throws Exception {
        createRow(planId);
        writeStatus(true);

        var sent = sent("a summary", "a body");

        var fold = delivery.facts(planId);
        assertAll("the delivery",
                () -> assertEquals(Liveness.RUNNING, sent.liveness(), "the target is running"),
                () -> assertEquals(DeliveryState.DELIVERED_UNCONSUMED, fold.deliveryState(),
                        "the mailbox holds one unconsumed message"),
                () -> assertEquals(1, fold.unconsumedCount(), "one message is unconsumed"),
                () -> assertEquals(epicId, sent.message().sender().id(), "the sender is the epic"),
                () -> assertEquals(MessageEvent.Scope.EPIC, sent.message().sender().scope(),
                        "the sender's scope is the epic"),
                () -> assertEquals("a summary", sent.message().summary(), "the summary is the sent one"));
    }

    @Test
    @DisplayName("a queue row whose ordinal differs from the plan id delivers by the plan id")
    void ordinalDiffersFromThePlanId() throws Exception {
        createRow(planId);
        writeStatus(true);

        var sent = sent("the round trip", null);

        assertAll("the round trip",
                () -> assertEquals(epicId, sent.message().sender().id(),
                        "the epic addresses the plan's mailbox"),
                () -> assertEquals(DeliveryState.DELIVERED_UNCONSUMED, delivery.facts(planId).deliveryState(),
                        "the message reaches the plan's mailbox"),
                () -> assertTrue(Files.exists(mailboxFile()), "the mailbox is written"));
    }

    @Test
    @DisplayName("an unknown queue row is refused as row_unknown and nothing is written")
    void rowUnknown() throws Exception {
        writeStatus(true);

        var result = delivery.send(auditSink, AT, epicId, planId, MessageEvent.Kind.ADVISORY, "a summary", null);

        assertAll("the unknown row",
                () -> assertEquals(MailboxDelivery.ROW_UNKNOWN, ((Refused) result).reason(),
                        "the refusal names the unknown row"),
                () -> assertFalse(Files.exists(mailboxFile()), "no message is written anywhere"));
    }

    @Test
    @DisplayName("an archived plan is refused as target_undeliverable")
    void archivedPlan() throws Exception {
        createRow(planId);
        var archived = store.directory(ProjectStore.Directory.ARCHIVE).resolve(planId).resolve("mcp");
        Files.createDirectories(archived);
        Files.write(archived.resolve("status.json"), WorkflowStatusCodec.write(status(planId, epicId)));

        var result = delivery.send(auditSink, AT, epicId, planId, MessageEvent.Kind.ADVISORY, "a summary", null);

        assertAll("the archived plan",
                () -> assertEquals(MailboxDelivery.TARGET_UNDELIVERABLE, ((Refused) result).reason(),
                        "the archived plan takes no message"),
                () -> assertFalse(Files.exists(mailboxFile()), "no message is written"));
    }

    @Test
    @DisplayName("another epic's write is refused as epic_pointer_mismatch")
    void anotherEpic() throws Exception {
        createRow(planId);
        writeStatus(true);

        var result = delivery.send(auditSink, AT, "epic-other", planId, MessageEvent.Kind.ADVISORY, "a summary",
                null);

        assertAll("the other epic",
                () -> assertEquals(MailboxDelivery.EPIC_POINTER_MISMATCH, ((Refused) result).reason(),
                        "another epic cannot write the mailbox"),
                () -> assertFalse(Files.exists(mailboxFile()), "no message is written"));
    }

    @Test
    @DisplayName("an archived plan with a malformed status takes no message and recreates no live directory")
    void archivedMalformedStatus() throws Exception {
        createRow(planId);
        var archived = store.directory(ProjectStore.Directory.ARCHIVE).resolve(planId).resolve("mcp");
        Files.createDirectories(archived);
        Files.writeString(archived.resolve("status.json"), "not a status");

        var result = delivery.send(auditSink, AT, epicId, planId, MessageEvent.Kind.ADVISORY, "a summary", null);

        assertAll("the archived malformed status",
                () -> assertEquals(MailboxDelivery.TARGET_UNDELIVERABLE, ((Refused) result).reason(),
                        "the archived entry takes no message"),
                () -> assertFalse(Files.exists(store.planScope(planId).pathBase()),
                        "no live plan directory is recreated"));
    }

    @Test
    @DisplayName("a malformed queue row is refused as row_unknown")
    void malformedRow() throws Exception {
        var queue = base.resolve("ledger").resolve(epicId).resolve("queue");
        Files.createDirectories(queue);
        Files.writeString(queue.resolve(planId + ".json"), "{\"plan_id\": \"NOT A PLAN\"}");
        writeStatus(true);

        var result = delivery.send(auditSink, AT, epicId, planId, MessageEvent.Kind.ADVISORY, "a summary", null);

        assertEquals(MailboxDelivery.ROW_UNKNOWN, ((Refused) result).reason(),
                "a malformed row is not a pointer mismatch");
    }

    @Test
    @DisplayName("a plan without an origin epic is refused as target_undeliverable")
    void withoutOrigin() throws Exception {
        createRow(planId);
        var file = new WorkflowStatusStore(store.planScope(planId)).store();
        Files.createDirectories(file.getParent());
        Files.write(file, WorkflowStatusCodec.write(status(planId, null)));

        var result = delivery.send(auditSink, AT, epicId, planId, MessageEvent.Kind.ADVISORY, "a summary", null);

        assertEquals(MailboxDelivery.TARGET_UNDELIVERABLE, ((Refused) result).reason(),
                "a plan of no epic takes no mailbox message");
    }

    @Test
    @DisplayName("a plan whose live directory is a dangling link is refused before the mailbox lock is taken")
    void danglingLiveLinkIsRefused() {
        createRow(planId);
        SymbolicLinks.createOrSkip(store.planScope(planId).pathBase(), base.resolve("missing-plan"));
        LockManager unreachable = EasyMock.createMock(LockManager.class);
        EasyMock.expect(unreachable.openTransaction()).andThrow(new UncheckedIOException(
                new IOException("the lock sidecar cannot be opened beneath a dangling link")));
        EasyMock.replay(unreachable);
        var guarded = new MailboxDelivery(store, queueRows, unreachable);

        var result = guarded.send(auditSink, AT, epicId, planId, MessageEvent.Kind.ADVISORY, "a summary", null);

        assertEquals(MailboxDelivery.TARGET_UNDELIVERABLE, ((Refused) result).reason(),
                "a dangling live link takes no message");
    }

    @Test
    @DisplayName("an unreadable status is refused as target_undeliverable and writes nothing")
    void unreadableStatus() throws Exception {
        createRow(planId);
        writeStatus(false);
        var summary = CoreGenerators.lowerCaseWords(4, 12).next();

        var result = delivery.send(auditSink, AT, epicId, planId, MessageEvent.Kind.ADVISORY, summary, null);

        var refusal = assertInstanceOf(Refused.class, result, "an unreadable status is refused");
        assertAll("the unreadable status",
                () -> assertEquals(MailboxDelivery.TARGET_UNDELIVERABLE, refusal.reason(),
                        "the refusal names the unreadable target"),
                () -> assertFalse(Files.exists(mailboxFile()), "no message is written for the refused target"),
                () -> assertEquals(Liveness.INDETERMINATE, delivery.liveness(planId),
                        "the liveness read stays indeterminate"));
    }

    @Test
    @DisplayName("a target whose status is missing is refused as target_undeliverable and writes nothing")
    void missingStatus() throws Exception {
        createRow(planId);
        Files.createDirectories(store.planScope(planId).pathBase());
        var summary = CoreGenerators.lowerCaseWords(4, 12).next();

        var result = delivery.send(auditSink, AT, epicId, planId, MessageEvent.Kind.ADVISORY, summary, null);

        var refusal = assertInstanceOf(Refused.class, result, "a missing status is refused");
        assertAll("the missing status",
                () -> assertEquals(MailboxDelivery.TARGET_UNDELIVERABLE, refusal.reason(),
                        "the refusal names the undeliverable target"),
                () -> assertFalse(Files.exists(mailboxFile()), "no message is written for the refused target"),
                () -> assertEquals(Liveness.NOT_RUNNING, delivery.liveness(planId),
                        "an absent status reads as not running"));
    }

    @Test
    @DisplayName("a never-delivered mailbox reads as never_delivered with no unconsumed message")
    void neverDelivered() {
        var facts = delivery.facts(planId);

        assertAll("the never-delivered mailbox",
                () -> assertEquals(MailboxState.READABLE, facts.mailboxState(), "an absent mailbox reads"),
                () -> assertEquals(DeliveryState.NEVER_DELIVERED, facts.deliveryState(),
                        "the mailbox was never delivered to"),
                () -> assertEquals(0, facts.unconsumedCount(), "no message is unconsumed"));
    }

    @Test
    @DisplayName("an acknowledgement turns the mailbox consumed")
    void acknowledgement() throws Exception {
        createRow(planId);
        writeStatus(true);
        var sent = sent("a summary", null);

        var ack = delivery.ack(auditSink, planId, sent.message().messageId(), AT);

        assertAll("the acknowledgement",
                () -> assertEquals(MessageEvent.Event.CONSUMED, ack.event(), "the event is a consumed one"),
                () -> assertEquals(DeliveryState.CONSUMED, delivery.facts(planId).deliveryState(),
                        "the mailbox is consumed"),
                () -> assertEquals(0, delivery.facts(planId).unconsumedCount(), "nothing stays unconsumed"));
    }

    @Test
    @DisplayName("an unreadable mailbox reads fail-open as unreadable and unmeasured")
    void unreadableMailbox() throws Exception {
        Files.createDirectories(mailboxFile().getParent());
        Files.writeString(mailboxFile(), "not a message\n", UTF_8);

        var facts = delivery.facts(planId);

        assertAll("the unreadable mailbox",
                () -> assertEquals(MailboxState.UNREADABLE, facts.mailboxState(), "the mailbox is unreadable"),
                () -> assertEquals(DeliveryState.UNMEASURED, facts.deliveryState(), "the state is unmeasured"));
    }

    @Test
    @DisplayName("an acknowledgement of an unknown message is refused")
    void acknowledgementOfUnknownMessage() {
        assertThrows(IllegalArgumentException.class, () -> delivery.ack(auditSink, planId, "msg-9999", AT),
                "an unknown message cannot be consumed");
    }

    @Test
    @DisplayName("a spec amendment changes no state, scope or task of a running plan")
    void specAmendmentChangesNothing() throws Exception {
        createRow(planId);
        writeStatus(true);
        var statusFile = new WorkflowStatusStore(store.planScope(planId)).store();
        var before = Files.readAllBytes(statusFile);

        var result = delivery.send(auditSink, AT, epicId, planId, MessageEvent.Kind.SPEC_AMENDMENT, "an amendment",
                "the amended text");

        assertAll("the amendment",
                () -> assertInstanceOf(Sent.class, result, "the amendment is delivered"),
                () -> assertArrayEquals(before, Files.readAllBytes(statusFile),
                        "the plan's status document is unchanged"));
    }

    @Test
    @DisplayName("the envelope names the sending epic explicitly")
    void envelopeNamesTheSender() throws Exception {
        createRow(planId);
        writeStatus(true);

        var message = sent("a summary", null).message();

        assertAll("the explicit sender",
                () -> assertEquals(epicId, message.sender().id(), "the sender names the epic"),
                () -> assertEquals(MessageEvent.Scope.EPIC, message.sender().scope(), "the sender's scope is epic"),
                () -> assertNull(message.payload(), "no payload invites a plan-id scan"));
    }
}
