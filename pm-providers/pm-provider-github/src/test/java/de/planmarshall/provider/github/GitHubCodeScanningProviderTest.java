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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import mockwebserver3.MockResponse;
import mockwebserver3.RecordedRequest;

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
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingScope;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.routing.Routing;
import de.planmarshall.provider.ci.CheckRuns;
import de.planmarshall.provider.ci.CiProvider;
import de.planmarshall.provider.ci.RepositoryRef;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Result;
import de.planmarshall.provider.http.testing.generators.HttpGenerators;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * The {@code github-code-scanning} adapter over the recorded code scanning fixtures and a mock GitHub API.
 * <p>
 * The fixture values are contract data: the pull request number {@code 12} and head commit
 * {@code 1111...1111} are the references the recorded responses name; the tool names {@code tool-a} and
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
    private static final Instant AT = Instant.parse("2026-12-16T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);

    private final Routing routing = new Routing();
    private String owner;
    private String repositoryName;
    private RepositoryRef repository;
    private HttpClient http;
    private GitHubCodeScanningProvider provider;
    private CiProvider ci;

    ModuleDispatcherElement dispatcher() {
        return routing.dispatcher("/", HttpMethodMapper.GET, HttpMethodMapper.POST, HttpMethodMapper.PUT);
    }

    @BeforeEach
    void setUp(URIBuilder uriBuilder) {
        URI root = uriBuilder.build();
        var base = URI.create(root.getScheme() + "://" + root.getHost() + ":" + root.getPort() + "/");
        owner = CoreGenerators.lowerCaseWords(4, 12).next();
        repositoryName = CoreGenerators.lowerCaseWords(4, 12).next();
        repository = RepositoryRef.builder().forge("github").origin("https://github.example").ownerOrPath(owner)
                .name(repositoryName).build();
        http = new HttpClient(HttpGenerators.endpointAt(base).next(), () -> Optional.of("ghs_code_scanning_token"),
                InstallationTokens.HEADERS);
        ci = createMock(CiProvider.class);
        provider = new GitHubCodeScanningProvider(repository, List.of(TOOL_A, TOOL_B),
                new GitHubClient(http, GitHubClient.GRAPHQL_PATH), ci, CLOCK);
    }

    @AfterEach
    void tearDown() {
        http.close();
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

    /** The recorded code scanning fixtures are contract data: GitHub's wire shapes of the responses. */
    private static String fixture(String name) {
        String path = "code-scanning/" + name;
        try (var in = GitHubCodeScanningProviderTest.class.getResourceAsStream(path)) {
            assertNotNull(in, "the code scanning fixture should be readable");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new UncheckedIOException("the code scanning fixture should be readable", exception);
        }
    }

    private void primeTwoToolsAlerts(String alertsFixture) {
        onJson(alertsTarget(), 200, fixture(alertsFixture));
        for (int alert : IntStream.rangeClosed(101, 107).toArray()) {
            onJson(instancesTarget(alert), 200, fixture("alert-101-instances.json"));
        }
        onJson(instancesTarget(201), 200, fixture("alert-201-instances.json"));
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
        @DisplayName("maps the tool, rule id, location, severity and untrusted text of each finding")
        void mapsTheFindingFields() {
            primeTwoToolsAlerts("two-tools-alerts.json");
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
                    () -> assertNull(first.screen(), "the untrusted text awaits screening"),
                    () -> assertEquals("F-101", first.findingId(), "the finding id is stable on alert number"),
                    () -> assertEquals(AT, first.createdAt(), "the finding carries the clock instant"));
        }

        @Test
        @DisplayName("files no duplicate on a second poll of the same alerts")
        void secondPollFilesNoDuplicate() {
            primeTwoToolsAlerts("two-tools-alerts.json");
            primeTwoToolsAlerts("two-tools-alerts.json");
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
    }

    private static String issueKey(Finding finding) {
        return finding.providerRef().issueKey();
    }

    private List<RecordedRequest> requests() {
        return routing.requests();
    }
}
