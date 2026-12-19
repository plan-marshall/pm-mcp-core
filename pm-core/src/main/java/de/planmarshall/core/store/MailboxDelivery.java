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

import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.io.Serial;
import java.io.UncheckedIOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.MessageEvent.Event;
import de.planmarshall.core.store.MessageEvent.Scope;
import de.planmarshall.core.store.MessageLog.Fold;
import de.planmarshall.core.store.MessageLog.MessageState;

/**
 * The delivery rules of the epic → plan mailbox (Model Work Specification, Plan Mailbox): the write of a
 * {@code mailbox_send}, the plan's own read as {@code facts.mailbox}, and the {@code consumed} acknowledgement.
 * <p>
 * A write goes only into an existing queue row's child plan that exists and is not archived; a target that does not
 * exist, is archived or is deleted is refused as {@code target_undeliverable} and the message is written nowhere else.
 * The mailbox belongs to the epic named in the target plan's {@code origin.epic_id}: a readable origin that names another
 * epic is refused as {@code epic_pointer_mismatch}, a readable one that names no epic as
 * {@code target_undeliverable}; a row the epic's ledger does not hold is {@code row_unknown}, and a row that is not the
 * addressed plan is {@code epic_pointer_mismatch} — never re-routed. An unreadable or absent status cannot prove the
 * plan's epic, so the write is refused as {@code target_undeliverable}, as the outbox refuses an unreadable origin; the
 * row, location and origin checks run before the delivery's lock transaction, and the window between the checks and the
 * append is accepted. The status read once for the ownership check is also the delivery's liveness input: a target with
 * a readable status reports the written message's liveness as {@code running}; an absent or unreadable status is refused
 * as {@code target_undeliverable} above, because the plan's epic cannot be shown. Only {@link #liveness(String)} answers
 * {@code not_running} for an absent status and {@code indeterminate} for an unreadable one.
 * <p>
 * The read is fail-open: a plan whose mailbox cannot be read renders {@code mailbox_state: unreadable} with the delivery
 * state {@code unmeasured}, and never blocks the plan. A mailbox that was never written is {@code never_delivered}; one
 * with unconsumed messages is {@code delivered_unconsumed}; one whose messages are all consumed is {@code consumed}, as
 * is an empty one. The acknowledgement appends the {@code consumed} event under the mailbox's own leaf lock.
 *
 * @since 0.1
 */
public final class MailboxDelivery {

    /** The refusal code of a target that exists in no deliverable plan. */
    public static final String TARGET_UNDELIVERABLE = "target_undeliverable";

    /** The refusal code of a queue row that is not the plan the caller addresses. */
    public static final String EPIC_POINTER_MISMATCH = "epic_pointer_mismatch";

    /** The refusal code of a target the epic's queue does not hold. */
    public static final String ROW_UNKNOWN = "row_unknown";

    private static final String ORIGIN = "origin";
    private static final String EPIC_ID = "epic_id";
    private static final String PLAN_ID = "planId";
    private static final String EPIC = "epicId";

    private final ProjectStore store;
    private final EpicQueueStore queueRows;
    private final LockManager lockManager;

    /**
     * @param store       the per-project machine store the plans live in
     * @param queueRows   the queue store of the writing epic's ledger
     * @param lockManager the lock manager of the runtime
     */
    public MailboxDelivery(ProjectStore store, EpicQueueStore queueRows, LockManager lockManager) {
        this.store = Objects.requireNonNull(store, "store");
        this.queueRows = Objects.requireNonNull(queueRows, "queueRows");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
    }

    /**
     * Writes one mailbox message from an epic to a plan.
     *
     * @param auditSink where the record of a tail repair is handed over
     * @param at        when the message was sent
     * @param epicId    the epic that writes, which must be the target plan's {@code origin.epic_id}
     * @param planId    the target plan, the queue row's key
     * @param kind      the message's kind
     * @param summary   the one-line summary
     * @param body      the body, or {@code null}
     * @return the written message with the target's liveness, or the refusal
     */
    public SendResult send(AuditSink auditSink, Instant at, String epicId, String planId, MessageEvent.Kind kind,
            String summary, @Nullable String body) {
        Objects.requireNonNull(epicId, EPIC);
        Objects.requireNonNull(planId, PLAN_ID);
        var refusal = rowRefusal(planId)
                .or(() -> locationRefusal(planId));
        if (refusal.isPresent()) {
            return refusal.get();
        }
        var status = readStatus(planId);
        var originRefusal = originRefusal(epicId, status);
        if (originRefusal.isPresent()) {
            return originRefusal.get();
        }
        try {
            return deliver(auditSink, new Request(at, epicId, planId, kind, summary, body), status);
        } catch (MissingPlanDirectory _) {
            return new Refused(TARGET_UNDELIVERABLE);
        }
    }

