/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.service;

import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.StoreDigest;

/**
 * One audit record as its producer hands it to the {@link AuditSink} (PM-IMPL-7). It carries what the producer
 * knows; what makes a record of the audit log out of it (its identifier, its instant, its place in the chain) is
 * added by the audit store.
 * <p>
 * Every record is built by the factory of its event, which fixes its name, category and outcome and exactly the
 * details the specification names; the enrolment records (PM-EXEC-2, PM-SEC-4, PM-SEC-5) carry the project and, for
 * a refusal ({@code enrolment_tampered}, {@code enrolment_insecure}, {@code enrolment_invalid},
 * {@code unenrol_refused}), its reason. The records of a succeeded operator write ({@code enrolment_written},
 * {@code enrolment_removed}, {@code enrolment_rebaselined}, {@code project_released}) also carry the transaction of the
 * write: they are owed in a durable intent before the write and handed over at least once, and a record handed over
 * again carries the same transaction id. Before the write the intent holds the record in its unconfirmed form
 * ({@link #notConfirmed()},
 * outcome {@code failed}, reason {@code not_confirmed}); only the completed write replaces it by the succeeded record,
 * so a record never claims a success the runtime did not see. A refusal changed nothing and is not owed; its record
 * carries no transaction. The operator command that resolves a refused enrolment is named by the refusal, not by its
 * record.
 *
 * @param event   the name of the event
 * @param category the category of the event
 * @param outcome  the outcome the event records
 * @param details  the details of the event, unmodifiable
 * @since 0.1
 */
@Builder
public record AuditEvent(String event, String category, String outcome, Map<String, Object> details) {

    /** The name of the event that records a refused out-of-order lock acquisition. */
    public static final String LOCK_ORDER_VIOLATION = "lock_order_violation";

    /** The category of the events of the stores and their locks. */
    public static final String CATEGORY_STORE = "store";

    /** The category of the events of the jobs and of the workers. */
    public static final String CATEGORY_JOB = "job";

    /** The category of a state transition and of the stall records that mirror one. */
    public static final String CATEGORY_TRANSITION = "transition";

    /** The outcome of a record that states a condition the operator should know of. */
    public static final String OUTCOME_WARNING = "warning";

    /** The outcome of an action that was refused. */
    public static final String OUTCOME_REFUSED = "refused";

    /** The name of the event that records a worker egress proxy refusal (PM-SEC-5). */
    public static final String EGRESS_REFUSED = "egress_refused";

    /** The name of the event that records an enrolment setting the open build network opt-in. */
    public static final String BUILD_NETWORK_OPENED = "build_network_opened";

    /** The name of the event that records an enrolment clearing the open build network opt-in. */
    public static final String BUILD_NETWORK_CLOSED = "build_network_closed";

    /** The detail of an egress refusal that names the worker generation. */
    public static final String DETAIL_GENERATION_ID = "generation_id";

    /** The detail of an egress refusal that names the refused destination, {@code host:port}. */
    public static final String DETAIL_DESTINATION = "destination";

    /** The reason of an egress refusal whose destination is no endpoint of the profile. */
    public static final String REASON_DESTINATION_NOT_ADMITTED = "destination_not_admitted";

    /** The reason of an egress refusal whose destination resolved to an address that is not public. */
    public static final String REASON_ADDRESS_NOT_PUBLIC = "address_not_public";

    /** The reason of an egress refusal whose destination could not be resolved. */
    public static final String REASON_NAME_UNRESOLVABLE = "name_unresolvable";

    /** The detail of a lock order violation that lists the lock paths the transaction held, in the lock order. */
    public static final String DETAIL_HELD = "held";

    /** The detail of a lock order violation that names the lock path the transaction asked for. */
    public static final String DETAIL_REQUESTED = "requested";

    /** The name of the event that records the repair of a torn last line of a JSONL store. */
    public static final String JSONL_TAIL_REPAIRED = "jsonl_tail_repaired";

    /** The name of the event that records the roll-forward of an interrupted transaction journal. */
    public static final String TRANSACTION_ROLLED_FORWARD = "transaction_rolled_forward";

    /** The name of the event that records one reconciliation of a write outside a scope at recovery. */
    public static final String CROSS_SCOPE_RECONCILED = "cross_scope_reconciled";

    /** The outcome of an action that was carried out. */
    public static final String OUTCOME_SUCCEEDED = "succeeded";

    /** The outcome of an action that was not carried out, or whose completion was not recorded. */
    public static final String OUTCOME_FAILED = "failed";

    /** The detail that names a store by its path. */
    public static final String DETAIL_STORE = "store";

    /** The detail of a tail repair that counts the bytes cut off the store. */
    public static final String DETAIL_TRUNCATED_BYTES = "truncated_bytes";

    /** The detail of a tail repair that holds the SHA-256 of the bytes cut off the store. */
    public static final String DETAIL_TRUNCATED_SHA256 = "truncated_sha256";

    /** The detail of a roll-forward that names the type of the scope, by its wire name. */
    public static final String DETAIL_SCOPE_TYPE = "scope_type";

    /** The detail of a roll-forward that names the scope; left out for a scope without an id. */
    public static final String DETAIL_SCOPE_ID = "scope_id";

    /**
     * The detail that names one record of a store mutation, unique per record: of a roll-forward the transaction of
     * the journal, of a tail repair the id of the repair, of an enrolment write, succeeded or not confirmed, the
     * transaction of the write, and of every record a scope transaction owes (a reconciliation, a client change, a
     * removed pending entry record) an id issued for that record alone. It is the deduplication key of the reader of
     * the audit log: a record handed over again after a failed or interrupted hand-over carries the same id, so the
     * reader drops the duplicate, and no two distinct records share one.
     */
    public static final String DETAIL_TRANSACTION_ID = "transaction_id";

    /** The detail of a roll-forward that lists the store paths of the journal's targets, in its order. */
    public static final String DETAIL_TARGETS = "targets";

    /** The detail of a cross-scope reconciliation that names the reconciliation rule that applied. */
    public static final String DETAIL_RECONCILIATION = "reconciliation";

    /** The name of the event that records an enrolment refused because it does not match its sidecar. */
    public static final String ENROLMENT_TAMPERED = "enrolment_tampered";

    /** The name of the event that records an enrolment file or sidecar refused by a per-use check. */
    public static final String ENROLMENT_INSECURE = "enrolment_insecure";

    /**
     * The name of the event that records an enrolment the runtime refused to sign or to use because a value violates
     * the enrolment rules.
     */
    public static final String ENROLMENT_INVALID = "enrolment_invalid";

    /** The name of the event that records an enrolment file and its sidecar written by {@code enrol}. */
    public static final String ENROLMENT_WRITTEN = "enrolment_written";

    /** The name of the event that records an enrolment file and its sidecar removed by {@code unenrol}. */
    public static final String ENROLMENT_REMOVED = "enrolment_removed";

    /** The name of the event that records the sidecar of an enrolment rewritten by {@code accept-edit enrolment}. */
    public static final String ENROLMENT_REBASELINED = "enrolment_rebaselined";

    /** The name of the event that records the release of a project. */
    public static final String PROJECT_RELEASED = "project_released";

    /** The name of the event that records the lesson-store entry rewritten by {@code accept-edit lesson}. */
    public static final String LESSON_REBASELINED = "lesson_rebaselined";

    /** The detail of a lesson re-baseline that names the lesson by its id. */
    public static final String DETAIL_LESSON_ID = "lesson_id";

    /** The detail of a lesson re-baseline that holds the recorded size, in bytes. */
    public static final String DETAIL_RECORDED_SIZE = "recorded_size";

    /** The detail of a lesson re-baseline that holds the recorded SHA-256. */
    public static final String DETAIL_RECORDED_SHA256 = "recorded_sha256";

    /** The detail of a lesson re-baseline that holds the current size, in bytes. */
    public static final String DETAIL_CURRENT_SIZE = "current_size";

    /** The detail of a lesson re-baseline that holds the current SHA-256. */
    public static final String DETAIL_CURRENT_SHA256 = "current_sha256";

    /** The name of the event that records an {@code unenrol} refused while the project has live work. */
    public static final String UNENROL_REFUSED = "unenrol_refused";

    /** The name of the event that records an accepted self-update of an enrolled harness (PM-EXEC-1). */
    public static final String HARNESS_UPDATED = "harness_updated";

    /** The name of the event that records the operator's pause of a plan (PM-WF-23). */
    public static final String PLAN_PAUSED = "plan_paused";

    /** The name of the event that records the operator's start of a paused or pausing plan (PM-WF-23). */
    public static final String PLAN_STARTED = "plan_started";

    /** The name of the event that records the end of a plan, the operator's or the release of its project (PM-WF-23). */
    public static final String PLAN_ENDED = "plan_ended";

    /** The name of the event that records one act taken on a hold (PM-WF-23; State Catalogue § Holds and Their Acts). */
    public static final String HOLD_ACTED = "hold_acted";

    /** The detail of a hold act that names the hold by its id. */
    public static final String DETAIL_HOLD_ID = "hold_id";

    /** The detail of a hold act that names the act taken, by its wire name. */
    public static final String DETAIL_ACT = "act";

    /** The name of the event that records the operator's change of a plan's own settings (PM-WF-25). */
    public static final String PLAN_SETTINGS_CHANGED = "plan_settings_changed";

    /** The detail of a plan's end that names its outcome by its wire name. */
    public static final String DETAIL_OUTCOME = "outcome";

    /**
     * The detail of a plan's end that names the operator's choice about an open pull request by its wire name, so
     * the choice a later reader owes an act on is recorded in the audit log and not only in the returned
     * confirmation (PLAN-CL-17 D8).
     */
    public static final String DETAIL_PULL_REQUEST = "pull_request";

