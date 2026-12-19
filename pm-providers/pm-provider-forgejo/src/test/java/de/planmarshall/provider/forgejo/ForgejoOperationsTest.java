/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.forgejo;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;


import mockwebserver3.MockResponse;
import mockwebserver3.RecordedRequest;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.provider.ci.CheckRuns;
import de.planmarshall.provider.ci.CodeSearch;
import de.planmarshall.provider.ci.GrantedTarget;
import de.planmarshall.provider.ci.MergeMethod;
import de.planmarshall.provider.ci.MergeOutcome;
import de.planmarshall.provider.ci.MergeRefusal;
import de.planmarshall.provider.ci.OrganisationRepositories;
import de.planmarshall.provider.ci.PullRequest;
import de.planmarshall.provider.ci.PullRequestClosure;
import de.planmarshall.provider.ci.PullRequestCreation;
import de.planmarshall.provider.ci.PullRequestLookup;
import de.planmarshall.provider.ci.PullRequestRef;
import de.planmarshall.provider.ci.QueueMembership;
import de.planmarshall.provider.ci.RepositoryFile;
import de.planmarshall.provider.ci.RepositoryLabels;
import de.planmarshall.provider.ci.RepositoryRef;
import de.planmarshall.provider.ci.RunCancellation;
import de.planmarshall.provider.ci.UnsupportedOperation;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Json;
import de.planmarshall.provider.http.Result;
import de.planmarshall.provider.http.testing.generators.HttpGenerators;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The Forgejo finalize operations and the four granted reads against a mock Forgejo API.
 * <p>
 * Contract literals, kept by design: the Forgejo provider id, origin, API paths and JSON member names, the
 * {@code 409} status (classified by text or follow-up head read, never by status alone), the closed refusal members
 * and the {@code 50}-entry page bound. The owner,
 * repository, numbers, commits and texts are generated.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("Forgejo operations")
class ForgejoOperationsTest {

    private static final String FORGE = ForgejoCiProvider.PROVIDER_ID;
    private static final String ORIGIN = "https://codeberg.org";

    private final Deque<MockResponse> answers = new ArrayDeque<>();
    private final List<RecordedRequest> seen = new CopyOnWriteArrayList<>();
    private String owner;
    private String name;
    private RepositoryRef repository;
    private HttpClient http;
    private ForgejoCiProvider provider;

    ModuleDispatcherElement getModuleDispatcher() {
        return new ModuleDispatcherElement() {
            @Override
            public String getBaseUrl() {
                return "/";
            }

            @Override
            public Optional<MockResponse> handleGet(RecordedRequest request) {
                return answer(request);
            }

            @Override
            public Optional<MockResponse> handlePost(RecordedRequest request) {
                return answer(request);
            }

            @Override
            public Optional<MockResponse> handlePut(RecordedRequest request) {
                return answer(request);
            }

            @Override
            public Optional<MockResponse> handlePatch(RecordedRequest request) {
                return answer(request);
            }

            private Optional<MockResponse> answer(RecordedRequest request) {
                seen.add(request);
                MockResponse next = answers.poll();
                return Optional.ofNullable(next);
            }

            @Override
            public Set<HttpMethodMapper> supportedMethods() {
                return Set.of(HttpMethodMapper.GET, HttpMethodMapper.POST, HttpMethodMapper.PUT,
                        HttpMethodMapper.PATCH);
            }
        };
    }

    @BeforeEach
    void start(URIBuilder uriBuilder) {
        URI root = uriBuilder.build();
        owner = CoreGenerators.lowerCaseWords(3, 10).next();
        name = CoreGenerators.lowerCaseWords(3, 10).next();
        repository = new RepositoryRef(FORGE, ORIGIN, owner, name);
        http = new HttpClient(HttpGenerators.endpointAt(URI.create(
                        root.getScheme() + "://" + root.getHost() + ":" + root.getPort() + "/api/v1")).next(),
                () -> Optional.of("forgejo-token"), Map.of());
        provider = new ForgejoCiProvider(ORIGIN, http);
    }

    private void enqueue(MockResponse response) {
        answers.add(response);
    }

    private int received() {
        return seen.size();
    }

    private RecordedRequest take() {
        if (seen.isEmpty()) {
            throw new IllegalStateException("no request was recorded");
        }
        return seen.removeFirst();
    }

    @AfterEach
    void stop() {
        http.close();
    }

    private static int number() {
        return Generators.integers(1, 100_000).next();
    }

    private static String commit() {
        return Generators.strings("0123456789abcdef", 40, 40).next();
    }

    private String repoPath() {
        return "/api/v1/repos/" + owner + "/" + name;
    }

    private static MockResponse json(int status, String body) {
        return new MockResponse.Builder().code(status).body(body)
                .addHeader("Content-Type", "application/json").build();
    }

    private static MockResponse json(int status, String body, Map<String, String> headers) {
        var builder = new MockResponse.Builder().code(status).body(body)
                .addHeader("Content-Type", "application/json");
        headers.forEach(builder::addHeader);
        return builder.build();
    }

    private void enqueueFullPages(String body) {
        for (int page = 0; page < ForgejoClient.MAX_LIST_PAGES; page++) {
            enqueue(json(200, body, Map.of("X-HasMore", "true")));
        }
    }

    private List<RecordedRequest> recorded() {
        var copy = new ArrayList<>(seen);
        seen.clear();
        return copy;
    }

    @Test
    @DisplayName("merge sends the head bind and answers accepted with the merge commit")
    void mergeAccepted() {
        int index = number();
        String head = commit();
        String mergeCommit = commit();
        enqueue(json(200, "{\"merge_commit_sha\":\"" + mergeCommit + "\"}"));

        Result<MergeOutcome> result = provider.merge(new PullRequestRef(repository, index), head,
                MergeMethod.SQUASH);

        RecordedRequest request = take();
        Map<?, ?> body = (Map<?, ?>) Json.parse(request.getBody().utf8()).orElseThrow();
        assertAll("the accepted merge",
                () -> assertEquals(MergeOutcome.Kind.ACCEPTED, result.value().kind(), "the merge is accepted"),
                () -> assertEquals(Optional.of(mergeCommit), result.value().mergeCommit(),
                        "the merge commit is returned"),
                () -> assertEquals("POST", request.getMethod(), "the merge request is a POST"),
                () -> assertEquals(repoPath() + "/pulls/" + index + "/merge", request.getTarget(),
                        "the merge addresses the pull request"),
                () -> assertEquals(head, body.get("head_commit_id"), "the head is bound in the request"),
                () -> assertEquals("squash", body.get("Do"), "the merge method is sent"));
    }

