/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One current record of the plan's {@code review-participation.jsonl} (Store Schemas § Review Participation Record,
 * Phase Workflows § Predicate 2 — Required-Bot Participation on Current {@code HEAD}): what one review bot did at
 * one round of one pull request, as the schema {@code ReviewParticipationRecord} records it.
 * <p>
 * The store keys the record by {@code (pr_number, round, bot_kind)} and versions it like the findings ledger; a reader
 * folds the lines of a key to the last readable one. The compact constructor enforces the schema's member rules: the
 * writer takes {@code covered_commit_sha} from provider evidence only, and {@code sha_source} is absent exactly when
 * no evidence names a commit.
 *
 * @param formatVersion     the version of the record format; always 1
 * @param prNumber          the pull request number, at least 1
 * @param round             the review round, at least 1
 * @param botKind           the review-bot registry key
 * @param state             the per-bot state of the round
 * @param rosterClass       the roster class of the bot in the plan's roster
 * @param rosterProvenance  whether the team answered the required-bot roster question
 * @param headAtObservation the {@code HEAD} the observation was taken at, 40 lower-case hex digits
 * @param coveredCommitSha  the commit the review covered, from provider evidence; {@code null} when none names one
 * @param shaSource         whether the covered commit came from structured evidence or the body; {@code null} with
 *                          {@code coveredCommitSha}
 * @param reviewerLogin     the login the provider reported for the reviewer; {@code null} when none is known
 * @param evidence          the provider evidence of the round; {@code null} when none was observed
 * @param refusal           the refusal notice of the round; {@code null} when the bot did not refuse
 * @param observedAt        when the observation was made
 * @since 0.1
 */
