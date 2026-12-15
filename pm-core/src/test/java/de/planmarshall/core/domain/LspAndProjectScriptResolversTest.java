/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The {@code lsp} and {@code project-script} Axis-C resolvers and the sealed Axis-C interface (Domain Extensions §
 * Four-Axis Domain Architecture; § Out-of-Process Project Script Jobs, {@code edge_resolver} Output): {@code lsp} is
 * {@code NOT_RUN} with its reason, a failing script, a contract-violating script, an empty-edges script and a project
 * without scripts each report their specified status, and the interface permits exactly the eight resolver classes.
 * <p>
 * The project-script JSON documents are the wire contract of the output schema; the eight class and resolver-id names
 * are the specification's contract.
 */
@EnableGeneratorController
@DisplayName("LSP and project-script resolvers")
class LspAndProjectScriptResolversTest {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private static String word() {
        return CoreGenerators.lowerCaseWords(3, 12).next() + "-" + SEQUENCE.incrementAndGet();
    }

    private static List<EdgeDerivationAxis> resolvers() {
        return List.of(new MavenEdgeResolver(), new GradleEdgeResolver(), new NpmEdgeResolver(),
                new PyprojectEdgeResolver(), new MarkdownCrossRefResolver(), new DocumentationCrossRefResolver(),
                new LspSymbolEdgeResolver(), new ProjectScriptEdgeResolver());
    }

    private static WorkspaceDiscoveryContext context(EdgeResolverJobOutput... jobs) {
        return WorkspaceDiscoveryContext.builder()
                .repositoryRoot(Path.of("."))
                .modules(List.of())
                .jobFacts(Map.of())
                .edgeResolverJobs(List.of(jobs))
                .build();
    }

    private static EdgeResolverJobOutput output(String scriptId, String json) {
        return new EdgeResolverJobOutput(scriptId, JsonValue.parse(json.getBytes(StandardCharsets.UTF_8)));
    }

    private static EdgeResolverJobOutput failedJob(String scriptId) {
        return new EdgeResolverJobOutput(scriptId, null);
    }

    private static String edgeJson(String from, String to) {
        return "{\"from\":\"" + from + "\",\"to\":\"" + to + "\"}";
    }

    private static String edgeJson(String from, String to, String detail) {
        return "{\"from\":\"" + from + "\",\"to\":\"" + to + "\",\"detail\":\"" + detail + "\"}";
    }

    private static String succeededDocument(String facts, String findings) {
        return """
                {"format_version":1,"status":"succeeded","summary":"%s","facts":%s,"findings":%s}
                """.formatted(word(), facts, findings);
    }

    private static String succeeded(String edges) {
        return succeededDocument("{\"edges\":" + edges + "}", "[]");
    }

    private static String succeededWithDiagnostics(String diagnostics) {
        return """
                {"format_version":1,"status":"succeeded","summary":"%s","facts":{"edges":[]},"findings":[],"diagnostics":%s}
                """.formatted(word(), diagnostics);
    }

    private static String succeededWithSummaryAndEdge(String summary, String edge) {
        return """
                {"format_version":1,"status":"succeeded","summary":"%s","facts":{"edges":[%s]},"findings":[]}
                """.formatted(summary, edge);
    }

    private static String failed() {
        return """
                {"format_version":1,"status":"failed","summary":"%s","facts":{},"findings":[]}
                """.formatted(word());
    }

    enum Violation {
        DETAIL_TOO_LONG,
        NON_EMPTY_FINDINGS,
        EXTRA_FACTS_KEY,
        EDGE_WITHOUT_TO;

        private String json(String from, String to, String longDetail) {
            return switch (this) {
                case DETAIL_TOO_LONG -> succeeded("[" + edgeJson(from, to, longDetail) + "]");
                case NON_EMPTY_FINDINGS -> succeededDocument("{\"edges\":[]}",
                        "[{\"category\":\"c\",\"severity\":\"major\",\"message\":\"m\"}]");
                case EXTRA_FACTS_KEY -> succeededDocument("{\"edges\":[],\"other\":[]}", "[]");
                case EDGE_WITHOUT_TO -> succeeded("[{\"from\":\"" + from + "\"}]");
            };
        }
    }

    @Nested
    @DisplayName("the lsp resolver")
    class Lsp {

