/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.github;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import mockwebserver3.MockResponse;
import mockwebserver3.RecordedRequest;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import de.planmarshall.core.analysis.AnalysisOutcome;
import de.planmarshall.core.analysis.AnalysisResult.CountStatus;
import de.planmarshall.core.analysis.AnalysisStatus;
import de.planmarshall.core.analysis.Completeness;
import de.planmarshall.core.findings.Disposition;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingRegistry;
import de.planmarshall.core.findings.FindingScope;
import de.planmarshall.core.findings.FindingSourceKey;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.FindingStatus;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ResolveState;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.SuppressReason;
import de.planmarshall.core.findings.Transmission;
import de.planmarshall.core.findings.TransmitOutcome;
import de.planmarshall.core.findings.TransmitReason;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.routing.Routing;
import de.planmarshall.provider.ci.CheckRuns;
import de.planmarshall.provider.ci.CiProvider;
import de.planmarshall.provider.ci.PullRequest;
import de.planmarshall.provider.ci.PullRequestObservation;
import de.planmarshall.provider.ci.PullRequestRef;
import de.planmarshall.provider.ci.RepositoryRef;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Json;
import de.planmarshall.provider.http.Result;
import de.planmarshall.provider.http.testing.generators.HttpGenerators;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The {@code github-code-scanning} adapter over the code scanning fixtures and a mock GitHub API.
 * <p>
 * The fixtures are hand-authored from GitHub's code scanning REST documentation wire shapes; no live GitHub response is
 * captured. The fixture values are contract data: the pull request number {@code 12} and head commit
 * {@code 1111...1111} are the references the fixtures name; the tool names {@code tool-a} and
 * {@code tool-b} are the configured tools of the scenario. Owners and repository names are generated. The
 * {@link CiProvider} is an EasyMock double, the one source of the head's {@code ci.checks} answer.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("github-code-scanning provider")
class GitHubCodeScanningProviderTest {

