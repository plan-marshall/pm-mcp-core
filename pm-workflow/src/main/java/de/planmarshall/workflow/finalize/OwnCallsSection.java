/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.OwnCall;
import de.planmarshall.core.store.PlanTaskRecord;

/**
 * The server-owned section {@code ## Own Calls} (PM-WF-11, PM-WF-30): every own call the writers of a plan stated,
 * shortcuts first, each shortcut with its site, its limit and the condition that ends it.
 * <p>
 * An own call is named by the identifier of its decision-log record at the decision point {@code execute.own-call}
 * ({@code D-<n>}). The record of the task whose submit was accepted keeps the call whole with that identifier, and
 * the section reads it from there ({@link #of(List)}), because the decision-log record holds neither the kind nor the
 * site, the limit and the ending condition. The renderer is a pure function over those values, which a composer of
 * the pull-request body, the landing record or the completion report calls; {@link #asFacts(List)} is the same
 * content as data. A plan without an own call has no section.
 *
 * @since 0.1
 */
@UtilityClass
public final class OwnCallsSection {

    /** The heading of the section. */
    public static final String HEADING = "## Own Calls";

    private static final Comparator<Listed> ORDER = Comparator
            .comparing((Listed listed) -> listed.recorded().call().kind() == OwnCall.Kind.SHORTCUT ? 0 : 1)
            .thenComparing(listed -> listed.recorded().decisionId().length())
            .thenComparing(listed -> listed.recorded().decisionId());

    /**
     * One own call of the plan with the task whose submit recorded it.
     *
     * @param taskId   the task
     * @param recorded the own call with the identifier of its decision-log record
     * @since 0.1
     */
    public record Listed(String taskId, OwnCall.Recorded recorded) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Listed {
            Objects.requireNonNull(taskId, "taskId");
            Objects.requireNonNull(recorded, "recorded");
        }

        /** @return whether the own call is a shortcut */
        public boolean shortcut() {
            return recorded.call().kind() == OwnCall.Kind.SHORTCUT;
        }
    }

    /**
     * @param tasks the task records of the plan
     * @return every own call those records hold, shortcuts first, then by the identifier of the decision-log record
     * @throws NullPointerException if the list is {@code null}
     */
    public static List<Listed> of(List<PlanTaskRecord> tasks) {
        Objects.requireNonNull(tasks, "tasks");
        var calls = new ArrayList<Listed>();
        for (var task : tasks) {
            task.recordedOwnCalls().ifPresent(recorded -> recorded
                    .forEach(call -> calls.add(new Listed(task.taskId(), call))));
        }
        calls.sort(ORDER);
        return List.copyOf(calls);
    }

    /**
     * @param calls the own calls of the plan
     * @return the same calls in the order of the section: shortcuts first, then by the identifier of the decision-log
     *         record
     * @throws NullPointerException if the list is {@code null}
     */
    public static List<Listed> ordered(List<Listed> calls) {
        Objects.requireNonNull(calls, "calls");
        return calls.stream().sorted(ORDER).toList();
    }

    /**
     * @param calls the own calls of the plan
     * @return the section, shortcuts first; omitted for a plan without an own call; refused when a rendered value
     *         holds a hidden character, naming the field as {@code own_calls[<D-n>].<member>}
     * @throws NullPointerException if the list is {@code null}
     */
    public static BodySection render(List<Listed> calls) {
        Objects.requireNonNull(calls, "calls");
        if (calls.isEmpty()) {
            return new BodySection.Omitted();
        }
        var lines = new ArrayList<String>();
        lines.add(HEADING);
        lines.add("");
        for (var listed : ordered(calls)) {
            var refused = refusal(listed);
            if (refused.isPresent()) {
                return refused.get();
            }
            item(listed, lines);
        }
        return new BodySection.Rendered(HEADING, String.join("\n", lines));
    }

    private static Optional<BodySection.Refused> refusal(Listed listed) {
        var call = listed.recorded().call();
        var field = "own_calls[" + listed.recorded().decisionId() + "].";
        return BodySection.check(field + "task_id", listed.taskId())
                .or(() -> BodySection.check(field + "call", call.call()))
                .or(() -> BodySection.check(field + "site", call.site()))
                .or(() -> BodySection.check(field + "limit", call.limit()))
                .or(() -> BodySection.check(field + "ends_when", call.endsWhen()))
                .or(() -> BodySection.check(field + "reason", call.reason()));
    }

    private static void item(Listed listed, List<String> lines) {
        var call = listed.recorded().call();
        lines.add("- **%s** `%s` (`%s`): %s".formatted(call.kind().wireName(), listed.recorded().decisionId(),
                listed.taskId(), BodySection.oneLine(call.call())));
        if (listed.shortcut()) {
            lines.add("  - site: " + BodySection.code(String.valueOf(call.site())));
            lines.add("  - limit: " + BodySection.oneLine(String.valueOf(call.limit())));
            lines.add("  - ends when: " + BodySection.oneLine(String.valueOf(call.endsWhen())));
        }
        lines.add("  - reason: " + BodySection.oneLine(call.reason()));
        if (!call.touches().isEmpty()) {
            lines.add("  - touches: " + String.join(", ", call.touches()));
        }
    }

    /**
     * @param calls the own calls of the plan
     * @return the same content as data, shortcuts first: per own call {@code id}, {@code task_id}, {@code kind},
     *         {@code call}, {@code options}, {@code reason}, {@code touches} and, for a shortcut, {@code site},
     *         {@code limit} and {@code ends_when}
     * @throws NullPointerException if the list is {@code null}
     */
    public static List<Map<String, Object>> asFacts(List<Listed> calls) {
        return ordered(calls).stream().map(OwnCallsSection::fact).toList();
    }

    private static Map<String, Object> fact(Listed listed) {
        var call = listed.recorded().call();
        var fact = new LinkedHashMap<String, Object>();
        fact.put("id", listed.recorded().decisionId());
        fact.put("task_id", listed.taskId());
        fact.put("kind", call.kind().wireName());
        fact.put("call", call.call());
        fact.put("options", call.options());
        fact.put("reason", call.reason());
        fact.put("touches", call.touches());
        var site = call.site();
        var limit = call.limit();
        var endsWhen = call.endsWhen();
        if (site != null && limit != null && endsWhen != null) {
            fact.put("site", site);
            fact.put("limit", limit);
            fact.put("ends_when", endsWhen);
        }
        return fact;
    }
}
