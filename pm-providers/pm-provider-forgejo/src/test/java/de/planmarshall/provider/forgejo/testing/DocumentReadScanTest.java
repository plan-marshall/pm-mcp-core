/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.forgejo.testing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import de.planmarshall.core.testing.assertions.AssertionMessages;
import de.planmarshall.core.testing.assertions.DocumentReads;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Guards the rule that no test of this module opens a document of the specification: nothing below
 * {@code doc/specification}, {@code doc/plans} or {@code doc/implementation-watch}, nor
 * {@code doc/Traceability.adoc}, {@code doc/Specification.adoc} or {@code doc/ImplementationWatch.adoc}
 * (ADR 016, <em>Own inputs only</em>).
 * <p>
 * A pull request that changes only those documents skips the build, so a test that read one would fail on
 * {@code main} afterwards. The scan is the shared scanner of the {@code pm-core} {@code tests} JAR
 * ({@link DocumentReads}, ADR 012); this module names its own base package and reads its own {@code src/test/java}.
 */
@DisplayName("No test opens a document of the specification")
class DocumentReadScanTest {

    /** The base package this module's tests are written below. */
    private static final String BASE_PACKAGE = "de/planmarshall/provider/forgejo";

    /** The classes of this module that are excepted, each with its reason: none. */
    private static final Map<String, String> EXCEPTIONS = Map.of();

    @Test
    @DisplayName("no test source below the base package names such a document as a file to open")
    void noTestOpensADocumentOfTheSpecification() {
        var root = AssertionMessages.testSourceRoot(BASE_PACKAGE);

        var scan = DocumentReads.scan(root, BASE_PACKAGE, EXCEPTIONS);

        assertEquals("", DocumentReads.report(scan), "A test holds its list itself, see ADR 016");
    }
}
