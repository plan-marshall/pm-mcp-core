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
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The validation and strict reading of an archive tombstone: a plan's tombstone carries its outcome, an epic's its
 * terminal reason, both name exactly one id, and a document with an undeclared member or a broken value is refused.
 */
@EnableGeneratorController
@DisplayName("Archive tombstone")
class ArchiveTombstoneTest {

    @Test
    @DisplayName("a tombstone refuses a wrong version, mixed plan and epic fields and broken values")
    void tombstoneRefusesInvalidValues() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var title = Generators.letterStrings(3, 10).next();
        var endedAt = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        var deletedAt = endedAt.plusSeconds(60);
        var jobId = "cln-" + Generators.longs(1000, 999_999).next();
        var longTitle = "t".repeat(201);

        assertAll("the tombstone refusals",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ArchiveTombstone(2, planId, null, title, "merged", null, endedAt, deletedAt, jobId),
                        "another format version is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ArchiveTombstone(ArchiveTombstone.FORMAT_VERSION, planId, null, title, "merged",
                                "completed", endedAt, deletedAt, jobId),
                        "a plan tombstone with a terminal reason is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ArchiveTombstone(ArchiveTombstone.FORMAT_VERSION, planId, null, title, null, null,
                                endedAt, deletedAt, jobId),
                        "a plan tombstone without an outcome is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ArchiveTombstone(ArchiveTombstone.FORMAT_VERSION, null, epicId, title, "merged",
                                "completed", endedAt, deletedAt, jobId),
                        "an epic tombstone with an outcome is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ArchiveTombstone(ArchiveTombstone.FORMAT_VERSION, null, epicId, title, null, null,
                                endedAt, deletedAt, jobId),
                        "an epic tombstone without a terminal reason is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ArchiveTombstone.plan(planId, longTitle, "merged", endedAt, deletedAt, jobId),
                        "a title over 200 characters is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ArchiveTombstone.plan(planId, title, "merged", endedAt, deletedAt, "cln-12"),
                        "a short cleanup job id is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ArchiveTombstone.plan("Bad", title, "merged", endedAt, deletedAt, jobId),
                        "a plan id outside the grammar is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ArchiveTombstone.plan(planId, title, "invalid", endedAt, deletedAt, jobId),
                        "a plan outcome outside the closed list is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ArchiveTombstone.epic(epicId, title, "invalid", endedAt, deletedAt, jobId),
                        "an epic terminal reason outside the closed list is refused"));
    }

    @Test
    @DisplayName("reading a tombstone refuses an undeclared member and a value breaking the row")
    void readRefusesUndeclaredMemberAndBrokenValue() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
        var title = Generators.letterStrings(3, 10).next();
        var endedAt = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        var jobId = "cln-" + Generators.longs(1000, 999_999).next();
        var valid = ArchiveTombstone.plan(planId, title, "merged", endedAt, endedAt.plusSeconds(60), jobId);
        var text = new String(ArchiveTombstone.write(valid), StandardCharsets.UTF_8);
        var unknownMember = text.replace("\"format_version\":1,", "\"format_version\":1,\"unknown\":1,")
                .getBytes(StandardCharsets.UTF_8);
        var brokenValue = text.replace(planId, "Bad").getBytes(StandardCharsets.UTF_8);
        var file = Path.of("deleted.json");

        assertAll("the tombstone read refusals",
                () -> assertThrows(StoreRefusal.class, () -> ArchiveTombstone.read(file, unknownMember),
                        "an undeclared tombstone member is refused"),
                () -> assertThrows(StoreRefusal.class, () -> ArchiveTombstone.read(file, brokenValue),
                        "a tombstone value breaking validation is refused"));
    }
}