    /** The detail of an operator act on a plan that names the plan by its id. */
    public static final String DETAIL_PLAN_ID = "plan_id";

    /**
     * The detail of a pause that names its point by its wire name: {@code now}, {@code after_task} or
     * {@code after_phase}.
     */
    public static final String DETAIL_POINT = "point";

    /** The detail of an operator act that names the channel it was taken on: {@code cli} or {@code web}. */
    public static final String DETAIL_CHANNEL = "channel";

    /** The detail of an operator act on the {@code web} channel that names the paired device. */
    public static final String DETAIL_DEVICE_ID = "device_id";

    /** The detail of a harness record that names the harness id of the harness. */
    public static final String DETAIL_HARNESS_ID = "harness_id";

    /** The detail of a harness self-update that holds the version the enrolment recorded before it. */
    public static final String DETAIL_OLD_VERSION = "old_version";

    /** The detail of a harness self-update that holds the digest the enrolment recorded before it. */
    public static final String DETAIL_OLD_SHA256 = "old_sha256";

    /** The detail of a harness self-update that holds the version the probe reported. */
    public static final String DETAIL_NEW_VERSION = "new_version";

    /** The detail of a harness self-update that holds the digest of the changed executable. */
    public static final String DETAIL_NEW_SHA256 = "new_sha256";

    /** The detail of a weights change that names the model whose weights identity changed. */
    public static final String DETAIL_MODEL = "model";

    /** The detail of a weights change that holds the identity the enrolment recorded before it. */
    public static final String DETAIL_OLD_WEIGHTS_ID = "old_weights_id";

    /** The detail of a weights change that holds the identity read now. */
    public static final String DETAIL_NEW_WEIGHTS_ID = "new_weights_id";

    /** The name of the event that mirrors a plan's {@code waiver_waived} line into the audit log. */
    public static final String WAIVER_WAIVED = "waiver_waived";

    /** The name of the event that mirrors a plan's {@code waiver_revoked} line into the audit log. */
    public static final String WAIVER_REVOKED = "waiver_revoked";

    /** The detail of a waiver record that names the waiver by its id. */
    public static final String DETAIL_WAIVER_ID = "waiver_id";

    /** The detail of a waiver record that names the waived gate identifier. */
    public static final String DETAIL_GATE = "gate";

    /** The detail of a waiver record that names the waiver mode. */
    public static final String DETAIL_MODE = "mode";

    /** The detail of a waiver record that names the reason class of the waiver. */
    public static final String DETAIL_REASON_CLASS = "reason_class";

    /** The name of the event that records one counted worker start failure of a role on a harness. */
    public static final String WORKER_START_FAILED = "worker_start_failed";

    /** The name of the event that records that repeated start failures stopped the starts of a role on a harness. */
    public static final String WORKER_STARTS_STOPPED = "worker_starts_stopped";

    /** The name of the event that records that a role is held at the usage limit of its harness's account. */
    public static final String WORKER_STARTS_HELD = "worker_starts_held";

    /** The detail of stopped worker starts that counts the consecutive failures. */
    public static final String DETAIL_START_FAILURES = "start_failures";

    /** The detail of held worker starts that names when the harness's account serves requests again. */
    public static final String DETAIL_RESETS_AT = "resets_at";

    /** The detail of a worker start failure that names the role whose start failed. */
    public static final String DETAIL_ROLE = "role";

    /** The detail of a worker start failure that names the harness whose start failed. */
    public static final String DETAIL_HARNESS = "harness";

    /**
     * The detail of a worker start failure that holds the failed worker's own error text, bounded and redacted by the
     * guard that reports it.
     */
    public static final String DETAIL_HARNESS_ERROR = "harness_error";

    /** The category of the events of the integrity and per-use checks. */
    public static final String CATEGORY_SECURITY = "security";

    /** The category of the events of the operator verbs. */
    public static final String CATEGORY_OPERATOR = "operator";

    /** The detail that names the project by its id. */
    public static final String DETAIL_PROJECT_ID = "project_id";

    /** The detail of a refusal that names why it was refused, and of an unconfirmed write why it is not confirmed. */
    public static final String DETAIL_REASON = "reason";

    /** The reason of an {@code unenrol} refused while the project has live work. */
    public static final String REASON_SCOPE_ACTIVE = "scope_active";

    /**
     * The reason of an operator write that was started and whose completion was not recorded: it failed, or the
     * process stopped before or after it took effect.
     */
    public static final String REASON_NOT_CONFIRMED = "not_confirmed";

    /**
     * The name of the event that records the directory of a pending entry the sweep removed as residue: every store of
     * the entry was absent from the workspace's sidecar and from the filesystem — a removal a stop cut off, or a
     * creation that never committed its first transaction — and the directory itself was left behind.
     */
    public static final String PENDING_ENTRY_REMOVED = "pending_entry_removed";

    /** The event of one removal of technical residue by the periodic sweep. */
    public static final String TECHNICAL_RESIDUE_REMOVED = "technical_residue_removed";

    /** The detail that names the identifier of a removed residue item. */
    public static final String DETAIL_ID = "id";

    /** The detail that names the positive evidence a residue removal rested on. */
    public static final String DETAIL_EVIDENCE = "evidence";

    /** The detail of a removed pending entry that names the entry by its id. */
    public static final String DETAIL_ENTRY_ID = "entry_id";

    /**
     * The detail of a removed pending entry that holds the instant the residue was removed, as
     * {@link Instant#toString()} writes it: ISO-8601 in UTC, with the fraction of a second omitted when it is zero and
     * 3, 6 or 9 digits otherwise. No schema file lists the key, because the audit schema declares {@code details} as an
     * open object; {@code AuditEventTest} and the sweep's test are its guards.
     */
    public static final String DETAIL_REMOVED_AT = "removed_at";

    /**
     * The name of the record a stalled plan or epic appends once per episode (PM-ARCH-8; Store Schemas § Audit Log,
     * Stall records).
     */
    public static final String PLAN_STALLED = "plan_stalled";

    /**
     * The name of the record a plan or epic whose stall-watched wait passed its bound appends once per episode
     * (PM-ARCH-8; Store Schemas § Audit Log, Stall and overdue records).
     */
    public static final String PLAN_OVERDUE = "plan_overdue";

    /** The name of the event that records one item the cleanup deleted. */
    public static final String CLEANUP_DELETED = "cleanup_deleted";

    /** The detail of a cleanup deletion that holds the size of the deleted item in bytes. */
    public static final String DETAIL_SIZE_BYTES = "size_bytes";

    /**
     * The record of one item the cleanup deleted (PM-ARCH-10; Store Schemas § Audit Log, Store deletions): a {@code
     * store} record with outcome {@code succeeded} carrying the kind and id of the item, its project where it has one,
     * the cleanup job, the channel of the operator's act and the size deleted in bytes.
     *
     * @param kind       the kind of the deleted item, by its wire name
     * @param id         the identifier of the deleted item
     * @param projectId  the project of the item; {@code null} for a report
     * @param jobId      the cleanup job that deleted the item
     * @param channel    the channel of the operator's decision: {@code cli} or {@code web}
     * @param sizeBytes  the size deleted, in bytes
     * @return the record of the deletion
     * @throws NullPointerException if a required argument is {@code null}
     */
    public static AuditEvent cleanupDeleted(String kind, String id, @Nullable String projectId, String jobId,
            String channel, long sizeBytes) {
        var details = new LinkedHashMap<String, Object>();
        details.put(DETAIL_KIND, Objects.requireNonNull(kind, DETAIL_KIND));
        details.put(DETAIL_ID, Objects.requireNonNull(id, DETAIL_ID));
        if (projectId != null) {
            details.put(DETAIL_PROJECT_ID, projectId);
        }
        details.put(DETAIL_JOB_ID, Objects.requireNonNull(jobId, DETAIL_JOB_ID));
        details.put(DETAIL_CHANNEL, Objects.requireNonNull(channel, DETAIL_CHANNEL));
        details.put(DETAIL_SIZE_BYTES, sizeBytes);
        return new AuditEvent(CLEANUP_DELETED, CATEGORY_STORE, OUTCOME_SUCCEEDED, details);
    }

    /** The detail of a stall record that names the state the scope rests in. */
    public static final String DETAIL_STATE = "state";

    /** The detail of a stall record that names its closed cause. */
    public static final String DETAIL_CAUSE = "cause";

    /** The detail of a stall record that holds the instant of the last transition or task progress. */
    public static final String DETAIL_IDLE_SINCE = "idle_since";

    /** The detail of a stall record that holds the seconds since that instant. */
    public static final String DETAIL_IDLE_SECONDS = "idle_seconds";

    /** The detail of an overdue record that names the wait's reason from the closed set of Wait Attribution. */
    public static final String DETAIL_WAIT_REASON = "wait_reason";

    /** The detail of an overdue record that carries what the scope awaits as the hold record carries it. */
    public static final String DETAIL_AWAITED = "awaited";

    /** The detail of an overdue record that holds the instant the scope became overdue. */
    public static final String DETAIL_OVERDUE_SINCE = "overdue_since";

    /**
     * The detail of a stall record that lists the call-site state ids of the scope's call stack, from the root frame
     * outward; left out at the root frame.
     */
    public static final String DETAIL_CALL_PATH = "call_path";

    /**
     * The detail of a stall record that holds the plan instance version in force; left out for an epic and for a plan
     * that composed none.
     */
    public static final String DETAIL_INSTANCE_VERSION = "instance_version";

    /** The detail of a stall record that names the job the scope awaits; left out when the scope awaits none. */
    public static final String DETAIL_JOB_ID = "job_id";

