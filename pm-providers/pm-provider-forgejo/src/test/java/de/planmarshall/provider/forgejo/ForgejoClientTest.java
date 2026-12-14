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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;


import mockwebserver3.MockResponse;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.routing.Routing;
import de.planmarshall.provider.ci.Issue;
import de.planmarshall.provider.ci.PullRequest;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.Json;
import de.planmarshall.provider.http.Result;
import de.planmarshall.provider.http.testing.generators.HttpGenerators;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The Forgejo REST client against a mock Forgejo API.
 * <p>
 * Contract literals, kept by design: the {@code /api/v1} URL grammar of Forgejo with the {@code user},
 * {@code repos/{owner}/{repo}} and {@code issues}/{@code pulls} resources; the {@code limit} and {@code page} query
 * names of the changed-file listing; the JSON member names of the recorded answers; the {@code Bearer} scheme; the
 * status codes; Forgejo's web anchor {@code #issuecomment-}. The owner, the repository name, the issue and pull-request
 * numbers, the commits, the title, the body, the labels, the milestone and the logins are generated.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("ForgejoClient")
class ForgejoClientTest {

    /** The identity read (contract: Forgejo's URL grammar). */
    private static final String USER = "/api/v1/user";
    /** The page size the changed-file listing is read with (contract: Forgejo's largest page). */
    private static final int PAGE_SIZE = ForgejoClient.PAGE_SIZE;

    /** The answers that carry generated data, keyed by method and target, and the requests seen. */
    private final Routing routing = new Routing();
    private String base;
    private String token;
    private String owner;
    private String name;
    private HttpClient http;
    private ForgejoClient client;

