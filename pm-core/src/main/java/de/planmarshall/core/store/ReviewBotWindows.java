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

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.CompiledDefaults;

/**
 * The pure decisions of the review-bot rate windows (Store Schemas § Machine Lease Stores; Timeouts &amp; Budgets §
 * Review-Bot Rate Windows; Phase Workflows § Refusals &amp; Rate Windows).
 * <p>
 * The rate-window floor is not declared here: it is {@link CompiledDefaults#REVIEW_RATE_WINDOW_FLOOR_SECONDS}, read
 * through {@link #compiledFloorSeconds()}. The registry values enter as a {@link BotRules} value: the trigger
 * semantics, the rate interval and the attempt ceiling, whose compiled default is {@link #DEFAULT_ATTEMPT_CEILING}.
 * A window is keyed by organisation and bot kind, holds the owner, the claim instant, the absolute reset instant, the
 * attempt counters keyed by {@code (repository, pr_number, bot_kind)}, the latest answered trigger id, the start
 * instant of an open wait ({@code waitStartedAt}) and the processed refusal ids with their original reset decisions
 * ({@code processedRefusals}).
 *
 * @since 0.1
 */
@UtilityClass
public class ReviewBotWindows {

    /** The compiled default attempt ceiling of a registry record without one. */
    public static final int DEFAULT_ATTEMPT_CEILING = 6;

    /** The compiled maximum of a registry record's attempt ceiling. */
    public static final int MAX_ATTEMPT_CEILING = 12;

    /** The compiled maximum of a registry record's rate interval. */
    public static final long MAX_RATE_INTERVAL_SECONDS = 86_400L;

    /** The recorded marker of an ETA that was detected but could not be parsed. */
    public static final String ETA_UNPARSED = "eta_unparsed";

    /** The reason of a trigger refused inside a closed window. */
    public static final String WINDOW_CLOSED = "window_closed";

    /** The reason of a bot that reached its attempt ceiling; the bot resolves unproven. */
    public static final String UNPROVEN = "unproven";

    private static final String WIRE_AUTO_ON_PUSH = "auto_on_push";

    /** The reason of a bot registered {@code auto_on_push}: it is never triggered. */
    public static final String AUTO_ON_PUSH = WIRE_AUTO_ON_PUSH;

    private static final String RESET_AT = "resetAt";