    private static final int PR = 12;
    private static final String HEAD = "1111111111111111111111111111111111111111";
    private static final String TOOL_A = "tool-a";
    private static final String TOOL_B = "tool-b";
    private static final List<String> CONFIGURED_TOOLS = List.of(TOOL_A, TOOL_B);
    private static final Instant AT = Instant.parse("2026-12-16T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);
    /** Contract: the reference spellings the fixtures and GitHub's wire use for the pull request and the base. */
    private static final String MERGE_REF = "refs/pull/12/merge";
    private static final String BASE_REF = "refs/heads/main";
    private static final String OTHER_REF = "refs/heads/other";

    private final Routing routing = new Routing();
    private final Map<String, MockResponse> patches = new ConcurrentHashMap<>();
    private final List<RecordedRequest> patchRequests = new CopyOnWriteArrayList<>();
    private String owner;
    private String repositoryName;
    private String readToken;
    private String writeToken;
    private String planId;
    private RepositoryRef repository;
    private HttpClient readHttp;
    private HttpClient writeHttp;
    private GitHubCodeScanningProvider provider;
    private CiProvider ci;

    ModuleDispatcherElement dispatcher() {
        var routed = routing.dispatcher("/", HttpMethodMapper.GET, HttpMethodMapper.POST, HttpMethodMapper.PUT);
        return new ModuleDispatcherElement() {
            @Override
            public String getBaseUrl() {
                return "/";
            }

            @Override
            public Optional<MockResponse> handleGet(RecordedRequest request) {
                return routed.handleGet(request);
            }

            @Override
            public Optional<MockResponse> handlePost(RecordedRequest request) {
                return routed.handlePost(request);
            }

            @Override
            public Optional<MockResponse> handlePut(RecordedRequest request) {
                return routed.handlePut(request);
            }

            @Override
            public Optional<MockResponse> handlePatch(RecordedRequest request) {
                patchRequests.add(request);
                return Optional.ofNullable(patches.remove(request.getTarget()));
            }

            @Override
            public Set<HttpMethodMapper> supportedMethods() {
                return Set.of(HttpMethodMapper.GET, HttpMethodMapper.POST, HttpMethodMapper.PUT,
                        HttpMethodMapper.PATCH);
            }
        };
    }

    @BeforeEach
    void setUp(URIBuilder uriBuilder) {
        URI root = uriBuilder.build();
        var base = URI.create(root.getScheme() + "://" + root.getHost() + ":" + root.getPort() + "/");
        owner = CoreGenerators.lowerCaseWords(4, 12).next();
        repositoryName = CoreGenerators.lowerCaseWords(4, 12).next();
        readToken = "ghs_read_" + CoreGenerators.lowerCaseWords(4, 12).next();
        writeToken = "ghs_write_" + CoreGenerators.lowerCaseWords(4, 12).next();
        planId = "plan-" + CoreGenerators.lowerCaseWords(4, 12).next();
        repository = RepositoryRef.builder().forge("github").origin("https://github.example").ownerOrPath(owner)
                .name(repositoryName).build();
        readHttp = new HttpClient(HttpGenerators.endpointAt(base).next(), () -> Optional.of(readToken),
                InstallationTokens.HEADERS);
        writeHttp = new HttpClient(HttpGenerators.endpointAt(base).next(), () -> Optional.of(writeToken),
                InstallationTokens.HEADERS);
        ci = createMock(CiProvider.class);
        provider = new GitHubCodeScanningProvider(repository, CONFIGURED_TOOLS,
                new GitHubClient(readHttp, GitHubClient.GRAPHQL_PATH),
                new GitHubClient(writeHttp, GitHubClient.GRAPHQL_PATH), ci, planId, CLOCK);
    }

    @AfterEach
    void tearDown() {
        readHttp.close();
        writeHttp.close();
    }

    private String alertsTarget() {
        return "/repos/" + owner + "/" + repositoryName
                + "/code-scanning/alerts?state=open&ref=refs%2Fpull%2F12%2Fmerge&per_page=100";
    }

    private String instancesTarget(int alertNumber) {
        return "/repos/" + owner + "/" + repositoryName + "/code-scanning/alerts/" + alertNumber
                + "/instances?per_page=100";
    }

    private String analysesTarget(String tool) {
        return "/repos/" + owner + "/" + repositoryName + "/code-scanning/analyses?ref=" + HEAD + "&tool_name="
                + tool + "&per_page=100";
    }

    private void on(String target, MockResponse response) {
        routing.on("GET", target, response);
    }

    private void onJson(String target, int status, String body) {
        on(target, Routing.json(status, body));
    }

    /** The fixtures are hand-authored contract data: GitHub's documented code scanning wire shapes. */
    private static String fixture(String name) {
        String path = "code-scanning/" + name;
        try (var in = GitHubCodeScanningProviderTest.class.getResourceAsStream(path)) {
            assertNotNull(in, "the code scanning fixture should be readable");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new UncheckedIOException("the code scanning fixture should be readable", exception);
        }
    }

    private static List<Integer> configuredAlertNumbers(String alertsFixture) {
        Object root = Json.parse(fixture(alertsFixture)).orElseThrow();
        if (!(root instanceof List<?> alerts)) {
            return List.of();
        }
        var numbers = new ArrayList<Integer>();
        for (Object alert : alerts) {
            if (!CONFIGURED_TOOLS.contains(Json.string(alert, "tool", "name").orElse(""))) {
                continue;
            }
            Json.string(alert, "number").map(Integer::valueOf).ifPresent(numbers::add);
        }
        return List.copyOf(numbers);
    }

    private void primeInstanceRoutes(String alertsFixture, Set<Integer> overridden) {
        for (int alert : configuredAlertNumbers(alertsFixture)) {
            if (!overridden.contains(alert)) {
                onJson(instancesTarget(alert), 200,
                        fixture(alert == 201 ? "alert-201-instances.json" : "alert-101-instances.json"));
            }
        }
    }

    private void primeTwoToolsAlerts(String alertsFixture) {
        onJson(alertsTarget(), 200, fixture(alertsFixture));
        primeInstanceRoutes(alertsFixture, Set.of());
    }

    private void primeAnalyses(String tool, String fixture) {
        onJson(analysesTarget(tool), 200, fixture(fixture));
    }

    private static CheckRuns completedChecks() {
        return CheckRuns.complete(List.of(new CheckRuns.Check("build", CheckRuns.State.COMPLETED,
                CheckRuns.Conclusion.SUCCESS)));
    }

    private FindingScope target() {
        return FindingScope.pullRequest(HEAD, PR);
    }

    private static PullRequestObservation observation() {
        // Contract: the observation names the base branch "main", the branch the fixtures' instances reference.
        return PullRequestObservation.builder().prState(PullRequest.State.OPEN).baseBranch("main")
                .queueState(PullRequestObservation.QueueState.NOT_QUEUED).headSha(HEAD).observedAt(AT).build();
    }

    private void expectPrObserve() {
        expect(ci.prObserve(new PullRequestRef(repository, PR))).andReturn(Result.ok(observation()));
    }

    /** The instance wire shape: GitHub documents the alert-instances list as objects with a ref and a commit. */
    private static String instancesOf(String... refs) {
        var entries = new ArrayList<String>();
        for (String ref : refs) {
            entries.add("{\"ref\":\"" + ref + "\",\"commit_sha\":\"" + HEAD + "\"}");
        }
        return "[" + String.join(",", entries) + "]";
    }

    /** Contract: one open code-scanning alert document of tool-b, the wire shape the alert list returns. */
    private static final String ONE_TOOL_B_ALERT = "[{\"number\":201,\"state\":\"open\",\"rule\":"
            + "{\"id\":\"js/dom-xss\",\"severity\":\"error\",\"security_severity_level\":\"high\"},"
            + "\"tool\":{\"name\":\"tool-b\",\"version\":\"0.9.1\"},\"most_recent_instance\":"
            + "{\"location\":{\"path\":\"web/app.js\",\"start_line\":21},\"message\":{\"text\":\"Untrusted\"}}}]";

    /** Contract: one open code-scanning alert document of tool-a, the wire shape the alert list returns. */
    private static final String ONE_TOOL_A_ALERT = "[{\"number\":101,\"state\":\"open\",\"rule\":"
            + "{\"id\":\"java/sql-injection\",\"severity\":\"error\",\"security_severity_level\":\"high\"},"
            + "\"tool\":{\"name\":\"tool-a\",\"version\":\"1.2.3\"},\"most_recent_instance\":"
            + "{\"location\":{\"path\":\"src/main/java/App.java\",\"start_line\":42},"
            + "\"message\":{\"text\":\"Unsanitized input reaches SQL execution\"}}}]";

    @Nested
    @DisplayName("analysis.status")
    class Status {

        ModuleDispatcherElement getModuleDispatcher() {
            return dispatcher();
        }

        @Test
        @DisplayName("answers undecidable naming tool-b once CI completed and tool-b did not upload for head")
        void missingToolAfterCiIsUndecidable() {
            primeAnalyses(TOOL_A, "analyses-tool-a-head.json");
            primeAnalyses(TOOL_B, "analyses-tool-b-older.json");
            expect(ci.checks(repository, HEAD)).andReturn(Result.ok(completedChecks()));
            replay(ci);

            var result = provider.status(target());

            assertAll("the missing-tool status",
                    () -> assertEquals(AnalysisOutcome.OK, result.outcome(), "the status call should be ok"),
                    () -> assertEquals(AnalysisStatus.UNDECIDABLE, result.value().status(),
                            "the status is undecidable, never passed"),
                    () -> assertEquals(CountStatus.INDETERMINATE, result.value().countStatus(),
                            "the issue count is indeterminate"),
                    () -> assertNull(result.value().newCodeIssueCount(),
                            "an indeterminate count carries no number"),
                    () -> assertTrue(result.value().analysisRef().contains(TOOL_B),
                            "the status names the missing tool"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("answers running when the complete check read holds no check at all")
        void emptyCompleteCheckListKeepsMissingToolRunning() {
            primeAnalyses(TOOL_A, "analyses-tool-a-head.json");
            primeAnalyses(TOOL_B, "analyses-tool-b-older.json");
            expect(ci.checks(repository, HEAD)).andReturn(Result.ok(CheckRuns.complete(List.of())));
            replay(ci);

            var result = provider.status(target());

            assertAll("the empty check list",
                    () -> assertEquals(AnalysisOutcome.OK, result.outcome(), "the status call is answered"),
                    () -> assertEquals(AnalysisStatus.RUNNING, result.value().status(),
                            "a complete read without a check is not CI complete"),
                    () -> assertEquals(CountStatus.INDETERMINATE, result.value().countStatus(),
                            "the running count is indeterminate"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("does not count an analysis whose tool is not the configured tool")
        void analysisOfAnotherToolIsNotThatToolsReport() {
            onJson(analysesTarget(TOOL_A), 200,
                    fixture("analyses-tool-a-head.json").replace("\"name\": \"tool-a\"",
                            "\"name\": \"tool-other\""));
            primeAnalyses(TOOL_B, "analyses-tool-b-head.json");
            onJson(alertsTarget(), 200, "[]");
            expect(ci.checks(repository, HEAD)).andReturn(Result.ok(completedChecks()));
            replay(ci);

            var result = provider.status(target());

            assertAll("the foreign-tool analysis",
                    () -> assertEquals(AnalysisStatus.UNDECIDABLE, result.value().status(),
                            "a foreign tool's analysis leaves the configured tool missing"),
                    () -> assertTrue(result.value().analysisRef().contains(TOOL_A),
                            "the status names the configured tool"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("never answers passed while an alert has an empty instances list")
        void emptyInstancesListIsNeverPassed() {
            primeAnalyses(TOOL_A, "analyses-tool-a-head.json");
            primeAnalyses(TOOL_B, "analyses-tool-b-head.json");
            onJson(alertsTarget(), 200, ONE_TOOL_B_ALERT);
            onJson(instancesTarget(201), 200, "[]");
            expectPrObserve();
            replay(ci);

            var result = provider.status(target());

            assertAll("the empty instances list",
                    () -> assertEquals(AnalysisStatus.UNDECIDABLE, result.value().status(),
                            "an empty instances list is never passed"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("PM-WATCH-PHASE-120: B missed head, A's alert is served and a poll files no duplicate")
        void watchPhase120Scenario() {
            primeAnalyses(TOOL_A, "analyses-tool-a-head.json");
            primeAnalyses(TOOL_B, "analyses-tool-b-older.json");
            onJson(alertsTarget(), 200, ONE_TOOL_A_ALERT);
            onJson(alertsTarget(), 200, ONE_TOOL_A_ALERT);
            onJson(instancesTarget(101), 200, fixture("alert-101-instances.json"));
            onJson(instancesTarget(101), 200, fixture("alert-101-instances.json"));
            expect(ci.checks(repository, HEAD)).andReturn(Result.ok(completedChecks()));
            expectPrObserve();
            expectPrObserve();
            replay(ci);

            var status = provider.status(target());
            var first = provider.issues(target());
            var second = provider.issues(target());

            assertAll("the PM-WATCH-PHASE-120 scenario",
                    () -> assertEquals(AnalysisStatus.UNDECIDABLE, status.value().status(),
                            "the status is undecidable while B missed the head"),
                    () -> assertTrue(status.value().analysisRef().contains(TOOL_B),
                            "the status names the missing tool-b"),
                    () -> assertEquals(1, first.value().size(), "tool A's alert is served and read"),
                    () -> assertEquals("101", issueKey(first.value().getFirst()),
                            "the served alert keeps its alert number"),
                    () -> assertEquals(first.value().size(), second.value().size(),
                            "the second poll returns the same number of findings"),
                    () -> assertEquals(first.value().stream().map(GitHubCodeScanningProviderTest::issueKey).toList(),
                            second.value().stream().map(GitHubCodeScanningProviderTest::issueKey).toList(),
                            "the second poll returns the same issue keys"),
                    () -> assertEquals(second.value().size(), second.value().stream()
                                    .map(GitHubCodeScanningProviderTest::issueKey).distinct().count(),
                            "the second poll files no duplicate issue key"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("answers running while the head CI is not complete or the check read is incomplete")
        void missingToolBeforeCiCompleteIsRunning() {
            primeAnalyses(TOOL_A, "analyses-tool-a-head.json");
            primeAnalyses(TOOL_A, "analyses-tool-a-head.json");
            primeAnalyses(TOOL_B, "analyses-tool-b-older.json");
            primeAnalyses(TOOL_B, "analyses-tool-b-older.json");
            var inProgress = CheckRuns.complete(List.of(new CheckRuns.Check("build", CheckRuns.State.IN_PROGRESS,
                    CheckRuns.Conclusion.NONE)));
            var cutComplete = CheckRuns.incomplete(List.of(new CheckRuns.Check("build", CheckRuns.State.COMPLETED,
                    CheckRuns.Conclusion.SUCCESS)), "the check-run read reached its page cap");
            expect(ci.checks(repository, HEAD)).andReturn(Result.ok(inProgress));
            expect(ci.checks(repository, HEAD)).andReturn(Result.ok(cutComplete));
            replay(ci);

            var running = provider.status(target());
            var incomplete = provider.status(target());

            assertAll("the running statuses",
                    () -> assertEquals(AnalysisStatus.RUNNING, running.value().status(),
                            "a pending check keeps the status running"),
                    () -> assertEquals(AnalysisStatus.RUNNING, incomplete.value().status(),
                            "an incomplete check read is never CI complete"),
                    () -> assertEquals(CountStatus.INDETERMINATE, running.value().countStatus(),
                            "the running count is indeterminate"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("answers passed with the matched control of B's head upload and A's alert fixed")
        void passedControl() {
            primeAnalyses(TOOL_A, "analyses-tool-a-head.json");
            primeAnalyses(TOOL_B, "analyses-tool-b-head.json");
            primeTwoToolsAlerts("base-only-alerts.json");
            expectPrObserve();
            replay(ci);

            var result = provider.status(target());

            assertAll("the passed status",
                    () -> assertEquals(AnalysisOutcome.OK, result.outcome(), "the status call should be ok"),
                    () -> assertEquals(AnalysisStatus.PASSED, result.value().status(),
                            "every tool reported and no issue is open"),
                    () -> assertEquals(CountStatus.MEASURED, result.value().countStatus(),
                            "the zero count is measured"),
                    () -> assertEquals(0L, result.value().newCodeIssueCount(),
                            "the measured count is zero"),
                    () -> assertNull(result.value().analysisRef(), "a passed status names no tool"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("answers findings when a configured alert of the pull request is open")
        void openIssuesMakeFindings() {
            primeAnalyses(TOOL_A, "analyses-tool-a-head.json");
            primeAnalyses(TOOL_B, "analyses-tool-b-head.json");
            primeTwoToolsAlerts("two-tools-alerts.json");
            expectPrObserve();
            replay(ci);

            var result = provider.status(target());

            assertAll("the findings status",
                    () -> assertEquals(AnalysisStatus.FINDINGS, result.value().status(),
                            "open alerts make the status findings"),
                    () -> assertEquals(CountStatus.MEASURED, result.value().countStatus(),
                            "the findings count is measured"),
                    () -> assertEquals(7L, result.value().newCodeIssueCount(),
                            "the seven configured alerts are counted"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("answers undecidable when an analysis reports errors")
        void analysisErrorsAreUndecidable() {
            primeAnalyses(TOOL_A, "analyses-tool-a-head-error.json");
            primeAnalyses(TOOL_B, "analyses-tool-b-head.json");
            replay(ci);

            var result = provider.status(target());

            assertAll("the analysis-error status",
                    () -> assertEquals(AnalysisStatus.UNDECIDABLE, result.value().status(),
                            "an analysis error is undecidable"),
                    () -> assertTrue(result.value().analysisRef().contains(TOOL_A),
                            "the status names the errored tool"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("answers undecidable when an analysis read is cut and incomplete")
        void incompleteAnalysisReadIsUndecidable() {
            on(analysesTarget(TOOL_A), Routing.response(200, fixture("analyses-tool-a-head.json"),
                    Map.of("Content-Type", "application/json",
                            "Link", "<https://elsewhere.invalid/next>; rel=\"next\"")));
            replay(ci);

            var result = provider.status(target());

            assertAll("the incomplete analysis status",
                    () -> assertEquals(AnalysisOutcome.OK, result.outcome(), "the read is an answered value"),
                    () -> assertEquals(AnalysisStatus.UNDECIDABLE, result.value().status(),
                            "an incomplete analysis read is undecidable"),
                    () -> assertEquals("incomplete-analysis-read", result.value().analysisRef(),
                            "the status carries the incomplete-analysis marker"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("answers undecidable when code scanning is not enabled")
        void notEnabledIsUndecidable() {
            onJson(analysesTarget(TOOL_A), 403, fixture("code-scanning-not-enabled.json"));
            replay(ci);

            var result = provider.status(target());

            assertAll("the not-enabled status",
                    () -> assertEquals(AnalysisOutcome.OK, result.outcome(), "the read is an answered value"),
                    () -> assertEquals(AnalysisStatus.UNDECIDABLE, result.value().status(),
                            "not enabled is undecidable, never passed"),
                    () -> assertEquals("code-scanning-not-enabled", result.value().analysisRef(),
                            "the status carries the not-enabled marker"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("maps a failed analysis read to the closed transport outcome")
        void failedAnalysisReadIsTransportOutcome() {
            onJson(analysesTarget(TOOL_A), 401, "{\"message\":\"Bad credentials\"}");
            onJson(analysesTarget(TOOL_A), 403, "{\"message\":\"Resource not accessible by integration\"}");
            onJson(analysesTarget(TOOL_A), 500, "{\"message\":\"Server error\"}");
            replay(ci);

            var unauthorized = provider.status(target());
            var denied = provider.status(target());
            var failed = provider.status(target());

            assertAll("the failed analysis reads",
                    () -> assertEquals(AnalysisOutcome.AUTH_FAILED, unauthorized.outcome(),
                            "an unauthorized read is auth failed"),
                    () -> assertEquals(AnalysisOutcome.PERMISSION_DENIED, denied.outcome(),
                            "a permission refusal is permission denied"),
                    () -> assertEquals(AnalysisOutcome.PROVIDER_UNAVAILABLE, failed.outcome(),
                            "a server failure is provider unavailable"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("answers undecidable for a commit target and an incomplete issue read")
        void commitTargetAndIncompleteIssueRead() {
            primeAnalyses(TOOL_A, "analyses-tool-a-head.json");
            primeAnalyses(TOOL_B, "analyses-tool-b-head.json");
            on(alertsTarget(), Routing.response(200, "[]",
                    Map.of("Content-Type", "application/json",
                            "Link", "<https://elsewhere.invalid/next>; rel=\"next\"")));
            replay(ci);

            var commitStatus = provider.status(FindingScope.commit(HEAD));
            var incomplete = provider.status(target());

            assertAll("the undecidable controls",
                    () -> assertEquals(AnalysisStatus.UNDECIDABLE, commitStatus.value().status(),
                            "a commit target cannot be answered as clean"),
                    () -> assertEquals("pull-request-required", commitStatus.value().analysisRef(),
                            "a commit target names the pull request requirement"),
                    () -> assertEquals(AnalysisStatus.UNDECIDABLE, incomplete.value().status(),
                            "an incomplete issue read is undecidable"),
                    () -> assertEquals("incomplete-issue-read", incomplete.value().analysisRef(),
                            "the incomplete issue read carries its marker"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("answers undecidable when alerts are not enabled or their read fails")
        void alertsNotEnabledOrFailed() {
            primeAnalyses(TOOL_A, "analyses-tool-a-head.json");
            primeAnalyses(TOOL_B, "analyses-tool-b-head.json");
            onJson(alertsTarget(), 403, fixture("code-scanning-not-enabled.json"));
            primeAnalyses(TOOL_A, "analyses-tool-a-head.json");
            primeAnalyses(TOOL_B, "analyses-tool-b-head.json");
            onJson(alertsTarget(), 500, "{\"message\":\"Server error\"}");
            replay(ci);

            var notEnabled = provider.status(target());
            var failed = provider.status(target());

            assertAll("the alert-read controls",
                    () -> assertEquals(AnalysisStatus.UNDECIDABLE, notEnabled.value().status(),
                            "not enabled alerts are undecidable"),
                    () -> assertEquals("code-scanning-not-enabled", notEnabled.value().analysisRef(),
                            "the status names the not-enabled marker"),
                    () -> assertEquals(AnalysisOutcome.PROVIDER_UNAVAILABLE, failed.outcome(),
                            "a failed alerts read is a transport outcome"),
                    () -> verify(ci));
        }
    }

    @Nested
    @DisplayName("analysis.issues")
    class Issues {

        ModuleDispatcherElement getModuleDispatcher() {
            return dispatcher();
        }

        @Test
        @DisplayName("returns the configured alerts the pull request raised with the mapped fields")
        void returnsConfiguredPullRequestAlerts() {
            primeTwoToolsAlerts("two-tools-alerts.json");
            expectPrObserve();
            replay(ci);

            var result = provider.issues(target());

            assertAll("the code scanning issues",
                    () -> assertEquals(AnalysisOutcome.OK, result.outcome(), "the issues call should be ok"),
                    () -> assertEquals(Completeness.COMPLETE, result.completeness(),
                            "every alert and instance page was read"),
                    () -> assertEquals(7, result.value().size(), "seven configured pull-request alerts remain"),
                    () -> assertTrue(result.value().stream().noneMatch(f -> "301".equals(issueKey(f))),
                            "the unconfigured tool alert is ignored"),
                    () -> assertTrue(result.value().stream().noneMatch(f -> "201".equals(issueKey(f))),
                            "the base-branch alert is absent from the issues"),
                    () -> assertTrue(requests().stream().noneMatch(
                                    request -> request.getTarget().contains("/alerts/301/instances")),
                            "the unconfigured tool alert reads no instances"),
                    () -> assertEquals(List.of("101", "102", "103", "104", "105", "106", "107"),
                            result.value().stream().map(GitHubCodeScanningProviderTest::issueKey).toList(),
                            "the findings keep the alert order"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("ignores an unconfigured alert with a null rule id before validating it")
        void unconfiguredAlertWithNullRuleIdIsIgnored() {
            String alerts = "[{\"number\":101,\"tool\":{\"name\":\"tool-a\"},"
                    + "\"rule\":{\"id\":\"java/sql-injection\"},"
                    + "\"most_recent_instance\":{\"location\":{\"path\":\"src/main/java/App.java\","
                    + "\"start_line\":42},\"message\":{\"text\":\"Unsanitized input\"}}},"
                    + "{\"number\":301,\"tool\":{\"name\":\"tool-b-extra\"},\"rule\":{\"id\":null}}]";
            onJson(alertsTarget(), 200, alerts);
            onJson(instancesTarget(101), 200, fixture("alert-101-instances.json"));
            expectPrObserve();
            replay(ci);

            var result = provider.issues(target());

            assertAll("the unconfigured null-rule alert",
                    () -> assertEquals(AnalysisOutcome.OK, result.outcome(), "the issues call is ok"),
                    () -> assertEquals(Completeness.COMPLETE, result.completeness(),
                            "the issues read is complete"),
                    () -> assertEquals(1, result.value().size(), "only the configured tool's alert remains"),
                    () -> assertEquals("101", issueKey(result.value().getFirst()),
                            "the configured alert is reported"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("maps the tool, rule id, location, severity and untrusted text of each finding")
        void mapsTheFindingFields() {
            primeTwoToolsAlerts("two-tools-alerts.json");
            expectPrObserve();
            replay(ci);

            var findings = provider.issues(target()).value();
            var first = findings.getFirst();
            var second = findings.get(1);

            assertAll("the finding fields",
                    () -> assertEquals(FindingSourceKind.ANALYSIS, first.source(),
                            "the finding source is analysis"),
                    () -> assertEquals("github-code-scanning", first.provider(),
                            "the finding names the provider"),
                    () -> assertTrue(first.ruleId().startsWith(TOOL_A + "/java/sql-injection"),
                            "the rule id carries the tool and rule"),
                    () -> assertEquals(PR, first.providerRef().prNumber(),
                            "the provider ref carries the pull request"),
                    () -> assertEquals("101", first.providerRef().issueKey(),
                            "the provider issue key is the alert number"),
                    () -> assertEquals("src/main/java/App.java", first.filePath(),
                            "the finding carries the most recent path"),
                    () -> assertEquals(42, first.line(), "the finding carries the most recent line"),
                    () -> assertEquals(Severity.MAJOR, first.severity(),
                            "the high security severity maps to major"),
                    () -> assertEquals(Severity.CRITICAL, second.severity(),
                            "the critical security severity maps to critical"),
                    () -> assertEquals(Severity.MINOR, findings.get(2).severity(),
                            "the medium security severity maps to minor"),
                    () -> assertEquals(Severity.INFO, findings.get(3).severity(),
                            "the low security severity maps to info"),
                    () -> assertEquals(Severity.MAJOR, findings.get(4).severity(),
                            "the error rule level maps to major"),
                    () -> assertEquals(Severity.MINOR, findings.get(5).severity(),
                            "the warning rule level maps to minor"),
                    () -> assertEquals(Severity.INFO, findings.get(6).severity(),
                            "the note rule level maps to info"),
                    () -> assertEquals("Unsanitized input reaches SQL execution", first.summary(),
                            "the alert message is the summary"),
                    () -> assertEquals("Use a prepared statement with bound parameters.", first.body(),
                            "the rule help is the body"),
                    () -> assertNull(first.screen(), "the provider leaves screening to the server"),
                    () -> assertEquals("F-101", first.findingId(), "the finding id is stable on alert number"),
                    () -> assertEquals(AT, first.createdAt(), "the finding carries the clock instant"));
        }

        @Test
        @DisplayName("files no duplicate on a second poll of the same alerts")
        void secondPollFilesNoDuplicate() {
            primeTwoToolsAlerts("two-tools-alerts.json");
            primeTwoToolsAlerts("two-tools-alerts.json");
            expectPrObserve();
            expectPrObserve();
            replay(ci);

            var first = provider.issues(target()).value();
            var second = provider.issues(target()).value();

            assertAll("the repeated poll",
                    () -> assertEquals(7, first.size(), "the first poll returns seven findings"),
                    () -> assertEquals(first, second, "the second poll returns the same findings"),
                    () -> assertEquals(first.size(),
                            second.stream().map(GitHubCodeScanningProviderTest::issueKey).distinct().count(),
                            "the second poll files no duplicate issue key"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("answers an incomplete issues read when code scanning is not enabled")
        void notEnabledIssuesAreIncomplete() {
            onJson(alertsTarget(), 403, fixture("code-scanning-not-enabled.json"));
            replay(ci);

            var result = provider.issues(target());

            assertAll("the not-enabled issues",
                    () -> assertEquals(AnalysisOutcome.OK, result.outcome(), "the read is an answered value"),
                    () -> assertEquals(Completeness.INCOMPLETE, result.completeness(),
                            "not enabled is never a complete empty list"),
                    () -> assertTrue(result.value().isEmpty(), "not enabled files no finding"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("fails the issue read when the instances read fails or is not enabled")
        void failedOrNotEnabledInstancesRead() {
            onJson(alertsTarget(), 200, fixture("two-tools-alerts.json"));
            onJson(instancesTarget(101), 500, "{\"message\":\"Server error\"}");
            expectPrObserve();
            replay(ci);

            var failed = provider.issues(target());

            assertAll("the failed instances read",
                    () -> assertEquals(AnalysisOutcome.PROVIDER_UNAVAILABLE, failed.outcome(),
                            "a failed instances read fails the issue read"),
                    () -> assertNull(failed.value(), "a transport outcome carries no finding"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("answers an incomplete issues read when an instances read is not enabled")
        void notEnabledInstancesReadIsIncomplete() {
            onJson(alertsTarget(), 200, fixture("two-tools-alerts.json"));
            onJson(instancesTarget(101), 403, fixture("code-scanning-not-enabled.json"));
            expectPrObserve();
            replay(ci);

            var result = provider.issues(target());

            assertAll("the not-enabled instances read",
                    () -> assertEquals(AnalysisOutcome.OK, result.outcome(), "the read is an answered value"),
                    () -> assertEquals(Completeness.INCOMPLETE, result.completeness(),
                            "not-enabled instances make the issue read incomplete"),
                    () -> assertTrue(result.value().isEmpty(), "no finding is filed for the read"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("reports an incomplete issue read from a cut instances read")
        void cutInstancesReadIsIncomplete() {
            onJson(alertsTarget(), 200, fixture("two-tools-alerts.json"));
            on(instancesTarget(101), Routing.response(200, fixture("alert-101-instances.json"),
                    Map.of("Content-Type", "application/json",
                            "Link", "<https://elsewhere.invalid/next>; rel=\"next\"")));
            primeInstanceRoutes("two-tools-alerts.json", Set.of(101));
            expectPrObserve();
            replay(ci);

            var result = provider.issues(target());

            assertAll("the cut instances read",
                    () -> assertEquals(AnalysisOutcome.OK, result.outcome(), "the read is an answered value"),
                    () -> assertEquals(Completeness.INCOMPLETE, result.completeness(),
                            "a cut instances read makes the issue read incomplete"),
                    () -> assertEquals(7, result.value().size(), "a cut instances read still yields its findings"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("keeps an empty instances list as a finding, marks it incomplete and includes a head ref")
        void emptyAndHeadRefInstances() {
            onJson(alertsTarget(), 200, fixture("two-tools-alerts.json"));
            onJson(instancesTarget(101), 200, "[]");
            onJson(instancesTarget(102), 200,
                    fixture("alert-101-instances.json").replace("refs/pull/12/merge", "refs/pull/12/head"));
            primeInstanceRoutes("two-tools-alerts.json", Set.of(101, 102));
            expectPrObserve();
            replay(ci);

            var result = provider.issues(target());

            assertAll("the empty and head-reference instances",
                    () -> assertEquals(AnalysisOutcome.OK, result.outcome(), "the issues call is answered"),
                    () -> assertEquals(Completeness.INCOMPLETE, result.completeness(),
                            "an empty instances list marks the read incomplete"),
                    () -> assertTrue(result.value().stream().anyMatch(f -> "101".equals(issueKey(f))),
                            "an alert with no instance stays a finding"),
                    () -> assertTrue(result.value().stream().anyMatch(f -> "102".equals(issueKey(f))),
                            "a head reference instance is included"),
                    () -> assertEquals(7, result.value().size(), "seven findings remain, 101 to 107"),
                    () -> verify(ci));
        }

        @ParameterizedTest
        @ValueSource(strings = {"merge-first", "base-first"})
        @DisplayName("excludes an alert with a base-branch instance in both instance orders")
        void baseBranchAlertExcludedInBothOrders(String order) {
            String[] refs = "merge-first".equals(order)
                    ? new String[]{MERGE_REF, BASE_REF}
                    : new String[]{BASE_REF, MERGE_REF};
            onJson(alertsTarget(), 200, ONE_TOOL_B_ALERT);
            onJson(instancesTarget(201), 200, instancesOf(refs));
            expectPrObserve();
            replay(ci);

            var result = provider.issues(target());

            assertAll("the base-branch alert",
                    () -> assertEquals(AnalysisOutcome.OK, result.outcome(), "the issue read is answered"),
                    () -> assertEquals(Completeness.COMPLETE, result.completeness(), "the issue read is complete"),
                    () -> assertTrue(result.value().isEmpty(), "the base-branch alert is no finding"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("always prefixes the observed branch name with refs/heads")
        void baseBranchNameIsAlwaysPrefixed() {
            onJson(alertsTarget(), 200, ONE_TOOL_B_ALERT);
            onJson(instancesTarget(201), 200, instancesOf("refs/heads/refs/heads/release"));
            expect(ci.prObserve(new PullRequestRef(repository, PR)))
                    .andReturn(Result.ok(PullRequestObservation.builder().prState(PullRequest.State.OPEN)
                            .baseBranch("refs/heads/release")
                            .queueState(PullRequestObservation.QueueState.NOT_QUEUED).headSha(HEAD).observedAt(AT)
                            .build()));
            replay(ci);

            var result = provider.issues(target());

            assertAll("the prefixed base branch",
                    () -> assertEquals(Completeness.COMPLETE, result.completeness(), "the issue read is complete"),
                    () -> assertTrue(result.value().isEmpty(), "the alert on the qualified base ref is excluded"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("keeps an alert whose only instance is on the pull request as a finding")
        void pullRequestOnlyInstanceIsAFinding() {
            onJson(alertsTarget(), 200, ONE_TOOL_B_ALERT);
            onJson(instancesTarget(201), 200, instancesOf(MERGE_REF));
            expectPrObserve();
            replay(ci);

            var result = provider.issues(target());

            assertAll("the pull-request-only alert",
                    () -> assertEquals(Completeness.COMPLETE, result.completeness(), "the read is complete"),
                    () -> assertEquals(1, result.value().size(), "one finding is returned"),
                    () -> assertEquals("201", issueKey(result.value().getFirst()), "the alert key is 201"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("keeps an alert with an off-branch instance and a pull request instance as a finding")
        void offBranchFirstInstanceWithPullRequestInstanceIsAFinding() {
            onJson(alertsTarget(), 200, ONE_TOOL_B_ALERT);
            onJson(instancesTarget(201), 200, instancesOf(OTHER_REF, MERGE_REF));
            expectPrObserve();
            replay(ci);

            var result = provider.issues(target());

            assertAll("the off-branch alert",
                    () -> assertEquals(Completeness.COMPLETE, result.completeness(), "the read is complete"),
                    () -> assertEquals(1, result.value().size(), "the off-branch alert stays a finding"),
                    () -> assertEquals("201", issueKey(result.value().getFirst()), "the alert key is 201"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("answers an incomplete issues read for a commit target")
        void commitTargetIssuesAreIncomplete() {
            replay(ci);

            var result = provider.issues(FindingScope.commit(HEAD));

            assertAll("the commit target issues",
                    () -> assertEquals(AnalysisOutcome.OK, result.outcome(), "the call is answered"),
                    () -> assertEquals(Completeness.INCOMPLETE, result.completeness(),
                            "a commit target is never a complete issue read"),
                    () -> assertTrue(result.value().isEmpty(), "a commit target files no finding"),
                    () -> verify(ci));
        }
    }

    @Nested
    @DisplayName("dismissal of a SUPPRESS finding")
    class Dismissals {

        ModuleDispatcherElement getModuleDispatcher() {
            return dispatcher();
        }

        private Finding finding(int alertNumber, SuppressReason suppressReason) {
            return Finding.builder()
                    .formatVersion(Finding.FORMAT_VERSION)
                    .findingId("F-" + alertNumber)
                    .source(FindingSourceKind.ANALYSIS)
                    .provider(GitHubCodeScanningProvider.PROVIDER_ID)
                    .providerRef(Finding.ProviderRef.builder().prNumber(PR).issueKey(String.valueOf(alertNumber))
                            .build())
                    .ruleId(TOOL_A + "/java/sql-injection")
                    .severity(Severity.MAJOR)
                    .blocking(true)
                    .status(FindingStatus.OPEN)
                    .resolution(Resolution.SUPPRESSED)
                    .disposition(Disposition.SUPPRESS)
                    .suppressReason(suppressReason)
                    .filePath("src/main/java/App.java")
                    .line(42)
                    .summary(Generators.letterStrings(6, 18).next())
                    .transmitOutcome(TransmitOutcome.PENDING)
                    .resolveState(ResolveState.NOT_APPLICABLE)
                    .createdAt(AT)
                    .build();
        }

        private String alertTarget(int alertNumber) {
            return "/repos/" + owner + "/" + repositoryName + "/code-scanning/alerts/" + alertNumber;
        }

        private void primeDismissal(int alertNumber, int status) {
            patches.put(alertTarget(alertNumber),
                    Routing.json(status, "{\"number\":" + alertNumber + ",\"state\":\"dismissed\"}"));
        }

        private String patchBody() {
            assertNotNull(patchRequests.getFirst().getBody(), "the dismissal carries a request body");
            return patchRequests.getFirst().getBody().utf8();
        }

        private Transmission answer(Finding finding, Disposition disposition, String reason) {
            var registry = new FindingRegistry(List.of(), List.of(provider));
            return registry.responder(provider.key())
                    .orElseThrow(() -> new AssertionError("the provider is registered under its key"))
                    .respond(finding, disposition, reason);
        }

        @Test
        @DisplayName("dismisses the pull request alert with the operation permission and the plan id")
        void claimRefutedDismissesTheAlert() {
            onJson(instancesTarget(101), 200, fixture("alert-101-instances.json"));
            primeDismissal(101, 200);
            replay(ci);
            String reason = Generators.letterStrings(5, 20).next();

            var dismissal = answer(finding(101, SuppressReason.CLAIM_REFUTED), Disposition.SUPPRESS,
                    reason);

            var request = patchRequests.getFirst();
            var body = Json.parse(patchBody()).orElseThrow();
            assertAll("the transmitted dismissal",
                    () -> assertEquals(TransmitOutcome.SENT, dismissal.outcome(),
                            "the accepted dismissal is sent"),
                    () -> assertNull(dismissal.reason(), "a sent dismissal carries no failure reason"),
                    () -> assertEquals(1, patchRequests.size(), "exactly one dismissal is sent"),
                    () -> assertEquals("PATCH", request.getMethod(), "the dismissal is a PATCH request"),
                    () -> assertEquals(alertTarget(101), request.getTarget(),
                            "the dismissal names the alert path"),
                    () -> assertEquals("Bearer " + writeToken, request.getHeaders().get("Authorization"),
                            "the dismissal uses the user access token client"),
                    () -> assertTrue(requests().stream().allMatch(
                                    read -> ("Bearer " + readToken).equals(read.getHeaders().get("Authorization"))),
                            "the instances read uses the installation token client"),
                    () -> assertEquals("dismissed", Json.string(body, "state").orElse(null),
                            "the body dismisses the alert"),
                    () -> assertEquals("false positive", Json.string(body, "dismissed_reason").orElse(null),
                            "claim_refuted is a false positive dismissal"),
                    () -> assertTrue(Json.string(body, "dismissed_comment").orElse("").contains(planId),
                            "the dismissal comment names the plan id"),
                    () -> assertTrue(Json.string(body, "dismissed_comment").orElse("").contains(reason),
                            "the dismissal comment carries the reason"),
                    () -> verify(ci));
        }

        @ParameterizedTest
        @EnumSource(SuppressReason.class)
        @DisplayName("sends the stated dismissal per reason or transmits nothing for duplicate")
        void eachSuppressReasonSendsStatedDismissal(SuppressReason suppressReason) {
            boolean transmitted = suppressReason != SuppressReason.DUPLICATE;
            if (transmitted) {
                onJson(instancesTarget(101), 200, fixture("alert-101-instances.json"));
                primeDismissal(101, 200);
            }
            replay(ci);
            String value = Generators.letterStrings(5, 20).next();

            var dismissal = answer(finding(101, suppressReason), Disposition.SUPPRESS, value);

            assertAll("the suppression reason " + suppressReason,
                    () -> assertEquals(transmitted ? TransmitOutcome.SENT : TransmitOutcome.NOT_SENT,
                            dismissal.outcome(), "the reason decides whether the dismissal is sent"),
                    () -> assertEquals(transmitted ? null : TransmitReason.NOTHING_TO_TRANSMIT, dismissal.reason(),
                            "nothing to transmit is the duplicate's reason"),
                    () -> assertEquals(transmitted ? 1 : 0, patchRequests.size(),
                            "a duplicate sends no dismissal request"));
            if (transmitted) {
                String expected = suppressReason == SuppressReason.CLAIM_REFUTED ? "false positive" : "won't fix";
                assertAll("the dismissal reason mapping",
                        () -> assertEquals(expected,
                                Json.string(Json.parse(patchBody()).orElseThrow(), "dismissed_reason").orElse(null),
                                "the GitHub dismissal reason is the mapped value"),
                        () -> verify(ci));
            } else {
                verify(ci);
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"merge-first", "base-first"})
        @DisplayName("refuses an alert with an instance off the pull request in both orders")
        void baseBranchAlertIsNotDismissed(String order) {
            String[] refs = "merge-first".equals(order)
                    ? new String[]{MERGE_REF, BASE_REF}
                    : new String[]{BASE_REF, MERGE_REF};
            onJson(instancesTarget(201), 200, instancesOf(refs));
            replay(ci);

            var dismissal = answer(finding(201, SuppressReason.CLAIM_REFUTED), Disposition.SUPPRESS,
                    Generators.letterStrings(5, 20).next());

            assertAll("the off-pull-request alert",
                    () -> assertEquals(TransmitOutcome.NOT_SENT, dismissal.outcome(),
                            "an alert off the pull request is not dismissed"),
                    () -> assertEquals(TransmitReason.BELONGS_TO_OTHER_PR, dismissal.reason(),
                            "the refusal reason is belongs to other pull request"),
                    () -> assertTrue(patchRequests.isEmpty(), "no dismissal request is sent"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("transmits nothing for FIX and ACCEPT dispositions")
        void fixAndAcceptTransmitNothing() {
            replay(ci);
            var finding = finding(101, SuppressReason.CLAIM_REFUTED);

            var fix = answer(finding, Disposition.FIX, Generators.letterStrings(5, 20).next());
            var accept = answer(finding, Disposition.ACCEPT, Generators.letterStrings(5, 20).next());

            assertAll("the non-suppress dispositions",
                    () -> assertEquals(TransmitOutcome.NOT_SENT, fix.outcome(), "FIX transmits nothing"),
                    () -> assertEquals(TransmitReason.NOTHING_TO_TRANSMIT, fix.reason(),
                            "FIX carries the nothing-to-transmit reason"),
                    () -> assertEquals(TransmitOutcome.NOT_SENT, accept.outcome(), "ACCEPT transmits nothing"),
                    () -> assertEquals(TransmitReason.NOTHING_TO_TRANSMIT, accept.reason(),
                            "ACCEPT carries the nothing-to-transmit reason"),
                    () -> assertTrue(requests().isEmpty(), "no read is sent for FIX or ACCEPT"),
                    () -> assertTrue(patchRequests.isEmpty(), "no dismissal is sent for FIX or ACCEPT"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("reports a refused dismissal as its outcome and never a silent success")
        void refusedDismissalIsItsOutcome() {
            onJson(instancesTarget(101), 200, fixture("alert-101-instances.json"));
            patches.put(alertTarget(101), Routing.json(422, "{\"message\":\"Validation Failed\"}"));
            replay(ci);

            var dismissal = answer(finding(101, SuppressReason.CLAIM_REFUTED), Disposition.SUPPRESS,
                    Generators.letterStrings(5, 20).next());

            assertAll("the refused dismissal",
                    () -> assertEquals(TransmitOutcome.NOT_SENT, dismissal.outcome(),
                            "a refused dismissal is never a success"),
                    () -> assertEquals(TransmitReason.PROVIDER_REJECTED, dismissal.reason(),
                            "a validation refusal is a provider rejection"),
                    () -> assertEquals(1, patchRequests.size(), "one dismissal attempt was sent"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("refuses an alert without an address or pull request without a request")
        void refusesMissingAddress() {
            replay(ci);
            var noRef = finding(101, SuppressReason.CLAIM_REFUTED).toBuilder().providerRef(null).build();
            var noPullRequest = finding(101, SuppressReason.CLAIM_REFUTED).toBuilder()
                    .providerRef(Finding.ProviderRef.builder().issueKey("101").build()).build();

            var missing = answer(noRef, Disposition.SUPPRESS, Generators.letterStrings(5, 20).next());
            var unrecorded = answer(noPullRequest, Disposition.SUPPRESS,
                    Generators.letterStrings(5, 20).next());

            assertAll("the missing addresses",
                    () -> assertEquals(TransmitOutcome.SKIPPED_NO_ADDRESS, missing.outcome(),
                            "a finding without a provider reference is skipped"),
                    () -> assertEquals(TransmitReason.NO_PROVIDER_ADDRESS, missing.reason(),
                            "the missing reference names no provider address"),
                    () -> assertEquals(TransmitOutcome.NOT_SENT, unrecorded.outcome(),
                            "a finding without a pull request number is not sent"),
                    () -> assertEquals(TransmitReason.PR_NUMBER_UNRECORDED, unrecorded.reason(),
                            "the missing pull request number is the reason"),
                    () -> assertTrue(requests().isEmpty(), "no instances read request is sent"),
                    () -> assertTrue(patchRequests.isEmpty(), "no dismissal is sent"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("fails closed when the instances read is refused or incomplete")
        void failedInstancesReadRefusesDismissal() {
            onJson(instancesTarget(101), 404, "{\"message\":\"Not Found\"}");
            patches.put(alertTarget(101), Routing.json(200, "{\"number\":101}"));
            replay(ci);

            var dismissal = answer(finding(101, SuppressReason.CLAIM_REFUTED), Disposition.SUPPRESS,
                    Generators.letterStrings(5, 20).next());

            assertAll("the failed instances read",
                    () -> assertEquals(TransmitOutcome.NOT_SENT, dismissal.outcome(),
                            "a failed ownership read refuses the dismissal"),
                    () -> assertEquals(TransmitReason.PROVIDER_UNREACHABLE, dismissal.reason(),
                            "the not-found read is a provider unreachable outcome"),
                    () -> assertTrue(patchRequests.isEmpty(), "no dismissal request is sent"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("refuses missing, non-numeric and non-positive alert keys without a request")
        void refusesUnusableAlertKeys() {
            replay(ci);
            var blankKey = finding(101, SuppressReason.CLAIM_REFUTED).toBuilder()
                    .providerRef(Finding.ProviderRef.builder().prNumber(PR).issueKey(" ").build()).build();
            var textKey = finding(101, SuppressReason.CLAIM_REFUTED).toBuilder()
                    .providerRef(Finding.ProviderRef.builder().prNumber(PR).issueKey("alert").build()).build();
            var zeroKey = finding(101, SuppressReason.CLAIM_REFUTED).toBuilder()
                    .providerRef(Finding.ProviderRef.builder().prNumber(PR).issueKey("0").build()).build();
            var noReason = finding(101, SuppressReason.CLAIM_REFUTED).toBuilder()
                    .disposition(null).suppressReason(null).build();

            var blank = answer(blankKey, Disposition.SUPPRESS, Generators.letterStrings(5, 20).next());
            var text = answer(textKey, Disposition.SUPPRESS, Generators.letterStrings(5, 20).next());
            var zero = answer(zeroKey, Disposition.SUPPRESS, Generators.letterStrings(5, 20).next());
            var absent = answer(noReason, Disposition.SUPPRESS, Generators.letterStrings(5, 20).next());

            assertAll("the unusable alert keys",
                    () -> assertEquals(TransmitOutcome.SKIPPED_NO_ADDRESS, blank.outcome(),
                            "a blank issue key has no address"),
                    () -> assertEquals(TransmitReason.NO_PROVIDER_ADDRESS, blank.reason(),
                            "a blank issue key names no address"),
                    () -> assertEquals(TransmitOutcome.SKIPPED_NO_ADDRESS, text.outcome(),
                            "a non-numeric issue key has no address"),
                    () -> assertEquals(TransmitReason.NO_PROVIDER_ADDRESS, text.reason(),
                            "a non-numeric issue key names no address"),
                    () -> assertEquals(TransmitOutcome.SKIPPED_NO_ADDRESS, zero.outcome(),
                            "a zero issue key has no address"),
                    () -> assertEquals(TransmitReason.NO_PROVIDER_ADDRESS, zero.reason(),
                            "a zero issue key names no address"),
                    () -> assertEquals(TransmitOutcome.NOT_SENT, absent.outcome(),
                            "a suppression without a reason is not sent"),
                    () -> assertEquals(TransmitReason.NOTHING_TO_TRANSMIT, absent.reason(),
                            "no suppression reason transmits nothing"),
                    () -> assertTrue(requests().isEmpty(), "no read request is sent"),
                    () -> assertTrue(patchRequests.isEmpty(), "no dismissal request is sent"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("fails closed when instances are not enabled, incomplete or empty")
        void notEnabledIncompleteOrEmptyInstances() {
            onJson(instancesTarget(101), 403, fixture("code-scanning-not-enabled.json"));
            on(instancesTarget(101), Routing.response(200, fixture("alert-101-instances.json"),
                    Map.of("Content-Type", "application/json",
                            "Link", "<https://elsewhere.invalid/next>; rel=\"next\"")));
            onJson(instancesTarget(101), 200, "[]");
            replay(ci);

            var notEnabled = answer(finding(101, SuppressReason.CLAIM_REFUTED), Disposition.SUPPRESS,
                    Generators.letterStrings(5, 20).next());
            var cut = answer(finding(101, SuppressReason.CLAIM_REFUTED), Disposition.SUPPRESS,
                    Generators.letterStrings(5, 20).next());
            var empty = answer(finding(101, SuppressReason.CLAIM_REFUTED), Disposition.SUPPRESS,
                    Generators.letterStrings(5, 20).next());

            assertAll("the failed ownership reads",
                    () -> assertEquals(TransmitOutcome.NOT_SENT, notEnabled.outcome(),
                            "not enabled is not sent"),
                    () -> assertEquals(TransmitReason.PROVIDER_REJECTED, notEnabled.reason(),
                            "not enabled is a provider rejection"),
                    () -> assertEquals(TransmitOutcome.NOT_SENT, cut.outcome(),
                            "a cut instances read is not sent"),
                    () -> assertEquals(TransmitReason.PROVIDER_UNREACHABLE, cut.reason(),
                            "a cut instances read fails closed"),
                    () -> assertEquals(TransmitOutcome.NOT_SENT, empty.outcome(),
                            "an alert with no instances is not sent"),
                    () -> assertEquals(TransmitReason.BELONGS_TO_OTHER_PR, empty.reason(),
                            "an alert with no instances is not on the pull request"),
                    () -> assertTrue(patchRequests.isEmpty(), "no dismissal request is sent"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("bounds the dismissal comment to GitHub's 280 characters")
        void boundsTheDismissalComment() {
            onJson(instancesTarget(101), 200, fixture("alert-101-instances.json"));
            primeDismissal(101, 200);
            replay(ci);
            String longReason = Generators.letterStrings(300, 320).next();

            var dismissal = answer(finding(101, SuppressReason.CLAIM_REFUTED), Disposition.SUPPRESS,
                    longReason);

            assertAll("the bounded comment",
                    () -> assertEquals(TransmitOutcome.SENT, dismissal.outcome(), "the dismissal is sent"),
                    () -> assertEquals(280,
                            Json.string(Json.parse(patchBody()).orElseThrow(), "dismissed_comment").orElse("")
                                    .length(),
                            "the dismissal comment is bounded to 280 characters"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("refuses a non-GitHub repository, an empty tool list or a blank plan id")
        void refusesInvalidProviderArguments() {
            replay(ci);
            var otherForge = RepositoryRef.builder().forge("gitlab").origin("https://gitlab.example")
                    .ownerOrPath(owner).name(repositoryName).build();
            var client = new GitHubClient(readHttp, GitHubClient.GRAPHQL_PATH);
            List<String> oneTool = List.of(TOOL_A);
            List<String> noTools = List.of();
            List<String> blankToolName = List.of(" ");
            String blankPlanId = " ";

            var wrongForge = assertThrows(IllegalArgumentException.class,
                    () -> new GitHubCodeScanningProvider(otherForge, oneTool, client, client, ci, planId, CLOCK),
                    "a non-GitHub repository is refused");
            var emptyTools = assertThrows(IllegalArgumentException.class,
                    () -> new GitHubCodeScanningProvider(repository, noTools, client, client, ci, planId, CLOCK),
                    "an empty tool list is refused");
            var blankTool = assertThrows(IllegalArgumentException.class,
                    () -> new GitHubCodeScanningProvider(repository, blankToolName, client, client, ci, planId,
                            CLOCK), "a blank tool name is refused");
            var blankPlan = assertThrows(IllegalArgumentException.class,
                    () -> new GitHubCodeScanningProvider(repository, oneTool, client, client, ci, blankPlanId,
                            CLOCK), "a blank plan id is refused");

            assertAll("the invalid provider arguments",
                    () -> assertEquals("the code scanning adapter reads a github repository",
                            wrongForge.getMessage(), "the wrong forge refusal names the reason"),
                    () -> assertEquals("the configured tools are a non-empty list of tool names",
                            emptyTools.getMessage(), "the empty tool list refusal names the reason"),
                    () -> assertEquals("the configured tools are a non-empty list of tool names",
                            blankTool.getMessage(), "the blank tool refusal names the reason"),
                    () -> assertEquals("the plan id is never blank", blankPlan.getMessage(),
                            "the blank plan id refusal names the reason"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("bounds the analysis reference when many long tool names are missing")
        void boundsTheAnalysisReference() {
            var tools = List.of(Generators.letterStrings(120, 128).next(), Generators.letterStrings(120, 128).next(),
                    Generators.letterStrings(120, 128).next());
            var client = new GitHubClient(readHttp, GitHubClient.GRAPHQL_PATH);
            var local = new GitHubCodeScanningProvider(repository, tools, client, client, ci, planId, CLOCK);
            for (var tool : tools) {
                onJson(analysesTarget(tool), 404, "{\"message\":\"no analysis found\"}");
            }
            expect(ci.checks(repository, HEAD)).andReturn(Result.ok(completedChecks()));
            replay(ci);

            var result = local.status(target());

            assertAll("the bounded analysis reference",
                    () -> assertEquals(AnalysisOutcome.OK, result.outcome(),
                            "the status call is still an ok result"),
                    () -> assertEquals(AnalysisStatus.UNDECIDABLE, result.value().status(),
                            "missing tools are undecidable"),
                    () -> assertTrue(result.value().analysisRef().length() <= 256,
                            "the analysis reference fits its 256 character bound"),
                    () -> assertTrue(result.value().analysisRef().startsWith("missing-analysis:"),
                            "the bounded reference still names the missing tools"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("answers the analysis finding source key and returns the transmission from respond")
        void respondReturnsTransmissionAndKeyIsTheAnalysisKey() {
            onJson(instancesTarget(101), 200, fixture("alert-101-instances.json"));
            primeDismissal(101, 200);
            replay(ci);

            var transmission = provider.respond(finding(101, SuppressReason.CLAIM_REFUTED), Disposition.SUPPRESS,
                    Generators.letterStrings(5, 20).next());

            assertAll("the responder contract",
                    () -> assertEquals(FindingSourceKey.analysis(GitHubCodeScanningProvider.PROVIDER_ID), provider.key(),
                            "the responder key is the analysis finding source key"),
                    () -> assertEquals(TransmitOutcome.SENT, transmission.outcome(),
                            "respond returns the sent transmission outcome"),
                    () -> assertNull(transmission.reason(), "a sent transmission carries no reason"),
                    () -> assertEquals(1, patchRequests.size(), "respond sends the dismissal"),
                    () -> verify(ci));
        }

        @Test
        @DisplayName("the registry path returns the refusal of an alert off the pull request")
        void registryPathReturnsRefusal() {
            onJson(instancesTarget(201), 200, instancesOf(new String[]{MERGE_REF, BASE_REF}));
            replay(ci);
            var registry = new FindingRegistry(List.of(), List.of(provider));
            var responder = registry.responder(provider.key())
                    .orElseThrow(() -> new AssertionError("the provider is registered under its key"));

            var transmission = responder.respond(finding(201, SuppressReason.CLAIM_REFUTED), Disposition.SUPPRESS,
                    Generators.letterStrings(5, 20).next());

            assertAll("the registry refusal",
                    () -> assertEquals(TransmitOutcome.NOT_SENT, transmission.outcome(),
                            "the registry path returns the not-sent outcome"),
                    () -> assertEquals(TransmitReason.BELONGS_TO_OTHER_PR, transmission.reason(),
                            "the registry path names the refusal reason"),
                    () -> assertTrue(patchRequests.isEmpty(), "no dismissal request is sent"),
                    () -> verify(ci));
        }
    }

    private static String issueKey(Finding finding) {
        return finding.providerRef().issueKey();
    }

    private List<RecordedRequest> requests() {
        return routing.requests();
    }
}
