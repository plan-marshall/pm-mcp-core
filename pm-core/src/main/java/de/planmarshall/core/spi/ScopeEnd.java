/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.LockKey;

/**
 * The engine port through which the runtime ends a plan or an epic (PM-WF-23; State Catalogue § Cancelling and
 * Abandoning Archive). The runtime calls it; the engine's own implementation is the act — the outcomes it writes, the
 * archive and the report — and no class of {@code pm-core} or {@code pm-runtime} implements it. A request carries the
 * operator's act, or the integrity resolution's, as data, and answers {@link Result#ended() ended} or a
 * {@link Refused refusal} with its {@link Cause}.
 * <p>
 * The request types validate their own closed lists: an identifier outside the plan or epic grammar, and the pending
 * entry's form, are refused at construction, as is a blank reason where the end is the operator's (the outcomes
 * {@link Outcome#CANCELLED}, {@link Outcome#ABANDONED} and {@link Outcome#RELEASED}, and {@link TerminalReason#CANCELLED}
 * for an epic). The integrity abort carries no such demand: its reason may be blank when the breach is recorded
 * elsewhere.
 *
 * @since 0.1
 */
public interface ScopeEnd {

    /**
     * Ends a plan.
     *
     * @param request the plan, the outcome, the reason and the operator's channel
     * @return {@link Result#ended()}, or the refusal and its cause
     */
    Result endPlan(PlanEnd request);

    /**
     * Ends a plan whose hold the operator cancels: the outcome is classified from the plan's status under the end
     * transaction's lock ({@code aborted} under an integrity hold, {@code abandoned} for a paused plan, {@code
     * cancelled} otherwise), and the hold precondition is checked under that same lock, so a hold that ended after the
     * act's preflight is refused rather than ended on stale authority.
     *
     * @param request the plan, the hold as presented, the reason and the operator's channel
     * @return {@link Result#ended()}, or the refusal and its cause
     */
    Result cancelPlan(PlanCancel request);

    /**
     * Ends an epic.
     *
     * @param request the epic, its terminal reason and the reason
     * @return {@link Result#ended()}, or the refusal and its cause
     */
    Result endEpic(EpicEnd request);

    /**
     * What the port answers.
     *
     * @since 0.1
     */
    sealed interface Result permits Ended, Refused {

        /**
         * @return the {@code ended} answer
         */
        static Result ended() {
            return new Ended();
        }

        /**
         * @param cause why the scope is not ended
         * @return the refusal with its cause
         */
        static Result refused(Cause cause) {
            return new Refused(cause);
        }
    }

    /**
     * The scope was ended.
     *
     * @since 0.1
     */
    record Ended() implements Result {
    }

    /**
     * The scope was not ended.
     *
     * @param cause why it was not ended
     * @since 0.1
     */
    record Refused(Cause cause) implements Result {

        /** @throws NullPointerException if the cause is {@code null} */
        public Refused {
            Objects.requireNonNull(cause, "cause");
        }
    }

    /**
     * Why an end was refused.
     *
     * @since 0.1
     */
    enum Cause {
        /** No plan or epic has the id. */
        UNKNOWN_SCOPE("unknown_scope"),
        /** The scope ended already; its end is immutable. */
        ALREADY_ENDED("already_ended"),
        /** The scope's state does not offer this end. */
        NOT_OFFERED("not_offered"),
        /** The hold that authorized the cancel no longer stands as presented. */
        HOLD_CHANGED("hold_changed");

        private final String wireName;

