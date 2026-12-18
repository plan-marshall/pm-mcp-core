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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The pure diagnostic-path relativising helper: recorded Maven and Gradle compile-error logs from two worktrees of one
 * repository give one fingerprint and one baseline match, while a different relative path stays different and a path
 * outside the root or merely containing it as a substring is kept absolute.
 */
@DisplayName("Diagnostic paths")
class DiagnosticPathsTest {

    private static String fixture(String name) throws IOException {
        try (InputStream stream = DiagnosticPathsTest.class.getResourceAsStream("/diagnostic-paths/" + name)) {
            if (stream == null) {
                throw new IllegalStateException("missing fixture " + name);
            }
            return new String(stream.readAllBytes(), UTF_8);
        }
    }

    private static Diagnostic firstDiagnostic(ParsedBuild build) {
        return build.diagnostics().stream().filter(Diagnostic::isLocated).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("Maven prints the absolute path in file and message and relativises to one fingerprint")
    void mavenLogsFromTwoWorktreesMatch() throws Exception {
        var rootA = Path.of("/worktree/one");
        var rootB = Path.of("/worktree/two");
        var a = firstDiagnostic(MavenOutputParser.parse(fixture("maven-root-a.log")));
        var b = firstDiagnostic(MavenOutputParser.parse(fixture("maven-root-b.log")));

        var relA = DiagnosticPaths.relativize(a, rootA);
        var relB = DiagnosticPaths.relativize(b, rootB);

        assertAll("Maven relativising",
                () -> assertEquals("/worktree/one/src/main/java/App.java", a.file(),
                        "Maven prints the absolute file path"),
                () -> assertTrue(a.message().contains("/worktree/one/src/main/java/App.java"),
                        "Maven prints the absolute path in the message"),
                () -> assertEquals("src/main/java/App.java", relA.diagnostic().file(),
                        "the file is root-relative"),
                () -> assertTrue(relA.diagnostic().message().contains("src/main/java/App.java"),
                        "the message carries the relative path"),
                () -> assertFalse(relA.diagnostic().message().contains("/worktree/one"),
                        "the message no longer names the absolute root"),
                () -> assertFalse(relA.pathOutsideRoot(), "the path lies under the root"),
                () -> assertEquals(FailureFingerprint.of(relA.diagnostic()), FailureFingerprint.of(relB.diagnostic()),
                        "the two worktrees give one fingerprint"));
    }

    @Test
    @DisplayName("Gradle prints the absolute path in file and message and relativises to one fingerprint")
    void gradleLogsFromTwoWorktreesMatch() throws Exception {
        var rootA = Path.of("/worktree/one");
        var rootB = Path.of("/worktree/two");
        var a = firstDiagnostic(GradleOutputParser.parse(fixture("gradle-root-a.log")));
        var b = firstDiagnostic(GradleOutputParser.parse(fixture("gradle-root-b.log")));

        var relA = DiagnosticPaths.relativize(a, rootA);
        var relB = DiagnosticPaths.relativize(b, rootB);

        assertAll("Gradle relativising",
                () -> assertEquals("/worktree/one/src/main/java/App.java", a.file(),
                        "Gradle prints the absolute file path"),
                () -> assertTrue(a.message().contains("/worktree/one/src/main/java/App.java"),
                        "Gradle prints the absolute path in the message"),
                () -> assertEquals("src/main/java/App.java", relA.diagnostic().file(),
                        "the file is root-relative"),
                () -> assertTrue(relA.diagnostic().message().contains("src/main/java/App.java"),
                        "the message carries the relative path"),
                () -> assertFalse(relA.pathOutsideRoot(), "the path lies under the root"),
                () -> assertEquals(FailureFingerprint.of(relA.diagnostic()), FailureFingerprint.of(relB.diagnostic()),
                        "the two worktrees give one fingerprint"));
    }

    @Test
    @DisplayName("the verdict engine marks the relativised base failure baseline, not plan-caused")
    void relativisedBaseFailureIsBaseline() throws Exception {
        var plan = DiagnosticPaths.relativize(
                firstDiagnostic(MavenOutputParser.parse(fixture("maven-root-a.log"))),
                Path.of("/worktree/one")).diagnostic();
        var base = DiagnosticPaths.relativize(
                firstDiagnostic(MavenOutputParser.parse(fixture("maven-root-b.log"))),
                Path.of("/worktree/two")).diagnostic();

        var verdict = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(plan)).baseDiagnostics(List.of(base)).coverageFailures(List.of()).build());

