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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.findings.ReviewBotRemedy.FullReviewRemedy;
import de.planmarshall.core.findings.ReviewBotRemedy.Refused;

/**
 * The {@code full} verb's remedy over the review-bot records (Phase Workflows § Refusals &amp; Rate Windows, item 11;
 * Domain Extensions § Review Bots): the shipped {@code coderabbit} record's full verb as the no-new-commits remedy and
 * never otherwise, and a bot without a {@code full} verb refused with mode {@code no_unreviewed_commit}.
 */
@EnableGeneratorController
@DisplayName("Review-bot full-verb remedy")
class ReviewBotRemedyTest {

    @Test
    @DisplayName("the coderabbit record's full verb is the no-new-commits remedy")
    void coderabbitFullVerbIsTheRemedy(@TempDir Path base) {
        var catalogue = ReviewBotCatalogue.load(base, null, null, null);

        var resolution = ReviewBotRemedy.noNewCommitsRemedy(catalogue, "coderabbit");

        var remedy = assertInstanceOf(FullReviewRemedy.class, resolution,
                "coderabbit declares a full trigger verb");
        assertAll("Coderabbit remedy",
                () -> assertEquals("@coderabbitai full review", remedy.trigger(),
                        "the remedy is the declared full verb"),
                () -> assertEquals("coderabbit", remedy.botKind(), "the remedy names the bot kind"),
                () -> assertNotEquals("@coderabbitai review", remedy.trigger(), "the incremental trigger is never chosen as the full remedy"));
    }

    @Test
    @DisplayName("sourcery has no full verb and resolves refused with no_unreviewed_commit")
    void sourceryHasNoFullVerb(@TempDir Path base) {
        var catalogue = ReviewBotCatalogue.load(base, null, null, null);

        var resolution = ReviewBotRemedy.noNewCommitsRemedy(catalogue, "sourcery");

        var refused = assertInstanceOf(Refused.class, resolution, "sourcery has no full trigger verb");
        assertAll("Sourcery refusal",
                () -> assertEquals("no_unreviewed_commit", refused.mode(),
                        "the refusal mode is no_unreviewed_commit"),
                () -> assertEquals(ReviewBotRemedy.NO_UNREVIEWED_COMMIT, refused.mode(),
                        "the constant names the refusal mode"));
    }

    @Test
    @DisplayName("a record with only an incremental verb and no full verb is refused, never handed a trigger")
    void onlyIncrementalVerbIsRefused(@TempDir Path base) throws Exception {
        var botKind = Generators.letterStrings(4, 10).next().toLowerCase(Locale.ROOT);
        var recordJson = """
                {"bot_kind":"%s","implementation":"pr-comment-bot","author_login":"%s-bot",
                 "trigger_token":"@%s review","trigger_verbs":{"incremental":"@%s review"},
                 "publish_shapes":["pr_review"],"participation_evidence":["pr_review"],
                 "participation_requires_update":false,"reviewed_sha_carrier":"structured",
                 "rate_limit_class":"unknown"}
                """.formatted(botKind, botKind, botKind, botKind);
        var directory = Files.createDirectories(base.resolve("catalogues"));
        Files.writeString(directory.resolve("review-bots.json"),
                "{\"format_version\":1,\"revision\":1,\"records\":[" + recordJson + "]}", StandardCharsets.UTF_8);
        var catalogue = ReviewBotCatalogue.load(base, null, null, null);

        var resolution = ReviewBotRemedy.noNewCommitsRemedy(catalogue, botKind);

        assertInstanceOf(Refused.class, resolution, "a record with only an incremental verb has no full remedy");
        assertEquals("no_unreviewed_commit", ((Refused) resolution).mode(),
                "the bot without a full verb resolves no_unreviewed_commit");
    }

    @Test
    @DisplayName("an auto_on_push override with a stored full verb is refused no_unreviewed_commit")
    void autoOnPushRefusesTriggerRemedy(@TempDir Path base) throws Exception {
        var directory = Files.createDirectories(base.resolve("catalogues"));
        Files.writeString(directory.resolve("review-bots.json"),
                "{\"format_version\":1,\"revision\":1,\"records\":[{\"bot_kind\":\"coderabbit\","
                        + "\"trigger_semantics\":\"auto_on_push\"}]}",
                StandardCharsets.UTF_8);
        var catalogue = ReviewBotCatalogue.load(base, null, null, null);

        var resolution = ReviewBotRemedy.noNewCommitsRemedy(catalogue, "coderabbit");

        var refused = assertInstanceOf(Refused.class, resolution,
                "an auto_on_push bot has no trigger remedy");
        assertEquals(ReviewBotRemedy.NO_UNREVIEWED_COMMIT, refused.mode(),
                "the refusal mode is no_unreviewed_commit");
    }

    @Test
    @DisplayName("an unregistered or switched-off token fails loud through the shared reader")
    void unregisteredTokenFailsLoud(@TempDir Path base) {
        var catalogue = ReviewBotCatalogue.load(base, null, null, null);
        var token = Generators.letterStrings(4, 10).next().toLowerCase(Locale.ROOT);

        assertThrows(UnregisteredKindException.class,
                () -> ReviewBotRemedy.noNewCommitsRemedy(catalogue, token),
                "the shared reader refuses an unregistered token loud");
    }
}
