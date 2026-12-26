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

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.TurnId;

/**
 * One turn of a chat's transcript (Store Schemas § Chat Records, Chat Turn; State Catalogue § The Reply as It Is
 * Written): its monotonic id, its kind, status and format, whether its text is untrusted, the model that wrote a
 * reply, the text, the derived steps as message keys and the references the role named.
 * <p>
 * An operator's message is its own turn of the kind {@code message}, always plain text and recorded before any reply
 * starts; its {@code client_turn_id} is the idempotency key of the request that recorded it. A role's reply is a turn
 * of the kind {@code reply}: its text is {@code markdown} unless it is untrusted, where it stays {@code plain}, and
 * its pieces are appended while the reply runs until the submitted reply replaces them.
 * <p>
 * The runtime's own turn is a {@code notice} between the replies: it holds the {@link NarrativeLine lines} that arose
 * since the last one, or the state a proposal of the chat took. Its text is empty, since its words are the message
 * catalogue's; the one text it can carry is the detail of a proposal's finding, which the server's own check wrote.
 * <p>
 * The turn's text is never logged. The record refuses a message that is not plain, an untrusted turn that is not
 * plain, a step that is no message key, a reason on a turn that did not fail, a failed turn without its reason, and a
 * notice that says nothing, says two things or carries what only a message or a reply has.
 *
 * @param turnId       the turn id, monotonic within its chat
 * @param kind         whether the turn is the operator's message, the role's reply or the runtime's notice
 * @param status       the turn's status
 * @param format       the text format, plain or the role's reply's markdown
 * @param untrusted    whether the text is untrusted data that stays plain
 * @param model        the model that wrote the reply; {@code null} for a message or before it is known
 * @param text         the turn's text
 * @param reason       the failure reason; {@code null} unless the turn failed
 * @param steps        the steps derived from the worker's activity, each a message key, in order
 * @param refs         the references the role named, in order
 * @param clientTurnId the operator's idempotency key of the request; {@code null} on a reply
 * @param lines        the narrative lines a notice tells, in the order of their events; empty on every other turn
 * @param proposal     the state of a proposal a notice tells; {@code null} on every other turn
 * @since 0.1
 */