        assertAll("baseline match",
                () -> assertFalse(verdict.failClosed(), "the base is usable, not fail-closed"),
                () -> assertEquals(1, verdict.baseline().size(), "the failure is baseline"),
                () -> assertTrue(verdict.planCaused().isEmpty(), "the failure is not plan-caused"));
    }

    @Test
    @DisplayName("a different relative path stays a different fingerprint")
    void differentRelativePathStaysDifferent() {
        var root = Path.of("/worktree/one");
        var plan = DiagnosticPaths.relativize(new Diagnostic("/worktree/one/src/App.java", 3, null,
                        "/worktree/one/src/App.java:[3] cannot find symbol", Category.COMPILATION_ERROR, Severity.ERROR, null),
                root).diagnostic();
        var base = DiagnosticPaths.relativize(new Diagnostic("/worktree/one/src/Other.java", 3, null,
                        "/worktree/one/src/Other.java:[3] cannot find symbol", Category.COMPILATION_ERROR, Severity.ERROR, null),
                root).diagnostic();

        assertNotEquals(FailureFingerprint.of(plan), FailureFingerprint.of(base),
                "a different relative path stays a different fingerprint");
    }

    @Test
    @DisplayName("a path outside the root or merely containing the root as a substring is kept absolute")
    void pathOutsideRootIsKeptAbsolute() {
        var root = Path.of("/worktree/one");
        var prefixSibling = new Diagnostic("/worktree/one-other/src/App.java", 1, null,
                "/worktree/one-other/src/App.java:[1] boom", Category.COMPILATION_ERROR, Severity.ERROR, null);
        var containsSubstring = new Diagnostic("/prefix/worktree/one/src/App.java", 1, null,
                "/prefix/worktree/one/src/App.java:[1] boom", Category.COMPILATION_ERROR, Severity.ERROR, null);
        var sibling = DiagnosticPaths.relativize(prefixSibling, root);
        var contains = DiagnosticPaths.relativize(containsSubstring, root);

        assertAll("outside root",
                () -> assertTrue(sibling.pathOutsideRoot(), "a root-prefixed sibling path is outside the root"),
                () -> assertEquals("/worktree/one-other/src/App.java", sibling.diagnostic().file(),
                        "the sibling path stays absolute"),
                () -> assertTrue(sibling.diagnostic().message().contains("/worktree/one-other/src/App.java"),
                        "the sibling message stays absolute"),
                () -> assertTrue(contains.pathOutsideRoot(), "a path merely containing the root is outside"),
                () -> assertEquals("/prefix/worktree/one/src/App.java", contains.diagnostic().file(),
                        "the substring path stays absolute"));
    }

    @Test
    @DisplayName("an already relative file path is left as it is and not called outside")
    void relativePathStaysRelative() {
        var diagnostic = new Diagnostic("src/App.java", 1, null, "src/App.java:1 boom",
                Category.COMPILATION_ERROR, Severity.ERROR, null);

        var result = DiagnosticPaths.relativize(diagnostic, Path.of("/worktree/one"));

        assertAll("relative path",
                () -> assertEquals(diagnostic, result.diagnostic(), "the relative diagnostic is unchanged"),
                () -> assertFalse(result.pathOutsideRoot(), "a relative path is not outside the root"));
    }

    @Test
    @DisplayName("a diagnostic without a file is unchanged")
    void unlocatedDiagnosticIsUnchanged() {
        var diagnostic = new Diagnostic(null, null, null, "boom", Category.COMPILATION_ERROR, Severity.ERROR, null);

        var result = DiagnosticPaths.relativize(diagnostic, Path.of("/worktree/one"));

        assertAll("unlocated",
                () -> assertEquals(diagnostic, result.diagnostic(), "the diagnostic is unchanged"),
                () -> assertFalse(result.pathOutsideRoot(), "no path lies outside the root"));
    }
}
