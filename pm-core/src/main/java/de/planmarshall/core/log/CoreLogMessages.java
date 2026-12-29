/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.log;

import de.cuioss.tools.logging.LogRecord;
import de.cuioss.tools.logging.LogRecordModel;
import lombok.experimental.UtilityClass;

/**
 * Log messages of the module {@code pm-core}.
 * <p>
 * Identifier ranges: INFO 001-099, WARN 100-199, ERROR 200-299. A new message takes the next free identifier of
 * its level.
 * Identifiers WARN 102 and ERROR 200, whose records of the corpus import moved with the import to the repository
 * {@code pm-mcp-verification}, are not reused.
 *
 * @since 0.1
 */
@UtilityClass
public final class CoreLogMessages {

    /** Prefix of all log messages of {@code pm-core}. */
    public static final String PREFIX = "PM_CORE";

    /** INFO level messages. */
    @UtilityClass
    public static final class INFO {

        /**
         * Logged when the recovery of the enrolment pair ({@code EnrolmentStore.recoverPair}, run by step 1 of the
         * project's recovery and by the next write of the project) completes a write that was stopped after the
         * enrolment file and its sidecar were staged completely; names the project and the transaction of the write.
         * The new pair is in place; the owed audit record of the write stays the unconfirmed one.
         * <p>
         * The component is {@code EnrolmentStore}.
         */
        public static final LogRecord ENROLMENT_PAIR_COMPLETED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(1)
                .template("Stopped write of the enrolment of project '%s' completed by the recovery: transaction '%s'")
                .build();

        /**
         * Logged when the operator's {@code accept-edit} of a lesson re-baselines the lesson's sidecar entry over the
         * file as it is; names the lesson.
         * <p>
         * The component is {@code LessonOperatorActs}.
         */
        public static final LogRecord LESSON_EDIT_ACCEPTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(2)
                .template("Operator accepted the edit of lesson '%s'")
                .build();

        /**
         * Logged when the operator's explicit act retires a {@code present_unreadable} lesson, writing a minimal valid
         * front matter and keeping the original bytes as the body; names the lesson.
         * <p>
         * The component is {@code LessonOperatorActs}.
         */
        public static final LogRecord LESSON_UNREADABLE_RETIRED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(3)
                .template("Operator retired the unreadable lesson '%s'")
                .build();

        /**
         * Logged when the operator releases a stale claim of a lesson once the repaired lesson resolves found; names
         * the lesson and the plan whose claim was released.
         * <p>
         * The component is {@code LessonOperatorActs}.
         */
        public static final LogRecord LESSON_STALE_CLAIM_RELEASED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(4)
                .template("Operator released the stale claim of plan '%s' on lesson '%s'")
                .build();

        /**
         * Logged when the operator's act appended an access grant to a grant store; names the access, the target (the
         * project id, the organisation or the repository) and the store. The operator's reason is not logged.
         * <p>
         * The component is {@code GrantAct}.
         */
        public static final LogRecord ACCESS_GRANTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(5)
                .template("Operator granted %s access to '%s', recorded in '%s'")
                .build();
    }

    /** WARN level messages. */
    @UtilityClass
    public static final class WARN {

        /**
         * Logged when the audit sink refuses the record of a completed store mutation (a roll-forward, a JSONL tail
         * repair, a reconciliation or an enrolment write); names the event, the transaction id of the record, which
         * names that one record and is the deduplication key of the audit log, not the transaction that owes it, and
         * the durable intent that keeps it owed (the transaction journal, {@code <store>.audit-intent}, or for an
         * enrolment write {@code enrolments/<project_id>.json.audit-intent}). The data outcome is unchanged, and the
         * next recovery or repair, or for an enrolment write the next enrolment operation of the project or
         * {@code Enrolments.replayOwedAudit()}, hands the record over again.
         * <p>
         * The component is {@code OwedAuditEvents}.
         */
        public static final LogRecord AUDIT_RECORD_DEFERRED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(100)
                .template("Audit record '%s' with transaction id '%s' not handed over, kept owed in '%s': %s")
                .build();

