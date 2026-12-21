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

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.EpicInbox;
import de.planmarshall.core.store.EpicLinkage;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.MailboxDelivery;
import de.planmarshall.core.store.MessageEvent;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.text.LedgerTextCheck;

/**
 * The plan-scope outbox link {@code outbox:send} (Model Work Specification, Plan-Scope Outbox Link): one
 * {@code message} event into the inbox of the epic the plan's {@code origin.epic_id} names.
 * <p>
 * The link is offered only where {@code origin.epic_id} is set and the linkage is {@code orchestrated}: a plan of no
 * epic, of a {@code detached} epic or of an {@code indeterminate} one has no inbox to write, and an unreadable header
 * can take no append. The target inbox is derived from the origin epic and the sending plan; the caller supplies no
 * path and no epic id. The three fields are validated — the kind is one of {@code blocker_report},
 * {@code process_finding} and {@code landing_notification}, a summary is 1 to 200 characters and a body 1 to 16384 —
 * and a text holding a hidden character of the one table is refused as {@code invalid_link_args} with the detail code
 * {@code hidden_characters} naming the field and the position, and nothing is written.
 * <p>
 * A write appends one {@code message} event and returns its store-assigned {@code message_id}; it never changes the
 * plan's state or the task's.
 *
 * @since 0.1
 */
public final class OutboxSend {

    /** The refusal code of a field outside its bound or holding a hidden character. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    /** The detail code of a text holding a hidden character. */
    public static final String HIDDEN_CHARACTERS = "hidden_characters";

    /** The refusal code of a plan the link is not offered to. */
    public static final String NOT_OFFERED = "not_offered";

    /** The greatest length of a summary. */
    public static final int SUMMARY_MAX_LENGTH = 200;

    /** The greatest length of a body. */
    public static final int BODY_MAX_LENGTH = 16384;

    private static final String SUMMARY = "summary";
    private static final String BODY = "body";
    private static final String KIND = "kind";

    private final ProjectStore store;
    private final Path activeEpicRoot;
    private final Path archivedEpicRoot;
    private final LockManager lockManager;
    private final AuditSink auditSink;
    private final Clock clock;

