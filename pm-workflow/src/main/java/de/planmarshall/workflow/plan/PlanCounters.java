/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;


import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.StrictJson;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.engine.LoopBackBudget;
import de.planmarshall.workflow.finalize.CompositeWaitEvaluator;
import de.planmarshall.workflow.sanity.SanityRun;

/**
 * The plan's counters with their caps and sources (Runtime &amp; Interaction Model § Local API; State Catalogue §
 * Running Work): the retry counters, the remediation policy counters, the watch restarts, the re-offers of a running
 * task, the outline loop-backs and the re-planning budget. Every counter is derived on read from the plan's status and
 * records; a counter with no cap in the store names the compiled cap its owner declares or is reported {@code
 * uncapped} with its reason, never with a zero cap.
 *
 * @param counters the counters, in a deterministic order
 * @since 0.1
 */
public record PlanCounters(List<Counter> counters) {

    /**
     * @throws NullPointerException if the counter list is {@code null}
     */
    public PlanCounters {
        counters = List.copyOf(Objects.requireNonNull(counters, "counters"));
    }

    /**
     * One counter of a plan with its value and cap.
     *
     * @param name           the stable counter name
     * @param value          the current value, never negative
     * @param cap            the cap in force; {@code null} when no cap could be resolved
     * @param capSource      where the cap comes from; {@code null} when no cap was resolved
     * @param uncappedReason why the counter is uncapped; {@code null} when a cap was resolved
     * @since 0.1
     */
    @Builder
    public record Counter(String name, long value, @Nullable Long cap, @Nullable String capSource,
    @Nullable String uncappedReason) {

        /**
         * @throws NullPointerException     if the name is {@code null}
         * @throws IllegalArgumentException if the name is blank, the value is negative, both cap fields or neither
         *                                  are set, or the cap is negative
         */
        public Counter {
            Objects.requireNonNull(name, "name");
            if (name.isBlank()) {
                throw new IllegalArgumentException("a counter name must not be blank");
            }
            if (value < 0) {
                throw new IllegalArgumentException("a counter value must not be negative: " + value);
            }
            if ((cap != null) == (uncappedReason != null)) {
                throw new IllegalArgumentException(
                        "a counter names exactly one of its cap and its uncapped reason: " + name);
            }
            if (cap != null && cap < 0) {
                throw new IllegalArgumentException("a counter cap must not be negative: " + cap);
            }
            if (cap != null && (capSource == null || capSource.isBlank())) {
                throw new IllegalArgumentException("a capped counter names its source: " + name);
            }
            if (uncappedReason != null && uncappedReason.isBlank()) {
                throw new IllegalArgumentException("an uncapped counter names its reason: " + name);
            }
        }
    }

    /**
     * @param name a counter name
     * @return the counter of that name; empty when this plan has none
     */
    public Optional<Counter> counter(String name) {
        Objects.requireNonNull(name, "name");
        return counters.stream().filter(counter -> counter.name().equals(name)).findFirst();
    }

    /**
     * Reads every counter of the plan.
     *
     * @param instance    the plan instance in force
     * @param status      the workflow status
     * @param queueTasks  the queue task records of the plan
     * @param replanBudget the re-planning budget declaration in force; {@code null} when not supplied
     * @return the counters
     */
    public static PlanCounters of(PlanInstance instance, WorkflowStatus status, List<QueueTaskRecord> queueTasks,
            @Nullable Integer replanBudget) {
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(queueTasks, "queueTasks");
        var counters = new ArrayList<Counter>();
        for (var entry : status.retryCounters().entries().entrySet()) {
            var rule = entry.getKey();
            counters.add(retryCounter(rule, entry.getValue().attempts()));
        }
        for (var entry : new TreeMap<>(status.policyCounters()).entrySet()) {
            var policyClass = entry.getKey();
            var counter = entry.getValue();
            var retryCap = policyCap(instance, status, policyClass, "retry_budget");
            counters.add(cappedOrUncapped("policy." + policyClass + ".retry_used", counter.retryUsed(), retryCap,
                    "plan instance policy_calls retry_budget",
                    "no single remediation.%s call in force binds retry_budget in the plan instance"
                            .formatted(policyClass)));
            var fixCap = policyCap(instance, status, policyClass, "fix_budget");
            counters.add(cappedOrUncapped("policy." + policyClass + ".fix_used", counter.fixUsed(), fixCap,
                    "plan instance policy_calls fix_budget",
                    "no single remediation.%s call in force binds fix_budget in the plan instance"
                            .formatted(policyClass)));
        }
        counters.add(cappedOrUncapped("watch_restarts", status.watchRestarts(),
                Optional.of(CompositeWaitEvaluator.WATCH_RESTART_BUDGET), "compiled watch-restart budget",
                "no watch-restart cap is declared"));
        var activeTasks = status.activeTasks().values().stream()
                .sorted(Comparator.comparing(WorkflowStatus.TaskEntry::queueTaskId))
                .toList();
        for (var active : activeTasks) {
            var spent = queueTasks.stream()
                    .filter(task -> task.queueTaskId().equals(active.queueTaskId()))
                    .findFirst()
                    .map(QueueTaskRecord::spentReOffers)
                    .orElse(0L);
            counters.add(new Counter("re_offers." + active.queueTaskId(), spent, null, null,
                    "the re-offer budget is a runtime call argument and is not stored in the plan's status"));
        }
        counters.add(cappedOrUncapped("outline_loop_backs", status.outlineLoopBacks(),
                Optional.of(LoopBackBudget.OUTLINE_LOOP_BACK_BUDGET), "compiled outline loop-back budget",
                "no outline loop-back cap is declared"));
        var chargedReplans = chargedReplans(status.retained().get("replans"));
        if (replanBudget != null) {
            counters.add(new Counter("replan_budget", chargedReplans, replanBudget.longValue(),
                    "replan unit replan_budget declaration", null));
        } else {
            counters.add(new Counter("replan_budget", chargedReplans, null, null,
                    "the re-planning unit's replan_budget declaration is not supplied"));
        }
        return new PlanCounters(counters);
    }

