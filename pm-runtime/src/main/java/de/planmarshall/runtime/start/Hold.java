/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.LandingFailureCause;
import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.core.store.IntegrityKind;
import de.planmarshall.core.store.WorkflowStatus;

/**
 * The one hold record (State Catalogue § Holds and Their Acts; PM-WF-23): what holds a plan, an epic or a landing
 * without a decision, derived on read from the scope's records and shown by both clients with the acts that resolve
 * it. A paused plan is no hold. Its {@code cause} is of a closed list per kind, an {@code integrity_hold} lists
 * every cause it carries, and no hold carries an operator command as relay text.
 * <p>
 * The acts a hold offers are derived from its kind and causes by the act surface ({@link HoldActs}); the record
 * itself routes nothing and changes no state of its scope.
 *
 * @param holdId           the id of this hold, unique for the episode it names
 * @param kind             the kind of the hold
 * @param cause            why the scope is held; a cause of its kind's closed list, and for an integrity hold the
 *                         cause of its first carried cause
 * @param integrityCauses  every cause an integrity hold carries; empty for every other kind
 * @param since            the instant the hold began
 * @param tried            what was tried already, in order, as the self-remedy attempts with their outcomes
 * @param awaited          what the scope awaits; {@code null} where it awaits nothing
 * @param scopeType        the type of the held scope: plan or epic
 * @param scopeId          the id of the plan or epic
 * @param state            the state the scope rests in
 * @param callPath         the call-site state ids of the scope's call stack, from the root frame outward
 * @param instanceVersion  the plan instance version in force; {@code null} for an epic and where none was composed
 * @param correlationIds   the ids of the objects the scope awaits; {@code null} where its status names none
 * @param facts            the facts of the cause, by name
 * @since 0.1
 */