    /** The detail of a stall record that names the queue task the scope awaits; left out when it awaits none. */
    public static final String DETAIL_QUEUE_TASK_ID = "queue_task_id";

    /** The name of the transaction id argument, as a null check reports it. */
    private static final String TRANSACTION_ID_ARGUMENT = "transactionId";

    /** The name of the project id argument, as a null check reports it. */
    private static final String PROJECT_ID_ARGUMENT = "projectId";

    /**
     * @throws NullPointerException if a component, a detail key or a detail value is {@code null}
     */
    public AuditEvent {
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(outcome, DETAIL_OUTCOME);
        details = Map.copyOf(details);
    }

    /**
     * @param held      the keys the transaction held, in the lock order
     * @param requested the key that was refused
     * @return the record of the refused acquisition, with the lock paths of the held and of the requested key
     */
    public static AuditEvent lockOrderViolation(List<LockKey> held, LockKey requested) {
        var heldPaths = held.stream().map(AuditEvent::lockPath).toList();
        return new AuditEvent(LOCK_ORDER_VIOLATION, CATEGORY_STORE, OUTCOME_REFUSED,
                Map.of(DETAIL_HELD, heldPaths, DETAIL_REQUESTED, lockPath(requested)));
    }

    /**
     * @param store           the JSONL store whose torn last line was cut off
     * @param truncatedBytes  the number of bytes cut off
     * @param truncatedSha256 the SHA-256 of the bytes cut off, in lower-case hex
     * @param transactionId   the id of the repair, by which a record handed over again is recognised as the same
     * @return the record of the repair
     */
    public static AuditEvent jsonlTailRepaired(Path store, long truncatedBytes, String truncatedSha256,
            String transactionId) {
        Objects.requireNonNull(store, DETAIL_STORE);
        return new AuditEvent(JSONL_TAIL_REPAIRED, CATEGORY_STORE, OUTCOME_SUCCEEDED,
                Map.of(DETAIL_STORE, store.toString(), DETAIL_TRUNCATED_BYTES, truncatedBytes,
                        DETAIL_TRUNCATED_SHA256, truncatedSha256, DETAIL_TRANSACTION_ID, transactionId));
    }

    /**
     * @param scopeType     the wire name of the type of the scope ({@code plan}, {@code epic}, {@code workspace},
     *                      {@code lessons})
     * @param scopeId       the id of the scope; {@code null} for a scope without an id, which leaves the detail out
     * @param transactionId the transaction of the journal
     * @param targets       the store paths of the journal's targets, in its order
     * @return the record of the roll-forward
     */
    public static AuditEvent transactionRolledForward(String scopeType, @Nullable String scopeId,
            String transactionId, List<String> targets) {
        var details = new HashMap<String, Object>();
        details.put(DETAIL_SCOPE_TYPE, scopeType);
        if (scopeId != null) {
            details.put(DETAIL_SCOPE_ID, scopeId);
        }
        details.put(DETAIL_TRANSACTION_ID, transactionId);
        details.put(DETAIL_TARGETS, List.copyOf(targets));
        return new AuditEvent(TRANSACTION_ROLLED_FORWARD, CATEGORY_STORE, OUTCOME_SUCCEEDED, details);
    }

    /**
     * @param reconciliation the reconciliation rule that applied
     * @param store          the store it wrote
     * @param transactionId  the id of this one record, issued by the transaction that writes the store and distinct
     *                       from its own id; the deduplication key by which a record handed over again is recognised
     *                       as the same
     * @return the record of the reconciliation
     */
    public static AuditEvent crossScopeReconciled(String reconciliation, String store, String transactionId) {
        return new AuditEvent(CROSS_SCOPE_RECONCILED, CATEGORY_STORE, OUTCOME_SUCCEEDED,
                Map.of(DETAIL_RECONCILIATION, reconciliation, DETAIL_STORE, store, DETAIL_TRANSACTION_ID,
                        transactionId));
    }

    /**
     * The record the sweep owes for every pending entry whose directory it removes as residue: the entry, the
     * directory, and the instant of the sweep's run. It is owed by the workspace transaction that removes the residue,
     * under an id of its own, so two directories removed in one run carry two ids.
     *
     * @param entryId       the id of the entry
     * @param directory     the directory, relative to the path base of the workspace scope
     * @param removedAt     the instant of the sweep's run
     * @param transactionId the id of this one record, issued by the transaction that removes the residue and distinct
     *                      from its own id; the deduplication key by which a record handed over again is recognised
     *                      as the same
     * @return the record of the removal
     * @throws NullPointerException if an argument is {@code null}
     */
    public static AuditEvent pendingEntryRemoved(String entryId, String directory, Instant removedAt,
            String transactionId) {
        return new AuditEvent(PENDING_ENTRY_REMOVED, CATEGORY_STORE, OUTCOME_SUCCEEDED,
                Map.of(DETAIL_ENTRY_ID, Objects.requireNonNull(entryId, "entryId"), DETAIL_STORE,
                        Objects.requireNonNull(directory, DETAIL_STORE), DETAIL_REMOVED_AT,
                        Objects.requireNonNull(removedAt, "removedAt").toString(), DETAIL_TRANSACTION_ID,
                        Objects.requireNonNull(transactionId, TRANSACTION_ID_ARGUMENT)));
    }

    /**
     * The record of one removal of technical residue by the periodic sweep (Timeouts &amp; Budgets § Retention &amp;
     * Rotation, Store Schemas § Evidence-Based Removal Sweeps): the kind of the removed item, its identifier, the
     * positive evidence the selection rested on, and the instant of the run. Each removed item carries one record.
     *
     * @param kind          the closed kind of the removed item, for example {@code workspace_rows.closed_finding}
     * @param id            the identifier of the removed item
     * @param evidence      the positive end evidence the removal rested on
     * @param removedAt     the instant of the sweep's run
     * @param transactionId the id of this one record, by which a record handed over again is recognised as the same
     * @return the record of the removal
     * @throws NullPointerException if an argument is {@code null}
     */
    public static AuditEvent technicalResidueRemoved(String kind, String id, String evidence, Instant removedAt,
            String transactionId) {
        return new AuditEvent(TECHNICAL_RESIDUE_REMOVED, CATEGORY_STORE, OUTCOME_SUCCEEDED,
                Map.of(DETAIL_KIND, Objects.requireNonNull(kind, "kind"), DETAIL_ID, Objects.requireNonNull(id, "id"),
                        DETAIL_EVIDENCE, Objects.requireNonNull(evidence, DETAIL_EVIDENCE), DETAIL_REMOVED_AT,
                        Objects.requireNonNull(removedAt, "removedAt").toString(), DETAIL_TRANSACTION_ID,
                        Objects.requireNonNull(transactionId, TRANSACTION_ID_ARGUMENT)));
    }

    /**
     * The one {@code plan_stalled} record of a stall episode (PM-ARCH-8; Store Schemas § Audit Log, Stall records): a
     * {@code transition} record with outcome {@code warning}, the scope, the state the scope rests in, the closed cause,
     * the idle span, the scope's position and the correlation ids {@code job_id}, {@code queue_task_id} and
     * {@code generation_id} that the scope's status names. It is operator and metrics
     * data only and never part of a model-facing representation.
     *
     * @param scopeType       the type of the scope, {@code plan} or {@code epic}
     * @param scopeId         the id of the plan or epic
     * @param state           the state the scope rests in
     * @param cause           the closed cause of the stall
     * @param idleSince       the instant of the last transition or task progress
     * @param idleSeconds     the seconds since that instant
     * @param callPath        the call-site state ids of the scope's call stack, from the root frame outward; empty at
     *                        the root frame, which leaves the detail out
     * @param instanceVersion the plan instance version in force, {@code null} for an epic or a plan that composed none
     * @param transactionId   the id this one stall record carries in the audit log, unique per record and distinct
     *                        from the transaction of the transition that caused the stall, because the reader of the
     *                        log drops a record whose id it has already seen; {@code null} when the caller issues none.
     *                        The hold's {@code transaction_id} — the transaction of the scope's last transition — is
     *                        never written here; the hold's job, queue-task and generation ids are the details of the
     *                        same names
     * @param jobId           the job the scope awaits, {@code null} when it awaits none
     * @param queueTaskId     the queue task the scope awaits, {@code null} when it awaits none
     * @param generationId    the worker generation the scope awaits, {@code null} when it awaits none
     * @return the record of the stall
     * @throws NullPointerException if a required component is {@code null}
     */
    // java:S107 does not apply: the factory writes one detail per member of the hold record the specification lists,
    // one argument per detail, so a grouping type would hide which detail a caller sets.
    @SuppressWarnings("java:S107")
    public static AuditEvent planStalled(String scopeType, String scopeId, String state, String cause,
            Instant idleSince, long idleSeconds, List<String> callPath, @Nullable Integer instanceVersion,
            @Nullable String transactionId, @Nullable String jobId, @Nullable String queueTaskId,
            @Nullable String generationId) {
        var details = new LinkedHashMap<String, Object>();
        details.put(DETAIL_SCOPE_TYPE, Objects.requireNonNull(scopeType, DETAIL_SCOPE_TYPE));
        details.put(DETAIL_SCOPE_ID, Objects.requireNonNull(scopeId, DETAIL_SCOPE_ID));
        details.put(DETAIL_STATE, Objects.requireNonNull(state, DETAIL_STATE));
        details.put(DETAIL_CAUSE, Objects.requireNonNull(cause, DETAIL_CAUSE));
        details.put(DETAIL_IDLE_SINCE, Objects.requireNonNull(idleSince, "idleSince").toString());
        details.put(DETAIL_IDLE_SECONDS, idleSeconds);
        var path = List.copyOf(Objects.requireNonNull(callPath, "callPath"));
        if (!path.isEmpty()) {
            details.put(DETAIL_CALL_PATH, path);
        }
        putIfPresent(details, DETAIL_INSTANCE_VERSION, instanceVersion);
        putIfPresent(details, DETAIL_TRANSACTION_ID, transactionId);
        putIfPresent(details, DETAIL_JOB_ID, jobId);
        putIfPresent(details, DETAIL_QUEUE_TASK_ID, queueTaskId);
        putIfPresent(details, DETAIL_GENERATION_ID, generationId);
        return new AuditEvent(PLAN_STALLED, CATEGORY_TRANSITION, OUTCOME_WARNING, details);
    }

