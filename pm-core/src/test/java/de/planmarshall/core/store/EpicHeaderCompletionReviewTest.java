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
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.EpicHeader.CompletionReview;
import de.planmarshall.core.store.EpicHeader.Verdict;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The completion review is a member of the epic header, recorded with its instant and verdict and carried through the
 * codec (Model Work § Epic Workflows; PM-WF-23).
 */
@EnableGeneratorController
@DisplayName("Epic header completion review")
class EpicHeaderCompletionReviewTest {

    /** The fixture file name; the codec names it in a refusal. */
    private static final Path FILE = Path.of("epic.json");

    private static Instant at() {
        return Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    }

    @Test
    @DisplayName("a complete review round-trips through the codec with its instant and verdict")
    void completeReviewRoundTrips() {
        var generated = CoreGenerators.epicHeaders().next();
        var review = new CompletionReview(at(), Verdict.COMPLETE);
        var header = generated.withCompletionReview(review);

        var document = EpicHeaderCodec.write(header);
        var read = EpicHeaderCodec.read(FILE, document);

        assertAll("the completion review",
                () -> assertEquals(review, read.completionReview(), "the review is read back unchanged"),
                () -> assertEquals(header, read, "the header is the record written"),
                () -> assertEquals(header.epicId(), read.epicId(), "the copy keeps the epic identity"),
                () -> assertNull(generated.completionReview(), "the generated header starts without a review"));
    }

    @Test
    @DisplayName("a continue review round-trips and is distinct from complete")
    void continueReviewRoundTrips() {
        var generated = CoreGenerators.epicHeaders().next();
        var review = new CompletionReview(at(), Verdict.CONTINUE);
        var header = generated.withCompletionReview(review);

        var read = EpicHeaderCodec.read(FILE, EpicHeaderCodec.write(header));

        assertAll("the continue review",
                () -> assertEquals(Verdict.CONTINUE, read.completionReview().verdict(),
                        "the verdict continue is read back"),
                () -> assertEquals("continue", Verdict.CONTINUE.wireName(),
                        "the verdict wire name is the schema literal"),
                () -> assertEquals("complete", Verdict.COMPLETE.wireName(),
                        "the complete wire name is the schema literal"));
    }

    @Test
    @DisplayName("a review needs its instant and verdict")
    void reviewRefusesMissingValues() {
        var instant = at();

        assertAll("the review's required values",
                () -> assertThrows(NullPointerException.class, () -> new CompletionReview(null, Verdict.COMPLETE),
                        "a review needs the instant it ran"),
                () -> assertThrows(NullPointerException.class, () -> new CompletionReview(instant, null),
                        "a review needs its verdict"));
    }

    @Test
    @DisplayName("the codec refuses a completion review document without its verdict")
    void codecRefusesMissingVerdict() {
        var generated = CoreGenerators.epicHeaders().next();
        var header = generated.withCompletionReview(new CompletionReview(at(), Verdict.COMPLETE));
        var document = new String(EpicHeaderCodec.write(header), UTF_8)
                .replace(",\"verdict\":\"complete\"", "");
        var bytes = document.getBytes(UTF_8);

        var refusal = assertThrows(StoreRefusal.class, () -> EpicHeaderCodec.read(FILE, bytes),
                "a completion review without verdict is refused");
        assertTrue(refusal.getMessage().contains("verdict"), "the refusal names the missing verdict");
    }
}
