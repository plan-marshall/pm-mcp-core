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

import static de.planmarshall.core.store.StrictJson.FIELD_FORMAT_VERSION;
import static de.planmarshall.core.store.StrictJson.instant;
import static de.planmarshall.core.store.StrictJson.integer;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.nullableInstant;
import static de.planmarshall.core.store.StrictJson.nullableString;
import static de.planmarshall.core.store.StrictJson.requireArray;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;
import static de.planmarshall.core.store.StrictJson.writeInstant;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.CommandId;
import de.planmarshall.core.id.CorrelationId;
import de.planmarshall.core.store.RetryCounters.RetryRule;
import de.planmarshall.core.store.WaiverRecord.Channel;
import de.planmarshall.core.store.WorkflowStatus.ActiveJob;
import de.planmarshall.core.store.WorkflowStatus.BoundArg;
import de.planmarshall.core.store.WorkflowStatus.CallFrame;
import de.planmarshall.core.store.WorkflowStatus.CallFrame.ArgSource;
import de.planmarshall.core.store.WorkflowStatus.Integrity;
import de.planmarshall.core.store.WorkflowStatus.JobEntry;
import de.planmarshall.core.store.WorkflowStatus.LastRetry;
import de.planmarshall.core.store.WorkflowStatus.PendingCondition;
import de.planmarshall.core.store.WorkflowStatus.PolicyCounter;
import de.planmarshall.core.store.WorkflowStatus.Renewal;
import de.planmarshall.core.store.WorkflowStatus.RoundRecord;
import de.planmarshall.core.store.WorkflowStatus.Slot;
import de.planmarshall.core.store.WorkflowStatus.TaskEntry;

/**
 * Reads and writes the status document {@code mcp/status.json} of a scope (PM-ARCH-6, PM-IMPL-2).
 * <p>
 * The reader checks the {@code format_version} first, then reads the typed members strictly, each with its one JSON
 * type and its closed values: the members the engine owns — the CI-wait records {@code ci_waits} among them — and the
 * waiver requests {@code waiver_requests[]}, each by the closed schema of the {@link WaiverRequest}. An absent
 * {@code waiver_requests} is read as the empty list: no request was filed, and an absent {@code ci_waits} as the empty
 * map: no wait is recorded. Every other member the closed schema declares and the codec carries is captured as the raw
 * JSON text it was read with. A member the schema does not declare, a declared member the codec does not carry, a
 * member twice, a missing required member and a value outside the schema are refused as a {@link StoreRefusal} that
 * names the file and the member; the store is never rewritten by a refusal.
 * <p>
 * The writer writes every member in the order the schema declares it: the typed members from the
 * {@link WorkflowStatus}, the retained members as the raw text they were read with, so what another component wrote
 * is re-emitted byte for byte and {@code retry_counters} follows {@code counters} directly. The typed members are
 * written in one canonical form: {@code call_stack}, {@code retry_counters}, {@code active_jobs},
 * {@code active_tasks}, {@code active_job} and {@code pending_condition} always (the maps as {@code {}} when empty),
 * the last two as {@code null} when
 * unset, {@code ci_waits} only when it holds a wait record, {@code title}, {@code terminal_reason} and
 * {@code setup_aspect} always, as {@code null} for a scope that
 * carries none, {@code created_at} and {@code phase_entered_at} always as the instants they hold,
 * {@code counters} and {@code amendments} when they hold any entry (omitted when empty, as an absent one reads
 * empty), {@code gaps} when a gap was recorded (omitted otherwise, each gap with every member, an unset one as
 * {@code null}), {@code replan_pending} when a trigger is pending and {@code replans} and {@code follow_ups} when they hold
 * a record (omitted otherwise, as an absent one reads none; a stored {@code null} or {@code []} is rewritten without
 * the member), each re-planning record with every member, an unset one as {@code null}, and {@code outline_loop_backs}, {@code outline_review_revisions}, {@code policy_counters} and
 * {@code waiver_requests} (as {@code []} when no
 * request was filed) for plan scopes only. A waiver request is written with every member, an unset one as
 * {@code null}. A document in that form round-trips byte for byte.
 *
 * @since 0.1
 */
@UtilityClass
public class WorkflowStatusCodec {

    /** The format version of a status document that is read and written. */
    public static final int FORMAT_VERSION = 1;

    private static final String SCOPE_TYPE = "scope_type";
    private static final String SCOPE_ID = "scope_id";
    private static final String TITLE = "title";
    private static final String CREATED_AT = "created_at";
    private static final String PHASE_ENTERED_AT = "phase_entered_at";
    private static final String PAUSE = "pause";
    private static final String POINT = "point";
    private static final String REACHED_AT = "reached_at";
    private static final String TERMINAL_REASON = "terminal_reason";
    private static final String SETUP_ASPECT = "setup_aspect";
    private static final String PHASE = "phase";
    private static final String STATE = "state";
    private static final String CALL_STACK = "call_stack";
    private static final String LOOP_BACK_ITERATION = "loop_back_iteration";
    private static final String RETRY_COUNTERS = "retry_counters";
    private static final String COMMIT_ATTEMPT_CAPS = "commit_attempt_caps";
    private static final String CHANGE_SET = "change_set";
    private static final String STAGED_TREE = "staged_tree";
    private static final String MESSAGE_DIGEST = "message_digest";
    private static final String FRAME = "frame";
    private static final String FRAME_ID = "frame_id";
    private static final String TASKS = "tasks";
    private static final String OUTLINE_LOOP_BACKS = "outline_loop_backs";
    private static final String OUTLINE_REVIEW_REVISIONS = "outline_review_revisions";
    private static final String INSTANCE_VERSION = "instance_version";
    private static final String POLICY_COUNTERS = "policy_counters";
    private static final String WAIVER_REQUESTS = "waiver_requests";
    private static final String ACTIVE_JOBS = "active_jobs";
    private static final String ACTIVE_JOB = "active_job";
    private static final String ACTIVE_TASKS = "active_tasks";
    private static final String PENDING_CONDITION = "pending_condition";
    private static final String UPDATED_AT = "updated_at";
    private static final String CI_WAITS = "ci_waits";
    private static final String EXPECTED_DURATION_SECONDS = "expected_duration_seconds";
    private static final String SINCE = "since";
    private static final String LAST_CHANGE = "last_change";
    private static final String OBSERVED_AT = "observed_at";
    private static final String RETRY_AFTER = "retry_after";

    private static final String ARG_SOURCES = "arg_sources";
    private static final String COMMAND_ID = "command_id";
    private static final String CORRELATION_ID = "correlation_id";
    private static final String SOURCE = "source";
    private static final String SOURCE_REF = "source_ref";
    private static final String SLOTS = "slots";
    private static final String SLOT_VALUE = "value";
    private static final String FILLED_AT = "filled_at";
    private static final String CALLER_WORKFLOW_ID = "caller_workflow_id";
    private static final String CALLER_STATE_ID = "caller_state_id";
    private static final String SUBWORKFLOW_ID = "subworkflow_id";
    private static final String ENTRY = "entry";
    private static final String BOUND_ARGS = "bound_args";
    private static final String PUSHED_AT = "pushed_at";
    private static final String STATE_ID = "state_id";
    private static final String ATTEMPTS = "attempts";
    private static final String JOB_ID = "job_id";
    private static final String KIND = "kind";
    private static final String STATUS = "status";
    private static final String STARTED_AT = "started_at";
    private static final String QUEUE_TASK_ID = "queue_task_id";
    private static final String ROLE = "role";
    private static final String OUTCOME = "outcome";
    private static final String REASON = "reason";
    private static final String REMEDY_ATTEMPTS = "remedy_attempts";
    private static final String INTEGRITY = "integrity";
    private static final String FACTS = "facts";
    private static final String RAISED_AT = "raised_at";
    private static final String STORE = "store";
    private static final String RECORDED_SIZE = "recorded_size";
    private static final String CURRENT_SIZE = "current_size";
    private static final String RECORDED_DIGEST = "recorded_digest";
    private static final String CURRENT_DIGEST = "current_digest";
    private static final String PARTS = "parts";
    private static final String PATH = "path";
    private static final String MODE = "mode";
    private static final String RETRY_USED = "retry_used";
    private static final String FIX_USED = "fix_used";
    private static final String RENEWED_FROM = "renewed_from";
    private static final String LAST_RETRY = "last_retry";
    private static final String ROUNDS = "rounds";
    private static final String ROUND = "round";
    private static final String FINDINGS = "findings";
    private static final String FIX_COMMIT = "fix_commit";
    private static final String REPRODUCED_TESTS = "reproduced_tests";
    private static final String REPLAN_ID = "replan_id";
    private static final String FINGERPRINTS = "fingerprints";
    private static final String REQUEST_ID = "request_id";
    private static final String GATE = "gate";
    private static final String POLICY = "policy";
    private static final String RATIONALE = "rationale";
    private static final String EVIDENCE_URI = "evidence_uri";
    private static final String REQUESTED_AT = "requested_at";
    private static final String WAIVER_ID = "waiver_id";
    private static final String ANSWERED = "answered";
    private static final String PR_COMMENT_REF = "pr_comment_ref";
    private static final String CHANNEL = "channel";
    private static final String DEVICE_ID = "device_id";
    private static final String AT = "at";
    private static final String COUNTERS = "counters";
    private static final String AMENDMENTS = "amendments";
    private static final String WORKTREE_PATH = "worktree_path";
    private static final String REMEDIATION_CAUSE = "remediation_cause";
    private static final String AMENDMENT_ID_FIELD = "amendment_id";
    private static final String QUESTION_ID = "question_id";
    private static final String TEXT = "text";
    private static final String SUPERSEDES = "supersedes";
    private static final String CHANGES = "changes";
    private static final String STEPS = "steps";
    private static final String WATCH_RESTARTS = "watch_restarts";
    private static final String UNDECLARED_VALUE = "'%s' has the undeclared value '%s'";
    private static final String FIRINGS = "firings";
    private static final String FIRED_AT = "fired_at";
    private static final String CAUSE = "cause";
    private static final String QUEUE_TASK_IDS = "queue_task_ids";
    private static final String HEAD_AT_COMPLETION = "head_at_completion";
    private static final String WORK_PERFORMED = "work_performed";
    private static final String LANDING_DELIVERY = "landing_delivery";
    private static final String SKIP_REASON = "skip_reason";
    private static final String WAIVER_REF = "waiver_ref";
    private static final String SKIP_BASIS = "skip_basis";
    private static final String ASSURANCE_VERDICT = "assurance_verdict";
    private static final String PRODUCTIVE = "productive";
    private static final String REFUSED = "refused";
    private static final String PROPOSALS = "proposals";
    private static final String PROPOSAL_ID = "proposal_id";
    private static final String FILE = "file";
    private static final String CHANGE = "change";
    private static final String DISPOSITION = "disposition";
    private static final String VERDICT = "verdict";
    private static final String H_REC = "h_rec";
    private static final String H_CUR = "h_cur";
    private static final String CHANGED_PATHS_COUNT = "changed_paths_count";
    private static final String INPUTS_TOUCHED = "inputs_touched";
    private static final String REPLAN_PENDING = "replan_pending";
    private static final String REPLANS = "replans";
    private static final String FOLLOW_UPS = "follow_ups";
    private static final String GAPS = "gaps";
    private static final String QUEUED_REVISION = "queued_revision";
    private static final String OUTLINE_GATE_PASSED = "outline_gate_passed";
    private static final String POST_RUN_ONLY = "post_run_only";
    private static final String CHAT_ID = "chat_id";
    private static final String TURN_ID = "turn_id";
    private static final String SUBJECT = "subject";
    private static final String APPLIES = "applies";
    private static final String ARGS = "args";
    private static final String QUEUED_SUBJECT_ID = "id";
    private static final String APPLIES_KEY = "key";
    private static final String APPLIES_TASK_ID = "task_id";