    /**
     * The one {@code plan_overdue} record of an overdue episode (PM-ARCH-8; Store Schemas § Audit Log, Stall and
     * overdue records): a {@code transition} record with outcome {@code warning}, the scope, the state the scope rests
     * in, the closed cause, the wait's reason, what the scope awaits as the hold record carries it, the instant the
     * scope became overdue and the correlation ids that apply. It is operator and metrics data only and never part of
     * a model-facing representation.
     *
     * @param scopeType     the type of the scope, {@code plan} or {@code epic}
     * @param scopeId       the id of the plan or epic
     * @param state         the state the scope rests in
     * @param cause         the closed cause: {@code no_change} or {@code long_running}
     * @param waitReason    the wait's reason from the closed set of Wait Attribution, for a CI wait {@code ci}
     * @param awaited       what the scope awaits, as the hold record carries it: the wire keys {@code kind},
     *                      {@code id}, {@code since}, {@code duration} and {@code last_change}, the last two absent
     *                      where none is known
     * @param overdueSince  the instant the scope became overdue
     * @param transactionId the id this one overdue record carries in the audit log, unique per record; {@code null}
     *                      when the caller issues none. The hold's {@code transaction_id} — the transaction of the
     *                      scope's last transition — is never written here.
     * @param jobId         the job the scope awaits, {@code null} when it awaits none
     * @param queueTaskId   the queue task the scope awaits, {@code null} when it awaits none
     * @param generationId  the worker generation the scope awaits, {@code null} when it awaits none
     * @return the record of the overdue episode
     * @throws NullPointerException if a required component is {@code null}
     */
    // java:S107 does not apply: the factory writes one detail per member the specification lists, one argument per
    // detail, so a grouping type would hide which detail a caller sets.
    @SuppressWarnings("java:S107")
    public static AuditEvent planOverdue(String scopeType, String scopeId, String state, String cause,
            String waitReason, Map<String, Object> awaited, Instant overdueSince, @Nullable String transactionId,
            @Nullable String jobId, @Nullable String queueTaskId, @Nullable String generationId) {
        var details = new LinkedHashMap<String, Object>();
        details.put(DETAIL_SCOPE_TYPE, Objects.requireNonNull(scopeType, DETAIL_SCOPE_TYPE));
        details.put(DETAIL_SCOPE_ID, Objects.requireNonNull(scopeId, DETAIL_SCOPE_ID));
        details.put(DETAIL_STATE, Objects.requireNonNull(state, DETAIL_STATE));
        details.put(DETAIL_CAUSE, Objects.requireNonNull(cause, DETAIL_CAUSE));
        details.put(DETAIL_WAIT_REASON, Objects.requireNonNull(waitReason, "waitReason"));
        details.put(DETAIL_AWAITED, Map.copyOf(Objects.requireNonNull(awaited, DETAIL_AWAITED)));
        details.put(DETAIL_OVERDUE_SINCE, Objects.requireNonNull(overdueSince, "overdueSince").toString());
        putIfPresent(details, DETAIL_TRANSACTION_ID, transactionId);
        putIfPresent(details, DETAIL_JOB_ID, jobId);
        putIfPresent(details, DETAIL_QUEUE_TASK_ID, queueTaskId);
        putIfPresent(details, DETAIL_GENERATION_ID, generationId);
        return new AuditEvent(PLAN_OVERDUE, CATEGORY_TRANSITION, OUTCOME_WARNING, details);
    }

    /**
     * The record of a destination the worker egress proxy refused, one per refusal, carrying the worker generation,
     * the refused {@code host:port} and the closed reason of the refusal (PM-SEC-5, Job Runtime § Worker Egress Proxy).
     *
     * @param generationId the worker's generation id
     * @param destination  the refused destination, as requested
     * @param reason       the closed reason: {@link #REASON_DESTINATION_NOT_ADMITTED},
     *                     {@link #REASON_ADDRESS_NOT_PUBLIC} or {@link #REASON_NAME_UNRESOLVABLE}
     * @return the record of the refusal
     * @throws NullPointerException if an argument is {@code null}
     */
    public static AuditEvent egressRefused(String generationId, String destination, String reason) {
        return new AuditEvent(EGRESS_REFUSED, CATEGORY_SECURITY, OUTCOME_REFUSED,
                Map.of(DETAIL_GENERATION_ID, Objects.requireNonNull(generationId, "generationId"), DETAIL_DESTINATION,
                        Objects.requireNonNull(destination, DETAIL_DESTINATION), DETAIL_REASON,
                        Objects.requireNonNull(reason, DETAIL_REASON)));
    }

    /**
     * The record of a destination a build or project-script job's egress proxy refused, naming the job.
     *
     * @param jobId       the job id
     * @param destination the refused destination, as requested
     * @param reason      the closed reason
     * @return the record of the refusal
     * @throws NullPointerException if an argument is {@code null}
     */
    public static AuditEvent egressRefusedJob(String jobId, String destination, String reason) {
        return new AuditEvent(EGRESS_REFUSED, CATEGORY_SECURITY, OUTCOME_REFUSED,
                Map.of(DETAIL_JOB_ID, Objects.requireNonNull(jobId, "jobId"), DETAIL_DESTINATION,
                        Objects.requireNonNull(destination, DETAIL_DESTINATION), DETAIL_REASON,
                        Objects.requireNonNull(reason, DETAIL_REASON)));
    }

    /**
     * @param projectId the enrolled project whose build network is opened
     * @return the operator record of the open build network opt-in
     * @throws NullPointerException if the project id is {@code null}
     */
    public static AuditEvent buildNetworkOpened(String projectId) {
        return buildNetwork(BUILD_NETWORK_OPENED, projectId, null);
    }

    /**
     * @param projectId     the enrolled project whose build network is opened
     * @param transactionId the transaction id of the enrolment write that opened it
     * @return the operator record of the open build network opt-in, owed with its enrolment write
     * @throws NullPointerException if an argument is {@code null}
     */
    public static AuditEvent buildNetworkOpened(String projectId, String transactionId) {
        return buildNetwork(BUILD_NETWORK_OPENED, projectId,
                Objects.requireNonNull(transactionId, TRANSACTION_ID_ARGUMENT));
    }

    /**
     * @param projectId the enrolled project whose build network is closed again
     * @return the operator record of the cleared open build network opt-in
     * @throws NullPointerException if the project id is {@code null}
     */
    public static AuditEvent buildNetworkClosed(String projectId) {
        return buildNetwork(BUILD_NETWORK_CLOSED, projectId, null);
    }

    /**
     * @param projectId     the enrolled project whose build network is closed again
     * @param transactionId the transaction id of the enrolment write that closed it
     * @return the operator record of the cleared open build network opt-in, owed with its enrolment write
     * @throws NullPointerException if an argument is {@code null}
     */
    public static AuditEvent buildNetworkClosed(String projectId, String transactionId) {
        return buildNetwork(BUILD_NETWORK_CLOSED, projectId,
                Objects.requireNonNull(transactionId, TRANSACTION_ID_ARGUMENT));
    }

    private static AuditEvent buildNetwork(String event, String projectId, @Nullable String transactionId) {
        var details = new LinkedHashMap<String, Object>();
        details.put(DETAIL_PROJECT_ID, Objects.requireNonNull(projectId, PROJECT_ID_ARGUMENT));
        if (transactionId != null) {
            details.put(DETAIL_TRANSACTION_ID, transactionId);
        }
        return new AuditEvent(event, CATEGORY_OPERATOR, OUTCOME_SUCCEEDED, Map.copyOf(details));
    }

    /**
     * @param projectId the enrolled project
     * @param reason    what failed: the HMAC, the recorded size or SHA-256, a sidecar without its file, a file without
     *                  its sidecar
     * @return the record of the enrolment refused as tampered
     */
    public static AuditEvent enrolmentTampered(String projectId, String reason) {
        return refusal(ENROLMENT_TAMPERED, CATEGORY_SECURITY, projectId, reason);
    }

    /**
     * @param projectId the enrolled project
     * @param reason    what failed: a foreign owner, a mode broader than {@code 0600}, a symbolic link
     * @return the record of the enrolment refused by a per-use check
     */
    public static AuditEvent enrolmentInsecure(String projectId, String reason) {
        return refusal(ENROLMENT_INSECURE, CATEGORY_SECURITY, projectId, reason);
    }

    /**
     * @param projectId the enrolled project
     * @param reason    which enrolment rule a value violates, or which strict read of the enrolment file or its
     *                  sidecar refused it
     * @return the record of the enrolment refused as invalid
     */
    public static AuditEvent enrolmentInvalid(String projectId, String reason) {
        return refusal(ENROLMENT_INVALID, CATEGORY_SECURITY, projectId, reason);
    }

    /**
     * @param projectId     the enrolled project
     * @param transactionId the transaction of the write, by which a record handed over again is recognised as the
     *                      same
     * @return the record of the enrolment file and its sidecar written
     * @throws NullPointerException if the project id or the transaction id is {@code null}
     */
    public static AuditEvent enrolmentWritten(String projectId, String transactionId) {
        return operatorSucceeded(ENROLMENT_WRITTEN, projectId, transactionId);
    }