    /** Records every request and answers it with the next response primed for its method and target. */
    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/api/v1", HttpMethodMapper.GET, HttpMethodMapper.POST);
    }

    @BeforeEach
    void start(URIBuilder uriBuilder) {
        URI root = uriBuilder.build();
        base = root.getScheme() + "://" + root.getHost() + ":" + root.getPort() + "/";
        token = word();
        owner = word();
        name = word();
        http = new HttpClient(HttpGenerators.endpointAt(URI.create(base + "api/v1")).next(),
                () -> Optional.of(token), Map.of());
        client = new ForgejoClient(http, owner + "/" + name);
    }

    @AfterEach
    void stop() {
        http.close();
    }

    private static MockResponse json(int status, String body) {
        return Routing.json(status, body);
    }

    private void on(String method, String target, MockResponse response) {
        routing.on(method, target, response);
    }

    /** @return a generated word, safe in a path, a JSON string and a header */
    private static String word() {
        return CoreGenerators.lowerCaseWords(4, 16).next();
    }

    /** @return a generated issue or pull-request number */
    private static int number() {
        return Generators.integers(1, 100_000).next();
    }

    /** @return a generated 40 character commit id */
    private static String commit() {
        return Generators.strings("0123456789abcdef", 40, 40).next();
    }

    /** @return the API path of the client's repository */
    private String repository() {
        return "/api/v1/repos/" + owner + "/" + name;
    }

    private Object body(int index) {
        var body = routing.requests().get(index).getBody();
        assertNotNull(body, "the request carries a body");
        return Json.parse(body.utf8()).orElseThrow();
    }

    @Test
    @DisplayName("reads the identity of the credential")
    void readsTheIdentity() {
        String id = String.valueOf(number());
        String login = word();
        on("GET", USER, json(200, "{\"id\":" + id + ",\"login\":\"" + login + "\"}"));

        Result<ForgejoClient.UserIdentity> result = client.user();

        assertAll("the identity",
                () -> assertTrue(result.isOk(), "the identity read succeeds"),
                () -> assertEquals(login, result.value().login(), "the identity login is read"),
                () -> assertEquals(id, result.value().id(), "the identity id is read"),
                () -> assertEquals("Bearer " + token, routing.requests().getFirst().getHeaders().get("Authorization"),
                        "the identity read sends the credential"));
    }

    @Test
    @DisplayName("reads an issue of a public repository")
    void readsAnIssueOfAPublicRepository() {
        int issue = number();
        String title = word() + " " + word();
        String body = word() + " " + word();
        String label = word();
        String milestone = word();
        String assignee = word();
        String url = "https://codeberg.org/" + owner + "/" + name + "/issues/" + issue;
        on("GET", repository() + "/issues/" + issue, json(200, "{\"number\":" + issue + ",\"title\":\"" + title
                + "\",\"body\":\"" + body + "\",\"state\":\"open\",\"html_url\":\"" + url
                + "\",\"labels\":[{\"name\":\"" + label + "\"}],\"milestone\":{\"title\":\"" + milestone
                + "\"},\"assignees\":[{\"login\":\"" + assignee + "\"}]}"));

        Result<Issue> result = client.issue(issue);

        assertAll("the issue",
                () -> assertTrue(result.isOk(), "the issue read succeeds"),
                () -> assertEquals(title, result.value().title(), "the issue title is read"),
                () -> assertEquals(body, result.value().body(), "the issue body is read"),
                () -> assertEquals(List.of(label), result.value().labels(), "the issue labels are read"),
                () -> assertEquals(Optional.of(milestone), Optional.ofNullable(result.value().milestone()),
                        "the issue milestone is read"),
                () -> assertEquals(List.of(assignee), result.value().assignees(), "the issue assignees are read"),
                () -> assertEquals("open", result.value().state(), "the issue state is read"),
                () -> assertEquals(url, result.value().url(), "the issue URL is read"));
    }

    @Test
    @DisplayName("reads an issue of a private repository with the credential")
    void readsAnIssueOfAPrivateRepository() {
        int issue = number();
        String title = word();
        on("GET", repository() + "/issues/" + issue, json(200, "{\"number\":" + issue + ",\"title\":\"" + title
                + "\",\"body\":\"\",\"state\":\"closed\",\"html_url\":\"https://forgejo.example/" + owner + "/"
                + name + "/issues/" + issue + "\"}"));

        Result<Issue> result = client.issue(issue);

        assertAll("the private issue",
                () -> assertTrue(result.isOk(), "the private issue read succeeds"),
                () -> assertEquals(title, result.value().title(), "the private issue title is read"),
                () -> assertEquals("Bearer " + token,
                        routing.requests().getFirst().getHeaders().get("Authorization"),
                        "the private issue read sends the credential"));
    }

    @Test
    @DisplayName("refuses a pull-request number as an issue")
    void refusesAPullRequestNumberAsAnIssue() {
        int index = number();
        on("GET", repository() + "/issues/" + index,
                json(200, "{\"number\":" + index + ",\"title\":\"x\",\"state\":\"open\",\"pull_request\":{}}"));

        Result<Issue> result = client.issue(index);

        assertAll("the pull request",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a pull request is refused as an issue"),
                () -> assertEquals("is a pull request", result.detail(), "the refusal names the pull request"));
    }

    @Test
    @DisplayName("posts a comment on an issue")
    void postsAComment() {
        int issue = number();
        String commentId = String.valueOf(number());
        String text = word() + " " + word();
        on("GET", repository() + "/issues/" + issue, json(200, "{\"number\":" + issue + ",\"title\":\"x\","
                + "\"state\":\"open\",\"html_url\":\"https://forgejo.example/i/" + issue + "\"}"));
        on("POST", repository() + "/issues/" + issue + "/comments",
                json(201, "{\"id\":" + commentId + ",\"body\":\"" + text + "\"}"));

        Result<String> result = client.issueComment(issue, text);

        assertAll("the comment",
                () -> assertTrue(result.isOk(), "the comment post succeeds"),
                () -> assertEquals(commentId, result.value(), "the comment id is returned"),
                () -> assertEquals(Optional.of(text), Json.string(body(1), "body"), "the comment body is sent"));
    }

    @Test
    @DisplayName("posts no comment when the number names a pull request")
    void postsNoCommentOnAPullRequest() {
        int index = number();
        on("GET", repository() + "/issues/" + index,
                json(200, "{\"number\":" + index + ",\"title\":\"x\",\"state\":\"open\",\"pull_request\":{}}"));

        Result<String> result = client.issueComment(index, word());

        assertAll("the guard",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "the comment is refused"),
                () -> assertEquals(1, routing.requests().size(), "no comment request is sent"));
    }

    @Test
    @DisplayName("reads a pull request with its branches, commits and state")
    void readsAPullRequest() {
        int index = number();
        String baseSha = commit();
        String headSha = commit();
        on("GET", repository() + "/pulls/" + index,
                json(200, pullRequestBody(index, "open", false, baseSha, headSha, baseSha, true, 3)));

        Result<ForgejoClient.PullRequestPayload> result = client.pullRequest(index);

        assertAll("the pull request",
                () -> assertTrue(result.isOk(), "the pull request read succeeds"),
                () -> assertEquals(PullRequest.State.OPEN, result.value().state(),
                        "the open state is mapped"),
                () -> assertFalse(result.value().title().isBlank(), "the pull-request title is read"),
                () -> assertEquals(owner, result.value().author(), "the author login is read"),
                () -> assertEquals("main", result.value().baseBranch(), "the base branch is read"),
                () -> assertEquals(baseSha, result.value().baseSha(), "the base commit is read"),
                () -> assertEquals("feature", result.value().headBranch(), "the head branch is read"),
                () -> assertEquals(headSha, result.value().headSha(), "the head commit is read"),
                () -> assertEquals(Optional.of(owner + "/" + name), result.value().headRepositoryName(),
                        "the head repository is read"),
                () -> assertEquals(Boolean.TRUE, result.value().mergeable(), "the mergeable flag is read"),
                () -> assertEquals(baseSha, result.value().mergeBase(), "the merge base is read"),
                () -> assertFalse(result.value().merged(), "an open pull request is not merged"),
                () -> assertEquals(Integer.valueOf(3), result.value().changedFiles(),
                        "the changed-file count is read"));
    }

    @Test
    @DisplayName("reads a merged pull request as merged")
    void readsAMergedPullRequest() {
        int index = number();
        String baseSha = commit();
        String body = pullRequestBody(index, "closed", true, baseSha, commit(), baseSha, true, 1);
        String mergeCommit = Json.string(Json.parseOrNull(body).orElseThrow(), "merge_commit_sha").orElseThrow();
        on("GET", repository() + "/pulls/" + index, json(200, body));

        Result<ForgejoClient.PullRequestPayload> result = client.pullRequest(index);

        assertAll("the merged pull request",
                () -> assertEquals(PullRequest.State.MERGED, result.value().state(),
                        "a closed merged pull request is merged"),
                () -> assertEquals(Optional.of(mergeCommit), result.value().mergeCommit(),
                        "the merge commit is read"));
    }

    @Test
    @DisplayName("reads a closed pull request as closed")
    void readsAClosedPullRequest() {
        int index = number();
        String baseSha = commit();
        on("GET", repository() + "/pulls/" + index,
                json(200, pullRequestBody(index, "closed", false, baseSha, commit(), baseSha, true, 1)));

        Result<ForgejoClient.PullRequestPayload> result = client.pullRequest(index);

        assertEquals(PullRequest.State.CLOSED, result.value().state(),
                "a closed unmerged pull request is closed");
    }

    @Test
    @DisplayName("reports the merge state as pending when Forgejo computed none")
    void reportsPendingMergeState() {
        int index = number();
        String baseSha = commit();
        on("GET", repository() + "/pulls/" + index,
                json(200, "{\"number\":" + index + ",\"title\":\"" + word() + "\",\"body\":\"\",\"state\":\"open\","
                        + "\"user\":{\"login\":\"" + word() + "\"},\"base\":{\"ref\":\"main\",\"sha\":\"" + baseSha
                        + "\"},\"head\":{\"ref\":\"feature\",\"sha\":\"" + commit() + "\"},\"merged\":false}"));

        Result<ForgejoClient.PullRequestPayload> result = client.pullRequest(index);

        assertAll("the pending merge state",
                () -> assertTrue(result.isOk(), "a pending merge state is no failure"),
                () -> assertEquals(Optional.empty(), Optional.ofNullable(result.value().mergeable()),
                        "the mergeable flag is absent"),
                () -> assertEquals(Optional.empty(), Optional.ofNullable(result.value().mergeBase()),
                        "the merge base is absent"));
    }

    @Test
    @DisplayName("refuses a pull-request answer without a required member")
    void refusesAnIncompletePullRequest() {
        int index = number();
        on("GET", repository() + "/pulls/" + index, json(200, "{\"number\":" + index + ",\"title\":\"x\"}"));

        Result<ForgejoClient.PullRequestPayload> result = client.pullRequest(index);

        assertAll("the incomplete answer",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(), "an incomplete answer fails"),
                () -> assertTrue(result.detail().contains("state"), "the detail names the missing member"));
    }

    @Test
    @DisplayName("refuses an issue answer without a required member")
    void refusesAnIncompleteIssue() {
        int issue = number();
        on("GET", repository() + "/issues/" + issue, json(200, "{\"number\":" + issue + ",\"body\":\"x\"}"));

        Result<Issue> result = client.issue(issue);

        assertAll("the incomplete issue",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(), "an incomplete issue fails"),
                () -> assertTrue(result.detail().contains("title"), "the detail names the missing member"));
    }

    @Test
    @DisplayName("pages the changed files until a short page")
    void pagesTheChangedFiles() {
        int index = number();
        var first = new ArrayList<String>();
        for (int i = 0; i < PAGE_SIZE; i++) {
            first.add("a/" + i);
        }
        on("GET", repository() + "/pulls/" + index + "/files?limit=" + PAGE_SIZE + "&page=1",
                json(200, entries(first)));
        on("GET", repository() + "/pulls/" + index + "/files?limit=" + PAGE_SIZE + "&page=2",
                json(200, entries(List.of("b/1", "b/2"))));

        Result<ForgejoClient.FilesRead> result = client.pullRequestFiles(index);

        assertAll("the changed files",
                () -> assertTrue(result.isOk(), "the file listing succeeds"),
                () -> assertEquals(PAGE_SIZE + 2, result.value().paths().size(), "both changed-file pages are read"),
                () -> assertFalse(result.value().pageCap(), "a short page ends the read"),
                () -> assertEquals(2, routing.requests().size(), "the short page ends the read"));
    }

    @Test
    @DisplayName("reports the page cap when every page is full")
    void reportsThePageCap() {
        int index = number();
        var full = new ArrayList<String>();
        for (int i = 0; i < PAGE_SIZE; i++) {
            full.add("a/" + i);
        }
        for (int page = 1; page <= ForgejoClient.MAX_PAGES; page++) {
            routing.on("GET", repository() + "/pulls/" + index + "/files?limit=" + PAGE_SIZE + "&page=" + page,
                    request -> json(200, entries(full)));
        }

        Result<ForgejoClient.FilesRead> result = client.pullRequestFiles(index);

        assertAll("the page cap",
                () -> assertTrue(result.isOk(), "the listing still answers"),
                () -> assertTrue(result.value().pageCap(), "a full page at the cap is reported"),
                () -> assertEquals(ForgejoClient.MAX_PAGES, routing.requests().size(), "the read stops at the cap"));
    }

    @Test
    @DisplayName("refuses a changed-file page that is not a JSON array")
    void refusesAChangedFilePage() {
        int index = number();
        on("GET", repository() + "/pulls/" + index + "/files?limit=" + PAGE_SIZE + "&page=1",
                json(200, "{\"files\":[]}"));

        Result<ForgejoClient.FilesRead> result = client.pullRequestFiles(index);

        assertEquals(Result.Outcome.FAILED, result.outcome(), "a page that is no array fails");
    }

    @Test
    @DisplayName("reads the repository with the credential's permissions")
    void readsTheRepository() {
        on("GET", repository(), json(200, "{\"full_name\":\"" + owner + "/" + name + "\","
                + "\"permissions\":{\"admin\":false,\"pull\":true,\"push\":true}}"));

        Result<ForgejoClient.RepositoryView> result = client.repository();

        assertAll("the repository",
                () -> assertTrue(result.isOk(), "the repository read succeeds"),
                () -> assertEquals(owner + "/" + name, result.value().fullName(), "the full name is read"),
                () -> assertTrue(result.value().permission().push(), "the push permission is read"),
                () -> assertFalse(result.value().permission().admin(), "the admin permission is read"));
    }

    @Test
    @DisplayName("refuses a repository value that is not one owner and name")
    void refusesAMalformedRepository() {
        var thrown = assertThrows(IllegalArgumentException.class,
                () -> new ForgejoClient(http, "owner/name/extra"),
                "a path of three segments is refused");

        assertEquals("a Forgejo repository is one owner/name pair", thrown.getMessage(),
                "a path of three segments is refused");
    }

    @Test
    @DisplayName("refuses a failed identity read")
    void refusesAFailedIdentityRead() {
        on("GET", USER, json(401, "{\"message\":\"token is required\"}"));

        assertEquals(Result.Outcome.AUTH_FAILED, client.user().outcome(), "a refused credential is auth failed");
    }

    @Test
    @DisplayName("refuses an identity without an id or a login")
    void refusesAnIdentityWithoutIdOrLogin() {
        on("GET", USER, json(200, "{\"login\":\"someone\"}"));

        assertEquals(Result.Outcome.FAILED, client.user().outcome(), "an answer without an id fails");
    }

    @Test
    @DisplayName("reports a missing issue as not found")
    void reportsAMissingIssueAsNotFound() {
        int issue = number();
        on("GET", repository() + "/issues/" + issue, json(404, "{\"message\":\"Not Found\"}"));

        assertEquals(Result.Outcome.NOT_FOUND, client.issue(issue).outcome(), "a missing issue is not found");
    }

    @Test
    @DisplayName("refuses an issue answer that is not JSON")
    void refusesANonJsonIssue() {
        int issue = number();
        on("GET", repository() + "/issues/" + issue, json(200, "<html>maintenance</html>"));

        assertEquals(Result.Outcome.FAILED, client.issue(issue).outcome(), "a body that is no JSON fails");
    }

    @Test
    @DisplayName("refuses an issue answer without a URL")
    void refusesAnIssueWithoutAnUrl() {
        int issue = number();
        on("GET", repository() + "/issues/" + issue,
                json(200, "{\"title\":\"x\",\"state\":\"open\"}"));

        assertEquals(Result.Outcome.FAILED, client.issue(issue).outcome(), "an answer without a URL fails");
    }

    @Test
    @DisplayName("refuses a failed comment post")
    void refusesAFailedCommentPost() {
        int issue = number();
        on("GET", repository() + "/issues/" + issue, json(200, "{\"number\":" + issue + ",\"title\":\"x\","
                + "\"state\":\"open\",\"html_url\":\"https://forgejo.example/i/" + issue + "\"}"));
        on("POST", repository() + "/issues/" + issue + "/comments",
                json(403, "{\"message\":\"user is not permitted\"}"));

        assertEquals(Result.Outcome.PERMISSION_DENIED, client.issueComment(issue, word()).outcome(),
                "a refused post is a permission denial");
    }

    @Test
    @DisplayName("reports a missing pull request as not found")
    void reportsAMissingPullRequestAsNotFound() {
        int index = number();
        on("GET", repository() + "/pulls/" + index, json(404, "{\"message\":\"Not Found\"}"));

        assertEquals(Result.Outcome.NOT_FOUND, client.pullRequest(index).outcome(),
                "a missing pull request is not found");
    }

    @Test
    @DisplayName("reads a pull request without a head repository")
    void readsAPullRequestWithoutAHeadRepository() {
        int index = number();
        String baseSha = commit();
        on("GET", repository() + "/pulls/" + index, json(200, "{\"number\":" + index + ",\"title\":\"x\","
                + "\"state\":\"open\",\"user\":{\"login\":\"" + owner + "\"},\"base\":{\"ref\":\"main\",\"sha\":\""
                + baseSha + "\"},\"head\":{\"ref\":\"f\",\"sha\":\"" + commit() + "\"},\"merged\":false}"));

        Result<ForgejoClient.PullRequestPayload> result = client.pullRequest(index);

        assertEquals(Optional.empty(), result.value().headRepositoryName(),
                "an answer without a head repository reports none");
    }

    @Test
    @DisplayName("refuses a pull request of an unknown state")
    void refusesAnUnknownState() {
        int index = number();
        String baseSha = commit();
        on("GET", repository() + "/pulls/" + index, json(200, "{\"number\":" + index + ",\"title\":\"x\","
                + "\"state\":\"draft\",\"user\":{\"login\":\"x\"},\"base\":{\"ref\":\"main\",\"sha\":\"" + baseSha
                + "\"},\"head\":{\"ref\":\"f\",\"sha\":\"" + commit() + "\"},\"merged\":false}"));

        assertEquals(Result.Outcome.FAILED, client.pullRequest(index).outcome(),
                "a state outside the contract fails");
    }

    @Test
    @DisplayName("refuses a failed changed-file page")
    void refusesAFailedChangedFilePage() {
        int index = number();
        on("GET", repository() + "/pulls/" + index + "/files?limit=" + PAGE_SIZE + "&page=1",
                json(403, "{\"message\":\"forbidden\"}"));

        assertEquals(Result.Outcome.PERMISSION_DENIED, client.pullRequestFiles(index).outcome(),
                "a refused page is a permission denial");
    }

    @Test
    @DisplayName("refuses a changed-file entry without a name")
    void refusesAChangedFileEntryWithoutAName() {
        int index = number();
        on("GET", repository() + "/pulls/" + index + "/files?limit=" + PAGE_SIZE + "&page=1", json(200, "[{}]"));

        assertEquals(Result.Outcome.FAILED, client.pullRequestFiles(index).outcome(),
                "an entry without a file name fails");
    }

    @Test
    @DisplayName("refuses a failed repository read")
    void refusesAFailedRepositoryRead() {
        on("GET", repository(), json(403, "{\"message\":\"forbidden\"}"));

        assertEquals(Result.Outcome.PERMISSION_DENIED, client.repository().outcome(),
                "a refused repository read is a permission denial");
    }

    @Test
    @DisplayName("refuses a repository answer without a full name")
    void refusesARepositoryWithoutAFullName() {
        on("GET", repository(), json(200, "{\"name\":\"" + name + "\"}"));

        assertEquals(Result.Outcome.FAILED, client.repository().outcome(),
                "an answer without a full name fails");
    }

    @Test
    @DisplayName("refuses a repository value without an owner or a name")
    void refusesARepositoryWithoutBothSegments() {
        assertAll("the malformed paths",
                () -> assertThrows(IllegalArgumentException.class, () -> new ForgejoClient(http, "noslash"),
                        "a path without a slash is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new ForgejoClient(http, "owner/"),
                        "a path without a name is refused"));
    }

    @Test
    @DisplayName("refuses a repository operation on the identity-only client")
    void refusesARepositoryOperationWithoutARepository() {
        var identityOnly = new ForgejoClient(http);

        var thrown = assertThrows(IllegalStateException.class, () -> identityOnly.issue(1),
                "an identity-only client addresses no repository");

        assertAll("the absent repository",
                () -> assertEquals("the client addresses no repository", thrown.getMessage(),
                        "the refusal names the absent repository"),
                () -> assertThrows(IllegalStateException.class, identityOnly::repository,
                        "the repository read refuses the identity-only client too"));
    }

    @Test
    @DisplayName("refuses a pull-request answer without the merged flag")
    void refusesAPullRequestWithoutTheMergedFlag() {
        int index = number();
        on("GET", repository() + "/pulls/" + index, json(200, "{\"number\":" + index + ",\"title\":\"x\","
                + "\"state\":\"open\",\"user\":{\"login\":\"x\"},\"base\":{\"ref\":\"main\",\"sha\":\"" + commit()
                + "\"},\"head\":{\"ref\":\"f\",\"sha\":\"" + commit() + "\"}}"));

        Result<ForgejoClient.PullRequestPayload> result = client.pullRequest(index);

        assertAll("the missing flag",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(), "a response without merged fails"),
                () -> assertTrue(result.detail().contains("merged"), "the detail names the merged flag"));
    }

    @Test
    @DisplayName("reads a pull request without a changed-file count")
    void readsAPullRequestWithoutAChangedFileCount() {
        int index = number();
        on("GET", repository() + "/pulls/" + index, json(200, "{\"number\":" + index + ",\"title\":\"x\","
                + "\"state\":\"open\",\"user\":{\"login\":\"x\"},\"base\":{\"ref\":\"main\",\"sha\":\"" + commit()
                + "\"},\"head\":{\"ref\":\"f\",\"sha\":\"" + commit() + "\"},\"merged\":false}"));

        Result<ForgejoClient.PullRequestPayload> result = client.pullRequest(index);

        assertAll("the absent count",
                () -> assertTrue(result.isOk(), "an absent count is no failure"),
                () -> assertEquals(Optional.empty(), Optional.ofNullable(result.value().changedFiles()),
                        "an absent count reports none"));
    }

    /** @return the recorded pull-request answer of one state, of this test's repository and credential */
    private String pullRequestBody(int index, String state, boolean merged, String baseSha, String headSha,
            String mergeBase, boolean mergeable, int changedFiles) {
        return "{\"number\":" + index + ",\"title\":\"" + word() + "\",\"body\":\"\",\"state\":\"" + state
                + "\",\"user\":{\"login\":\"" + owner + "\"},\"base\":{\"ref\":\"main\",\"sha\":\"" + baseSha
                + "\"},\"head\":{\"ref\":\"feature\",\"sha\":\"" + headSha + "\",\"repo\":{\"full_name\":\""
                + owner + "/" + name + "\"}},\"mergeable\":" + mergeable + ",\"merge_base\":\"" + mergeBase
                + "\",\"merged\":" + merged + ",\"merge_commit_sha\":\""
                + (merged ? commit() : "") + "\",\"changed_files\":" + changedFiles
                + ",\"allow_maintainer_edit\":false}";
    }

    /** @return a changed-file page of the given names */
    private static String entries(List<String> names) {
        var json = new StringBuilder("[");
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append("{\"filename\":\"").append(names.get(i)).append("\"}");
        }
        return json.append(']').toString();
    }
}
