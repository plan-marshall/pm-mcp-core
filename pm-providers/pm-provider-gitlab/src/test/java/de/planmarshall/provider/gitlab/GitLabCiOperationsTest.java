/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.gitlab;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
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
 * The GitLab CI provider's new operations against a mock GitLab API: the check read, the merge-request creation and
 * body edit, the find, the close and the pipeline cancel.
 * <p>
 * Contract literals, kept by design: GitLab's URL grammar and its REST member names; the project {@code cuioss/pm} and
 * the merge-request iid 7, because the paths of the answers name them; the head commit of the fixture; the
 * {@code gitlab} provider id and the {@code https://gitlab.com} origin; the status codes, the draft title prefix and the
 * outcome names of the contract.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("GitLab CI operations")
class GitLabCiOperationsTest {

    /** The forge origin the provider is bound to (contract: the gitlab.com web origin). */
    private static final String WEB_ORIGIN = "https://gitlab.com";
    /** The provider id (contract: the CI provider id of GitLab). */
    private static final String FORGE = "gitlab";
    /** The fixture group and project (contract: the fixture path). */
    private static final String GROUP = "cuioss";
    private static final String NAME = "pm";
    private static final RepositoryRef REPOSITORY = new RepositoryRef(FORGE, WEB_ORIGIN, GROUP, NAME);
    /** The merge-request iid of the fixture (contract: the fixture path). */
    private static final int IID = 7;
    private static final PullRequestRef PULL_REQUEST = new PullRequestRef(REPOSITORY, IID);
    /** The head commit of the fixture; a literal because the paths name it. */
    private static final String SHA = "cafebabe0123456789abcdef0123456789abcdef";
    /** The project path of the fixture (contract: GitLab's URL grammar, the encoded project path). */
    private static final String PROJECT = "/projects/" + URLEncoder.encode(GROUP + "/" + NAME,
            StandardCharsets.UTF_8);

    private final Routing routing = new Routing();
    private final List<HttpClient> clients = new CopyOnWriteArrayList<>();

    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/", HttpMethodMapper.GET, HttpMethodMapper.POST, HttpMethodMapper.PUT);
    }

    @BeforeEach
    void start(URIBuilder uriBuilder) {
        URI root = uriBuilder.build();
        var base = URI.create(root.getScheme() + "://" + root.getHost() + ":" + root.getPort() + "/");
        var http = new HttpClient(HttpGenerators.endpointAt(base).next(), () -> Optional.of("glpat-token"),
                Map.of("Accept", "application/json"));
        clients.add(http);
        provider = new GitLabCiProvider(WEB_ORIGIN, http);
    }

    private GitLabCiProvider provider;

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

    private static String pipelinesTarget() {
        return PROJECT + "/pipelines?sha=" + URLEncoder.encode(SHA, StandardCharsets.UTF_8) + "&per_page=100";
    }

    private static String pipeline(String id, String status, String headSha) {
        return "{\"id\":" + id + ",\"status\":\"" + status + "\",\"sha\":\"" + headSha + "\",\"ref\":\"run-" + id
                + "\"}";
    }

    private Object bodyOf(RecordedRequest request) {
        assertNotNull(request.getBody(), "the request carries a body");
        return Json.parse(request.getBody().utf8()).orElseThrow();
    }

    @Test
    @DisplayName("checks reads the commit statuses and the pipeline jobs")
    void checksReadsStatusesAndJobs() {
        on("GET", PROJECT + "/repository/commits/" + SHA + "/statuses?per_page=100",
                json("[{\"name\":\"external\",\"status\":\"success\"}]"));
        on("GET", pipelinesTarget(), json("[{\"id\":41}]"));
        on("GET", PROJECT + "/pipelines/41/jobs?per_page=100",
                json("[{\"name\":\"build\",\"status\":\"success\"},{\"name\":\"test\",\"status\":\"failed\"}]"));

        Result<CheckRuns> result = provider.checks(REPOSITORY, SHA);

        CheckRuns runs = result.value();
        assertAll("the GitLab check read",
                () -> assertTrue(result.isOk(), "the GitLab check read is an OK result"),
                () -> assertTrue(result.complete(), "a complete check result is complete"),
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, runs.completeness(), "the read is complete"),
                () -> assertTrue(runs.hasChecks(), "the GitLab check read saw checks"),
                () -> assertFalse(runs.green(), "a failed job is never green"),
                () -> assertEquals(3, runs.checks().size(), "the statuses and the jobs are read"));
    }

    @Test
    @DisplayName("checks reports a complete empty check read as not green")
    void checksEmptyIsNotGreen() {
        on("GET", PROJECT + "/repository/commits/" + SHA + "/statuses?per_page=100", json("[]"));
        on("GET", pipelinesTarget(), json("[]"));

        Result<CheckRuns> result = provider.checks(REPOSITORY, SHA);

        CheckRuns runs = result.value();
        assertAll("the empty GitLab check read",
                () -> assertTrue(result.isOk(), "an empty check read is an OK result"),
                () -> assertTrue(result.complete(), "an empty check result is complete"),
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, runs.completeness(),
                        "the empty check read is complete"),
                () -> assertFalse(runs.hasChecks(), "an empty check read saw no checks"),
                () -> assertFalse(runs.green(), "an empty check read is never green"));
    }

    @Test
    @DisplayName("checks mirrors incomplete completeness to Result.complete on page cap")
    void checksPageCapMirrorsResultCompleteness() {
        on("GET", PROJECT + "/repository/commits/" + SHA + "/statuses?per_page=100",
                Routing.response(200, "[{\"name\":\"external\",\"status\":\"success\"}]",
                        Map.of("Content-Type", "application/json",
                                "Link", "<https://other.example/next>; rel=\"next\"")));
        on("GET", pipelinesTarget(), json("[]"));

        Result<CheckRuns> result = provider.checks(REPOSITORY, SHA);

        assertAll("the cut GitLab check read",
                () -> assertTrue(result.isOk(), "a cut check read answers OK"),
                () -> assertFalse(result.complete(), "a cut check result is incomplete"),
                () -> assertEquals(CheckRuns.Completeness.INCOMPLETE, result.value().completeness(),
                        "the cut check read is incomplete"),
                () -> assertFalse(result.value().green(), "a cut check read is never green"));
    }

    @Test
    @DisplayName("createPullRequest posts the merge request and prefixes a draft title")
    void createPostsMergeRequest() {
        on("POST", PROJECT + "/merge_requests",
                json("{\"iid\":" + IID + ",\"web_url\":\"" + WEB_ORIGIN + "/" + GROUP + "/" + NAME
                        + "/-/merge_requests/" + IID + "\"}"));
        var creation = new PullRequestCreation(REPOSITORY, "feature", "main", "A title", "A body", true);

        Result<PullRequestCreation.Created> result = provider.createPullRequest(creation);

        var body = (Map<?, ?>) bodyOf(routing.requests().getFirst());
        assertAll("the created merge request",
                () -> assertTrue(result.isOk(), "the create of the merge request is OK"),
                () -> assertEquals(IID, result.value().reference().number(), "the created reference carries the iid"),
                () -> assertEquals("Draft: A title", body.get("title"), "a draft carries the title prefix"));
    }

    @Test
    @DisplayName("createPullRequest maps a duplicate merge request to rejected")
    void createDuplicateIsRejected() {
        on("POST", PROJECT + "/merge_requests",
                Routing.json(409, "{\"message\":\"Another open merge request already exists\"}"));
        var creation = new PullRequestCreation(REPOSITORY, "feature", "main", "A title", "A body", false);

        assertEquals(Result.Outcome.REJECTED, provider.createPullRequest(creation).outcome(),
                "the duplicate answer is a rejection");
    }

    @Test
    @DisplayName("editPullRequestBody sends the new description")
    void editSendsTheDescription() {
        on("PUT", PROJECT + "/merge_requests/" + IID, json("{\"iid\":" + IID + ",\"web_url\":\"" + WEB_ORIGIN
                + "/-/merge_requests/" + IID + "\"}"));

        Result<PullRequestCreation.Created> result = provider.editPullRequestBody(PULL_REQUEST, "the new body");

        assertAll("the edited merge request",
                () -> assertTrue(result.isOk(), "the body edit is an OK result"),
                () -> assertEquals("the new body",
                        ((Map<?, ?>) bodyOf(routing.requests().getFirst())).get("description"),
                        "the description reaches the forge"));
    }

    @Test
    @DisplayName("findPullRequests lists the merge requests of a branch with their state")
    void findListsEveryState() {
        String sourceProject = Generators.integers(100, 999_999).next().toString();
        on("GET", PROJECT + "/merge_requests?source_branch=feature&state=all&per_page=100",
                json("[{\"iid\":1,\"state\":\"opened\",\"source_project_id\":" + sourceProject + ",\"web_url\":\""
                        + WEB_ORIGIN + "/" + GROUP + "/" + NAME + "/-/merge_requests/1\"},"
                        + "{\"iid\":2,\"state\":\"closed\",\"source_project_id\":" + sourceProject + ",\"web_url\":\""
                        + WEB_ORIGIN + "/" + GROUP + "/" + NAME + "/-/merge_requests/2\"},"
                        + "{\"iid\":3,\"state\":\"merged\",\"source_project_id\":" + sourceProject + ",\"web_url\":\""
                        + WEB_ORIGIN + "/" + GROUP + "/" + NAME + "/-/merge_requests/3\"}]"));
        on("GET", "/projects/" + sourceProject, json("{\"path_with_namespace\":\"" + GROUP + "/" + NAME + "\"}"));

        Result<PullRequestLookup> result = provider.findPullRequests(REPOSITORY, "feature", null);

        assertAll("the states read",
                () -> assertEquals(List.of(PullRequest.State.OPEN, PullRequest.State.CLOSED, PullRequest.State.MERGED),
                        result.value().pullRequests().stream().map(PullRequestLookup.Entry::state).toList(),
                        "the three states are read"),
                () -> assertEquals(1L, routing.requests().stream()
                                .filter(request -> ("/projects/" + sourceProject).equals(request.getTarget())).count(),
                        "distinct source projects are read once"));
    }

    // contract: hand-written GitLab merge-request fixtures (target web_url + source_project_id; no live fork capture)
    @Test
    @DisplayName("findPullRequests narrows a hand-written fork MR fixture by source_project_id when web_url names target")
    void findFiltersByHeadOwner() {
        String aliceProject = Generators.integers(100, 499_999).next().toString();
        String bobProject = Generators.integers(500_000, 999_999).next().toString();
        on("GET", PROJECT + "/merge_requests?source_branch=feature&state=all&per_page=100",
                json("[{\"iid\":1,\"state\":\"opened\",\"source_project_id\":" + aliceProject + ",\"web_url\":\""
                        + WEB_ORIGIN + "/" + GROUP + "/" + NAME + "/-/merge_requests/1\"},"
                        + "{\"iid\":2,\"state\":\"opened\",\"source_project_id\":" + bobProject + ",\"web_url\":\""
                        + WEB_ORIGIN + "/" + GROUP + "/" + NAME + "/-/merge_requests/2\"}]"));
        on("GET", "/projects/" + aliceProject, json("{\"path_with_namespace\":\"alice/" + NAME + "\"}"));
        on("GET", "/projects/" + bobProject, json("{\"path_with_namespace\":\"bob/" + NAME + "\"}"));

        Result<PullRequestLookup> result = provider.findPullRequests(REPOSITORY, "feature", "alice");

        assertEquals(List.of(1), result.value().pullRequests().stream()
                        .map(entry -> entry.reference().number()).toList(),
                "only the requested fork owner matches");
    }

    @Test
    @DisplayName("findPullRequests matches a subgroup head owner against its namespace")
    void findMatchesSubgroupHeadOwner() {
        stubMergeRequestFromNamespace("group/sub");

        Result<PullRequestLookup> result = provider.findPullRequests(REPOSITORY, "feature", "group/sub");

        assertMatchedAndComplete(result, "the subgroup head owner");
    }

    // contract: GitLab namespaces are case-insensitive, so the head owner may be spelled in another case
    @Test
    @DisplayName("findPullRequests matches a head owner spelled in another case than its namespace")
    void findMatchesHeadOwnerInAnotherCase() {
        String namespace = Generators.letterStrings(3, 10).next().toLowerCase(Locale.ROOT);
        stubMergeRequestFromNamespace(namespace);

        Result<PullRequestLookup> result = provider.findPullRequests(REPOSITORY, "feature",
                namespace.toUpperCase(Locale.ROOT));

        assertMatchedAndComplete(result, "the head owner in another case");
    }

    /** One merge request of the branch whose source project lives in {@code namespace}; the target names the group. */
    private void stubMergeRequestFromNamespace(String namespace) {
        String project = Generators.integers(100, 999_999).next().toString();
        on("GET", PROJECT + "/merge_requests?source_branch=feature&state=all&per_page=100",
                json("[{\"iid\":1,\"state\":\"opened\",\"source_project_id\":" + project + ",\"web_url\":\""
                        + WEB_ORIGIN + "/" + GROUP + "/" + NAME + "/-/merge_requests/1\"}]"));
        on("GET", "/projects/" + project, json("{\"path_with_namespace\":\"" + namespace + "/" + NAME + "\"}"));
    }

    private static void assertMatchedAndComplete(Result<PullRequestLookup> result, String heading) {
        assertAll(heading,
                () -> assertEquals(List.of(1), result.value().pullRequests().stream()
                                .map(entry -> entry.reference().number()).toList(),
                        "the head owner matches its entry"),
                () -> assertTrue(result.value().complete(), "an attributed read is complete"));
    }

    @Test
    @DisplayName("findPullRequests excludes a fork merge request when headOwner is null")
    void findExcludesForkWhenHeadOwnerIsNull() {
        String forkProject = Generators.integers(100, 999_999).next().toString();
        on("GET", PROJECT + "/merge_requests?source_branch=feature&state=all&per_page=100",
                json("[{\"iid\":1,\"state\":\"opened\",\"source_project_id\":" + forkProject + ",\"web_url\":\""
                        + WEB_ORIGIN + "/" + GROUP + "/" + NAME + "/-/merge_requests/1\"}]"));
        on("GET", "/projects/" + forkProject, json("{\"path_with_namespace\":\"forkowner/" + NAME + "\"}"));

        Result<PullRequestLookup> result = provider.findPullRequests(REPOSITORY, "feature", null);

        assertAll("the fork when headOwner is omitted",
                () -> assertTrue(result.value().pullRequests().isEmpty(), "a fork MR is excluded when no owner"),
                () -> assertTrue(result.value().complete(), "excluding an attributed fork stays whole"));
    }

    @Test
    @DisplayName("findPullRequests fails closed on a row whose source owner cannot be read")
    void findUnattributableRowIsIncompleteAndNotAdmitted() {
        String deletedProject = Generators.integers(100, 999_999).next().toString();
        on("GET", PROJECT + "/merge_requests?source_branch=feature&state=all&per_page=100",
                json("[{\"iid\":1,\"state\":\"opened\",\"web_url\":\""
                        + WEB_ORIGIN + "/" + GROUP + "/" + NAME + "/-/merge_requests/1\"},"
                        + "{\"iid\":2,\"state\":\"opened\",\"source_project_id\":" + deletedProject + ",\"web_url\":\""
                        + WEB_ORIGIN + "/" + GROUP + "/" + NAME + "/-/merge_requests/2\"}]"));
        on("GET", "/projects/" + deletedProject, Routing.json(404, "{\"message\":\"404 Project Not Found\"}"));

        Result<PullRequestLookup> result = provider.findPullRequests(REPOSITORY, "feature", null);

        assertAll("the unattributable merge request rows",
                () -> assertTrue(result.value().pullRequests().isEmpty(),
                        "unattributable rows are never admitted"),
                () -> assertFalse(result.value().complete(),
                        "an unattributable row is never complete"),
                () -> assertFalse(result.complete(), "the Result complete flag mirrors lookup"));
    }

    @Test
    @DisplayName("findPullRequests keeps attributed rows when a source project response lacks path_with_namespace")
    void findSourceProjectWithoutPathKeepsAttributedRows() {
        String goodProject = Generators.integers(100, 499_999).next().toString();
        String incompleteProject = Generators.integers(500_000, 999_999).next().toString();
        on("GET", PROJECT + "/merge_requests?source_branch=feature&state=all&per_page=100",
                json("[{\"iid\":1,\"state\":\"opened\",\"source_project_id\":" + goodProject + ",\"web_url\":\""
                        + WEB_ORIGIN + "/" + GROUP + "/" + NAME + "/-/merge_requests/1\"},"
                        + "{\"iid\":2,\"state\":\"opened\",\"source_project_id\":" + incompleteProject
                        + ",\"web_url\":\"" + WEB_ORIGIN + "/" + GROUP + "/" + NAME + "/-/merge_requests/2\"}]"));
        on("GET", "/projects/" + goodProject, json("{\"path_with_namespace\":\"" + GROUP + "/" + NAME + "\"}"));
        on("GET", "/projects/" + incompleteProject, json("{\"id\":" + incompleteProject + "}"));

        Result<PullRequestLookup> result = provider.findPullRequests(REPOSITORY, "feature", null);

        assertAll("the lookup with one incomplete source project",
                () -> assertTrue(result.isOk(), "attributed rows stay readable"),
                () -> assertEquals(List.of(1), result.value().pullRequests().stream()
                        .map(entry -> entry.reference().number()).toList(), "the attributed row is retained"),
                () -> assertFalse(result.value().complete(), "missing source path marks lookup incomplete"),
                () -> assertFalse(result.complete(), "Result complete reflects incomplete lookup"));
    }

    @Test
    @DisplayName("findPullRequests answers a branch without a merge request as an empty list")
    void findNoneIsEmpty() {
        on("GET", PROJECT + "/merge_requests?source_branch=feature&state=all&per_page=100", json("[]"));

        Result<PullRequestLookup> result = provider.findPullRequests(REPOSITORY, "feature", null);

        assertAll("the empty find",
                () -> assertTrue(result.value().pullRequests().isEmpty(), "none found is an empty list"),
                () -> assertTrue(result.value().complete(), "an empty list is complete"));
    }

    @Test
    @DisplayName("closePullRequest posts the marked note and closes the merge request")
    void closePostsNoteThenCloses() {
        String reason = Generators.nonBlankStrings().next();
        on("GET", PROJECT + "/merge_requests/" + IID, json("{\"state\":\"opened\"}"));
        on("GET", PROJECT + "/merge_requests/" + IID + "/notes?sort=desc&order_by=created_at&per_page=100", json("[]"));
        on("POST", PROJECT + "/merge_requests/" + IID + "/notes", json("{\"id\":991}"));
        on("PUT", PROJECT + "/merge_requests/" + IID, json("{\"state\":\"closed\"}"));

        Result<PullRequestClosure> result = provider.closePullRequest(PULL_REQUEST, reason);

        var noteBody = (Map<?, ?>) bodyOf(routing.requests().stream()
                .filter(request -> "POST".equals(request.getMethod()) && request.getTarget().endsWith("/notes"))
                .findFirst().orElseThrow());
        var closeBody = (Map<?, ?>) bodyOf(routing.requests().getLast());
        assertAll("the closed merge request",
                () -> assertSame(PullRequestClosure.Outcome.CLOSED, result.value().outcome(), "the merge request is closed"),
                () -> assertEquals("991", result.value().commentId(), "the note id is carried"),
                () -> assertEquals("<!-- plan-marshall:ci.pr-close -->\n" + reason, noteBody.get("body"),
                        "the note carries the operation marker"),
                () -> assertEquals("close", closeBody.get("state_event"), "the close event is sent"));
    }

    @ParameterizedTest
    @ValueSource(ints = {422, 429, 500})
    @DisplayName("a retry while merge request stays open reuses the marked note without duplicate")
    void retryWhileStillOpenReusesMarkedNote(int closeFailureStatus) {
        String reason = Generators.nonBlankStrings().next();
        String existingNotes = "[{\"id\":991,\"body\":"
                + Json.write(PullRequestClosure.markedReason(reason)) + "}]";
        on("GET", PROJECT + "/merge_requests/" + IID, json("{\"state\":\"opened\"}"));
        on("GET", PROJECT + "/merge_requests/" + IID + "/notes?sort=desc&order_by=created_at&per_page=100", json("[]"));
        on("POST", PROJECT + "/merge_requests/" + IID + "/notes", json("{\"id\":991}"));
        on("PUT", PROJECT + "/merge_requests/" + IID,
                Routing.response(closeFailureStatus, "{\"message\":\"close failed\"}",
                        closeFailureStatus == 429 ? Map.of("Retry-After", "5") : Map.of()));

        Result<PullRequestClosure> first = provider.closePullRequest(PULL_REQUEST, reason);

        on("GET", PROJECT + "/merge_requests/" + IID, json("{\"state\":\"opened\"}"));
        on("GET", PROJECT + "/merge_requests/" + IID + "/notes?sort=desc&order_by=created_at&per_page=100", json(existingNotes));
        on("PUT", PROJECT + "/merge_requests/" + IID, json("{\"state\":\"closed\"}"));

        Result<PullRequestClosure> retry = provider.closePullRequest(PULL_REQUEST, reason);

        long notePosts = routing.requests().stream()
                .filter(request -> "POST".equals(request.getMethod()) && request.getTarget().endsWith("/notes"))
                .count();
        assertAll("the open-MR close retry after " + closeFailureStatus,
                () -> assertSame(PullRequestClosure.Outcome.COMMENT_POSTED_CLOSE_FAILED, first.value().outcome(),
                        "first failed close reports note posted"),
                () -> assertSame(PullRequestClosure.Outcome.CLOSED, retry.value().outcome(),
                        "retry closes using the existing note"),
                () -> assertEquals("991", retry.value().commentId(), "retry preserves the first note id"),
                () -> assertEquals(1, notePosts, "retry never posts a duplicate note"));
    }

    @Test
    @DisplayName("a cut newest-first notes read posts the marked note and closes when no marker shows")
    void cutNewestFirstNotesReadPostsAndCloses() {
        String reason = Generators.nonBlankStrings().next();
        on("GET", PROJECT + "/merge_requests/" + IID, json("{\"state\":\"opened\"}"));
        on("GET", PROJECT + "/merge_requests/" + IID + "/notes?sort=desc&order_by=created_at&per_page=100",
                Routing.response(200, "[{\"id\":100,\"body\":\"unrelated note\"}]",
                        Map.of("Content-Type", "application/json",
                                "Link", "<https://other.example/next>; rel=\"next\"")));
        on("POST", PROJECT + "/merge_requests/" + IID + "/notes", json("{\"id\":991}"));
        on("PUT", PROJECT + "/merge_requests/" + IID, json("{\"state\":\"closed\"}"));

        Result<PullRequestClosure> result = provider.closePullRequest(PULL_REQUEST, reason);

        long notePosts = routing.requests().stream()
                .filter(request -> "POST".equals(request.getMethod()) && request.getTarget().endsWith("/notes"))
                .count();
        assertAll("the newest-first cut notes read on close",
                () -> assertSame(PullRequestClosure.Outcome.CLOSED, result.value().outcome(),
                        "the cut read posts the marked note and closes"),
                () -> assertEquals("991", result.value().commentId(), "the posted note id is returned"),
                () -> assertEquals(1, notePosts, "the marked note is posted once"));
    }

    @Test
    @DisplayName("a marker on the newest page of a cut notes read is reused without posting")
    void cutNewestFirstNotesReadReusesMarker() {
        String reason = Generators.nonBlankStrings().next();
        String existingNotes = "[{\"id\":991,\"body\":"
                + Json.write(PullRequestClosure.markedReason(reason)) + "}]";
        on("GET", PROJECT + "/merge_requests/" + IID, json("{\"state\":\"opened\"}"));
        on("GET", PROJECT + "/merge_requests/" + IID + "/notes?sort=desc&order_by=created_at&per_page=100",
                Routing.response(200, existingNotes,
                        Map.of("Content-Type", "application/json",
                                "Link", "<https://other.example/next>; rel=\"next\"")));
        on("PUT", PROJECT + "/merge_requests/" + IID, json("{\"state\":\"closed\"}"));

        Result<PullRequestClosure> result = provider.closePullRequest(PULL_REQUEST, reason);

        long notePosts = routing.requests().stream()
                .filter(request -> "POST".equals(request.getMethod()) && request.getTarget().endsWith("/notes"))
                .count();
        assertAll("the marker on the newest cut page",
                () -> assertSame(PullRequestClosure.Outcome.CLOSED, result.value().outcome(),
                        "the marker lets the close proceed"),
                () -> assertEquals("991", result.value().commentId(), "the existing note id is reused"),
                () -> assertEquals(0, notePosts, "the retry posts no second note"));
    }

    @Test
    @DisplayName("closePullRequest answers an already closed merge request")
    void alreadyClosedChangesNothing() {
        on("GET", PROJECT + "/merge_requests/" + IID, json("{\"state\":\"closed\"}"));

        Result<PullRequestClosure> result = provider.closePullRequest(PULL_REQUEST, "closing the plan");

        assertSame(PullRequestClosure.Outcome.ALREADY_CLOSED, result.value().outcome(),
                "an already closed merge request changes nothing");
    }

    @Test
    @DisplayName("closePullRequest refuses a merged merge request")
    void mergedIsRefused() {
        on("GET", PROJECT + "/merge_requests/" + IID, json("{\"state\":\"merged\"}"));

        assertEquals(Result.Outcome.REJECTED, provider.closePullRequest(PULL_REQUEST, "reason").outcome(),
                "a merged merge request is refused");
    }

    @Test
    @DisplayName("cancelRun touches only the unfinished pipelines of the named head")
    void cancelTouchesOnlyTheNamedHead() {
        on("GET", pipelinesTarget(), json("[" + pipeline("1", "running", SHA) + ","
                + pipeline("2", "success", SHA) + "," + pipeline("3", "pending", "other-head") + "]"));
        on("POST", PROJECT + "/pipelines/1/cancel", json("{\"id\":1,\"status\":\"canceled\"}"));

        Result<RunCancellation> result = provider.cancelRun(REPOSITORY, SHA);

        RunCancellation cancellation = result.value();
        assertAll("the cancelled pipelines",
                () -> assertEquals(List.of("1"), cancellation.cancelled().stream()
                        .map(RunCancellation.Run::id).toList(), "the unfinished pipeline is cancelled"),
                () -> assertEquals(List.of("2"), cancellation.finished().stream()
                        .map(RunCancellation.Run::id).toList(), "the finished pipeline is reported"),
                () -> assertTrue(cancellation.uncancelled().isEmpty(), "no pipeline fails to cancel"));
    }

    @Test
    @DisplayName("cancelRun reports a pipeline it could not cancel with its cause")
    void uncancellablePipelineIsReported() {
        on("GET", pipelinesTarget(), json("[" + pipeline("1", "running", SHA) + "]"));
        on("POST", PROJECT + "/pipelines/1/cancel", Routing.json(403, "{\"message\":\"forbidden\"}"));

        Result<RunCancellation> result = provider.cancelRun(REPOSITORY, SHA);

        assertAll("the uncancelled pipeline",
                () -> assertTrue(result.value().cancelled().isEmpty(), "no pipeline is counted cancelled"),
                () -> assertEquals(1, result.value().uncancelled().size(), "the pipeline is reported uncancelled"));
    }

    @Test
    @DisplayName("a call against another origin is rejected before a request is sent")
    void anotherOriginIsRejected() {
        var foreign = new RepositoryRef(FORGE, "https://gitlab.example.com", GROUP, NAME);

        assertAll("the refused calls",
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.checks(foreign, SHA).outcome(), "the check read is rejected"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.cancelRun(foreign, SHA).outcome(), "the cancel is rejected"),
                () -> assertTrue(routing.requests().isEmpty(), "no request is sent to the forge"));
    }

    @ParameterizedTest
    @CsvSource({"created,QUEUED", "waiting_for_resource,QUEUED", "preparing,QUEUED", "pending,QUEUED",
            "scheduled,QUEUED", "running,IN_PROGRESS", "success,COMPLETED", "failed,COMPLETED",
            "canceled,COMPLETED", "skipped,COMPLETED", "manual,COMPLETED", "other,UNKNOWN"})
    @DisplayName("checks maps every documented state")
    void checksMapsEveryState(String status, CheckRuns.State expected) {
        on("GET", PROJECT + "/repository/commits/" + SHA + "/statuses?per_page=100",
                json("[{\"name\":\"external\",\"status\":\"" + status + "\"}]"));
        on("GET", pipelinesTarget(), json("[]"));

        assertEquals(expected, provider.checks(REPOSITORY, SHA).value().checks().getFirst().state(),
                "the state is mapped by its documented name");
    }

    @ParameterizedTest
    @CsvSource({"success,SUCCESS", "failed,FAILURE", "canceled,CANCELLED", "skipped,SKIPPED",
            "manual,ACTION_REQUIRED", "other,NONE"})
    @DisplayName("checks maps every documented conclusion")
    void checksMapsEveryConclusion(String status, CheckRuns.Conclusion expected) {
        on("GET", PROJECT + "/repository/commits/" + SHA + "/statuses?per_page=100",
                json("[{\"name\":\"external\",\"status\":\"" + status + "\"}]"));
        on("GET", pipelinesTarget(), json("[]"));

        assertEquals(expected, provider.checks(REPOSITORY, SHA).value().checks().getFirst().conclusion(),
                "the conclusion is mapped by its documented name");
    }

    @Test
    @DisplayName("checks answers a status page that is no array as failed")
    void checksStatusPageIsNoArrayFails() {
        on("GET", PROJECT + "/repository/commits/" + SHA + "/statuses?per_page=100", json("{}"));

        assertEquals(Result.Outcome.FAILED, provider.checks(REPOSITORY, SHA).outcome(),
                "a status page that is no array is refused");
    }

    @Test
    @DisplayName("checks answers a job without a name as failed")
    void checksJobWithoutNameFails() {
        on("GET", PROJECT + "/repository/commits/" + SHA + "/statuses?per_page=100", json("[]"));
        on("GET", pipelinesTarget(), json("[{\"id\":41}]"));
        on("GET", PROJECT + "/pipelines/41/jobs?per_page=100", json("[{\"status\":\"success\"}]"));

        assertEquals(Result.Outcome.FAILED, provider.checks(REPOSITORY, SHA).outcome(),
                "a job without a name is refused");
    }

    @Test
    @DisplayName("checks answers a pipeline page that is no array as failed")
    void checksPipelinePageIsNoArrayFails() {
        on("GET", PROJECT + "/repository/commits/" + SHA + "/statuses?per_page=100", json("[]"));
        on("GET", pipelinesTarget(), json("{}"));

        assertEquals(Result.Outcome.FAILED, provider.checks(REPOSITORY, SHA).outcome(),
                "a pipeline page that is no array is refused");
    }

    @Test
    @DisplayName("createPullRequest answers an out-of-range iid as failed")
    void createWithOutOfRangeIidFails() {
        on("POST", PROJECT + "/merge_requests",
                json("{\"iid\":4294967297,\"web_url\":\"" + WEB_ORIGIN + "/x\"}"));

        assertEquals(Result.Outcome.FAILED,
                provider.createPullRequest(new PullRequestCreation(REPOSITORY, "f", "main", "t", "b", false)).outcome(),
                "an iid outside the int range is refused, never truncated");
    }

    @Test
    @DisplayName("createPullRequest answers an answer without an iid as failed")
    void createWithoutIidFails() {
        on("POST", PROJECT + "/merge_requests", json("{\"web_url\":\"" + WEB_ORIGIN + "/x\"}"));

        assertEquals(Result.Outcome.FAILED,
                provider.createPullRequest(new PullRequestCreation(REPOSITORY, "f", "main", "t", "b", false)).outcome(),
                "an answer without an iid is refused");
    }

    @Test
    @DisplayName("findPullRequests answers a page that is no array as failed")
    void findPageIsNoArrayFails() {
        on("GET", PROJECT + "/merge_requests?source_branch=feature&state=all&per_page=100", json("{}"));

        assertEquals(Result.Outcome.FAILED, provider.findPullRequests(REPOSITORY, "feature", null).outcome(),
                "a page that is no array is refused");
    }

    @Test
    @DisplayName("closePullRequest answers an unknown state as failed")
    void closeUnknownStateFails() {
        on("GET", PROJECT + "/merge_requests/" + IID, json("{\"state\":\"weird\"}"));

        assertEquals(Result.Outcome.FAILED, provider.closePullRequest(PULL_REQUEST, "reason").outcome(),
                "an unknown state is no close decision");
    }

    @Test
    @DisplayName("closePullRequest propagates a failed reason note")
    void closeNoteFailurePropagates() {
        on("GET", PROJECT + "/merge_requests/" + IID, json("{\"state\":\"opened\"}"));
        on("GET", PROJECT + "/merge_requests/" + IID + "/notes?sort=desc&order_by=created_at&per_page=100", json("[]"));
        on("POST", PROJECT + "/merge_requests/" + IID + "/notes", Routing.json(500, "{}"));

        assertAll("the failed note",
                () -> assertEquals(Result.Outcome.FAILED, provider.closePullRequest(PULL_REQUEST, "r").outcome(),
                        "a failed note is the operation's outcome"),
                () -> assertEquals(3, routing.requests().size(), "no close follows a failed note"));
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
    @DisplayName("closePullRequest rejects another origin before anything is sent")
    void closeAnotherOriginIsRejected() {
        var foreign = new PullRequestRef(new RepositoryRef(FORGE, "https://gitlab.example.com", GROUP, NAME), IID);

        Result<PullRequestClosure> result = provider.closePullRequest(foreign, Generators.nonBlankStrings().next());

        assertAll("the foreign origin close",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "foreign origin close is rejected"),
                () -> assertTrue(routing.requests().isEmpty(), "foreign origin close sends no request"));
    }

    @Test
    @DisplayName("closePullRequest answers COMMENT_POSTED_CLOSE_FAILED when close fails and avoids second note on closed retry")
    void closeFailureReturnsCommentPostedCloseFailed() {
        String reason = Generators.nonBlankStrings().next();
        on("GET", PROJECT + "/merge_requests/" + IID, json("{\"state\":\"opened\"}"));
        on("GET", PROJECT + "/merge_requests/" + IID + "/notes?sort=desc&order_by=created_at&per_page=100", json("[]"));
        on("POST", PROJECT + "/merge_requests/" + IID + "/notes", json("{\"id\":991}"));
        on("PUT", PROJECT + "/merge_requests/" + IID, Routing.json(500, "{\"message\":\"boom\"}"));
        on("GET", PROJECT + "/merge_requests/" + IID, json("{\"state\":\"closed\"}"));

        Result<PullRequestClosure> failed = provider.closePullRequest(PULL_REQUEST, reason);
        Result<PullRequestClosure> retried = provider.closePullRequest(PULL_REQUEST, reason);

        long notePosts = routing.requests().stream()
                .filter(request -> "POST".equals(request.getMethod()) && request.getTarget().endsWith("/notes"))
                .count();
        assertAll("the failed GitLab close and closed retry",
                () -> assertSame(PullRequestClosure.Outcome.COMMENT_POSTED_CLOSE_FAILED, failed.value().outcome(),
                        "failed close reports note posted outcome"),
                () -> assertEquals("991", failed.value().commentId(), "failed close preserves posted note id"),
                () -> assertSame(PullRequestClosure.Outcome.ALREADY_CLOSED, retried.value().outcome(),
                        "subsequent closed retry answers already closed"),
                () -> assertEquals(1, notePosts, "subsequent retry posts no duplicate note"));
    }
}