@Builder
public record Hold(String holdId, HoldKind kind, Cause cause, List<WorkflowStatus.Integrity> integrityCauses,
Instant since, List<String> tried, @Nullable Awaited awaited, AuditRecord.Scope scopeType, String scopeId,
String state, List<String> callPath, @Nullable Integer instanceVersion, @Nullable CorrelationIds correlationIds,
Map<String, String> facts) {

    /**
     * Why a scope is held, a closed list per kind (the wire name is the cause in a record). The causes of
     * {@code landing_failed} are the closed set {@link LandingFailureCause} of {@code pm-core}, which the wait of an
     * epic landing and of a short landing produce: every cause of that set has its constant here, under the set's
     * own wire name, and no constant of the kind stands beside the set.
     *
     * @since 0.1
     */
    public enum Cause {
        /** {@code stalled}: no transition and no task progress within the threshold. */
        NO_PROGRESS(HoldKind.STALLED, "no_progress"),
        /** {@code overdue}: the awaited object showed no change within its bound. */
        NO_CHANGE(HoldKind.OVERDUE, "no_change"),
        /** {@code overdue}: the awaited wait runs longer than its bound. */
        LONG_RUNNING(HoldKind.OVERDUE, "long_running"),
        /** {@code condition}: an operator-side precondition of the current step fails. */
        PRECONDITION_UNMET(HoldKind.CONDITION, "precondition_unmet"),
        /** {@code condition}: a footprint violation only the operator can remove. */
        FOOTPRINT_VIOLATION(HoldKind.CONDITION, "footprint_violation"),
        /** {@code integrity_hold}: a store differs from its recorded digest. */
        STORE_TAMPERED(HoldKind.INTEGRITY_HOLD, IntegrityKind.STORE_TAMPERED.wireName()),
        /** {@code integrity_hold}: an enrolment file of the project does not verify. */
        ENROLMENT_TAMPERED(HoldKind.INTEGRITY_HOLD, IntegrityKind.ENROLMENT_TAMPERED.wireName()),
        /** {@code integrity_hold}: the project's git metadata differs from its baseline. */
        GIT_METADATA_CHANGED(HoldKind.INTEGRITY_HOLD, IntegrityKind.GIT_METADATA_CHANGED.wireName()),
        /** {@code held}: the task that served the item closed {@code lost}. */
        LOST(HoldKind.HELD, "lost"),
        /** {@code held}: the task that served the item ended {@code infeasible}. */
        INFEASIBLE(HoldKind.HELD, "infeasible"),
        /** {@code held}: a row the server could not start names an unknown row. */
        ROW_UNKNOWN(HoldKind.HELD, "row_unknown"),
        /** {@code held}: a row the server could not start is not launchable. */
        ROW_NOT_LAUNCHABLE(HoldKind.HELD, "row_not_launchable"),
        /** {@code held}: a row the server could not start has an unreadable spec. */
        SPEC_UNREADABLE(HoldKind.HELD, "spec_unreadable"),
        /** {@code landing_failed}: the landing was ejected from the merge queue. */
        EJECTED(HoldKind.LANDING_FAILED, LandingFailureCause.EJECTED.wireName()),
        /** {@code landing_failed}: the landing's pull request was closed. */
        CLOSED(HoldKind.LANDING_FAILED, LandingFailureCause.CLOSED.wireName()),
        /** {@code landing_failed}: the landing's wait timed out. */
        TIMED_OUT(HoldKind.LANDING_FAILED, LandingFailureCause.TIMED_OUT.wireName()),
        /** {@code landing_failed}: the landing was cancelled. */
        CANCELLED(HoldKind.LANDING_FAILED, LandingFailureCause.CANCELLED.wireName()),
        /** {@code landing_failed}: the merge of the landing was refused. */
        REFUSED_MERGE(HoldKind.LANDING_FAILED, LandingFailureCause.REFUSED_MERGE.wireName()),
        /** {@code landing_failed}: the push of the landing was refused. */
        REFUSED_PUSH(HoldKind.LANDING_FAILED, LandingFailureCause.REFUSED_PUSH.wireName());

        private final HoldKind kind;
        private final String wireName;

        Cause(HoldKind kind, String wireName) {
            this.kind = kind;
            this.wireName = wireName;
        }

        /** @return the kind this cause belongs to */
        public HoldKind kind() {
            return kind;
        }

        /** @return the name of the cause in a record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param integrityKind the kind of one carried integrity cause
         * @return the cause of the integrity hold that kind names
         */
        static Cause ofIntegrityKind(String integrityKind) {
            var kind = IntegrityKind.of(integrityKind).orElseThrow(() -> new IllegalArgumentException(
                    "'integrity.kind' has the undeclared value '%s'".formatted(integrityKind)));
            return Arrays.stream(values())
                    .filter(cause -> cause.kind == HoldKind.INTEGRITY_HOLD && cause.wireName.equals(kind.wireName()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "'integrity.kind' has no cause of the integrity hold: '%s'".formatted(integrityKind)));
        }
    }

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the hold id or the state is blank, the cause is no cause of its kind, an
     *                                  integrity hold carries no cause or a cause outside its list, or another kind
     *                                  carries an integrity cause
     */
    public Hold {
        Objects.requireNonNull(holdId, "holdId");
        if (holdId.isBlank()) {
            throw new IllegalArgumentException("'hold_id' is not blank");
        }
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(cause, "cause");
        if (cause.kind() != kind) {
            throw new IllegalArgumentException(("The cause '%s' is no cause of the kind '%s': a cause of another "
                    + "kind is refused").formatted(cause.wireName(), kind.wireName()));
        }
        integrityCauses = integrityCauses == null ? List.of() : List.copyOf(integrityCauses);
        if (kind == HoldKind.INTEGRITY_HOLD) {
            if (integrityCauses.isEmpty()) {
                throw new IllegalArgumentException("An integrity hold lists every cause it carries; it carries "
                        + "none here");
            }
            if (cause != Cause.ofIntegrityKind(integrityCauses.getFirst().kind())) {
                throw new IllegalArgumentException("The cause of an integrity hold is the kind of its first "
                        + "carried cause");
            }
        } else if (!integrityCauses.isEmpty()) {
            throw new IllegalArgumentException("Only an integrity hold carries integrity causes");
        }
        Objects.requireNonNull(since, "since");
        tried = tried == null ? List.of() : List.copyOf(tried);
        Objects.requireNonNull(scopeType, "scopeType");
        Objects.requireNonNull(scopeId, "scopeId");
        Objects.requireNonNull(state, "state");
        callPath = callPath == null ? List.of() : List.copyOf(callPath);
        facts = facts == null ? Map.of() : copyFacts(facts);
    }

    /**
     * The acts this hold offers, each with its name (State Catalogue § Holds and Their Acts): the acts of its kind,
     * and the scope's cancel for a plan or an epic. A condition's own acts are the dialogues its reason names, which
     * the clients render; the record offers the cancel beside them.
     *
     * @return the offered act names, in the order the catalogue lists them
     */
    public List<String> offeredActs() {
        var acts = new ArrayList<String>();
        switch (kind) {
            case STALLED -> {
                acts.add(HoldActs.RETRY_NOW);
                acts.add(HoldActs.RECYCLE_WORKER);
            }
            case OVERDUE -> acts.addAll(OverdueActs.offeredActions());
            case CONDITION -> {
                // its acts are the reason's dialogues of the clients, owed outside this record
            }
            case INTEGRITY_HOLD -> {
                for (var carried : integrityCauses) {
                    var act = IntegrityKind.GIT_METADATA_CHANGED.wireName().equals(carried.kind())
                            ? HoldActs.REBASELINE
                            : HoldActs.ACCEPT_EDIT;
                    if (!acts.contains(act)) {
                        acts.add(act);
                    }
                }
            }
            case HELD -> acts.add("retry");
            case LANDING_FAILED -> {
                acts.add("retry");
                var landingKind = facts.get("landing_kind");
                if ("removal".equals(landingKind) || "setup".equals(landingKind)) {
                    acts.add("give_up");
                }
            }
        }
        if (scopeType == AuditRecord.Scope.PLAN || scopeType == AuditRecord.Scope.EPIC) {
            acts.add(HoldActs.CANCEL);
        }
        return List.copyOf(acts);
    }

    private static Map<String, String> copyFacts(Map<String, String> facts) {
        var copy = new LinkedHashMap<String, String>();
        facts.forEach((name, value) -> copy.put(Objects.requireNonNull(name, "facts key"),
                Objects.requireNonNull(value, "facts value")));
        return Collections.unmodifiableMap(copy);
    }
}