@Builder(toBuilder = true)
public record ReviewParticipationRecord(
int formatVersion,
int prNumber,
int round,
String botKind,
State state,
RosterClass rosterClass,
RosterProvenance rosterProvenance,
String headAtObservation,
@Nullable String coveredCommitSha,
@Nullable ShaSource shaSource,
@Nullable String reviewerLogin,
@Nullable Evidence evidence,
@Nullable Refusal refusal,
Instant observedAt) {

    /** The only version of the record format. */
    public static final int FORMAT_VERSION = 1;

    private static final Pattern BOT_KIND = Pattern.compile("^[a-z0-9][a-z0-9-]{0,31}$");
    private static final Pattern COMMIT_SHA = Pattern.compile("^[0-9a-f]{40}$");

    /** The closed per-bot state enumeration of the schema (Hypermedia Format § Closed Status Enumerations). */
    public enum State {
        /** The bot participated and left actionable content. */
        PARTICIPATED("participated"),
        /** The bot participated but left no actionable content. */
        PARTICIPATED_BUT_EMPTY("participated_but_empty"),
        /** The bot's latest participation predates the push it was measured against. */
        PARTICIPATED_STALE("participated_stale"),
        /** The bot refused the review. */
        REFUSED("refused"),
        /** The bot declined the review. */
        DECLINED("declined"),
        /** The bot was absent. */
        ABSENT("absent"),
        /** The bot was not triggered. */
        NOT_TRIGGERED("not_triggered"),
        /** The bot is not wired. */
        NOT_WIRED("not_wired"),
        /** A re-review failed silently. */
        REREVIEW_SILENT_FAILURE("rereview_silent_failure"),
        /** A review run is stuck. */
        RUN_STUCK("run_stuck"),
        /** A review run is in progress. */
        IN_PROGRESS("in_progress"),
        /** The review evidence is unproven. */
        UNPROVEN("unproven"),
        /** The review evidence is unreadable. */
        UNREADABLE("unreadable"),
        /** The bot is silent. */
        SILENT("silent"),
        /** The bot's participation is unsatisfiable. */
        UNSATISFIABLE("unsatisfiable"),
        /** The bot kind is unregistered. */
        UNREGISTERED_KIND("unregistered_kind");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in the record
         * @return the value of that name; empty if no value has it
         */
        public static Optional<State> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The closed roster class of a bot (member {@code roster_class}). */
    public enum RosterClass {
        /** The bot is required. */
        REQUIRED("required"),
        /** The bot is optional. */
        OPTIONAL("optional"),
        /** The bot is in no roster list. */
        UNCLASSIFIED("unclassified");

        private final String wireName;

        RosterClass(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in the record
         * @return the value of that name; empty if no value has it
         */
        public static Optional<RosterClass> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** Whether the team answered the required-bot roster question (member {@code roster_provenance}). */
    public enum RosterProvenance {
        /** The key {@code review.required_bots} is absent from the project file. */
        NEVER_ASKED("never_asked"),
        /** The key is present, also as an empty list. */
        ANSWERED("answered");

        private final String wireName;

        RosterProvenance(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in the record
         * @return the value of that name; empty if no value has it
         */
        public static Optional<RosterProvenance> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** Where the covered commit of a record came from (member {@code sha_source}). */
    public enum ShaSource {
        /** The provider's structured commit id. */
        STRUCTURED("structured"),
        /** The registry's {@code reviewed_sha_pattern} in the body. */
        BODY("body");

        private final String wireName;

        ShaSource(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in the record
         * @return the value of that name; empty if no value has it
         */
        public static Optional<ShaSource> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The provider evidence of a participation record (member {@code evidence}).
     *
     * @param kind      the kind of evidence
     * @param objectId  the provider's id of the evidence object
     * @param createdAt when the evidence was created
     * @param updatedAt when the evidence was last updated; {@code null} when none is recorded
     */
    @Builder
    public record Evidence(Kind kind, String objectId, Instant createdAt, @Nullable Instant updatedAt) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the object id is blank
         */
        public Evidence {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(objectId, "objectId");
            Objects.requireNonNull(createdAt, "createdAt");
            if (objectId.isBlank()) {
                throw new IllegalArgumentException("evidence.object_id must not be blank");
            }
        }

        /** The closed kind of provider evidence. */
        public enum Kind {
            /** A review object. */
            REVIEW_OBJECT("review_object"),
            /** A declared clean verdict. */
            DECLARED_CLEAN_VERDICT("declared_clean_verdict"),
            /** A check run. */
            CHECK_RUN("check_run"),
            /** An inline comment. */
            INLINE_COMMENT("inline_comment");

            private final String wireName;

            Kind(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the record */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a value in the record
             * @return the value of that name; empty if no value has it
             */
            public static Optional<Kind> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }
    }

    /**
     * The refusal notice of a participation record (member {@code refusal}).
     *
     * @param mode             the refusal mode
     * @param body             the body of the notice
     * @param observedAt       when the notice was observed
     * @param eta              the reset instant the notice names; {@code null} when none
     * @param etaState         how the ETA was read from the notice
     * @param cap              the cap named by the notice; {@code null} when none
     * @param tier             the plan tier named by the notice; {@code null} when none
     * @param answersTriggerId the trigger id the notice answers; {@code null} when none
     */
    @Builder
    public record Refusal(Mode mode, String body, Instant observedAt, @Nullable Instant eta, EtaState etaState,
    @Nullable String cap, @Nullable String tier, @Nullable String answersTriggerId) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Refusal {
            Objects.requireNonNull(mode, "mode");
            Objects.requireNonNull(body, "body");
            Objects.requireNonNull(observedAt, "observedAt");
            Objects.requireNonNull(etaState, "etaState");
        }

        /** The closed refusal mode of the record. */
        public enum Mode {
            /** A rate-limit refusal. */
            RATE("rate"),
            /** A weekly-quota refusal. */
            WEEKLY_QUOTA("weekly_quota"),
            /** A size-cap refusal. */
            SIZE("size"),
            /** A refusal because there is no unreviewed commit. */
            NO_UNREVIEWED_COMMIT("no_unreviewed_commit"),
            /** An unrecognised refusal. */
            UNKNOWN("unknown");

            private final String wireName;

            Mode(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the record */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a value in the record
             * @return the value of that name; empty if no value has it
             */
            public static Optional<Mode> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }

        /** How the reset instant of a refusal was read from the notice (member {@code eta_state}). */
        public enum EtaState {
            /** The notice named a parsable ETA. */
            PARSED("parsed"),
            /** The notice named an ETA that could not be parsed. */
            ETA_UNPARSED("eta_unparsed"),
            /** The notice published no ETA. */
            NONE_PUBLISHED("none_published");

            private final String wireName;

            EtaState(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the record */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a value in the record
             * @return the value of that name; empty if no value has it
             */
            public static Optional<EtaState> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }
    }

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if a value breaks its schema rule
     */
    public ReviewParticipationRecord {
        Objects.requireNonNull(botKind, "botKind");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(rosterClass, "rosterClass");
        Objects.requireNonNull(rosterProvenance, "rosterProvenance");
        Objects.requireNonNull(headAtObservation, "headAtObservation");
        Objects.requireNonNull(observedAt, "observedAt");
        requireThat(formatVersion == FORMAT_VERSION, "format_version must be " + FORMAT_VERSION);
        requireThat(prNumber >= 1, "pr_number must be at least 1");
        requireThat(round >= 1, "round must be at least 1");
        requireThat(BOT_KIND.matcher(botKind).matches(), "bot_kind must match " + BOT_KIND.pattern());
        requireThat(COMMIT_SHA.matcher(headAtObservation).matches(),
                "head_at_observation must be a 40-digit commit SHA");
        if (coveredCommitSha != null) {
            requireThat(COMMIT_SHA.matcher(coveredCommitSha).matches(),
                    "covered_commit_sha must be a 40-digit commit SHA");
        }
        requireThat((coveredCommitSha == null) == (shaSource == null),
                "sha_source is set exactly when covered_commit_sha names a commit");
    }

    private static void requireThat(boolean rule, String message) {
        if (!rule) {
            throw new IllegalArgumentException(message);
        }
    }
}