    private static final String RETRY_PREFIX = "retry.";

    private static Counter retryCounter(RetryCounters.RetryRule rule, long value) {
        return switch (rule) {
            case RETRY_ONCE -> new Counter(RETRY_PREFIX + rule.wireName(), value, 1L,
                    "compiled retry-once budget", null);
            case CONDITION_BUDGET -> new Counter(RETRY_PREFIX + rule.wireName(), value, 3L,
                    "compiled condition budget", null);
            default -> new Counter(RETRY_PREFIX + rule.wireName(), value, (long) SanityRun.SERVER_RULE_RETRY_BUDGET,
                    "compiled server-rule retry budget", null);
        };
    }

    private static Counter cappedOrUncapped(String name, long value, Optional<? extends Number> cap,
            String capSource, String uncappedReason) {
        return cap.<Counter>map(bound -> new Counter(name, value, bound.longValue(), capSource, null))
                .orElseGet(() -> new Counter(name, value, null, null, uncappedReason));
    }

    private static Optional<Integer> policyCap(PlanInstance instance, WorkflowStatus status, String policyClass,
            String argument) {
        var unit = "remediation." + policyClass;
        var bound = new ArrayList<PolicyCall>();
        var values = new ArrayList<Integer>();
        for (var call : instance.header().policyCalls()) {
            if (!call.unit().equals(unit)) {
                continue;
            }
            var boundArgument = call.args().get(argument);
            if (boundArgument != null && boundArgument.value() instanceof CallValue.IntValue(var value)) {
                bound.add(call);
                values.add(value);
            }
        }
        if (values.isEmpty()) {
            return Optional.empty();
        }
        var distinct = values.stream().distinct().toList();
        if (distinct.size() == 1) {
            return Optional.of(distinct.getFirst());
        }
        for (var index = 0; index < bound.size(); index++) {
            if (isActivePolicyCall(bound.get(index), status, unit)) {
                return Optional.of(values.get(index));
            }
        }
        return Optional.empty();
    }

    private static boolean isActivePolicyCall(PolicyCall call, WorkflowStatus status, String unit) {
        return status.callStack().stream().anyMatch(frame -> frame.subworkflowId().equals(unit)
                && frame.callerStateId().equals(call.callSite())
                && (call.inUnit() == null ? "plan".equals(frame.callerWorkflowId())
                : call.inUnit().equals(frame.callerWorkflowId())));
    }

    private static long chargedReplans(@Nullable String raw) {
        if (raw == null || raw.isBlank()) {
            return 0L;
        }
        try (JsonParser parser = StrictJson.factory().createParser(raw)) {
            if (parser.nextToken() != JsonToken.START_ARRAY) {
                return 0L;
            }
            long count = 0L;
            while (nextArrayValue(parser)) {
                if (parser.currentToken() == JsonToken.START_OBJECT && replanCharged(parser)) {
                    count++;
                } else if (parser.currentToken() == JsonToken.START_OBJECT
                        || parser.currentToken() == JsonToken.START_ARRAY) {
                    parser.skipChildren();
                }
            }
            return count;
        } catch (IOException _) {
            return 0L;
        }
    }

    private static boolean nextArrayValue(JsonParser parser) throws IOException {
        return parser.nextToken() != JsonToken.END_ARRAY && parser.currentToken() != null;
    }

    private static boolean replanCharged(JsonParser parser) throws IOException {
        var charged = false;
        while (parser.nextToken() != JsonToken.END_OBJECT && parser.currentToken() != null) {
            var field = parser.currentName();
            var token = parser.nextToken();
            if (token == JsonToken.START_OBJECT || token == JsonToken.START_ARRAY) {
                parser.skipChildren();
            } else if (isChargedField(field, token, parser.getText())) {
                charged = true;
            }
        }
        return charged;
    }

    private static boolean isChargedField(String field, JsonToken token, String text) {
        if ("decided_by".equals(field)) {
            return token == JsonToken.VALUE_STRING && "task".equals(text);
        }
        return "queue_task_id".equals(field) && token != JsonToken.VALUE_NULL && !text.isBlank();
    }
}