    @Test
    @DisplayName("a 409 head-moved answer is HEAD_MOVED and sends no follow-up read")
    void mergeHeadMoved() {
        enqueue(json(409, "{\"message\":\"head branch was modified\"}"));

        Result<MergeOutcome> result = provider.merge(new PullRequestRef(repository, number()), commit(),
                MergeMethod.MERGE);

        assertAll("the moved head",
                () -> assertEquals(MergeOutcome.Kind.HEAD_MOVED, result.value().kind(),
                        "the head-moved outcome is returned"),
                () -> assertEquals(1, received(), "no follow-up read is sent"));
    }

    @Test
    @DisplayName("a 409 with conflict text is CONFLICT and sends no follow-up read")
    void merge409ConflictText() {
        enqueue(json(409, "{\"message\":\"merge conflict\"}"));

        Result<MergeOutcome> result = provider.merge(new PullRequestRef(repository, number()), commit(),
                MergeMethod.MERGE);

        assertAll("the conflict text",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "the merge is refused"),
                () -> assertEquals(MergeRefusal.CONFLICT, result.value().refusal(),
                        "the conflict text decides the refusal"),
                () -> assertEquals(1, received(), "the table row needs no follow-up read"));
    }

    @Test
    @DisplayName("a 409 without classifying text re-reads once and a moved head is HEAD_MOVED")
    void merge409RereadShowsMovedHead() {
        int index = number();
        String expected = commit();
        enqueue(json(409, "{}"));
        enqueue(json(200, pullBodyWithHead(index, "open", commit())));

        Result<MergeOutcome> result = provider.merge(new PullRequestRef(repository, index), expected,
                MergeMethod.MERGE);

        assertAll("the moved head read",
                () -> assertEquals(MergeOutcome.Kind.HEAD_MOVED, result.value().kind(),
                        "another head is head moved"),
                () -> assertEquals(2, received(), "exactly one follow-up read is sent"));
    }

    @Test
    @DisplayName("a 409 without classifying text re-reads once and an unchanged head is CONFLICT")
    void merge409RereadShowsUnchangedHead() {
        int index = number();
        String expected = commit();
        enqueue(json(409, "{}"));
        enqueue(json(200, pullBodyWithHead(index, "open", expected)));

        Result<MergeOutcome> result = provider.merge(new PullRequestRef(repository, index), expected,
                MergeMethod.MERGE);

        assertAll("the unchanged head read",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "the merge is refused"),
                () -> assertEquals(MergeRefusal.CONFLICT, result.value().refusal(),
                        "an unchanged head is a conflict"),
                () -> assertEquals(2, received(), "exactly one follow-up read is sent"));
    }

    @Test
    @DisplayName("a 409 without classifying text re-reads once and a failed re-read is UNKNOWN")
    void merge409RereadFails() {
        int index = number();
        enqueue(json(409, "{}"));
        enqueue(json(500, "{}"));

        Result<MergeOutcome> result = provider.merge(new PullRequestRef(repository, index), commit(),
                MergeMethod.MERGE);

        assertAll("the failed re-read",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(),
                        "the merge is refused"),
                () -> assertEquals(MergeRefusal.UNKNOWN, result.value().refusal(),
                        "a failed follow-up read is unknown"),
                () -> assertEquals(2, received(), "exactly one follow-up read is sent"));
    }

    static Stream<Arguments> refusalRows() {
        return Stream.of(
                Arguments.of(405, "merge conflict", MergeRefusal.CONFLICT),
                Arguments.of(405, "the method is not allowed", MergeRefusal.METHOD_NOT_ALLOWED),
                Arguments.of(405, "pull request is a draft", MergeRefusal.DRAFT),
                Arguments.of(405, "required status check missing", MergeRefusal.CHECKS_PENDING),
                Arguments.of(405, "review required", MergeRefusal.REVIEW_REQUIRED),
                Arguments.of(405, "branch is behind", MergeRefusal.BEHIND),
                Arguments.of(422, "draft", MergeRefusal.DRAFT));
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @MethodSource("refusalRows")
    @DisplayName("each Forgejo refusal maps into its closed class")
    void refusalMapsIntoItsClass(int status, String message, MergeRefusal expected) {
        enqueue(json(status, "{\"message\":\"" + message + "\"}"));

        Result<MergeOutcome> result = provider.merge(new PullRequestRef(repository, number()), commit(),
                MergeMethod.MERGE);

        assertAll("the mapped refusal",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(), "the merge is refused"),
                () -> assertEquals(expected, result.value().refusal(), "the refusal class is mapped"),
                () -> assertEquals(1, received(), "a table row needs no follow-up read"));
    }

    @Test
    @DisplayName("an unmapped refusal is unknown and not a guessed class")
    void unmappedRefusalIsUnknown() {
        enqueue(json(400, "{\"message\":\"something unexpected\"}"));

        Result<MergeOutcome> result = provider.merge(new PullRequestRef(repository, number()), commit(),
                MergeMethod.MERGE);

        assertAll("the unmapped refusal",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, result.value().kind(), "the merge is refused"),
                () -> assertEquals(MergeRefusal.UNKNOWN, result.value().refusal(),
                        "an unmapped refusal is unknown"),
                () -> assertEquals(1, received(), "an unmapped status sends no follow-up"));
    }

    @Test
    @DisplayName("merge on another origin is rejected before anything is sent")
    void mergeAnotherOrigin() {
        var other = new RepositoryRef(FORGE, "https://forgejo.example", owner, name);

        Result<MergeOutcome> result = provider.merge(new PullRequestRef(other, number()), commit(),
                MergeMethod.MERGE);

        assertAll("the foreign origin",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "another origin is rejected"),
                () -> assertEquals(0, received(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("a provider without a queue answers enqueue blocked and membership absent without a request")
    void absentQueue() {
        Result<MergeOutcome> enqueue = provider.enqueue(new PullRequestRef(repository, number()), commit());
        Result<QueueMembership> membership =
                provider.queueMembership(new PullRequestRef(repository, number()));

        assertAll("the absent queue",
                () -> assertEquals(MergeOutcome.Kind.NOT_MERGEABLE, enqueue.value().kind(),
                        "an enqueue is refused"),
                () -> assertEquals(MergeRefusal.BLOCKED, enqueue.value().refusal(),
                        "the absent queue is blocked"),
                () -> assertFalse(membership.value().queued(), "no pull request is queued"),
                () -> assertTrue(membership.value().complete(), "the empty queue read is complete"),
                () -> assertEquals(0, received(), "no queue request is sent"));
    }

    @Test
    @DisplayName("checks read the commit statuses and are green only when all succeed")
    void checksComplete() {
        enqueue(json(200, "[{\"context\":\"build\",\"status\":\"success\"},"
                + "{\"context\":\"lint\",\"status\":\"success\"}]"));

        Result<CheckRuns> result = provider.checks(repository, commit());

        assertAll("the complete checks",
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, result.value().completeness(),
                        "the read is complete"),
                () -> assertTrue(result.value().green(), "all successful checks are green"),
                () -> assertEquals(List.of("build", "lint"),
                        result.value().checks().stream().map(CheckRuns.Check::name).toList(),
                        "the contexts are the check names"));
    }

    @Test
    @DisplayName("checks keep the newest status per context across status history rows")
    void checksKeepNewestStatusPerContext() {
        enqueue(json(200, "[{\"context\":\"build\",\"status\":\"success\",\"id\":2},"
                + "{\"context\":\"build\",\"status\":\"pending\",\"id\":1},"
                + "{\"context\":\"lint\",\"status\":\"success\"},"
                + "{\"context\":\"lint\",\"status\":\"failure\"},"
                + "{\"context\":\"test\",\"status\":\"failure\"},"
                + "{\"context\":\"test\",\"status\":\"success\",\"id\":5}]"));

        Result<CheckRuns> result = provider.checks(repository, commit());

        assertAll("the status history",
                () -> assertEquals(List.of("build", "lint", "test"),
                        result.value().checks().stream().map(CheckRuns.Check::name).toList(),
                        "one row per context is kept in order"),
                () -> assertTrue(result.value().green(), "only the newest status of each context counts"));
    }

    @Test
    @DisplayName("checks report an incomplete read when the reported total is not reached")
    void checksIncompleteBelowTheReportedTotal() {
        enqueue(json(200, "[{\"context\":\"build\",\"status\":\"success\"}]",
                Map.of("X-Total-Count", "2", "X-HasMore", "false")));
        enqueue(json(200, "[]"));

        Result<CheckRuns> result = provider.checks(repository, commit());

        assertAll("the total not reached",
                () -> assertEquals(CheckRuns.Completeness.PAGE_CAP, result.value().completeness(),
                        "a read below the reported total is incomplete"),
                () -> assertFalse(result.value().green(), "an incomplete read is never green"),
                () -> assertFalse(result.complete(), "the result mirrors the incompleteness"));
    }

    @Test
    @DisplayName("a list that reaches its reported total is complete without another page")
    void labelsReachTheReportedTotal() {
        enqueue(json(200, "[{\"name\":\"bug\"}]", Map.of("X-Total-Count", "1")));

        Result<RepositoryLabels> result = provider.labels(GrantedTarget.repository(repository));

        assertAll("the total reached",
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, result.value().completeness(),
                        "a list that reaches the total is complete"),
                () -> assertTrue(result.complete(), "the result is complete"));
    }

    @Test
    @DisplayName("a list page with a null entry is refused instead of throwing")
    void nullListEntryRefused() {
        enqueue(json(200, "[null]"));

        Result<CheckRuns> result = provider.checks(repository, commit());

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a null list entry is refused");
    }

    @Test
    @DisplayName("checks at the page cap are never green")
    void checksPageCap() {
        var entries = new StringBuilder("[");
        for (int i = 0; i < ForgejoClient.LIST_PAGE_SIZE; i++) {
            if (i > 0) {
                entries.append(',');
            }
            entries.append("{\"context\":\"c").append(i).append("\",\"status\":\"success\"}");
        }
        entries.append(']');
        enqueueFullPages(entries.toString());

        Result<CheckRuns> result = provider.checks(repository, commit());

        assertAll("the cut checks",
                () -> assertEquals(CheckRuns.Completeness.PAGE_CAP, result.value().completeness(),
                        "a page cap is incomplete"),
                () -> assertFalse(result.value().green(), "an incomplete read is never green"),
                () -> assertFalse(result.complete(), "the result mirrors the incompleteness"));
    }

    @Test
    @DisplayName("cancelRun answers the closed unsupported value")
    void cancelRunUnsupported() {
        Result<RunCancellation> result = provider.cancelRun(repository, commit());

        assertAll("the unsupported cancel",
                () -> assertTrue(UnsupportedOperation.isUnsupported(result), "the answer is unsupported"),
                () -> assertEquals(0, received(), "the answer sends no request"));
    }

    @Test
    @DisplayName("pr-create opens a pull request and sends the title, body and branches")
    void createPullRequest() {
        int created = number();
        String url = "https://codeberg.org/" + owner + "/" + name + "/pulls/" + created;
        enqueue(json(200, "[]"));
        enqueue(json(201, "{\"number\":" + created + ",\"html_url\":\"" + url + "\"}"));

        Result<PullRequestCreation.Created> result = provider.createPullRequest(new PullRequestCreation(repository,
                "feature", "main", "a title", "a body", false));

        List<RecordedRequest> requests = recorded();
        RecordedRequest lookup = requests.get(0);
        RecordedRequest create = requests.get(1);
        Map<?, ?> body = (Map<?, ?>) Json.parse(create.getBody().utf8()).orElseThrow();
        assertAll("the created pull request",
                () -> assertEquals(repoPath() + "/pulls?state=open&limit=50&page=1", lookup.getTarget(),
                        "the duplicate rule reads only open pull requests"),
                () -> assertEquals(2, requests.size(), "one lookup and one creation are sent"),
                () -> assertEquals(created, result.value().reference().number(), "the new number is returned"),
                () -> assertEquals(url, result.value().url(), "the created URL is returned"),
                () -> assertEquals("POST", create.getMethod(), "the creation is a POST"),
                () -> assertEquals(repoPath() + "/pulls", create.getTarget(), "the creation addresses pulls"),
                () -> assertEquals("feature", body.get("head"), "the head branch is sent"),
                () -> assertEquals("main", body.get("base"), "the base branch is sent"),
                () -> assertEquals("a title", body.get("title"), "the title is sent in the payload"),
                () -> assertEquals("a body", body.get("body"), "the body is sent in the payload"),
                () -> assertFalse(body.containsKey("draft"), "no unsupported draft member is sent"));
    }

    @Test
    @DisplayName("pr-create refuses a draft request before anything is sent")
    void createPullRequestDraftRefused() {
        Result<PullRequestCreation.Created> result = provider.createPullRequest(new PullRequestCreation(repository,
                "feature", "main", "a title", "", true));

        assertAll("the refused draft",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a draft request is rejected"),
                () -> assertEquals(0, received(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("pr-create refuses an existing open pull request of the head and creates no second one")
    void createPullRequestRefused() {
        String head = "feature";
        String rows = "[" + pullRow(number(), "open", false, head, owner + "/" + name) + "]";
        enqueue(json(200, rows));

        Result<PullRequestCreation.Created> result = provider.createPullRequest(new PullRequestCreation(repository,
                head, "main", "a title", "", false));

        assertAll("the existing open pull request",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "the creation is rejected"),
                () -> assertEquals(1, received(), "no create request is sent"));
    }

    @Test
    @DisplayName("pr-create refuses when the existing-pull-request lookup is cut at the page cap")
    void createPullRequestRefusedOnCutLookup() {
        String row = pullRow(number(), "open", false, "other", owner + "/" + name);
        enqueueFullPages("[" + row + "]");

        Result<PullRequestCreation.Created> result = provider.createPullRequest(new PullRequestCreation(repository,
                "feature", "main", "a title", "", false));

        assertAll("the cut lookup",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(), "a cut lookup fails closed"),
                () -> assertTrue(recorded().stream().noneMatch(request -> "POST".equals(request.getMethod())),
                        "no creation request is sent"));
    }

    @Test
    @DisplayName("pr-create edits a recorded body over PATCH")
    void editPullRequestBody() {
        int index = number();
        String url = "https://codeberg.org/" + owner + "/" + name + "/pulls/" + index;
        enqueue(json(200, "{\"number\":" + index + ",\"html_url\":\"" + url + "\"}"));

        Result<PullRequestCreation.Created> result = provider.editPullRequestBody(
                new PullRequestRef(repository, index), "new body");

        RecordedRequest request = take();
        Map<?, ?> body = (Map<?, ?>) Json.parse(request.getBody().utf8()).orElseThrow();
        assertAll("the body edit",
                () -> assertEquals(url, result.value().url(), "the created URL is returned"),
                () -> assertEquals("PATCH", request.getMethod(), "the body edit is a PATCH"),
                () -> assertEquals(repoPath() + "/pulls/" + index, request.getTarget(), "the pull request is named"),
                () -> assertEquals("new body", body.get("body"), "the new body is sent"));
    }

    private static String pullRow(int index, String state, boolean merged, String headRef, String headRepo) {
        return "{\"number\":" + index + ",\"state\":\"" + state + "\",\"merged\":" + merged
                + ",\"head\":{\"ref\":\"" + headRef + "\",\"repo\":{\"full_name\":\"" + headRepo + "\"}}}";
    }

    @Test
    @DisplayName("pr-find lists the pull requests of the head branch in every state and filters other branches")
    void findPullRequests() {
        int open = number();
        int closed = open + 1;
        int otherBranch = closed + 1;
        int fork = otherBranch + 1;
        String rows = "[" + pullRow(open, "open", false, "feature", owner + "/" + name) + ","
                + pullRow(closed, "closed", true, "feature", owner + "/" + name) + ","
                + pullRow(otherBranch, "open", false, "other", owner + "/" + name) + ","
                + pullRow(fork, "open", false, "feature", "fork/" + name) + "]";
        enqueue(json(200, rows));

        Result<PullRequestLookup> result = provider.findPullRequests(repository, "feature", null);

        assertAll("the pull-request find",
                () -> assertTrue(result.complete(), "the list is complete"),
                () -> assertEquals(2, result.value().pullRequests().size(), "only the head's pull requests list"),
                () -> assertEquals(PullRequest.State.OPEN, result.value().pullRequests().get(0).state(),
                        "the open pull request is listed"),
                () -> assertEquals(PullRequest.State.MERGED, result.value().pullRequests().get(1).state(),
                        "the merged pull request is listed as merged"));
    }

    @Test
    @DisplayName("pr-find reports a list cut at the page cap as incomplete")
    void findPullRequestsCut() {
        String rows = "[" + pullRow(number(), "open", false, "other", owner + "/" + name) + "]";
        enqueueFullPages(rows);

        Result<PullRequestLookup> result = provider.findPullRequests(repository, "feature", null);

        assertAll("the cut list",
                () -> assertFalse(result.complete(), "a cut list is incomplete"),
                () -> assertFalse(result.value().complete(), "the lookup is incomplete"));
    }

    @Test
    @DisplayName("pr-close posts the marked reason comment and closes afterwards")
    void closePullRequest() {
        int index = number();
        String commentId = String.valueOf(number());
        enqueue(json(200, pullBody(index, "open", false)));
        enqueue(json(200, "[]"));
        enqueue(json(201, "{\"id\":" + commentId + "}"));
        enqueue(json(200, "{}"));

        Result<PullRequestClosure> result = provider.closePullRequest(new PullRequestRef(repository, index),
                "closing the plan");

        List<RecordedRequest> requests = recorded();
        RecordedRequest commentRequest = requests.get(2);
        RecordedRequest closeRequest = requests.get(3);
        Map<?, ?> commentBody = (Map<?, ?>) Json.parse(commentRequest.getBody().utf8()).orElseThrow();
        assertAll("the close",
                () -> assertEquals(PullRequestClosure.Outcome.CLOSED, result.value().outcome(),
                        "the pull request is closed"),
                () -> assertEquals(commentId, result.value().commentId(), "the comment id is returned"),
                () -> assertEquals("POST", commentRequest.getMethod(), "the comment is posted first"),
                () -> assertTrue(String.valueOf(commentBody.get("body")).contains("plan-marshall:ci.pr-close"),
                        "the comment carries the marker"),
                () -> assertEquals("PATCH", closeRequest.getMethod(), "the close follows the comment"));
    }

    @Test
    @DisplayName("pr-close reuses the newest matching marker from ascending comments")
    void closeReusesNewestMarker() {
        int index = number();
        String reason = "closing the plan";
        String marked = PullRequestClosure.markedReason(reason).replace("\n", "\\n");
        String olderId = String.valueOf(number());
        String newerId = String.valueOf(number());
        enqueue(json(200, pullBody(index, "open", false)));
        enqueue(json(200, "[{\"id\":\"" + olderId + "\",\"body\":\"" + marked + "\"},"
                + "{\"id\":\"" + newerId + "\",\"body\":\"" + marked + "\"}]"));
        enqueue(json(200, "{}"));

        Result<PullRequestClosure> result = provider.closePullRequest(new PullRequestRef(repository, index), reason);

        assertAll("the newest marker",
                () -> assertEquals(newerId, result.value().commentId(), "the newest matching marker is reused"),
                () -> assertTrue(recorded().stream().noneMatch(request -> "POST".equals(request.getMethod())),
                        "no second comment is posted"));
    }

    @Test
    @DisplayName("repo-file encodes a path space as %20 and not as plus")
    void repoFilePathEncodesSpaceAsPercent20() {
        enqueue(json(200, "{\"type\":\"file\",\"sha\":\"blob\",\"encoding\":\"base64\","
                + "\"content\":\"aGVsbG8=\"}"));

        provider.repoFile(GrantedTarget.repository(repository), "a b.txt", "main");

        RecordedRequest request = take();
        assertTrue(request.getTarget().contains("/contents/a%20b.txt?ref=main"),
                "the path space is percent-encoded");
    }

    @Test
    @DisplayName("a retry after a failed close posts one comment and reuses it")
    void closeRetryPostsOneComment() {
        int index = number();
        String reason = "closing the plan";
        String commentId = String.valueOf(number());
        String marked = PullRequestClosure.markedReason(reason).replace("\n", "\\n");
        enqueue(json(200, pullBody(index, "open", false)));
        enqueue(json(200, "[]"));
        enqueue(json(201, "{\"id\":" + commentId + "}"));
        enqueue(json(500, "{}"));
        enqueue(json(200, pullBody(index, "open", false)));
        enqueue(json(200, "[{\"id\":\"" + commentId + "\",\"body\":\"" + marked + "\"}]"));
        enqueue(json(200, "{}"));

        Result<PullRequestClosure> first = provider.closePullRequest(new PullRequestRef(repository, index), reason);
        Result<PullRequestClosure> retry = provider.closePullRequest(new PullRequestRef(repository, index), reason);
        List<RecordedRequest> requests = recorded();
        long commentsPosted = requests.stream().filter(request -> "POST".equals(request.getMethod())
                && request.getTarget().endsWith("/comments")).count();

        assertAll("the retried close",
                () -> assertEquals(PullRequestClosure.Outcome.COMMENT_POSTED_CLOSE_FAILED, first.value().outcome(),
                        "the first close failed after the comment"),
                () -> assertEquals(PullRequestClosure.Outcome.CLOSED, retry.value().outcome(),
                        "the retry closes the pull request"),
                () -> assertEquals(commentId, retry.value().commentId(), "the retry reuses the comment id"),
                () -> assertEquals(1, commentsPosted, "the retry posts no second comment"));
    }

    private static String pullBody(int index, String state, boolean merged) {
        return "{\"number\":" + index + ",\"title\":\"t\",\"body\":\"\",\"state\":\"" + state
                + "\",\"user\":{\"login\":\"a\"},\"base\":{\"ref\":\"main\",\"sha\":\"" + commit()
                + "\"},\"head\":{\"ref\":\"f\",\"sha\":\"" + commit() + "\"},\"merged\":" + merged + "}";
    }

    private static String pullBodyWithHead(int index, String state, String headSha) {
        return "{\"number\":" + index + ",\"title\":\"t\",\"body\":\"\",\"state\":\"" + state
                + "\",\"user\":{\"login\":\"a\"},\"base\":{\"ref\":\"main\",\"sha\":\"" + commit()
                + "\"},\"head\":{\"ref\":\"f\",\"sha\":\"" + headSha + "\"},\"merged\":false}";
    }

    @Test
    @DisplayName("org-repos reads the organisation repositories and answers 404 as not_visible")
    void orgReposCompleteAndNotVisible() {
        enqueue(json(200, "[{\"full_name\":\"" + owner + "/" + name + "\"}]"));
        enqueue(json(404, "{\"message\":\"Not Found\"}"));

        Result<OrganisationRepositories> complete = provider
                .orgRepos(GrantedTarget.organisation("acme"));
        Result<OrganisationRepositories> invisible = provider
                .orgRepos(GrantedTarget.organisation("hidden"));

        assertAll("the organisation reads",
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, complete.value().completeness(),
                        "the visible list is complete"),
                () -> assertEquals(1, complete.value().repositories().size(), "the repository is read"),
                () -> assertEquals(CheckRuns.Completeness.NOT_VISIBLE, invisible.value().completeness(),
                        "an invisible organisation is not_visible"),
                () -> assertTrue(invisible.value().repositories().isEmpty(), "no repository is claimed"));
    }

    @Test
    @DisplayName("the granted reads and their page caps, rate limit, malformed answers and unsupported search")
    void grantedReads() {
        var entries = new StringBuilder("[");
        for (int i = 0; i < ForgejoClient.LIST_PAGE_SIZE; i++) {
            if (i > 0) {
                entries.append(',');
            }
            entries.append("{\"name\":\"label").append(i).append("\"}");
        }
        entries.append(']');
        enqueueFullPages(entries.toString());
        Result<RepositoryLabels> labels = provider.labels(
                GrantedTarget.repository(repository));

        enqueue(json(200, "{\"type\":\"file\",\"sha\":\"blob\",\"encoding\":\"base64\","
                + "\"content\":\"aGVsbG8=\"}"));
        Result<RepositoryFile> file = provider.repoFile(GrantedTarget.repository(repository), "a.txt", "main");

        enqueue(json(200, "{\"sha\":\"blob\"}"));
        Result<RepositoryFile> malformed = provider.repoFile(GrantedTarget.repository(repository), "a.txt", "main");

        enqueue(json(200, "[]"));
        Result<RepositoryFile> directory = provider.repoFile(GrantedTarget.repository(repository), "dir", "main");

        enqueue(json(429, "{}", Map.of("Retry-After", "60")));
        Result<RepositoryLabels> limited = provider.labels(
                GrantedTarget.repository(repository));

        Result<CodeSearch> search = provider.codeSearch(
                GrantedTarget.organisation("acme"), "needle");

        assertAll("the granted reads",
                () -> assertEquals(CheckRuns.Completeness.PAGE_CAP, labels.value().completeness(),
                        "a label list cut at the page cap is page_cap"),
                () -> assertFalse(labels.complete(), "the cut label result is incomplete"),
                () -> assertEquals("hello", file.value().content(), "the file content is decoded"),
                () -> assertEquals("blob", file.value().objectId(), "the blob identity is returned"),
                () -> assertEquals(Result.Outcome.FAILED, malformed.outcome(),
                        "a response without its type is refused"),
                () -> assertEquals(Result.Outcome.REJECTED, directory.outcome(), "a directory is refused"),
                () -> assertEquals(RepositoryFile.Refusal.DIRECTORY.detail(), directory.detail(),
                        "the directory refusal is closed"),
                () -> assertEquals(Result.Outcome.RATE_LIMITED, limited.outcome(), "a rate limit is reported"),
                () -> assertNotNull(limited.resetAt(), "the reset instant is kept"),
                () -> assertTrue(UnsupportedOperation.isUnsupported(search), "the search is unsupported"));
    }

    @Test
    @DisplayName("the label list is complete and a malformed label is refused")
    void labelsCompleteAndMalformed() {
        enqueue(json(200, "[{\"name\":\"bug\"},{\"name\":\"enhancement\"}]"));
        enqueue(json(200, "[{\"color\":\"fff\"}]"));

        Result<RepositoryLabels> complete = provider.labels(
                GrantedTarget.repository(repository));
        Result<RepositoryLabels> malformed = provider.labels(
                GrantedTarget.repository(repository));

        assertAll("the labels",
                () -> assertEquals(List.of("bug", "enhancement"), complete.value().labels(),
                        "the label names are read"),
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, complete.value().completeness(),
                        "the complete label list is complete"),
                () -> assertEquals(Result.Outcome.FAILED, malformed.outcome(),
                        "a label without its name is refused"));
    }

    static Stream<Arguments> statusRows() {
        return Stream.of(
                Arguments.of("pending", CheckRuns.State.QUEUED, CheckRuns.Conclusion.NONE),
                Arguments.of("running", CheckRuns.State.QUEUED, CheckRuns.Conclusion.NONE),
                Arguments.of("in_progress", CheckRuns.State.QUEUED, CheckRuns.Conclusion.NONE),
                Arguments.of("success", CheckRuns.State.COMPLETED, CheckRuns.Conclusion.SUCCESS),
                Arguments.of("failure", CheckRuns.State.COMPLETED, CheckRuns.Conclusion.FAILURE),
                Arguments.of("error", CheckRuns.State.COMPLETED, CheckRuns.Conclusion.FAILURE),
                Arguments.of("warning", CheckRuns.State.COMPLETED, CheckRuns.Conclusion.NEUTRAL),
                Arguments.of("weird", CheckRuns.State.UNKNOWN, CheckRuns.Conclusion.NONE));
    }

    @ParameterizedTest(name = "{0} -> {1}/{2}")
    @MethodSource("statusRows")
    @DisplayName("checks map every Forgejo status name to its state and conclusion")
    void checksMapStatusRows(String status, CheckRuns.State state, CheckRuns.Conclusion conclusion) {
        enqueue(json(200, "[{\"context\":\"c\",\"status\":\"" + status + "\"}]"));

        Result<CheckRuns> result = provider.checks(repository, commit());

        assertAll("the status mapping",
                () -> assertEquals(state, result.value().checks().getFirst().state(),
                        "the state is mapped from the status name"),
                () -> assertEquals(conclusion, result.value().checks().getFirst().conclusion(),
                        "the conclusion is mapped from the status name"));
    }

    @Test
    @DisplayName("checks refuse a commit status without its context or status")
    void checksRefuseMalformedStatus() {
        enqueue(json(200, "[{\"context\":\"build\"}]"));
        Result<CheckRuns> malformed = provider.checks(repository, commit());
        enqueue(json(500, "{}"));
        Result<CheckRuns> failed = provider.checks(repository, commit());

        assertAll("the malformed status read",
                () -> assertEquals(Result.Outcome.FAILED, malformed.outcome(),
                        "a status without its status member is refused"),
                () -> assertEquals(Result.Outcome.FAILED, failed.outcome(),
                        "a failed status page keeps its outcome"));
    }

    static Stream<Arguments> mergeFailureRows() {
        return Stream.of(
                Arguments.of(401, Result.Outcome.AUTH_FAILED),
                Arguments.of(403, Result.Outcome.PERMISSION_DENIED),
                Arguments.of(404, Result.Outcome.NOT_FOUND),
                Arguments.of(500, Result.Outcome.FAILED));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("mergeFailureRows")
    @DisplayName("merge maps each infrastructure failure to its result outcome")
    void mergeInfrastructureFailures(int status, Result.Outcome outcome) {
        enqueue(json(status, "{}"));

        Result<MergeOutcome> result = provider.merge(new PullRequestRef(repository, number()), commit(),
                MergeMethod.MERGE);

        assertEquals(outcome, result.outcome(), "the infrastructure failure keeps its outcome");
    }

    @Test
    @DisplayName("a moved-head marker text and an ambiguous refusal follow up on the state")
    void ambiguousRefusalFollowsUp() {
        int index = number();
        enqueue(json(405, "{\"message\":\"head branch was modified\"}"));
        enqueue(json(405, "{\"message\":\"something unexpected\"}"));
        enqueue(json(200, pullBody(index, "closed", false)));
        enqueue(json(405, "{\"message\":\"something unexpected\"}"));
        enqueue(json(200, pullBody(index, "closed", true)));
        enqueue(json(405, "{\"message\":\"something unexpected\"}"));
        enqueue(json(200, pullBody(index, "open", false)));
        enqueue(json(405, "{\"message\":\"something unexpected\"}"));
        enqueue(json(405, "{}"));

        Result<MergeOutcome> moved = provider.merge(new PullRequestRef(repository, index), commit(),
                MergeMethod.MERGE);
        Result<MergeOutcome> closed = provider.merge(new PullRequestRef(repository, index), commit(),
                MergeMethod.MERGE);
        Result<MergeOutcome> merged = provider.merge(new PullRequestRef(repository, index), commit(),
                MergeMethod.MERGE);
        Result<MergeOutcome> open = provider.merge(new PullRequestRef(repository, index), commit(),
                MergeMethod.MERGE);
        Result<MergeOutcome> unreadable = provider.merge(new PullRequestRef(repository, index), commit(),
                MergeMethod.MERGE);

        assertAll("the ambiguous refusal follow-up",
                () -> assertEquals(MergeOutcome.Kind.HEAD_MOVED, moved.value().kind(),
                        "a moved-head marker text is head moved"),
                () -> assertEquals(MergeRefusal.CLOSED, closed.value().refusal(),
                        "a closed pull request maps to closed"),
                () -> assertEquals(MergeRefusal.MERGED, merged.value().refusal(),
                        "a merged pull request maps to merged"),
                () -> assertEquals(MergeRefusal.UNKNOWN, open.value().refusal(),
                        "an open pull request falls to unknown"),
                () -> assertEquals(MergeRefusal.UNKNOWN, unreadable.value().refusal(),
                        "an unreadable follow-up falls to unknown"));
    }

    @Test
    @DisplayName("finalize operations refuse another origin and blank values before sending")
    void finalizeInputRefusals() {
        var other = new RepositoryRef(FORGE, "https://forgejo.example", owner, name);
        var pull = new PullRequestRef(repository, number());
        var otherPull = new PullRequestRef(other, number());

        assertAll("the finalize refusals",
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.enqueue(otherPull, commit()).outcome(), "enqueue refuses another origin"),
                () -> assertEquals(Result.Outcome.REJECTED, provider.enqueue(pull, " ").outcome(),
                        "enqueue refuses a blank head"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.queueMembership(otherPull).outcome(),
                        "queue membership refuses another origin"),
                () -> assertEquals(Result.Outcome.REJECTED, provider.checks(other, commit()).outcome(),
                        "checks refuse another origin"),
                () -> assertEquals(Result.Outcome.REJECTED, provider.checks(repository, " ").outcome(),
                        "checks refuse a blank commit"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.cancelRun(other, commit()).outcome(), "cancel refuses another origin"),
                () -> assertEquals(Result.Outcome.REJECTED, provider.cancelRun(repository, " ").outcome(),
                        "cancel refuses a blank commit"),
                () -> assertEquals(0, received(), "the refusals send no request"));
    }

    @Test
    @DisplayName("the read operations refuse another origin, blank input or wrong target")
    void readInputRefusals() {
        var other = new RepositoryRef(FORGE, "https://forgejo.example", owner, name);
        var org = GrantedTarget.organisation("acme");

        assertAll("the read refusals",
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.editPullRequestBody(new PullRequestRef(other, number()), "b").outcome(),
                        "the body edit refuses another origin"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.findPullRequests(other, "feature", null).outcome(),
                        "pr-find refuses another origin"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.findPullRequests(repository, " ", null).outcome(),
                        "pr-find refuses a blank head branch"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.closePullRequest(new PullRequestRef(other, number()), "r").outcome(),
                        "pr-close refuses another origin"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.closePullRequest(new PullRequestRef(repository, number()), " ").outcome(),
                        "pr-close refuses a blank reason"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.orgRepos(GrantedTarget.repository(repository)).outcome(),
                        "org-repos refuses a repository target"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.orgRepos(GrantedTarget.organisation("a/b")).outcome(),
                        "org-repos refuses a slash in the organisation"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.codeSearch(GrantedTarget.repository(repository), "q").outcome(),
                        "code-search refuses a repository target"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.codeSearch(GrantedTarget.organisation("a/b"), "q").outcome(),
                        "code-search refuses a slash in the organisation"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.codeSearch(org, " ").outcome(), "code-search refuses a blank query"),
                () -> assertEquals(Result.Outcome.REJECTED,
                        provider.repoFile(org, "a", "main").outcome(),
                        "repo-file refuses an organisation target"),
                () -> assertEquals(Result.Outcome.REJECTED, provider.labels(org).outcome(),
                        "labels refuse an organisation target"),
                () -> assertEquals(0, received(), "the read refusals send no request"));
    }

    @Test
    @DisplayName("repo-file refuses a file without content, a symlink, a submodule and an unknown type")
    void repoFileVariants() {
        GrantedTarget target = GrantedTarget.repository(repository);
        enqueue(json(200, "{\"type\":\"file\",\"sha\":\"blob\"}"));
        Result<RepositoryFile> cap = provider.repoFile(target, "a.txt", "main");
        enqueue(json(200, "{\"type\":\"file\",\"sha\":\"\"}"));
        Result<RepositoryFile> noIdentity = provider.repoFile(target, "a.txt", "main");
        enqueue(json(200, "{\"type\":\"symlink\",\"sha\":\"blob\"}"));
        Result<RepositoryFile> symlink = provider.repoFile(target, "link", "main");
        enqueue(json(200, "{\"type\":\"submodule\",\"sha\":\"blob\"}"));
        Result<RepositoryFile> submodule = provider.repoFile(target, "sub", "main");
        enqueue(json(200, "{\"type\":\"weird\",\"sha\":\"blob\"}"));
        Result<RepositoryFile> unknown = provider.repoFile(target, "x", "main");
        enqueue(json(500, "{}"));
        Result<RepositoryFile> failed = provider.repoFile(target, "a.txt", "main");
        enqueue(json(200, "{\"type\":\"file\",\"sha\":\"blob\",\"encoding\":\"base64\",\"content\":\"YQ==\"}"));
        Result<RepositoryFile> rejectedPath = provider.repoFile(target, "../a", "main");

        assertAll("the file variants",
                () -> assertEquals(CheckRuns.Completeness.PROVIDER_RESULT_CAP,
                        cap.value().completeness(), "a file without content is provider result cap"),
                () -> assertEquals(Result.Outcome.FAILED, noIdentity.outcome(),
                        "a file without its identity is refused"),
                () -> assertEquals(Result.Outcome.REJECTED, symlink.outcome(),
                        "a symbolic link is refused"),
                () -> assertEquals(RepositoryFile.Refusal.SYMBOLIC_LINK.detail(), symlink.detail(),
                        "the symbolic link refusal is closed"),
                () -> assertEquals(Result.Outcome.REJECTED, submodule.outcome(),
                        "a submodule is refused"),
                () -> assertEquals(Result.Outcome.FAILED, unknown.outcome(),
                        "an unknown content type is refused"),
                () -> assertEquals(Result.Outcome.FAILED, failed.outcome(),
                        "a failed contents page keeps its outcome"),
                () -> assertEquals(Result.Outcome.REJECTED, rejectedPath.outcome(),
                        "a path escaping the repository is refused"));
    }

    @Test
    @DisplayName("org-repos reports 403 invisible, refuses a malformed row and reports a cut list")
    void orgReposErrorAndCut() {
        var entries = new StringBuilder("[");
        for (int i = 0; i < ForgejoClient.LIST_PAGE_SIZE; i++) {
            if (i > 0) {
                entries.append(',');
            }
            entries.append("{\"full_name\":\"").append(owner).append("/r").append(i).append("\"}");
        }
        entries.append(']');
        enqueue(json(403, "{}"));
        Result<OrganisationRepositories> invisible = provider.orgRepos(GrantedTarget.organisation("acme"));
        enqueue(json(200, "[{\"full_name\":\"noslash\"}]"));
        Result<OrganisationRepositories> malformed = provider.orgRepos(GrantedTarget.organisation("acme"));
        enqueue(json(200, "[{\"name\":\"x\"}]"));
        Result<OrganisationRepositories> nameless = provider.orgRepos(GrantedTarget.organisation("acme"));
        enqueueFullPages(entries.toString());
        Result<OrganisationRepositories> cut = provider.orgRepos(GrantedTarget.organisation("acme"));

        assertAll("the organisation error reads",
                () -> assertEquals(CheckRuns.Completeness.NOT_VISIBLE, invisible.value().completeness(),
                        "a forbidden organisation is not visible"),
                () -> assertEquals(Result.Outcome.FAILED, malformed.outcome(),
                        "a repository without a slash is refused"),
                () -> assertEquals(Result.Outcome.FAILED, nameless.outcome(),
                        "a repository without a full name is refused"),
                () -> assertEquals(CheckRuns.Completeness.PAGE_CAP, cut.value().completeness(),
                        "a cut repository list is page cap"),
                () -> assertFalse(cut.complete(), "the cut repository result is incomplete"));
    }

    @Test
    @DisplayName("pr-find refuses malformed rows and applies a supplied head owner")
    void findRefusesMalformedRowsAndFiltersOwner() {
        String fork = "fork-" + owner;
        String rows = "[" + pullRow(number(), "open", false, "feature", fork + "/" + name) + ","
                + pullRow(number(), "open", false, "feature", owner + "/" + name) + "]";
        enqueue(json(200, rows));
        Result<PullRequestLookup> forkRead = provider.findPullRequests(repository, "feature", fork);
        enqueue(json(200, rows));
        Result<PullRequestLookup> blankOwner = provider.findPullRequests(repository, "feature", " ");
        enqueue(json(200, "[1]"));
        Result<PullRequestLookup> notObject = provider.findPullRequests(repository, "feature", null);
        enqueue(json(200, "[{\"number\":1,\"state\":\"open\"}]"));
        Result<PullRequestLookup> missingHead = provider.findPullRequests(repository, "feature", null);
        enqueue(json(200, "[{\"number\":1,\"state\":\"weird\",\"head\":{\"ref\":\"feature\"}}]"));
        Result<PullRequestLookup> unknownState = provider.findPullRequests(repository, "feature", null);
        enqueue(json(500, "{}"));
        Result<PullRequestLookup> failed = provider.findPullRequests(repository, "feature", null);

        assertAll("the pull-request find errors",
                () -> assertEquals(1, forkRead.value().pullRequests().size(),
                        "a supplied fork owner filters to the fork"),
                () -> assertEquals(1, blankOwner.value().pullRequests().size(),
                        "a blank owner falls back to the repository owner"),
                () -> assertEquals(Result.Outcome.FAILED, notObject.outcome(),
                        "a non-object entry is refused"),
                () -> assertEquals(Result.Outcome.FAILED, missingHead.outcome(),
                        "an entry without its head is refused"),
                () -> assertEquals(Result.Outcome.FAILED, unknownState.outcome(),
                        "an unknown pull-request state is refused"),
                () -> assertEquals(Result.Outcome.FAILED, failed.outcome(),
                        "a failed pull list keeps its outcome"));
    }

    @Test
    @DisplayName("pr-create and the body edit propagate failed and malformed answers")
    void createAndEditFailures() {
        int index = number();
        var creation = new PullRequestCreation(repository, "feature", "main", "a title", "", false);
        enqueue(json(500, "{}"));
        Result<PullRequestCreation.Created> lookupFailed = provider.createPullRequest(creation);
        enqueue(json(200, "[]"));
        enqueue(json(422, "{\"message\":\"exists\"}"));
        Result<PullRequestCreation.Created> createRefused = provider.createPullRequest(creation);
        enqueue(json(200, "[]"));
        enqueue(json(201, "{\"number\":1}"));
        Result<PullRequestCreation.Created> createMalformed = provider.createPullRequest(creation);
        enqueue(json(500, "{}"));
        Result<PullRequestCreation.Created> editFailed = provider.editPullRequestBody(
                new PullRequestRef(repository, index), "body");
        enqueue(json(200, "{\"html_url\":\"https://example.invalid/x\"}"));
        Result<PullRequestCreation.Created> editMalformed = provider.editPullRequestBody(
                new PullRequestRef(repository, index), "body");

        assertAll("the creation and edit errors",
                () -> assertFalse(lookupFailed.isOk(), "a failed duplicate lookup stays failed"),
                () -> assertFalse(createRefused.isOk(), "a refused creation is not ok"),
                () -> assertFalse(createMalformed.isOk(), "a malformed creation answer is not ok"),
                () -> assertFalse(editFailed.isOk(), "a failed body edit is not ok"),
                () -> assertFalse(editMalformed.isOk(), "a malformed edit answer is not ok"));
    }

    @Test
    @DisplayName("pr-close rejects a merged pull request, returns closed and propagates failures")
    void closePullRequestStates() {
        int index = number();
        var pull = new PullRequestRef(repository, index);
        enqueue(json(200, pullBody(index, "closed", true)));
        Result<PullRequestClosure> merged = provider.closePullRequest(pull, "reason");
        enqueue(json(200, pullBody(index, "closed", false)));
        Result<PullRequestClosure> closed = provider.closePullRequest(pull, "reason");
        enqueue(json(500, "{}"));
        Result<PullRequestClosure> failedRead = provider.closePullRequest(pull, "reason");
        enqueue(json(200, pullBody(index, "open", false)));
        enqueue(json(200, "{}"));
        Result<PullRequestClosure> notArray = provider.closePullRequest(pull, "reason");
        enqueue(json(200, pullBody(index, "open", false)));
        enqueue(json(200, "[null]"));
        Result<PullRequestClosure> nullEntry = provider.closePullRequest(pull, "reason");
        enqueue(json(200, pullBody(index, "open", false)));
        enqueue(json(200, "[{\"body\":\"x\"}]"));
        Result<PullRequestClosure> noId = provider.closePullRequest(pull, "reason");
        enqueue(json(200, pullBody(index, "open", false)));
        enqueue(json(500, "{}"));
        Result<PullRequestClosure> failedComments = provider.closePullRequest(pull, "reason");
        enqueue(json(200, pullBody(index, "open", false)));
        enqueue(json(200, "[]"));
        enqueue(json(500, "{}"));
        Result<PullRequestClosure> failedPost = provider.closePullRequest(pull, "reason");

        assertAll("the close states",
                () -> assertEquals(Result.Outcome.REJECTED, merged.outcome(),
                        "a merged pull request is rejected"),
                () -> assertEquals(PullRequestClosure.Outcome.ALREADY_CLOSED, closed.value().outcome(),
                        "a closed pull request is already closed"),
                () -> assertFalse(failedRead.isOk(), "a failed pull-request read is not ok"),
                () -> assertFalse(notArray.isOk(), "a non-array comment answer is not ok"),
                () -> assertFalse(nullEntry.isOk(), "a null comment entry is not ok"),
                () -> assertFalse(noId.isOk(), "a comment without id is not ok"),
                () -> assertFalse(failedComments.isOk(), "a failed comment read is not ok"),
                () -> assertFalse(failedPost.isOk(), "a failed comment post is not ok"));
    }
}
