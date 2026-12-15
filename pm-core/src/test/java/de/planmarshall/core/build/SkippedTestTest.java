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

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The module label of a skipped test and of an examined module (ADR {@code core-build/018}, amended by PLAN-AR-09): the
 * first non-empty directory segment of the path the log prints, and {@code root} where the path names no module — no
 * separator at all, or a file name alone behind a leading separator. Unlike {@link TestScopeDivergence}'s internal
 * {@code moduleForPath}, which reads the segment after {@code marketplace/bundles/} or after a registered test root
 * (answering {@code null} outside those prefixes), {@code SkippedTest.moduleOf} always takes the first segment — so
 * {@code test/foo/x.py} is {@code test} here and {@code foo} there.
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

    @Test
    @DisplayName("reads the first segment while TestScopeDivergence reads the segment after the root")
    void differsFromTestScopeDivergenceModuleForPath() {
        var registered = List.of("foo", "test", "src");
        var testRooted = "test/foo/x.py";
        var sourcePath = "src/foo/x.py";

        var testResolution = TestScopeDivergence.resolve(List.of(testRooted), List.of(), registered);
        var sourceResolution = TestScopeDivergence.resolve(List.of(sourcePath), List.of(), registered);

        assertAll("moduleOf diverges from moduleForPath",
                () -> assertEquals("test", SkippedTest.moduleOf(testRooted),
                        "moduleOf reads first path segment"),
                () -> assertEquals(List.of("foo"), testResolution.scopedModules(),
                        "moduleForPath reads segment after root"),
                () -> assertEquals("src", SkippedTest.moduleOf(sourcePath),
                        "moduleOf reads non-root first segment"),
                () -> assertEquals(List.of(), sourceResolution.scopedModules(),
                        "moduleForPath answers none outside roots"));
    }
}