@Builder(toBuilder = true)
public record ChatTurn(TurnId turnId, Kind kind, Status status, Format format, boolean untrusted,
@Nullable String model, String text, @Nullable Reason reason, List<String> steps, List<Ref> refs,
@Nullable String clientTurnId, List<NarrativeLine> lines, @Nullable ProposalOutcome proposal) {

    /** The format version of a turn record that is read and written. */
    public static final int FORMAT_VERSION = 1;

    /** The longest model identifier a turn carries. */
    public static final int MODEL_BOUND = 128;

    /** The longest client turn id a message carries. */
    public static final int CLIENT_TURN_ID_BOUND = 128;

    /** The bound of the operator's message text, 1 to 8000 characters. */
    public static final int MESSAGE_BOUND = 8000;

    /** The grammar of a message key, the one vocabulary {@code steps} uses; possessive to keep the match linear. */
    public static final Pattern MESSAGE_KEY = Pattern.compile("^[a-z][a-z0-9_-]*+(\\.[a-z0-9_:-]++)++$");

    /** The longest message key a step carries. */
    public static final int MESSAGE_KEY_BOUND = 128;

    /** The longest act name, subject or hold id a reference carries. */
    public static final int REF_BOUND = 128;

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if a value breaks its rule
     */
    @SuppressWarnings("java:S3776") // the closed member table is one flat check list by design
    public ChatTurn {
        Objects.requireNonNull(turnId, "turnId");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(text, "text");
        steps = List.copyOf(Objects.requireNonNull(steps, "steps"));
        refs = List.copyOf(Objects.requireNonNull(refs, "refs"));
        lines = List.copyOf(Objects.requireNonNull(lines, "lines"));
        if (kind == Kind.NOTICE) {
            requireNotice(status, format, untrusted || model != null || !text.isEmpty() || !steps.isEmpty()
                    || !refs.isEmpty());
        }
        var told = (lines.isEmpty() ? 0 : 1) + (proposal == null ? 0 : 1);
        if (told != (kind == Kind.NOTICE ? 1 : 0)) {
            throw new IllegalArgumentException("A notice, and only a notice, tells its lines or a proposal's state");
        }
        if (kind == Kind.MESSAGE) {
            if (format != Format.PLAIN) {
                throw new IllegalArgumentException("The operator's message is plain text, not " + format.wireName());
            }
            if (untrusted) {
                throw new IllegalArgumentException("The operator's message is untrusted data never");
            }
            if (status != Status.RECORDED) {
                throw new IllegalArgumentException(
                        "The operator's message is recorded, not " + status.wireName());
            }
            if (model != null) {
                throw new IllegalArgumentException("The operator's message names no model");
            }
            var length = text.codePointCount(0, text.length());
            if (length < 1 || length > MESSAGE_BOUND) {
                throw new IllegalArgumentException(
                        "A chat message has 1 to %d characters, not %d".formatted(MESSAGE_BOUND, length));
            }
        }
        if (kind == Kind.REPLY && status == Status.RECORDED) {
            throw new IllegalArgumentException("A reply is not recorded as a message");
        }
        if (kind == Kind.REPLY && !untrusted && format != Format.MARKDOWN) {
            throw new IllegalArgumentException(
                    "A trusted reply is markdown, not " + format.wireName());
        }
        if (untrusted && format != Format.PLAIN) {
            throw new IllegalArgumentException("An untrusted turn is plain text, not " + format.wireName());
        }
        if (model != null && (model.isBlank() || model.codePointCount(0, model.length()) > MODEL_BOUND)) {
            throw new IllegalArgumentException(
                    "A model identifier has 1 to %d characters: %s".formatted(MODEL_BOUND, model));
        }
        if (status == Status.FAILED && reason == null) {
            throw new IllegalArgumentException("A failed turn carries its reason");
        }
        if (status != Status.FAILED && reason != null) {
            throw new IllegalArgumentException(
                    "Only a failed turn carries a reason, not a %s turn".formatted(status.wireName()));
        }
        for (var step : steps) {
            Objects.requireNonNull(step, "step");
            if (step.length() > MESSAGE_KEY_BOUND || !MESSAGE_KEY.matcher(step).matches()) {
                throw new IllegalArgumentException("Not a message key: " + step);
            }
        }
        if (clientTurnId != null) {
            if (kind != Kind.MESSAGE) {
                throw new IllegalArgumentException("Only the operator's message carries a client_turn_id");
            }
            if (clientTurnId.isBlank() || clientTurnId.codePointCount(0, clientTurnId.length()) > CLIENT_TURN_ID_BOUND) {
                throw new IllegalArgumentException(
                        "A client_turn_id has 1 to %d characters".formatted(CLIENT_TURN_ID_BOUND));
            }
        }
    }

    private static void requireNotice(Status status, Format format, boolean foreignMember) {
        if (status != Status.RECORDED || format != Format.PLAIN || foreignMember) {
            throw new IllegalArgumentException("A notice is recorded and plain, and has no text of its own");
        }
    }

    /**
     * @param turnId   the id of the turn
     * @param lines    the lines it tells
     * @param proposal the proposal's state it tells
     * @return the notice
     */
    static ChatTurn notice(TurnId turnId, List<NarrativeLine> lines, @Nullable ProposalOutcome proposal) {
        return ChatTurn.builder().turnId(turnId).kind(Kind.NOTICE).status(Status.RECORDED).format(Format.PLAIN)
                .untrusted(false).text("").steps(List.of()).refs(List.of()).lines(lines).proposal(proposal).build();
    }

    /**
     * The kind of a turn.
     *
     * @since 0.1
     */
    public enum Kind {
        /** The operator's message, recorded as its own turn when the message is taken. */
        MESSAGE("message"),
        /** The role's reply, written into its turn while the reply runs. */
        REPLY("reply"),
        /** The runtime's own turn between the replies: narrative lines, or the state of a proposal. */
        NOTICE("notice");

        private final String wireName;

        Kind(String wireName) {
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
        public static Optional<Kind> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(kind -> kind.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The status of a turn.
     *
     * @since 0.1
     */
    public enum Status {
        /** The operator's message or the runtime's notice is recorded. */
        RECORDED("recorded"),
        /** The role's reply is being written into its turn. */
        STREAMING("streaming"),
        /** The role's reply was answered and replaced by the submitted reply. */
        ANSWERED("answered"),
        /** The operator's stop ended the reply's job and the text so far is kept. */
        STOPPED("stopped"),
        /** The reply failed; its reason is on the turn and its text so far is kept. */
        FAILED("failed");

        private final String wireName;

        Status(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the status in a record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a status in a record
         * @return the status of that name; empty if no status has it
         */
        public static Optional<Status> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(status -> status.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The text format of a turn.
     *
     * @since 0.1
     */
    public enum Format {
        /** Plain text, the format of the operator's messages, untrusted text and notices. */
        PLAIN("plain"),
        /** The role's reply, rendered by the clients as the chat's markdown subset. */
        MARKDOWN("markdown");

        private final String wireName;

        Format(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the format in a record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a format in a record
         * @return the format of that name; empty if no format has it
         */
        public static Optional<Format> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(format -> format.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The reason a reply turn failed.
     *
     * @since 0.1
     */
    public enum Reason {
        /** The reply's task reported infeasible. */
        INFEASIBLE("infeasible"),
        /** The reply's task was lost. */
        LOST("lost"),
        /** The reply exceeded the chat reply bound. */
        TOO_LONG("too_long");

        private final String wireName;

        Reason(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the reason in a record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a reason in a record
         * @return the reason of that name; empty if no reason has it
         */
        public static Optional<Reason> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(reason -> reason.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The state a proposal of the chat took (State Catalogue § A Proposal's States), as a notice tells it and
     * {@code since_last_turn} gives it to the role.
     *
     * @param turnId  the turn that made the proposal
     * @param state   the state the proposal took
     * @param finding why a proposal was refused, lapsed or met a conflict; {@code null} for every other state
     * @param at      the instant the proposal took the state
     * @since 0.1
     */
    @Builder
    public record ProposalOutcome(TurnId turnId, State state, @Nullable Finding finding, Instant at) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the finding is not one of the state
         */
        public ProposalOutcome {
            Objects.requireNonNull(turnId, "turnId");
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(at, "at");
            if (finding == null ? !state.findings.isEmpty() : !state.findings.contains(finding.key())) {
                throw new IllegalArgumentException(
                        "The state '%s' carries the finding of its own cause".formatted(state.wireName()));
            }
        }

        /**
         * The state a proposal took.
         *
         * @since 0.1
         */
        public enum State {
            /** The revision passed its guards and waits for the plan's next task boundary. */
            ACCEPTED("accepted"),
            /** The change was applied. */
            APPLIED("applied"),
            /** A check of the change's own path failed. */
            REFUSED("refused", Finding.Key.CHECK_FAILED),
            /** The operator rejected the proposal. */
            REJECTED("rejected"),
            /** The plan left the time for a revision. */
            LAPSED("lapsed", Finding.Key.LAPSED),
            /** An accept met a newer plan or a queued revision; the proposal stays and can be rejected. */
            CONFLICT("conflict", Finding.Key.CHANGED_SINCE, Finding.Key.ALREADY_QUEUED);

            private final String wireName;

            private final List<Finding.Key> findings;

            State(String wireName, Finding.Key... findings) {
                this.wireName = wireName;
                this.findings = List.of(findings);
            }

            /** @return the name of the state in a record */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a state in a record
             * @return the state of that name; empty if no state has it
             */
            public static Optional<State> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(state -> state.wireName.equals(wireName)).findFirst();
            }
        }

        /**
         * Why a proposal took its state.
         *
         * @param key    the closed cause, a message key {@code chat.finding.*}
         * @param detail what the failed check said, or the instance version in force of a plan that changed; {@code
         *               null} for the causes that need no more
         * @since 0.1
         */
        public record Finding(Key key, @Nullable String detail) {

            /** The longest detail of a finding. */
            public static final int DETAIL_BOUND = 2000;

            /**
             * @throws NullPointerException     if the key is {@code null}
             * @throws IllegalArgumentException if the detail is missing, blank or too long, or the key takes none
             */
            public Finding {
                Objects.requireNonNull(key, "key");
                if ((detail != null) != key.detailed) {
                    throw new IllegalArgumentException(
                            "The detail of a finding is given exactly where its cause has one: " + key.wireName);
                }
                if (detail != null
                        && (detail.isBlank() || detail.codePointCount(0, detail.length()) > DETAIL_BOUND)) {
                    throw new IllegalArgumentException(
                            "The detail of a finding has 1 to %d characters".formatted(DETAIL_BOUND));
                }
            }

            /**
             * The closed causes.
             *
             * @since 0.1
             */
            public enum Key {
                /** A check of the change's path failed; the detail is what it said. */
                CHECK_FAILED("chat.finding.check_failed", true),
                /** The plan changed since the proposal was made; the detail is its instance version now. */
                CHANGED_SINCE("chat.finding.changed_since", true),
                /** The plan left the time for a revision. */
                LAPSED("chat.finding.lapsed", false),
                /** Another revision of the plan is queued. */
                ALREADY_QUEUED("chat.finding.already_queued", false);

                private final String wireName;

                private final boolean detailed;

                Key(String wireName, boolean detailed) {
                    this.wireName = wireName;
                    this.detailed = detailed;
                }

                /** @return the message key of the cause */
                public String wireName() {
                    return wireName;
                }

                /**
                 * @param wireName a message key
                 * @return the cause of that key; empty if no cause has it
                 */
                public static Optional<Key> fromWireName(String wireName) {
                    return Arrays.stream(values()).filter(key -> key.wireName.equals(wireName)).findFirst();
                }
            }
        }
    }

    /**
     * A reference a reply names: the operator act as {@code {kind: act, act, subject}}, or a hold it names as
     * {@code {kind: hold, id}} (State Catalogue § Chatting with the Planning Role, The role names an act).
     *
     * @param kind    the kind of reference
     * @param act     the act's link identifier; {@code act} only
     * @param subject the subject the act applies to; {@code act} only
     * @param id      the hold's identifier; {@code hold} only
     * @since 0.1
     */
    @Builder
    public record Ref(Kind kind, @Nullable String act, @Nullable String subject, @Nullable String id) {

        /**
         * @throws NullPointerException     if the kind is {@code null}
         * @throws IllegalArgumentException if the members do not match the kind or exceed their bound
         */
        public Ref {
            Objects.requireNonNull(kind, "kind");
            switch (kind) {
                case ACT -> {
                    requireMember(act, "act");
                    requireMember(subject, "subject");
                    if (id != null) {
                        throw new IllegalArgumentException("An act reference carries no hold id");
                    }
                }
                case HOLD -> {
                    requireMember(id, "id");
                    if (act != null || subject != null) {
                        throw new IllegalArgumentException("A hold reference carries only its id");
                    }
                }
            }
        }

        private static void requireMember(@Nullable String value, String name) {
            if (value == null || value.isBlank() || value.codePointCount(0, value.length()) > REF_BOUND) {
                throw new IllegalArgumentException(
                        "A reference's '%s' has 1 to %d characters".formatted(name, REF_BOUND));
            }
        }

        /**
         * The kind of a reference.
         *
         * @since 0.1
         */
        public enum Kind {
            /** An operator act the role names, never performs. */
            ACT("act"),
            /** A hold the role names. */
            HOLD("hold");

            private final String wireName;

            Kind(String wireName) {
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
            public static Optional<Kind> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(kind -> kind.wireName.equals(wireName)).findFirst();
            }
        }
    }
}
