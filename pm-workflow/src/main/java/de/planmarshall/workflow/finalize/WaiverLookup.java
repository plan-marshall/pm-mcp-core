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

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.FindingSourceKey;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.store.WaiverConsumptionRecord;
import de.planmarshall.core.store.WaiverRecord;
import de.planmarshall.workflow.finalize.BarrierPredicates.ReviewState;

/**
 * The {@code waiver.lookup} evaluation of the waivable merge gates (Phase Workflows § Waivable Merge Gates, § Waiver
 * Lookup &amp; Consumption): over the closed gate list
 * ({@code review_evidence}, {@code review_evidence:<bot_kind>}, {@code findings:<class>},
 * {@code findings:<provider>}, {@code ci_check:<check_name>}, {@code analysis_gate:<provider>}) a current {@code met}
 * waiver of the plan admits the named items and nothing else.
 * <p>
 * A gate not on the list has no lookup: a provider refusal of the merge is not waivable. A waiver is read only from
 * the typed {@link WaiverRecord} lines of the operator's waiver log; nothing a task submits and no free text
 * authorises. Every evaluation that relies on a waiver returns the {@link WaiverConsumptionRecord} naming the state,
 * the {@code HEAD} and the covered items, for the writer of {@code waiver-consumptions.jsonl} to append. A merge
 * under a review waiver carries {@code review_state: unreviewed_by_waiver} with the waiver id and the commit no review
 * covered.
 *
 * @since 0.1
 */
public final class WaiverLookup {

    private static final String REVIEW_EVIDENCE = "review_evidence";
    private static final String FINDINGS = "findings:";
    private static final String CI_CHECK = "ci_check:";
    private static final String ANALYSIS_GATE = "analysis_gate:";
    private static final String SECURITY_AUDIT_SOURCE = FindingSourceKind.SECURITY_AUDIT.wireName();
    private static final Pattern BOT_KIND = Pattern.compile("^[a-z0-9][a-z0-9-]{0,31}$");
    private static final Pattern CHECK_NAME = Pattern.compile("^[\\x20-\\x7E]{1,128}$");
    private static final Pattern HEAD_SHA = Pattern.compile("^[0-9a-f]{40}$");
    private static final int MAX_GATE_LENGTH = 160;

    private final List<WaiverRecord> currentWaivers;
    private final String stateId;
    private final Instant at;

    /**
     * @param waiverLines the waiver log lines of the plan, earliest first
     * @param stateId     the state whose evaluation relies on a waiver
     * @param at          the instant of the evaluation
     */
    public WaiverLookup(List<WaiverRecord> waiverLines, String stateId, Instant at) {
        Objects.requireNonNull(waiverLines, "waiverLines");
        this.stateId = Objects.requireNonNull(stateId, "stateId");
        this.at = Objects.requireNonNull(at, "at");
        if (stateId.isBlank()) {
            throw new IllegalArgumentException("a waiver lookup names its state");
        }
        var byId = new LinkedHashMap<String, WaiverRecord>();
        for (var waiver : waiverLines) {
            Objects.requireNonNull(waiver, "waiver");
            byId.put(waiver.waiverId(), waiver);
        }
        this.currentWaivers = List.copyOf(byId.values());
    }

