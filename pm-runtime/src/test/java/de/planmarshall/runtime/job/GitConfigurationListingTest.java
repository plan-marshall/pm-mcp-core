/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The listing of a configuration text through git ({@link GitConfigurationListing}, ADR {@code runtime-job/027}): the
 * rows in file order, a valueless key, and an empty answer for a text git refuses.
 * <p>
 * Contract literals that stay: the git configuration syntax and its section/key spellings. No tree is created.
 */
@DisplayName("Git configuration listing")
class GitConfigurationListingTest {

    @Test
    @DisplayName("Should list a text's rows in file order, a valueless key included")
    void shouldListTheRowsOfAText() {
        var listed = GitConfigurationListing.of("[core]\n\tbare\n\tkey = value\n".getBytes(StandardCharsets.UTF_8));

        assertAll("The rows are git's reading",
                () -> assertTrue(listed.isPresent(), "a valid text is listed"),
                () -> assertEquals(2, listed.orElseThrow().size(), "two rows are listed in file order"),
                () -> assertEquals(new GitConfigurationListing.Row("core.bare", "", false),
                        listed.orElseThrow().getFirst(), "a valueless key is a row with no value"),
                () -> assertEquals(new GitConfigurationListing.Row("core.key", "value", true),
                        listed.orElseThrow().get(1), "a key and its value are one row"));
    }

    @Test
    @DisplayName("Should answer an empty listing for a text git refuses")
    void shouldAnswerEmptyForARefusedText() {
        var listed = GitConfigurationListing.of("[unclosed\n".getBytes(StandardCharsets.UTF_8));

        assertEquals(Optional.empty(), listed, "a malformed text is refused, never read as no rows");
    }

    @Test
    @DisplayName("Should refuse a listing whose value carries a malformed byte")
    void shouldRefuseAMalformedValue() {
        var text = new byte[]{'[', 'c', 'o', 'r', 'e', ']', '\n', 'k', 'e', 'y', ' ', '=', ' ', (byte) 0x80, '\n'};

        var listed = GitConfigurationListing.of(text);

        assertEquals(Optional.empty(), listed, "a malformed value is refused, never merged");
    }

    @Test
    @DisplayName("Should answer an empty list of rows for an empty text")
    void shouldAnswerNoRowsForAnEmptyText() {
        var listed = GitConfigurationListing.of(new byte[0]);

        assertAll("An empty text holds no row",
                () -> assertTrue(listed.isPresent(), "an empty text is listed"),
                () -> assertEquals(0, listed.orElseThrow().size(), "it contributes no row"));
    }

    @Test
    @DisplayName("Should answer over-bound for a text of one row more than the row bound")
    void shouldRefuseATextOverItsRowBound() {
        var atBound = GitConfigurationListing.of(configurationRows(GitMetadataDigest.MAX_ENTRIES));
        var overBound = GitConfigurationListing.of(configurationRows(GitMetadataDigest.MAX_ENTRIES + 1));

        assertAll("The row bound is applied while the rows are read",
                () -> assertEquals(GitMetadataDigest.MAX_ENTRIES, atBound.orElseThrow().size(),
                        "a text at the bound is listed"),
                () -> assertEquals(Optional.empty(), overBound, "one row over the bound is refused"));
    }

    /** @return a configuration text with the given number of key lines, in one section; the bound is the contract */
    private static byte[] configurationRows(int rows) {
        var text = new StringBuilder("[core]\n");
        for (var row = 0; row < rows; row++) {
            text.append("\tkey").append(row).append(" = value\n");
        }
        return text.toString().getBytes(StandardCharsets.UTF_8);
    }
}
