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

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.role.corpus.JsonValue;

/**
 * The {@code lsp} and {@code project-script} Axis-C resolvers and the sealed Axis-C interface (Domain Extensions §
 * Four-Axis Domain Architecture; § Out-of-Process Project Script Jobs, {@code edge_resolver} Output): {@code lsp} is
 * {@code NOT_RUN} with its reason, a failing script, a contract-violating script, an empty-edges script and a project
 * without scripts each report their specified status, and the interface permits exactly the eight resolver classes.
 * <p>
 * The project-script JSON documents are the wire contract of the output schema; the eight class and resolver-id names
 * are the specification's contract.
 */
@DisplayName("LSP and project-script resolvers")
class LspAndProjectScriptResolversTest {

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

    private static String succeeded(String edges) {
        return """
                {"format_version":1,"status":"succeeded","summary":"scan complete","facts":{"edges":%s},"findings":[]}
                """.formatted(edges);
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
            var failedStatus = output("script-a", """
                    {"format_version":1,"status":"failed","summary":"scan failed","facts":{},"findings":[]}
                    """);
            var failedNull = failedJob("script-b");

            var fromStatus = new ProjectScriptEdgeResolver().deriveEdges(context(failedStatus));
            var fromNull = new ProjectScriptEdgeResolver().deriveEdges(context(failedNull));

            assertAll("The failed edge_resolver scripts",
                    () -> assertError(fromStatus, "script-a", "The failed status reports ERROR"),
                    () -> assertError(fromNull, "script-b", "A job without output reports ERROR"));
        }

        @Test
        @DisplayName("a contract-violating script output is ERROR with zero edges")
        void contractViolationIsError() {
            var longDetail = "x".repeat(201);
            var violations = List.of(
                    output("script-detail", succeeded("[{\"from\":\"a\",\"to\":\"b\",\"detail\":\"" + longDetail
                            + "\"}]")),
                    output("script-findings", """
                            {"format_version":1,"status":"succeeded","summary":"scan complete","facts":{"edges":[]},"findings":[
                            {"category":"c","severity":"major","message":"m"}]}
                            """),
                    output("script-facts", """
                            {"format_version":1,"status":"succeeded","summary":"scan complete","facts":{"edges":[],"other":[]},"findings":[]}
                            """),
                    output("script-shape", """
                            {"format_version":1,"status":"succeeded","summary":"scan complete","facts":{"edges":[{"from":"a"}]},"findings":[]}
                            """));
            for (var violation : violations) {
                var result = new ProjectScriptEdgeResolver().deriveEdges(context(violation));

                assertError(result, violation.scriptId(), "The contract violation reports ERROR");
            }
        }

        @Test
        @DisplayName("a script that succeeded with an empty facts.edges is RAN with zero edges")
        void emptyEdgesScriptIsRan() {
            var result = new ProjectScriptEdgeResolver().deriveEdges(context(output("script-empty",
                    succeeded("[]"))));

            assertAll("The empty-edges script",
                    () -> assertEquals(ResolverStatus.RAN, result.status(), "The resolver status is RAN"),
                    () -> assertEquals(NonRunReason.NONE, result.nonRunReason(), "The non-run reason is NONE"),
                    () -> assertTrue(result.edges().isEmpty(), "A clean scan carries zero edges"),
                    () -> assertTrue(result.notes().isEmpty(), "A clean scan carries no note"));
        }

        @Test
        @DisplayName("a script that succeeded yields its raw edges with their detail")
        void succeededScriptYieldsRawEdges() {
            var result = new ProjectScriptEdgeResolver().deriveEdges(context(output("script-edges",
                    succeeded("[{\"from\":\"a\",\"to\":\"b\",\"detail\":\"import b\"}]"))));

            assertAll("The edge of a succeeded script",
                    () -> assertEquals(ResolverStatus.RAN, result.status(), "The resolver status is RAN"),
                    () -> assertTrue(result.edges().contains(new RawEdge("a", "b", "import b")),
                            "The raw edge keeps the script detail"));
        }

        @Test
        @DisplayName("a failing script beside a healthy one keeps the healthy script's edges")
        void healthyScriptStillCounts() {
            var context = context(
                    output("script-failed", """
                            {"format_version":1,"status":"failed","summary":"scan failed","facts":{},"findings":[]}
                            """),
                    output("script-healthy", succeeded("[{\"from\":\"a\",\"to\":\"b\"}]")));

            var result = new ProjectScriptEdgeResolver().deriveEdges(context);

            assertAll("The healthy script beside a failing one",
                    () -> assertEquals(ResolverStatus.RAN, result.status(),
                            "The mixed outcome status is RAN"),
                    () -> assertEquals(NonRunReason.NONE, result.nonRunReason(),
                            "The mixed outcome reason is NONE"),
                    () -> assertTrue(result.edges().contains(new RawEdge("a", "b", null)),
                            "The healthy script's edge still counts"),
                    () -> assertTrue(result.notes().stream().anyMatch(note -> note.contains("script-failed")),
                            "The failure is reported as a resolver note"));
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
            var expected = Set.of(MavenEdgeResolver.class, GradleEdgeResolver.class, NpmEdgeResolver.class,
                    PyprojectEdgeResolver.class, MarkdownCrossRefResolver.class, DocumentationCrossRefResolver.class,
                    LspSymbolEdgeResolver.class, ProjectScriptEdgeResolver.class);

            assertAll("The permits clause of EdgeDerivationAxis",
                    () -> assertTrue(EdgeDerivationAxis.class.isSealed(), "The interface is sealed"),
                    () -> assertEquals(expected, Set.of(EdgeDerivationAxis.class.getPermittedSubclasses()),
                            "The eight resolver classes are exactly the permitted set"));
        }

        @Test
        @DisplayName("the eight resolvers stamp the specification's resolver ids")
        void stampsTheEightResolverIds() {
            var ids = Set.of(new MavenEdgeResolver().resolverId(), new GradleEdgeResolver().resolverId(),
                    new NpmEdgeResolver().resolverId(), new PyprojectEdgeResolver().resolverId(),
                    new MarkdownCrossRefResolver().resolverId(), new DocumentationCrossRefResolver().resolverId(),
                    new LspSymbolEdgeResolver().resolverId(), new ProjectScriptEdgeResolver().resolverId());
            var expected = Set.of("maven", "gradle", "npm", "pyproject", "markdown", "documentation", "lsp",
                    "project-script");

            assertEquals(expected, ids, "The eight resolver ids are the specification's set");
        }
    }
}