    private static final Pattern BOT_KIND = Pattern.compile("^[a-z0-9][a-z0-9-]{0,31}$");
    private static final Pattern ORG = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]*$");

    /**
     * The trigger semantics of a review-bot registry record.
     */
    public enum TriggerSemantics {
        /** The server posts the trigger token as the operator via the App. */
        COMMENT_TRIGGER("comment_trigger"),
        /** The bot reviews every push on its own; the server never posts a trigger for it. */
        AUTO_ON_PUSH(WIRE_AUTO_ON_PUSH);

        private final String wireName;

        TriggerSemantics(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the registry record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in the registry record
         * @return the value of that name; empty if no value has it
         */
        public static Optional<TriggerSemantics> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The registry values a decision reads, as plain values.
     *
     * @param triggerSemantics   the trigger semantics of the bot; never {@code null}
     * @param rateIntervalSeconds the registered rate interval; {@code null} falls back to the compiled floor
     * @param attemptCeiling     the registered attempt ceiling; {@code null} uses the compiled default
     */
    public record BotRules(TriggerSemantics triggerSemantics, @Nullable Long rateIntervalSeconds,
    @Nullable Integer attemptCeiling) {

        /**
         * @throws NullPointerException     if the trigger semantics is {@code null}
         * @throws IllegalArgumentException if the interval or the ceiling lies outside its compiled bounds
         */
        public BotRules {
            Objects.requireNonNull(triggerSemantics, "triggerSemantics");
            if (rateIntervalSeconds != null
                    && (rateIntervalSeconds < 1 || rateIntervalSeconds > MAX_RATE_INTERVAL_SECONDS)) {
                throw new IllegalArgumentException(
                        "rate_interval_seconds must lie in 1 to " + MAX_RATE_INTERVAL_SECONDS);
            }
            if (attemptCeiling != null && (attemptCeiling < 1 || attemptCeiling > MAX_ATTEMPT_CEILING)) {
                throw new IllegalArgumentException("attempt_ceiling must lie in 1 to " + MAX_ATTEMPT_CEILING);
            }
        }

        /** @return the effective attempt ceiling, the compiled default when none is registered */
        public int attemptCeilingOrDefault() {
            return attemptCeiling == null ? DEFAULT_ATTEMPT_CEILING : attemptCeiling;
        }
    }

    /**
     * The key of one rate window: the organisation and the bot kind, written {@code <org>/<bot_kind>}.
     *
     * @param org     the organisation
     * @param botKind the review-bot registry key
     */
    public record WindowKey(String org, String botKind) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the organisation or bot kind breaks its grammar
         */
        public WindowKey {
            Objects.requireNonNull(org, "org");
            Objects.requireNonNull(botKind, "botKind");
            if (!ORG.matcher(org).matches()) {
                throw new IllegalArgumentException("org is not a valid organisation name: " + org);
            }
            if (!BOT_KIND.matcher(botKind).matches()) {
                throw new IllegalArgumentException("botKind is not a valid bot kind: " + botKind);
            }
        }

        /** @return the window key as written in the store, {@code <org>/<bot_kind>} */
        public String wireName() {
            return org + "/" + botKind;
        }

        /**
         * @param wireName a key of the store
         * @return the key; empty when the string is not {@code <org>/<bot_kind>}
         */
        public static Optional<WindowKey> parse(@Nullable String wireName) {
            if (wireName == null) {
                return Optional.empty();
            }
            var parts = wireName.split("/", -1);
            if (parts.length != 2 || !ORG.matcher(parts[0]).matches() || !BOT_KIND.matcher(parts[1]).matches()) {
                return Optional.empty();
            }
            return Optional.of(new WindowKey(parts[0], parts[1]));
        }
    }

    /**
     * The key of an attempt counter: {@code (repository, pr_number, bot_kind)}.
     *
     * @param repository the repository
     * @param prNumber   the pull-request number, at least 1
     * @param botKind    the bot kind
     */
    public record AttemptKey(String repository, int prNumber, String botKind) {

        /**
         * @throws NullPointerException     if a string is {@code null}
         * @throws IllegalArgumentException if the repository is empty or contains '#', the number is below 1 or the
         *                                  bot kind breaks its grammar
         */
        public AttemptKey {
            Objects.requireNonNull(repository, "repository");
            Objects.requireNonNull(botKind, "botKind");
            if (repository.isEmpty() || repository.contains("#")) {
                throw new IllegalArgumentException("repository is not a valid repository key: " + repository);
            }
            if (prNumber < 1) {
                throw new IllegalArgumentException("prNumber must be at least 1: " + prNumber);
            }
            if (!BOT_KIND.matcher(botKind).matches()) {
                throw new IllegalArgumentException("botKind is not a valid bot kind: " + botKind);
            }
        }

        /** @return the key as written in the store, {@code <repository>#<pr_number>#<bot_kind>} */
        public String wireName() {
            return repository + "#" + prNumber + "#" + botKind;
        }

        /**
         * @param wireName a key of the store
         * @return the key; empty when the string is not {@code <repository>#<pr_number>#<bot_kind>}
         */
        public static Optional<AttemptKey> parse(@Nullable String wireName) {
            if (wireName == null) {
                return Optional.empty();
            }
            var parts = wireName.split("#", -1);
            if (parts.length != 3 || parts[0].isEmpty()) {
                return Optional.empty();
            }
            try {
                return Optional.of(new AttemptKey(parts[0], Integer.parseInt(parts[1]), parts[2]));
            } catch (IllegalArgumentException _) {
                return Optional.empty();
            }
        }
    }

    /**
     * The reset ETA a bot published: absent, parsed, or detected but unparsed.
     *
     * @param detected whether an ETA was detected at all
     * @param parsed   the parsed ETA; {@code null} when absent or unparsed
     */
    public record Eta(boolean detected, @Nullable Instant parsed) {

        /**
         * @throws IllegalArgumentException if an undetected ETA carries a parsed instant
         */
        public Eta {
            if (!detected && parsed != null) {
                throw new IllegalArgumentException("an undetected ETA carries no parsed instant");
            }
        }

        /** @return no ETA was published */
        public static Eta none() {
            return new Eta(false, null);
        }

        /**
         * @param resetAt the parsed ETA
         * @return a detected and parsed ETA
         */
        public static Eta parsed(Instant resetAt) {
            return new Eta(true, Objects.requireNonNull(resetAt, RESET_AT));
        }

        /** @return an ETA was detected but could not be parsed */
        public static Eta unparsed() {
            return new Eta(true, null);
        }
    }

    /**
     * One rate window of the store.
     *
     * @param owner            the owner of the claim
     * @param claimedAt        the instant the window was claimed
     * @param resetAt          the absolute reset instant of the window
     * @param attempts         the attempt counters keyed by {@code (repository, pr_number, bot_kind)}
     * @param answersTriggerId the trigger id the refusal answered; {@code null} for a window created only by an
     *                         allowed trigger's attempt counter
     * @param waitStartedAt    the start instant of an open wait opened by a trigger refused inside the closed window;
     *                         {@code null} when no wait is open
     * @param processedRefusals every processed refusal trigger id mapped to the reset decision it recorded, so a
     *                          re-read of any earlier refusal never restarts the window
     */
    @Builder
    public record Window(String owner, Instant claimedAt, Instant resetAt, Map<AttemptKey, Integer> attempts,
    @Nullable String answersTriggerId, @Nullable Instant waitStartedAt,
    Map<String, ResetDecision> processedRefusals) {

        /**
         * @throws NullPointerException     if owner, claimedAt, resetAt, attempts or processedRefusals is {@code null}
         * @throws IllegalArgumentException if the owner is empty, a trigger id is blank or an attempt count is
         *                                  negative
         */
        public Window {
            Objects.requireNonNull(owner, "owner");
            if (owner.isBlank()) {
                throw new IllegalArgumentException("owner must not be blank");
            }
            Objects.requireNonNull(claimedAt, "claimedAt");
            Objects.requireNonNull(resetAt, RESET_AT);
            attempts = Map.copyOf(Objects.requireNonNull(attempts, "attempts"));
            processedRefusals = Map.copyOf(Objects.requireNonNull(processedRefusals, "processedRefusals"));
            if (answersTriggerId != null && answersTriggerId.isBlank()) {
                throw new IllegalArgumentException("answersTriggerId must not be blank");
            }
            for (var triggerId : processedRefusals.keySet()) {
                if (triggerId.isBlank()) {
                    throw new IllegalArgumentException("a processed refusal trigger id must not be blank");
                }
            }
            for (var count : attempts.values()) {
                if (count == null || count < 0) {
                    throw new IllegalArgumentException("attempt count must not be negative");
                }
            }
        }
    }

    /**
     * The derived reset instant and an optional recorded marker.
     *
     * @param resetAt the absolute reset instant
     * @param marker  {@link #ETA_UNPARSED} when a detected ETA was unparsed; {@code null} otherwise
     */
    public record ResetDecision(Instant resetAt, @Nullable String marker) {

        /**
         * @throws NullPointerException if the reset instant is {@code null}
         */
        public ResetDecision {
            Objects.requireNonNull(resetAt, RESET_AT);
            if (marker != null && !ETA_UNPARSED.equals(marker)) {
                throw new IllegalArgumentException("marker must be eta_unparsed or null: " + marker);
            }
        }

        /** @return whether an unparsed ETA fell back to the interval or floor */
        public boolean etaUnparsed() {
            return ETA_UNPARSED.equals(marker);
        }
    }

    /** The decision of a trigger request. */
    public sealed interface Decision permits Allowed, Refused, Unproven, NeverTriggered {
    }

    /**
     * The trigger is allowed and counts as one attempt.
     *
     * @param attempt the attempt number after this trigger
     */
    public record Allowed(int attempt) implements Decision {

        /**
         * @throws IllegalArgumentException if the attempt is below 1
         */
        public Allowed {
            if (attempt < 1) {
                throw new IllegalArgumentException("attempt must be at least 1");
            }
        }
    }

    /**
     * A trigger refused inside a closed window; it is not posted.
     *
     * @param reason           why the trigger is refused, {@link #WINDOW_CLOSED}
     * @param holder           the holder of the window
     * @param secondsRemaining the remainder until the reset instant
     */
    public record Refused(String reason, String holder, long secondsRemaining) implements Decision {

        /**
         * @throws NullPointerException     if the reason or holder is {@code null}
         * @throws IllegalArgumentException if the remainder is negative
         */
        public Refused {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(holder, "holder");
            if (secondsRemaining < 0) {
                throw new IllegalArgumentException("secondsRemaining must not be negative");
            }
        }
    }

    /**
     * The attempt ceiling was reached; the bot resolves {@link #UNPROVEN}.
     *
     * @param attempts the counted attempts
     */
    public record Unproven(int attempts) implements Decision {

        /** @return the reason, {@link #UNPROVEN} */
        public String reason() {
            return UNPROVEN;
        }
    }

    /** The bot is registered {@code auto_on_push} and is never triggered. */
    public record NeverTriggered() implements Decision {

        /** @return the reason, {@link #AUTO_ON_PUSH} */
        public String reason() {
            return AUTO_ON_PUSH;
        }
    }

    /** @return the compiled rate-window floor, read from {@link CompiledDefaults} */
    public static long compiledFloorSeconds() {
        return CompiledDefaults.REVIEW_RATE_WINDOW_FLOOR_SECONDS;
    }

    /**
     * Derives the absolute reset instant of a window claimed at {@code claimedAt}: the published and parsed ETA
     * beats every derived value; otherwise the claimed instant plus the registered interval; otherwise the claimed
     * instant plus the compiled floor. A detected but unparsed ETA records {@link #ETA_UNPARSED} and falls back.
     *
     * @param claimedAt the instant the window was claimed
     * @param rules     the bot's registry values
     * @param eta       the published ETA state
     * @return the reset instant and the marker, if any
     */
    public static ResetDecision resetAt(Instant claimedAt, BotRules rules, Eta eta) {
        Objects.requireNonNull(claimedAt, "claimedAt");
        Objects.requireNonNull(rules, "rules");
        Objects.requireNonNull(eta, "eta");
        if (eta.parsed() != null) {
            return new ResetDecision(eta.parsed(), null);
        }
        var marker = eta.detected() ? ETA_UNPARSED : null;
        var interval = rules.rateIntervalSeconds() == null ? compiledFloorSeconds() : rules.rateIntervalSeconds();
        return new ResetDecision(claimedAt.plusSeconds(interval), marker);
    }

    /**
     * @param now     the current instant
     * @param resetAt the reset instant of the window
     * @return the remaining seconds, rounded up, zero once the reset instant has been reached
     */
    public static long remainingSeconds(Instant now, Instant resetAt) {
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(resetAt, RESET_AT);
        var duration = Duration.between(now, resetAt);
        if (duration.isNegative() || duration.isZero()) {
            return 0;
        }
        return duration.getSeconds() + (duration.getNano() > 0 ? 1 : 0);
    }

    /**
     * Decides a trigger request over the current window.
     *
     * @param window the current window of the key; {@code null} when none exists
     * @param key    the attempt key {@code (repository, pr_number, bot_kind)}
     * @param rules  the bot's registry values
     * @param now    the current instant
     * @return allowed with its attempt number, refused inside a closed window, unproven at the ceiling, or never
     *         triggered for {@code auto_on_push}
     */
    public static Decision decideTrigger(@Nullable Window window, AttemptKey key, BotRules rules, Instant now) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(rules, "rules");
        Objects.requireNonNull(now, "now");
        if (rules.triggerSemantics() == TriggerSemantics.AUTO_ON_PUSH) {
            return new NeverTriggered();
        }
        var attempts = window == null ? 0 : window.attempts().getOrDefault(key, 0);
        if (attempts >= rules.attemptCeilingOrDefault()) {
            return new Unproven(attempts);
        }
        if (window != null && now.isBefore(window.resetAt())) {
            return new Refused(WINDOW_CLOSED, window.owner(), remainingSeconds(now, window.resetAt()));
        }
        return new Allowed(attempts + 1);
    }

    /**
     * Builds the metrics wait slice of a waited-out review-bot window.
     *
     * @param waitedFrom the instant the wait started
     * @param allowedAt  the instant the allowed trigger closed the wait
     * @return one slice of reason {@link WaitReason#REVIEW_BOT_WINDOW}, deliberate
     */
    public static PauseSlices.WaitSlice waitSlice(Instant waitedFrom, Instant allowedAt) {
        Objects.requireNonNull(waitedFrom, "waitedFrom");
        Objects.requireNonNull(allowedAt, "allowedAt");
        if (allowedAt.isBefore(waitedFrom)) {
            throw new IllegalArgumentException("an allowed trigger cannot precede the wait it closes");
        }
        return new PauseSlices.WaitSlice(WaitReason.REVIEW_BOT_WINDOW, true,
                Duration.between(waitedFrom, allowedAt).toMillis(), waitedFrom);
    }
}
