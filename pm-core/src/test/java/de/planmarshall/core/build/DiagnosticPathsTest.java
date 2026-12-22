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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The pure diagnostic-path relativising helper: recorded Maven and Gradle compile-error logs from two worktrees of one
 * repository give one fingerprint and one baseline match, while a different relative path stays different and a path
 * outside the root or merely containing it as a substring is kept absolute. The worktree roots and fixture paths
 * ({@code /work/plan}, {@code /worktree/one}) are the contract literal under test, not test data.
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

    @Test
    @DisplayName("a file-less message carrying root occurrences relativises across two worktrees")
    void filelessMessageRootsRelativise() {
        var plan = new Diagnostic(null, null, null,
                "/worktree/one/src/App.java:3 first, /worktree/one/src/B.java:4 second",
                Category.COMPILATION_ERROR, Severity.ERROR, null);
        var base = new Diagnostic(null, null, null,
                "/worktree/two/src/App.java:3 first, /worktree/two/src/B.java:4 second",
                Category.COMPILATION_ERROR, Severity.ERROR, null);
        var control = new Diagnostic(null, null, null, "src/App.java:3 boom",
                Category.COMPILATION_ERROR, Severity.ERROR, null);

        var relPlan = DiagnosticPaths.relativize(plan, Path.of("/worktree/one"));
        var relBase = DiagnosticPaths.relativize(base, Path.of("/worktree/two"));
        var relControl = DiagnosticPaths.relativize(control, Path.of("/worktree/one"));

        assertAll("file-less message roots",
                () -> assertNull(relPlan.diagnostic().file(), "the file-less diagnostic keeps no file"),
                () -> assertEquals("src/App.java:3 first, src/B.java:4 second",
                        relPlan.diagnostic().message(), "every root occurrence is relativised"),
                () -> assertEquals(FailureFingerprint.of(relPlan.diagnostic()),
                        FailureFingerprint.of(relBase.diagnostic()), "both worktrees give one fingerprint"),
                () -> assertEquals(control, relControl.diagnostic(), "a message without root is unchanged"),
                () -> assertFalse(relControl.pathOutsideRoot(), "no path lies outside the root"));
    }

    @Test
    @DisplayName("a root-only message with or without a trailing separator becomes a non-blank relative marker")
    void rootOnlyMessageIsNotBlank() {
        var root = Path.of("/worktree/one");
        var withSlash = new Diagnostic(null, null, null, "/worktree/one/",
                Category.COMPILATION_ERROR, Severity.ERROR, null);
        var exact = new Diagnostic(null, null, null, "/worktree/one",
                Category.COMPILATION_ERROR, Severity.ERROR, null);
        var delimited = new Diagnostic(null, null, null, "see (/worktree/one)",
                Category.COMPILATION_ERROR, Severity.ERROR, null);

        var slashResult = DiagnosticPaths.relativize(withSlash, root);
        var exactResult = DiagnosticPaths.relativize(exact, root);
        var delimitedResult = DiagnosticPaths.relativize(delimited, root);

        assertAll("root-only message",
                () -> assertEquals(".", slashResult.diagnostic().message(),
                        "a trailing-separator root message becomes a dot"),
                () -> assertEquals(".", exactResult.diagnostic().message(),
                        "an exact root message becomes a dot"),
                () -> assertEquals("see (.)", delimitedResult.diagnostic().message(),
                        "a root before a closing delimiter becomes a dot"),
                () -> assertFalse(slashResult.pathOutsideRoot(), "no file lies outside the root"),
                () -> assertFalse(exactResult.pathOutsideRoot(), "an exact root lies under the root"));
    }

    @Test
    @DisplayName("a root occurrence after path punctuation in an ancestor stays intact")
    void rootInsideAncestorTokenStaysIntact() {
        var root = Path.of("/work/plan");
        var plus = "/cache+/work/plan/src/App.java:1 boom";
        var semicolon = "/cache;/work/plan/src/App.java:1 boom";
        var plusDiagnostic = new Diagnostic(null, null, null, plus,
                Category.COMPILATION_ERROR, Severity.ERROR, null);
        var semicolonDiagnostic = new Diagnostic(null, null, null, semicolon,
                Category.COMPILATION_ERROR, Severity.ERROR, null);
        var control = new Diagnostic(null, null, null, "see /work/plan/src/App.java:1 boom",
                Category.COMPILATION_ERROR, Severity.ERROR, null);

        var plusResult = DiagnosticPaths.relativize(plusDiagnostic, root);
        var semicolonResult = DiagnosticPaths.relativize(semicolonDiagnostic, root);
        var controlResult = DiagnosticPaths.relativize(control, root);

        assertAll("root inside an ancestor token",
                () -> assertEquals(plus, plusResult.diagnostic().message(),
                        "a root after plus in an ancestor token is kept"),
                () -> assertEquals(semicolon, semicolonResult.diagnostic().message(),
                        "a root after a semicolon in an ancestor token is kept"),
                () -> assertEquals("see src/App.java:1 boom", controlResult.diagnostic().message(),
                        "a token-start root is relativised"));
    }

    @Test
    @DisplayName("a message path whose dot segments escape the root stays absolute")
    void dotSegmentsEscapingRootStayAbsolute() {
        var message = "Cannot read /work/plan/../shared/config.xml";
        var diagnostic = new Diagnostic(null, null, null, message,
                Category.COMPILATION_ERROR, Severity.ERROR, null);

        var result = DiagnosticPaths.relativize(diagnostic, Path.of("/work/plan"));

        assertEquals(message, result.diagnostic().message(), "an escaping dot-segment path stays absolute");
    }

    @Test
    @DisplayName("a quoted path with spaces is normalised as one token")
    void quotedPathWithSpacesIsOneToken() {
        var root = Path.of("/work/plan");
        var escapingMessage = "Cannot read \"/work/plan/dir name/../../shared/config.xml\"";
        var underRootMessage = "Cannot read \"/work/plan/dir name/App.java\"";
        var escaping = new Diagnostic(null, null, null, escapingMessage,
                Category.COMPILATION_ERROR, Severity.ERROR, null);
        var underRoot = new Diagnostic(null, null, null, underRootMessage,
                Category.COMPILATION_ERROR, Severity.ERROR, null);

        var escapingResult = DiagnosticPaths.relativize(escaping, root);
        var underRootResult = DiagnosticPaths.relativize(underRoot, root);

        assertAll("quoted path with spaces",
                () -> assertEquals(escapingMessage, escapingResult.diagnostic().message(),
                        "a quoted escaping path stays absolute"),
                () -> assertEquals("Cannot read \"dir name/App.java\"",
                        underRootResult.diagnostic().message(), "a quoted under-root path relativises"));
    }

    @Test
    @DisplayName("a file URI local path under the root relativises across two worktrees")
    void fileUriPathRelativises() {
        var plan = new Diagnostic(null, null, null, "Cannot read file:/worktree/one/pom.xml",
                Category.COMPILATION_ERROR, Severity.ERROR, null);
        var base = new Diagnostic(null, null, null, "Cannot read file:/worktree/two/pom.xml",
                Category.COMPILATION_ERROR, Severity.ERROR, null);
        var outside = new Diagnostic(null, null, null, "Cannot read file:/cache;/work/plan/src/App.java",
                Category.COMPILATION_ERROR, Severity.ERROR, null);

        var planResult = DiagnosticPaths.relativize(plan, Path.of("/worktree/one"));
        var baseResult = DiagnosticPaths.relativize(base, Path.of("/worktree/two"));
        var outsideResult = DiagnosticPaths.relativize(outside, Path.of("/work/plan"));

        assertAll("file URI path",
                () -> assertEquals("Cannot read file:pom.xml", planResult.diagnostic().message(),
                        "the file URI local path is relativised"),
                () -> assertEquals(FailureFingerprint.of(planResult.diagnostic()),
                        FailureFingerprint.of(baseResult.diagnostic()), "both worktrees give one fingerprint"),
                () -> assertEquals(outside, outsideResult.diagnostic(),
                        "an ancestor path after a file URI stays intact"));
    }

    @Test
    @DisplayName("a file URI after an assignment prefix and a backslash root relativise")
    void fileUriAfterPrefixAndBackslashRootRelativise() {
        var prefixed = new Diagnostic(null, null, null, "Cannot read source=file:/work/plan/src/App.java",
                Category.COMPILATION_ERROR, Severity.ERROR, null);
        var backslash = new Diagnostic(null, null, null, "see \\work\\plan\\src\\App.java:1 boom",
                Category.COMPILATION_ERROR, Severity.ERROR, null);

        var prefixedResult = DiagnosticPaths.relativize(prefixed, Path.of("/work/plan"));
        var backslashResult = DiagnosticPaths.relativize(backslash, Path.of("/work/plan"));

        assertAll("URI assignment and backslash root",
                () -> assertEquals("Cannot read source=file:src/App.java",
                        prefixedResult.diagnostic().message(), "the file URI after = keeps its prefix"),
                () -> assertEquals("see src/App.java:1 boom",
                        backslashResult.diagnostic().message(), "the backslash root path relativises"));
    }

    @Test
    @DisplayName("a root-prefix sibling in a message is kept absolute")
    void rootPrefixSiblingInMessageKept() {
        var sibling = new Diagnostic(null, null, null, "see /work/plan-x/src/App.java:1 boom",
                Category.COMPILATION_ERROR, Severity.ERROR, null);

        var result = DiagnosticPaths.relativize(sibling, Path.of("/work/plan"));

        assertEquals(sibling, result.diagnostic(), "a sibling root path in a message is kept absolute");
    }

    @Test
    @DisplayName("a relative root never resolves against the JVM working directory")
    void relativeRootDoesNotDependOnWorkingDirectory() {
        var file = Path.of("").toAbsolutePath().resolve("src/App.java").toString();
        var diagnostic = new Diagnostic(file, 1, null, file + ":1 boom",
                Category.COMPILATION_ERROR, Severity.ERROR, null);

        var result = DiagnosticPaths.relativize(diagnostic, Path.of("."));

        assertAll("relative root",
                () -> assertEquals(file, result.diagnostic().file(),
                        "an absolute file is not matched against a relative root"),
                () -> assertTrue(result.pathOutsideRoot(), "the absolute path lies outside a relative root"));
    }

    @Test
    @DisplayName("a 1.3 million character message opened by one unclosed quote completes within the bound")
    void longUnclosedQuoteMessageCompletesWithinTheBound() {
        var root = Path.of("/work/plan");
        var message = "\"" + "/work/plan/a ".repeat(100_000);
        var diagnostic = new Diagnostic(null, null, null, message,
                Category.COMPILATION_ERROR, Severity.ERROR, null);

        assertTimeoutPreemptively(Duration.ofSeconds(2),
                () -> DiagnosticPaths.relativize(diagnostic, root),
                "the long unclosed-quote message completes in time");
    }

    @Test
    @DisplayName("an absolute file carrying a NUL character is kept verbatim as outside")
    void pathWithNulIsKeptVerbatim() {
        var diagnostic = new Diagnostic("/worktree/one/src/A\u0000B.java", 1, null, "boom",
                Category.COMPILATION_ERROR, Severity.ERROR, null);

        var result = DiagnosticPaths.relativize(diagnostic, Path.of("/worktree/one"));

        assertAll("NUL path",
                () -> assertEquals("/worktree/one/src/A\u0000B.java", result.diagnostic().file(),
                        "the NUL path is kept verbatim"),
                () -> assertTrue(result.pathOutsideRoot(), "an unnormalisable path is outside the root"));
    }
}
