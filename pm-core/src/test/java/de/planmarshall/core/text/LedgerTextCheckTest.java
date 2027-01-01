/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.text;

import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.DecompositionDraft;
import de.planmarshall.core.store.DecompositionDraft.Run;
import de.planmarshall.core.store.DecompositionDraftStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.RecordingLockManager;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The ledger text check beside {@link HiddenCharacters} (Model Work § Epic Coordination, No hidden character in the
 * ledger; PM-WATCH-DISP-73): every hidden-character class is refused with {@code invalid_link_args}, detail code
 * {@code hidden_characters}, the field and the position; an emoji sequence holding {@code U+FE0F} or {@code U+200D}
 * is refused and an ASCII escape is accepted as the controls; and the writer of the epic's decomposition draft writes
 * nothing when it refuses.
 */
@EnableGeneratorController
@DisplayName("The ledger text check")
class LedgerTextCheckTest {

    @ParameterizedTest
    @EnumSource(HiddenCharacters.Kind.class)
    @DisplayName("every class of the hidden-character table is refused with its field and position")
    void everyHiddenClassIsRefused(HiddenCharacters.Kind kind) {
        var hidden = representativeOf(kind);
        var text = "ab" + hidden + "cd";

        var refusal = LedgerTextCheck.check("rows.done_when", text).orElseThrow();

        assertAll("The refusal names the occurrence",
                () -> assertEquals(LedgerTextCheck.INVALID_LINK_ARGS, refusal.code(),
                        "The refusal carries invalid_link_args"),
                () -> assertEquals(LedgerTextCheck.HIDDEN_CHARACTERS, refusal.detail(),
                        "The detail code names hidden_characters"),
                () -> assertEquals("rows.done_when", refusal.field(), "The field is the one checked"),
                () -> assertEquals(2, refusal.position(), "The position is the hidden character's"));
    }

    private static String representativeOf(HiddenCharacters.Kind kind) {
        return switch (kind) {
            case TAG_BLOCK -> "\uDB40\uDC41";
            case VARIATION_SELECTOR -> "\uFE0F";
            case FORMAT -> "\u200B";
            case PRIVATE_USE -> "\uE000";
            case UNASSIGNED -> "\u0378";
            case CONTROL -> "\u0007";
            case LONE_SURROGATE -> "\uD800";
            case ANSI_SEQUENCE -> "\u001B[31m";
        };
    }

    @Test
    @DisplayName("a clean text carries no refusal and is returned unchanged")
    void cleanTextCarriesNoRefusal() {
        var text = CoreGenerators.lowerCaseWords(4, 20).next() + " with spaces";

        assertAll("A clean text passes",
                () -> assertTrue(LedgerTextCheck.check("instruction", text).isEmpty(),
                        "The clean text carries no refusal"),
                () -> assertEquals(text, LedgerTextCheck.requireClean("instruction", text),
                        "The clean text is returned unchanged"));
    }

    @Test
    @DisplayName("a refusing writer throws with the field and position and writes nothing")
    void refusingWriterThrowsTheRefusalMessage() {
        var text = "ab\u200Bcd";

        var thrown = assertThrows(IllegalArgumentException.class,
                () -> LedgerTextCheck.requireClean("rows.done_when", text), "The hidden text is refused");

        assertAll("The thrown message names the refusal",
                () -> assertTrue(thrown.getMessage().contains("hidden_characters"),
                        "The message names hidden characters"),
                () -> assertTrue(thrown.getMessage().contains("rows.done_when"), "The message names the field"),
                () -> assertTrue(thrown.getMessage().contains("2"), "The message names the position"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"smile \uD83D\uDE00\uFE0F", "family \uD83D\uDC68\u200D\uD83D\uDC69", "a\uFE0F"})
    @DisplayName("an emoji sequence holding U+FE0F or U+200D is refused like every hidden character")
    void emojiSequenceIsRefused(String text) {
        var refusal = LedgerTextCheck.check("instruction", text).orElseThrow();

        assertAll("The emoji hidden character is refused",
                () -> assertEquals(LedgerTextCheck.HIDDEN_CHARACTERS, refusal.detail(),
                        "the emoji sequence is refused as hidden characters"),
                () -> assertTrue(refusal.position() > 0, "the emoji sequence position is named"));
    }

    @Test
    @DisplayName("ordinary text and an ASCII escape spelling are accepted")
    void ordinaryTextAndEscapeAreAccepted() {
        var umlauts = "text with \u00E4\u00F6\u00FC";
        var escaped = "String s = \"\\u200D\";";

        assertAll("The controls are accepted",
                () -> assertTrue(LedgerTextCheck.check("instruction", umlauts).isEmpty(),
                        "the text with umlauts carries no refusal"),
                () -> assertEquals(umlauts, LedgerTextCheck.requireClean("instruction", umlauts),
                        "the text with umlauts is returned unchanged"),
                () -> assertTrue(LedgerTextCheck.check("instruction", escaped).isEmpty(),
                        "the ASCII escape spelling is no hidden character"));
    }

    @Test
    @DisplayName("a hidden character refused by the draft writer leaves no draft file")
    void draftWriterWritesNothingWhenRefused(@TempDir Path base) {
        var baseTime = Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
        var clock = Clock.fixed(baseTime, ZoneOffset.UTC);
        var scope = JournalScope.epic(base, CoreGenerators.lowerCaseWords(4, 12).next(),
                "epic-" + CoreGenerators.lowerCaseWords(4, 12).next());
        AuditSink auditSink = createNiceMock(AuditSink.class);
        replay(auditSink);
        var store = new DecompositionDraftStore(scope, new RecordingLockManager(), auditSink, clock);
        var draft = DecompositionDraft.builder()
                .formatVersion(DecompositionDraft.FORMAT_VERSION)
                .revision(0L)
                .run(Run.FIRST)
                .instruction("bad \u200B text")
                .intent(CoreGenerators.epicIntents().next())
                .rows(List.of())
                .sections(Map.of())
                .workstreams(List.of())
                .dropped(List.of())
                .operatorDropped(List.of())
                .updatedAt(baseTime)
                .build();

        var thrown = assertThrows(IllegalArgumentException.class, () -> store.write(draft, 0L),
                "The hidden text is refused by the writer");

        assertAll("Nothing is written by the refusing writer",
                () -> assertTrue(thrown.getMessage().contains("hidden_characters"),
                        "The message names hidden characters"),
                () -> assertFalse(Files.exists(store.store()), "The draft file was not written"));
    }
}