    /**
     * The outcome of one waiver lookup.
     *
     * @param knownGate       whether the gate is on the closed waivable list
     * @param admitted        whether a current {@code met} waiver admitted every named item
     * @param admittedItems   the named items the waiver admits
     * @param uncoveredItems  the named items no waiver admits; empty when admitted
     * @param waiverId        the waiver that admitted; {@code null} when none admitted
     * @param consumption     the consumption record to append; {@code null} when no waiver was relied on
     * @param reviewState     the {@code unreviewed_by_waiver} state of a review waiver; {@code null} otherwise
     * @param reason          the reason of the outcome
     */
    @Builder
    public record Result(boolean knownGate, boolean admitted, List<String> admittedItems, List<String> uncoveredItems,
    @Nullable String waiverId, @Nullable WaiverConsumptionRecord consumption, @Nullable ReviewState reviewState,
    String reason) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Result {
            admittedItems = List.copyOf(Objects.requireNonNull(admittedItems, "admittedItems"));
            uncoveredItems = List.copyOf(Objects.requireNonNull(uncoveredItems, "uncoveredItems"));
            Objects.requireNonNull(reason, "reason");
        }
    }

    /** The closed forms of a waivable merge gate. */
    private enum Form {
        REVIEW_EVIDENCE,
        REVIEW_EVIDENCE_BOT,
        FINDINGS_CLASS,
        FINDINGS_PROVIDER,
        CI_CHECK,
        ANALYSIS_GATE
    }

    private record Gate(Form form, @Nullable String argument) {
    }

    /**
     * Tells whether a gate identifier is on the closed waivable merge-gate list.
     *
     * @param gate the gate identifier
     * @return whether the gate has a waiver lookup
     */
    public static boolean isWaivableGate(String gate) {
        Objects.requireNonNull(gate, "gate");
        return parseGate(gate).isPresent();
    }

    /**
     * Looks up a waiver for a gate and its named items at a head.
     *
     * @param gate  the gate that failed
     * @param items the named items to admit (finding ids, check names, bot kinds or providers)
     * @param head  the current {@code HEAD}, 40 lower-case hexadecimal digits
     * @return the lookup outcome and, when admitted, the consumption record to append
     */
    public Result lookup(String gate, List<String> items, String head) {
        Objects.requireNonNull(gate, "gate");
        Objects.requireNonNull(items, "items");
        Objects.requireNonNull(head, "head");
        if (!HEAD_SHA.matcher(head).matches()) {
            throw new IllegalArgumentException("the HEAD of a waiver lookup must be a 40-digit commit SHA");
        }
        var requested = parseGate(gate);
        if (requested.isEmpty()) {
            return new Result(false, false, List.of(), List.copyOf(items), null, null, null, "gate_not_waivable");
        }
        for (var waiver : currentWaivers) {
            var waiverGate = applicableGate(waiver, requested.get(), gate);
            if (waiverGate.isPresent()) {
                return evaluateWaiver(gate, requested.get(), waiverGate.get(), waiver, items, head);
            }
        }
        return new Result(true, false, List.of(), List.copyOf(items), null, null, null, "no_met_waiver");
    }

    private static Optional<Gate> applicableGate(WaiverRecord waiver, Gate requested, String gate) {
        if (waiver.event() != WaiverRecord.Event.WAIVED || waiver.mode() != WaiverRecord.Mode.MET
                || waiver.gate() == null) {
            return Optional.empty();
        }
        var waiverGate = parseGate(waiver.gate());
        return waiverGate.filter(candidate -> covers(candidate, requested, waiver.gate(), gate));
    }

    private Result evaluateWaiver(String gate, Gate requested, Gate waiverGate, WaiverRecord waiver,
            List<String> items, String head) {
        var admitted = new ArrayList<String>();
        var uncovered = new ArrayList<String>();
        for (var item : items) {
            Objects.requireNonNull(item, "item");
            if (admitsItem(waiverGate, item)) {
                admitted.add(item);
            } else {
                uncovered.add(item);
            }
        }
        if (!uncovered.isEmpty()) {
            return new Result(true, false, admitted, uncovered, null, null, null, "items_not_covered");
        }
        var consumption = WaiverConsumptionRecord.builder().waiverId(waiver.waiverId()).gate(gate).at(at)
                .stateId(stateId).headSha(head).covered(admitted).build();
        ReviewState reviewState = null;
        if (requested.form() == Form.REVIEW_EVIDENCE
                || requested.form() == Form.REVIEW_EVIDENCE_BOT) {
            reviewState = ReviewState.unreviewedByWaiver(waiver.waiverId(), head);
        }
        return new Result(true, true, admitted, List.of(), waiver.waiverId(), consumption, reviewState,
                "waiver_consumed");
    }

    private static boolean covers(Gate waiver, Gate requested, String waiverGate, String requestedGate) {
        if (waiverGate.equals(requestedGate)) {
            return true;
        }
        return waiver.form() == Form.REVIEW_EVIDENCE
                && (requested.form() == Form.REVIEW_EVIDENCE || requested.form() == Form.REVIEW_EVIDENCE_BOT);
    }

    private static boolean admitsItem(Gate waiver, String item) {
        return switch (waiver.form()) {
            case REVIEW_EVIDENCE -> true;
            case REVIEW_EVIDENCE_BOT, CI_CHECK, ANALYSIS_GATE -> item.equals(waiver.argument());
            case FINDINGS_CLASS, FINDINGS_PROVIDER -> true;
        };
    }

    private static Optional<Gate> parseGate(String gate) {
        if (gate.isBlank() || gate.length() > MAX_GATE_LENGTH) {
            return Optional.empty();
        }
        if (REVIEW_EVIDENCE.equals(gate)) {
            return Optional.of(new Gate(Form.REVIEW_EVIDENCE, null));
        }
        if (gate.startsWith(REVIEW_EVIDENCE + ":")) {
            return parseReviewEvidenceBot(gate);
        }
        if (gate.startsWith(FINDINGS)) {
            return parseFindings(gate);
        }
        if (gate.startsWith(CI_CHECK)) {
            return parseDelimitedGate(gate, CI_CHECK, CHECK_NAME, Form.CI_CHECK);
        }
        if (gate.startsWith(ANALYSIS_GATE)) {
            return parseAnalysisGate(gate);
        }
        return Optional.empty();
    }

    private static Optional<Gate> parseReviewEvidenceBot(String gate) {
        var argument = gate.substring(REVIEW_EVIDENCE.length() + 1);
        return BOT_KIND.matcher(argument).matches()
                ? Optional.of(new Gate(Form.REVIEW_EVIDENCE_BOT, argument))
                : Optional.empty();
    }

    private static Optional<Gate> parseFindings(String gate) {
        var argument = gate.substring(FINDINGS.length());
        if (SECURITY_AUDIT_SOURCE.equals(argument)) {
            return Optional.empty();
        }
        if (FindingSourceKind.fromWireName(argument).isPresent()) {
            return Optional.of(new Gate(Form.FINDINGS_CLASS, argument));
        }
        return FindingSourceKey.isProviderId(argument)
                ? Optional.of(new Gate(Form.FINDINGS_PROVIDER, argument))
                : Optional.empty();
    }

    private static Optional<Gate> parseDelimitedGate(String gate, String prefix, Pattern pattern, Form form) {
        var argument = gate.substring(prefix.length());
        return pattern.matcher(argument).matches()
                ? Optional.of(new Gate(form, argument))
                : Optional.empty();
    }

    private static Optional<Gate> parseAnalysisGate(String gate) {
        var argument = gate.substring(ANALYSIS_GATE.length());
        return FindingSourceKey.isProviderId(argument)
                ? Optional.of(new Gate(Form.ANALYSIS_GATE, argument))
                : Optional.empty();
    }
}