    /**
     * @param projectId     the unenrolled project
     * @param transactionId the transaction of the removal, by which a record handed over again is recognised as the
     *                      same
     * @return the record of the enrolment file and its sidecar removed
     * @throws NullPointerException if the project id or the transaction id is {@code null}
     */
    public static AuditEvent enrolmentRemoved(String projectId, String transactionId) {
        return operatorSucceeded(ENROLMENT_REMOVED, projectId, transactionId);
    }

    /**
     * @param projectId     the enrolled project
     * @param transactionId the transaction of the re-baseline, by which a record handed over again is recognised as
     *                      the same
     * @return the record of the sidecar of the enrolment rewritten over the current file
     * @throws NullPointerException if the project id or the transaction id is {@code null}
     */
    public static AuditEvent enrolmentRebaselined(String projectId, String transactionId) {
        return operatorSucceeded(ENROLMENT_REBASELINED, projectId, transactionId);
    }

    /**
     * The record of the release of a project (PM-MIG-5): an {@code operator} record with the project, the operator's
     * reason, the channel and, on the {@code web} channel, the paired device. It is owed like the other enrolment
     * writes, so its unconfirmed form carries the reason {@code not_confirmed} in the place of the operator's.
     *
     * @param projectId     the released project
     * @param reason        the operator's reason
     * @param channel       the channel of the act: {@code cli} or {@code web}
     * @param deviceId      the paired device of a {@code web} act; {@code null} where there is none
     * @param transactionId the transaction of the release, by which a record handed over again is recognised as the
     *                      same
     * @return the record of the release
     * @throws NullPointerException if a required argument is {@code null}
     */
    public static AuditEvent projectReleased(String projectId, String reason, String channel,
            @Nullable String deviceId, String transactionId) {
        var details = new LinkedHashMap<String, Object>();
        details.put(DETAIL_PROJECT_ID, Objects.requireNonNull(projectId, PROJECT_ID_ARGUMENT));
        details.put(DETAIL_REASON, Objects.requireNonNull(reason, DETAIL_REASON));
        details.put(DETAIL_CHANNEL, Objects.requireNonNull(channel, DETAIL_CHANNEL));
        putIfPresent(details, DETAIL_DEVICE_ID, deviceId);
        details.put(DETAIL_TRANSACTION_ID, Objects.requireNonNull(transactionId, TRANSACTION_ID_ARGUMENT));
        return new AuditEvent(PROJECT_RELEASED, CATEGORY_OPERATOR, OUTCOME_SUCCEEDED, details);
    }

    /**
     * The record of the operator's {@code accept-edit} of a lesson: the sidecar entry of the lesson was re-baselined
     * over the file as the operator was shown it, with the path and the recorded and current size and SHA-256 of the
     * file.
     *
     * @param lessonId      the lesson accepted
     * @param storePath     the file of the lesson, as the operator was shown it
     * @param recorded      the digest the sidecar recorded before the act
     * @param current       the digest of the file the operator accepted
     * @param transactionId the id of this one record, by which a record handed over again is recognised as the same
     * @return the record of the re-baseline
     * @throws NullPointerException if a required argument is {@code null}
     */
    public static AuditEvent lessonRebaselined(String lessonId, String storePath, StoreDigest recorded,
            StoreDigest current, String transactionId) {
        var details = new LinkedHashMap<String, Object>();
        details.put(DETAIL_LESSON_ID, Objects.requireNonNull(lessonId, DETAIL_LESSON_ID));
        details.put(DETAIL_STORE, Objects.requireNonNull(storePath, DETAIL_STORE));
        details.put(DETAIL_RECORDED_SIZE, Objects.requireNonNull(recorded, "recorded").size());
        details.put(DETAIL_RECORDED_SHA256, recorded.sha256());
        details.put(DETAIL_CURRENT_SIZE, Objects.requireNonNull(current, "current").size());
        details.put(DETAIL_CURRENT_SHA256, current.sha256());
        details.put(DETAIL_TRANSACTION_ID, Objects.requireNonNull(transactionId, TRANSACTION_ID_ARGUMENT));
        return new AuditEvent(LESSON_REBASELINED, CATEGORY_OPERATOR, OUTCOME_SUCCEEDED, details);
    }

    /**
     * @param projectId the project whose {@code unenrol} was refused
     * @return the record of the {@code unenrol} refused with {@link #REASON_SCOPE_ACTIVE}
     */
    public static AuditEvent unenrolRefused(String projectId) {
        return refusal(UNENROL_REFUSED, CATEGORY_OPERATOR, projectId, REASON_SCOPE_ACTIVE);
    }

    /**
     * The record of the operator's pause of a plan (PM-WF-23; Runtime Lifecycle § Pausing and Starting a Plan): an
     * {@code operator} record with outcome {@code succeeded} and the details the audit log expects of an operator act
     * on a plan — the plan, the pause point, the channel and, on the {@code web} channel, the paired device — beside
     * the id of this one record. The factory writes only what the act knows: the operating-system principal is the
     * transport's and is not part of the act's request. A pause the plan's activity does not offer is refused before
     * it writes, so a record always names a pause that took effect.
     *
     * @param planId        the paused plan
     * @param point         the pause point, by its wire name: {@code now}, {@code after_task} or {@code after_phase}
     * @param channel       the channel of the act: {@code cli} or {@code web}
     * @param deviceId      the paired device of a {@code web} act; {@code null} on the {@code cli} channel
     * @param transactionId the id of this one record, issued by the transaction that writes the pause; the
     *                      deduplication key by which a record handed over again is recognised as the same
     * @return the record of the pause
     * @throws NullPointerException if a required argument is {@code null}
     */
    public static AuditEvent planPaused(String planId, String point, String channel, @Nullable String deviceId,
            String transactionId) {
        var details = planActivityDetails(planId, channel, deviceId, transactionId);
        details.put(DETAIL_POINT, Objects.requireNonNull(point, DETAIL_POINT));
        return new AuditEvent(PLAN_PAUSED, CATEGORY_OPERATOR, OUTCOME_SUCCEEDED, details);
    }

    /**
     * The record of the operator's start of a paused or pausing plan (PM-WF-23; Runtime Lifecycle § Pausing and
     * Starting a Plan): an {@code operator} record with outcome {@code succeeded} and the details the audit log
     * expects of an operator act on a plan — the plan, the channel and, on the {@code web} channel, the paired device —
     * beside the id of this one record. A start the plan's activity does not offer is refused before it writes, so a
     * record always names a start that took effect.
     *
     * @param planId        the started plan
     * @param channel       the channel of the act: {@code cli} or {@code web}
     * @param deviceId      the paired device of a {@code web} act; {@code null} on the {@code cli} channel
     * @param transactionId the id of this one record, issued by the transaction that clears the pause; the
     *                      deduplication key by which a record handed over again is recognised as the same
     * @return the record of the start
     * @throws NullPointerException if a required argument is {@code null}
     */
    public static AuditEvent planStarted(String planId, String channel, @Nullable String deviceId,
            String transactionId) {
        return new AuditEvent(PLAN_STARTED, CATEGORY_OPERATOR, OUTCOME_SUCCEEDED,
                planActivityDetails(planId, channel, deviceId, transactionId));
    }

    /**
     * The record of the end of a plan (PM-WF-23; State Catalogue § Cancelling and Abandoning Archive): an
     * {@code operator} record with outcome {@code succeeded} and the details the audit log expects of an operator act on
     * a plan — the plan, the channel and, on the {@code web} channel, the paired device — beside the outcome, the reason
     * and the id of this one record. The reason is the operator's of a cancel or abandon, and the release's or the
     * integrity resolution's otherwise; it is written here because the status carries no reason member for a plan.
     *
     * @param planId        the ended plan
     * @param outcome       the outcome by its wire name
     * @param reason        why the plan ends
     * @param channel       the channel of the act: {@code cli}, {@code web} or {@code server}
     * @param deviceId      the paired device of a {@code web} act; {@code null} on the other channels
     * @param pullRequest   the operator's choice about an open pull request, by its wire name
     * @param transactionId the id of this one record, issued by the transaction that writes the outcome
     * @return the record of the end
     * @throws NullPointerException if a required argument is {@code null}
     */
    public static AuditEvent planEnded(String planId, String outcome, String reason, String channel,
            @Nullable String deviceId, String pullRequest, String transactionId) {
        var details = planActivityDetails(planId, channel, deviceId, transactionId);
        details.put(DETAIL_OUTCOME, Objects.requireNonNull(outcome, DETAIL_OUTCOME));
        details.put(DETAIL_REASON, Objects.requireNonNull(reason, DETAIL_REASON));
        details.put(DETAIL_PULL_REQUEST, Objects.requireNonNull(pullRequest, "pullRequest"));
        return new AuditEvent(PLAN_ENDED, CATEGORY_OPERATOR, OUTCOME_SUCCEEDED, details);
    }