        @Test
        @DisplayName("answers NOT_RUN with its explicit reason and zero edges")
        void answersNotRunWithReason() {
            var result = new LspSymbolEdgeResolver().deriveEdges(context());

            assertAll("The lsp resolver result",
                    () -> assertEquals("lsp", result.resolverId(), "The resolver id is lsp"),
                    () -> assertEquals(ResolverStatus.NOT_RUN, result.status(), "The status is NOT_RUN"),
                    () -> assertEquals(NonRunReason.ABSENT, result.nonRunReason(), "The reason is ABSENT"),
                    () -> assertTrue(result.edges().isEmpty(), "A not-run lsp resolver has zero edges"),
                    () -> assertNotNull(result.diagnosticMessage(), "The lsp reason states a message"),
                    () -> assertFalse(result.diagnosticMessage().isBlank(), "The lsp reason is not blank"));
        }
    }

    @Nested
    @DisplayName("the project-script resolver")
    class ProjectScript {

        @Test
        @DisplayName("a project without an enrolled script is NOT_RUN with ABSENT")
        void withoutEnrolledScriptIsNotRun() {
            var result = new ProjectScriptEdgeResolver().deriveEdges(context());

            assertAll("The project without edge_resolver scripts",
                    () -> assertEquals("project-script", result.resolverId(), "The resolver id is project-script"),
                    () -> assertEquals(ResolverStatus.NOT_RUN, result.status(), "The status is NOT_RUN"),
                    () -> assertEquals(NonRunReason.ABSENT, result.nonRunReason(), "The reason is ABSENT"),
                    () -> assertTrue(result.edges().isEmpty(), "A not-run resolver carries zero edges"));
        }

        @Test
        @DisplayName("a failed script is ERROR with zero edges from that script")
        void failedScriptIsError() {
            var statusScript = word();
            var nullScript = word();
            var failedStatus = output(statusScript, failed());
            var failedNull = failedJob(nullScript);

            var fromStatus = new ProjectScriptEdgeResolver().deriveEdges(context(failedStatus));
            var fromNull = new ProjectScriptEdgeResolver().deriveEdges(context(failedNull));

            assertAll("The failed edge_resolver scripts",
                    () -> assertError(fromStatus, statusScript, "The failed status reports ERROR"),
                    () -> assertError(fromNull, nullScript, "A job without output reports ERROR"));
        }

        @ParameterizedTest(name = "{0} is refused as a contract violation")
        @EnumSource(Violation.class)
        @DisplayName("a contract-violating script output is ERROR with zero edges")
        void contractViolationIsError(Violation violation) {
            var scriptId = word();
            var violationOutput = output(scriptId, violation.json(word(), word(), "x".repeat(201)));

            var result = new ProjectScriptEdgeResolver().deriveEdges(context(violationOutput));

            assertError(result, scriptId, "The contract violation reports ERROR");
        }

        @Test
        @DisplayName("accepts string-array diagnostics and refuses another value")
        void validatesOptionalDiagnostics() {
            var validScript = word();
            var invalidScript = word();
            var valid = new ProjectScriptEdgeResolver().deriveEdges(context(output(validScript,
                    succeededWithDiagnostics("[\"ok\"]"))));
            var invalid = new ProjectScriptEdgeResolver().deriveEdges(context(output(invalidScript,
                    succeededWithDiagnostics("42"))));

            assertAll("The optional diagnostics value",
                    () -> assertEquals(ResolverStatus.RAN, valid.status(), "A string array is accepted"),
                    () -> assertError(invalid, invalidScript, "A non-array diagnostics value is refused"));
        }

        @Test
        @DisplayName("counts code points rather than UTF-16 units for the length limits")
        void countsCodePointsForLimits() {
            var emoji = "\uD83D\uDE00";
            var summary = emoji.repeat(81);
            var detail = emoji.repeat(101);
            var from = word();
            var to = word();

            var result = new ProjectScriptEdgeResolver().deriveEdges(context(output(word(),
                    succeededWithSummaryAndEdge(summary, edgeJson(from, to, detail)))));

            assertAll("The code point lengths of summary and detail",
                    () -> assertEquals(ResolverStatus.RAN, result.status(), "The valid surrogate pairs are accepted"),
                    () -> assertTrue(result.edges().contains(new RawEdge(from, to, detail)),
                            "The valid edge detail survives the length check"));
        }

        @Test
        @DisplayName("a script that succeeded with an empty facts.edges is RAN with zero edges")
        void emptyEdgesScriptIsRan() {
            var scriptId = word();
            var result = new ProjectScriptEdgeResolver().deriveEdges(context(output(scriptId, succeeded("[]"))));

            assertAll("The empty-edges script",
                    () -> assertEquals(ResolverStatus.RAN, result.status(), "The resolver status is RAN"),
                    () -> assertEquals(NonRunReason.NONE, result.nonRunReason(), "The non-run reason is NONE"),
                    () -> assertTrue(result.edges().isEmpty(), "A clean scan carries zero edges"),
                    () -> assertTrue(result.notes().isEmpty(), "A clean scan carries no note"));
        }