    /** The queue row must exist and be the addressed plan. */
    private Optional<Refused> rowRefusal(String planId) {
        Optional<EpicQueueRow> row;
        try {
            row = queueRows.read(planId);
        } catch (StoreRefusal refusal) {
            // The queue row's own codec refuses a document that is not the addressed row with the file name in its
            // detail; every other unreadable row (a malformed plan id, a torn document) is a row the ledger does not
            // hold.
            return Optional.of(new Refused(String.valueOf(refusal.getMessage()).contains("of the file name")
                    ? EPIC_POINTER_MISMATCH
                    : ROW_UNKNOWN));
        }
        if (row.isEmpty()) {
            return Optional.of(new Refused(ROW_UNKNOWN));
        }
        return row.get().planId().equals(planId) ? Optional.empty()
                : Optional.of(new Refused(EPIC_POINTER_MISMATCH));
    }

    /** The target must be a live plan; an archived entry with a malformed status is no live plan. */
    private Optional<Refused> locationRefusal(String planId) {
        var liveDirectory = store.planScope(planId).pathBase();
        PlanLocation.Answer location;
        try {
            location = new PlanLocation(store).locate(planId);
        } catch (UncheckedIOException _) {
            // Defensive: locate answers every failure as a value. A live directory that resolves is an indeterminate
            // target, and no other one is deliverable.
            return Files.isDirectory(liveDirectory)
                    ? Optional.empty()
                    : Optional.of(new Refused(TARGET_UNDELIVERABLE));
        }
        if (location instanceof PlanLocation.Unreadable && !Files.isDirectory(liveDirectory)) {
            // Only a live directory that resolves is deliverable: an archived entry with a malformed status, and a live
            // path that is a dangling link or cannot be judged, take no message (the mailbox lock lies beneath it).
            return Optional.of(new Refused(TARGET_UNDELIVERABLE));
        }
        return location instanceof PlanLocation.Live || location instanceof PlanLocation.Unreadable
                ? Optional.empty()
                : Optional.of(new Refused(TARGET_UNDELIVERABLE));
    }

    /**
     * A readable origin that is not the writing epic is refused as {@code epic_pointer_mismatch}; an unreadable or
     * absent status cannot prove the plan's epic and is refused as {@code target_undeliverable}, matching the outbox.
     */
    private Optional<Refused> originRefusal(String epicId, StatusRead status) {
        if (status.unreadable() || status.status().isEmpty()) {
            return Optional.of(new Refused(TARGET_UNDELIVERABLE));
        }
        var origin = originEpicId(status.status().get());
        if (origin.isEmpty()) {
            return Optional.of(new Refused(TARGET_UNDELIVERABLE));
        }
        return origin.get().equals(epicId) ? Optional.empty() : Optional.of(new Refused(EPIC_POINTER_MISMATCH));
    }

