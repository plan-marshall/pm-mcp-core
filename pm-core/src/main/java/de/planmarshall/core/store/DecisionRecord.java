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

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.RoleName;

/**
 * One line of a scope's decision log {@code decision-log.jsonl} (Store Schemas § Decision Log; Model Work § Decision
 * Log): a decision taken at a decision point ({@code decided}) or a later departure from one ({@code corrected}).
 * <p>
 * The record is one closed schema with two forms. A {@code decided} line carries the decision point, the state, the
 * subject, the decision kind, the decider, the evidence, the options, the confidence, the measurements, the choice, the
 * reason, the rationale, the head sha and the decision it follows; a {@code corrected} line carries its cause, ref,
 * decider, choice and rationale, and names the decision it corrects in {@code decision_id}. A member of the other form
 * is refused when the record is built and when a document carrying it is read. The decider's kind is a kind of
 * {@link DeciderKind#DECISION_LOG_SUBSET}, every kind but {@code fact}; the votes of a quorum decider are
 * {@link DecisionVote}s.
 *
 * @param event             decided or corrected
 * @param decisionId        the decision ({@code decided}) or the corrected decision ({@code corrected}), {@code D-} and
 *                          4 to 7 digits
 * @param declarationDigest the declaration digest of a {@code question.adjudicate} decision; {@code null} otherwise
 * @param decisionPoint     a closed decision point, {@code <domain>.<point>}; decided only
 * @param stateId           the state that took the decision; decided only
 * @param subject           what was decided; decided only
 * @param decisionKind      one of the nine decision kinds; decided only
 * @param decider           the decider ({@code decided}) or who caused the correction ({@code corrected})
 * @param evidence          the facts digest and URIs; decided only
 * @param options           the closed set chosen from, or {@code null}; decided only
 * @param confidence        the confidence, 0 to 100, or {@code null}; decided only
 * @param measurements      every measured value with the threshold applied; decided only
 * @param choice            the option taken or the new choice; may be {@code null}
 * @param reason            the closed reason, at most 41 characters; may be {@code null}
 * @param rationale         the rationale, at most 2000 characters; may be {@code null}
 * @param headSha           the head, 40 hex digits; may be {@code null}
 * @param follows           the decision this one completes, {@code D-} and 4 to 7 digits; decided only
 * @param cause             the cause of a correction; corrected only
 * @param ref               what caused the correction; corrected only
 * @param at                when the decision or correction was taken
 * @since 0.1
 */
