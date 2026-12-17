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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import org.easymock.Capture;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.spi.ReviewBotWaitSlices;
import de.planmarshall.core.store.PauseSlices.WaitSlice;
import de.planmarshall.core.store.ReviewBotWindows.Allowed;
import de.planmarshall.core.store.ReviewBotWindows.AttemptKey;
import de.planmarshall.core.store.ReviewBotWindows.BotRules;
import de.planmarshall.core.store.ReviewBotWindows.Eta;
import de.planmarshall.core.store.ReviewBotWindows.NeverTriggered;
import de.planmarshall.core.store.ReviewBotWindows.Refused;
import de.planmarshall.core.store.ReviewBotWindows.TriggerSemantics;
import de.planmarshall.core.store.ReviewBotWindows.Unproven;
import de.planmarshall.core.store.ReviewBotWindows.WindowKey;

/**
 * The review-bot rate-window store: short transactions under the machine-store lock, the RESTART-resumed remainder
 * from the persisted reset instant, the contended claim's holder and remainder, the same-refusal no-restart rule, the
 * attempt ceiling per pull request, the {@code auto_on_push} refusal, the one wait slice handed to the port and the
 * strict codec.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Review-bot window store")
class ReviewBotWindowStoreTest {

    private static final Instant NOW = Instant.ofEpochSecond(
            Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    private static final String ORG = "org-" + identifier(3, 6);
    private static final String BOT = "bot-" + identifier(2, 5);
    private static final String REPO = "repo-" + identifier(3, 6) + "/" + identifier(2, 4);
    private static final int PR = Generators.integers(1, 999).next();
    private static final WindowKey KEY = new WindowKey(ORG, BOT);
    private static final AttemptKey ATTEMPT = new AttemptKey(REPO, PR, BOT);
    private static final String OWNER_A = "owner-a-" + identifier(2, 5);
    private static final String OWNER_B = "owner-b-" + identifier(2, 5);
    private static final String TRIGGER_1 = "trigger-1-" + identifier(2, 5);
    private static final String TRIGGER_2 = "trigger-2-" + identifier(2, 5);
    private static final BotRules COMMENT = new BotRules(TriggerSemantics.COMMENT_TRIGGER, null, null);

    private static String identifier(int min, int max) {
        return Generators.letterStrings(min, max).next().toLowerCase(Locale.ROOT);
    }

    @TempDir
    Path base;

    private RecordingLockManager locks;

    @BeforeEach
    void setUp() throws IOException {
        Files.createDirectories(base.resolve("state"));
        locks = new RecordingLockManager();
    }

    private ReviewBotWindowStore store(ReviewBotWaitSlices port) {
        return new ReviewBotWindowStore(base, locks, port);
    }

    private static ReviewBotWaitSlices silentPort() {
        ReviewBotWaitSlices port = createMock(ReviewBotWaitSlices.class);
        replay(port);
        return port;
    }

    private static String handoverId(Instant waitStartedAt) {
        return KEY.wireName() + "@" + waitStartedAt.toEpochMilli();
    }

    private static BotRules rules(@Nullable Long interval, @Nullable Integer ceiling) {
        return new BotRules(TriggerSemantics.COMMENT_TRIGGER, interval, ceiling);
    }

    @Test
    @DisplayName("a closed and reopened store resumes the remainder from the persisted reset_at")
    void reopenedStoreResumesTheRemainder() {
        var port = silentPort();
        var first = store(port);
        first.recordRefusal(KEY, OWNER_A, TRIGGER_1, COMMENT, Eta.parsed(NOW.plusSeconds(100)), NOW);
        var before = assertInstanceOf(Refused.class,
                first.requestTrigger(KEY, ATTEMPT, OWNER_B, COMMENT, NOW.plusSeconds(30)),
                "the first store refuses inside the window");
        var reopened = store(port);
        var after = assertInstanceOf(Refused.class,
                reopened.requestTrigger(KEY, ATTEMPT, OWNER_B, COMMENT, NOW.plusSeconds(60)),
                "the reopened store resumes the remainder");

        assertAll(
                () -> assertEquals(70, before.secondsRemaining(), "the first remainder is from reset_at"),
                () -> assertEquals(40, after.secondsRemaining(), "the reopened remainder is from reset_at"),
                () -> assertEquals(OWNER_A, after.holder(), "the holder is persisted and named"),
                () -> assertEquals(NOW.plusSeconds(100), reopened.snapshot().windows().get(KEY).resetAt(),
                        "the reset instant is persisted"),
                () -> verify(port));
    }

    @Test
    @DisplayName("a contended claim returns its reason, holder and seconds_remaining")
    void contendedClaimReturnsHolderAndRemainder() {
        var port = silentPort();
        var store = store(port);
        store.recordRefusal(KEY, OWNER_A, TRIGGER_1, COMMENT, Eta.parsed(NOW.plusSeconds(100)), NOW);

        var refused = assertInstanceOf(Refused.class,
                store.requestTrigger(KEY, ATTEMPT, OWNER_B, COMMENT, NOW.plusSeconds(20)),
                "the second owner contends for the closed window");

        assertAll(
                () -> assertEquals(ReviewBotWindows.WINDOW_CLOSED, refused.reason(), "the refusal reason is named"),
                () -> assertEquals(OWNER_A, refused.holder(), "the holder is the window owner"),
                () -> assertEquals(80, refused.secondsRemaining(), "the remainder is computed from reset_at"),
                () -> verify(port));
    }

    @Test
    @DisplayName("a waited-out window hands exactly one review_bot_window slice and an open wait hands none")
    void waitedOutWindowHandsExactlyOneSlice() {
        Capture<WaitSlice> captured = newCapture();
        ReviewBotWaitSlices port = createMock(ReviewBotWaitSlices.class);
        port.hand(eq(handoverId(NOW.plusSeconds(10))), capture(captured));
        expectLastCall().times(1);
        replay(port);
        var store = store(port);
        store.recordRefusal(KEY, OWNER_A, TRIGGER_1, COMMENT, Eta.parsed(NOW.plusSeconds(60)), NOW);

        var open = assertInstanceOf(Refused.class,
                store.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW.plusSeconds(10)),
                "the trigger inside the window is refused");
        var allowed = assertInstanceOf(Allowed.class,
                store.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW.plusSeconds(60)),
                "the trigger at reset_at is allowed");
        var again = assertInstanceOf(Allowed.class,
                store.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW.plusSeconds(70)),
                "a later trigger is allowed again");
        var expected = new WaitSlice(WaitReason.REVIEW_BOT_WINDOW, true, 50_000, NOW.plusSeconds(10));

        assertAll(
                () -> assertEquals(50, open.secondsRemaining(), "the open wait refuses without a slice"),
                () -> assertEquals(1, allowed.attempt(), "the allowed trigger counts one attempt"),
                () -> assertEquals(2, again.attempt(), "the later trigger counts another attempt"),
                () -> assertEquals(expected, captured.getValue(), "one review_bot_window slice is handed"),
                () -> verify(port));
    }

    @Test
    @DisplayName("an open wait hands no slice to the port")
    void openWaitHandsNone() {
        var port = silentPort();
        var store = store(port);
        store.recordRefusal(KEY, OWNER_A, TRIGGER_1, COMMENT, Eta.parsed(NOW.plusSeconds(60)), NOW);

        assertInstanceOf(Refused.class, store.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW.plusSeconds(10)),
                "the trigger is refused inside the window");

        verify(port);
    }

    @Test
    @DisplayName("re-reading the same refusal never restarts a window already waited out")
    void sameRefusalDoesNotRestartAWaitedOutWindow() {
        var port = silentPort();
        var store = store(port);
        store.recordRefusal(KEY, OWNER_A, TRIGGER_1, COMMENT, Eta.parsed(NOW.plusSeconds(60)), NOW);
        store.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW.plusSeconds(60));

        var reread = store.recordRefusal(KEY, OWNER_B, TRIGGER_1, rules(600L, null),
                Eta.parsed(NOW.plusSeconds(160)), NOW.plusSeconds(100));
        var window = store.snapshot().windows().get(KEY);

        assertAll(
                () -> assertEquals(NOW.plusSeconds(60), reread.resetAt(), "the old reset instant is kept"),
                () -> assertNull(reread.marker(), "a re-read records no marker"),
                () -> assertEquals(NOW.plusSeconds(60), window.resetAt(), "the window was not restarted"),
                () -> assertEquals(NOW, window.claimedAt(), "the claim instant is unchanged"),
                () -> assertEquals(OWNER_A, window.owner(), "the owner is unchanged"),
                () -> verify(port));
    }

    @Test
    @DisplayName("re-reading an earlier refusal after a newer one never restarts the window")
    void earlierRefusalReplayDoesNotRestartWindow() {
        var port = silentPort();
        var store = store(port);
        var first = store.recordRefusal(KEY, OWNER_A, TRIGGER_1, COMMENT, Eta.none(), NOW);
        var second = store.recordRefusal(KEY, OWNER_A, TRIGGER_2, COMMENT, Eta.none(), NOW.plusSeconds(1));
        assertInstanceOf(Allowed.class,
                store.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW.plusSeconds(3601)),
                "the second window is waited out");

        var replay = store.recordRefusal(KEY, OWNER_A, TRIGGER_1, COMMENT, Eta.none(), NOW.plusSeconds(3602));
        var window = store.snapshot().windows().get(KEY);
        var next = assertInstanceOf(Allowed.class,
                store.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW.plusSeconds(3602)),
                "the trigger after the replay is still allowed");

        assertAll(
                () -> assertEquals(first.resetAt(), replay.resetAt(),
                        "the earlier refusal returns its original reset decision"),
                () -> assertEquals(second.resetAt(), window.resetAt(),
                        "an earlier refusal leaves the window unchanged"),
                () -> assertEquals(TRIGGER_2, window.answersTriggerId(),
                        "the latest answered trigger is unchanged"),
                () -> assertEquals(2, next.attempt(), "the replay adds no attempt and the trigger counts one"),
                () -> verify(port));
    }

    @Test
    @DisplayName("a new refusal updates the window and keeps the attempt counters")
    void newRefusalKeepsAttempts() {
        var port = silentPort();
        var store = store(port);
        store.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW);
        store.recordRefusal(KEY, OWNER_A, TRIGGER_2, COMMENT, Eta.parsed(NOW.plusSeconds(30)), NOW.plusSeconds(1));
        var window = store.snapshot().windows().get(KEY);

        assertAll(
                () -> assertEquals(NOW.plusSeconds(30), window.resetAt(), "the new refusal sets the reset instant"),
                () -> assertEquals(TRIGGER_2, window.answersTriggerId(), "the answered trigger is updated"),
                () -> assertEquals(1, window.attempts().get(ATTEMPT), "the attempt counter survives the refusal"),
                () -> verify(port));
    }

    @Test
    @DisplayName("a closed and reopened store hands the open wait slice once with its original start")
    void reopenedStoreHandsTheOpenWaitOnce() {
        Capture<WaitSlice> captured = newCapture();
        ReviewBotWaitSlices port = createMock(ReviewBotWaitSlices.class);
        port.hand(eq(handoverId(NOW.plusSeconds(10))), capture(captured));
        expectLastCall().times(1);
        replay(port);
        var first = store(port);
        first.recordRefusal(KEY, OWNER_A, TRIGGER_1, COMMENT, Eta.parsed(NOW.plusSeconds(60)), NOW);
        assertInstanceOf(Refused.class,
                first.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW.plusSeconds(10)),
                "the wait opens on the refused trigger");
        var reopened = store(port);
        assertInstanceOf(Allowed.class,
                reopened.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW.plusSeconds(60)),
                "the reopened store allows at reset_at");
        assertInstanceOf(Allowed.class,
                reopened.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW.plusSeconds(70)),
                "a later trigger hands no second slice");

        assertAll(
                () -> assertEquals(new WaitSlice(WaitReason.REVIEW_BOT_WINDOW, true, 50_000,
                        NOW.plusSeconds(10)), captured.getValue(), "the wait keeps its original start"),
                () -> verify(port));
    }

    @Test
    @DisplayName("the attempt ceiling resolves the bot unproven and keeps another pull request separate")
    void attemptCeilingPerPullRequest() {
        var port = silentPort();
        var store = store(port);
        var limited = rules(null, 2);
        var otherPr = new AttemptKey(REPO, PR + 1, BOT);

        var first = assertInstanceOf(Allowed.class,
                store.requestTrigger(KEY, ATTEMPT, OWNER_A, limited, NOW), "the first trigger is allowed");
        var second = assertInstanceOf(Allowed.class,
                store.requestTrigger(KEY, ATTEMPT, OWNER_A, limited, NOW.plusSeconds(1)),
                "the second trigger is allowed");
        var unproven = assertInstanceOf(Unproven.class,
                store.requestTrigger(KEY, ATTEMPT, OWNER_A, limited, NOW.plusSeconds(2)),
                "the third trigger is at the ceiling");
        var other = assertInstanceOf(Allowed.class,
                store.requestTrigger(KEY, otherPr, OWNER_A, limited, NOW.plusSeconds(2)),
                "another pull request is counted separately");

        assertAll(
                () -> assertEquals(1, first.attempt(), "the first attempt is counted"),
                () -> assertEquals(2, second.attempt(), "the second attempt is counted"),
                () -> assertEquals(ReviewBotWindows.UNPROVEN, unproven.reason(), "the bot resolves unproven"),
                () -> assertEquals(2, unproven.attempts(), "the ceiling count is reported"),
                () -> assertEquals(1, other.attempt(), "the other pull request starts at one"),
                () -> assertEquals(1, store.snapshot().windows().get(KEY).attempts().get(otherPr),
                        "the other pull request's attempt is persisted"),
                () -> verify(port));
    }

    @Test
    @DisplayName("an auto_on_push bot is never triggered and writes nothing")
    void autoOnPushIsNeverTriggered() {
        var port = silentPort();
        var store = store(port);
        var rules = new BotRules(TriggerSemantics.AUTO_ON_PUSH, 600L, null);

        var decision = assertInstanceOf(NeverTriggered.class,
                store.requestTrigger(KEY, ATTEMPT, OWNER_A, rules, NOW), "auto_on_push is never triggered");

        assertAll(
                () -> assertEquals(ReviewBotWindows.AUTO_ON_PUSH, decision.reason(), "the reason is auto_on_push"),
                () -> assertTrue(store.snapshot().windows().isEmpty(), "nothing was written to the store"),
                () -> verify(port));
    }

    @Test
    @DisplayName("an unparsed ETA is recorded and read back with its marker and reset_at, and a replay returns it")
    void unparsedEtaIsRecorded() {
        var port = silentPort();
        var store = store(port);
        var interval = Generators.longs(60L, 600L).next();
        var replayInterval = Generators.longs(601L, 1_200L).next();
        var replayOffset = Generators.longs(1L, 60L).next();
        var parsedOffset = Generators.longs(10_000L, 20_000L).next();
        var fallback = NOW.plusSeconds(interval);

        var decision = store.recordRefusal(KEY, OWNER_A, TRIGGER_1, rules(interval, null), Eta.unparsed(), NOW);
        var reopened = store(port);
        var stored = reopened.snapshot().windows().get(KEY);
        var replay = reopened.recordRefusal(KEY, OWNER_A, TRIGGER_1, rules(replayInterval, null),
                Eta.parsed(NOW.plusSeconds(parsedOffset)), NOW.plusSeconds(replayOffset));

        assertAll(
                () -> assertEquals(ReviewBotWindows.ETA_UNPARSED, decision.marker(), "eta_unparsed is recorded"),
                () -> assertEquals(fallback, decision.resetAt(), "the interval is the fallback"),
                () -> assertEquals(fallback, stored.resetAt(),
                        "the fallback reset instant is persisted"),
                () -> assertEquals(ReviewBotWindows.ETA_UNPARSED,
                        stored.processedRefusals().get(TRIGGER_1).marker(),
                        "the eta_unparsed marker is persisted with the refusal"),
                () -> assertEquals(fallback, stored.processedRefusals().get(TRIGGER_1).resetAt(),
                        "the reset_at is persisted with the refusal"),
                () -> assertEquals(ReviewBotWindows.ETA_UNPARSED, replay.marker(),
                        "the replay returns the stored marker"),
                () -> assertEquals(fallback, replay.resetAt(),
                        "the replay returns the stored reset_at"),
                () -> verify(port));
    }

    @Test
    @DisplayName("a throwing port keeps the open wait and the next allowed trigger hands it once")
    void throwingPortKeepsTheOpenWait() {
        Capture<WaitSlice> captured = newCapture();
        ReviewBotWaitSlices port = createMock(ReviewBotWaitSlices.class);
        port.hand(eq(handoverId(NOW.plusSeconds(10))), anyObject(WaitSlice.class));
        expectLastCall().andThrow(new IllegalStateException("port down"));
        port.hand(eq(handoverId(NOW.plusSeconds(10))), capture(captured));
        expectLastCall().times(1);
        replay(port);
        var store = store(port);
        store.recordRefusal(KEY, OWNER_A, TRIGGER_1, COMMENT, Eta.parsed(NOW.plusSeconds(60)), NOW);
        assertInstanceOf(Refused.class,
                store.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW.plusSeconds(10)),
                "the wait opens on the refused trigger");

        assertThrows(IllegalStateException.class,
                () -> store.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW.plusSeconds(60)),
                "the port failure propagates without clearing the wait");
        var persistedWait = store.snapshot().windows().get(KEY).waitStartedAt();
        assertInstanceOf(Allowed.class,
                store.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW.plusSeconds(70)),
                "the retry allows the trigger and hands the slice");

        assertAll(
                () -> assertEquals(NOW.plusSeconds(10), persistedWait, "the open wait survives the port failure"),
                () -> assertEquals(new WaitSlice(WaitReason.REVIEW_BOT_WINDOW, true, 50_000,
                        NOW.plusSeconds(10)), captured.getValue(), "the retry hands the wait once"),
                () -> verify(port));
    }

    @Test
    @DisplayName("a new refusal during an open wait keeps the wait start")
    void newRefusalKeepsTheOpenWaitStart() {
        Capture<WaitSlice> captured = newCapture();
        ReviewBotWaitSlices port = createMock(ReviewBotWaitSlices.class);
        port.hand(eq(handoverId(NOW.plusSeconds(10))), capture(captured));
        expectLastCall().times(1);
        replay(port);
        var store = store(port);
        store.recordRefusal(KEY, OWNER_A, TRIGGER_1, COMMENT, Eta.parsed(NOW.plusSeconds(60)), NOW);
        assertInstanceOf(Refused.class,
                store.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW.plusSeconds(10)),
                "the first wait opens on the refused trigger");
        store.recordRefusal(KEY, OWNER_A, TRIGGER_2, COMMENT, Eta.parsed(NOW.plusSeconds(120)),
                NOW.plusSeconds(20));
        assertInstanceOf(Allowed.class,
                store.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW.plusSeconds(120)),
                "the trigger is allowed at the new reset instant");

        assertAll(
                () -> assertEquals(new WaitSlice(WaitReason.REVIEW_BOT_WINDOW, true, 110_000,
                        NOW.plusSeconds(10)), captured.getValue(), "the wait keeps its original start"),
                () -> verify(port));
    }

    @Test
    @DisplayName("the codec round-trips the document and refuses an undeclared member")
    void codecIsStrict() {
        var port = silentPort();
        var store = store(port);
        store.recordRefusal(KEY, OWNER_A, TRIGGER_1, COMMENT, Eta.parsed(NOW.plusSeconds(60)), NOW);
        store.requestTrigger(KEY, ATTEMPT, OWNER_A, COMMENT, NOW.plusSeconds(61));
        var document = store.snapshot();
        var bytes = ReviewBotWindowCodec.write(document);
        var tampered = new String(bytes, UTF_8).replace("\"format_version\":1",
                "\"format_version\":1,\"extra\":1");
        var attemptKey = ATTEMPT.wireName();
        var duplicateKey = REPO + "#0" + PR + "#" + BOT;
        var duplicate = new String(bytes, UTF_8).replace("\"" + attemptKey + "\":1",
                "\"" + attemptKey + "\":1,\"" + duplicateKey + "\":0");

        assertAll(
                () -> assertEquals(document, ReviewBotWindowCodec.read(store.store(), bytes),
                        "the document round-trips through the strict codec"),
                () -> assertEquals(document.windows().get(KEY).attempts(),
                        Map.of(ATTEMPT, 1), "the attempt is in the written document"),
                () -> assertThrows(StoreRefusal.class,
                        () -> ReviewBotWindowCodec.read(store.store(), tampered.getBytes(UTF_8)),
                        "an undeclared member is refused by the codec"),
                () -> assertThrows(StoreRefusal.class,
                        () -> ReviewBotWindowCodec.read(store.store(), duplicate.getBytes(UTF_8)),
                        "a duplicate parsed attempt key is refused"),
                () -> verify(port));
    }
}
