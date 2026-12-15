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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.config.CompiledDefaults;
import de.planmarshall.core.store.ReviewBotWindows.AttemptKey;
import de.planmarshall.core.store.ReviewBotWindows.BotRules;
import de.planmarshall.core.store.ReviewBotWindows.Eta;
import de.planmarshall.core.store.ReviewBotWindows.NeverTriggered;
import de.planmarshall.core.store.ReviewBotWindows.Refused;
import de.planmarshall.core.store.ReviewBotWindows.TriggerSemantics;
import de.planmarshall.core.store.ReviewBotWindows.Unproven;
import de.planmarshall.core.store.ReviewBotWindows.Window;
import de.planmarshall.core.store.ReviewBotWindows.WindowKey;

/**
 * The pure decisions of the review-bot rate windows: the floor read from {@link CompiledDefaults}, the ETA
 * precedence, the unparsed-ETA fallback, the closed-window refusal and reset-time allow, the attempt ceiling and the
 * {@code auto_on_push} rule.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Review-bot windows")
class ReviewBotWindowsTest {

    private static final Instant CLAIMED = Instant.ofEpochSecond(
            Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    private static final String ORG = "org-" + identifier(3, 6);
    private static final String BOT = "bot-" + identifier(2, 5);
    private static final String REPO = "repo-" + identifier(3, 6) + "/" + identifier(2, 4);
    private static final int PR = Generators.integers(1, 999).next();
    private static final WindowKey KEY = new WindowKey(ORG, BOT);
    private static final AttemptKey ATTEMPT = new AttemptKey(REPO, PR, BOT);
    private static final String OWNER = "owner-" + identifier(2, 5);
    private static final String TRIGGER = "trigger-" + identifier(2, 5);
    private static final BotRules COMMENT_NO_INTERVAL = rules(null, null);

    private static String identifier(int min, int max) {
        return Generators.letterStrings(min, max).next().toLowerCase(Locale.ROOT);
    }

    private static BotRules rules(@Nullable Long interval, @Nullable Integer ceiling) {
        return new BotRules(TriggerSemantics.COMMENT_TRIGGER, interval, ceiling);
    }

    private static Window window(Instant claimedAt, Instant resetAt, Map<AttemptKey, Integer> attempts) {
        return Window.builder().owner(OWNER).claimedAt(claimedAt).resetAt(resetAt).attempts(attempts)
                .answersTriggerId(TRIGGER).processedRefusals(Map.of()).build();
    }

    @Test
    @DisplayName("the published parsed ETA beats the interval and the floor")
    void parsedEtaBeatsIntervalAndFloor() {
        var eta = CLAIMED.plusSeconds(30);
        var withInterval = rules(600L, null);

        var fromEta = ReviewBotWindows.resetAt(CLAIMED, withInterval, Eta.parsed(eta));
        var fromFloor = ReviewBotWindows.resetAt(CLAIMED, COMMENT_NO_INTERVAL, Eta.parsed(eta));

        assertAll(
                () -> assertEquals(eta, fromEta.resetAt(), "the parsed ETA is the reset instant"),
                () -> assertEquals(eta, fromFloor.resetAt(), "the ETA beats the floor as well"),
                () -> assertFalse(fromEta.etaUnparsed(), "a parsed ETA records no marker"));
    }

    @Test
    @DisplayName("without an ETA the interval applies, and without an interval the compiled floor")
    void intervalThenFloor() {
        var interval = rules(600L, null);

        var fromInterval = ReviewBotWindows.resetAt(CLAIMED, interval, Eta.none());
        var fromFloor = ReviewBotWindows.resetAt(CLAIMED, COMMENT_NO_INTERVAL, Eta.none());

        assertAll(
                () -> assertEquals(CLAIMED.plusSeconds(600), fromInterval.resetAt(), "claimed_at plus the interval"),
                () -> assertEquals(CompiledDefaults.REVIEW_RATE_WINDOW_FLOOR_SECONDS,
                        ReviewBotWindows.compiledFloorSeconds(), "the floor is the compiled default"),
                () -> assertEquals(CLAIMED.plusSeconds(3600), fromFloor.resetAt(),
                        "the compiled floor is 3600 without an interval"));
    }

    @Test
    @DisplayName("a detected but unparsed ETA records eta_unparsed and falls back to the interval")
    void unparsedEtaRecordsMarkerAndFallsBack() {
        var withInterval = rules(600L, null);

        var decision = ReviewBotWindows.resetAt(CLAIMED, withInterval, Eta.unparsed());
        var floor = ReviewBotWindows.resetAt(CLAIMED, COMMENT_NO_INTERVAL, Eta.unparsed());

        assertAll(
                () -> assertTrue(decision.etaUnparsed(), "the marker is recorded"),
                () -> assertEquals(ReviewBotWindows.ETA_UNPARSED, decision.marker(), "the marker is eta_unparsed"),
                () -> assertEquals(CLAIMED.plusSeconds(600), decision.resetAt(), "the interval is the fallback"),
                () -> assertEquals(CLAIMED.plusSeconds(3600), floor.resetAt(), "the floor is the second fallback"));
    }

    @Test
    @DisplayName("a trigger is refused inside a closed window and allowed at reset_at")
    void triggerRefusedInsideWindowAndAllowedAtReset() {
        var resetAt = CLAIMED.plusSeconds(90);
        var window = window(CLAIMED, resetAt, Map.of());

        var refused = assertInstanceOf(Refused.class,
                ReviewBotWindows.decideTrigger(window, ATTEMPT, COMMENT_NO_INTERVAL, CLAIMED.plusSeconds(30)),
                "inside the closed window the trigger is refused");
        var allowed = assertInstanceOf(ReviewBotWindows.Allowed.class,
                ReviewBotWindows.decideTrigger(window, ATTEMPT, COMMENT_NO_INTERVAL, resetAt),
                "at the reset instant the trigger is allowed");

        assertAll(
                () -> assertEquals(ReviewBotWindows.WINDOW_CLOSED, refused.reason(), "the refusal reason is named"),
                () -> assertEquals(OWNER, refused.holder(), "the refusal names the holder"),
                () -> assertEquals(60, refused.secondsRemaining(), "the remainder is computed from reset_at"),
                () -> assertEquals(1, allowed.attempt(), "the allowed trigger counts as the first attempt"));
    }

    @Test
    @DisplayName("the attempt ceiling stops triggers per pull request and keeps other pull requests separate")
    void attemptCeilingPerPullRequest() {
        var limited = rules(null, 2);
        var window = window(CLAIMED, CLAIMED, Map.of(ATTEMPT, 2));
        var otherPr = new AttemptKey(REPO, PR + 1, BOT);

        var unproven = assertInstanceOf(Unproven.class,
                ReviewBotWindows.decideTrigger(window, ATTEMPT, limited, CLAIMED.plusSeconds(1)),
                "at the ceiling the bot is unproven");
        var other = assertInstanceOf(ReviewBotWindows.Allowed.class,
                ReviewBotWindows.decideTrigger(window, otherPr, limited, CLAIMED.plusSeconds(1)),
                "another pull request has its own attempts");

        assertAll(
                () -> assertEquals(2, unproven.attempts(), "the ceiling attempt count is reported"),
                () -> assertEquals(ReviewBotWindows.UNPROVEN, unproven.reason(), "the reason is unproven"),
                () -> assertEquals(1, other.attempt(), "the other pull request starts at one"),
                () -> assertEquals(6, COMMENT_NO_INTERVAL.attemptCeilingOrDefault(),
                        "the compiled default ceiling is 6"));
    }

    @Test
    @DisplayName("an auto_on_push bot is never allowed a trigger")
    void autoOnPushNeverTriggered() {
        var rules = new BotRules(TriggerSemantics.AUTO_ON_PUSH, 600L, null);

        var decision = assertInstanceOf(NeverTriggered.class,
                ReviewBotWindows.decideTrigger(window(CLAIMED, CLAIMED.plusSeconds(60), Map.of()), ATTEMPT,
                        rules, CLAIMED),
                "auto_on_push is never triggered");

        assertEquals(ReviewBotWindows.AUTO_ON_PUSH, decision.reason(), "the reason is auto_on_push");
    }

    @Test
    @DisplayName("a closed wait is sliced as one deliberate review_bot_window slice")
    void waitSliceIsTheOneWaitRow() {
        var refusedAt = CLAIMED.plusSeconds(10);
        var allowedAt = CLAIMED.plusSeconds(60);

        var slice = ReviewBotWindows.waitSlice(refusedAt, allowedAt);

        assertAll(
                () -> assertEquals(WaitReason.REVIEW_BOT_WINDOW, slice.waitReason(), "the slice reason is the wait"),
                () -> assertTrue(slice.deliberate(), "the slice is deliberate"),
                () -> assertEquals(50_000, slice.durationMs(), "the duration is the waited span"),
                () -> assertEquals(refusedAt, slice.startedAt(), "the slice starts at the refusal"));
    }

    @Test
    @DisplayName("a positive sub-millisecond remainder rounds up to one second")
    void remainingSecondsRoundsPositiveSubMillisecondRemainder() {
        assertAll(
                () -> assertEquals(1, ReviewBotWindows.remainingSeconds(CLAIMED, CLAIMED.plusNanos(1)),
                        "sub-second remainder rounds up to one"),
                () -> assertEquals(2, ReviewBotWindows.remainingSeconds(CLAIMED, CLAIMED.plusSeconds(1).plusNanos(1)),
                        "one second and a nanosecond rounds up"),
                () -> assertEquals(0, ReviewBotWindows.remainingSeconds(CLAIMED, CLAIMED),
                        "an expired remainder is zero"));
    }

    @Test
    @DisplayName("the store sources hold no copy of the floor 3600")
    void storeHoldsNoOwnFloorCopy() throws Exception {
        var sources = List.of(
                Path.of("src/main/java/de/planmarshall/core/store/ReviewBotWindows.java"),
                Path.of("src/main/java/de/planmarshall/core/store/ReviewBotWindowStore.java"),
                Path.of("src/main/java/de/planmarshall/core/store/ReviewBotWindowCodec.java"));
        var floorLiteral = Pattern.compile("(?i)3[_,]?600");
        for (var source : sources) {
            var text = Files.readString(source);
            assertFalse(floorLiteral.matcher(text).find(), "store source holds no floor copy");
        }
        var declaration = Pattern.compile("REVIEW_RATE_WINDOW_FLOOR_SECONDS\\s*=");
        long declarations;
        try (var paths = Files.walk(Path.of(".."), 12)) {
            declarations = paths.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> path.toString().contains("/src/main/"))
                    .filter(path -> {
                        try {
                            return declaration.matcher(Files.readString(path)).find();
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    }).count();
        }
        assertEquals(1L, declarations, "Only CompiledDefaults declares the floor constant");
        assertEquals(CompiledDefaults.REVIEW_RATE_WINDOW_FLOOR_SECONDS, ReviewBotWindows.compiledFloorSeconds(),
                "The floor is read from CompiledDefaults");
    }

    @Test
    @DisplayName("the registry bounds and key grammars are validated")
    void boundsAndKeys() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> rules(0L, null),
                        "an interval below one is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> rules(86_401L, null),
                        "an interval above the maximum is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> rules(null, 13),
                        "a ceiling above the maximum is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new WindowKey("bad/org", BOT),
                        "a malformed window key is refused"),
                () -> assertEquals(KEY, WindowKey.parse(KEY.wireName()).orElseThrow(), "the window key parses"),
                () -> assertEquals(ATTEMPT, AttemptKey.parse(ATTEMPT.wireName()).orElseThrow(),
                        "the attempt key parses"),
                () -> assertTrue(AttemptKey.parse("not-a-key").isEmpty(), "an invalid attempt key is empty"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Eta(false, CLAIMED),
                        "an undetected ETA cannot carry a parsed instant"));
    }
}