@Builder(toBuilder = true)
@SuppressWarnings("java:S1192") // schema member names are wire contracts
public record DecisionRecord(Event event, String decisionId, @Nullable String declarationDigest,
@Nullable String decisionPoint, @Nullable String stateId, @Nullable Subject subject,
@Nullable DecisionKind decisionKind, Decider decider, @Nullable Evidence evidence,
@Nullable List<String> options, @Nullable Integer confidence, @Nullable List<Measurement> measurements,
@Nullable String choice, @Nullable String reason, @Nullable String rationale, @Nullable String headSha,
@Nullable String follows, @Nullable Cause cause, @Nullable String ref, Instant at) {

    /** The format version of a decision record that is read and written. */
    public static final int FORMAT_VERSION = 1;

    private static final Pattern DECISION_ID = Pattern.compile("D-\\d{4,7}");
    private static final Pattern DECISION_POINT = Pattern.compile("[a-z][a-z-]*\\.[a-z][a-z-]*");
    private static final Pattern REASON_PATTERN = Pattern.compile("[a-z][a-z0-9_]{1,40}");
    private static final Pattern HEAD_SHA = Pattern.compile("[0-9a-f]{40}");
    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");
    private static final int MAX_CHOICE = 64;
    private static final int MAX_RATIONALE = 2000;

    /** The members only a {@code decided} line carries. */
    static final List<String> DECIDED_ONLY = List.of("decision_point", "state_id", "subject", "decision_kind",
            "evidence", "options", "confidence", "measurements", "head_sha", "follows");

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if a value lies outside the schema, a decided member rides on a corrected
     *                                  record or a corrected member on a decided record, or a required member of the
     *                                  form is missing
     */
    @SuppressWarnings("java:S3776") // one validation per schema member, by design
    public DecisionRecord {
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(decisionId, "decisionId");
        requireMatch(decisionId, DECISION_ID, "decision_id");
        Objects.requireNonNull(decider, "decider");
        Objects.requireNonNull(at, "at");
        if (declarationDigest != null) {
            requireMatch(declarationDigest, DIGEST, "declaration_digest");
        }
        if (decisionPoint != null) {
            requireMatch(decisionPoint, DECISION_POINT, "decision_point");
        }
        if (stateId != null && stateId.isBlank()) {
            throw new IllegalArgumentException("'state_id' must not be blank");
        }
        if (confidence != null && (confidence < 0 || confidence > 100)) {
            throw new IllegalArgumentException("'confidence' lies between 0 and 100: " + confidence);
        }
        if (options != null) {
            options = List.copyOf(options);
        }
        if (measurements != null) {
            measurements = List.copyOf(measurements);
        }
        if (choice != null && choice.codePointCount(0, choice.length()) > MAX_CHOICE) {
            throw new IllegalArgumentException("'choice' is longer than %d characters".formatted(MAX_CHOICE));
        }
        if (reason != null) {
            requireMatch(reason, REASON_PATTERN, "reason");
        }
        if (rationale != null && rationale.codePointCount(0, rationale.length()) > MAX_RATIONALE) {
            throw new IllegalArgumentException("'rationale' is longer than %d characters".formatted(MAX_RATIONALE));
        }
        if (headSha != null) {
            requireMatch(headSha, HEAD_SHA, "head_sha");
        }
        if (follows != null) {
            requireMatch(follows, DECISION_ID, "follows");
        }
        if (event == Event.DECIDED) {
            if (cause != null || ref != null) {
                throw new IllegalArgumentException(
                        "'%s' is a member of a corrected record".formatted(cause != null ? "cause" : "ref"));
            }
            if (decider.waiverId() != null) {
                throw new IllegalArgumentException("'waiver_id' is a member of a corrected overridden record");
            }
            requirePresent(decisionPoint, "decision_point");
            requirePresent(stateId, "state_id");
            requirePresent(subject, "subject");
            requirePresent(decisionKind, "decision_kind");
            requirePresent(evidence, "evidence");
            requirePresent(measurements, "measurements");
        } else {
            requirePresent(cause, "cause");
            if (decider.waiverId() != null && cause != Cause.OVERRIDDEN) {
                throw new IllegalArgumentException("'waiver_id' belongs to the cause overridden only");
            }
            if (decider.channel() != null || decider.deviceId() != null || decider.answer() != null
                    || decider.afterChat() != null) {
                throw new IllegalArgumentException(
                        "the operator answer's members belong to a decided record only");
            }
            if (decisionPoint != null) {
                throw new IllegalArgumentException("'decision_point' is a member of a decided record");
            }
            if (stateId != null) {
                throw new IllegalArgumentException("'state_id' is a member of a decided record");
            }
            if (subject != null) {
                throw new IllegalArgumentException("'subject' is a member of a decided record");
            }
            if (decisionKind != null) {
                throw new IllegalArgumentException("'decision_kind' is a member of a decided record");
            }
            if (evidence != null) {
                throw new IllegalArgumentException("'evidence' is a member of a decided record");
            }
            if (options != null) {
                throw new IllegalArgumentException("'options' is a member of a decided record");
            }
            if (confidence != null) {
                throw new IllegalArgumentException("'confidence' is a member of a decided record");
            }
            if (measurements != null) {
                throw new IllegalArgumentException("'measurements' is a member of a decided record");
            }
            if (headSha != null) {
                throw new IllegalArgumentException("'head_sha' is a member of a decided record");
            }
            if (follows != null) {
                throw new IllegalArgumentException("'follows' is a member of a decided record");
            }
        }
    }

    private static void requirePresent(@Nullable Object value, String member) {
        if (value == null) {
            throw new IllegalArgumentException("'%s' is required on a decided record".formatted(member));
        }
    }

    private static void requireMatch(String value, Pattern pattern, String name) {
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("'%s' does not match %s: %s".formatted(name, pattern, value));
        }
    }

    /** Whether the line records a decision or a correction. */
    public enum Event {
        /** A decision taken at a decision point. */
        DECIDED("decided"),
        /** A later departure from a decision. */
        CORRECTED("corrected");

        private final String wireName;

        Event(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the event in a record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of an event in a record
         * @return the event of that name; empty if no event has it
         */
        public static Optional<Event> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** What was decided. */
    public enum SubjectKind {
        /** A question part. */
        QUESTION("question"),
        /** A group of findings. */
        FINDING_GROUP("finding_group"),
        /** A trigger. */
        TRIGGER("trigger"),
        /** A remediation call. */
        REMEDIATION_CALL("remediation_call"),
        /** A plan task. */
        PLAN_TASK("plan_task"),
        /** The plan. */
        PLAN("plan"),
        /** The scope. */
        SCOPE("scope");

        private final String wireName;

        SubjectKind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the kind in a record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a kind in a record
         * @return the kind of that name; empty if no kind has it
         */
        public static Optional<SubjectKind> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The subject of a decision.
     *
     * @param kind the kind of the subject
     * @param ref  the reference (a question id, group key, trigger evidence key, policy call state or task id);
     *             {@code null} for plan and scope
     * @since 0.1
     */
    public record Subject(SubjectKind kind, @Nullable String ref) {

        /** @throws NullPointerException if the kind is {@code null} */
        public Subject {
            Objects.requireNonNull(kind, "kind");
        }
    }

    /** The nine decision kinds of the schema. */
    public enum DecisionKind {
        /** Interpretation of the operator's words. */
        INTERPRETATION("interpretation"),
        /** Choice of approach. */
        APPROACH("approach"),
        /** Granularity of work. */
        GRANULARITY("granularity"),
        /** Placement of work. */
        PLACEMENT("placement"),
        /** Test strategy. */
        TEST_STRATEGY("test_strategy"),
        /** Scope of the plan. */
        SCOPE("scope"),
        /** Product behaviour. */
        PRODUCT_BEHAVIOUR("product_behaviour"),
        /** Assurance level. */
        ASSURANCE("assurance"),
        /** External fact. */
        EXTERNAL_FACT("external_fact");

        private final String wireName;

        DecisionKind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the kind in a record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a kind in a record
         * @return the kind of that name; empty if no kind has it
         */
        public static Optional<DecisionKind> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The channel of an operator answer. */
    public enum Channel {
        /** An answer in the web client. */
        WEB("web"),
        /** An answer in the CLI client. */
        CLI("cli");

        private final String wireName;

        Channel(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the channel in a record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a channel in a record
         * @return the channel of that name; empty if no channel has it
         */
        public static Optional<Channel> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** How the operator answered. */
    public enum AnswerKind {
        /** The operator chose an offered option. */
        CHOSEN("chosen"),
        /** The operator's words were interpreted. */
        INTERPRETED("interpreted"),
        /** The operator stated an own option. */
        OWN_OPTION("own_option"),
        /** The operator delegated. */
        DELEGATED("delegated"),
        /** No option fits. */
        NONE_FITS("none_fits");

        private final String wireName;

        AnswerKind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the answer kind in a record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of an answer kind in a record
         * @return the answer kind of that name; empty if none has it
         */
        public static Optional<AnswerKind> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The cause of a correction. */
    public enum Cause {
        /** A later decision reverted the decisions. */
        REVERTED("reverted"),
        /** A re-planning replaced the decision. */
        REPLANNED("replanned"),
        /** The operator answered differently. */
        ANSWERED_DIFFERENTLY("answered_differently"),
        /** A waiver overrode a gate. */
        OVERRIDDEN("overridden");

        private final String wireName;

        Cause(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the cause in a record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a cause in a record
         * @return the cause of that name; empty if no cause has it
         */
        public static Optional<Cause> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The decider of a decision or the cause of a correction; the members it carries are the members its kind admits.
     *
     * @param kind        the decider kind of the decision-log subset
     * @param rule        the server rule; {@code null} unless {@code server_rule}
     * @param role        the role; {@code null} unless {@code role}
     * @param harness     the harness; {@code null} unless {@code role}
     * @param model       the model; {@code null} unless {@code role}
     * @param effort      the effort; {@code null} unless {@code role}
     * @param queueTaskId the queue task, {@code qt-} and 16 hex digits; {@code null} otherwise
     * @param votes       every vote of a quorum decision, at most three; {@code null} unless {@code quorum}
     * @param channel     the answer channel; {@code null} unless {@code operator}
     * @param deviceId    the paired device; {@code null} unless a web operator answer
     * @param answer      how the operator answered; {@code null} unless {@code operator}
     * @param afterChat   the chat the answer followed and the turn whose proposal it took (PM-WF-24); {@code null}
     *                    for an answer no chat led to and unless {@code operator}
     * @param waiverId    the waiver that overrode a gate; {@code null} unless an overridden correction
     * @since 0.1
     */
    @Builder
    public record Decider(DeciderKind kind, @Nullable String rule, @Nullable String role,
    @Nullable String harness, @Nullable String model, @Nullable String effort, @Nullable String queueTaskId,
    @Nullable List<DecisionVote> votes, @Nullable Channel channel, @Nullable String deviceId,
    @Nullable AnswerKind answer, QuestionRecord.@Nullable ChatReference afterChat, @Nullable String waiverId) {

        private static final Pattern QUEUE_TASK_ID = Pattern.compile("qt-[0-9a-f]{16}");
        private static final Pattern DEVICE_ID = Pattern.compile("dev-[0-9a-f]{12}");
        private static final Pattern WAIVER_ID = Pattern.compile("W-\\d+");
        private static final int MAX_VOTES = 3;

        /**
         * @throws NullPointerException     if the kind is {@code null}
         * @throws IllegalArgumentException if the kind lies outside the decision-log subset, a member lies outside its
         *                                  grammar, or a member is set for a kind that does not admit it
         */
        public Decider {
            Objects.requireNonNull(kind, "kind");
            kind.requireIn(DeciderKind.DECISION_LOG_SUBSET, "the decision log");
            if (rule != null && kind != DeciderKind.SERVER_RULE) {
                throw new IllegalArgumentException("the '%s' decider admits no 'rule'".formatted(kind.wireName()));
            }
            requireKindAdmits(kind, role, DeciderKind.ROLE, "role");
            requireKindAdmits(kind, harness, DeciderKind.ROLE, "harness");
            requireKindAdmits(kind, model, DeciderKind.ROLE, "model");
            requireKindAdmits(kind, effort, DeciderKind.ROLE, "effort");
            requireKindAdmits(kind, channel, DeciderKind.OPERATOR, "channel");
            requireKindAdmits(kind, deviceId, DeciderKind.OPERATOR, "device_id");
            requireKindAdmits(kind, answer, DeciderKind.OPERATOR, "answer");
            requireKindAdmits(kind, afterChat, DeciderKind.OPERATOR, "after_chat");
            requireKindAdmits(kind, waiverId, DeciderKind.OPERATOR, "waiver_id");
            if (queueTaskId != null && kind != DeciderKind.ROLE && kind != DeciderKind.OPERATOR) {
                throw new IllegalArgumentException(
                        "the '%s' decider admits no 'queue_task_id'".formatted(kind.wireName()));
            }
            if (votes != null && kind != DeciderKind.QUORUM) {
                throw new IllegalArgumentException(
                        "the '%s' decider admits no 'votes'".formatted(kind.wireName()));
            }
            if (role != null) {
                requireForm(role, RoleName.PATTERN, "role");
            }
            requireForm(queueTaskId, QUEUE_TASK_ID, "queue_task_id");
            requireForm(deviceId, DEVICE_ID, "device_id");
            requireForm(waiverId, WAIVER_ID, "waiver_id");
            if (votes != null) {
                votes = List.copyOf(votes);
                if (votes.size() > MAX_VOTES) {
                    throw new IllegalArgumentException("'votes' holds at most %d votes: %d"
                            .formatted(MAX_VOTES, votes.size()));
                }
            }
        }

        private static void requireKindAdmits(DeciderKind kind, @Nullable Object value, DeciderKind admitted,
                String member) {
            if (value != null && kind != admitted) {
                throw new IllegalArgumentException(
                        "the '%s' decider admits no '%s'".formatted(kind.wireName(), member));
            }
        }

        private static void requireForm(@Nullable String value, Pattern pattern, String name) {
            if (value != null && !pattern.matcher(value).matches()) {
                throw new IllegalArgumentException("'%s' does not match %s: %s".formatted(name, pattern, value));
            }
        }
    }

    /**
     * The evidence of a decision.
     *
     * @param factsDigest the facts snapshot digest, 64 hex digits; {@code null} for a server rule
     * @param uris        the evidence URIs, each starting with {@code pm://}, at most 50
     * @since 0.1
     */
    public record Evidence(@Nullable String factsDigest, List<String> uris) {

        private static final int MAX_URIS = 50;

        /**
         * @throws NullPointerException     if the uris or a uri is {@code null}
         * @throws IllegalArgumentException if the digest has another shape, the list exceeds the maximum or a uri does
         *                                  not start with {@code pm://}
         */
        public Evidence {
            if (factsDigest != null && !DIGEST.matcher(factsDigest).matches()) {
                throw new IllegalArgumentException("'facts_digest' does not match %s: %s".formatted(DIGEST,
                        factsDigest));
            }
            uris = List.copyOf(Objects.requireNonNull(uris, "uris"));
            if (uris.size() > MAX_URIS) {
                throw new IllegalArgumentException("'uris' holds at most %d entries: %d".formatted(MAX_URIS,
                        uris.size()));
            }
            for (var uri : uris) {
                if (!uri.startsWith("pm://")) {
                    throw new IllegalArgumentException("an evidence uri starts with pm://: " + uri);
                }
            }
        }
    }

    /**
     * One measured value with the threshold applied.
     *
     * @param name       the measurement's name
     * @param value      the measured value
     * @param comparator the comparator applied; {@code null} when none
     * @param threshold  the threshold; {@code null} when none
     * @param source     where the threshold came from; {@code null} when none applies
     * @param key        the constant, declaration, configuration key or waiver id; {@code null} when none
     * @param unitDigest the digest of the unit file whose declaration applied; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record Measurement(String name, BigDecimal value, @Nullable Comparator comparator,
    @Nullable BigDecimal threshold, @Nullable Source source, @Nullable String key,
    @Nullable String unitDigest) {

        /**
         * @throws NullPointerException     if the name or the value is {@code null}
         * @throws IllegalArgumentException if the unit digest has another shape
         */
        public Measurement {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(value, "value");
            if (unitDigest != null && !DIGEST.matcher(unitDigest).matches()) {
                throw new IllegalArgumentException("'unit_digest' does not match %s: %s".formatted(DIGEST,
                        unitDigest));
            }
        }

        /** The comparator of a measured value against its threshold. */
        public enum Comparator {
            /** Greater than. */
            GT("gt"),
            /** Greater than or equal. */
            GE("ge"),
            /** Less than. */
            LT("lt"),
            /** Less than or equal. */
            LE("le"),
            /** Equal. */
            EQ("eq");

            private final String wireName;

            Comparator(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the comparator in a record */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a comparator in a record
             * @return the comparator of that name; empty if none has it
             */
            public static Optional<Comparator> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }

        /** Where a threshold came from. */
        public enum Source {
            /** A compiled constant. */
            COMPILED("compiled"),
            /** A declaration of the project-owned unit. */
            UNIT("unit"),
            /** The team configuration. */
            TEAM_CONFIG("team_config"),
            /** The local configuration. */
            LOCAL_CONFIG("local_config"),
            /** A call argument. */
            CALL_ARGUMENT("call_argument"),
            /** A waiver. */
            WAIVER("waiver");

            private final String wireName;

            Source(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the source in a record */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a source in a record
             * @return the source of that name; empty if none has it
             */
            public static Optional<Source> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }
    }
}