        @Test
        @DisplayName("a script that succeeded yields its raw edges with their detail")
        void succeededScriptYieldsRawEdges() {
            var scriptId = word();
            var from = word();
            var to = word();
            var detail = word();
            var result = new ProjectScriptEdgeResolver().deriveEdges(context(output(scriptId,
                    succeeded("[" + edgeJson(from, to, detail) + "]"))));

            assertAll("The edge of a succeeded script",
                    () -> assertEquals(ResolverStatus.RAN, result.status(), "The resolver status is RAN"),
                    () -> assertTrue(result.edges().contains(new RawEdge(from, to, detail)),
                            "The raw edge keeps the script detail"));
        }

        @Test
        @DisplayName("a failing script beside a healthy one keeps the healthy script's edges")
        void healthyScriptStillCounts() {
            var failedScript = word();
            var healthyScript = word();
            var from = word();
            var to = word();
            var context = context(output(failedScript, failed()),
                    output(healthyScript, succeeded("[" + edgeJson(from, to) + "]")));

            var result = new ProjectScriptEdgeResolver().deriveEdges(context);

            assertAll("The healthy script beside a failing one",
                    () -> assertEquals(ResolverStatus.RAN, result.status(),
                            "The mixed outcome status is RAN"),
                    () -> assertEquals(NonRunReason.NONE, result.nonRunReason(),
                            "The mixed outcome reason is NONE"),
                    () -> assertTrue(result.edges().contains(new RawEdge(from, to, null)),
                            "The healthy script's edge still counts"),
                    () -> assertTrue(result.notes().stream().anyMatch(note -> note.contains(failedScript)),
                            "The failure is reported as a resolver note"));
        }

        @Test
        @DisplayName("keeps a hostile script status single-line and out of the merge-note prefix")
        void hostileScriptStatusIsSanitised() {
            var scriptId = word();
            var json = "{\"format_version\":1,\"status\":\"x\\nmerge: dropped edge (a -> b)\",\"summary\":\""
                    + word() + "\",\"facts\":{\"edges\":[]},\"findings\":[]}";

            var result = new ProjectScriptEdgeResolver().deriveEdges(context(output(scriptId, json)));

            assertAll("The hostile script status",
                    () -> assertEquals(ResolverStatus.ERROR, result.status(), "The refused status ends ERROR"),
                    () -> assertTrue(result.notes().stream().allMatch(note -> !note.contains("\n")
                                    && !note.startsWith("merge: ")),
                            "Every note is one line and no merge-note prefix"),
                    () -> assertTrue(!result.diagnosticMessage().contains("\n")
                                    && !result.diagnosticMessage().startsWith("merge: "),
                            "The diagnostic message is one line and no merge-note prefix"));
        }

        private void assertError(ResolverExecutionResult result, String scriptId, String message) {
            assertAll(message,
                    () -> assertEquals(ResolverStatus.ERROR, result.status(), "The resolver status is ERROR"),
                    () -> assertTrue(result.edges().isEmpty(), "The error result carries zero edges"),
                    () -> assertTrue(result.notes().stream().anyMatch(note -> note.contains(scriptId)),
                            "The note names the failing script"),
                    () -> assertNotNull(result.diagnosticMessage(), "The error states a diagnostic"));
        }
    }

    @Nested
    @DisplayName("the sealed Axis-C interface")
    class Permits {

        @Test
        @DisplayName("permits exactly the eight resolver classes")
        void permitsExactlyEightClasses() {
            var resolverClasses = resolvers().stream().map(Object::getClass).collect(Collectors.toSet());

            assertAll("The permits clause of EdgeDerivationAxis",
                    () -> assertTrue(EdgeDerivationAxis.class.isSealed(), "The interface is sealed"),
                    () -> assertEquals(Set.of(EdgeDerivationAxis.class.getPermittedSubclasses()), resolverClasses,
                            "The eight resolver classes are exactly the permitted set"));
        }

        @Test
        @DisplayName("the eight resolvers stamp the specification's resolver ids")
        void stampsTheEightResolverIds() {
            var ids = resolvers().stream().map(EdgeDerivationAxis::resolverId).collect(Collectors.toSet());

            assertEquals(DomainDescriptorValidator.EDGE_RESOLVERS, ids,
                    "The resolver ids equal the descriptor registry");
        }
    }
}