    /**
     * The record of one act taken on a hold (PM-WF-23; State Catalogue § Holds and Their Acts): an {@code operator}
     * record whose outcome is {@code succeeded}, or {@code failed} for an act its seam refused (a spent re-offer
     * budget, a store that still does not verify), with the details every operator act carries — the scope, the
     * channel and, on the {@code web} channel, the paired device — beside the hold, its kind and cause, the act and
     * the operator's reason.
     *
     * @param scopeType     the type of the scope, {@code plan} or {@code epic}
     * @param scopeId       the id of the plan or epic
     * @param holdId        the id of the hold the act was taken on
     * @param kind          the kind of the hold, by its wire name
     * @param cause         the cause of the hold, by its wire name
     * @param act           the act taken, by its wire name
     * @param channel       the channel of the act: {@code cli} or {@code web}
     * @param deviceId      the paired device of a {@code web} act; {@code null} on the {@code cli} channel
     * @param reason        the operator's reason of the act
     * @param outcome       whether the act took effect: {@link #OUTCOME_SUCCEEDED} or {@link #OUTCOME_FAILED} for an
     *                      act its seam refused (a spent re-offer budget, a store that still does not verify)
     * @param transactionId the id of this one record
     * @return the record of the act
     * @throws NullPointerException     if a required argument is {@code null}
     * @throws IllegalArgumentException if the outcome is neither {@code succeeded} nor {@code failed}
     */
    public static AuditEvent holdActed(String scopeType, String scopeId, String holdId, String kind, String cause,
            String act, String channel, @Nullable String deviceId, String reason, String outcome,
            String transactionId) {
        var details = new LinkedHashMap<String, Object>();
        details.put(DETAIL_SCOPE_TYPE, Objects.requireNonNull(scopeType, DETAIL_SCOPE_TYPE));
        details.put(DETAIL_SCOPE_ID, Objects.requireNonNull(scopeId, DETAIL_SCOPE_ID));
        details.put(DETAIL_HOLD_ID, Objects.requireNonNull(holdId, "holdId"));
        details.put(DETAIL_KIND, Objects.requireNonNull(kind, "kind"));
        details.put(DETAIL_CAUSE, Objects.requireNonNull(cause, DETAIL_CAUSE));
        details.put(DETAIL_ACT, Objects.requireNonNull(act, "act"));
        details.put(DETAIL_CHANNEL, Objects.requireNonNull(channel, DETAIL_CHANNEL));
        if (deviceId != null) {
            details.put(DETAIL_DEVICE_ID, deviceId);
        }
        details.put(DETAIL_REASON, Objects.requireNonNull(reason, DETAIL_REASON));
        details.put(DETAIL_TRANSACTION_ID, Objects.requireNonNull(transactionId, TRANSACTION_ID_ARGUMENT));
        var checkedOutcome = Objects.requireNonNull(outcome, DETAIL_OUTCOME);
        if (!OUTCOME_SUCCEEDED.equals(checkedOutcome) && !OUTCOME_FAILED.equals(checkedOutcome)) {
            throw new IllegalArgumentException("'outcome' is neither succeeded nor failed: " + checkedOutcome);
        }
        return new AuditEvent(HOLD_ACTED, CATEGORY_OPERATOR, checkedOutcome, details);
    }

    /**
     * The record of the operator's change of a plan's own settings (PM-WF-25; Store Schemas § Plan Overrides): an
     * {@code operator} record with outcome {@code succeeded} and the details the audit log expects of an operator act on
     * a plan — the plan, the channel and, on the {@code web} channel, the paired device — beside the id of this one
     * record. The values themselves are the document's, not the audit record's.
     *
     * @param planId        the plan whose settings changed
     * @param channel       the channel of the act: {@code cli}, {@code web} or {@code server}
     * @param deviceId      the paired device of a {@code web} act; {@code null} on the other channels
     * @param transactionId the id of this one record, issued by the transaction that writes the document
     * @return the record of the change
     * @throws NullPointerException if a required argument is {@code null}
     */
    public static AuditEvent planSettingsChanged(String planId, String channel, @Nullable String deviceId,
            String transactionId) {
        return new AuditEvent(PLAN_SETTINGS_CHANGED, CATEGORY_OPERATOR, OUTCOME_SUCCEEDED,
                planActivityDetails(planId, channel, deviceId, transactionId));
    }

    /** The details every operator act on a plan carries; the pause adds its point. */
    private static Map<String, Object> planActivityDetails(String planId, String channel, @Nullable String deviceId,
            String transactionId) {
        var details = new HashMap<String, Object>();
        details.put(DETAIL_PLAN_ID, Objects.requireNonNull(planId, DETAIL_PLAN_ID));
        details.put(DETAIL_CHANNEL, Objects.requireNonNull(channel, DETAIL_CHANNEL));
        if (deviceId != null) {
            details.put(DETAIL_DEVICE_ID, deviceId);
        }
        details.put(DETAIL_TRANSACTION_ID, Objects.requireNonNull(transactionId, TRANSACTION_ID_ARGUMENT));
        return details;
    }

    /**
     * The record that mirrors one {@code waiver_waived} line of a plan's {@code waivers.jsonl} (Store Schemas § Audit
     * Log, Waiver records): an {@code operator} record with outcome {@code succeeded} and the project, the plan, the
     * waiver, the gate, the mode and the reason class.
     *
     * @param projectId   the project the plan belongs to
     * @param planId      the plan whose gate was waived
     * @param waiverId    the id of the waiver
     * @param gate        the waived gate identifier
     * @param mode        the mode of the waiver
     * @param reasonClass the reason class of the waiver
     * @return the record of the mirror
     * @throws NullPointerException if an argument is {@code null}
     */
    public static AuditEvent waiverWaived(String projectId, String planId, String waiverId, String gate, String mode,
            String reasonClass) {
        return waiver(WAIVER_WAIVED, projectId, planId, waiverId, gate, mode, reasonClass);
    }

    /**
     * The record that mirrors one {@code waiver_revoked} line of a plan's {@code waivers.jsonl} (Store Schemas § Audit
     * Log, Waiver records): an {@code operator} record with outcome {@code succeeded} and the project, the plan, the
     * waiver, the gate, the mode and the reason class.
     *
     * @param projectId   the project the plan belongs to
     * @param planId      the plan whose waiver was revoked
     * @param waiverId    the id of the waiver
     * @param gate        the gate identifier
     * @param mode        the mode of the waiver
     * @param reasonClass the reason class of the waiver
     * @return the record of the mirror
     * @throws NullPointerException if an argument is {@code null}
     */
    public static AuditEvent waiverRevoked(String projectId, String planId, String waiverId, String gate, String mode,
            String reasonClass) {
        return waiver(WAIVER_REVOKED, projectId, planId, waiverId, gate, mode, reasonClass);
    }

    private static AuditEvent waiver(String event, String projectId, String planId, String waiverId, String gate,
            String mode, String reasonClass) {
        var details = new LinkedHashMap<String, Object>();
        details.put(DETAIL_PROJECT_ID, Objects.requireNonNull(projectId, PROJECT_ID_ARGUMENT));
        details.put(DETAIL_PLAN_ID, Objects.requireNonNull(planId, DETAIL_PLAN_ID));
        details.put(DETAIL_WAIVER_ID, Objects.requireNonNull(waiverId, DETAIL_WAIVER_ID));
        details.put(DETAIL_GATE, Objects.requireNonNull(gate, DETAIL_GATE));
        details.put(DETAIL_MODE, Objects.requireNonNull(mode, DETAIL_MODE));
        details.put(DETAIL_REASON_CLASS, Objects.requireNonNull(reasonClass, DETAIL_REASON_CLASS));
        return new AuditEvent(event, CATEGORY_OPERATOR, OUTCOME_SUCCEEDED, details);
    }

    /**
     * @param harnessId   the enrolled harness whose executable changed
     * @param oldVersion the version the enrolment recorded before the change
     * @param oldSha256  the digest the enrolment recorded before the change
     * @param newVersion the version the accepted probe reported
     * @param newSha256  the digest of the changed executable
     * @return the record of an accepted self-update, naming both builds
     * @throws NullPointerException if a value is {@code null}
     */
    public static AuditEvent harnessUpdated(String harnessId, String oldVersion, String oldSha256, String newVersion,
            String newSha256) {
        return new AuditEvent(HARNESS_UPDATED, CATEGORY_OPERATOR, OUTCOME_SUCCEEDED,
                Map.of(DETAIL_HARNESS_ID, Objects.requireNonNull(harnessId, "harnessId"), DETAIL_OLD_VERSION,
                        Objects.requireNonNull(oldVersion, "oldVersion"), DETAIL_OLD_SHA256,
                        Objects.requireNonNull(oldSha256, "oldSha256"), DETAIL_NEW_VERSION,
                        Objects.requireNonNull(newVersion, "newVersion"), DETAIL_NEW_SHA256,
                        Objects.requireNonNull(newSha256, "newSha256")));
    }

    /**
     * @param harnessId  the enrolled harness whose model's weights changed
     * @param model     the model whose weights identity changed
     * @param oldWeightsId the identity the enrolment recorded before the change
     * @param newWeightsId the identity read now
     * @return the record of a changed weights identity, naming the model and both identities
     * @throws NullPointerException if a value is {@code null}
     */
    public static AuditEvent harnessWeightsUpdated(String harnessId, String model, String oldWeightsId,
            String newWeightsId) {
        return new AuditEvent(HARNESS_UPDATED, CATEGORY_OPERATOR, OUTCOME_SUCCEEDED,
                Map.of(DETAIL_HARNESS_ID, Objects.requireNonNull(harnessId, "harnessId"), DETAIL_MODEL,
                        Objects.requireNonNull(model, "the model of the weights change"), DETAIL_OLD_WEIGHTS_ID,
                        Objects.requireNonNull(oldWeightsId, "oldWeightsId"), DETAIL_NEW_WEIGHTS_ID,
                        Objects.requireNonNull(newWeightsId, "newWeightsId")));
    }