        /**
         * Logged when the recovery of the enrolment pair discards the staged files of a write that was stopped before
         * the enrolment file and its sidecar were staged completely, or whose staged sidecar is torn, unreadable or
         * does not match the file it stands for; names the project and the reason. The enrolment is as it was before
         * the write; a staged sidecar whose file was already replaced is deleted and the file left to the check.
         * <p>
         * The component is {@code EnrolmentStore}.
         */
        public static final LogRecord ENROLMENT_PAIR_DISCARDED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(101)
                .template("Incomplete staged write of the enrolment of project '%s' discarded, "
                        + "the enrolment is as it was before the write: %s")
                .build();

        /**
         * Logged when an action registered through {@code ScopeTransaction.afterCommit(Runnable)} throws an
         * {@link java.io.UncheckedIOException}; names the committed transaction and the failure. The committed data
         * stays in place, the later after-commit actions still run, and the caller reconciles against the stores.
         * <p>
         * The component is {@code ScopeTransaction}.
         */
        public static final LogRecord AFTER_COMMIT_ACTION_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(103)
                .template("After-commit action of transaction '%s' failed after the commit: %s")
                .build();

        /**
         * Logged when the operator's access grant is refused and nothing is written; names the target (the project id,
         * the organisation or the repository) and the refusal code.
         * <p>
         * The component is {@code GrantAct}.
         */
        public static final LogRecord ACCESS_GRANT_REFUSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(104)
                .template("Access grant to '%s' refused, nothing written: %s")
                .build();

        /**
         * Logged when the original of a moved document is kept after the start created its plan or epic; names the file
         * and why. The stored copy stands, so the move ended as a copy of that file and the operator removes the
         * original.
         * <p>
         * The component is {@code MovedDocumentsCompletion}.
         */
        public static final LogRecord MOVED_DOCUMENT_NOT_DELETED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(105)
                .template("The moved document '%s' is stored but was not deleted where it was: %s")
                .build();

        /**
         * Logged when the moves of a start are not completed now; names the plan or the epic and why. No original is
         * deleted, and the next start of the runtime tries again.
         * <p>
         * The component is {@code MovedDocumentsCompletion}.
         */
        public static final LogRecord MOVED_DOCUMENTS_HELD = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(106)
                .template("The documents moved into '%s' stay where they were: %s")
                .build();

        /**
         * Logged when a scope ends while its question log holds a line that was refused when read, is a symbolic link
         * or cannot be read: no question can be cancelled then, so its open questions stay open in the ended scope.
         * Names the log and the cause.
         * <p>
         * The component is {@code QuestionLog}.
         */
        public static final LogRecord OPEN_QUESTIONS_KEPT = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(107)
                .template("The open questions of the ended scope in '%s' stay open: %s")
                .build();

        /**
         * Logged when the claims of a plan stay because its record does not say whether it landed its files; names the
         * plan. Neither the retirement nor the release of its lessons is certain, so the operator ends the claims.
         * Each instance of the component logs it once for a plan.
         * <p>
         * The component is {@code LessonClaimEnd}.
         */
        public static final LogRecord LESSON_CLAIMS_UNDECIDED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(108)
                .template("The lessons of the plan '%s' stay claimed: its record does not say whether its files were written")
                .build();

        /**
         * Logged when the wait of a hold that ended is not recorded, because a store of the plan cannot be read or the
         * metrics differ from their recorded digest; names the wait reason, the plan and the cause. The hold ends all
         * the same and the file stays as it is. Logged with the failure where there is one.
         * <p>
         * The components are {@code HoldWaitRows}, {@code StallWaitRows} and {@code PlanEndActs}.
         */
        public static final LogRecord HOLD_WAIT_UNRECORDED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(109)
                .template("The wait '%s' of the plan '%s' is not recorded: %s")
                .build();
    }

    /** ERROR level messages. */
    @UtilityClass
    public static final class ERROR {

        /**
         * Logged when a canonical template does not render for a harness profile (Harness Profiles § Rendering
         * Invariants, Zero Unresolved Placeholders): a {@code {{...}}} token outside the placeholder table, a placeholder
         * whose profile member is absent, an unclosed or nested token, a skill-load directive with no URI or with a
         * residual placeholder, a resolved value that still carries a raw token, or a malformed technique-guarded
         * section. Names the template, the offending token and the closed reason code. Nothing is emitted for the
         * template, so no raw token reaches the model.
         * <p>
         * The component is {@code HarnessProfileRenderer}.
         */
        public static final LogRecord TEMPLATE_DEFECT = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(201)
                .template("Template '%s' refused at '%s': %s")
                .build();
    }
}
