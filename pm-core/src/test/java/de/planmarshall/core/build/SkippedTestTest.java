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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The module label of a skipped test and of an examined module (ADR {@code core-build/018}, amended by PLAN-AR-10): the
 * first non-empty directory segment of the path the log prints, and {@code root} where the path names no module — no
 * separator at all, or a file name alone behind a leading separator. The label is the one {@code
 * TestScopeDivergence.moduleForPath} uses to read a module from a footprint path, where a file name is never a module.
 *
 * @since 0.1
 */
@DisplayName("The skipped-test module label")
class SkippedTestTest {

    @Test
    @DisplayName("a path of only a file name names the root module")
    void fileOnlyPathIsRoot() {
        assertAll("the file-only paths",
                () -> assertEquals("root", SkippedTest.moduleOf("x.js"),
                        "a bare file name names no module"),
                () -> assertEquals("root", SkippedTest.moduleOf("/x.js"),
                        "a leading separator and a file name alone name no module"));
    }

    @Test
    @DisplayName("a directory segment before the file names the module")
    void directorySegmentIsTheModule() {
        assertAll("the directory paths",
                () -> assertEquals("tests", SkippedTest.moduleOf("tests/test_alpha.py"),
                        "the first segment of a relative path is the module"),
                () -> assertEquals("abs", SkippedTest.moduleOf("/abs/x.py"),
                        "the segment after a leading separator is the module"),
                () -> assertEquals("a", SkippedTest.moduleOf("a/b/"),
                        "a path of several segments starts at its first"));
    }

    @Test
    @DisplayName("a trailing separator names a directory, so its segment is the module")
    void trailingSeparatorNamesADirectory() {
        assertAll("the directory-only paths",
                () -> assertEquals("a", SkippedTest.moduleOf("a/"),
                        "a directory path keeps its only segment"),
                () -> assertEquals("root", SkippedTest.moduleOf("/"),
                        "the root path names no module"));
    }
}