    /**
     * The record of one counted worker start failure of a role on a harness: an {@code operator} record with the
     * outcome {@link #OUTCOME_FAILED}, the project, the role and the harness, and the failed worker's own error text
     * as the guard bounded and redacted it. It is operator and audit data only and is never rendered to a model.
     *
     * @param projectId the project whose worker failed to start
     * @param role      the role of the worker that failed to start
     * @param harness   the harness on which the start failed
     * @param detail    the bounded, redacted error text of the failed worker
     * @return the record of the start failure
     * @throws NullPointerException if an argument is {@code null}
     */
    public static AuditEvent workerStartFailed(String projectId, String role, String harness, String detail) {
        return new AuditEvent(WORKER_START_FAILED, CATEGORY_OPERATOR, OUTCOME_FAILED,
                Map.of(DETAIL_PROJECT_ID, Objects.requireNonNull(projectId, PROJECT_ID_ARGUMENT), DETAIL_ROLE,
                        Objects.requireNonNull(role, DETAIL_ROLE), DETAIL_HARNESS,
                        Objects.requireNonNull(harness, DETAIL_HARNESS), DETAIL_HARNESS_ERROR,
                        Objects.requireNonNull(detail, "detail")));
    }

    /**
     * The record of a stop of a role's starts on a harness after repeated start failures (Store Schemas § Audit Log): a
     * {@code job} record with the outcome {@link #OUTCOME_WARNING}. It is written once, where the stop begins; each
     * failure has its own record ({@link #workerStartFailed}).
     *
     * @param role          the role whose starts are stopped
     * @param harness       the harness they are stopped on
     * @param startFailures the consecutive start failures that stopped them
     * @param harnessError  the bounded, redacted error text of the last failed worker
     * @return the record of the stop
     * @throws NullPointerException if an argument is {@code null}
     */
    public static AuditEvent workerStartsStopped(String role, String harness, int startFailures, String harnessError) {
        return new AuditEvent(WORKER_STARTS_STOPPED, CATEGORY_JOB, OUTCOME_WARNING,
                Map.of(DETAIL_ROLE, Objects.requireNonNull(role, DETAIL_ROLE), DETAIL_HARNESS,
                        Objects.requireNonNull(harness, DETAIL_HARNESS), DETAIL_START_FAILURES, startFailures,
                        DETAIL_HARNESS_ERROR, Objects.requireNonNull(harnessError, DETAIL_HARNESS_ERROR)));
    }

    /**
     * The record of a hold of a role at the usage limit of its harness's account, begun or renewed (Store Schemas §
     * Audit Log): a {@code job} record with the outcome {@link #OUTCOME_WARNING}.
     *
     * @param role         the held role
     * @param harness      the harness whose account is at its limit
     * @param resetsAt     when the account serves requests again, as the harness reported it
     * @param harnessError the bounded, redacted last lines of the worker that reported the limit
     * @return the record of the hold
     * @throws NullPointerException if an argument is {@code null}
     */
    public static AuditEvent workerStartsHeld(String role, String harness, Instant resetsAt, String harnessError) {
        return new AuditEvent(WORKER_STARTS_HELD, CATEGORY_JOB, OUTCOME_WARNING,
                Map.of(DETAIL_ROLE, Objects.requireNonNull(role, DETAIL_ROLE), DETAIL_HARNESS,
                        Objects.requireNonNull(harness, DETAIL_HARNESS), DETAIL_RESETS_AT,
                        Objects.requireNonNull(resetsAt, "resetsAt").toString(), DETAIL_HARNESS_ERROR,
                        Objects.requireNonNull(harnessError, DETAIL_HARNESS_ERROR)));
    }

    /**
     * The record of the same operator write as it stands before the write is confirmed: the same event, category and
     * details, the outcome {@link #OUTCOME_FAILED} and the reason {@link #REASON_NOT_CONFIRMED}. It is what a write
     * owes in its durable intent before it mutates, and is replaced by the succeeded record once the mutation has
     * completed; a write that stopped or failed in between hands over this record, which claims no more than is
     * known. It carries the transaction of the write, so the succeeded record replaces it and a record handed over
     * again is recognised as the same.
     *
     * @return the unconfirmed record of this succeeded operator record
     * @throws IllegalStateException if this record is not a succeeded record with a transaction id
     */
    public AuditEvent notConfirmed() {
        if (!OUTCOME_SUCCEEDED.equals(outcome) || !details.containsKey(DETAIL_TRANSACTION_ID)) {
            throw new IllegalStateException("Only a succeeded record with a transaction id has an unconfirmed form: "
                    + event + " " + outcome);
        }
        var unconfirmed = new HashMap<>(details);
        unconfirmed.put(DETAIL_REASON, REASON_NOT_CONFIRMED);
        return new AuditEvent(event, category, OUTCOME_FAILED, unconfirmed);
    }

    /** The name of the event that records a remembered consent. */
    public static final String CONSENT_REMEMBERED = "consent_remembered";

    /** The name of the event that records a withdrawn consent. */
    public static final String CONSENT_WITHDRAWN = "consent_withdrawn";

    /** The detail that names a consent kind by its wire name. */
    public static final String DETAIL_KIND = "kind";

    /**
     * The record of a remembered consent (Store Schemas § Consent Before Acting): an {@code operator} record with the
     * kind and, for a kind remembered for a project, the project. It is appended in the transaction of the answered
     * state that wrote the entry.
     *
     * @param kind      the consent kind, by its wire name
     * @param projectId the project, or {@code null} for a kind remembered for the machine
     * @return the record of the remembered consent
     * @throws NullPointerException if the kind is {@code null}
     */
    public static AuditEvent consentRemembered(String kind, @Nullable String projectId) {
        return consent(CONSENT_REMEMBERED, kind, projectId);
    }

    /**
     * The record of a withdrawn consent (Store Schemas § Consent Before Acting): an {@code operator} record with the
     * kind and, for a kind remembered for a project, the project. Withdrawing changes nothing recorded with the
     * consent; its state asks again the next time its action runs.
     *
     * @param kind      the consent kind, by its wire name
     * @param projectId the project, or {@code null} for a kind remembered for the machine
     * @return the record of the withdrawn consent
     * @throws NullPointerException if the kind is {@code null}
     */
    public static AuditEvent consentWithdrawn(String kind, @Nullable String projectId) {
        return consent(CONSENT_WITHDRAWN, kind, projectId);
    }

    private static AuditEvent consent(String event, String kind, @Nullable String projectId) {
        var details = new HashMap<String, Object>();
        details.put(DETAIL_KIND, Objects.requireNonNull(kind, DETAIL_KIND));
        if (projectId != null) {
            details.put(DETAIL_PROJECT_ID, projectId);
        }
        return new AuditEvent(event, CATEGORY_OPERATOR, OUTCOME_SUCCEEDED, details);
    }

    /** The event of an operator's access grant, the mirror of one line of a {@code grants.jsonl}. */
    public static final String ACCESS_GRANTED = "access_granted";

    /** The detail naming the target of a grant: the project id, the organisation or the repository. */
    public static final String DETAIL_TARGET = "target";

    /** The detail naming the access of a grant. */
    public static final String DETAIL_ACCESS = "access";

    /** The detail of an operator act that names the operating-system principal it was taken by. */
    public static final String DETAIL_OS_PRINCIPAL = "os_principal";

