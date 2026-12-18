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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.Builder;
import mockwebserver3.MockResponse;
import mockwebserver3.RecordedRequest;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import de.cuioss.test.mockwebserver.mockresponse.MockResponseConfig;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.routing.Routing;
import de.planmarshall.provider.ci.MergeMethod;
import de.planmarshall.provider.ci.PullRequest;
import de.planmarshall.provider.ci.QueueMembership;
import de.planmarshall.provider.github.GitHubClient.ReviewThread;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Json;
import de.planmarshall.provider.http.Result;
import de.planmarshall.provider.http.testing.generators.HttpGenerators;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/**
 * The GitHub REST and GraphQL client against a mock GitHub API.
 * <p>
 * Every request is answered by one canned response. The static ones are {@code @MockResponseConfig} on the test;
 * the ones that carry generated data are primed per test into the {@link ModuleDispatcherElement} of
 * {@link #dispatcher()}, keyed by method and request target, so a request with a wrong method, path or query gets no
 * answer. Each nested group returns that one element from its own {@code getModuleDispatcher()}.
 * <p>
 * Contract literals, kept by design: GitHub's URL grammar ({@code /graphql}, {@code /app},
 * {@code /repos/{owner}/{repo}/issues/{n}} and its {@code /comments}); the GraphQL and REST field names; the
 * GraphQL error types {@code NOT_FOUND} and {@code UNPROCESSABLE}; the merge-queue state {@code QUEUED}; the
 * {@code ghs_} prefix of an installation token; the {@code Bearer} scheme; the rate-limit header names; the status
 * codes; the bodies of the static configurations. Owners, repositories, numbers, node ids, cursors, logins, titles,
 * bodies, labels, comment texts, tokens and reset instants are generated.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("GitHubClient")
class GitHubClientTest {

    /** The authorization scheme of a token (contract: RFC 6750). */
    private static final String BEARER = "Bearer ";

    /** The answers that carry generated data, keyed by method and target, and the requests seen. */
    private final Routing routing = new Routing();
    private String token;
    private String owner;
    private String repository;
    private String baseUrl;
    private HttpClient http;
    private GitHubClient client;

    /** Records every GET, POST and PUT and answers it with the next response primed for its method and target. */
    ModuleDispatcherElement dispatcher() {
        return routing.dispatcher("/", HttpMethodMapper.GET, HttpMethodMapper.POST, HttpMethodMapper.PUT);
    }

    /** @return the requests the routing saw, in arrival order */
    private List<RecordedRequest> requests() {
        return routing.requests();
    }

    @BeforeEach
    void start(URIBuilder uriBuilder) {
        URI root = uriBuilder.build();
        var base = URI.create(root.getScheme() + "://" + root.getHost() + ":" + root.getPort() + "/");
        baseUrl = base.toString();
        token = "ghs_" + word();
        owner = word();
        repository = word();
        http = new HttpClient(HttpGenerators.endpointAt(base).next(), () -> Optional.of(token),
                InstallationTokens.HEADERS);
        client = new GitHubClient(http, GitHubClient.GRAPHQL_PATH);
    }

    @AfterEach
    void stop() {
        http.close();
    }

    private void on(String method, String target, MockResponse response) {
        routing.on(method, target, response);
    }

    private void graphql(MockResponse response) {
        routing.on("POST", "/graphql", response);
    }

    private static MockResponse response(int status, String body, Map<String, String> headers) {
        return Routing.response(status, body, headers);
    }

    private static MockResponse json(int status, String body) {
        return Routing.json(status, body);
    }

    /** @return a generated word, safe in a path, a JSON string and a header */
    private static String word() {
        return CoreGenerators.lowerCaseWords(4, 16).next();
    }

    /** @return a generated issue or pull-request number */
    private static int number() {
        return Generators.integers(1, 100_000).next();
    }

    private String issuePath(int number) {
        return "/repos/" + owner + "/" + repository + "/issues/" + number;
    }

    private String pullPath(int number) {
        return "/repos/" + owner + "/" + repository + "/pulls/" + number;
    }

    /** @return the body of {@code GET repos/{owner}/{repo}/pulls/{n}}; the member names are GitHub's wire format */
    private String pullBody(String nodeId) {
        return "{\"state\":\"open\",\"merged\":false,\"title\":\"" + word() + "\",\"body\":\"\",\"user\":{\"login\":\""
                + word() + "\"},\"base\":{\"ref\":\"" + word() + "\"},\"head\":{\"ref\":\"" + word()
                + "\",\"sha\":\"" + word() + "\",\"repo\":null},\"maintainer_can_modify\":false,"
                + "\"changed_files\":0,\"node_id\":\"" + nodeId + "\"}";
    }

    /** @return one page of the merge-queue entries; the member names are GitHub's GraphQL wire format */
    private static String entriesPage(List<Integer> numbers, boolean hasNext, String cursor) {
        String nodes = numbers.stream().map(number -> "{\"pullRequest\":{\"number\":" + number + "}}")
                .collect(Collectors.joining(","));
        return "{\"data\":{\"repository\":{\"mergeQueue\":{\"entries\":{\"pageInfo\":{\"hasNextPage\":" + hasNext
                + ",\"endCursor\":" + (cursor == null ? "null" : "\"" + cursor + "\"") + "},\"nodes\":[" + nodes
                + "]}}}}}";
    }

    private static String page(String threads, boolean hasNext, String cursor) {
        return "{\"data\":{\"repository\":{\"pullRequest\":{\"reviewThreads\":{\"pageInfo\":{\"hasNextPage\":" + hasNext
                + ",\"endCursor\":" + (cursor == null ? "null" : "\"" + cursor + "\"") + "},\"nodes\":[" + threads
                + "]}}}}}";
    }

    private static String thread(ThreadData data) {
        return "{\"id\":\"" + data.id + "\",\"isResolved\":" + data.resolved + ",\"isOutdated\":false,"
                + "\"path\":\"" + data.path + "\",\"line\":" + data.line + ",\"comments\":{\"pageInfo\":"
                + "{\"hasNextPage\":false},\"nodes\":[{\"id\":\"" + word() + "\",\"databaseId\":" + number() + ","
                + "\"author\":{\"login\":\"" + data.author + "\"},\"body\":\"" + data.firstLine + "\\n"
                + data.secondLine + "\",\"createdAt\":\"2026-10-05T10:00:00Z\"}]}}";
    }

    /** The generated values of one review thread. */
    @Builder
    private record ThreadData(String id, boolean resolved, String path, int line, String author, String firstLine,
    String secondLine) {

        static ThreadData generated(boolean resolved) {
            return new ThreadData(word(), resolved, word() + "/" + word() + ".java", number(), word() + "[bot]",
                    word(), word());
        }
    }

    private Object requestJson(int index) {
        var body = requests().get(index).getBody();
        assertNotNull(body, "the request carries a body");
        return Json.parse(body.utf8()).orElseThrow();
    }

    @Nested
    @DisplayName("review threads")
    class ReviewThreads {

        ModuleDispatcherElement getModuleDispatcher() {
            return dispatcher();
        }

        @Test
        @DisplayName("lists every page with the fixed document and the cursor")
        void listsPages() {
            var first = ThreadData.generated(false);
            var second = ThreadData.generated(true);
            String cursor = word();
            int pullRequest = number();
            graphql(json(200, page(thread(first), true, cursor)));
            graphql(json(200, page(thread(second), false, null)));

            Result<List<ReviewThread>> result = client.reviewThreads(owner, repository, pullRequest);

            assertTrue(result.isOk(), "the thread read succeeds");
            List<ReviewThread> threads = result.value();
            ReviewThread read = threads.getFirst();
            assertAll("the threads and the requests",
                    () -> assertTrue(result.complete(), "every page is read completely"),
                    () -> assertEquals(List.of(first.id(), second.id()),
                            threads.stream().map(ReviewThread::id).toList(), "both pages' threads are read"),
                    () -> assertFalse(read.resolved(), "the resolved flag is read"),
                    () -> assertEquals(String.valueOf(first.line()), read.line(), "the thread line is read back"),
                    () -> assertEquals(first.firstLine() + "\n" + first.secondLine(),
                            read.comments().getFirst().body(), "the multi-line comment is read"),
                    () -> assertEquals(first.author(), read.comments().getFirst().author(),
                            "the comment author is read"),
                    () -> assertTrue(read.complete(), "the thread's comments are complete"),
                    () -> assertEquals(Optional.of(GitHubClient.REVIEW_THREADS), Json.string(requestJson(0), "query"),
                            "the fixed document is sent"),
                    () -> assertTrue(Json.at(requestJson(0), "variables", "cursor").isEmpty(),
                            "the first page has no cursor"),
                    () -> assertEquals(Optional.of(cursor), Json.string(requestJson(1), "variables", "cursor"),
                            "the second page sends the cursor"),
                    () -> assertEquals(Optional.of(String.valueOf(pullRequest)),
                            Json.string(requestJson(1), "variables", "number"), "the pull request number is sent"),
                    () -> assertEquals(BEARER + token, requests().getFirst().getHeaders().get("Authorization"),
                            "the installation token is sent"));
        }

        @Test
        @DisplayName("reports a missing pull request and GraphQL errors")
        void missing() {
            String message = word();
            graphql(json(200, "{\"data\":{\"repository\":{\"pullRequest\":null}}}"));
            graphql(json(200, "{\"data\":null,\"errors\":[{\"type\":\"NOT_FOUND\",\"message\":\"" + message
                    + "\"}]}"));

            var missingPullRequest = client.reviewThreads(owner, repository, number());
            var error = client.reviewThreads(owner, word(), number());

            assertAll("the missing reads",
                    () -> assertEquals(Result.Outcome.NOT_FOUND, missingPullRequest.outcome(),
                            "a null pull request is not found"),
                    () -> assertEquals(Result.Outcome.NOT_FOUND, error.outcome(), "a NOT_FOUND error is not found"),
                    () -> assertEquals(message, error.detail(), "the GraphQL message is the detail"));
        }

        @Test
        @DisplayName("resolves a thread")
        void resolves() {
            String threadId = word();
            graphql(json(200, "{\"data\":{\"resolveReviewThread\":{\"thread\":{\"id\":\"" + threadId
                    + "\",\"isResolved\":true}}}}"));

            Result<Boolean> result = client.resolveReviewThread(threadId);

            assertAll("the resolved thread",
                    () -> assertEquals(true, result.value(), "the thread is resolved"),
                    () -> assertEquals(Optional.of(GitHubClient.RESOLVE_REVIEW_THREAD),
                            Json.string(requestJson(0), "query"), "the resolve document is sent"),
                    () -> assertEquals(Optional.of(threadId), Json.string(requestJson(0), "variables", "threadId"),
                            "the thread id is sent"));
        }

        @Test
        @DisplayName("passes a rate limit through with its reset instant")
        void rateLimited() {
            long reset = Generators.longs(1_700_000_000L, 1_900_000_000L).next();
            graphql(response(403, "{\"message\":\"API rate limit exceeded\"}",
                    Map.of("x-ratelimit-remaining", "0", "x-ratelimit-reset", String.valueOf(reset))));

            var result = client.resolveReviewThread(word());

            assertAll("the rate limit",
                    () -> assertEquals(Result.Outcome.RATE_LIMITED, result.outcome(), "the limit is passed through"),
                    () -> assertEquals(reset, result.resetAt().getEpochSecond(),
                            "the reset instant is passed through"));
        }
    }

    @Nested
    @DisplayName("CI reads")
    class CiReads {

        ModuleDispatcherElement getModuleDispatcher() {
            return dispatcher();
        }

        @Test
        @DisplayName("reads the App's own identity")
        void readsApp() {
            String slug = word();
            int appId = number();
            String jwt = word();
            on("GET", "/app", json(200, "{\"slug\":\"" + slug + "\",\"id\":" + appId + "}"));

            try (var jwtHttp = new HttpClient(http.endpoint(), () -> Optional.of(jwt), InstallationTokens.HEADERS)) {
                var appClient = new GitHubClient(jwtHttp, GitHubClient.GRAPHQL_PATH);
                var result = appClient.app();

                assertEquals(new GitHubClient.AppIdentity(slug, String.valueOf(appId)), result.value(),
                        "the App slug and id are read");
            }
            assertEquals(BEARER + jwt, requests().getFirst().getHeaders().get("Authorization"),
                    "the App JWT is the bearer token");
        }

        @Test
        @DisplayName("reads one issue and flags a pull request")
        void readsIssue() {
            int issue = number();
            int pullRequest = issue + 1;
            String title = word();
            String label = word();
            String milestone = word();
            String assignee = word();
            on("GET", issuePath(issue), json(200, "{\"title\":\"" + title + "\",\"body\":\"" + word() + "\","
                    + "\"state\":\"open\",\"html_url\":\"https://github.com/" + owner + "/" + repository + "/issues/"
                    + issue + "\",\"labels\":[{\"name\":\"" + label + "\"}],\"milestone\":{\"title\":\"" + milestone
                    + "\"},\"assignees\":[{\"login\":\"" + assignee + "\"}]}"));
            on("GET", issuePath(pullRequest), json(200, "{\"title\":\"" + word() + "\",\"state\":\"open\","
                    + "\"html_url\":\"https://github.com/" + owner + "/" + repository + "/pull/" + pullRequest
                    + "\",\"pull_request\":{}}"));

            var payload = client.issue(owner, repository, issue).value();
            var pullPayload = client.issue(owner, repository, pullRequest).value();

            assertAll("the issue and the pull request",
                    () -> assertEquals(title, payload.issue().title(), "the issue title is mapped"),
                    () -> assertEquals(List.of(label), payload.issue().labels(), "the labels are mapped"),
                    () -> assertEquals(milestone, payload.issue().milestone(), "the milestone is mapped"),
                    () -> assertEquals(List.of(assignee), payload.issue().assignees(), "the assignees are mapped"),
                    () -> assertFalse(payload.pullRequest(), "an issue is no pull request"),
                    () -> assertTrue(pullPayload.pullRequest(), "a pull request is flagged"));
        }

        @Test
        @DisplayName("maps a missing body as empty")
        void missingBody() {
            int issue = number();
            on("GET", issuePath(issue), json(200, "{\"title\":\"" + word() + "\",\"state\":\"open\","
                    + "\"html_url\":\"https://github.com/" + owner + "/" + repository + "/issues/" + issue + "\"}"));

            var payload = client.issue(owner, repository, issue).value();

            assertEquals("", payload.issue().body(), "a missing body is mapped as empty");
        }

        @Test
        @DisplayName("maps a blank milestone title as absent")
        void blankMilestone() {
            int issue = number();
            on("GET", issuePath(issue), json(200, "{\"title\":\"" + word() + "\",\"state\":\"open\","
                    + "\"html_url\":\"https://github.com/" + owner + "/" + repository + "/issues/" + issue + "\","
                    + "\"milestone\":{\"title\":\" \"}}"));

            var payload = client.issue(owner, repository, issue).value();

            assertNull(payload.issue().milestone(), "a blank milestone title is no milestone");
        }

        @Test
        @DisplayName("maps a malformed issue body and a refused app read")
        // the refused App read is a static wire shape: GitHub's answer to a bad JWT
        @MockResponseConfig(path = "/app", method = HttpMethodMapper.GET, status = 401,
                stringContent = "{\"message\":\"Bad credentials\"}")
        void mapsRefusals() {
            int malformed = number();
            int incomplete = malformed + 1;
            on("GET", issuePath(malformed), json(200, "not json"));
            on("GET", issuePath(incomplete), json(200, "{\"title\":\"" + word() + "\"}"));

            assertAll("the refusals",
                    () -> assertEquals(Result.Outcome.FAILED, client.issue(owner, repository, malformed).outcome(),
                            "a malformed body is a failure"),
                    () -> assertEquals(Result.Outcome.FAILED, client.issue(owner, repository, incomplete).outcome(),
                            "an incomplete body is a failure"),
                    () -> assertEquals(Result.Outcome.AUTH_FAILED, client.app().outcome(),
                            "a refused JWT is an auth failure"));
        }
    }

    @Nested
    @DisplayName("merge queue and comments")
    class MergeQueueAndComments {

        ModuleDispatcherElement getModuleDispatcher() {
            return dispatcher();
        }

        @Test
        @DisplayName("enqueues bound to the expected head")
        void enqueues() {
            String node = word();
            String head = word();
            graphql(json(200, "{\"data\":{\"enqueuePullRequest\":{\"mergeQueueEntry\":{\"id\":\"" + word()
                    + "\",\"position\":" + number() + ",\"state\":\"QUEUED\"}}}}"));

            var answer = client.enqueue(node, head).value();

            assertAll("the enqueue answer and the request",
                    () -> assertEquals(new GitHubClient.WriteAnswer.Accepted(null), answer,
                            "an accepted call answers the accepted member"),
                    () -> assertEquals(Optional.of(GitHubClient.ENQUEUE_PULL_REQUEST),
                            Json.string(requestJson(0), "query"), "the enqueue document is sent"),
                    () -> assertEquals(Optional.of(head), Json.string(requestJson(0), "variables", "expectedHeadOid"),
                            "the expected head is sent"),
                    () -> assertEquals(Optional.of(node), Json.string(requestJson(0), "variables", "pullRequestId"),
                            "the pull request node is sent"));
        }

        @Test
        @DisplayName("reports a refused enqueue, a permission failure and an empty answer")
        void refusedEnqueue() {
            String message = word();
            String node = word();
            graphql(json(200, "{\"errors\":[{\"type\":\"UNPROCESSABLE\",\"message\":\"" + message + "\"}]}"));
            graphql(json(200, "{\"data\":{\"enqueuePullRequest\":null}}"));
            graphql(json(200, "{\"errors\":[{\"type\":\"FORBIDDEN\",\"message\":\"" + message + "\"}]}"));
            graphql(json(200, "{}"));

            var refused = client.enqueue(node, word());
            var nullEntry = client.enqueue(node, word());
            var forbidden = client.enqueue(node, word());
            var empty = client.enqueue(node, word());

            assertAll("the refused enqueues",
                    () -> assertEquals(new GitHubClient.WriteAnswer.Refused(0, message), refused.value(),
                            "a GraphQL refusal is a value carrying its text"),
                    () -> assertEquals(new GitHubClient.WriteAnswer.Refused(0, "enqueue returned no merge queue entry"),
                            nullEntry.value(), "a null entry is a refusal with no status"),
                    () -> assertEquals(Result.Outcome.PERMISSION_DENIED, forbidden.outcome(),
                            "a permission failure stays a failed result"),
                    () -> assertEquals(Result.Outcome.FAILED, empty.outcome(), "an empty answer is a failure"));
        }

        @Test
        @DisplayName("merges bound to the expected head and the requested method")
        void merges() {
            int pullRequest = number();
            String head = word();
            String commit = word();
            on("PUT", pullPath(pullRequest) + "/merge", json(200, "{\"sha\":\"" + commit + "\",\"merged\":true}"));

            var answer = client.merge(owner, repository, pullRequest, head, MergeMethod.SQUASH).value();
            var request = requests().getFirst();

            assertAll("the merge answer and the request",
                    () -> assertEquals(new GitHubClient.WriteAnswer.Accepted(commit), answer,
                            "the merge commit is returned"),
                    () -> assertEquals("PUT", request.getMethod(), "the merge call is sent as a PUT"),
                    () -> assertEquals(Optional.of(head), Json.string(requestJson(0), "sha"),
                            "the expected head is sent"),
                    () -> assertEquals(Optional.of("squash"), Json.string(requestJson(0), "merge_method"),
                            "the merge method is sent"),
                    () -> assertEquals(BEARER + token, request.getHeaders().get("Authorization"),
                            "the write token is sent"));
        }

        @Test
        @DisplayName("reports a merge refusal as a value, a credential refusal and an anomaly as outcomes")
        void mergeRefusals() {
            int moved = number();
            int denied = moved + 1;
            int anomalous = moved + 2;
            String message = word();
            on("PUT", pullPath(moved) + "/merge", json(409, "{\"message\":\"" + message + "\"}"));
            on("PUT", pullPath(denied) + "/merge", json(403, "{\"message\":\"Resource not accessible\"}"));
            on("PUT", pullPath(anomalous) + "/merge", json(200, "{}"));

            var refused = client.merge(owner, repository, moved, word(), MergeMethod.MERGE);
            var deniedResult = client.merge(owner, repository, denied, word(), MergeMethod.REBASE);
            var anomaly = client.merge(owner, repository, anomalous, word(), MergeMethod.MERGE);

            assertAll("the refused merges",
                    () -> assertEquals(new GitHubClient.WriteAnswer.Refused(409, message), refused.value(),
                            "a moved head is a refusal carrying its text"),
                    () -> assertEquals(Result.Outcome.PERMISSION_DENIED, deniedResult.outcome(),
                            "a credential refusal stays a failed result"),
                    () -> assertEquals(Result.Outcome.FAILED, anomaly.outcome(),
                            "an answer naming no merge is a failure"));
        }

        @Test
        @DisplayName("reads the pull request's GraphQL node id for an enqueue")
        void readsNodeId() {
            int pullRequest = number();
            String node = word();
            on("GET", pullPath(pullRequest), json(200, pullBody(node)));

            var payload = client.pullRequest(owner, repository, pullRequest).value();

            assertEquals(node, payload.nodeId(), "the node id of the pull request is read");
        }

        @Test
        @DisplayName("reads the merge-queue entries across pages, and the absent queue as empty")
        void readsMergeQueue() {
            int pullRequest = number();
            String firstCursor = word();
            String branch = word();
            graphql(json(200, entriesPage(List.of(), true, firstCursor)));
            graphql(json(200, entriesPage(List.of(pullRequest), false, null)));
            graphql(json(200, "{\"data\":{\"repository\":{\"mergeQueue\":null}}}"));

            var queued = client.mergeQueueEntries(owner, repository, branch, pullRequest);
            var absent = client.mergeQueueEntries(owner, repository, branch, pullRequest);

            assertAll("the merge-queue read",
                    () -> assertEquals(new QueueMembership(true, true), queued.value(),
                            "the second page's entry is found"),
                    () -> assertEquals(Optional.of(GitHubClient.MERGE_QUEUE_ENTRIES),
                            Json.string(requestJson(0), "query"), "the fixed document is sent"),
                    () -> assertEquals(Optional.of(branch), Json.string(requestJson(0), "variables", "branch"),
                            "the base branch is sent"),
                    () -> assertEquals(Optional.of(firstCursor), Json.string(requestJson(1), "variables", "cursor"),
                            "the next page sends the cursor"),
                    () -> assertEquals(new QueueMembership(false, true), absent.value(),
                            "a branch without a queue is a confirmed absence"));
        }

        @Test
        @DisplayName("reports a merge-queue read the page cap cut as incomplete")
        void mergeQueuePageCap() {
            int pullRequest = number();
            String branch = word();
            for (int page = 0; page < GitHubClient.MAX_QUEUE_PAGES; page++) {
                graphql(json(200, entriesPage(List.of(), true, word())));
            }

            var membership = client.mergeQueueEntries(owner, repository, branch, pullRequest).value();

            assertEquals(new QueueMembership(false, false), membership,
                    "a read the page cap cut is not complete");
        }

        @Test
        @DisplayName("posts a multi-line comment through REST")
        void postsComment() {
            int issue = number();
            int commentId = number();
            on("POST", issuePath(issue) + "/comments", json(201, "{\"id\":" + commentId + "}"));
            String body = "## " + word() + "\n\n- " + word() + " \"" + word() + "\"\n";

            var result = client.postComment(owner, repository, issue, body);

            assertAll("the posted comment",
                    () -> assertEquals(String.valueOf(commentId), result.value(),
                            "the comment id is returned"),
                    () -> assertEquals(Optional.of(body), Json.string(requestJson(0), "body"),
                            "the comment body is sent unchanged"));
        }

        @Test
        @DisplayName("maps refused comment posts")
        void refusedComment() {
            int missing = number();
            int withoutId = missing + 1;
            on("POST", issuePath(missing) + "/comments", json(404, "{\"message\":\"Not Found\"}"));
            on("POST", issuePath(withoutId) + "/comments", json(201, "{}"));

            assertAll("the refused posts",
                    () -> assertEquals(Result.Outcome.NOT_FOUND,
                            client.postComment(owner, repository, missing, word()).outcome(),
                            "a post to a missing issue is not found"),
                    () -> assertEquals(Result.Outcome.FAILED,
                            client.postComment(owner, repository, withoutId, word()).outcome(),
                            "a post without id is a failure"));
        }

        /** Contract: GitHub's comment page wire shape, 100 per page, ascending id within a page. */
        private static String commentPage(int fromInclusive, int toInclusive) {
            var rows = new ArrayList<String>();
            for (int id = fromInclusive; id <= toInclusive; id++) {
                rows.add("{\"id\":" + id + ",\"body\":\"comment-" + id + "\"}");
            }
            return "[" + String.join(",", rows) + "]";
        }

        private static List<String> ids(Result<List<GitHubClient.CommentRow>> result) {
            return result.value().stream().map(GitHubClient.CommentRow::id).toList();
        }

        private static MockResponse pageWithLast(String body, String linkHeader) {
            return new MockResponse.Builder().code(200).body(body)
                    .addHeader("Content-Type", "application/json").addHeader("Link", linkHeader).build();
        }

        @Test
        @DisplayName("reads the newest 100 comments from the last and previous pages, finding comment 200")
        void newest100CommentsCoverLastAndPreviousPages() {
            int issue = number();
            String firstPage = issuePath(issue) + "/comments?per_page=100";
            String lastPage = baseUrl + "repos/" + owner + "/" + repository + "/issues/" + issue
                    + "/comments?per_page=100&page=3";
            on("GET", firstPage, pageWithLast(commentPage(1, 100), "<" + lastPage + ">; rel=\"last\""));
            on("GET", issuePath(issue) + "/comments?per_page=100&page=3", json(200, commentPage(201, 201)));
            on("GET", issuePath(issue) + "/comments?per_page=100&page=2", json(200, commentPage(101, 200)));

            var result = client.issueComments(owner, repository, issue);

            assertAll("the newest 100 comments",
                    () -> assertTrue(result.isOk(), "the comment read succeeds"),
                    () -> assertFalse(result.complete(), "a list beyond the bound is the cut outcome"),
                    () -> assertEquals(100, result.value().size(), "the newest 100 comments are returned"),
                    () -> assertEquals("201", ids(result).getFirst(), "the newest comment is first"),
                    () -> assertEquals("200", ids(result).get(1), "comment 200 is covered"),
                    () -> assertEquals("102", ids(result).getLast(), "the 100th newest comment is last"),
                    () -> assertEquals(3, requests().size(), "the read costs three page requests"),
                    () -> assertEquals(List.of(firstPage, "/repos/" + owner + "/" + repository + "/issues/" + issue
                                    + "/comments?per_page=100&page=3",
                                    "/repos/" + owner + "/" + repository + "/issues/" + issue
                                            + "/comments?per_page=100&page=2"),
                            requests().stream().map(RecordedRequest::getTarget).toList(),
                            "the first, last and previous pages are requested"),
                    () -> assertEquals(100, ids(result).stream().distinct().count(),
                            "the result holds no duplicate comment"));
        }

        @Test
        @DisplayName("drops duplicate comment ids from shifted pages before applying the bound")
        void shiftedCommentPagesKeepDistinctNewestIds() {
            int issue = number();
            String firstPage = issuePath(issue) + "/comments?per_page=100";
            String lastPage = baseUrl + "repos/" + owner + "/" + repository + "/issues/" + issue
                    + "/comments?per_page=100&page=3";
            on("GET", firstPage, pageWithLast(commentPage(1, 100), "<" + lastPage + ">; rel=\"last\""));
            on("GET", issuePath(issue) + "/comments?per_page=100&page=3", json(200, commentPage(201, 201)));
            on("GET", issuePath(issue) + "/comments?per_page=100&page=2", json(200, commentPage(102, 201)));

            var result = client.issueComments(owner, repository, issue);

            assertAll("the shifted pages",
                    () -> assertEquals(100, result.value().size(), "the result stays bounded to 100 comments"),
                    () -> assertEquals(100, result.value().stream().map(GitHubClient.CommentRow::id).distinct().count(),
                            "duplicate ids across shifted pages are dropped"),
                    () -> assertEquals("201", result.value().getFirst().id(), "the newest comment stays first"),
                    () -> assertEquals("102", result.value().getLast().id(),
                            "the 100th newest distinct comment is last"));
        }

        @Test
        @DisplayName("fills a short deduplicated window from the older page and the first page")
        void deduplicatedShortPagesFillFromOlderPages() {
            int issue = number();
            String firstPage = issuePath(issue) + "/comments?per_page=100";
            String lastPage = baseUrl + "repos/" + owner + "/" + repository + "/issues/" + issue
                    + "/comments?per_page=100&page=3";
            on("GET", firstPage, pageWithLast(commentPage(1, 100), "<" + lastPage + ">; rel=\"last\""));
            on("GET", issuePath(issue) + "/comments?per_page=100&page=3", json(200, commentPage(201, 201)));
            on("GET", issuePath(issue) + "/comments?per_page=100&page=2", json(200, commentPage(103, 201)));

            var result = client.issueComments(owner, repository, issue);

            assertAll("the short deduplicated window",
                    () -> assertEquals(100, result.value().size(), "the window is filled to 100 comments"),
                    () -> assertEquals(100, result.value().stream().map(GitHubClient.CommentRow::id).distinct().count(),
                            "the filled window holds distinct comment ids"),
                    () -> assertEquals("201", result.value().getFirst().id(), "the newest comment stays first"),
                    () -> assertEquals("100", result.value().getLast().id(),
                            "comment 100 fills the window from the first page"));
        }

        @Test
        @DisplayName("a listing beyond the bound ends in the cut outcome with page and request counts")
        void listingBeyondTheBoundIsCut() {
            int issue = number();
            String firstPage = issuePath(issue) + "/comments?per_page=100";
            String lastPage = baseUrl + "repos/" + owner + "/" + repository + "/issues/" + issue
                    + "/comments?per_page=100&page=12";
            on("GET", firstPage, pageWithLast(commentPage(1, 100), "<" + lastPage + ">; rel=\"last\""));
            on("GET", issuePath(issue) + "/comments?per_page=100&page=12", json(200, commentPage(1201, 1201)));
            on("GET", issuePath(issue) + "/comments?per_page=100&page=11", json(200, commentPage(1101, 1200)));

            var result = client.issueComments(owner, repository, issue);

            assertAll("the cut comment listing",
                    () -> assertTrue(result.isOk(), "the cut read still answers the newest comments"),
                    () -> assertFalse(result.complete(), "more comments than the bound are the cut outcome"),
                    () -> assertEquals(100, result.value().size(), "the newest 100 comments are returned"),
                    () -> assertEquals("1201", ids(result).getFirst(), "the newest comment is first"),
                    () -> assertEquals(3, requests().size(), "three page requests are made"),
                    () -> assertEquals(3, requests().stream().map(RecordedRequest::getTarget).distinct().count(),
                            "three distinct pages are requested for a twelve-page listing"));
        }

        @Test
        @DisplayName("answers FAILED when the last link target is not a URI")
        void malformedLastLinkIsFailed() {
            int issue = number();
            on("GET", issuePath(issue) + "/comments?per_page=100",
                    pageWithLast("[]", "<http://[bad>; rel=\"last\""));

            var result = client.issueComments(owner, repository, issue);

            assertAll("the malformed last link",
                    () -> assertEquals(Result.Outcome.FAILED, result.outcome(),
                            "a malformed last link is a failed result"),
                    () -> assertNull(result.value(), "a failed read carries no comment list"));
        }

        @Test
        @DisplayName("never reports a comment list complete for a Link page zero or negative")
        void nonPositiveLinkPageIsCut() {
            int issue = number();
            String zeroPage = baseUrl + "repos/" + owner + "/" + repository + "/issues/" + issue
                    + "/comments?per_page=100&page=0";
            on("GET", issuePath(issue) + "/comments?per_page=100",
                    pageWithLast("[{\"id\":1,\"body\":\"comment\"}]", "<" + zeroPage + ">; rel=\"last\""));
            on("GET", issuePath(issue) + "/comments?per_page=100&page=0",
                    json(200, "[{\"id\":2,\"body\":\"comment\"}]"));

            var result = client.issueComments(owner, repository, issue);

            assertAll("the non-positive page link",
                    () -> assertTrue(result.isOk(), "the comment read still answers the list"),
                    () -> assertFalse(result.complete(), "a non-positive page is never the whole list"),
                    () -> assertEquals("2", result.value().getFirst().id(), "the last page rows are returned"));
        }
    }

    @Nested
    @DisplayName("code scanning reads")
    class CodeScanningReads {

        private static final String REF = "refs/pull/12/merge";
        private static final String HEAD = "1111111111111111111111111111111111111111";
        private static final Set<String> TOOLS = Set.of("tool-a", "tool-b");

        ModuleDispatcherElement getModuleDispatcher() {
            return dispatcher();
        }

        private String encodedRef() {
            return REF.replace("/", "%2F");
        }

        private String alertsTarget() {
            return "/repos/" + owner + "/" + repository + "/code-scanning/alerts?state=open&ref=" + encodedRef()
                    + "&per_page=100";
        }

        private String instancesTarget(int alertNumber) {
            return "/repos/" + owner + "/" + repository + "/code-scanning/alerts/" + alertNumber
                    + "/instances?per_page=100";
        }

        private String analysesTarget(String commitSha, String tool) {
            return "/repos/" + owner + "/" + repository + "/code-scanning/analyses?ref=" + commitSha + "&tool_name="
                    + tool + "&per_page=100";
        }

        /** The fixtures are hand-authored contract data: GitHub's documented code scanning wire shapes. */
        private static String fixture(String name) {
            String path = "code-scanning/" + name;
            try (var in = GitHubClientTest.class.getResourceAsStream(path)) {
                assertNotNull(in, "the code scanning fixture should be readable");
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException exception) {
                throw new UncheckedIOException("the code scanning fixture should be readable", exception);
            }
        }

        @Test
        @DisplayName("parses the configured tools' recorded-shape alerts and skips an unconfigured tool")
        void readsAlerts() {
            on("GET", alertsTarget(), json(200, fixture("two-tools-alerts.json")));

            var result = client.codeScanningAlerts(owner, repository, REF, TOOLS);

            assertAll("the code scanning alerts",
                    () -> assertTrue(result.isOk(), "the alerts read should succeed"),
                    () -> assertTrue(result.complete(), "the alerts read should be complete"),
                    () -> assertInstanceOf(CodeScanningRead.Available.class, result.value(),
                            "the answer should carry alerts"),
                    () -> assertEquals(8, availableAlerts(result).size(),
                            "the fixture's alerts of the two configured tools are read"),
                    () -> assertEquals(101, availableAlerts(result).getFirst().number(),
                            "the first alert number is read"),
                    () -> assertEquals("tool-a", availableAlerts(result).getFirst().tool(),
                            "the tool name is read"),
                    () -> assertEquals("java/sql-injection", availableAlerts(result).getFirst().ruleId(),
                            "the rule id is read from the alert"),
                    () -> assertEquals("src/main/java/App.java", availableAlerts(result).getFirst().path(),
                            "the most recent path is read"),
                    () -> assertEquals(42, availableAlerts(result).getFirst().line(),
                            "the most recent line is read"),
                    () -> assertEquals("high", availableAlerts(result).getFirst().securitySeverity(),
                            "the security severity is read"),
                    () -> assertEquals("error", availableAlerts(result).getFirst().ruleLevel(),
                            "the rule level is read"),
                    () -> assertEquals("Unsanitized input reaches SQL execution",
                            availableAlerts(result).getFirst().message(), "the alert message is read"),
                    () -> assertEquals("Use a prepared statement with bound parameters.",
                            availableAlerts(result).getFirst().help(), "the rule help is read"),
                    () -> assertEquals("critical", availableAlerts(result).get(1).securitySeverity(),
                            "the critical security severity is read"),
                    () -> assertNull(availableAlerts(result).get(4).securitySeverity(),
                            "an absent security severity is null"),
                    () -> assertEquals(BEARER + token, requests().getFirst().getHeaders().get("Authorization"),
                            "the installation token is sent"));
        }

        private List<CodeScanningAlert> availableAlerts(Result<CodeScanningRead> result) {
            return ((CodeScanningRead.Available<List<CodeScanningAlert>>) result.value()).value();
        }

        @Test
        @DisplayName("parses the recorded-shape instances of an alert in GitHub's order")
        void readsInstances() {
            on("GET", instancesTarget(201), json(200, fixture("alert-201-instances.json")));

            var result = client.codeScanningAlertInstances(owner, repository, 201);

            assertAll("the alert instances",
                    () -> assertTrue(result.isOk(), "the instances read should succeed"),
                    () -> assertTrue(result.complete(), "the instances read should be complete"),
                    () -> assertInstanceOf(CodeScanningRead.Available.class, result.value(),
                            "the answer should carry instances"),
                    () -> assertEquals(2, availableInstances(result).size(), "the fixture holds two instances"),
                    () -> assertEquals("refs/heads/main", availableInstances(result).getFirst().ref(),
                            "the first instance ref is read"),
                    () -> assertEquals("2222222222222222222222222222222222222222",
                            availableInstances(result).getFirst().commitSha(), "the first instance commit is read"),
                    () -> assertEquals(REF, availableInstances(result).get(1).ref(),
                            "the second instance ref is read"));
        }

        private List<CodeScanningAlert.Instance> availableInstances(Result<CodeScanningRead> result) {
            return ((CodeScanningRead.Available<List<CodeScanningAlert.Instance>>) result.value()).value();
        }

        @Test
        @DisplayName("parses the recorded-shape analyses of a commit and reports analysis errors")
        void readsAnalyses() {
            on("GET", analysesTarget(HEAD, "tool-a"), json(200, fixture("analyses-tool-a-head.json")));
            on("GET", analysesTarget(HEAD, "tool-b"), json(200, fixture("analyses-tool-a-head-error.json")));

            var clean = client.codeScanningAnalyses(owner, repository, HEAD, "tool-a");
            var errored = client.codeScanningAnalyses(owner, repository, HEAD, "tool-b");

            assertAll("the code scanning analyses",
                    () -> assertTrue(clean.isOk(), "the analyses read should succeed"),
                    () -> assertEquals("tool-a", availableAnalyses(clean).getFirst().tool(),
                            "the analysis tool name is read"),
                    () -> assertEquals(HEAD, availableAnalyses(clean).getFirst().commitSha(),
                            "the analysis commit is read"),
                    () -> assertFalse(availableAnalyses(clean).getFirst().errors(),
                            "an empty error member reports no error"),
                    () -> assertTrue(availableAnalyses(errored).getFirst().errors(),
                            "a non-empty error member reports an error"));
        }

        private List<CodeScanningAlert.Analysis> availableAnalyses(Result<CodeScanningRead> result) {
            return ((CodeScanningRead.Available<List<CodeScanningAlert.Analysis>>) result.value()).value();
        }

        @Test
        @DisplayName("filters configured tools before validating an alert's members")
        void filtersConfiguredToolsBeforeValidatingAlertMembers() {
            String mixed = "[{\"number\":501,\"tool\":{\"name\":\"tool-b\"},\"rule\":{\"id\":null}},"
                    + "{\"number\":502,\"tool\":{\"name\":\"tool-a\"},\"rule\":{\"id\":\"r\",\"severity\":\"error\"},"
                    + "\"most_recent_instance\":{\"location\":{\"path\":\"src/A.java\",\"start_line\":1},"
                    + "\"message\":{\"text\":\"m\"}}}]";
            on("GET", alertsTarget(), json(200, mixed));
            on("GET", alertsTarget(), json(200, mixed));
            on("GET", alertsTarget(), json(200, "[{\"number\":501,\"rule\":{\"id\":\"r\"}}]"));

            var kept = client.codeScanningAlerts(owner, repository, REF, Set.of("tool-a"));
            var configured = client.codeScanningAlerts(owner, repository, REF, Set.of("tool-b"));
            var noTool = client.codeScanningAlerts(owner, repository, REF, Set.of("tool-a"));

            assertAll("the tool filter before validation",
                    () -> assertTrue(kept.isOk(), "an unconfigured alert with a null rule id is skipped"),
                    () -> assertEquals(1, availableAlerts(kept).size(), "only the configured tool's alert is kept"),
                    () -> assertEquals(502, availableAlerts(kept).getFirst().number(),
                            "the configured alert is the one kept"),
                    () -> assertEquals(Result.Outcome.FAILED, configured.outcome(),
                            "a configured alert with a null rule id is refused"),
                    () -> assertEquals(Result.Outcome.FAILED, noTool.outcome(),
                            "an alert without a tool name is refused"));
        }

        @Test
        @DisplayName("refuses a response without its required member")
        void refusesMissingRequiredMember() {
            on("GET", alertsTarget(), json(200, "[{\"number\":501,\"rule\":{\"id\":\"r\"},"
                    + "\"tool\":{\"name\":\"tool-a\"},\"most_recent_instance\":{\"location\":"
                    + "{\"path\":\"src/A.java\",\"start_line\":1}}}]"));
            on("GET", instancesTarget(501), json(200, "[{\"ref\":\"refs/heads/main\"}]"));
            on("GET", analysesTarget(HEAD, "tool-a"), json(200, "[{\"tool\":{\"name\":\"tool-a\"},"
                    + "\"commit_sha\":\"" + HEAD + "\"}]"));

            var alerts = client.codeScanningAlerts(owner, repository, REF, TOOLS);
            var instances = client.codeScanningAlertInstances(owner, repository, 501);
            var analyses = client.codeScanningAnalyses(owner, repository, HEAD, "tool-a");

            assertAll("the refused code scanning reads",
                    () -> assertEquals(Result.Outcome.FAILED, alerts.outcome(),
                            "an alert without a message is refused"),
                    () -> assertEquals(Result.Outcome.FAILED, instances.outcome(),
                            "an instance without a commit is refused"),
                    () -> assertEquals(Result.Outcome.FAILED, analyses.outcome(),
                            "an analysis without an error member is refused"));
        }

        @Test
        @DisplayName("distinguishes code scanning not enabled from no alerts")
        void distinguishesNotEnabledFromEmpty() {
            on("GET", alertsTarget(), json(403, fixture("code-scanning-not-enabled.json")));
            on("GET", alertsTarget(), json(200, "[]"));
            on("GET", analysesTarget(HEAD, "tool-a"),
                    json(403, fixture("code-scanning-not-enabled.json")));

            var notEnabled = client.codeScanningAlerts(owner, repository, REF, TOOLS);
            var empty = client.codeScanningAlerts(owner, repository, REF, TOOLS);
            var analyses = client.codeScanningAnalyses(owner, repository, HEAD, "tool-a");

            assertAll("the code scanning absent answers",
                    () -> assertInstanceOf(CodeScanningRead.NotEnabled.class, notEnabled.value(),
                            "not enabled is its own answer"),
                    () -> assertInstanceOf(CodeScanningRead.Available.class, empty.value(),
                            "no alerts is an available empty list"),
                    () -> assertTrue(availableAlerts(empty).isEmpty(), "the empty list holds no alerts"),
                    () -> assertInstanceOf(CodeScanningRead.NotEnabled.class, analyses.value(),
                            "not enabled is its own answer for analyses"));
        }

        @Test
        @DisplayName("treats a no-analysis-found response as an empty complete list")
        void noAnalysisFoundIsEmptyCompleteList() {
            on("GET", alertsTarget(), json(404, "{\"message\":\"no analysis found\"}"));
            on("GET", instancesTarget(501), json(404, "{\"message\":\"no analysis found\"}"));
            on("GET", analysesTarget(HEAD, "tool-a"), json(404, "{\"message\":\"no analysis found\"}"));

            var alerts = client.codeScanningAlerts(owner, repository, REF, TOOLS);
            var instances = client.codeScanningAlertInstances(owner, repository, 501);
            var analyses = client.codeScanningAnalyses(owner, repository, HEAD, "tool-a");

            assertAll("the no-analysis answers",
                    () -> assertTrue(alerts.isOk(), "the alerts read is ok"),
                    () -> assertTrue(availableAlerts(alerts).isEmpty(), "no analysis means no alerts"),
                    () -> assertTrue(alerts.complete(), "the empty alerts list is complete"),
                    () -> assertTrue(availableInstances(instances).isEmpty(), "no analysis means no instances"),
                    () -> assertTrue(availableAnalyses(analyses).isEmpty(), "no analysis means no analyses"));
        }

        @Test
        @DisplayName("refuses blank inputs and an invalid dismissal without sending a request")
        void refusesInvalidArguments() {
            var blankRef = client.codeScanningAlerts(owner, repository, " ", TOOLS);
            var zeroAlert = client.codeScanningAlertInstances(owner, repository, 0);
            var blankAnalysisRef = client.codeScanningAnalyses(owner, repository, " ", "tool-a");
            var blankTool = client.codeScanningAnalyses(owner, repository, HEAD, " ");
            var zeroDismissal = client.dismissCodeScanningAlert(owner, repository, 0, "false positive", "plan: x");
            var blankReason = client.dismissCodeScanningAlert(owner, repository, 101, " ", "plan: x");

            assertAll("the refused code scanning arguments",
                    () -> assertEquals(Result.Outcome.REJECTED, blankRef.outcome(),
                            "a blank ref is refused before sending"),
                    () -> assertEquals(Result.Outcome.REJECTED, zeroAlert.outcome(),
                            "a zero alert number is refused before sending"),
                    () -> assertEquals(Result.Outcome.REJECTED, blankAnalysisRef.outcome(),
                            "a blank analysis ref is refused before sending"),
                    () -> assertEquals(Result.Outcome.REJECTED, blankTool.outcome(),
                            "a blank tool name is refused before sending"),
                    () -> assertEquals(Result.Outcome.REJECTED, zeroDismissal.outcome(),
                            "a zero dismissal alert is refused before sending"),
                    () -> assertEquals(Result.Outcome.REJECTED, blankReason.outcome(),
                            "a blank dismissal reason is refused before sending"),
                    () -> assertTrue(requests().isEmpty(), "no request is sent for invalid arguments"));
        }

        @Test
        @DisplayName("refuses malformed code scanning pages and entries")
        void refusesMalformedPagesAndEntries() {
            on("GET", alertsTarget(), json(200, "{}"));
            on("GET", alertsTarget(), json(200, "[{\"number\":102,\"tool\":{\"name\":\"tool-a\"},"
                    + "\"rule\":{\"id\":\"r\"},\"most_recent_instance\":{\"location\":{\"path\":\"src/A.java\","
                    + "\"start_line\":0},\"message\":{\"text\":\"m\"}}}]"));
            on("GET", instancesTarget(501), json(200, "{}"));
            on("GET", instancesTarget(501), json(200, "[{\"ref\":\"refs/heads/main\"}]"));
            on("GET", analysesTarget(HEAD, "tool-a"), json(200, "{}"));
            on("GET", analysesTarget(HEAD, "tool-a"), json(200, "[{\"tool\":{\"name\":\"tool-a\"},"
                    + "\"commit_sha\":\"" + HEAD + "\"}]"));

            var alertPage = client.codeScanningAlerts(owner, repository, REF, TOOLS);
            var alertEntry = client.codeScanningAlerts(owner, repository, REF, TOOLS);
            var instancePage = client.codeScanningAlertInstances(owner, repository, 501);
            var instanceEntry = client.codeScanningAlertInstances(owner, repository, 501);
            var analysisPage = client.codeScanningAnalyses(owner, repository, HEAD, "tool-a");
            var analysisEntry = client.codeScanningAnalyses(owner, repository, HEAD, "tool-a");

            assertAll("the malformed code scanning answers",
                    () -> assertEquals(Result.Outcome.FAILED, alertPage.outcome(),
                            "a non-array alert page is refused"),
                    () -> assertEquals(Result.Outcome.FAILED, alertEntry.outcome(),
                            "an alert with a zero line is refused"),
                    () -> assertEquals(Result.Outcome.FAILED, instancePage.outcome(),
                            "a non-array instance page is refused"),
                    () -> assertEquals(Result.Outcome.FAILED, instanceEntry.outcome(),
                            "an instance without a commit is refused"),
                    () -> assertEquals(Result.Outcome.FAILED, analysisPage.outcome(),
                            "a non-array analysis page is refused"),
                    () -> assertEquals(Result.Outcome.FAILED, analysisEntry.outcome(),
                            "an analysis without an error member is refused"));
        }

        @Test
        @DisplayName("reports a cut code scanning list as incomplete")
        void reportsPageCapIncomplete() {
            String next = baseUrl + "repos/" + owner + "/" + repository + "/code-scanning/alerts?page=2";
            String link = "<" + next + ">; rel=\"next\"";
            routing.on("GET", alertsTarget(), request -> response(200, "[]",
                    Map.of("Content-Type", "application/json", "Link", link)));
            routing.on("GET", "/repos/" + owner + "/" + repository + "/code-scanning/alerts?page=2",
                    request -> response(200, "[]", Map.of("Content-Type", "application/json", "Link", link)));

            var result = client.codeScanningAlerts(owner, repository, REF, TOOLS);

            assertAll("the cut code scanning read",
                    () -> assertTrue(result.isOk(), "a cut read is still an ok result"),
                    () -> assertFalse(result.complete(), "the cut read is incomplete"),
                    () -> assertFalse(((CodeScanningRead.Available<?>) result.value()).complete(),
                            "the available answer reports the cut list"),
                    () -> assertEquals(GitHubClient.MAX_CODE_SCANNING_PAGES, requests().size(),
                            "the read stops at the page cap"));
        }
    }

    @Nested
    @DisplayName("pull-request observation reads")
    class ObservationReads {

        ModuleDispatcherElement getModuleDispatcher() {
            return dispatcher();
        }

        private String rulesPath(String branch) {
            return "/repos/" + owner + "/" + repository + "/rules/branches/" + branch + "?per_page=100";
        }

        private static String observationDocumentResource() {
            try (var in = GitHubClientTest.class.getResourceAsStream("graphql/pull-request-observation.graphql")) {
                assertNotNull(in, "the observation document resource should be readable");
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException exception) {
                throw new UncheckedIOException("the observation document resource should be readable", exception);
            }
        }

        private static String normalizeGraphql(String query) {
            return query.replaceAll("\\s+", " ").trim();
        }

        /** Contract: the pinned GraphQL observation document, normalised for whitespace. */
        private static final String PINNED_OBSERVATION_DOCUMENT = """
                query PullRequestObservation($owner: String!, $name: String!, $number: Int!) {
                  repository(owner: $owner, name: $name) {
                    pullRequest(number: $number) {
                      state
                      baseRefName
                      headRefOid
                      mergeStateStatus
                      reviewDecision
                      commits(last: 1) {
                        nodes {
                          commit {
                            statusCheckRollup {
                              state
                              contexts(first: 100) {
                                pageInfo { hasNextPage }
                                nodes {
                                  __typename
                                  ... on CheckRun {
                                    name
                                    status
                                    conclusion
                                    isRequired(pullRequestNumber: $number)
                                  }
                                  ... on StatusContext {
                                    context
                                    state
                                    isRequired(pullRequestNumber: $number)
                                  }
                                }
                              }
                            }
                          }
                        }
                      }
                      mergeQueueEntry { state }
                      mergeCommit { oid }
                    }
                  }
                }
                """;

        @Test
        @DisplayName("pins the review decision and check rollup selections of the observation document")
        void observationDocumentPinsReviewDecisionAndRollup() {
            String document = observationDocumentResource();
            String base = word();
            String head = word();
            graphql(json(200, "{\"data\":{\"repository\":{\"pullRequest\":{\"state\":\"OPEN\",\"baseRefName\":\""
                    + base + "\",\"headRefOid\":\"" + head + "\",\"mergeStateStatus\":\"BLOCKED\","
                    + "\"reviewDecision\":\"REVIEW_REQUIRED\",\"commits\":{\"nodes\":[{\"commit\":"
                    + "{\"statusCheckRollup\":{\"state\":\"PENDING\"}}}]}}}}"));
            String expected = normalizeGraphql(PINNED_OBSERVATION_DOCUMENT);

            client.pullRequestObservation(owner, repository, number());
            String sent = Json.string(requestJson(0), "query").orElse("");

            assertAll("the observation document selections",
                    () -> assertTrue(document.contains("reviewDecision"),
                            "the resource selects the pull request review decision"),
                    () -> assertTrue(document.contains("statusCheckRollup"),
                            "the resource selects the head status check rollup"),
                    () -> assertTrue(document.contains("contexts"),
                            "the resource selects the head check rollup contexts"),
                    () -> assertTrue(document.contains("isRequired"),
                            "the resource selects each check's required flag"),
                    () -> assertTrue(sent.contains("reviewDecision"),
                            "the request selects the pull request review decision"),
                    () -> assertTrue(sent.contains("statusCheckRollup"),
                            "the request selects the head status check rollup"),
                    () -> assertTrue(sent.contains("isRequired"),
                            "the request selects each check's required flag"),
                    () -> assertEquals(expected, normalizeGraphql(document),
                            "the resource matches the exact observation document"),
                    () -> assertEquals(expected, normalizeGraphql(sent),
                            "the sent request matches the exact observation document"));
        }

        private static String observationBody(String rollupNode) {
            return "{\"data\":{\"repository\":{\"pullRequest\":{\"state\":\"OPEN\",\"baseRefName\":\"main\","
                    + "\"headRefOid\":\"head\",\"mergeStateStatus\":\"BLOCKED\",\"reviewDecision\":"
                    + "\"APPROVED\",\"commits\":{\"nodes\":[{\"commit\":{\"statusCheckRollup\":"
                    + rollupNode + "}}]}}}}}";
        }

        @Test
        @DisplayName("reads the required checks from the head check rollup contexts")
        void readsRequiredChecksFromContexts() {
            graphql(json(200, observationBody("{\"state\":\"PENDING\",\"contexts\":{\"pageInfo\":"
                    + "{\"hasNextPage\":false},\"nodes\":[{\"__typename\":\"CheckRun\",\"name\":\"build\","
                    + "\"status\":\"IN_PROGRESS\",\"isRequired\":true},{\"__typename\":\"StatusContext\","
                    + "\"context\":\"ci/lint\",\"state\":\"EXPECTED\",\"isRequired\":true},{\"__typename\":"
                    + "\"CheckRun\",\"name\":\"optional\",\"status\":\"COMPLETED\",\"conclusion\":\"SUCCESS\","
                    + "\"isRequired\":false}]}}")));
            graphql(json(200, observationBody("{\"state\":\"FAILURE\",\"contexts\":{\"pageInfo\":"
                    + "{\"hasNextPage\":false},\"nodes\":[{\"__typename\":\"CheckRun\",\"name\":\"test\","
                    + "\"status\":\"COMPLETED\",\"conclusion\":\"FAILURE\",\"isRequired\":true},{\"__typename\":"
                    + "\"StatusContext\",\"context\":\"ci/hook\",\"state\":\"ERROR\",\"isRequired\":true}]}}")));

            var pending = client.pullRequestObservation(owner, repository, number()).value();
            var failed = client.pullRequestObservation(owner, repository, number()).value();

            assertAll("the required checks",
                    () -> assertEquals(Boolean.TRUE, pending.requiredCheckPending(),
                            "a required pending check is read as pending"),
                    () -> assertEquals(Boolean.FALSE, pending.requiredCheckFailed(),
                            "a pending required check is not failed"),
                    () -> assertEquals(Boolean.FALSE, failed.requiredCheckPending(),
                            "a failed required check is not pending"),
                    () -> assertEquals(Boolean.TRUE, failed.requiredCheckFailed(),
                            "a required failed check is read as failed"));
        }

        @Test
        @DisplayName("leaves the required checks absent when the source does not name them")
        void absentRequiredChecksWhenSourceDoesNotNameThem() {
            graphql(json(200, observationBody("{\"state\":\"PENDING\",\"contexts\":{\"pageInfo\":"
                    + "{\"hasNextPage\":true},\"nodes\":[{\"__typename\":\"CheckRun\",\"name\":\"build\","
                    + "\"status\":\"IN_PROGRESS\",\"isRequired\":true}]}}")));
            graphql(json(200, observationBody("{\"state\":\"PENDING\",\"contexts\":{\"pageInfo\":"
                    + "{\"hasNextPage\":false},\"nodes\":[{\"__typename\":\"CheckRun\",\"name\":\"build\","
                    + "\"status\":\"IN_PROGRESS\"}]}}")));
            graphql(json(200, observationBody("{\"state\":\"PENDING\",\"contexts\":{\"pageInfo\":"
                    + "{\"hasNextPage\":false},\"nodes\":[{\"__typename\":\"UnknownCheck\",\"isRequired\":false}]}}")));
            graphql(json(200, observationBody("{\"state\":\"FAILURE\",\"contexts\":{\"pageInfo\":"
                    + "{\"hasNextPage\":false},\"nodes\":[{\"__typename\":\"CheckRun\",\"name\":\"build\","
                    + "\"status\":\"COMPLETED\",\"isRequired\":true}]}}")));
            graphql(json(200, observationBody("{\"state\":\"PENDING\"}")));

            var truncated = client.pullRequestObservation(owner, repository, number()).value();
            var missingFlag = client.pullRequestObservation(owner, repository, number()).value();
            var unknownKind = client.pullRequestObservation(owner, repository, number()).value();
            var missingConclusion = client.pullRequestObservation(owner, repository, number()).value();
            var noContexts = client.pullRequestObservation(owner, repository, number()).value();

            assertAll("the unnamed required checks",
                    () -> assertNull(truncated.requiredCheckPending(),
                            "a truncated context page names no required checks"),
                    () -> assertNull(truncated.requiredCheckFailed(),
                            "a truncated page names no failed required check"),
                    () -> assertNull(missingFlag.requiredCheckPending(),
                            "an absent required flag names no required checks"),
                    () -> assertNull(missingFlag.requiredCheckFailed(),
                            "an absent flag names no failed required check"),
                    () -> assertNull(unknownKind.requiredCheckPending(),
                            "an unknown context kind names no required checks"),
                    () -> assertNull(unknownKind.requiredCheckFailed(),
                            "an unknown kind names no failed required check"),
                    () -> assertNull(missingConclusion.requiredCheckPending(),
                            "a completed check without conclusion is unnamed"),
                    () -> assertNull(missingConclusion.requiredCheckFailed(),
                            "a missing conclusion names no failed check"),
                    () -> assertNull(noContexts.requiredCheckPending(),
                            "an absent contexts block names no required checks"),
                    () -> assertNull(noContexts.requiredCheckFailed(),
                            "an absent contexts block names no failed check"));
        }

        @Test
        @DisplayName("reads the observation through its own GraphQL document")
        void readsObservation() {
            int pullRequest = number();
            String base = word();
            String head = word();
            String commit = word();
            graphql(json(200, "{\"data\":{\"repository\":{\"pullRequest\":{\"state\":\"OPEN\",\"baseRefName\":\""
                    + base + "\",\"headRefOid\":\"" + head + "\",\"mergeStateStatus\":\"BEHIND\","
                    + "\"reviewDecision\":\"REVIEW_REQUIRED\",\"commits\":{\"nodes\":[{\"commit\":"
                    + "{\"statusCheckRollup\":{\"state\":\"PENDING\"}}}]},"
                    + "\"mergeQueueEntry\":{\"state\":\"QUEUED\"},\"mergeCommit\":{\"oid\":\"" + commit + "\"}}}}}"));

            var payload = client.pullRequestObservation(owner, repository, pullRequest).value();

            assertAll("the observation payload and the request",
                    () -> assertEquals(PullRequest.State.OPEN, payload.state(), "the pull-request state is read"),
                    () -> assertEquals(base, payload.baseBranch(), "the base ref is read"),
                    () -> assertEquals(head, payload.headSha(), "the head commit is read"),
                    () -> assertEquals("BEHIND", payload.mergeStateStatus(), "the merge state is read"),
                    () -> assertEquals("REVIEW_REQUIRED", payload.reviewDecision(),
                            "the review decision is read"),
                    () -> assertEquals("PENDING", payload.statusCheckRollupState(),
                            "the head check rollup state is read"),
                    () -> assertTrue(payload.inMergeQueue(), "the queue entry is read"),
                    () -> assertEquals(Optional.of(commit), payload.mergeCommit(), "the merge commit is read"),
                    () -> assertEquals(Optional.of(GitHubClient.PULL_REQUEST_OBSERVATION),
                            Json.string(requestJson(0), "query"), "the observation document is sent"),
                    () -> assertEquals(Optional.of(String.valueOf(pullRequest)),
                            Json.string(requestJson(0), "variables", "number"), "the pull-request number is sent"));
        }

        @Test
        @DisplayName("reads the observation with an absent review decision and check rollup")
        void readsAbsentReviewDecisionAndRollup() {
            String base = word();
            String head = word();
            graphql(json(200, "{\"data\":{\"repository\":{\"pullRequest\":{\"state\":\"OPEN\",\"baseRefName\":\""
                    + base + "\",\"headRefOid\":\"" + head + "\",\"mergeStateStatus\":\"BLOCKED\","
                    + "\"mergeQueueEntry\":null,\"mergeCommit\":null}}}}"));

            var payload = client.pullRequestObservation(owner, repository, number()).value();

            assertAll("the absent members",
                    () -> assertNull(payload.reviewDecision(), "an absent review decision is null"),
                    () -> assertNull(payload.statusCheckRollupState(), "an absent rollup is null"));
        }

        @Test
        @DisplayName("reports a missing pull request, an incomplete answer and an absent repository")
        void refusedObservations() {
            graphql(json(200, "{\"data\":{\"repository\":{\"pullRequest\":null}}}"));
            graphql(json(200, "{\"data\":{\"repository\":{\"pullRequest\":{\"state\":\"OPEN\"}}}}"));
            graphql(json(200, "{\"data\":{}}"));

            assertAll("the refused observations",
                    () -> assertEquals(Result.Outcome.NOT_FOUND,
                            client.pullRequestObservation(owner, repository, number()).outcome(),
                            "a null pull request is not found"),
                    () -> assertEquals(Result.Outcome.FAILED,
                            client.pullRequestObservation(owner, repository, number()).outcome(),
                            "an answer without the base and head is a failure"),
                    () -> assertEquals(Result.Outcome.FAILED,
                            client.pullRequestObservation(owner, repository, number()).outcome(),
                            "an answer without the repository member is a failure"));
        }

        @Test
        @DisplayName("reads the merge-queue rule of a base branch three ways")
        void readsBranchRules() {
            String required = word();
            String free = word();
            String refused = word();
            String absent = word();
            on("GET", rulesPath(required), json(200, "[{\"type\":\"merge_queue\"}]"));
            on("GET", rulesPath(free), json(200, "[{\"type\":\"pull_request\"}]"));
            on("GET", rulesPath(refused), json(403, "{\"message\":\"Resource not accessible\"}"));
            on("GET", rulesPath(absent), json(404, "{\"message\":\"Not Found\"}"));

            assertAll("the branch rules",
                    () -> assertEquals(GitHubClient.BranchRules.MERGE_QUEUE_REQUIRED,
                            client.branchRules(owner, repository, required).value(),
                            "a merge_queue rule requires the queue"),
                    () -> assertEquals(GitHubClient.BranchRules.MERGE_QUEUE_NOT_REQUIRED,
                            client.branchRules(owner, repository, free).value(),
                            "another rule alone requires no queue"),
                    () -> assertEquals(GitHubClient.BranchRules.UNREADABLE,
                            client.branchRules(owner, repository, refused).value(),
                            "a refused rules read is a value"),
                    () -> assertEquals(GitHubClient.BranchRules.UNREADABLE,
                            client.branchRules(owner, repository, absent).value(),
                            "an unavailable rules read is a value"));
        }

        @Test
        @DisplayName("answers a rules read a next link outside the origin cut with UNREADABLE")
        void cutRulesAreUnreadable() {
            String branch = word();
            on("GET", rulesPath(branch), response(200, "[]",
                    Map.of("Link", "<https://elsewhere.invalid/rules?page=2>; rel=\"next\"")));

            assertEquals(GitHubClient.BranchRules.UNREADABLE, client.branchRules(owner, repository, branch).value(),
                    "a cut rules read states no requirement");
        }

        @Test
        @DisplayName("answers a branch-rules body that is no JSON array with FAILED")
        void malformedBranchRules() {
            String branch = word();
            on("GET", rulesPath(branch), json(200, "{\"type\":\"merge_queue\"}"));

            assertEquals(Result.Outcome.FAILED, client.branchRules(owner, repository, branch).outcome(),
                    "a non-array rules body is a failure");
        }
    }
}