    /**
     * @param store          the per-project machine store the plan lives in
     * @param activeEpicRoot the active epic root, {@code .marshall/epics/}
     * @param archivedEpicRoot the archived epic root, {@code .marshall/archived-epics/}
     * @param lockManager    the lock manager of the runtime
     * @param auditSink      where the record of a tail repair is handed over
     * @param clock          the clock of the appended event
     */
    public OutboxSend(ProjectStore store, Path activeEpicRoot, Path archivedEpicRoot, LockManager lockManager,
            AuditSink auditSink, Clock clock) {
        this.store = Objects.requireNonNull(store, "store");
        this.activeEpicRoot = Objects.requireNonNull(activeEpicRoot, "activeEpicRoot");
        this.archivedEpicRoot = Objects.requireNonNull(archivedEpicRoot, "archivedEpicRoot");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Sends one message from the plan into its epic's inbox.
     *
     * @param planId  the sending plan
     * @param kind    the message's kind
     * @param summary the one-line summary, 1 to 200 characters
     * @param body    the body, 1 to 16384 characters; {@code null} is refused
     * @return the written event's id, or the refusal
     */
    public Result send(String planId, String kind, String summary, @Nullable String body) {
        Objects.requireNonNull(planId, "planId");
        var refusal = validate(kind, summary, body);
        if (refusal.isPresent()) {
            return refusal.get();
        }
        var origin = originEpicId(planId);
        if (origin.isEmpty()) {
            return new Refused(NOT_OFFERED, null, null, null,
                    "'origin.epic_id' is unset or its status is unreadable", null);
        }
        var linkage = new EpicLinkage(lockManager, store.base(), store.projectId())
                .resolve(origin.get(), activeEpicRoot, archivedEpicRoot);
        if (linkage.state() != EpicLinkage.State.ORCHESTRATED || linkage.directory() == null) {
            return new Refused(NOT_OFFERED, null, null, null,
                    "the epic linkage is " + linkage.state().wireName(), null);
        }
        var epicId = origin.get();
        var inbox = new EpicInbox(linkage.directory(), LockKey.epic(store.base(), store.projectId(), epicId),
                lockManager);
        var message = inbox.appendMessage(auditSink, clock.instant(), new MessageEvent.Sender(
                MessageEvent.Scope.PLAN, planId), MessageEvent.Kind.of(kind).orElseThrow(), summary, body, null);
        return new Sent(message.messageId());
    }

    /**
     * @param planId a plan
     * @return the plan's {@code origin.epic_id}; empty when the plan names none or its status is unreadable
     */
    public Optional<String> originEpicId(String planId) {
        try {
            return new WorkflowStatusStore(store.planScope(planId)).read()
                    .flatMap(MailboxDelivery::originEpicId);
        } catch (StoreRefusal | UncheckedIOException _) {
            return Optional.empty();
        }
    }

    /**
     * @param kind    the message's kind
     * @param summary the one-line summary
     * @param body    the body
     * @return the refusal; empty when every field is acceptable
     */
    private static Optional<Refused> validate(String kind, @Nullable String summary, @Nullable String body) {
        if (Kind.of(kind).isEmpty()) {
            return Optional.of(new Refused(INVALID_LINK_ARGS, KIND, null, null,
                    "'kind' is one of blocker_report, process_finding and landing_notification", null));
        }
        var summaryRefusal = requireText(SUMMARY, summary, SUMMARY_MAX_LENGTH);
        if (summaryRefusal.isPresent()) {
            return summaryRefusal;
        }
        if (summary.indexOf('\n') >= 0 || summary.indexOf('\r') >= 0 || summary.indexOf('\u2028') >= 0
                || summary.indexOf('\u2029') >= 0) {
            return Optional.of(new Refused(INVALID_LINK_ARGS, SUMMARY, null, null,
                    "'summary' is one line", null));
        }
        var bodyRefusal = requireText(BODY, body, BODY_MAX_LENGTH);
        if (bodyRefusal.isPresent()) {
            return bodyRefusal;
        }
        return hidden(SUMMARY, summary).or(() -> hidden(BODY, body));
    }

    private static Optional<Refused> requireText(String field, @Nullable String value, int maximum) {
        if (value == null) {
            return Optional.of(new Refused(INVALID_LINK_ARGS, field, null, null,
                    "'%s' is required".formatted(field), null));
        }
        var length = value.codePointCount(0, value.length());
        if (length < 1 || length > maximum) {
            return Optional.of(new Refused(INVALID_LINK_ARGS, field, null, null,
                    "'%s' is 1 to %d characters: %d".formatted(field, maximum, length), null));
        }
        return Optional.empty();
    }

    private static Optional<Refused> hidden(String field, @Nullable String value) {
        if (value == null) {
            return Optional.empty();
        }
        var occurrences = LedgerTextCheck.hiddenOccurrences(value);
        if (occurrences.isEmpty()) {
            return Optional.empty();
        }
        var occurrence = occurrences.getFirst();
        return Optional.of(new Refused(INVALID_LINK_ARGS, field, occurrence.position(),
                occurrence.codePoint(), HIDDEN_CHARACTERS, occurrence.kind().wireName()));
    }

    /**
     * The kinds a plan may send (Model Work Specification, Plan-Scope Outbox Link).
     *
     * @since 0.1
     */
    public enum Kind {
        /** The plan is blocked. */
        BLOCKER_REPORT("blocker_report"),
        /** A process finding of the plan. */
        PROCESS_FINDING("process_finding"),
        /** The plan landed; emitted only by {@code emit-landing}. */
        LANDING_NOTIFICATION("landing_notification");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the submit */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the submit
         * @return the kind; empty for an undeclared value
         */
        public static Optional<Kind> of(String wireName) {
            return Arrays.stream(values()).filter(kind -> kind.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * What a send did.
     *
     * @since 0.1
     */
    public sealed interface Result permits Sent, Refused {
    }

    /**
     * The message was appended.
     *
     * @param messageId its store-assigned identity
     * @since 0.1
     */
    public record Sent(String messageId) implements Result {

        /** @throws NullPointerException if the id is {@code null} */
        public Sent {
            Objects.requireNonNull(messageId, "messageId");
        }
    }

    /**
     * The message was refused, and written nowhere.
     *
     * @param code     the refusal code: {@code invalid_link_args} or {@code not_offered}
     * @param field    the field the refusal names; {@code null} when it names none
     * @param position the position of the hidden character; {@code null} when there is none
     * @param codePoint the hidden character's code point; {@code null} when there is none
     * @param reason         the detail: {@code hidden_characters} or the bound that broke
     * @param characterClass the hidden-character class, or {@code null} when there is none
     * @since 0.1
     */
    @Builder
    public record Refused(String code, @Nullable String field, @Nullable Integer position,
    @Nullable Integer codePoint, String reason, @Nullable String characterClass) implements Result {

        /**
         * @throws NullPointerException if the code or the reason is {@code null}
         */
        public Refused {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(reason, "reason");
        }

        /** @return whether the refusal is the hidden-character rule */
        public boolean hiddenCharacters() {
            return HIDDEN_CHARACTERS.equals(reason);
        }
    }
}