    /** Every member of the closed schema that the codec carries, in the order it declares them. */
    static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, SCOPE_TYPE, SCOPE_ID, TITLE, CREATED_AT,
            PHASE_ENTERED_AT, PAUSE, "main_sha", "origin", PHASE, OUTCOME, TERMINAL_REASON, INSTANCE_VERSION, "setup_run",
            SETUP_ASPECT, "onboard_run", "onboard_steps", STATE, CALL_STACK, SLOTS,
            WORKTREE_PATH, "entry_baseline", "merge_outcome", "owed", "branch_name", "branch_pushed_at",
            LOOP_BACK_ITERATION, COUNTERS, RETRY_COUNTERS, COMMIT_ATTEMPT_CAPS, OUTLINE_LOOP_BACKS,
            OUTLINE_REVIEW_REVISIONS, OUTLINE_GATE_PASSED, POLICY_COUNTERS, WAIVER_REQUESTS,
            GAPS, REPLAN_PENDING, REPLANS, FOLLOW_UPS, POST_RUN_ONLY, QUEUED_REVISION, "settle_trigger", WATCH_RESTARTS, "loop_backs",
            REMEDIATION_CAUSE, "refine_relaunch_count", "outline_relaunch_count", "metadata",
            AMENDMENTS, STEPS, CI_WAITS, ACTIVE_JOBS, ACTIVE_JOB, ACTIVE_TASKS, PENDING_CONDITION, FACTS,
            UPDATED_AT);

    /** The members that only the status of a plan scope carries. */
    private static final Set<String> PLAN_ONLY_MEMBERS = Set.of(OUTLINE_LOOP_BACKS, OUTLINE_REVIEW_REVISIONS,
            POLICY_COUNTERS, WAIVER_REQUESTS, WATCH_RESTARTS, REPLAN_PENDING, REPLANS, FOLLOW_UPS, QUEUED_REVISION,
            OUTLINE_GATE_PASSED, GAPS, POST_RUN_ONLY);

    /** The members this codec types. */
    static final Set<String> TYPED_MEMBERS = Set.of(FIELD_FORMAT_VERSION, SCOPE_TYPE, SCOPE_ID, TITLE, CREATED_AT,
            PHASE_ENTERED_AT, PAUSE, PHASE, OUTCOME, TERMINAL_REASON, SETUP_ASPECT, STATE,
            CALL_STACK, SLOTS, INSTANCE_VERSION, LOOP_BACK_ITERATION, COUNTERS, RETRY_COUNTERS, COMMIT_ATTEMPT_CAPS,
            OUTLINE_LOOP_BACKS, OUTLINE_REVIEW_REVISIONS, POLICY_COUNTERS,
            WAIVER_REQUESTS, AMENDMENTS, STEPS, WATCH_RESTARTS, CI_WAITS, ACTIVE_JOBS, ACTIVE_JOB, ACTIVE_TASKS,
            PENDING_CONDITION, UPDATED_AT, REPLAN_PENDING, REPLANS, FOLLOW_UPS, QUEUED_REVISION,
            OUTLINE_GATE_PASSED, WORKTREE_PATH, REMEDIATION_CAUSE, GAPS, POST_RUN_ONLY);

    /** The members of the schema that are kept as raw JSON text. */
    static final Set<String> RETAINED_MEMBERS = MEMBERS.stream().filter(member -> !TYPED_MEMBERS.contains(member))
            .collect(Collectors.toUnmodifiableSet());

    /**
     * @param status the status of a scope
     * @return the document, UTF-8 encoded
     * @throws IllegalArgumentException if a retained member is not one of the schema
     */
    public static byte[] write(WorkflowStatus status) {
        Objects.requireNonNull(status, STATUS);
        if (status.scopeType() != JournalScopeType.PLAN && status.watchRestarts() != 0) {
            throw new IllegalArgumentException("'watch_restarts' is a plan-scope member");
        }
        status.retained().keySet().forEach(WorkflowStatusCodec::requireRetainedMember);
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            var plan = status.scopeType() == JournalScopeType.PLAN;
            for (var member : MEMBERS) {
                if (plan || !PLAN_ONLY_MEMBERS.contains(member)) {
                    writeMember(generator, member, status);
                }
            }
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("Status document cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the store file the document was read from, named by a refusal
     * @param document a status document, UTF-8 encoded
     * @return the status the document holds
     * @throws StoreRefusal if the document declares another format version, a member outside the schema, or is
     *                      otherwise unreadable
     */
    public static WorkflowStatus read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser, document);
            } catch (IllegalArgumentException e) {
                throw unreadable(e.getMessage(), e);
            }
        });
    }

    /**
     * @param member the name of a member
     * @throws IllegalArgumentException if it is no retained member of the schema
     */
    static void requireRetainedMember(String member) {
        if (!RETAINED_MEMBERS.contains(member)) {
            throw new IllegalArgumentException("'%s' is no retained member of the status document".formatted(member));
        }
    }

    @SuppressWarnings("java:S1479") // one case per schema member, in schema order, by design (the pattern of the codecs)
    private static void writeMember(JsonGenerator generator, String member, WorkflowStatus status)
            throws IOException {
        if (STEPS.equals(member)) {
            if (!status.steps().isEmpty()) {
                writeSteps(generator, status.steps());
            }
            return;
        }
        if (WATCH_RESTARTS.equals(member)) {
            if (status.watchRestarts() != 0) {
                generator.writeNumberField(member, status.watchRestarts());
            }
            return;
        }
        switch (member) {
            case FIELD_FORMAT_VERSION -> generator.writeNumberField(member, FORMAT_VERSION);
            case SCOPE_TYPE -> generator.writeStringField(member, status.scopeType().wireName());
            case SCOPE_ID -> writeNullableString(generator, member, status.scopeId());
            case TITLE -> writeNullableString(generator, member, status.title());
            case CREATED_AT -> writeInstant(generator, member, status.createdAt());
            case PHASE_ENTERED_AT -> writeInstant(generator, member, status.phaseEnteredAt());
            case PAUSE -> writePause(generator, status.pause());
            case TERMINAL_REASON -> writeNullableString(generator, member, status.terminalReason());
            case OUTCOME -> writeNullableString(generator, member,
                    status.outcome() == null ? null : status.outcome().wireName());
            case SETUP_ASPECT -> writeNullableString(generator, member, status.setupAspect());
            case WORKTREE_PATH -> writePresentString(generator, member, status.worktreePath());
            case REMEDIATION_CAUSE -> writeRemediationCause(generator, member, status.remediationCause());
            case PHASE -> generator.writeStringField(member, status.phase());
            case STATE -> generator.writeStringField(member, status.state());
            case CALL_STACK -> writeCallStack(generator, status.callStack());
            case SLOTS -> writeSlots(generator, status.slots());
            case LOOP_BACK_ITERATION -> generator.writeNumberField(member, status.loopBackIteration());
            case COUNTERS -> writeCounters(generator, status.counters());
            case AMENDMENTS -> writeAmendments(generator, status.amendments());
            case INSTANCE_VERSION -> {
                if (status.instanceVersion() == null) {
                    generator.writeNullField(member);
                } else {
                    generator.writeNumberField(member, status.instanceVersion());
                }
            }
            case RETRY_COUNTERS -> writeRetryCounters(generator, status.retryCounters());
            case COMMIT_ATTEMPT_CAPS -> writeCommitAttemptCaps(generator, status.commitAttemptCaps());
            case OUTLINE_LOOP_BACKS -> generator.writeNumberField(member, status.outlineLoopBacks());
            case OUTLINE_REVIEW_REVISIONS -> generator.writeNumberField(member, status.outlineReviewRevisions());
            case OUTLINE_GATE_PASSED -> writeOutlineGatePassed(generator, status);
            case QUEUED_REVISION -> writeQueuedRevision(generator, status.queuedRevision());
            case POST_RUN_ONLY -> writeWhenTrue(generator, member, status.postRunOnly());
            case POLICY_COUNTERS -> writePolicyCounters(generator, status.policyCounters());
            case WAIVER_REQUESTS -> writeWaiverRequests(generator, status.waiverRequests());
            case GAPS -> writeGaps(generator, status.gaps());
            case REPLAN_PENDING -> writeReplanPending(generator, status.replanPending());
            case REPLANS -> writeReplans(generator, status.replans());
            case FOLLOW_UPS -> writeFollowUps(generator, status.followUps());
            case CI_WAITS -> writeCiWaits(generator, status.ciWaits());
            case ACTIVE_JOBS -> writeJobs(generator, status.activeJobs());
            case ACTIVE_JOB -> writeActiveJob(generator, status.activeJob());
            case ACTIVE_TASKS -> writeTasks(generator, status.activeTasks());
            case PENDING_CONDITION -> writeCondition(generator, status.pendingCondition());
            case UPDATED_AT -> writeInstant(generator, member, status.updatedAt());
            default -> {
                var raw = status.retained().get(member);
                if (raw != null) {
                    generator.writeFieldName(member);
                    generator.writeRawValue(raw);
                }
            }
        }
    }

    /** Writes the member {@code call_stack}; the pending entry record writes its bootstrap's call stack with it. */
    static void writeCallStack(JsonGenerator generator, List<CallFrame> frames) throws IOException {
        generator.writeArrayFieldStart(CALL_STACK);
        for (var frame : frames) {
            generator.writeStartObject();
            generator.writeStringField(CALLER_WORKFLOW_ID, frame.callerWorkflowId());
            generator.writeStringField(CALLER_STATE_ID, frame.callerStateId());
            generator.writeStringField(SUBWORKFLOW_ID, frame.subworkflowId());
            generator.writeStringField(ENTRY, frame.entry());
            generator.writeObjectFieldStart(BOUND_ARGS);
            for (var arg : frame.boundArgs().entrySet()) {
                generator.writeFieldName(arg.getKey());
                writeBoundArg(generator, arg.getValue());
            }
            generator.writeEndObject();
            generator.writeObjectFieldStart(ARG_SOURCES);
            for (var arg : frame.argSources().entrySet()) {
                generator.writeObjectFieldStart(arg.getKey());
                generator.writeStringField(SOURCE, arg.getValue().source());
                var sourceRef = arg.getValue().sourceRef();
                if (sourceRef == null) {
                    generator.writeNullField(SOURCE_REF);
                } else {
                    generator.writeStringField(SOURCE_REF, sourceRef);
                }
                generator.writeEndObject();
            }
            generator.writeEndObject();
            generator.writeStringField(COMMAND_ID, frame.commandId().toString());
            generator.writeStringField(CORRELATION_ID, frame.correlationId().toString());
            writeInstant(generator, PUSHED_AT, frame.pushedAt());
            generator.writeEndObject();
        }
        generator.writeEndArray();
    }

    /** Writes the {@code slots} member. */
    static void writeSlots(JsonGenerator generator, Map<String, Slot> slots) throws IOException {
        generator.writeObjectFieldStart(SLOTS);
        for (var entry : slots.entrySet()) {
            var slot = entry.getValue();
            generator.writeObjectFieldStart(entry.getKey());
            generator.writeStringField(SLOT_VALUE, slot.value());
            generator.writeStringField(SOURCE, slot.source());
            if (slot.sourceRef() == null) {
                generator.writeNullField(SOURCE_REF);
            } else {
                generator.writeStringField(SOURCE_REF, slot.sourceRef());
            }
            writeInstant(generator, FILLED_AT, slot.filledAt());
            generator.writeEndObject();
        }
        generator.writeEndObject();
    }

    private static void writeBoundArg(JsonGenerator generator, BoundArg arg) throws IOException {
        switch (arg) {
            case BoundArg.StringArg(var value) -> generator.writeString(value);
            case BoundArg.IntegerArg(var value) -> generator.writeNumber(value);
            case BoundArg.StringSetArg(var values) -> {
                generator.writeStartArray();
                for (var value : values) {
                    generator.writeString(value);
                }
                generator.writeEndArray();
            }
        }
    }

    /** Writes the member {@code replan_pending}; no pending trigger is omitted, as an absent one reads none. */
    private static void writeReplanPending(JsonGenerator generator, @Nullable ReplanTrigger pending)
            throws IOException {
        if (pending != null) {
            generator.writeFieldName(REPLAN_PENDING);
            ReplanCodec.writeTrigger(generator, pending);
        }
    }

    /** Writes the member {@code replans}; an empty list is omitted, as an absent one reads empty. */
    private static void writeReplans(JsonGenerator generator, List<ReplanRecord> replans) throws IOException {
        if (replans.isEmpty()) {
            return;
        }
        generator.writeArrayFieldStart(REPLANS);
        for (var replan : replans) {
            ReplanCodec.writeRecord(generator, replan);
        }
        generator.writeEndArray();
    }

    /** Writes the member {@code follow_ups}; an empty list is omitted, as an absent one reads empty. */
    private static void writeFollowUps(JsonGenerator generator, List<FollowUpRecord> followUps) throws IOException {
        if (followUps.isEmpty()) {
            return;
        }
        generator.writeArrayFieldStart(FOLLOW_UPS);
        for (var followUp : followUps) {
            ReplanCodec.writeFollowUp(generator, followUp);
        }
        generator.writeEndArray();
    }

    /** Writes the member {@code gaps}; an empty list is omitted, as an absent one reads empty. */
    private static void writeGaps(JsonGenerator generator, List<GapRecord> gaps) throws IOException {
        if (gaps.isEmpty()) {
            return;
        }
        generator.writeArrayFieldStart(GAPS);
        for (var gap : gaps) {
            GapCodec.write(generator, gap);
        }
        generator.writeEndArray();
    }

    /** Writes the member {@code counters}; an empty member is omitted, as an absent one reads empty. */
    private static void writeCounters(JsonGenerator generator, IdentifierCounters counters) throws IOException {
        if (counters.isEmpty()) {
            return;
        }
        generator.writeObjectFieldStart(COUNTERS);
        for (var kind : IdentifierCounters.Kind.values()) {
            var value = counters.values().get(kind);
            if (value != null) {
                generator.writeNumberField(kind.wireName(), value);
            }
        }
        generator.writeEndObject();
    }

    /** Writes the member {@code amendments}; an empty list is omitted, as an absent one reads empty. */
    private static void writeAmendments(JsonGenerator generator, List<Amendment> amendments) throws IOException {
        if (amendments.isEmpty()) {
            return;
        }
        generator.writeArrayFieldStart(AMENDMENTS);
        for (var amendment : amendments) {
            generator.writeStartObject();
            generator.writeStringField(AMENDMENT_ID_FIELD, amendment.amendmentId());
            writeInstant(generator, AT, amendment.at());
            generator.writeStringField(PHASE, amendment.phase());
            generator.writeStringField(SOURCE, amendment.source().wireName());
            writeNullableString(generator, QUESTION_ID, amendment.questionId());
            generator.writeStringField(TEXT, amendment.text());
            writeNullableString(generator, SUPERSEDES, amendment.supersedes());
            if (amendment.changes() == null) {
                generator.writeNullField(CHANGES);
            } else {
                generator.writeArrayFieldStart(CHANGES);
                for (var change : amendment.changes()) {
                    generator.writeString(change);
                }
                generator.writeEndArray();
            }
            generator.writeEndObject();
        }
        generator.writeEndArray();
    }

    private static void writeSteps(JsonGenerator generator, Map<String, StepRecord> steps) throws IOException {
        generator.writeObjectFieldStart(STEPS);
        for (var entry : steps.entrySet()) {
            generator.writeObjectFieldStart(entry.getKey());
            writeStepRecord(generator, entry.getValue());
            generator.writeEndObject();
        }
        generator.writeEndObject();
    }

    private static void writeStepRecord(JsonGenerator generator, StepRecord stepRecord) throws IOException {
        generator.writeStringField(OUTCOME, stepRecord.outcome().wireName());
        if (stepRecord.headAtCompletion() != null) {
            generator.writeStringField(HEAD_AT_COMPLETION, stepRecord.headAtCompletion());
        }
        if (stepRecord.workPerformed() != null) {
            generator.writeBooleanField(WORK_PERFORMED, stepRecord.workPerformed());
        }
        if (stepRecord.landingDelivery() != null) {
            generator.writeStringField(LANDING_DELIVERY, stepRecord.landingDelivery());
        }
        if (stepRecord.skipReason() != null) {
            generator.writeStringField(SKIP_REASON, stepRecord.skipReason());
        }
        if (stepRecord.waiverRef() != null) {
            generator.writeStringField(WAIVER_REF, stepRecord.waiverRef());
        }
        if (stepRecord.skipBasis() != null) {
            writeSkipBasis(generator, stepRecord.skipBasis());
        }
        if (stepRecord.assuranceVerdict() != null) {
            generator.writeStringField(ASSURANCE_VERDICT, stepRecord.assuranceVerdict());
        }
        generator.writeArrayFieldStart(FIRINGS);
        for (var firing : stepRecord.firings()) {
            writeFiring(generator, firing);
        }
        generator.writeEndArray();
    }

    private static void writeSkipBasis(JsonGenerator generator, StepRecord.SkipBasis basis) throws IOException {
        generator.writeObjectFieldStart(SKIP_BASIS);
        generator.writeStringField(VERDICT, basis.verdict());
        writeNullableString(generator, H_REC, basis.hRec());
        generator.writeStringField(H_CUR, basis.hCur());
        generator.writeNumberField(CHANGED_PATHS_COUNT, basis.changedPathsCount());
        if (!basis.inputsTouched().isEmpty()) {
            generator.writeArrayFieldStart(INPUTS_TOUCHED);
            for (var path : basis.inputsTouched()) {
                generator.writeString(path);
            }
            generator.writeEndArray();
        }
        generator.writeEndObject();
    }

    private static void writeFiring(JsonGenerator generator, Firing firing) throws IOException {
        generator.writeStartObject();
        writeInstant(generator, FIRED_AT, firing.firedAt());
        generator.writeStringField(CAUSE, firing.cause().wireName());
        generator.writeNumberField(LOOP_BACK_ITERATION, firing.loopBackIteration());
        if (firing.jobId() != null) {
            generator.writeStringField(JOB_ID, firing.jobId());
        }
        if (!firing.queueTaskIds().isEmpty()) {
            generator.writeArrayFieldStart(QUEUE_TASK_IDS);
            for (var taskId : firing.queueTaskIds()) {
                generator.writeString(taskId);
            }
            generator.writeEndArray();
        }
        generator.writeStringField(OUTCOME, firing.outcome().wireName());
        if (firing.headAtCompletion() != null) {
            generator.writeStringField(HEAD_AT_COMPLETION, firing.headAtCompletion());
        }
        if (firing.productive() != null) {
            generator.writeBooleanField(PRODUCTIVE, firing.productive());
        }
        if (firing.refused() != null) {
            generator.writeStringField(REFUSED, firing.refused());
        }
        if (!firing.proposals().isEmpty()) {
            generator.writeArrayFieldStart(PROPOSALS);
            for (var proposal : firing.proposals()) {
                generator.writeStartObject();
                generator.writeStringField(PROPOSAL_ID, proposal.proposalId());
                generator.writeStringField(FILE, proposal.file());
                generator.writeStringField(CHANGE, proposal.change());
                generator.writeStringField(RATIONALE, proposal.rationale());
                generator.writeStringField(DISPOSITION, proposal.disposition().wireName());
                generator.writeEndObject();
            }
            generator.writeEndArray();
        }
        generator.writeEndObject();
    }

    private static void writeRetryCounters(JsonGenerator generator, RetryCounters counters) throws IOException {
        generator.writeObjectFieldStart(RETRY_COUNTERS);
        for (var entry : counters.entries().entrySet()) {
            generator.writeObjectFieldStart(entry.getKey().wireName());
            generator.writeStringField(STATE_ID, entry.getValue().stateId());
            generator.writeNumberField(ATTEMPTS, entry.getValue().attempts());
            generator.writeEndObject();
        }
        generator.writeEndObject();
    }

    private static void writeCommitAttemptCaps(JsonGenerator generator, @Nullable CommitAttemptCaps caps)
            throws IOException {
        if (caps == null) {
            generator.writeNullField(COMMIT_ATTEMPT_CAPS);
            return;
        }
        generator.writeObjectFieldStart(COMMIT_ATTEMPT_CAPS);
        var changeSet = caps.changeSet();
        if (changeSet == null) {
            generator.writeNullField(CHANGE_SET);
        } else {
            generator.writeObjectFieldStart(CHANGE_SET);
            generator.writeStringField(STAGED_TREE, changeSet.stagedTree());
            generator.writeStringField(MESSAGE_DIGEST, changeSet.messageDigest());
            generator.writeNumberField(ATTEMPTS, changeSet.attempts());
            generator.writeEndObject();
        }
        var frame = caps.frame();
        if (frame == null) {
            generator.writeNullField(FRAME);
        } else {
            generator.writeObjectFieldStart(FRAME);
            generator.writeStringField(FRAME_ID, frame.frameId());
            generator.writeNumberField(TASKS, frame.tasks());
            generator.writeEndObject();
        }
        generator.writeEndObject();
    }

    private static void writePolicyCounters(JsonGenerator generator, Map<String, PolicyCounter> counters)
            throws IOException {
        generator.writeObjectFieldStart(POLICY_COUNTERS);
        for (var entry : counters.entrySet()) {
            writePolicyCounter(generator, entry.getKey(), entry.getValue());
        }
        generator.writeEndObject();
    }

    private static void writePolicyCounter(JsonGenerator generator, String name, PolicyCounter counter)
            throws IOException {
        generator.writeObjectFieldStart(name);
        generator.writeNumberField(RETRY_USED, counter.retryUsed());
        writeRenewal(generator, counter.renewedFrom());
        generator.writeNumberField(FIX_USED, counter.fixUsed());
        writeLastRetry(generator, counter.lastRetry());
        writeRounds(generator, counter.rounds());
        generator.writeEndObject();
    }

    private static void writeRenewal(JsonGenerator generator, @Nullable Renewal renewal) throws IOException {
        if (renewal == null) {
            generator.writeNullField(RENEWED_FROM);
            return;
        }
        generator.writeObjectFieldStart(RENEWED_FROM);
        generator.writeNumberField(RETRY_USED, renewal.retryUsed());
        generator.writeNumberField(FIX_USED, renewal.fixUsed());
        generator.writeStringField(REPLAN_ID, renewal.replanId());
        generator.writeEndObject();
    }

    private static void writeLastRetry(JsonGenerator generator, @Nullable LastRetry lastRetry) throws IOException {
        if (lastRetry == null) {
            generator.writeNullField(LAST_RETRY);
            return;
        }
        generator.writeObjectFieldStart(LAST_RETRY);
        generator.writeStringField(REASON, lastRetry.reason());
        generator.writeArrayFieldStart(FINGERPRINTS);
        for (var fingerprint : lastRetry.fingerprints()) {
            generator.writeString(fingerprint);
        }
        generator.writeEndArray();
        generator.writeEndObject();
    }

    private static void writeRounds(JsonGenerator generator, List<RoundRecord> rounds) throws IOException {
        if (rounds.isEmpty()) {
            return;
        }
        generator.writeArrayFieldStart(ROUNDS);
        for (var round : rounds) {
            generator.writeStartObject();
            generator.writeNumberField(ROUND, round.round());
            generator.writeArrayFieldStart(FINDINGS);
            for (var finding : round.findings()) {
                generator.writeString(finding);
            }
            generator.writeEndArray();
            generator.writeObjectFieldStart(REPRODUCED_TESTS);
            for (var reproduced : round.reproducedTests().entrySet()) {
                generator.writeStringField(reproduced.getKey(), reproduced.getValue());
            }
            generator.writeEndObject();
            writeNullableString(generator, FIX_COMMIT, round.fixCommit());
            generator.writeEndObject();
        }
        generator.writeEndArray();
    }

    private static void writeWaiverRequests(JsonGenerator generator, List<WaiverRequest> requests)
            throws IOException {
        generator.writeArrayFieldStart(WAIVER_REQUESTS);
        for (var request : requests) {
            generator.writeStartObject();
            generator.writeStringField(REQUEST_ID, request.requestId());
            generator.writeStringField(GATE, request.gate());
            writeNullableString(generator, POLICY, request.policy());
            generator.writeStringField(RATIONALE, request.rationale());
            writeNullableString(generator, EVIDENCE_URI, request.evidenceUri());
            writeInstant(generator, REQUESTED_AT, request.requestedAt());
            writeNullableString(generator, OUTCOME, request.outcome() == null ? null : request.outcome().wireName());
            writeNullableString(generator, WAIVER_ID, request.waiverId());
            var answered = request.answered();
            if (answered == null) {
                generator.writeNullField(ANSWERED);
            } else {
                generator.writeObjectFieldStart(ANSWERED);
                generator.writeStringField(CHANNEL, answered.channel().wireName());
                writeNullableString(generator, DEVICE_ID, answered.deviceId());
                writeNullableString(generator, REASON, answered.reason());
                writeInstant(generator, AT, answered.at());
                generator.writeEndObject();
            }
            writeNullableString(generator, PR_COMMENT_REF, request.prCommentRef());
            generator.writeEndObject();
        }
        generator.writeEndArray();
    }

    private static void writeCiWaits(JsonGenerator generator, Map<String, CiWaitRecord> waits) throws IOException {
        if (waits.isEmpty()) {
            return;
        }
        generator.writeObjectFieldStart(CI_WAITS);
        for (var entry : waits.entrySet()) {
            var wait = entry.getValue();
            generator.writeObjectFieldStart(entry.getKey());
            generator.writeNumberField(EXPECTED_DURATION_SECONDS, wait.expectedDuration().toSeconds());
            writeInstant(generator, SINCE, wait.since());
            writeInstant(generator, LAST_CHANGE, wait.lastObservedChange());
            writeInstant(generator, OBSERVED_AT, wait.observedAt());
            writeInstant(generator, RETRY_AFTER, wait.retryAfter());
            generator.writeEndObject();
        }
        generator.writeEndObject();
    }

    private static void writeJobs(JsonGenerator generator, Map<String, JobEntry> jobs) throws IOException {
        generator.writeObjectFieldStart(ACTIVE_JOBS);
        for (var entry : jobs.entrySet()) {
            var job = entry.getValue();
            generator.writeObjectFieldStart(entry.getKey());
            generator.writeStringField(JOB_ID, job.jobId());
            generator.writeStringField(KIND, job.kind());
            generator.writeStringField(STATUS, job.status());
            writeInstant(generator, STARTED_AT, job.startedAt());
            generator.writeEndObject();
        }
        generator.writeEndObject();
    }

    private static void writeActiveJob(JsonGenerator generator, @Nullable ActiveJob binding) throws IOException {
        if (binding == null) {
            generator.writeNullField(ACTIVE_JOB);
            return;
        }
        generator.writeObjectFieldStart(ACTIVE_JOB);
        generator.writeStringField(STATE_ID, binding.stateId());
        generator.writeStringField(JOB_ID, binding.jobId());
        generator.writeEndObject();
    }

    private static void writeTasks(JsonGenerator generator, Map<String, TaskEntry> tasks) throws IOException {
        generator.writeObjectFieldStart(ACTIVE_TASKS);
        for (var entry : tasks.entrySet()) {
            var task = entry.getValue();
            generator.writeObjectFieldStart(entry.getKey());
            generator.writeStringField(QUEUE_TASK_ID, task.queueTaskId());
            generator.writeStringField(ROLE, task.role());
            generator.writeStringField(STATE, task.state());
            writeNullableString(generator, OUTCOME, task.outcome());
            writeNullableString(generator, REASON, task.reason());
            generator.writeEndObject();
        }
        generator.writeEndObject();
    }

    /**
     * Writes the member {@code pause}: the object with its five members in schema order, or {@code null} for a plan
     * that runs.
     */
    private static void writePause(JsonGenerator generator, @Nullable PlanPauseRecord pause) throws IOException {
        if (pause == null) {
            generator.writeNullField(PAUSE);
            return;
        }
        generator.writeObjectFieldStart(PAUSE);
        generator.writeStringField(POINT, pause.point());
        writeInstant(generator, REQUESTED_AT, pause.requestedAt());
        if (pause.reachedAt() == null) {
            generator.writeNullField(REACHED_AT);
        } else {
            writeInstant(generator, REACHED_AT, pause.reachedAt());
        }
        generator.writeStringField(CHANNEL, pause.channel());
        writeNullableString(generator, DEVICE_ID, pause.deviceId());
        generator.writeEndObject();
    }

    /**
     * Writes the member {@code outline_gate_passed} where the document would not say it otherwise: for a plan whose
     * gate has passed and that stands in a place a plan before the gate stands in too. Where the phase, the state, the
     * call stack or a counter says it already, the member is omitted, and the record derives it on read.
     */
    private static void writeOutlineGatePassed(JsonGenerator generator, WorkflowStatus status) throws IOException {
        if (status.outlineGatePassed() && !status.reachedBehindOutlineGate()) {
            generator.writeBooleanField(OUTLINE_GATE_PASSED, true);
        }
    }

    /**
     * Writes the member {@code queued_revision}: the object with its four members in schema order; no queued revision
     * is omitted, as an absent one reads none. Whether the chat is still open is derived on read and never written.
     */
    private static void writeQueuedRevision(JsonGenerator generator, @Nullable QueuedRevision queued)
            throws IOException {
        if (queued == null) {
            return;
        }
        generator.writeObjectFieldStart(QUEUED_REVISION);
        generator.writeStringField(CHAT_ID, queued.chatId());
        generator.writeStringField(TURN_ID, queued.turnId());
        generator.writeObjectFieldStart(SUBJECT);
        generator.writeStringField(KIND, queued.subject().kind().wireName());
        generator.writeStringField(QUEUED_SUBJECT_ID, queued.subject().id());
        generator.writeEndObject();
        generator.writeObjectFieldStart(APPLIES);
        generator.writeStringField(APPLIES_KEY, queued.applies().key());
        generator.writeObjectFieldStart(ARGS);
        if (queued.applies().taskId() != null) {
            generator.writeStringField(APPLIES_TASK_ID, queued.applies().taskId());
        }
        generator.writeEndObject();
        generator.writeEndObject();
        generator.writeEndObject();
    }

    /** Reads the member {@code queued_revision}; a plan without a waiting revision carries {@code null} here. */
    private static QueuedRevision readQueuedRevision(JsonParser parser) throws IOException {
        requireObject(parser, QUEUED_REVISION);
        @Nullable String chatId = null;
        @Nullable String turnId = null;
        QueuedRevision.@Nullable Subject subject = null;
        QueuedRevision.@Nullable Applies applies = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case CHAT_ID -> chatId = string(parser, field);
                case TURN_ID -> turnId = string(parser, field);
                case SUBJECT -> subject = readQueuedSubject(parser);
                case APPLIES -> applies = readQueuedApplies(parser);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, QUEUED_REVISION, CHAT_ID, TURN_ID, SUBJECT, APPLIES);
        return new QueuedRevision(chatId, turnId, subject, applies);
    }

    private static QueuedRevision.Subject readQueuedSubject(JsonParser parser) throws IOException {
        requireObject(parser, SUBJECT);
        @Nullable String kind = null;
        @Nullable String id = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case KIND -> kind = string(parser, field);
                case QUEUED_SUBJECT_ID -> id = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, SUBJECT, KIND, QUEUED_SUBJECT_ID);
        var named = kind;
        var subjectKind = Arrays.stream(QueuedRevision.SubjectKind.values())
                .filter(value -> value.wireName().equals(named)).findFirst()
                .orElseThrow(() -> unreadable("'queued_revision.subject.kind' is plan or decision: " + named));
        return new QueuedRevision.Subject(subjectKind, id);
    }

    private static QueuedRevision.Applies readQueuedApplies(JsonParser parser) throws IOException {
        requireObject(parser, APPLIES);
        @Nullable String key = null;
        @Nullable String taskId = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case APPLIES_KEY -> key = string(parser, field);
                case ARGS -> taskId = readQueuedArgs(parser).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, APPLIES, APPLIES_KEY, ARGS);
        return new QueuedRevision.Applies(key, taskId);
    }

    private static Optional<String> readQueuedArgs(JsonParser parser) throws IOException {
        requireObject(parser, ARGS);
        @Nullable String taskId = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            if (!APPLIES_TASK_ID.equals(field)) {
                throw undeclared(field);
            }
            taskId = string(parser, field);
        }
        return Optional.ofNullable(taskId);
    }

    /** Writes the member {@code pending_condition}; the pending entry record writes its bootstrap's overlay with it. */
    static void writeCondition(JsonGenerator generator, @Nullable PendingCondition condition) throws IOException {
        if (condition == null) {
            generator.writeNullField(PENDING_CONDITION);
            return;
        }
        generator.writeObjectFieldStart(PENDING_CONDITION);
        generator.writeStringField(KIND, condition.kind());
        generator.writeNumberField(REMEDY_ATTEMPTS, condition.remedyAttempts());
        var integrities = condition.integrities();
        if (integrities.isEmpty()) {
            generator.writeNullField(INTEGRITY);
        } else {
            generator.writeArrayFieldStart(INTEGRITY);
            for (var integrity : integrities) {
                writeIntegrity(generator, integrity);
            }
            generator.writeEndArray();
        }
        generator.writeFieldName(FACTS);
        generator.writeRawValue(condition.facts());
        writeInstant(generator, RAISED_AT, condition.raisedAt());
        generator.writeEndObject();
    }

    /** Writes one cause of the {@code integrity} list. */
    private static void writeIntegrity(JsonGenerator generator, Integrity integrity) throws IOException {
        generator.writeStartObject();
        generator.writeStringField(KIND, integrity.kind());
        writeNullableString(generator, STORE, integrity.store());
        writeNullableNumber(generator, RECORDED_SIZE, integrity.recordedSize());
        writeNullableNumber(generator, CURRENT_SIZE, integrity.currentSize());
        writeNullableString(generator, RECORDED_DIGEST, integrity.recordedDigest());
        writeNullableString(generator, CURRENT_DIGEST, integrity.currentDigest());
        generator.writeArrayFieldStart(PARTS);
        for (var part : integrity.parts()) {
            generator.writeStartObject();
            generator.writeStringField(PATH, part.path());
            writeNullableString(generator, RECORDED_DIGEST, part.recordedDigest());
            writeNullableString(generator, CURRENT_DIGEST, part.currentDigest());
            writeNullableString(generator, MODE, part.mode());
            generator.writeEndObject();
        }
        generator.writeEndArray();
        generator.writeEndObject();
    }

    private static void writeNullableNumber(JsonGenerator generator, String field, @Nullable Long value)
            throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeNumberField(field, value.longValue());
        }
    }

    private static void writeNullableString(JsonGenerator generator, String field, @Nullable String value) throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, value);
        }
    }

    /** Writes a flag whose absence reads as {@code false} only when it is set. */
    private static void writeWhenTrue(JsonGenerator generator, String field, boolean value) throws IOException {
        if (value) {
            generator.writeBooleanField(field, true);
        }
    }

    /** Writes a member whose absence and whose {@code null} read alike only when it holds a value. */
    private static void writePresentString(JsonGenerator generator, String field, @Nullable String value)
            throws IOException {
        if (value != null) {
            generator.writeStringField(field, value);
        }
    }

    private static void writeRemediationCause(JsonGenerator generator, String field,
            @Nullable RemediationCause cause) throws IOException {
        if (cause != null) {
            generator.writeStringField(field, cause.wireName());
        }
    }

    private static Optional<RemediationCause> readRemediationCause(JsonParser parser, String field)
            throws IOException {
        var named = nullableString(parser, field).orElse(null);
        if (named == null) {
            return Optional.empty();
        }
        return Optional.of(RemediationCause.fromWireName(named).orElseThrow(() -> unreadable(
                "'remediation_cause' is one of %s: %s".formatted(Arrays.stream(RemediationCause.values())
                        .map(RemediationCause::wireName).toList(), named))));
    }

    // one case per schema member, in schema order, by design (the pattern of the sibling codecs)
    @SuppressWarnings({"java:S3776", "java:S1479"})
    private static WorkflowStatus readDocument(JsonParser parser, byte[] document) throws IOException {
        var status = WorkflowStatus.builder().callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).ciWaits(Map.of()).activeJobs(Map.of()).activeTasks(Map.of())
                .slots(Map.of());
        var retained = new LinkedHashMap<String, String>();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            if (STEPS.equals(field)) {
                status.steps(StrictJson.map(parser, field, WorkflowStatusCodec::readStepRecord));
            } else if (WATCH_RESTARTS.equals(field)) {
                status.watchRestarts(integer(parser, field));
            } else {
                switch (field) {
                    case FIELD_FORMAT_VERSION -> parser.skipChildren();
                    case SCOPE_TYPE -> status.scopeType(scopeType(string(parser, field)));
                    case SCOPE_ID -> status.scopeId(nullableString(parser, field).orElse(null));
                    case TITLE -> status.title(nullableString(parser, field).orElse(null));
                    case CREATED_AT -> status.createdAt(instant(parser, field));
                    case PHASE_ENTERED_AT -> status.phaseEnteredAt(instant(parser, field));
                    case PAUSE -> status.pause(isNull(parser) ? null : readPause(parser));
                    case TERMINAL_REASON -> status.terminalReason(nullableString(parser, field).orElse(null));
                    case OUTCOME -> status.outcome(readOutcome(parser, field).orElse(null));
                    case SETUP_ASPECT -> status.setupAspect(nullableString(parser, field).orElse(null));
                    case WORKTREE_PATH -> status.worktreePath(nullableString(parser, field).orElse(null));
                    case REMEDIATION_CAUSE -> status.remediationCause(readRemediationCause(parser, field).orElse(null));
                    case PHASE -> status.phase(string(parser, field));
                    case STATE -> status.state(string(parser, field));
                    case CALL_STACK -> status.callStack(
                            StrictJson.array(parser, field, WorkflowStatusCodec::readFrame));
                    case SLOTS -> status.slots(StrictJson.map(parser, field, WorkflowStatusCodec::readSlot));
                    case LOOP_BACK_ITERATION -> status.loopBackIteration(integer(parser, field));
                    case COUNTERS -> status.counters(readCounters(parser));
                    case AMENDMENTS -> status.amendments(
                            StrictJson.array(parser, field, WorkflowStatusCodec::readAmendment));
                    case INSTANCE_VERSION -> status.instanceVersion(
                            isNull(parser) ? null : intOf(integer(parser, field), field));
                    case RETRY_COUNTERS -> status.retryCounters(readRetryCounters(parser));
                    case COMMIT_ATTEMPT_CAPS -> status.commitAttemptCaps(
                            isNull(parser) ? null : readCommitAttemptCaps(parser));
                    case OUTLINE_LOOP_BACKS -> status.outlineLoopBacks(integer(parser, field));
                    case OUTLINE_REVIEW_REVISIONS -> status.outlineReviewRevisions(integer(parser, field));
                    case OUTLINE_GATE_PASSED -> status.outlineGatePassed(StrictJson.bool(parser, field));
                    case QUEUED_REVISION -> status.queuedRevision(isNull(parser) ? null : readQueuedRevision(parser));
                    case POST_RUN_ONLY -> status.postRunOnly(StrictJson.bool(parser, field));
                    case POLICY_COUNTERS -> status.policyCounters(
                            StrictJson.map(parser, field, WorkflowStatusCodec::readPolicyCounter));
                    case WAIVER_REQUESTS -> status.waiverRequests(
                            StrictJson.array(parser, field, WorkflowStatusCodec::readWaiverRequest));
                    case REPLAN_PENDING -> status.replanPending(
                            isNull(parser) ? null : ReplanCodec.readTrigger(parser, field, document));
                    case REPLANS -> status.replans(isNull(parser) ? List.of() : StrictJson.array(parser, field,
                            (element, name) -> ReplanCodec.readRecord(element, name, document)));
                    case FOLLOW_UPS -> status.followUps(isNull(parser) ? List.of()
                            : StrictJson.array(parser, field, ReplanCodec::readFollowUp));
                    case GAPS -> status.gaps(StrictJson.array(parser, field, GapCodec::read));
                    case CI_WAITS -> status.ciWaits(
                            StrictJson.map(parser, field, WorkflowStatusCodec::readCiWait));
                    case ACTIVE_JOBS -> status.activeJobs(
                            StrictJson.map(parser, field, WorkflowStatusCodec::readJob));
                    case ACTIVE_JOB -> status.activeJob(isNull(parser) ? null : readActiveJob(parser));
                    case ACTIVE_TASKS -> status.activeTasks(
                            StrictJson.map(parser, field, WorkflowStatusCodec::readTask));
                    case PENDING_CONDITION -> status.pendingCondition(
                            isNull(parser) ? null : readCondition(parser, document));
                    case UPDATED_AT -> status.updatedAt(instant(parser, field));
                    default -> {
                        if (!RETAINED_MEMBERS.contains(field)) {
                            throw undeclared(field);
                        }
                        retained.put(field, raw(parser, document));
                    }
                }
            }
        }
        requireFields(seen, "document", SCOPE_TYPE, SCOPE_ID, PHASE, STATE, LOOP_BACK_ITERATION, CREATED_AT,
                PHASE_ENTERED_AT, UPDATED_AT);
        var built = status.retained(retained).build();
        if (built.scopeType() != JournalScopeType.PLAN && built.watchRestarts() != 0) {
            throw unreadable("'watch_restarts' is a plan-scope member");
        }
        return built;
    }

    private static @Nullable Boolean nullableBool(JsonParser parser, String field) {
        return parser.currentToken() == JsonToken.VALUE_NULL ? null : StrictJson.bool(parser, field);
    }

    private static StepRecord readStepRecord(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        StepRecord.@Nullable Outcome outcome = null;
        @Nullable String headAtCompletion = null;
        @Nullable Boolean workPerformed = null;
        @Nullable String landingDelivery = null;
        @Nullable String skipReason = null;
        @Nullable String waiverRef = null;
        StepRecord.@Nullable SkipBasis skipBasis = null;
        @Nullable String assuranceVerdict = null;
        @Nullable List<Firing> firings = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case OUTCOME -> outcome = readStepOutcome(parser, field);
                case HEAD_AT_COMPLETION -> headAtCompletion = nullableString(parser, field).orElse(null);
                case WORK_PERFORMED -> workPerformed = nullableBool(parser, field);
                case LANDING_DELIVERY -> landingDelivery = nullableString(parser, field).orElse(null);
                case SKIP_REASON -> skipReason = nullableString(parser, field).orElse(null);
                case WAIVER_REF -> waiverRef = nullableString(parser, field).orElse(null);
                case SKIP_BASIS -> skipBasis = isNull(parser) ? null : readSkipBasis(parser, field);
                case ASSURANCE_VERDICT -> assuranceVerdict = nullableString(parser, field).orElse(null);
                case FIRINGS -> firings = StrictJson.array(parser, field, WorkflowStatusCodec::readFiring);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "step record", OUTCOME, FIRINGS);
        return StepRecord.builder().outcome(outcome).headAtCompletion(headAtCompletion)
                .workPerformed(workPerformed).landingDelivery(landingDelivery).skipReason(skipReason)
                .waiverRef(waiverRef).skipBasis(skipBasis).assuranceVerdict(assuranceVerdict)
                .firings(Objects.requireNonNull(firings)).build();
    }

    private static StepRecord.Outcome readStepOutcome(JsonParser parser, String field) throws IOException {
        var raw = string(parser, field);
        return StepRecord.Outcome.fromWireName(raw)
                .orElseThrow(() -> unreadable(UNDECLARED_VALUE.formatted(field, raw)));
    }

    private static StepRecord.SkipBasis readSkipBasis(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String verdict = null;
        @Nullable String hRec = null;
        @Nullable String hCur = null;
        @Nullable Long changedPathsCount = null;
        List<String> inputsTouched = List.of();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case VERDICT -> verdict = string(parser, field);
                case H_REC -> hRec = nullableString(parser, field).orElse(null);
                case H_CUR -> hCur = string(parser, field);
                case CHANGED_PATHS_COUNT -> changedPathsCount = integer(parser, field);
                case INPUTS_TOUCHED -> inputsTouched = StrictJson.stringList(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "skip basis", VERDICT, H_REC, H_CUR, CHANGED_PATHS_COUNT);
        return StepRecord.SkipBasis.builder().verdict(verdict).hRec(hRec).hCur(hCur)
                .changedPathsCount(intOf(Objects.requireNonNull(changedPathsCount), CHANGED_PATHS_COUNT))
                .inputsTouched(inputsTouched).build();
    }

    private static Firing readFiring(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable Instant firedAt = null;
        Firing.@Nullable Cause cause = null;
        @Nullable Long loopBackIteration = null;
        @Nullable String jobId = null;
        List<String> queueTaskIds = List.of();
        Firing.@Nullable Outcome outcome = null;
        @Nullable String headAtCompletion = null;
        @Nullable Boolean productive = null;
        @Nullable String refused = null;
        List<Firing.Proposal> proposals = List.of();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIRED_AT -> firedAt = instant(parser, field);
                case CAUSE -> cause = readFiringCause(parser, field);
                case LOOP_BACK_ITERATION -> loopBackIteration = integer(parser, field);
                case JOB_ID -> jobId = nullableString(parser, field).orElse(null);
                case QUEUE_TASK_IDS -> queueTaskIds = StrictJson.stringList(parser, field);
                case OUTCOME -> outcome = readFiringOutcome(parser, field);
                case HEAD_AT_COMPLETION -> headAtCompletion = nullableString(parser, field).orElse(null);
                case PRODUCTIVE -> productive = nullableBool(parser, field);
                case REFUSED -> refused = nullableString(parser, field).orElse(null);
                case PROPOSALS -> proposals = StrictJson.array(parser, field, WorkflowStatusCodec::readProposal);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "firing", FIRED_AT, CAUSE, LOOP_BACK_ITERATION, OUTCOME);
        return Firing.builder().firedAt(firedAt).cause(cause)
                .loopBackIteration(Objects.requireNonNull(loopBackIteration)).jobId(jobId)
                .queueTaskIds(queueTaskIds).outcome(outcome).headAtCompletion(headAtCompletion)
                .productive(productive).refused(refused).proposals(proposals).build();
    }

    private static Firing.Cause readFiringCause(JsonParser parser, String field) throws IOException {
        var raw = string(parser, field);
        return Firing.Cause.fromWireName(raw).orElseThrow(() -> unreadable(UNDECLARED_VALUE.formatted(field, raw)));
    }

    private static Firing.Outcome readFiringOutcome(JsonParser parser, String field) throws IOException {
        var raw = string(parser, field);
        return Firing.Outcome.fromWireName(raw).orElseThrow(() -> unreadable(UNDECLARED_VALUE.formatted(field, raw)));
    }

    private static Firing.Proposal readProposal(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String proposalId = null;
        @Nullable String file = null;
        @Nullable String change = null;
        @Nullable String rationale = null;
        Firing.Proposal.@Nullable Disposition disposition = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case PROPOSAL_ID -> proposalId = string(parser, field);
                case FILE -> file = string(parser, field);
                case CHANGE -> change = string(parser, field);
                case RATIONALE -> rationale = string(parser, field);
                case DISPOSITION -> {
                    var raw = string(parser, field);
                    disposition = Firing.Proposal.Disposition.fromWireName(raw)
                            .orElseThrow(() -> unreadable(UNDECLARED_VALUE.formatted(field, raw)));
                }
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "proposal", PROPOSAL_ID, FILE, CHANGE, RATIONALE, DISPOSITION);
        return Firing.Proposal.builder().proposalId(proposalId).file(file).change(change)
                .rationale(rationale).disposition(disposition).build();
    }

    /** Reads the closed plan outcome; empty before the terminal. */
    private static Optional<PlanOutcome> readOutcome(JsonParser parser, String field) throws IOException {
        var raw = nullableString(parser, field).orElse(null);
        if (raw == null) {
            return Optional.empty();
        }
        return Optional.of(PlanOutcome.of(raw).orElseThrow(
                () -> unreadable("'outcome' has the undeclared value '%s'".formatted(raw))));
    }

    /** Reads one call frame; the frames of a pending entry record's bootstrap have the same shape. */
    static CallFrame readFrame(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String callerWorkflowId = null;
        @Nullable String callerStateId = null;
        @Nullable String subworkflowId = null;
        @Nullable String entry = null;
        @Nullable Map<String, BoundArg> boundArgs = null;
        @Nullable Map<String, ArgSource> argSources = null;
        @Nullable String commandIdRaw = null;
        @Nullable String correlationIdRaw = null;
        @Nullable Instant pushedAt = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case CALLER_WORKFLOW_ID -> callerWorkflowId = string(parser, field);
                case CALLER_STATE_ID -> callerStateId = string(parser, field);
                case SUBWORKFLOW_ID -> subworkflowId = string(parser, field);
                case ENTRY -> entry = string(parser, field);
                case BOUND_ARGS -> boundArgs = StrictJson.map(parser, field, WorkflowStatusCodec::readBoundArg);
                case ARG_SOURCES -> argSources = StrictJson.map(parser, field, WorkflowStatusCodec::readArgSource);
                case COMMAND_ID -> commandIdRaw = string(parser, field);
                case CORRELATION_ID -> correlationIdRaw = string(parser, field);
                case PUSHED_AT -> pushedAt = instant(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "call frame", CALLER_WORKFLOW_ID, CALLER_STATE_ID, SUBWORKFLOW_ID, ENTRY,
                BOUND_ARGS, ARG_SOURCES, COMMAND_ID, CORRELATION_ID, PUSHED_AT);
        final var commandIdValue = commandIdRaw;
        final var correlationIdValue = correlationIdRaw;
        var commandId = CommandId.parse(commandIdValue)
                .orElseThrow(() -> unreadable("'command_id' is malformed: " + commandIdValue));
        var correlationId = CorrelationId.parse(correlationIdValue)
                .orElseThrow(() -> unreadable("'correlation_id' is malformed: " + correlationIdValue));
        return new CallFrame(callerWorkflowId, callerStateId, subworkflowId, entry, boundArgs, argSources,
                commandId, correlationId, pushedAt);
    }

    /**
     * @param value the read integer
     * @param field the name of the field
     * @return the value as an {@code int}
     * @throws StoreRefusal if the value exceeds an {@code int}
     */
    private static int intOf(long value, String field) {
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw unreadable("'%s' is out of range: %d".formatted(field, value));
        }
        return (int) value;
    }

    private static ArgSource readArgSource(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String source = null;
        @Nullable String sourceRef = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case SOURCE -> source = string(parser, field);
                case SOURCE_REF -> sourceRef = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "arg source '%s'".formatted(name), SOURCE);
        return new ArgSource(source, sourceRef);
    }

    private static Slot readSlot(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String value = null;
        @Nullable String source = null;
        @Nullable String sourceRef = null;
        @Nullable Instant filledAt = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case SLOT_VALUE -> value = string(parser, field);
                case SOURCE -> source = string(parser, field);
                case SOURCE_REF -> sourceRef = nullableString(parser, field).orElse(null);
                case FILLED_AT -> filledAt = instant(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "slot '%s'".formatted(name), SLOT_VALUE, SOURCE, FILLED_AT);
        return new Slot(value, source, sourceRef, filledAt);
    }

    private static BoundArg readBoundArg(JsonParser parser, String name) throws IOException {
        return switch (parser.currentToken()) {
            case VALUE_STRING -> new BoundArg.StringArg(parser.getText());
            case VALUE_NUMBER_INT -> new BoundArg.IntegerArg(integer(parser, name));
            case START_ARRAY -> {
                var values = new LinkedHashSet<String>();
                for (var value : StrictJson.stringList(parser, name)) {
                    if (!values.add(value)) {
                        throw unreadable("bound argument '%s' holds '%s' twice".formatted(name, value));
                    }
                }
                yield new BoundArg.StringSetArg(values);
            }
            case null, default -> throw unreadable(
                    "bound argument '%s' must be a string, an integer or an array of strings".formatted(name));
        };
    }

    private static IdentifierCounters readCounters(JsonParser parser) throws IOException {
        requireObject(parser, COUNTERS);
        var values = new LinkedHashMap<IdentifierCounters.Kind, Long>();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var key = nextField(parser, seen);
            var kind = IdentifierCounters.Kind.fromWireName(key).orElseThrow(
                    () -> unreadable("'counters' has the undeclared kind '%s'".formatted(key)));
            values.put(kind, integer(parser, key));
        }
        return new IdentifierCounters(values);
    }

    private static Amendment readAmendment(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String amendmentId = null;
        @Nullable Instant at = null;
        @Nullable String phase = null;
        @Nullable DeciderKind source = null;
        @Nullable String questionId = null;
        @Nullable String text = null;
        @Nullable String supersedes = null;
        @Nullable List<String> changes = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case AMENDMENT_ID_FIELD -> amendmentId = string(parser, field);
                case AT -> at = instant(parser, field);
                case PHASE -> phase = string(parser, field);
                case SOURCE -> {
                    var wireName = string(parser, field);
                    source = DeciderKind.fromWireName(wireName).orElseThrow(
                            () -> unreadable(UNDECLARED_VALUE.formatted(field, wireName)));
                }
                case QUESTION_ID -> questionId = nullableString(parser, field).orElse(null);
                case TEXT -> text = string(parser, field);
                case SUPERSEDES -> supersedes = nullableString(parser, field).orElse(null);
                case CHANGES -> changes = isNull(parser) ? null : StrictJson.stringList(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "amendment '%s'".formatted(name), AMENDMENT_ID_FIELD, AT, PHASE, SOURCE, TEXT);
        try {
            return Amendment.builder().amendmentId(amendmentId).at(at).phase(phase).source(source)
                    .questionId(questionId).text(text).supersedes(supersedes).changes(changes).build();
        } catch (IllegalArgumentException e) {
            throw unreadable(e.getMessage(), e);
        }
    }

    private static RetryCounters readRetryCounters(JsonParser parser) throws IOException {
        requireObject(parser, RETRY_COUNTERS);
        var entries = new EnumMap<RetryRule, RetryCounters.Entry>(RetryRule.class);
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var key = nextField(parser, seen);
            var rule = RetryRule.ofWireName(key).orElseThrow(
                    () -> unreadable("'retry_counters' has the undeclared key '%s'".formatted(key)));
            entries.put(rule, readRetryEntry(parser, key));
        }
        return new RetryCounters(entries);
    }

    private static RetryCounters.Entry readRetryEntry(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String stateId = null;
        long attempts = 0;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case STATE_ID -> stateId = string(parser, field);
                case ATTEMPTS -> attempts = integer(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "retry counter '%s'".formatted(name), STATE_ID, ATTEMPTS);
        return new RetryCounters.Entry(stateId, attempts);
    }

    private static CommitAttemptCaps readCommitAttemptCaps(JsonParser parser) throws IOException {
        requireObject(parser, COMMIT_ATTEMPT_CAPS);
        CommitAttemptCaps.ChangeSet changeSet = null;
        CommitAttemptCaps.Frame frame = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case CHANGE_SET -> changeSet = isNull(parser) ? null : readChangeSetAttempts(parser);
                case FRAME -> frame = isNull(parser) ? null : readAttemptFrame(parser);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, COMMIT_ATTEMPT_CAPS, CHANGE_SET, FRAME);
        return new CommitAttemptCaps(changeSet, frame);
    }

    private static CommitAttemptCaps.ChangeSet readChangeSetAttempts(JsonParser parser) throws IOException {
        requireObject(parser, CHANGE_SET);
        @Nullable String stagedTree = null;
        @Nullable String messageDigest = null;
        int attempts = 0;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case STAGED_TREE -> stagedTree = string(parser, field);
                case MESSAGE_DIGEST -> messageDigest = string(parser, field);
                case ATTEMPTS -> attempts = intOf(integer(parser, field), field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "change set of 'commit_attempt_caps'", STAGED_TREE, MESSAGE_DIGEST, ATTEMPTS);
        return new CommitAttemptCaps.ChangeSet(stagedTree, messageDigest, attempts);
    }

    private static CommitAttemptCaps.Frame readAttemptFrame(JsonParser parser) throws IOException {
        requireObject(parser, FRAME);
        @Nullable String frameId = null;
        int tasks = 0;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FRAME_ID -> frameId = string(parser, field);
                case TASKS -> tasks = intOf(integer(parser, field), field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "frame of 'commit_attempt_caps'", FRAME_ID, TASKS);
        return new CommitAttemptCaps.Frame(frameId, tasks);
    }

    private static PolicyCounter readPolicyCounter(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        long retryUsed = 0;
        long fixUsed = 0;
        @Nullable Renewal renewedFrom = null;
        @Nullable LastRetry lastRetry = null;
        List<RoundRecord> rounds = new ArrayList<>();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case RETRY_USED -> retryUsed = integer(parser, field);
                case FIX_USED -> fixUsed = integer(parser, field);
                case RENEWED_FROM -> renewedFrom = isNull(parser) ? null : readRenewal(parser);
                case LAST_RETRY -> lastRetry = isNull(parser) ? null : readLastRetry(parser);
                case ROUNDS -> rounds = readRounds(parser, name);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "policy counter '%s'".formatted(name), RETRY_USED, FIX_USED);
        return new PolicyCounter(retryUsed, fixUsed, renewedFrom, lastRetry, rounds);
    }

    private static List<RoundRecord> readRounds(JsonParser parser, String name) throws IOException {
        requireArray(parser, ROUNDS);
        var rounds = new ArrayList<RoundRecord>();
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            requireObject(parser, "round of policy counter '%s'".formatted(name));
            long round = 0;
            @Nullable List<String> findings = null;
            @Nullable Map<String, String> reproducedTests = null;
            @Nullable String fixCommit = null;
            var seen = new HashSet<String>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = nextField(parser, seen);
                switch (field) {
                    case ROUND -> round = integer(parser, field);
                    case FINDINGS -> findings = StrictJson.stringList(parser, field);
                    case REPRODUCED_TESTS -> reproducedTests = StrictJson.map(parser, field, StrictJson::string);
                    case FIX_COMMIT -> fixCommit = nullableString(parser, field).orElse(null);
                    default -> throw undeclared(field);
                }
            }
            requireFields(seen, "round of policy counter '%s'".formatted(name), ROUND, FINDINGS, REPRODUCED_TESTS,
                    FIX_COMMIT);
            rounds.add(new RoundRecord(round, findings, reproducedTests, fixCommit));
        }
        return rounds;
    }

    private static Renewal readRenewal(JsonParser parser) throws IOException {
        requireObject(parser, RENEWED_FROM);
        long retryUsed = 0;
        long fixUsed = 0;
        @Nullable String replanId = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case RETRY_USED -> retryUsed = integer(parser, field);
                case FIX_USED -> fixUsed = integer(parser, field);
                case REPLAN_ID -> replanId = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, RENEWED_FROM, RETRY_USED, FIX_USED, REPLAN_ID);
        return new Renewal(retryUsed, fixUsed, replanId);
    }

    private static LastRetry readLastRetry(JsonParser parser) throws IOException {
        requireObject(parser, LAST_RETRY);
        @Nullable String reason = null;
        @Nullable List<String> fingerprints = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case REASON -> reason = string(parser, field);
                case FINGERPRINTS -> fingerprints = StrictJson.stringList(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, LAST_RETRY, REASON, FINGERPRINTS);
        return new LastRetry(reason, fingerprints);
    }

    private static WaiverRequest readWaiverRequest(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        var request = WaiverRequest.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case REQUEST_ID -> request.requestId(string(parser, field));
                case GATE -> request.gate(string(parser, field));
                case POLICY -> request.policy(nullableString(parser, field).orElse(null));
                case RATIONALE -> request.rationale(string(parser, field));
                case EVIDENCE_URI -> request.evidenceUri(nullableString(parser, field).orElse(null));
                case REQUESTED_AT -> request.requestedAt(instant(parser, field));
                case OUTCOME -> request.outcome(nullableString(parser, field)
                        .map(wire -> WaiverRecordCodec.enumValue(wire, WaiverRequestOutcome::fromWireName,
                                "waiver_requests.outcome")).orElse(null));
                case WAIVER_ID -> request.waiverId(nullableString(parser, field).orElse(null));
                case ANSWERED -> request.answered(isNull(parser) ? null : readAnswered(parser));
                case PR_COMMENT_REF -> request.prCommentRef(nullableString(parser, field).orElse(null));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "waiver request '%s'".formatted(name), REQUEST_ID, GATE, RATIONALE, REQUESTED_AT);
        return request.build();
    }

    private static WaiverRequest.Answered readAnswered(JsonParser parser) throws IOException {
        requireObject(parser, ANSWERED);
        @Nullable Channel channel = null;
        @Nullable String deviceId = null;
        @Nullable String reason = null;
        @Nullable Instant at = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case CHANNEL -> channel = WaiverRecordCodec.enumValue(string(parser, field), Channel::fromWireName,
                        "answered.channel");
                case DEVICE_ID -> deviceId = nullableString(parser, field).orElse(null);
                case REASON -> reason = nullableString(parser, field).orElse(null);
                case AT -> at = instant(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, ANSWERED, CHANNEL, DEVICE_ID, AT);
        return new WaiverRequest.Answered(channel, deviceId, reason, at);
    }

    private static CiWaitRecord readCiWait(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable Duration expectedDuration = null;
        @Nullable Instant since = null;
        @Nullable Instant lastChange = null;
        @Nullable Instant observedAt = null;
        @Nullable Instant retryAfter = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case EXPECTED_DURATION_SECONDS -> expectedDuration = Duration.ofSeconds(integer(parser, field));
                case SINCE -> since = instant(parser, field);
                case LAST_CHANGE -> lastChange = instant(parser, field);
                case OBSERVED_AT -> observedAt = instant(parser, field);
                case RETRY_AFTER -> retryAfter = nullableInstant(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "ci wait '%s'".formatted(name), EXPECTED_DURATION_SECONDS, SINCE, LAST_CHANGE,
                OBSERVED_AT, RETRY_AFTER);
        return new CiWaitRecord(expectedDuration, since, lastChange, observedAt, retryAfter);
    }

    private static JobEntry readJob(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String jobId = null;
        @Nullable String kind = null;
        @Nullable String status = null;
        @Nullable Instant startedAt = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case JOB_ID -> jobId = string(parser, field);
                case KIND -> kind = string(parser, field);
                case STATUS -> status = string(parser, field);
                case STARTED_AT -> startedAt = instant(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "active job '%s'".formatted(name), JOB_ID, KIND, STATUS, STARTED_AT);
        return new JobEntry(jobId, kind, status, startedAt);
    }

    private static ActiveJob readActiveJob(JsonParser parser) throws IOException {
        requireObject(parser, ACTIVE_JOB);
        @Nullable String stateId = null;
        @Nullable String jobId = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case STATE_ID -> stateId = string(parser, field);
                case JOB_ID -> jobId = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, ACTIVE_JOB, STATE_ID, JOB_ID);
        return new ActiveJob(stateId, jobId);
    }

    private static TaskEntry readTask(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String queueTaskId = null;
        @Nullable String role = null;
        @Nullable String state = null;
        @Nullable String outcome = null;
        @Nullable String reason = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case QUEUE_TASK_ID -> queueTaskId = string(parser, field);
                case ROLE -> role = string(parser, field);
                case STATE -> state = string(parser, field);
                case OUTCOME -> outcome = nullableString(parser, field).orElse(null);
                case REASON -> reason = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "active task '%s'".formatted(name), QUEUE_TASK_ID, ROLE, STATE, OUTCOME);
        return new TaskEntry(queueTaskId, role, state, outcome, reason);
    }

    /** Reads a condition overlay; a pending entry record's bootstrap carries one of the same shape. */
    static PendingCondition readCondition(JsonParser parser, byte[] document) throws IOException {
        requireObject(parser, PENDING_CONDITION);
        @Nullable String kind = null;
        long remedyAttempts = 0;
        var integrities = List.<Integrity>of();
        @Nullable String facts = null;
        @Nullable Instant raisedAt = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case KIND -> kind = string(parser, field);
                case REMEDY_ATTEMPTS -> remedyAttempts = integer(parser, field);
                case INTEGRITY -> integrities = isNull(parser) ? List.of() : readIntegrities(parser);
                case FACTS -> {
                    requireObject(parser, field);
                    facts = raw(parser, document);
                }
                case RAISED_AT -> raisedAt = instant(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, PENDING_CONDITION, KIND, FACTS, RAISED_AT);
        return new PendingCondition(kind, remedyAttempts, integrities, facts, raisedAt);
    }

    /** Reads the member {@code pause}; a plan that runs carries {@code null} here. */
    private static PlanPauseRecord readPause(JsonParser parser) throws IOException {
        requireObject(parser, PAUSE);
        @Nullable String point = null;
        @Nullable Instant requestedAt = null;
        @Nullable Instant reachedAt = null;
        @Nullable String channel = null;
        @Nullable String deviceId = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case POINT -> point = string(parser, field);
                case REQUESTED_AT -> requestedAt = instant(parser, field);
                case REACHED_AT -> reachedAt = isNull(parser) ? null : instant(parser, field);
                case CHANNEL -> channel = string(parser, field);
                case DEVICE_ID -> deviceId = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, PAUSE, POINT, REQUESTED_AT, REACHED_AT, CHANNEL, DEVICE_ID);
        return new PlanPauseRecord(point, requestedAt, reachedAt, channel, deviceId);
    }

    /** Reads the {@code integrity} member: the list of causes of a breach, refusal naming the member. */
    private static List<Integrity> readIntegrities(JsonParser parser) throws IOException {
        return StrictJson.array(parser, INTEGRITY, WorkflowStatusCodec::readIntegrity);
    }

    private static Integrity readIntegrity(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String kind = null;
        @Nullable String store = null;
        @Nullable Long recordedSize = null;
        @Nullable Long currentSize = null;
        @Nullable String recordedDigest = null;
        @Nullable String currentDigest = null;
        var parts = List.<Integrity.GitPart>of();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case KIND -> kind = string(parser, field);
                case STORE -> store = nullableString(parser, field).orElse(null);
                case RECORDED_SIZE -> recordedSize = nullableNumber(parser, field).orElse(null);
                case CURRENT_SIZE -> currentSize = nullableNumber(parser, field).orElse(null);
                case RECORDED_DIGEST -> recordedDigest = nullableString(parser, field).orElse(null);
                case CURRENT_DIGEST -> currentDigest = nullableString(parser, field).orElse(null);
                case PARTS -> parts = readGitParts(parser);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, KIND, STORE, RECORDED_SIZE, CURRENT_SIZE, RECORDED_DIGEST, CURRENT_DIGEST, PARTS);
        if (!IntegrityKind.GIT_METADATA_CHANGED.wireName().equals(kind) && (store == null || recordedDigest == null)) {
            throw unreadable("'integrity.store' and 'integrity.recorded_digest' are required for " + kind);
        }
        return new Integrity(kind, store, recordedSize, currentSize, recordedDigest, currentDigest, parts);
    }

    private static List<Integrity.GitPart> readGitParts(JsonParser parser) throws IOException {
        return StrictJson.array(parser, PARTS, WorkflowStatusCodec::readGitPart);
    }

    private static Integrity.GitPart readGitPart(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String path = null;
        @Nullable String recordedDigest = null;
        @Nullable String currentDigest = null;
        @Nullable String mode = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case PATH -> path = string(parser, field);
                case RECORDED_DIGEST -> recordedDigest = nullableString(parser, field).orElse(null);
                case CURRENT_DIGEST -> currentDigest = nullableString(parser, field).orElse(null);
                case MODE -> mode = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, PATH);
        return new Integrity.GitPart(path, recordedDigest, currentDigest, mode);
    }

    private static Optional<Long> nullableNumber(JsonParser parser, String field) throws IOException {
        return isNull(parser) ? Optional.empty() : Optional.of(integer(parser, field));
    }

    private static JournalScopeType scopeType(String wireName) {
        return JournalScopeType.ofWireName(wireName).filter(type -> type != JournalScopeType.LESSONS).orElseThrow(
                () -> unreadable("'scope_type' has the undeclared value '%s'".formatted(wireName)));
    }

    private static boolean isNull(JsonParser parser) {
        return parser.currentToken() == JsonToken.VALUE_NULL;
    }

    /**
     * Captures the current value as the exact text of the document: from its first byte to the byte after its
     * last token. The pending entry record keeps its raw members the same way.
     */
    static String raw(JsonParser parser, byte[] document) throws IOException {
        var start = parser.currentTokenLocation().getByteOffset();
        parser.skipChildren();
        parser.finishToken();
        var end = parser.currentLocation().getByteOffset();
        return new String(document, Math.toIntExact(start), Math.toIntExact(end - start), StandardCharsets.UTF_8)
                .strip();
    }
}