    /**
     * The record that mirrors one line of an access grant store (Store Schemas § Audit Log, Worker, grant, and source
     * records): an {@code operator} record with outcome {@code succeeded}, the scope the grant is recorded in (the
     * plan or the pending entry, and the project), the target, the access and the operator's reason, and the identity
     * of an operator act (§ Audit Log, Identity): the channel, the paired device where there is one, and the
     * operating-system principal.
     *
     * @param scope    the scope the grant is recorded in
     * @param givenBy  who gave the grant
     * @param granted  what was granted, with the id of this one record
     * @return the record of the mirror
     * @throws NullPointerException if an argument is {@code null}
     */
    public static AuditEvent accessGranted(GrantScope scope, ActingOperator givenBy, GrantedAccess granted) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(givenBy, "givenBy");
        Objects.requireNonNull(granted, "granted");
        var details = new LinkedHashMap<String, Object>();
        putIfPresent(details, DETAIL_PLAN_ID, scope.planId());
        putIfPresent(details, DETAIL_ENTRY_ID, scope.entryId());
        details.put(DETAIL_PROJECT_ID, scope.projectId());
        details.put(DETAIL_TARGET, granted.target());
        details.put(DETAIL_ACCESS, granted.access());
        details.put(DETAIL_REASON, granted.reason());
        details.put(DETAIL_CHANNEL, givenBy.channel());
        putIfPresent(details, DETAIL_DEVICE_ID, givenBy.deviceId());
        details.put(DETAIL_OS_PRINCIPAL, givenBy.osPrincipal());
        details.put(DETAIL_TRANSACTION_ID, granted.transactionId());
        return new AuditEvent(ACCESS_GRANTED, CATEGORY_OPERATOR, OUTCOME_SUCCEEDED, details);
    }

    /**
     * The operator of an access grant or of an accepted source, as the audit record identifies the act (Store Schemas §
     * Audit Log, Identity).
     *
     * @param channel     the channel of the act: {@code cli} or {@code web}
     * @param deviceId    the paired device of a {@code web} act; {@code null} where there is none
     * @param osPrincipal the operating-system principal of the act
     * @since 0.1
     */
    public record ActingOperator(String channel, @Nullable String deviceId, String osPrincipal) {

        /** @throws NullPointerException if the channel or the principal is {@code null} */
        public ActingOperator {
            Objects.requireNonNull(channel, DETAIL_CHANNEL);
            Objects.requireNonNull(osPrincipal, DETAIL_OS_PRINCIPAL);
        }
    }

    /**
     * What one access grant gives, as its audit record names it.
     *
     * @param target        the {@code project_id}, {@code org} or {@code repo} of the grant
     * @param access        the granted access, {@code read} or {@code read-write}
     * @param reason        the operator's reason
     * @param transactionId the id of this one record, issued by the transaction that appends the line; the
     *                      deduplication key by which a record handed over again is recognised as the same
     * @since 0.1
     */
    @Builder
    public record GrantedAccess(String target, String access, String reason, String transactionId) {

        /** @throws NullPointerException if a component is {@code null} */
        public GrantedAccess {
            Objects.requireNonNull(target, DETAIL_TARGET);
            Objects.requireNonNull(access, DETAIL_ACCESS);
            Objects.requireNonNull(reason, DETAIL_REASON);
            Objects.requireNonNull(transactionId, TRANSACTION_ID_ARGUMENT);
        }
    }

    /**
     * The scope an access grant is recorded in, as its audit record names it: the plan of a plan's grant, the pending
     * entry of a grant given once for a start, neither for a grant given for the project.
     *
     * @param projectId the project the grant store belongs to
     * @param planId    the plan whose store holds the grant; {@code null} for a start's or a project's grant
     * @param entryId   the pending entry whose store holds the grant; {@code null} for a plan's or a project's grant
     * @since 0.1
     */
    public record GrantScope(String projectId, @Nullable String planId, @Nullable String entryId) {

        /**
         * @throws NullPointerException     if the project id is {@code null}
         * @throws IllegalArgumentException if both a plan and an entry are named
         */
        public GrantScope {
            Objects.requireNonNull(projectId, PROJECT_ID_ARGUMENT);
            if (planId != null && entryId != null) {
                throw new IllegalArgumentException("A grant is recorded for a plan or for an entry, not for both");
            }
        }
    }

    /** The name of the event that records the operator's acceptance of a source of a start as untrusted. */
    public static final String SCREEN_ACCEPTED = "screen_accepted";

    /** The detail that names one source of a pending entry. */
    public static final String DETAIL_SOURCE_ID = "source_id";

    /** The detail that holds the SHA-256 over the files of an accepted source. */
    public static final String DETAIL_SHA256 = "sha256";

    /** The detail that holds the verdict a source had when the operator accepted it. */
    public static final String DETAIL_VERDICT = "verdict";

    /** The detail that names the head commit whose changes were accepted. */
    public static final String DETAIL_HEAD_SHA = "head_sha";

    /**
     * What the operator accepts of a start: one source with exactly the files and the verdict it had.
     *
     * @param entryId  the pending entry the source belongs to
     * @param sourceId the source
     * @param sha256   the SHA-256 over the source's stored files, so the record names exactly what was accepted
     * @param verdict  the verdict the source had, {@code suspicious} or {@code unscreened}
     * @since 0.1
     */
    @Builder
    public record AcceptedSource(String entryId, String sourceId, String sha256, String verdict) {

        /** @throws NullPointerException if a component is {@code null} */
        public AcceptedSource {
            Objects.requireNonNull(entryId, "entryId");
            Objects.requireNonNull(sourceId, "sourceId");
            Objects.requireNonNull(sha256, DETAIL_SHA256);
            Objects.requireNonNull(verdict, DETAIL_VERDICT);
        }
    }

    /**
     * The operator accepted a source of a start that the screening flagged, or that no screener could judge.
     *
     * @param accepted      what was accepted
     * @param reason        the operator's reason
     * @param acceptedBy    who accepted it
     * @param transactionId the record id of the transaction that wrote the acceptance
     * @return the event
     */
    public static AuditEvent screenAccepted(AcceptedSource accepted, String reason, ActingOperator acceptedBy,
            String transactionId) {
        Objects.requireNonNull(accepted, "accepted");
        Objects.requireNonNull(acceptedBy, "acceptedBy");
        var details = new HashMap<String, Object>();
        details.put(DETAIL_ENTRY_ID, accepted.entryId());
        details.put(DETAIL_SOURCE_ID, accepted.sourceId());
        details.put(DETAIL_SHA256, accepted.sha256());
        details.put(DETAIL_VERDICT, accepted.verdict());
        details.put(DETAIL_REASON, Objects.requireNonNull(reason, DETAIL_REASON));
        details.put(DETAIL_CHANNEL, acceptedBy.channel());
        putIfPresent(details, DETAIL_DEVICE_ID, acceptedBy.deviceId());
        details.put(DETAIL_OS_PRINCIPAL, acceptedBy.osPrincipal());
        details.put(DETAIL_TRANSACTION_ID, Objects.requireNonNull(transactionId, TRANSACTION_ID_ARGUMENT));
        return new AuditEvent(SCREEN_ACCEPTED, CATEGORY_SECURITY, OUTCOME_SUCCEEDED, details);
    }

    /**
     * What the operator accepts of a plan: the flagged files of one later head of its pull request source.
     *
     * @param planId   the plan the source belongs to
     * @param sourceId the source
     * @param headSha  the head whose flagged files were shown
     * @param sha256   the SHA-256 over the shown files and their diffs, so the record names exactly what was accepted
     * @since 0.1
     */
    @Builder
    public record AcceptedHead(String planId, String sourceId, String headSha, String sha256) {

        /** @throws NullPointerException if a component is {@code null} */
        public AcceptedHead {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(sourceId, "sourceId");
            Objects.requireNonNull(headSha, "headSha");
            Objects.requireNonNull(sha256, DETAIL_SHA256);
        }
    }

    /**
     * The operator accepted a later diff of a pull request whose plan exists, which the server's rule flagged again.
     *
     * @param accepted      what was accepted
     * @param reason        the operator's reason
     * @param acceptedBy    who accepted it
     * @param transactionId the record id of the transaction that wrote the acceptance
     * @return the event, of the same name as the acceptance of a start's source
     */
    public static AuditEvent screenAccepted(AcceptedHead accepted, String reason, ActingOperator acceptedBy,
            String transactionId) {
        Objects.requireNonNull(accepted, "accepted");
        Objects.requireNonNull(acceptedBy, "acceptedBy");
        var details = new HashMap<String, Object>();
        details.put(DETAIL_PLAN_ID, accepted.planId());
        details.put(DETAIL_SOURCE_ID, accepted.sourceId());
        details.put(DETAIL_HEAD_SHA, accepted.headSha());
        details.put(DETAIL_SHA256, accepted.sha256());
        details.put(DETAIL_VERDICT, "suspicious");
        details.put(DETAIL_REASON, Objects.requireNonNull(reason, DETAIL_REASON));
        details.put(DETAIL_CHANNEL, acceptedBy.channel());
        putIfPresent(details, DETAIL_DEVICE_ID, acceptedBy.deviceId());
        details.put(DETAIL_OS_PRINCIPAL, acceptedBy.osPrincipal());
        details.put(DETAIL_TRANSACTION_ID, Objects.requireNonNull(transactionId, TRANSACTION_ID_ARGUMENT));
        return new AuditEvent(SCREEN_ACCEPTED, CATEGORY_SECURITY, OUTCOME_SUCCEEDED, details);
    }

    /** The name of the event that records a registered kit server with a changed tool. */
    public static final String KIT_TOOLS_CHANGED = "kit_tools_changed";

    /** The detail of a kit event that names the registered item. */
    public static final String DETAIL_ITEM_ID = "item_id";

    /** The detail of a kit tools change that lists the changed tool names. */
    public static final String DETAIL_TOOLS = "tools";

    /**
     * The record of a registered server whose tool list changed (Kits § The Machine Registry): a {@code security} record
     * with outcome {@code refused}, naming the item and the changed tools. It is owed in the kit registry's intent
     * file before the refusal and handed over at least once; a record handed over again carries the same transaction id.
     *
     * @param itemId        the registered item
     * @param tools         the changed tool names
     * @param transactionId the id of this one record, by which a record handed over again is recognised as the same
     * @return the record of the refusal
     * @throws NullPointerException if an argument is {@code null}
     */
    public static AuditEvent kitToolsChanged(String itemId, List<String> tools, String transactionId) {
        return new AuditEvent(KIT_TOOLS_CHANGED, CATEGORY_SECURITY, OUTCOME_REFUSED,
                Map.of(DETAIL_ITEM_ID, Objects.requireNonNull(itemId, DETAIL_ITEM_ID), DETAIL_TOOLS,
                        List.copyOf(Objects.requireNonNull(tools, DETAIL_TOOLS)), DETAIL_TRANSACTION_ID,
                        Objects.requireNonNull(transactionId, TRANSACTION_ID_ARGUMENT)));
    }

    private static AuditEvent refusal(String event, String category, String projectId, String reason) {
        return new AuditEvent(event, category, OUTCOME_REFUSED,
                Map.of(DETAIL_PROJECT_ID, Objects.requireNonNull(projectId, PROJECT_ID_ARGUMENT), DETAIL_REASON,
                        Objects.requireNonNull(reason, DETAIL_REASON)));
    }

    private static AuditEvent operatorSucceeded(String event, String projectId, String transactionId) {
        return new AuditEvent(event, CATEGORY_OPERATOR, OUTCOME_SUCCEEDED,
                Map.of(DETAIL_PROJECT_ID, Objects.requireNonNull(projectId, PROJECT_ID_ARGUMENT),
                        DETAIL_TRANSACTION_ID, Objects.requireNonNull(transactionId, TRANSACTION_ID_ARGUMENT)));
    }

    /** Puts a detail only where the scope has the value: an absent member is no {@code null} value. */
    private static <T> void putIfPresent(Map<String, Object> details, String key, @Nullable T value) {
        if (value != null) {
            details.put(key, value);
        }
    }

    /**
     * The guarded file of a key, which is what the record names. For a leaf key this is the append-only store and not
     * the sidecar its OS lock is taken on (ADR 068); the record therefore reads as the lock of that store, which is
     * the key's lock, not as the file the operating system locks.
     */
    private static String lockPath(LockKey key) {
        return key.lockFile().toString();
    }
}