        Cause(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the cause in a representation */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * How a plan ends (State Catalogue § Plan Outcomes): the closed list of the outcomes the end act carries.
     *
     * @since 0.1
     */
    enum Outcome {
        /** The operator cancelled the plan. */
        CANCELLED("cancelled", true),
        /** The operator abandoned the plan. */
        ABANDONED("abandoned", true),
        /** The release of the project ended the plan. */
        RELEASED("released", true),
        /** The integrity resolution aborted the plan. */
        ABORTED("aborted", false);

        private final String wireName;
        private final boolean operatorAct;

        Outcome(String wireName, boolean operatorAct) {
            this.wireName = wireName;
            this.operatorAct = operatorAct;
        }

        /** @return the name of the outcome in the plan's record */
        public String wireName() {
            return wireName;
        }

        /** @return whether the end is the operator's act and so needs a stated reason */
        public boolean operatorAct() {
            return operatorAct;
        }
    }

    /**
     * Why an epic ends (Store Schemas § Epic Header, {@code terminal_reason}).
     *
     * @since 0.1
     */
    enum TerminalReason {
        /** The operator cancelled the epic. */
        CANCELLED("cancelled", true),
        /** The integrity resolution aborted the epic. */
        ABORTED("aborted", false);

        private final String wireName;
        private final boolean operatorAct;

        TerminalReason(String wireName, boolean operatorAct) {
            this.wireName = wireName;
            this.operatorAct = operatorAct;
        }

        /** @return the name of the reason in the epic's header */
        public String wireName() {
            return wireName;
        }

        /** @return whether the end is the operator's act and so needs a stated reason */
        public boolean operatorAct() {
            return operatorAct;
        }
    }

    /**
     * The client through which the operator acted.
     *
     * @since 0.1
     */
    enum Channel {
        /** The terminal client. */
        CLI("cli"),
        /** A paired device of the web app. */
        WEB("web");

        private final String wireName;

        Channel(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the channel in a record */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The end of one plan.
     *
     * @param planId   the plan
     * @param outcome  the outcome of the closed plan outcome list
     * @param reason   why the plan ends; not blank when the outcome is the operator's
     * @param channel  the client of the act
     * @param deviceId the paired device of the web app; {@code null} where there is none
     * @since 0.1
     */
    @Builder
    record PlanEnd(String planId, Outcome outcome, String reason, Channel channel, @Nullable String deviceId) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the plan id is outside its grammar or is the entry form, or the reason is
         *                                  blank while the outcome is the operator's
         */
        public PlanEnd {
            requireScopeId(planId, "planId");
            Objects.requireNonNull(outcome, "outcome");
            requireReasonPresent(reason);
            Objects.requireNonNull(channel, "channel");
            if (outcome.operatorAct() && reason.isBlank()) {
                throw new IllegalArgumentException("The end '%s' is the operator's and needs a reason"
                        .formatted(outcome.wireName()));
            }
        }
    }

    /**
     * The hold-conditioned cancel of one plan: the hold as it was presented to the operator, so the end owner can
     * check under its lock that the hold still stands and classify the outcome from the status as it then is.
     *
     * @param planId          the plan
     * @param holdId          the id of the presented hold
     * @param holdKind        the kind of the presented hold, by its wire name
     * @param since           the instant the presented hold began
     * @param state           the scope position the presented hold showed
     * @param callPath        the call path the presented hold showed
     * @param instanceVersion the plan instance version the presented hold showed; {@code null} where none was composed
     * @param reason          why the plan ends; required, never blank
     * @param channel         the client of the act
     * @param deviceId        the paired device of the web app; {@code null} where there is none
     * @since 0.1
     */
    @Builder
    record PlanCancel(String planId, String holdId, String holdKind, Instant since, String state,
    List<String> callPath, @Nullable Integer instanceVersion, String reason, Channel channel,
    @Nullable String deviceId) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the plan id is outside its grammar or is the entry form, or the reason is
         *                                  blank
         */
        public PlanCancel {
            requireScopeId(planId, "planId");
            Objects.requireNonNull(holdId, "holdId");
            Objects.requireNonNull(holdKind, "holdKind");
            Objects.requireNonNull(since, "since");
            Objects.requireNonNull(state, "state");
            callPath = List.copyOf(Objects.requireNonNull(callPath, "callPath"));
            requireReasonPresent(reason);
            if (reason.isBlank()) {
                throw new IllegalArgumentException("The end is the operator's and needs a reason");
            }
            Objects.requireNonNull(channel, "channel");
        }
    }

    /**
     * The end of one epic.
     *
     * @param epicId         the epic
     * @param terminalReason why the epic ends
     * @param reason         why the end was taken; not blank when the end is the operator's
     * @since 0.1
     */
    record EpicEnd(String epicId, TerminalReason terminalReason, String reason) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the epic id is outside its grammar or is the entry form, or the reason is
         *                                  blank while the end is the operator's
         */
        public EpicEnd {
            requireScopeId(epicId, "epicId");
            Objects.requireNonNull(terminalReason, "terminalReason");
            requireReasonPresent(reason);
            if (terminalReason.operatorAct() && reason.isBlank()) {
                throw new IllegalArgumentException("The end '%s' is the operator's and needs a reason"
                        .formatted(terminalReason.wireName()));
            }
        }
    }

    /** Requires the operator end's reason to be present; its blank check is the caller's. */
    private static void requireReasonPresent(String reason) {
        Objects.requireNonNull(reason, "reason");
    }

    /**
     * An identifier the stores will accept: the one identifier grammar of this package, and never the pending entry's
     * form, which is reserved for an entry.
     */
    private static void requireScopeId(String value, String name) {
        Objects.requireNonNull(value, name);
        if (!LockKey.isIdentifier(value)) {
            throw new IllegalArgumentException("Not an identifier for %s: %s".formatted(name, value));
        }
        if (EntryId.parse(value).isPresent()) {
            throw new IllegalArgumentException("The entry form is reserved for a pending entry, so it is no %s: %s"
                    .formatted(name, value));
        }
    }
}