    private SendResult deliver(AuditSink auditSink, Request request, StatusRead status) {
        var planDirectory = store.planScope(request.planId()).pathBase();
        var mailboxDirectory = planDirectory.resolve(PlanMailbox.MCP_DIRECTORY);
        var mailboxLock = mailboxLock(request.planId());
        var log = new MessageLog(
                new JsonlStoreFile(mailboxDirectory.resolve(PlanMailbox.FILE_NAME), mailboxLock),
                MessageLog.Direction.MAILBOX);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock(request.epicId()));
            transaction.acquire(mailboxLock);
            createMailboxDirectory(mailboxDirectory);
            var message = log.appendMessage(transaction, auditSink, request.at(),
                    new MessageEvent.Sender(Scope.EPIC, request.epicId()), request.kind(), request.summary(),
                    request.body(), null);
            return new Sent(message, liveness(status));
        }
    }

    /**
     * Creates only the mailbox directory, never the plan's: a plan archived between the check and the append must not
     * be recreated, and a non-recursive create fails when its parent is gone.
     */
    private static void createMailboxDirectory(Path mailboxDirectory) {
        try {
            Files.createDirectory(mailboxDirectory);
        } catch (FileAlreadyExistsException _) {
            // the mailbox directory exists
        } catch (NoSuchFileException e) {
            throw new MissingPlanDirectory(e);
        } catch (IOException e) {
            throw new UncheckedIOException("The mailbox directory cannot be created: " + mailboxDirectory, e);
        }
    }

    /** The plan directory was archived between the target check and the append. */
    private static final class MissingPlanDirectory extends RuntimeException {

        @Serial
        private static final long serialVersionUID = 1L;

        private MissingPlanDirectory(Throwable cause) {
            super("the plan directory is gone", cause);
        }
    }

    /** The members a delivery carries from the submit to the mailbox. */
    @Builder
    private record Request(Instant at, String epicId, String planId, MessageEvent.Kind kind, String summary,
    @Nullable String body) {

        private Request {
            Objects.requireNonNull(at, "at");
            Objects.requireNonNull(epicId, EPIC);
            Objects.requireNonNull(planId, PLAN_ID);
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(summary, "summary");
        }
    }

    /**
     * Reads the plan's own mailbox as {@code facts.mailbox} data.
     *
     * @param planId the plan
     * @return the mailbox's state and delivery state, with the count of unconsumed messages
     */
    public MailboxFacts facts(String planId) {
        Objects.requireNonNull(planId, PLAN_ID);
        Fold fold;
        try {
            fold = log(planId).fold();
        } catch (UncheckedIOException _) {
            return new MailboxFacts(MailboxState.UNREADABLE, DeliveryState.UNMEASURED, 0);
        }
        return switch (fold.state()) {
            case NO_FILE, EMPTY_FILE -> new MailboxFacts(MailboxState.READABLE, DeliveryState.NEVER_DELIVERED, 0);
            case UNREADABLE -> new MailboxFacts(MailboxState.UNREADABLE, DeliveryState.UNMEASURED, unconsumed(fold));
            case ALL_PROCESSED -> new MailboxFacts(MailboxState.READABLE, DeliveryState.CONSUMED, 0);
            case MESSAGES -> {
                var unconsumed = unconsumed(fold);
                yield new MailboxFacts(MailboxState.READABLE,
                        unconsumed > 0 ? DeliveryState.DELIVERED_UNCONSUMED : DeliveryState.CONSUMED, unconsumed);
            }
        };
    }

    /**
     * Appends the plan's {@code consumed} event for one message, under the mailbox's own leaf lock.
     *
     * @param auditSink where the record of a tail repair is handed over
     * @param planId    the plan that consumes
     * @param messageId the message
     * @param at        when the plan consumed it
     * @return the event as it was written
     * @throws IllegalArgumentException if the mailbox holds no readable message of that id
     * @throws IllegalStateException    if the message's fold is already terminal
     */
    public MessageEvent ack(AuditSink auditSink, String planId, String messageId, Instant at) {
        Objects.requireNonNull(planId, PLAN_ID);
        Objects.requireNonNull(messageId, "messageId");
        Objects.requireNonNull(at, "at");
        var log = log(planId);
        var event = MessageEvent.builder()
                .formatVersion(MessageEvent.FORMAT_VERSION)
                .event(Event.CONSUMED)
                .messageId(messageId)
                .at(at)
                .by(planId)
                .build();
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(mailboxLock(planId));
            log.appendTransition(transaction, auditSink, event);
        }
        return event;
    }

    /**
     * @param planId a plan
     * @return the target's liveness, as a write reports it
     */
    public Liveness liveness(String planId) {
        Objects.requireNonNull(planId, PLAN_ID);
        return liveness(readStatus(planId));
    }

    /**
     * @param planId a plan
     * @return the plan's {@code origin.epic_id}; empty when the plan names none or its status is unreadable
     */
    public Optional<String> originEpicId(String planId) {
        Objects.requireNonNull(planId, PLAN_ID);
        return readStatus(planId).status().flatMap(MailboxDelivery::originEpicId);
    }

    private static Liveness liveness(StatusRead status) {
        if (status.unreadable()) {
            return Liveness.INDETERMINATE;
        }
        return status.status().isPresent() ? Liveness.RUNNING : Liveness.NOT_RUNNING;
    }

    private StatusRead readStatus(String planId) {
        try {
            var status = new WorkflowStatusStore(store.planScope(planId)).read();
            return new StatusRead(status, false);
        } catch (StoreRefusal | UncheckedIOException _) {
            return new StatusRead(Optional.empty(), true);
        }
    }

    /**
     * Reads {@code origin.epic_id} from the status document's retained origin object: the member is another component's
     * and this reader only reads it.
     *
     * @param status the plan's status
     * @return the plan's {@code origin.epic_id}; empty when it names none
     */
    public static Optional<String> originEpicId(WorkflowStatus status) {
        var origin = status.retained().get(ORIGIN);
        if (origin == null) {
            return Optional.empty();
        }
        try (var parser = StrictJson.factory().createParser(origin)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                return Optional.empty();
            }
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = parser.currentName();
                parser.nextToken();
                if (!EPIC_ID.equals(field)) {
                    parser.skipChildren();
                } else if (parser.currentToken() == JsonToken.VALUE_STRING) {
                    return Optional.of(parser.getText());
                }
            }
            return Optional.empty();
        } catch (IOException _) {
            return Optional.empty();
        }
    }

    private static int unconsumed(Fold fold) {
        return (int) fold.messages().stream().filter(message -> message.state() == MessageState.UNCONSUMED).count();
    }

    private MessageLog log(String planId) {
        var file = mailboxPath(planId);
        return new MessageLog(new JsonlStoreFile(file, mailboxLock(planId)), MessageLog.Direction.MAILBOX);
    }

    private Path mailboxPath(String planId) {
        return store.planScope(planId).pathBase().resolve(PlanMailbox.MCP_DIRECTORY)
                .resolve(PlanMailbox.FILE_NAME).toAbsolutePath().normalize();
    }

    private LockKey mailboxLock(String planId) {
        return LockKey.mailbox(store.base(), store.projectId(), planId);
    }

    private LockKey epicLock(String epicId) {
        return LockKey.epic(store.base(), store.projectId(), epicId);
    }

    /**
     * The target's liveness (Model Work Specification, Plan Mailbox): a write to a readable status names this epic
     * reports {@code running}; an absent or unreadable status is refused as {@code target_undeliverable} before the
     * write. Only {@link #liveness(String)} answers {@code not_running} for an absent status and {@code indeterminate}
     * for an unreadable one.
     *
     * @since 0.1
     */
    public enum Liveness {
        /** The target's {@code mcp/status.json} reads. */
        RUNNING("running"),
        /** The target has no {@code mcp/status.json}. */
        NOT_RUNNING("not_running"),
        /** The target's {@code mcp/status.json} is unreadable. */
        INDETERMINATE("indeterminate");

        private final String wireName;

        Liveness(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the facts */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * Whether the mailbox could be read (Model Work Specification, Plan Mailbox).
     *
     * @since 0.1
     */
    public enum MailboxState {
        /** The mailbox was read. */
        READABLE("readable"),
        /** The mailbox could not be read; the read is fail-open. */
        UNREADABLE("unreadable");

        private final String wireName;

        MailboxState(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in {@code facts.mailbox} */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The mailbox's delivery state (Model Work Specification, Plan Mailbox).
     *
     * @since 0.1
     */
    public enum DeliveryState {
        /** No message reached the mailbox yet. */
        NEVER_DELIVERED("never_delivered"),
        /** The mailbox holds at least one unconsumed message. */
        DELIVERED_UNCONSUMED("delivered_unconsumed"),
        /** Every message of the mailbox is consumed. */
        CONSUMED("consumed"),
        /** The mailbox could not be read, so the delivery state is not measured. */
        UNMEASURED("unmeasured");

        private final String wireName;

        DeliveryState(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the mailbox resource */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The plan's own mailbox as {@code facts.mailbox} data.
     *
     * @param mailboxState   whether the mailbox could be read
     * @param deliveryState  the delivery state
     * @param unconsumedCount the messages the plan has not consumed
     * @since 0.1
     */
    public record MailboxFacts(MailboxState mailboxState, DeliveryState deliveryState, int unconsumedCount) {

        /**
         * @throws NullPointerException     if a value is {@code null}
         * @throws IllegalArgumentException if the count is negative
         */
        public MailboxFacts {
            Objects.requireNonNull(mailboxState, "mailboxState");
            Objects.requireNonNull(deliveryState, "deliveryState");
            if (unconsumedCount < 0) {
                throw new IllegalArgumentException("A message count is not negative: " + unconsumedCount);
            }
        }
    }

    /**
     * What a write did.
     *
     * @since 0.1
     */
    public sealed interface SendResult permits Sent, Refused {
    }

    /**
     * The message was written.
     *
     * @param message  the written event, with its allocated {@code message_id}
     * @param liveness the target's liveness
     * @since 0.1
     */
    public record Sent(MessageEvent message, Liveness liveness) implements SendResult {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Sent {
            Objects.requireNonNull(message, "message");
            Objects.requireNonNull(liveness, "liveness");
        }
    }

    /**
     * The message was refused, and written nowhere else.
     *
     * @param reason the refusal code: {@code target_undeliverable}, {@code epic_pointer_mismatch} or
     *               {@code row_unknown}
     * @since 0.1
     */
    public record Refused(String reason) implements SendResult {

        /**
         * @throws NullPointerException if the reason is {@code null}
         */
        public Refused {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /** The plan's status, or that it could not be read. */
    private record StatusRead(Optional<WorkflowStatus> status, boolean unreadable) {

        private StatusRead {
            Objects.requireNonNull(status, "status");
        }
    }
}
