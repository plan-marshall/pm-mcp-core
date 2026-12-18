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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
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
import de.planmarshall.core.testing.routing.Routing;
import de.planmarshall.provider.ci.CheckRuns;
import de.planmarshall.provider.ci.PullRequest;
import de.planmarshall.provider.ci.PullRequestClosure;
import de.planmarshall.provider.ci.PullRequestCreation;
import de.planmarshall.provider.ci.PullRequestLookup;
import de.planmarshall.provider.ci.PullRequestRef;
import de.planmarshall.provider.ci.RepositoryRef;
import de.planmarshall.provider.ci.RunCancellation;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Json;
import de.planmarshall.provider.http.Result;
import de.planmarshall.provider.http.testing.generators.HttpGenerators;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The GitHub CI provider's new operations against a mock GitHub API: the check read with its completeness, the
 * pull-request creation and body edit, the pull-request find, the close and the run cancel.
 * <p>
 * Contract literals, kept by design: GitHub's URL grammar and its REST and wire member names; the repository
 * {@code cuioss/pm} and the pull-request number 7, because the paths of the static answers name them; the head commit
 * of the fixture; the {@code github} provider id and the {@code https://github.com} origin; the status codes and the
 * outcome names of the contract.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("GitHub CI operations")
class GitHubCiOperationsTest {

    /** The forge origin the provider is bound to (contract: the github.com web origin). */
    private static final String WEB_ORIGIN = "https://github.com";
    /** The provider id (contract: the CI provider id of GitHub). */
    private static final String FORGE = "github";
    /** The owner of the fixture repository (contract: the fixture repository's owner). */
    private static final String OWNER = "cuioss";
    /** The fixture repository's name (contract: the fixture repository's name). */
    private static final String NAME = "pm";
    /** The fixture repository. */
    private static final RepositoryRef REPOSITORY = new RepositoryRef(FORGE, WEB_ORIGIN, OWNER, NAME);
    /** The pull-request number of the static answers (contract: the fixture path). */
    private static final int NUMBER = 7;
    /** The pull request of the fixture. */
    private static final PullRequestRef PULL_REQUEST = new PullRequestRef(REPOSITORY, NUMBER);
    /** The head commit of the fixture; a literal because the paths name it. */
    private static final String SHA = "cafebabe0123456789abcdef0123456789abcdef";
    /** The read and write paths of the fixture repository (contract: GitHub's URL grammar). */
    private static final String REPOSITORY_PATH = "/repos/" + OWNER + "/" + NAME;
    private static final String COMMIT_PATH = REPOSITORY_PATH + "/commits/" + SHA;
    private static final String PULL_PATH = REPOSITORY_PATH + "/pulls/" + NUMBER;

    private final Routing routing = new Routing();
    private final Map<String, MockResponse> patches = new ConcurrentHashMap<>();
    private final List<RecordedRequest> patchRequests = new CopyOnWriteArrayList<>();
    private final List<HttpClient> clients = new CopyOnWriteArrayList<>();

    /** Answers the primed GET, POST and PUT requests, records every PATCH and answers the primed one. */
    ModuleDispatcherElement getModuleDispatcher() {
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

    private URI baseUri;
    private GitHubCiProvider provider;

    @BeforeEach
    void start(URIBuilder uriBuilder) {
        URI root = uriBuilder.build();
        baseUri = URI.create(root.getScheme() + "://" + root.getHost() + ":" + root.getPort() + "/");
        var http = new HttpClient(HttpGenerators.endpointAt(baseUri).next(), () -> Optional.of("ghs_" + NAME),
                InstallationTokens.HEADERS);
        clients.add(http);
        provider = GitHubCiProvider.forToken(WEB_ORIGIN, http, () -> Optional.of("ghs_" + NAME));
    }

    private GitHubCiProvider appProvider(String userToken, String installToken) {
        var installHttp = new HttpClient(HttpGenerators.endpointAt(baseUri).next(), () -> Optional.of(installToken),
                InstallationTokens.HEADERS);
        var userHttp = new HttpClient(HttpGenerators.endpointAt(baseUri).next(), () -> Optional.of(userToken),
                InstallationTokens.HEADERS);
        var appHttp = new HttpClient(HttpGenerators.endpointAt(baseUri).next(), () -> Optional.of("jwt_" + NAME),
                InstallationTokens.HEADERS);
        clients.add(installHttp);
        clients.add(userHttp);
        clients.add(appHttp);
        return GitHubCiProvider.forApp(WEB_ORIGIN, installHttp, new GitHubClient(appHttp, GitHubClient.GRAPHQL_PATH),
                userHttp);
    }

    @AfterEach
    void closeClients() {
        clients.forEach(HttpClient::close);
    }

    private void on(String method, String target, MockResponse response) {
        routing.on(method, target, response);
    }

    private static MockResponse json(String body) {
        return Routing.json(200, body);
    }

    private static MockResponse httpError(int status, String body) {
        return Routing.json(status, body);
    }

    private static String checksBody(String... entries) {
        return "{\"total_count\":" + entries.length + ",\"check_runs\":[" + String.join(",", entries) + "]}";
    }

    private static String checkRun(String name, String status, String conclusion) {
        return "{\"name\":\"" + name + "\",\"status\":\"" + status + "\",\"conclusion\":\"" + conclusion + "\"}";
    }

    private static String findTarget(String owner, String branch) {
        return REPOSITORY_PATH + "/pulls?head=" + URLEncoder.encode(owner + ":" + branch, StandardCharsets.UTF_8)
                + "&state=all&per_page=100";
    }

    private static String runsTarget() {
        return REPOSITORY_PATH + "/actions/runs?per_page=100&head_sha="
                + URLEncoder.encode(SHA, StandardCharsets.UTF_8);
    }

    private static String run(String id, String status, String headSha) {
        return "{\"id\":" + id + ",\"name\":\"run-" + id + "\",\"status\":\"" + status + "\",\"head_sha\":\""
                + headSha + "\"}";
    }

    private Object bodyOf(RecordedRequest request) {
        assertNotNull(request.getBody(), "the request carries a body");
        return Json.parse(request.getBody().utf8()).orElseThrow();
    }

    /** Contract: GitHub's comment page wire shape, 100 per page, ascending id within a page. */
    private static String commentPage(int fromInclusive, int toInclusive) {
        var rows = new java.util.ArrayList<String>();
        for (int id = fromInclusive; id <= toInclusive; id++) {
            rows.add("{\"id\":" + id + ",\"body\":\"comment-" + id + "\"}");
        }
        return "[" + String.join(",", rows) + "]";
    }

    private static MockResponse pageWithLast(String body, String lastUrl) {
        return new MockResponse.Builder().code(200).body(body)
                .addHeader("Content-Type", "application/json")
                .addHeader("Link", "<" + lastUrl + ">; rel=\"last\"").build();
    }

    private long commentReads() {
        return routing.requests().stream()
                .filter(request -> "GET".equals(request.getMethod())
                        && request.getTarget().contains("/comments?"))
                .count();
    }

    private long commentPosts() {
        return routing.requests().stream()
                .filter(request -> "POST".equals(request.getMethod()) && request.getTarget().endsWith("/comments"))
                .count();
    }

    @Test
    @DisplayName("checks reads a complete check-run answer as green")
    void checksCompleteIsGreen() {
        on("GET", COMMIT_PATH + "/check-runs?filter=latest&per_page=100",
                json(checksBody(checkRun("build", "completed", "success"),
                        checkRun("test", "completed", "success"))));

        Result<CheckRuns> result = provider.checks(REPOSITORY, SHA);

        CheckRuns runs = result.value();
        assertAll("the complete check read",
                () -> assertTrue(result.isOk(), "the check read is an OK result"),
                () -> assertTrue(result.complete(), "a complete check result is complete"),
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, runs.completeness(), "the read is complete"),
                () -> assertTrue(runs.hasChecks(), "the passing read saw checks"),
                () -> assertTrue(runs.green(), "a complete passing read is green"),
                () -> assertEquals(2, runs.checks().size(), "every check of the commit is read"));
    }

    @Test
    @DisplayName("checks reports a complete empty check-run list as not green")
    void checksEmptyIsNotGreen() {
        on("GET", COMMIT_PATH + "/check-runs?filter=latest&per_page=100", json(checksBody()));

        Result<CheckRuns> result = provider.checks(REPOSITORY, SHA);

        CheckRuns runs = result.value();
        assertAll("the empty check read",
                () -> assertTrue(result.isOk(), "an empty check read is an OK result"),
                () -> assertTrue(result.complete(), "an empty check result is complete"),
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, runs.completeness(),
                        "the empty check read is complete"),
                () -> assertFalse(runs.hasChecks(), "an empty check read saw no checks"),
                () -> assertFalse(runs.green(), "an empty check read is never green"));
    }

    @Test
    @DisplayName("checks falls back to the statuses and suites when the forge refuses the check runs")
    void checksRefusedFallsBack() {
        on("GET", COMMIT_PATH + "/check-runs?filter=latest&per_page=100", httpError(403, "{\"message\":\"forbidden\"}"));
        on("GET", COMMIT_PATH + "/status",
                json("{\"state\":\"success\",\"statuses\":[{\"context\":\"ci/build\",\"state\":\"success\"}]}"));
        on("GET", COMMIT_PATH + "/check-suites",
                json("{\"check_suites\":[{\"app\":{\"name\":\"actions\"},\"status\":\"completed\","
                        + "\"conclusion\":\"success\"}]}"));

        Result<CheckRuns> result = provider.checks(REPOSITORY, SHA);

        CheckRuns runs = result.value();
        assertAll("the refused check-run read",
                () -> assertTrue(result.isOk(), "the fallback read answers OK"),
                () -> assertFalse(result.complete(), "an incomplete check result is false"),
                () -> assertEquals(CheckRuns.Completeness.INCOMPLETE, runs.completeness(), "the read is incomplete"),
                () -> assertFalse(runs.green(), "an all-green incomplete read is never green"),
                () -> assertEquals("ci/build", runs.checks().getFirst().name(), "the commit status is a check"));
    }

    @Test
    @DisplayName("checks reports a page cap as incomplete, never complete")
    void checksPageCapIsIncomplete() {
        on("GET", COMMIT_PATH + "/check-runs?filter=latest&per_page=100",
                Routing.response(200, checksBody(checkRun("build", "completed", "success")),
                        Map.of("Content-Type", "application/json",
                                "Link", "<https://other.example/next>; rel=\"next\"")));

        Result<CheckRuns> result = provider.checks(REPOSITORY, SHA);

        assertAll("the cut check read",
                () -> assertFalse(result.complete(), "a cut check result is incomplete"),
                () -> assertEquals(CheckRuns.Completeness.INCOMPLETE, result.value().completeness(),
                        "a page cap is incomplete"),
                () -> assertFalse(result.value().green(), "a cut read is never green"));
    }

    @Test
    @DisplayName("checks answers a page without the check_runs member as failed")
    void checksWithoutMemberFails() {
        on("GET", COMMIT_PATH + "/check-runs?filter=latest&per_page=100", json("{\"total_count\":1}"));

        assertEquals(Result.Outcome.FAILED, provider.checks(REPOSITORY, SHA).outcome(),
                "a missing member is refused, not defaulted");
    }

    @Test
    @DisplayName("checks answers a check_runs member that is no array as failed")
    void checksWithNonArrayMemberFails() {
        on("GET", COMMIT_PATH + "/check-runs?filter=latest&per_page=100", json("{\"check_runs\":{}}"));

        assertEquals(Result.Outcome.FAILED, provider.checks(REPOSITORY, SHA).outcome(),
                "a member that is no array is refused, never green");
    }

    @Test
    @DisplayName("createPullRequest answers the new pull request's number and URL")
    void createAnswersNumberAndUrl() {
        on("POST", REPOSITORY_PATH + "/pulls",
                json("{\"number\":" + NUMBER + ",\"html_url\":\"" + WEB_ORIGIN + "/" + OWNER + "/" + NAME
                        + "/pull/" + NUMBER + "\"}"));
        var creation = new PullRequestCreation(REPOSITORY, "feature", "main", "A title", "A body", false);

        Result<PullRequestCreation.Created> result = provider.createPullRequest(creation);

        assertAll("the created pull request",
                () -> assertTrue(result.isOk(), "the create answers an OK result"),
                () -> assertEquals(NUMBER, result.value().reference().number(), "the created reference carries the number"),
                () -> assertTrue(result.value().url().endsWith("/pull/" + NUMBER), "the created URL is the pull request URL"));
    }

    @Test
    @DisplayName("createPullRequest sends a draft pull request as a draft")
    void createSendsDraftAsDraft() {
        on("POST", REPOSITORY_PATH + "/pulls",
                json("{\"number\":" + NUMBER + ",\"html_url\":\"" + WEB_ORIGIN + "/pull/" + NUMBER + "\"}"));
        var creation = new PullRequestCreation(REPOSITORY, "feature", "main", "A title", "A body", true);

        provider.createPullRequest(creation);

        var body = bodyOf(routing.requests().getFirst());
        assertEquals(Boolean.TRUE, ((Map<?, ?>) body).get("draft"), "a draft request carries draft true");
    }

    @Test
    @DisplayName("createPullRequest maps an existing open pull request to rejected")
    void createExistingPullRequestIsRejected() {
        on("POST", REPOSITORY_PATH + "/pulls", httpError(422,
                "{\"message\":\"A pull request already exists for " + OWNER + ":feature.\"}"));
        var creation = new PullRequestCreation(REPOSITORY, "feature", "main", "A title", "A body", false);

        Result<PullRequestCreation.Created> result = provider.createPullRequest(creation);

        assertAll("the refused create",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "the refusal is REJECTED"),
                () -> assertTrue(result.detail().contains("already exists"), "the detail is carried"));
    }

    @Test
    @DisplayName("editPullRequestBody sends the new body to the forge")
    void editSendsTheBody() {
        patches.put(PULL_PATH, json("{\"number\":" + NUMBER + ",\"html_url\":\"" + WEB_ORIGIN + "/pull/" + NUMBER
                + "\"}"));

        Result<PullRequestCreation.Created> result = provider.editPullRequestBody(PULL_REQUEST, "the new body");

        assertAll("the edited pull request",
                () -> assertTrue(result.isOk(), "the body edit is an OK result"),
                () -> assertEquals("the new body",
                        ((Map<?, ?>) bodyOf(patchRequests.getFirst())).get("body"), "the body reaches the forge"));
    }

    @Test
    @DisplayName("a write on another origin is rejected before a request is sent")
    void writeOnAnotherOriginIsRejected() {
        var foreign = new RepositoryRef(FORGE, "https://github.example.com", OWNER, NAME);
        var creation = new PullRequestCreation(foreign, "feature", "main", "A title", "A body", false);

        Result<PullRequestCreation.Created> create = provider.createPullRequest(creation);
        Result<PullRequestCreation.Created> edit = provider.editPullRequestBody(
                new PullRequestRef(foreign, NUMBER), "body");

        assertAll("the refused writes",
                () -> assertEquals(Result.Outcome.REJECTED, create.outcome(), "the create is rejected"),
                () -> assertEquals(Result.Outcome.REJECTED, edit.outcome(), "the edit is rejected"),
                () -> assertTrue(routing.requests().isEmpty(), "no request is sent to the forge"),
                () -> assertTrue(patchRequests.isEmpty(), "no patch request is sent"));
    }

    @Test
    @DisplayName("findPullRequests answers a branch without a pull request as an empty list")
    void findNoneIsEmpty() {
        on("GET", findTarget(OWNER, "feature"), json("[]"));

        Result<PullRequestLookup> result = provider.findPullRequests(REPOSITORY, "feature", null);

        assertAll("the empty find",
                () -> assertTrue(result.isOk(), "the find is an OK result"),
                () -> assertTrue(result.value().pullRequests().isEmpty(), "none found is an empty list"),
                () -> assertTrue(result.value().complete(), "an empty list is complete"));
    }

    @Test
    @DisplayName("findPullRequests lists every pull request of the branch with its state")
    void findListsEveryState() {
        on("GET", findTarget(OWNER, "feature"), json("[{\"number\":1,\"state\":\"open\",\"merged_at\":null},"
                + "{\"number\":2,\"state\":\"closed\",\"merged_at\":null},"
                + "{\"number\":3,\"state\":\"closed\",\"merged_at\":\"2026-12-13T10:00:00Z\"}]"));

        Result<PullRequestLookup> result = provider.findPullRequests(REPOSITORY, "feature", null);

        assertEquals(List.of(PullRequest.State.OPEN, PullRequest.State.CLOSED, PullRequest.State.MERGED),
                result.value().pullRequests().stream().map(PullRequestLookup.Entry::state).toList(),
                "the three states are read");
    }

    @Test
    @DisplayName("findPullRequests reports a list cut by the page cap as incomplete")
    void findPageCapIsIncomplete() {
        on("GET", findTarget(OWNER, "feature"), Routing.response(200, "[{\"number\":1,\"state\":\"open\"}]",
                Map.of("Content-Type", "application/json", "Link", "<https://other.example/next>; rel=\"next\"")));

        Result<PullRequestLookup> result = provider.findPullRequests(REPOSITORY, "feature", null);

        assertAll("the cut pull-request list",
                () -> assertFalse(result.value().complete(), "a cut list is reported incomplete"),
                () -> assertFalse(result.complete(), "a cut lookup mirrors Result.complete"));
    }

    @Test
    @DisplayName("findPullRequests rejects another origin before a request is sent")
    void findAnotherOriginIsRejected() {
        var foreign = new RepositoryRef(FORGE, "https://github.example.com", OWNER, NAME);

        Result<PullRequestLookup> result = provider.findPullRequests(foreign, "feature", null);

        assertAll("the refused find",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "the find is rejected"),
                () -> assertTrue(routing.requests().isEmpty(), "no request is sent to the forge"));
    }

    @Test
    @DisplayName("closePullRequest posts the marked reason comment and closes the pull request")
    void closePostsCommentThenCloses() {
        String reason = Generators.nonBlankStrings().next();
        on("GET", PULL_PATH, json("{\"state\":\"open\",\"merged\":false}"));
        on("GET", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments?per_page=100", json("[]"));
        on("POST", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments", json("{\"id\":991}"));
        patches.put(PULL_PATH, json("{\"state\":\"closed\",\"merged\":false}"));

        Result<PullRequestClosure> result = provider.closePullRequest(PULL_REQUEST, reason);

        var postedBody = (Map<?, ?>) bodyOf(routing.requests().stream()
                .filter(request -> "POST".equals(request.getMethod()) && request.getTarget().endsWith("/comments"))
                .findFirst().orElseThrow());
        assertAll("the closed pull request",
                () -> assertTrue(result.isOk(), "the close is an OK result"),
                () -> assertSame(PullRequestClosure.Outcome.CLOSED, result.value().outcome(), "the pull request is closed"),
                () -> assertEquals("991", result.value().commentId(), "the comment id is carried"),
                () -> assertEquals("<!-- plan-marshall:ci.pr-close -->\n" + reason, postedBody.get("body"),
                        "the comment carries the operation marker"));
    }

    @Test
    @DisplayName("closePullRequest answers an already closed pull request and changes nothing")
    void alreadyClosedChangesNothing() {
        on("GET", PULL_PATH, json("{\"state\":\"closed\",\"merged\":false}"));

        Result<PullRequestClosure> result = provider.closePullRequest(PULL_REQUEST, "closing the plan");

        assertAll("the already closed pull request",
                () -> assertSame(PullRequestClosure.Outcome.ALREADY_CLOSED, result.value().outcome(),
                        "it is already closed"),
                () -> assertEquals(1, routing.requests().size(), "only the state read is sent"),
                () -> assertTrue(patchRequests.isEmpty(), "no close request is sent"));
    }

    @Test
    @DisplayName("closePullRequest refuses a merged pull request and touches nothing")
    void mergedIsRefused() {
        on("GET", PULL_PATH, json("{\"state\":\"closed\",\"merged\":true}"));

        Result<PullRequestClosure> result = provider.closePullRequest(PULL_REQUEST, "closing the plan");

        assertAll("the refused close",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a merged one is rejected"),
                () -> assertTrue(patchRequests.isEmpty(), "no close request is sent"));
    }

    @Test
    @DisplayName("a retry after a failed close that closed stops without posting a second comment")
    void retryAfterFailedClosePostsNoSecondComment() {
        on("GET", PULL_PATH, json("{\"state\":\"open\",\"merged\":false}"));
        on("GET", PULL_PATH, json("{\"state\":\"closed\",\"merged\":false}"));
        on("GET", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments?per_page=100", json("[]"));
        on("POST", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments", json("{\"id\":991}"));
        patches.put(PULL_PATH, httpError(500, "{\"message\":\"boom\"}"));

        Result<PullRequestClosure> failed = provider.closePullRequest(PULL_REQUEST, "closing the plan");
        Result<PullRequestClosure> retried = provider.closePullRequest(PULL_REQUEST, "closing the plan");

        long comments = routing.requests().stream()
                .filter(request -> "POST".equals(request.getMethod()) && request.getTarget().endsWith("/comments"))
                .count();
        assertAll("the retried close",
                () -> assertSame(PullRequestClosure.Outcome.COMMENT_POSTED_CLOSE_FAILED, failed.value().outcome(),
                        "a posted comment whose close failed is reported"),
                () -> assertSame(PullRequestClosure.Outcome.ALREADY_CLOSED, retried.value().outcome(),
                        "the retry reads the closed state"),
                () -> assertEquals(1, comments, "the retry posts no second comment"));
    }

    @ParameterizedTest
    @ValueSource(ints = {422, 429, 500})
    @DisplayName("a retry while still open after close failure reuses the marked comment and closes")
    void retryWhileStillOpenReusesMarkedComment(int closeFailureStatus) {
        String reason = "closing the plan";
        String existingComments = "[{\"id\":991,\"body\":"
                + Json.write(PullRequestClosure.markedReason(reason)) + "}]";
        on("GET", PULL_PATH, json("{\"state\":\"open\",\"merged\":false}"));
        on("GET", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments?per_page=100", json("[]"));
        on("POST", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments", json("{\"id\":991}"));
        patches.put(PULL_PATH, Routing.response(closeFailureStatus, "{\"message\":\"close failed\"}",
                closeFailureStatus == 429 ? Map.of("Retry-After", "5") : Map.of()));

        Result<PullRequestClosure> first = provider.closePullRequest(PULL_REQUEST, reason);

        on("GET", PULL_PATH, json("{\"state\":\"open\",\"merged\":false}"));
        on("GET", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments?per_page=100", json(existingComments));
        patches.put(PULL_PATH, json("{\"state\":\"closed\",\"merged\":false}"));

        Result<PullRequestClosure> retry = provider.closePullRequest(PULL_REQUEST, reason);

        long commentPosts = routing.requests().stream()
                .filter(request -> "POST".equals(request.getMethod()) && request.getTarget().endsWith("/comments"))
                .count();
        assertAll("the open-PR close retry after " + closeFailureStatus,
                () -> assertSame(PullRequestClosure.Outcome.COMMENT_POSTED_CLOSE_FAILED, first.value().outcome(),
                        "first failed close reports comment posted"),
                () -> assertSame(PullRequestClosure.Outcome.CLOSED, retry.value().outcome(),
                        "retry closes using the existing comment"),
                () -> assertEquals("991", retry.value().commentId(), "retry preserves the first comment id"),
                () -> assertEquals(1, commentPosts, "retry never posts a duplicate comment"));
    }

    @Test
    @DisplayName("a cut newest-first comment read posts the marked comment and closes")
    void cutNewestFirstCommentReadPostsAndCloses() {
        String reason = "closing the plan";
        String lastUrl = baseUri + "repos/" + OWNER + "/" + NAME + "/issues/" + NUMBER
                + "/comments?per_page=100&page=12";
        on("GET", PULL_PATH, json("{\"state\":\"open\",\"merged\":false}"));
        on("GET", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments?per_page=100",
                pageWithLast("[{\"id\":100,\"body\":\"unrelated comment\"}]", lastUrl));
        on("GET", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments?per_page=100&page=12",
                json("[{\"id\":101,\"body\":\"an older comment\"}]"));
        on("GET", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments?per_page=100&page=11",
                json("[{\"id\":99,\"body\":\"an even older comment\"}]"));
        on("POST", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments", json("{\"id\":991}"));
        patches.put(PULL_PATH, json("{\"state\":\"closed\",\"merged\":false}"));

        Result<PullRequestClosure> result = provider.closePullRequest(PULL_REQUEST, reason);

        assertAll("the newest-first cut comment read on close",
                () -> assertTrue(result.isOk(), "the close answers with a closure value"),
                () -> assertSame(PullRequestClosure.Outcome.CLOSED, result.value().outcome(),
                        "the newest page without a marker posts and closes"),
                () -> assertEquals("991", result.value().commentId(), "the posted comment id is returned"),
                () -> assertEquals(1, commentPosts(), "the marked comment is posted once"),
                () -> assertEquals(3, commentReads(), "the first, last and previous pages are requested"),
                () -> assertEquals(3, routing.requests().stream().filter(request -> "GET".equals(request.getMethod())
                        && request.getTarget().contains("/comments?")).map(RecordedRequest::getTarget).distinct()
                        .count(), "a twelve-page listing costs three page requests"));
    }

    @Test
    @DisplayName("a marker on the first page survives a page rollover without a second post")
    void firstPageMarkerSurvivesPageRollover() {
        String reason = "closing the plan";
        String lastUrl = baseUri + "repos/" + OWNER + "/" + NAME + "/issues/" + NUMBER
                + "/comments?per_page=100&page=2";
        String marker = "[{\"id\":991,\"body\":" + Json.write(PullRequestClosure.markedReason(reason)) + "}]";
        on("GET", PULL_PATH, json("{\"state\":\"open\",\"merged\":false}"));
        on("GET", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments?per_page=100",
                pageWithLast(marker, lastUrl));
        on("GET", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments?per_page=100&page=2",
                json("[{\"id\":992,\"body\":\"a newer comment\"}]"));
        patches.put(PULL_PATH, json("{\"state\":\"closed\",\"merged\":false}"));

        Result<PullRequestClosure> result = provider.closePullRequest(PULL_REQUEST, reason);

        assertAll("the rollover marker",
                () -> assertSame(PullRequestClosure.Outcome.CLOSED, result.value().outcome(),
                        "the close proceeds after the marker"),
                () -> assertEquals("991", result.value().commentId(), "the first-page marker id is reused"),
                () -> assertEquals(0, commentPosts(), "the retry posts no second comment"),
                () -> assertEquals(2, commentReads(), "the first page serves as the previous page without re-read"));
    }

    @Test
    @DisplayName("a marker on the newest page of a cut comment read is reused without posting")
    void cutNewestFirstCommentReadReusesMarker() {
        String reason = "closing the plan";
        String lastUrl = baseUri + "repos/" + OWNER + "/" + NAME + "/issues/" + NUMBER
                + "/comments?per_page=100&page=12";
        String existing = "[{\"id\":991,\"body\":" + Json.write(PullRequestClosure.markedReason(reason)) + "}]";
        on("GET", PULL_PATH, json("{\"state\":\"open\",\"merged\":false}"));
        on("GET", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments?per_page=100",
                pageWithLast("[{\"id\":100,\"body\":\"unrelated comment\"}]", lastUrl));
        on("GET", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments?per_page=100&page=12", json(existing));
        on("GET", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments?per_page=100&page=11",
                json("[{\"id\":99,\"body\":\"an older comment\"}]"));
        patches.put(PULL_PATH, json("{\"state\":\"closed\",\"merged\":false}"));

        Result<PullRequestClosure> result = provider.closePullRequest(PULL_REQUEST, reason);

        assertAll("the marker on the newest page",
                () -> assertSame(PullRequestClosure.Outcome.CLOSED, result.value().outcome(),
                        "the marker lets the close proceed"),
                () -> assertEquals("991", result.value().commentId(), "the existing comment id is reused"),
                () -> assertEquals(0, commentPosts(), "the retry posts no second comment"),
                () -> assertEquals(3, commentReads(), "the first, last and previous pages are requested"));
    }

    @Test
    @DisplayName("finds the close marker as comment 200 with one later comment and posts no second comment")
    void markerAsComment200WithOneLaterCommentIsFound() {
        String reason = "closing the plan";
        String commentsPath = REPOSITORY_PATH + "/issues/" + NUMBER + "/comments?per_page=100";
        String lastUrl = baseUri + "repos/" + OWNER + "/" + NAME + "/issues/" + NUMBER
                + "/comments?per_page=100&page=3";
        String page2Rows = commentPage(101, 199);
        String page2WithMarker = page2Rows.substring(0, page2Rows.length() - 1)
                + ",{\"id\":991,\"body\":" + Json.write(PullRequestClosure.markedReason(reason)) + "}]";
        on("GET", PULL_PATH, json("{\"state\":\"open\",\"merged\":false}"));
        on("GET", commentsPath, pageWithLast(commentPage(1, 100), lastUrl));
        on("GET", commentsPath + "&page=3", json(commentPage(201, 201)));
        on("GET", commentsPath + "&page=2", json(page2WithMarker));
        on("POST", commentsPath, json("{\"id\":555}"));
        patches.put(PULL_PATH, json("{\"state\":\"closed\",\"merged\":false}"));

        Result<PullRequestClosure> result = provider.closePullRequest(PULL_REQUEST, reason);

        assertAll("the 201-comment close retry",
                () -> assertTrue(result.isOk(), "the close answers with a closure value"),
                () -> assertSame(PullRequestClosure.Outcome.CLOSED, result.value().outcome(),
                        "the close call succeeds with outcome"),
                () -> assertEquals("991", result.value().commentId(), "comment 200's marker id is reused"),
                () -> assertEquals(0, commentPosts(), "no second comment is posted"),
                () -> assertEquals(3, commentReads(), "the first, last and previous pages are requested"));
    }

    @Test
    @DisplayName("cancelRun touches only the unfinished runs of the named head")
    void cancelTouchesOnlyTheNamedHead() {
        on("GET", runsTarget(), json("{\"workflow_runs\":[" + run("1", "in_progress", SHA) + ","
                + run("2", "completed", SHA) + "," + run("3", "queued", "other-head") + "]}"));
        on("POST", REPOSITORY_PATH + "/actions/runs/1/cancel", json("{}"));

        Result<RunCancellation> result = provider.cancelRun(REPOSITORY, SHA);

        RunCancellation cancellation = result.value();
        assertAll("the cancelled runs",
                () -> assertEquals(List.of("1"), cancellation.cancelled().stream()
                        .map(RunCancellation.Run::id).toList(), "the unfinished run of the head is cancelled"),
                () -> assertEquals(List.of("2"), cancellation.finished().stream()
                        .map(RunCancellation.Run::id).toList(), "the finished run is reported, not cancelled"),
                () -> assertTrue(cancellation.uncancelled().isEmpty(), "no run fails to cancel"));
    }

    @Test
    @DisplayName("cancelRun reports a run it could not cancel with its cause")
    void uncancellableRunIsReported() {
        on("GET", runsTarget(), json("{\"workflow_runs\":[" + run("1", "in_progress", SHA) + "]}"));
        on("POST", REPOSITORY_PATH + "/actions/runs/1/cancel", httpError(403, "{\"message\":\"forbidden\"}"));

        Result<RunCancellation> result = provider.cancelRun(REPOSITORY, SHA);

        RunCancellation cancellation = result.value();
        assertAll("the uncancelled run",
                () -> assertTrue(cancellation.cancelled().isEmpty(), "no run is counted cancelled"),
                () -> assertEquals(1, cancellation.uncancelled().size(), "the run is reported uncancelled"),
                () -> assertFalse(cancellation.uncancelled().getFirst().cause().isBlank(),
                        "the cause is carried"));
    }

    @Test
    @DisplayName("cancelRun rejects another origin before a request is sent")
    void cancelAnotherOriginIsRejected() {
        var foreign = new RepositoryRef(FORGE, "https://github.example.com", OWNER, NAME);

        Result<RunCancellation> result = provider.cancelRun(foreign, SHA);

        assertAll("the refused cancel",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "the cancel is rejected"),
                () -> assertTrue(routing.requests().isEmpty(), "no request is sent to the forge"));
    }

    @ParameterizedTest
    @CsvSource({"success,SUCCESS", "failure,FAILURE", "neutral,NEUTRAL", "cancelled,CANCELLED",
            "skipped,SKIPPED", "timed_out,TIMED_OUT", "action_required,ACTION_REQUIRED", "stale,STALE",
            "startup_failure,STARTUP_FAILURE", "other,NONE"})
    @DisplayName("checks maps every documented conclusion")
    void checksMapsEveryConclusion(String conclusion, CheckRuns.Conclusion expected) {
        on("GET", COMMIT_PATH + "/check-runs?filter=latest&per_page=100",
                json(checksBody(checkRun("build", "completed", conclusion))));

        assertEquals(expected, provider.checks(REPOSITORY, SHA).value().checks().getFirst().conclusion(),
                "the conclusion is mapped by its documented name");
    }

    @ParameterizedTest
    @CsvSource({"queued,QUEUED", "waiting,QUEUED", "pending,QUEUED", "requested,QUEUED",
            "in_progress,IN_PROGRESS", "completed,COMPLETED", "other,UNKNOWN"})
    @DisplayName("checks maps every documented state")
    void checksMapsEveryState(String status, CheckRuns.State expected) {
        on("GET", COMMIT_PATH + "/check-runs?filter=latest&per_page=100",
                json(checksBody(checkRun("build", status, "success"))));

        assertEquals(expected, provider.checks(REPOSITORY, SHA).value().checks().getFirst().state(),
                "the state is mapped by its documented name");
    }

    @Test
    @DisplayName("checks answers a finished check without a conclusion as none")
    void checksWithoutConclusionIsNone() {
        on("GET", COMMIT_PATH + "/check-runs?filter=latest&per_page=100",
                json("{\"total_count\":1,\"check_runs\":[{\"name\":\"build\",\"status\":\"completed\"}]}"));

        assertEquals(CheckRuns.Conclusion.NONE,
                provider.checks(REPOSITORY, SHA).value().checks().getFirst().conclusion(),
                "a missing conclusion is none, not a pass");
    }

    @Test
    @DisplayName("checks answers a commit status without its context as failed")
    void checksStatusWithoutContextFails() {
        on("GET", COMMIT_PATH + "/check-runs?filter=latest&per_page=100", httpError(403, "{}"));
        on("GET", COMMIT_PATH + "/status", json("{\"statuses\":[{\"state\":\"success\"}]}"));

        assertEquals(Result.Outcome.FAILED, provider.checks(REPOSITORY, SHA).outcome(),
                "a status without a context is refused");
    }

    @Test
    @DisplayName("checks fails when the check-suite read fails for another reason")
    void checksSuiteServerErrorFails() {
        on("GET", COMMIT_PATH + "/check-runs?filter=latest&per_page=100", httpError(403, "{}"));
        on("GET", COMMIT_PATH + "/status", json("{\"statuses\":[]}"));
        on("GET", COMMIT_PATH + "/check-suites", httpError(500, "{\"message\":\"boom\"}"));

        assertEquals(Result.Outcome.FAILED, provider.checks(REPOSITORY, SHA).outcome(),
                "a suite read that broke is a failure");
    }

    @Test
    @DisplayName("checks keeps the statuses when the suite read is forbidden")
    void checksSuiteForbiddenIsIgnored() {
        on("GET", COMMIT_PATH + "/check-runs?filter=latest&per_page=100", httpError(403, "{}"));
        on("GET", COMMIT_PATH + "/status",
                json("{\"statuses\":[{\"context\":\"pending\",\"state\":\"pending\"},"
                        + "{\"context\":\"error\",\"state\":\"error\"},"
                        + "{\"context\":\"failure\",\"state\":\"failure\"}]}"));
        on("GET", COMMIT_PATH + "/check-suites", httpError(403, "{}"));

        Result<CheckRuns> result = provider.checks(REPOSITORY, SHA);

        assertAll("the status-only read",
                () -> assertTrue(result.isOk(), "the read still answers a value"),
                () -> assertFalse(result.value().green(), "an incomplete read is never green"),
                () -> assertEquals(CheckRuns.State.IN_PROGRESS,
                        result.value().checks().getFirst().state(), "a pending status is in progress"));
    }

    @Test
    @DisplayName("checks answers a status response without a statuses array as failed")
    void checksStatusWithoutArrayFails() {
        on("GET", COMMIT_PATH + "/check-runs?filter=latest&per_page=100", httpError(403, "{}"));
        on("GET", COMMIT_PATH + "/status", json("{}"));

        assertEquals(Result.Outcome.FAILED, provider.checks(REPOSITORY, SHA).outcome(),
                "a response without its statuses array is refused");
    }

    @Test
    @DisplayName("checks answers a suite response without a check_suites array as failed")
    void checksSuiteWithoutArrayFails() {
        on("GET", COMMIT_PATH + "/check-runs?filter=latest&per_page=100", httpError(403, "{}"));
        on("GET", COMMIT_PATH + "/status", json("{\"statuses\":[]}"));
        on("GET", COMMIT_PATH + "/check-suites", json("{}"));

        assertEquals(Result.Outcome.FAILED, provider.checks(REPOSITORY, SHA).outcome(),
                "a response without its check_suites array is refused");
    }

    @Test
    @DisplayName("createPullRequest answers a zero number as failed")
    void createWithZeroNumberFails() {
        on("POST", REPOSITORY_PATH + "/pulls",
                json("{\"number\":0,\"html_url\":\"" + WEB_ORIGIN + "/pull/0\"}"));

        assertEquals(Result.Outcome.FAILED,
                provider.createPullRequest(new PullRequestCreation(REPOSITORY, "f", "main", "t", "b", false))
                        .outcome(),
                "a zero number is no pull-request reference");
    }

    @Test
    @DisplayName("checks answers a suite without an app name as failed")
    void checksSuiteWithoutNameFails() {
        on("GET", COMMIT_PATH + "/check-runs?filter=latest&per_page=100", httpError(403, "{}"));
        on("GET", COMMIT_PATH + "/status", json("{\"statuses\":[]}"));
        on("GET", COMMIT_PATH + "/check-suites",
                json("{\"check_suites\":[{\"status\":\"completed\",\"conclusion\":\"success\"}]}"));

        assertEquals(Result.Outcome.FAILED, provider.checks(REPOSITORY, SHA).outcome(),
                "a suite without an app name is refused");
    }

    @Test
    @DisplayName("cancelRun answers a run page without its member as failed")
    void cancelRunWithoutRunsMemberFails() {
        on("GET", runsTarget(), json("{}"));

        assertEquals(Result.Outcome.FAILED, provider.cancelRun(REPOSITORY, SHA).outcome(),
                "a page without its runs is refused");
    }

    @Test
    @DisplayName("cancelRun answers a workflow_runs member that is no array as failed")
    void cancelRunWithNonArrayMemberFails() {
        on("GET", runsTarget(), json("{\"workflow_runs\":{}}"));

        assertEquals(Result.Outcome.FAILED, provider.cancelRun(REPOSITORY, SHA).outcome(),
                "a member that is no array is refused");
    }

    @Test
    @DisplayName("cancelRun answers a run without its head commit as failed")
    void cancelRunWithoutHeadFails() {
        on("GET", runsTarget(), json("{\"workflow_runs\":[{\"id\":1,\"status\":\"queued\"}]}"));

        assertEquals(Result.Outcome.FAILED, provider.cancelRun(REPOSITORY, SHA).outcome(),
                "a run without its head commit is refused");
    }

    @Test
    @DisplayName("cancelRun fails closed when the run list is cut by the page cap")
    void cancelRunPageCapFails() {
        on("GET", runsTarget(), Routing.response(200, "{\"workflow_runs\":[]}",
                Map.of("Content-Type", "application/json", "Link", "<https://other.example/next>; rel=\"next\"")));

        assertEquals(Result.Outcome.FAILED, provider.cancelRun(REPOSITORY, SHA).outcome(),
                "a cut run list is never a partial cancel");
    }

    @Test
    @DisplayName("createPullRequest answers an answer without a number as failed")
    void createWithoutNumberFails() {
        on("POST", REPOSITORY_PATH + "/pulls", json("{\"html_url\":\"" + WEB_ORIGIN + "/pull/1\"}"));

        assertEquals(Result.Outcome.FAILED,
                provider.createPullRequest(new PullRequestCreation(REPOSITORY, "feature", "main", "t", "b", false))
                        .outcome(),
                "an answer without a number is refused");
    }

    @Test
    @DisplayName("findPullRequests answers a page that is no array as failed")
    void findPageIsNoArrayFails() {
        on("GET", findTarget(OWNER, "feature"), json("{}"));

        assertEquals(Result.Outcome.FAILED, provider.findPullRequests(REPOSITORY, "feature", null).outcome(),
                "a page that is no array is refused");
    }

    @Test
    @DisplayName("findPullRequests answers an entry without a state as failed")
    void findEntryWithoutStateFails() {
        on("GET", findTarget(OWNER, "feature"), json("[{\"number\":1,\"state\":\"weird\"}]"));

        assertEquals(Result.Outcome.FAILED, provider.findPullRequests(REPOSITORY, "feature", null).outcome(),
                "an entry without a known state is refused");
    }

    @Test
    @DisplayName("closePullRequest answers an unknown state as failed")
    void closeUnknownStateFails() {
        on("GET", PULL_PATH, json("{\"state\":\"weird\"}"));

        assertEquals(Result.Outcome.FAILED, provider.closePullRequest(PULL_REQUEST, "reason").outcome(),
                "an unknown state is no close decision");
    }

    @Test
    @DisplayName("closePullRequest propagates a failed reason comment")
    void closeCommentFailurePropagates() {
        on("GET", PULL_PATH, json("{\"state\":\"open\",\"merged\":false}"));
        on("GET", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments?per_page=100", json("[]"));
        on("POST", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments", httpError(500, "{}"));

        assertAll("the failed comment",
                () -> assertEquals(Result.Outcome.FAILED, provider.closePullRequest(PULL_REQUEST, "r").outcome(),
                        "a failed comment is the operation's outcome"),
                () -> assertTrue(patchRequests.isEmpty(), "no close follows a failed comment"));
    }

    @Test
    @DisplayName("a blank commit, branch or reason is rejected before a request")
    void blankInputsAreRejected() {
        assertAll("the refused inputs",
                () -> assertEquals(Result.Outcome.REJECTED, provider.checks(REPOSITORY, " ").outcome(),
                        "a blank commit is refused"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.findPullRequests(REPOSITORY, " ", null).outcome(), "a blank branch is refused"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.closePullRequest(PULL_REQUEST, " ").outcome(), "a blank reason is refused"),
                () -> assertEquals(Result.Outcome.REJECTED, provider.cancelRun(REPOSITORY, " ").outcome(),
                        "a blank commit is refused by the cancel"));
    }

    @Test
    @DisplayName("forApp sends the user token for createPullRequest, editPullRequestBody, closePullRequest and cancelRun")
    void appWritesUseUserToken() {
        String userToken = "gho_" + Generators.letterStrings(10, 16).next();
        String installToken = "ghs_" + Generators.letterStrings(10, 16).next();
        String expectedAuth = "Bearer " + userToken;
        GitHubCiProvider app = appProvider(userToken, installToken);
        String branch = Generators.letterStrings(4, 12).next();
        String title = Generators.nonBlankStrings().next();
        String body = Generators.nonBlankStrings().next();
        String updatedBody = Generators.nonBlankStrings().next();
        String reason = Generators.nonBlankStrings().next();

        on("POST", REPOSITORY_PATH + "/pulls",
                json("{\"number\":" + NUMBER + ",\"html_url\":\"" + WEB_ORIGIN + "/" + OWNER + "/" + NAME
                        + "/pull/" + NUMBER + "\"}"));
        app.createPullRequest(new PullRequestCreation(REPOSITORY, branch, "main", title, body, false));

        patches.put(PULL_PATH, json("{\"number\":" + NUMBER + ",\"html_url\":\"" + WEB_ORIGIN + "/pull/" + NUMBER
                + "\"}"));
        app.editPullRequestBody(PULL_REQUEST, updatedBody);

        on("GET", PULL_PATH, json("{\"state\":\"open\",\"merged\":false}"));
        on("GET", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments?per_page=100", json("[]"));
        on("POST", REPOSITORY_PATH + "/issues/" + NUMBER + "/comments", json("{\"id\":991}"));
        patches.put(PULL_PATH, json("{\"state\":\"closed\",\"merged\":false}"));
        app.closePullRequest(PULL_REQUEST, reason);

        on("GET", runsTarget(), json("{\"workflow_runs\":[" + run("1", "in_progress", SHA) + "]}"));
        on("POST", REPOSITORY_PATH + "/actions/runs/1/cancel", json("{}"));
        app.cancelRun(REPOSITORY, SHA);

        assertAll("the App write credentials carry user token",
                () -> assertEquals(expectedAuth,
                        routing.requests().get(0).getHeaders().get("Authorization"),
                        "App createPullRequest sends user token"),
                () -> assertEquals(expectedAuth,
                        patchRequests.get(0).getHeaders().get("Authorization"),
                        "App editPullRequestBody sends user token"),
                () -> assertEquals(expectedAuth,
                        routing.requests().get(1).getHeaders().get("Authorization"),
                        "App closePullRequest state read sends user token"),
                () -> assertEquals(expectedAuth,
                        routing.requests().get(2).getHeaders().get("Authorization"),
                        "App closePullRequest notes read sends user token"),
                () -> assertEquals(expectedAuth,
                        routing.requests().get(3).getHeaders().get("Authorization"),
                        "App closePullRequest comment post sends user token"),
                () -> assertEquals(expectedAuth,
                        patchRequests.get(1).getHeaders().get("Authorization"),
                        "App closePullRequest patch close sends user token"),
                () -> assertEquals(expectedAuth,
                        routing.requests().get(4).getHeaders().get("Authorization"),
                        "App cancelRun list read sends user token"),
                () -> assertEquals(expectedAuth,
                        routing.requests().get(5).getHeaders().get("Authorization"),
                        "App cancelRun post cancel sends user token"));
    }
}
