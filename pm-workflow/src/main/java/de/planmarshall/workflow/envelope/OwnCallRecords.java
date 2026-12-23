/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.envelope;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.DecisionRecord;
import de.planmarshall.core.store.DecisionRecord.DecisionKind;
import de.planmarshall.core.store.DecisionRecord.Event;
import de.planmarshall.core.store.DecisionRecord.Evidence;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;
import de.planmarshall.core.store.OwnCall;
import de.planmarshall.core.store.ScopeTransaction;

/**
 * The decision-log records of the own calls of an accepted submit (PM-WF-11, PM-WF-19; Phase Workflows § Own Calls of
 * a Writer, <em>Records</em>; Model Work § Decision Points).
 * <p>
 * In the accepting transaction each own call becomes one decided record at the decision point {@value #DECISION_POINT}
 * of the state {@code envelope.task.active}, with the plan task as its subject, the decision kind {@code approach}, the
 * role that submitted as its decider, the call's {@code options}, the {@code call} as its {@code choice} and the
 * {@code reason} as its {@code rationale}. The identifier the scope's counter gives the record, {@code D-<n>}, is the
 * name of the own call.
 * <p>
 * The {@code choice} of a decision-log record holds at most {@value #CHOICE_MAX} characters, while a {@code call} holds
 * up to {@value OwnCall#TEXT_MAX}. A longer call is recorded with its first {@value #CHOICE_CUT} characters and an
 * ellipsis as the choice; the whole call, and what the record's closed evidence cannot hold ({@code kind},
 * {@code touches}, {@code site}, {@code limit}, {@code ends_when}), is kept with the decision's identifier in the task
 * record ({@link OwnCall.Recorded}), from which the pull-request body reads it.
 * <p>
 * The type stages; the caller's transaction commits. A submit that is not accepted never reaches it, so a refused
 * submit, a task that ended without its submit and a re-run that did not pass record no own call.
 *
 * @since 0.1
 */
@UtilityClass
public class OwnCallRecords {

    /** The decision point of an own call. */
    public static final String DECISION_POINT = "execute.own-call";

    /** The most characters the {@code choice} of a decision-log record holds. */
    public static final int CHOICE_MAX = 64;

    /** The characters of a longer call the choice keeps before its ellipsis. */
    public static final int CHOICE_CUT = CHOICE_MAX - 1;

    private static final String ELLIPSIS = "…";

    /**
     * Who submitted the own calls and on what the records rest.
     *
     * @param decider     the role that submitted, of the kind {@code role}
     * @param headSha     the head commit of the worktree at the submit, or {@code null}
     * @param factsDigest the digest of the facts the task was offered with, or {@code null}
     * @since 0.1
     */
    @Builder
    public record Context(DecisionRecord.Decider decider, @Nullable String headSha, @Nullable String factsDigest) {

        /**
         * @throws NullPointerException     if the decider is {@code null}
         * @throws IllegalArgumentException if the decider is no role
         */
        public Context {
            Objects.requireNonNull(decider, "decider");
            if (decider.kind() != DeciderKind.ROLE) {
                throw new IllegalArgumentException("An own call is decided by a role: " + decider.kind().wireName());
            }
        }
    }

    /**
     * What the staging answered.
     *
     * @since 0.1
     */
    public sealed interface Staged permits Recorded, Refused {
    }

    /**
     * The records were added to the transaction.
     *
     * @param ownCalls the own calls with the identifiers of their records, in the order of the submit
     * @param records  the decision-log records, in the same order
     * @since 0.1
     */
    public record Recorded(List<OwnCall.Recorded> ownCalls, List<DecisionRecord> records) implements Staged {

        /** @throws NullPointerException if a list or an element is {@code null} */
        public Recorded {
            ownCalls = List.copyOf(Objects.requireNonNull(ownCalls, "ownCalls"));
            records = List.copyOf(Objects.requireNonNull(records, "records"));
        }
    }

    /**
     * The decision log refused the records; nothing was added to the transaction.
     *
     * @param detail the log's reason
     * @since 0.1
     */
    public record Refused(String detail) implements Staged {

        /** @throws NullPointerException if the detail is {@code null} */
        public Refused {
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * @param call the {@code call} of an own call
     * @return the {@code choice} of its record: the call, or its first {@value #CHOICE_CUT} characters and an ellipsis
     */
    public static String choice(String call) {
        Objects.requireNonNull(call, "call");
        if (call.codePointCount(0, call.length()) <= CHOICE_MAX) {
            return call;
        }
        return call.substring(0, call.offsetByCodePoints(0, CHOICE_CUT)) + ELLIPSIS;
    }

    /**
     * Stages one decision-log record per own call in the accepting transaction of the submit.
     *
     * @param transaction the caller's open transaction of the plan scope
     * @param log         the plan's decision log
     * @param taskId      the submitted plan task, the subject of the records
     * @param calls       the own calls of the accepted submit, in their order
     * @param context     who submitted and on what the records rest
     * @param at          the instant of the transaction
     * @return the recorded own calls, none for an empty list; or the refusal of a log that holds a refused line, with
     *         nothing added to the transaction
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the transaction belongs to another scope
     * @throws IllegalStateException    if the scope has no status document to count the identifiers in, or the log
     *                                  refuses records it read as appendable
     */
    public static Staged stage(ScopeTransaction transaction, DecisionLog log, String taskId, List<OwnCall> calls,
            Context context, Instant at) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(log, "log");
        Objects.requireNonNull(taskId, "taskId");
        Objects.requireNonNull(calls, "calls");
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(at, "at");
        if (calls.isEmpty()) {
            return new Recorded(List.of(), List.of());
        }
        var refusedLines = log.read().refused();
        if (!refusedLines.isEmpty()) {
            return new Refused("The decision log holds a refused line %d and refuses every append"
                    .formatted(refusedLines.getFirst().line()));
        }
        var recorded = new ArrayList<OwnCall.Recorded>();
        var records = new ArrayList<DecisionRecord>();
        for (var call : calls) {
            var decisionId = log.allocateDecisionId(transaction);
            recorded.add(new OwnCall.Recorded(decisionId, call));
            records.add(DecisionRecord.builder()
                    .event(Event.DECIDED)
                    .decisionId(decisionId)
                    .decisionPoint(DECISION_POINT)
                    .stateId(TaskSubmitVerification.STATE_ID)
                    .subject(new Subject(SubjectKind.PLAN_TASK, taskId))
                    .decisionKind(DecisionKind.APPROACH)
                    .decider(context.decider())
                    .evidence(new Evidence(context.factsDigest(), List.of()))
                    .options(call.options())
                    .measurements(List.of())
                    .choice(choice(call.call()))
                    .rationale(call.reason())
                    .headSha(context.headSha())
                    .at(at)
                    .build());
        }
        log.append(transaction, records).ifPresent(refusal -> {
            throw new IllegalStateException(
                    "The decision log refused the records of the own calls: " + refusal.detail());
        });
        return new Recorded(recorded, records);
    }
}
