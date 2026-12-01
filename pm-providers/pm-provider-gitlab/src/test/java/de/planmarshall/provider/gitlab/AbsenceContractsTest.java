/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.gitlab;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;

import de.planmarshall.provider.http.Json;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The absent case of the invocation component this conversion changed, driven through the command builder that sets
 * it: a read operation streams no standard input ({@code stdin} stays {@code null}), a write operation streams its
 * body, and neither takes the body as an argument of its own.
 * <p>
 * The operation names, the {@code glab api} vector and the {@code --input -} flag are the CLI's contract; the host, the
 * project and the merge-request fields are generated.
 *
 * @since 0.1
 */
@EnableGeneratorController
class AbsenceContractsTest {

    private final GlabCommands commands = new GlabCommands("gitlab.example", "group/project");

    private static String word() {
        return Generators.letterStrings(4, 16).next().toLowerCase(Locale.ROOT);
    }

    @Test
    @DisplayName("a read invocation streams no standard input while a write invocation streams its body")
    void invocationWithoutStdin() {
        var iid = Generators.longs(1, 100_000).next();
        var description = word() + " " + word();
        var read = commands.jobTrace(iid);
        var write = commands.createMergeRequest(word(), word(), word(), description);

        assertAll(
                () -> assertNull(read.stdin(), "a read invocation streams no standard input"),
                () -> assertEquals(description, Json.string(Json.parseOrNull(write.stdin()).orElseThrow(), "description")
                        .orElseThrow(), "a write invocation streams its description"),
                () -> assertTrue(write.argv().contains("--input"), "a write invocation names the input flag"),
                () -> assertTrue(read.argv().stream().noneMatch(argument -> "--input".equals(argument)),
                        "a read invocation carries no input flag"));
    }
}
