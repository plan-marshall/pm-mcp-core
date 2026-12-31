/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The shared refusal construction of the mutation report parsers: the format prefix, the echo bound of 256 characters,
 * and a file-system failure naming the file name only, never its directory.
 *
 * @since 0.1
 */
@DisplayName("MutationRefusals")
class MutationRefusalsTest {

    @TempDir
    Path directory;

    @Test
    @DisplayName("opens the reason with the format identifier and keeps the cause message")
    void opensTheReasonWithTheFormat() {
        MutationParseResult.Refused refused =
                MutationRefusals.of(MutationFormat.PIT_XML, new IOException("broken document"));

        assertAll(
                () -> assertEquals("pit-xml: broken document", refused.reason(),
                        "The reason opens with the format id and the message"),
                () -> assertEquals(MutationFormat.PIT_XML, refused.format(),
                        "The refusal carries the format"));
    }

    @Test
    @DisplayName("names the failure class when the cause carries no message")
    void namesTheFailureClassWithoutMessage() {
        MutationParseResult.Refused refused =
                MutationRefusals.of(MutationFormat.MUTATION_REPORT_JSON, new IOException());

        assertAll(
                () -> assertEquals("mutation-report-json: IOException", refused.reason(),
                        "A message-less cause names its class"),
                () -> assertTrue(refused.reason().startsWith("mutation-report-json: "),
                        "The reason still opens with the format id"));
    }

    // The reason texts "no such file" and "access denied" are the contract of the failure kinds.
    @Test
    @DisplayName("names a file-system failure by its file name only, never its directory")
    void namesAFileSystemFailureByItsFileName() {
        Path reportFile = directory.resolve("report.xml");

        MutationParseResult.Refused missing = MutationRefusals.of(MutationFormat.PIT_XML, reportFile,
                new NoSuchFileException(reportFile.toString()));
        MutationParseResult.Refused denied = MutationRefusals.of(MutationFormat.PIT_XML, reportFile,
                new AccessDeniedException(reportFile.toString()));

        assertAll(
                () -> assertEquals("pit-xml: report.xml: no such file", missing.reason(),
                        "The missing refusal names the file and kind"),
                () -> assertFalse(missing.reason().contains(directory.toString()),
                        "The missing refusal never names the directory"),
                () -> assertEquals("pit-xml: report.xml: access denied", denied.reason(),
                        "The denied refusal names the file and kind"),
                () -> assertFalse(denied.reason().contains(directory.toString()),
                        "The denied refusal never names the directory"));
    }

    @Test
    @DisplayName("cuts a long echoed detail at 256 characters")
    void cutsALongDetailAtTheBound() {
        String message = "x".repeat(MutationRefusals.MAX_DETAIL_LENGTH + 50);

        MutationParseResult.Refused refused = MutationRefusals.of(MutationFormat.PIT_XML, new IOException(message));

        assertAll(
                () -> assertEquals("pit-xml: " + "x".repeat(MutationRefusals.MAX_DETAIL_LENGTH), refused.reason(),
                        "The detail is cut at the 256 character bound"),
                () -> assertTrue(refused.reason().length() <= "pit-xml: ".length() + 256,
                        "The reason never exceeds the format prefix and bound"));
    }

    @Test
    @DisplayName("never splits a surrogate pair at the bound")
    void neverSplitsASurrogatePair() {
        String message = "x".repeat(MutationRefusals.MAX_DETAIL_LENGTH - 1) + "😀tail";

        MutationParseResult.Refused refused = MutationRefusals.of(MutationFormat.PIT_XML, new IOException(message));

        assertEquals("pit-xml: " + "x".repeat(MutationRefusals.MAX_DETAIL_LENGTH - 1), refused.reason(),
                "The cut stops before the surrogate pair");
    }
}
