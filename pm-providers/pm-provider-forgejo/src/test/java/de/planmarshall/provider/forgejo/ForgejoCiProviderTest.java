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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;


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
import de.planmarshall.provider.ci.CiProvider;
import de.planmarshall.provider.ci.GrantedTarget;
import de.planmarshall.provider.ci.Identity;
import de.planmarshall.provider.ci.Issue;
import de.planmarshall.provider.ci.IssueComment;
import de.planmarshall.provider.ci.IssueRef;
import de.planmarshall.provider.ci.MergeMethod;
import de.planmarshall.provider.ci.PullRequest;
import de.planmarshall.provider.ci.PullRequestCreation;
import de.planmarshall.provider.ci.PullRequestLookup;
import de.planmarshall.provider.ci.PullRequestObservation;
import de.planmarshall.provider.ci.PullRequestRef;
import de.planmarshall.provider.ci.RepositoryRef;
import de.planmarshall.provider.ci.TokenKind;
import de.planmarshall.provider.ci.UnsupportedOperation;
import de.planmarshall.provider.ci.testing.generators.PullRequestObservationRows;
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
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The Forgejo CI provider against a mock Forgejo API.
 * <p>
 * Contract literals, kept by design: the provider id {@code forgejo}, the web origin {@code https://codeberg.org} and
 * the other origin {@code https://forgejo.example} of the refusal tests; the {@code /api/v1} URL grammar; the JSON
 * member names of the recorded Forgejo answers; the {@code Bearer} scheme; the status codes; the web anchor
 * {@code #issuecomment-}; Forgejo's state names; the {@code auto_merge} member of the Gitea lineage. The owner, the
 * repository name, the numbers, the commits, the title and the body are generated.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("ForgejoCiProvider")
class ForgejoCiProviderTest {

    /** The provider id (contract: the CI provider id of Forgejo). */
    private static final String FORGE = ForgejoCiProvider.PROVIDER_ID;
    /** The forge origin the provider is bound to (contract: Codeberg's web origin). */
    private static final String ORIGIN = "https://codeberg.org";
    /** Another origin of the same forge (contract: a self-hosted Forgejo host). */
    private static final String OTHER_ORIGIN = "https://forgejo.example";
    /** The credential value (contract: a bearer token). */
    private static final String TOKEN = "forgejo-token";
    /** The provider guide whose operation table declares the unsupported markers. */
    private static final Path GUIDE = Path.of("../pm-provider-ci/doc/developer/provider-ci.adoc");

    /** The answers that carry generated data, keyed by method and target, and the requests seen. */
    private final Routing routing = new Routing();
    private String base;
    private String owner;
    private String name;
    private HttpClient http;
    private RepositoryRef repository;
    private ForgejoCiProvider provider;

    /** Records every request and answers it with the response primed for its method and target. */
    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/api/v1", HttpMethodMapper.GET, HttpMethodMapper.POST);
    }

    @BeforeEach
    void start(URIBuilder uriBuilder) {
        URI root = uriBuilder.build();
        base = root.getScheme() + "://" + root.getHost() + ":" + root.getPort() + "/";
        owner = word();
        name = word();
        repository = new RepositoryRef(FORGE, ORIGIN, owner, name);
        http = new HttpClient(HttpGenerators.endpointAt(URI.create(base + "api/v1")).next(),
                () -> Optional.of(TOKEN), Map.of());
        provider = new ForgejoCiProvider(ORIGIN, http);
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

    /** @return the API path of a repository on the mock server */
    private static String repositoryPath(String owner, String name) {
        return "/api/v1/repos/" + owner + "/" + name;
    }

    private String pullRequestPath(int index) {
        return repositoryPath(owner, name) + "/pulls/" + index;
    }

    private String filesPath(int index) {
        return pullRequestPath(index) + "/files?limit=" + ForgejoClient.PAGE_SIZE + "&page=1";
    }

    /** @return the recorded user answer of one login */
    private static String user(String id, String login) {
        return "{\"id\":" + id + ",\"login\":\"" + login + "\"}";
    }

    /** @return the recorded repository answer of the test's repository */
    private String repositoryBody(boolean push) {
        return "{\"full_name\":\"" + owner + "/" + name + "\",\"permissions\":{\"admin\":false,\"pull\":true,"
                + "\"push\":" + push + "}}";
    }

    /** @return one recorded pull-request answer */
    private String pullRequestBody(int index, String state, boolean merged, String baseBranch, String baseSha,
            String headSha, String mergeBase, boolean mergeable, String author, String headRepository) {
        String merge = merged ? ",\"merge_commit_sha\":\"" + commit() + "\"" : "";
        return "{\"number\":" + index + ",\"title\":\"" + word() + "\",\"body\":\"\",\"state\":\"" + state
                + "\",\"user\":{\"login\":\"" + author + "\"},\"base\":{\"ref\":\"" + baseBranch + "\",\"sha\":\""
                + baseSha + "\"},\"head\":{\"ref\":\"feature\",\"sha\":\"" + headSha + "\",\"repo\":{\"full_name\":\""
                + headRepository + "\",\"permissions\":{\"push\":false}}},\"mergeable\":" + mergeable
                + (mergeBase == null ? "" : ",\"merge_base\":\"" + mergeBase + "\"")
                + ",\"merged\":" + merged + merge + ",\"changed_files\":0,\"allow_maintainer_edit\":false}";
    }

    /** @return an empty changed-file page */
    private static MockResponse noFiles() {
        return json(200, "[]");
    }

    /** @return a changed-file page of the given names */
    private static String fileEntries(List<String> names) {
        var json = new StringBuilder("[");
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append("{\"filename\":\"").append(names.get(i)).append("\"}");
        }
        return json.append(']').toString();
    }

    @Test
    @DisplayName("ci.whoami reads the credential and the token kind")
    void readsTheIdentity() {
        String id = String.valueOf(number());
        String login = word();
        on("GET", "/api/v1/user", json(200, user(id, login)));
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        Result<Identity> result = provider.whoami(repository);

        assertAll("the identity",
                () -> assertTrue(result.isOk(), "the identity read succeeds"),
                () -> assertEquals(login, result.value().login(), "the credential login is read"),
                () -> assertEquals(id, result.value().userId(), "the credential user id is read"),
                () -> assertEquals(TokenKind.FORGEJO_ACCESS_TOKEN, result.value().tokenKind(),
                        "the token kind is the Forgejo one"),
                () -> assertNull(result.value().operatorLogin(), "a Forgejo identity has no operator login"),
                () -> assertEquals("true", result.value().permissions().get("push"),
                        "the push permission is read"),
                () -> assertEquals(List.of(), result.value().scopes(), "a Forgejo token reports no scopes"));
    }

    @Test
    @DisplayName("ci.whoami without a repository reports empty permissions")
    void readsTheIdentityWithoutARepository() {
        on("GET", "/api/v1/user", json(200, user(String.valueOf(number()), word())));

        Result<Identity> result = provider.whoami(null);

        assertAll("the identity without a repository",
                () -> assertTrue(result.isOk(), "the identity read succeeds"),
                () -> assertEquals(Map.of(), result.value().permissions(), "no repository names no permission"),
                () -> assertEquals(1, routing.requests().size(), "only the user is read"));
    }

    @Test
    @DisplayName("ci.issue-view reads an issue")
    void readsAnIssue() {
        int issue = number();
        String title = word();
        on("GET", repositoryPath(owner, name) + "/issues/" + issue,
                json(200, "{\"number\":" + issue + ",\"title\":\"" + title + "\",\"body\":\"\",\"state\":\"open\","
                        + "\"html_url\":\"https://codeberg.org/" + owner + "/" + name + "/issues/" + issue + "\"}"));

        Result<Issue> result = provider.issueView(new IssueRef(repository, issue));

        assertAll("the issue",
                () -> assertTrue(result.isOk(), "the issue read succeeds"),
                () -> assertEquals(title, result.value().title(), "the issue title is read"),
                () -> assertEquals("open", result.value().state(), "the issue state is read"));
    }

    @Test
    @DisplayName("ci.issue-view refuses an issue on another origin")
    void refusesAnIssueOnAnotherOrigin() {
        var other = new RepositoryRef(FORGE, OTHER_ORIGIN, owner, name);

        Result<Issue> result = provider.issueView(new IssueRef(other, number()));

        assertAll("the refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "another origin is refused"),
                () -> assertEquals(0, routing.requests().size(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("ci.issue-view refuses an issue of another forge")
    void refusesAnIssueOfAnotherForge() {
        var other = new RepositoryRef("github", ORIGIN, owner, name);

        Result<Issue> result = provider.issueView(new IssueRef(other, number()));

        assertAll("the refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "another forge is refused"),
                () -> assertEquals("the repository is on the forge github", result.detail(),
                        "the refusal names the forge"));
    }

    @Test
    @DisplayName("ci.issue-comment posts a comment and returns its URL")
    void postsAComment() {
        int issue = number();
        String commentId = String.valueOf(number());
        on("GET", repositoryPath(owner, name) + "/issues/" + issue,
                json(200, "{\"number\":" + issue + ",\"title\":\"x\",\"state\":\"open\","
                        + "\"html_url\":\"https://codeberg.org/i/" + issue + "\"}"));
        on("POST", repositoryPath(owner, name) + "/issues/" + issue + "/comments",
                json(201, "{\"id\":" + commentId + "}"));

        Result<IssueComment> result = provider.issueComment(new IssueRef(repository, issue), word());

        assertAll("the comment",
                () -> assertTrue(result.isOk(), "the comment post succeeds"),
                () -> assertEquals(commentId, result.value().id(), "the comment id is returned"),
                () -> assertEquals(ORIGIN + "/" + owner + "/" + name + "/issues/" + issue + "#issuecomment-"
                        + commentId, result.value().url(), "the comment URL is the issue's web URL"));
    }

    @Test
    @DisplayName("ci.issue-comment refuses a blank body")
    void refusesABlankComment() {
        Result<IssueComment> result = provider.issueComment(new IssueRef(repository, number()), " ");

        assertAll("the refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "a blank body is refused"),
                () -> assertEquals(0, routing.requests().size(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("ci.pr-view reads the pull request with its changed paths")
    void readsThePullRequest() {
        int index = number();
        String baseSha = commit();
        String baseBranch = word();
        on("GET", pullRequestPath(index), json(200, pullRequestBody(index, "open", false, baseBranch, baseSha,
                commit(), baseSha, true, owner, owner + "/" + name)));
        on("GET", filesPath(index),
                json(200, "[{\"filename\":\"a/One.java\"},{\"filename\":\"b/Two.java\"}]"));
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertAll("the pull request",
                () -> assertTrue(result.isOk(), "the pull request read succeeds"),
                () -> assertEquals(PullRequest.State.OPEN, result.value().state(), "the forge state is mapped"),
                () -> assertEquals(owner, result.value().author(), "the pull-request author is read"),
                () -> assertEquals(baseBranch, result.value().baseBranch(), "the base branch is read"),
                () -> assertEquals(List.of("a/One.java", "b/Two.java"), result.value().changedPaths(),
                        "the changed paths are read"),
                () -> assertEquals(PullRequest.PathCompleteness.COMPLETE, result.value().pathCompleteness(),
                        "the changed paths are complete"),
                () -> assertEquals(Optional.of(repository), result.value().headRepository(),
                        "the head repository is the addressed one"),
                () -> assertTrue(result.value().headWritable(), "the push permission makes the head writable"));
    }

    @Test
    @DisplayName("ci.pr-view reports a fork's head as not writable without the maintainer edit")
    void readsAFork() {
        int index = number();
        String fork = word() + "/" + word();
        on("GET", pullRequestPath(index), json(200, pullRequestBody(index, "open", false, "main", commit(), commit(),
                commit(), true, owner, fork)));
        on("GET", filesPath(index), noFiles());
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertAll("the fork",
                () -> assertTrue(result.isOk(), "the fork read succeeds"),
                () -> assertTrue(result.value().headRepository().isPresent(), "the fork is named as the head"),
                () -> assertFalse(result.value().headWritable(), "a fork is not writable without the edit right"));
    }

    @ParameterizedTest(name = "changed_files {0}")
    @ValueSource(strings = {"", ",\"changed_files\":\"1\"", ",\"changed_files\":null"})
    @DisplayName("ci.pr-view reports a provider result cap when the forge states no count of the changed files")
    // the member is Forgejo's wire format: absent, a string and null are no count
    void reportsAProviderResultCapWithoutACount(String member) {
        int index = number();
        String body = pullRequestBody(index, "open", false, "main", commit(), commit(), commit(), true, owner,
                owner + "/" + name).replace(",\"changed_files\":0", member);
        on("GET", pullRequestPath(index), json(200, body));
        on("GET", filesPath(index), json(200, "[{\"filename\":\"a/One.java\"}]"));
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertEquals(PullRequest.PathCompleteness.PROVIDER_RESULT_CAP, result.value().pathCompleteness(),
                "a list without a count is not whole");
    }

    @Test
    @DisplayName("ci.pr-view reports a provider result cap when the forge lists fewer paths")
    void reportsAProviderResultCap() {
        int index = number();
        String body = pullRequestBody(index, "open", false, "main", commit(), commit(), commit(), true, owner,
                owner + "/" + name).replace("\"changed_files\":0", "\"changed_files\":5");
        on("GET", pullRequestPath(index), json(200, body));
        on("GET", filesPath(index), json(200, "[{\"filename\":\"a/One.java\"}]"));
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertEquals(PullRequest.PathCompleteness.PROVIDER_RESULT_CAP, result.value().pathCompleteness(),
                "fewer paths than the change is a provider cap");
    }

    @Test
    @DisplayName("ci.pr-view refuses a pull request without an author")
    void refusesAPullRequestWithoutAnAuthor() {
        int index = number();
        on("GET", pullRequestPath(index), json(200, "{\"number\":" + index + ",\"title\":\"x\",\"state\":\"open\","
                + "\"base\":{\"ref\":\"main\",\"sha\":\"" + commit() + "\"},\"head\":{\"ref\":\"f\",\"sha\":\""
                + commit() + "\"},\"merged\":false}"));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertAll("the missing author",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(), "a response without an author fails"),
                () -> assertTrue(result.detail().contains("author"), "the detail names the author"));
    }

    @Test
    @DisplayName("ci.pr-observe maps behind to true, false and the pending null")
    void mapsBehind() {
        int behind = number();
        int current = behind + 1;
        int pending = behind + 2;
        String baseSha = commit();
        on("GET", pullRequestPath(behind), json(200, pullRequestBody(behind, "open", false, "main", baseSha,
                commit(), commit(), true, owner, owner + "/" + name)));
        on("GET", pullRequestPath(current), json(200, pullRequestBody(current, "open", false, "main", baseSha,
                commit(), baseSha, true, owner, owner + "/" + name)));
        on("GET", pullRequestPath(pending), json(200, "{\"number\":" + pending + ",\"title\":\"x\",\"body\":\"\","
                + "\"state\":\"open\",\"user\":{\"login\":\"" + owner + "\"},\"base\":{\"ref\":\"main\",\"sha\":\""
                + baseSha + "\"},\"head\":{\"ref\":\"f\",\"sha\":\"" + commit() + "\"},\"merged\":false}"));

        Result<PullRequestObservation> behindRead = provider.prObserve(new PullRequestRef(repository, behind));
        Result<PullRequestObservation> currentRead = provider.prObserve(new PullRequestRef(repository, current));
        Result<PullRequestObservation> pendingRead = provider.prObserve(new PullRequestRef(repository, pending));

        assertAll("behind",
                () -> assertEquals(Boolean.TRUE, behindRead.value().behind(), "another merge base is behind"),
                () -> assertEquals(Boolean.FALSE, currentRead.value().behind(), "the base head is not behind"),
                () -> assertNull(pendingRead.value().behind(), "a pending merge base reports none"));
    }

    @ParameterizedTest(name = "{0} is {2}")
    @CsvSource({"open,false,OPEN", "closed,false,CLOSED", "closed,true,MERGED"})
    @DisplayName("ci.pr-observe maps every state")
    void mapsEveryState(String state, boolean merged, PullRequest.State expected) {
        int index = number();
        on("GET", pullRequestPath(index), json(200, pullRequestBody(index, state, merged, "main", commit(), commit(),
                commit(), true, owner, owner + "/" + name)));

        Result<PullRequestObservation> result = provider.prObserve(new PullRequestRef(repository, index));

        assertEquals(expected, result.value().prState(), "the forge's state is mapped");
    }

    @Test
    @DisplayName("ci.pr-observe reads the forge's own base branch and the merge commit")
    void readsBaseBranchAndMergeCommit() {
        int index = number();
        String body = pullRequestBody(index, "closed", true, "release", commit(), commit(), commit(), true, owner,
                owner + "/" + name);
        String mergeCommit = Json.string(Json.parseOrNull(body).orElseThrow(), "merge_commit_sha").orElseThrow();
        on("GET", pullRequestPath(index), json(200, body));

        Result<PullRequestObservation> result = provider.prObserve(new PullRequestRef(repository, index));

        assertAll("the observation",
                () -> assertEquals("release", result.value().baseBranch(), "the forge's base branch is read"),
                () -> assertEquals(Optional.of(mergeCommit), result.value().mergeCommit(),
                        "the merge commit is read"),
                () -> assertEquals(PullRequestObservation.QueueState.NOT_QUEUED, result.value().queueState(),
                        "Forgejo has no merge queue"),
                () -> assertNull(result.value().mergeQueueRequired(), "Forgejo requires no merge queue"));
    }

    @Test
    @DisplayName("ci.pr-observe leaves the queue state for an auto-merge, whose schedule stays unobservable")
    void reportsAutoMergeAsUnobservable() {
        int index = number();
        String body = pullRequestBody(index, "open", false, "main", commit(), commit(), commit(), true, owner,
                owner + "/" + name).replace(",\"merged\":false",
                ",\"auto_merge\":{\"do\":\"merge\"},\"merged\":false");
        on("GET", pullRequestPath(index), json(200, body));

        Result<PullRequestObservation> result = provider.prObserve(new PullRequestRef(repository, index));

        assertAll("the auto-merge",
                () -> assertEquals(PullRequestObservation.QueueState.NOT_QUEUED, result.value().queueState(),
                        "an auto-merge leaves the queue state"),
                () -> assertNull(result.value().mergeQueueRequired(), "an auto-merge requires no queue"));
    }

    @Test
    @DisplayName("ci.pr-view reports a fork with direct push permission as writable")
    void reportsAForkWithDirectPush() {
        int index = number();
        String fork = word() + "/" + word();
        String body = pullRequestBody(index, "open", false, "main", commit(), commit(), commit(), true, owner, fork)
                .replace("\"permissions\":{\"push\":false}", "\"permissions\":{\"push\":true}");
        on("GET", pullRequestPath(index), json(200, body));
        on("GET", filesPath(index), noFiles());
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(false)));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertAll("the direct push",
                () -> assertEquals(Optional.of(fork), result.value().headRepository().map(
                        ref -> ref.ownerOrPath() + "/" + ref.name()), "the fork is the head"),
                () -> assertTrue(result.value().headWritable(), "a pushable fork is writable without the base"));
    }

    @Test
    @DisplayName("ci.pr-view recognises the repository itself in another case")
    void reportsASameRepositoryInAnotherCase() {
        int index = number();
        String otherCase = owner.toUpperCase(Locale.ROOT) + "/" + name.toUpperCase(Locale.ROOT);
        on("GET", pullRequestPath(index), json(200, pullRequestBody(index, "open", false, "main", commit(), commit(),
                commit(), true, owner, otherCase)));
        on("GET", filesPath(index), noFiles());
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertTrue(result.value().headWritable(), "the forge's spelling is the same repository");
    }

    @Test
    @DisplayName("ci.pr-observe reports an absent base commit as pending behind")
    void reportsAnAbsentBaseCommitAsPendingBehind() {
        int index = number();
        String mergeBase = commit();
        on("GET", pullRequestPath(index), json(200, "{\"number\":" + index + ",\"title\":\"x\",\"body\":\"\","
                + "\"state\":\"closed\",\"user\":{\"login\":\"" + owner + "\"},\"base\":{\"ref\":\"main\",\"sha\":\"\"},"
                + "\"head\":{\"ref\":\"f\",\"sha\":\"" + commit() + "\"},\"mergeable\":true,\"merge_base\":\""
                + mergeBase + "\",\"merged\":false}"));

        Result<PullRequestObservation> result = provider.prObserve(new PullRequestRef(repository, index));

        assertAll("the absent base commit",
                () -> assertTrue(result.isOk(), "a closed pull request with a deleted base is observed"),
                () -> assertNull(result.value().behind(), "an absent base commit leaves behind unknown"));
    }

    @Test
    @DisplayName("ci.pr-view follows the listing's total without an X-HasMore header")
    void followsTheTotalWithoutTheHasMoreHeader() {
        int index = number();
        var first = new ArrayList<String>();
        for (int i = 0; i < 50; i++) {
            first.add("a/" + i);
        }
        on("GET", pullRequestPath(index), json(200, pullRequestBody(index, "open", false, "main", commit(), commit(),
                commit(), true, owner, owner + "/" + name)));
        routing.on("GET", pullRequestPath(index) + "/files?limit=" + ForgejoClient.PAGE_SIZE + "&page=1",
                request -> Routing.response(200, fileEntries(first), Map.of("X-Total-Count", "51")));
        on("GET", pullRequestPath(index) + "/files?limit=" + ForgejoClient.PAGE_SIZE + "&page=2",
                json(200, fileEntries(List.of("b/50"))));
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertAll("the total-driven listing",
                () -> assertEquals(51, result.value().changedPaths().size(), "the total asks for the second page"),
                () -> assertEquals(PullRequest.PathCompleteness.COMPLETE, result.value().pathCompleteness(),
                        "the listing reaches the reported total"));
    }

    @Test
    @DisplayName("ci.pr-view follows the listing's total across the forge's page cap")
    void followsTheListingTotalAcrossThePageCap() {
        int index = number();
        var first = new ArrayList<String>();
        for (int i = 0; i < 50; i++) {
            first.add("a/" + i);
        }
        on("GET", pullRequestPath(index), json(200, pullRequestBody(index, "open", false, "main", commit(), commit(),
                commit(), true, owner, owner + "/" + name)));
        routing.on("GET", pullRequestPath(index) + "/files?limit=" + ForgejoClient.PAGE_SIZE + "&page=1",
                request -> Routing.response(200, fileEntries(first),
                        Map.of("X-HasMore", "true", "X-Total-Count", "51")));
        on("GET", pullRequestPath(index) + "/files?limit=" + ForgejoClient.PAGE_SIZE + "&page=2",
                Routing.response(200, fileEntries(List.of("b/50")), Map.of("X-HasMore", "false")));
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertAll("the paged listing",
                () -> assertEquals(51, result.value().changedPaths().size(),
                        "both changed-file pages are read"),
                () -> assertEquals(PullRequest.PathCompleteness.COMPLETE, result.value().pathCompleteness(),
                        "the listing's total ends the read"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {".github/workflows/build.yml", "sub/CLAUDE.md"})
    @DisplayName("ci.pr-view names a renamed file with its new and its old path, and counts it as one file")
    void readsBothPathsOfARename(String oldPath) {
        int index = number();
        on("GET", pullRequestPath(index), json(200, pullRequestBody(index, "open", false, "main", commit(), commit(),
                commit(), true, owner, owner + "/" + name)));
        // filename, previous_filename and status are the members Forgejo answers a renamed file with
        routing.on("GET", filesPath(index), request -> Routing.response(200, """
                [{"filename":"docs/moved.txt","previous_filename":"%s","status":"renamed"}]""".formatted(oldPath),
                Map.of("X-Total-Count", "2")));
        routing.on("GET", pullRequestPath(index) + "/files?limit=" + ForgejoClient.PAGE_SIZE + "&page=2",
                request -> Routing.response(200, fileEntries(List.of("src/Main.java")), Map.of("X-Total-Count", "2")));
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        PullRequest read = provider.prView(new PullRequestRef(repository, index)).value();

        assertAll("the renamed file",
                () -> assertEquals(List.of("docs/moved.txt", oldPath, "src/Main.java"), read.changedPaths(),
                        "the second path ends no paging"),
                () -> assertEquals(PullRequest.PathCompleteness.COMPLETE, read.pathCompleteness(),
                        "two of two files are the whole list"));
    }

    @Test
    @DisplayName("ci.pr-view never takes a second path of a rename for a file the forge did not list")
    void renameHidesNoMissingFile() {
        int index = number();
        on("GET", pullRequestPath(index), json(200, pullRequestBody(index, "open", false, "main", commit(), commit(),
                commit(), true, owner, owner + "/" + name)));
        routing.on("GET", filesPath(index), request -> Routing.response(200,
                "[{\"filename\":\"docs/moved.txt\",\"previous_filename\":\"a.txt\",\"status\":\"renamed\"}]",
                Map.of("X-HasMore", "false", "X-Total-Count", "2")));
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        PullRequest read = provider.prView(new PullRequestRef(repository, index)).value();

        assertEquals(PullRequest.PathCompleteness.PROVIDER_RESULT_CAP, read.pathCompleteness(),
                "one of two files is no whole list");
    }

    @Test
    @DisplayName("ci.pr-view never takes a list with a rename that names no old path for the whole one")
    void renameWithoutOldPath() {
        int index = number();
        on("GET", pullRequestPath(index), json(200, pullRequestBody(index, "open", false, "main", commit(), commit(),
                commit(), true, owner, owner + "/" + name)));
        // A Gitea before 1.22 marks the rename and leaves previous_filename out
        on("GET", filesPath(index), Routing.response(200,
                "[{\"filename\":\"docs/moved.txt\",\"status\":\"renamed\"}]", Map.of("X-Total-Count", "1")));
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        PullRequest read = provider.prView(new PullRequestRef(repository, index)).value();

        assertEquals(PullRequest.PathCompleteness.PROVIDER_RESULT_CAP, read.pathCompleteness(),
                "the old path is missing from the list");
    }

    @Test
    @DisplayName("ci.pr-view keeps a whitespace-only file name")
    void keepsAWhitespaceFileName() {
        int index = number();
        on("GET", pullRequestPath(index), json(200, pullRequestBody(index, "open", false, "main", commit(), commit(),
                commit(), true, owner, owner + "/" + name)));
        on("GET", filesPath(index), json(200, "[{\"filename\":\" \"}]"));
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertEquals(List.of(" "), result.value().changedPaths(), "a file named one space is kept");
    }

    @Test
    @DisplayName("ci.pr-observe re-reads the forge on every call")
    void rereadsOnEveryCall() {
        int index = number();
        String first = commit();
        String second = commit();
        on("GET", pullRequestPath(index), json(200, pullRequestBody(index, "open", false, "main", commit(), first,
                commit(), true, owner, owner + "/" + name)));
        on("GET", pullRequestPath(index), json(200, pullRequestBody(index, "open", false, "main", commit(), second,
                commit(), true, owner, owner + "/" + name)));

        var firstRead = provider.prObserve(new PullRequestRef(repository, index));
        var secondRead = provider.prObserve(new PullRequestRef(repository, index));

        assertAll("the re-read",
                () -> assertEquals(2, routing.requests().size(), "each call reads the forge again"),
                () -> assertEquals(first, firstRead.value().headSha(), "the first call reads the first answer"),
                () -> assertEquals(second, secondRead.value().headSha(),
                        "the second call reads the fresh answer"));
    }

    @Test
    @DisplayName("ci.pr-observe refuses a response without a required member")
    void refusesAnIncompleteObservation() {
        int index = number();
        on("GET", pullRequestPath(index), json(200, "{\"number\":" + index + ",\"title\":\"x\","
                + "\"state\":\"open\",\"user\":{\"login\":\"x\"}}"));

        Result<PullRequestObservation> result = provider.prObserve(new PullRequestRef(repository, index));

        assertEquals(Result.Outcome.FAILED, result.outcome(), "an incomplete observation fails");
    }

    @Test
    @DisplayName("ci.pr-observe refuses a pull request on another origin")
    void refusesAnObservationOnAnotherOrigin() {
        var other = new RepositoryRef(FORGE, OTHER_ORIGIN, owner, name);

        Result<PullRequestObservation> result = provider.prObserve(new PullRequestRef(other, number()));

        assertAll("the refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "another origin is refused"),
                () -> assertEquals(0, routing.requests().size(), "the refusal sends no request"));
    }

    /** @return the rows of the shared observation table, as the parameter source of the walk */
    static Stream<PullRequestObservationRows.Row> observationRows() {
        return PullRequestObservationRows.rows().stream();
    }

    @ParameterizedTest(name = "{0}")
    @DisplayName("ci.pr-observe and ci.pr-view walk a row of the shared observation table")
    @MethodSource("observationRows")
    void walksTheSharedObservationTable(PullRequestObservationRows.Row row) {
        int index = number();
        String baseSha = commit();
        String mergeBase = row.behind() == null ? null
                : row.behind() ? commit() : baseSha;
        boolean merged = row.prState() == PullRequest.State.MERGED;
        String state = row.prState() == PullRequest.State.OPEN ? "open" : "closed";
        String body = pullRequestBody(index, state, merged, row.baseBranch(), baseSha, row.headSha(), mergeBase,
                row.behind() != null, row.author(), owner + "/" + name);
        if (row.mergeCommitSha() != null) {
            body = body.replaceFirst("\"merge_commit_sha\":\"[^\"]*\"",
                    "\"merge_commit_sha\":\"" + row.mergeCommitSha() + "\"");
        }
        on("GET", pullRequestPath(index), json(200, body));
        on("GET", pullRequestPath(index), json(200, body));
        on("GET", filesPath(index), noFiles());
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));
        var subject = provider;
        Instant before = Instant.now();

        var observation = subject.prObserve(new PullRequestRef(repository, index)).value();
        var pullRequest = subject.prView(new PullRequestRef(repository, index)).value();

        Instant after = Instant.now();
        assertAll("the row " + row.name(),
                () -> assertEquals(row.prState(), observation.prState(), "the row's state is observed"),
                () -> assertEquals(row.baseBranch(), observation.baseBranch(), "the row's base is observed"),
                () -> assertEquals(row.behind(), observation.behind(), "the row's behind value is observed"),
                () -> assertEquals(Optional.ofNullable(row.mergeCommitSha()), observation.mergeCommit(),
                        "the row's merge commit is observed"),
                () -> assertEquals(row.headSha(), observation.headSha(), "the row's head commit is observed"),
                () -> assertFalse(observation.observedAt().isBefore(before), "the read is stamped after it began"),
                () -> assertFalse(observation.observedAt().isAfter(after), "the read is stamped before it ended"),
                () -> assertEquals(row.author(), pullRequest.author(), "the row's author is read by the view"),
                () -> assertEquals(PullRequestObservation.QueueState.NOT_QUEUED, observation.queueState(),
                        "Forgejo has no merge queue, so no row is queued"),
                () -> assertNull(observation.mergeQueueRequired(), "Forgejo requires no merge queue"));
    }

    @Test
    @DisplayName("ci.pr-create reads only the open pull requests and sends state=open")
    void createReadsOnlyOpenPullRequests() {
        int created = number();
        String url = "https://codeberg.org/" + owner + "/" + name + "/pulls/" + created;
        String otherRow = "{\"number\":" + number() + ",\"state\":\"open\",\"merged\":false,"
                + "\"head\":{\"ref\":\"other\",\"repo\":{\"full_name\":\"" + owner + "/" + name + "\"}}}";
        for (int page = 1; page <= ForgejoClient.MAX_LIST_PAGES; page++) {
            on("GET", "/api/v1/repos/" + owner + "/" + name + "/pulls?state=all&limit=50&page=" + page,
                    Routing.response(200, "[" + otherRow + "]", Map.of("X-HasMore", "true")));
        }
        on("GET", "/api/v1/repos/" + owner + "/" + name + "/pulls?state=open&limit=50&page=1",
                json(200, "[" + otherRow + "]"));
        on("POST", "/api/v1/repos/" + owner + "/" + name + "/pulls",
                json(201, "{\"number\":" + created + ",\"html_url\":\"" + url + "\"}"));

        Result<PullRequestCreation.Created> result = provider.createPullRequest(new PullRequestCreation(repository,
                "feature", "main", "a title", "", false));

        var requests = routing.requests();
        assertAll("the open pull-request read",
                () -> assertTrue(result.isOk(), "the pull request is created"),
                () -> assertEquals(created, result.value().reference().number(), "the new number is returned"),
                () -> assertEquals("/api/v1/repos/" + owner + "/" + name + "/pulls?state=open&limit=50&page=1",
                        requests.getFirst().getTarget(), "the duplicate rule reads only open pull requests"),
                () -> assertEquals("POST", requests.getLast().getMethod(), "the creation follows the lookup"));
    }

    @Test
    @DisplayName("ci.pr-find still reads every state")
    void findReadsEveryState() {
        String row = "{\"number\":" + number() + ",\"state\":\"open\",\"merged\":false,"
                + "\"head\":{\"ref\":\"feature\",\"repo\":{\"full_name\":\"" + owner + "/" + name + "\"}}}";
        on("GET", "/api/v1/repos/" + owner + "/" + name + "/pulls?state=all&limit=50&page=1", json(200, "[" + row + "]"));

        Result<PullRequestLookup> result = provider.findPullRequests(repository, "feature",
                null);

        assertAll("the find read",
                () -> assertTrue(result.isOk(), "the find read succeeds"),
                () -> assertEquals("/api/v1/repos/" + owner + "/" + name + "/pulls?state=all&limit=50&page=1",
                        routing.requests().getFirst().getTarget(), "the find reads every state"));
    }

    @Test
    @DisplayName("ci.pr-view refuses a pull request on another origin")
    void refusesAPullRequestViewOnAnotherOrigin() {
        var other = new RepositoryRef(FORGE, OTHER_ORIGIN, owner, name);

        Result<PullRequest> result = provider.prView(new PullRequestRef(other, number()));

        assertAll("the refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "another origin is refused"),
                () -> assertEquals(0, routing.requests().size(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("ci.pr-view reports a failed file listing as a failure")
    void reportsAFileListingFailure() {
        int index = number();
        on("GET", pullRequestPath(index), json(200, pullRequestBody(index, "open", false, "main", commit(), commit(),
                commit(), true, owner, owner + "/" + name)));
        on("GET", filesPath(index), json(404, "{\"message\":\"Not Found\"}"));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertAll("the file listing",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(), "a 404 after the read is a failure"),
                () -> assertTrue(result.detail().contains("file listing"), "the detail names the file listing"));
    }

    @Test
    @DisplayName("ci.pr-view reports a failed repository read as a failure")
    void reportsARepositoryFailure() {
        int index = number();
        on("GET", pullRequestPath(index), json(200, pullRequestBody(index, "open", false, "main", commit(), commit(),
                commit(), true, owner, owner + "/" + name)));
        on("GET", filesPath(index), noFiles());
        on("GET", repositoryPath(owner, name), json(404, "{\"message\":\"Not Found\"}"));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertAll("the repository read",
                () -> assertEquals(Result.Outcome.FAILED, result.outcome(), "a 404 after the read is a failure"),
                () -> assertTrue(result.detail().contains("repository"), "the detail names the repository"));
    }

    @Test
    @DisplayName("ci.pr-view reports a pull request without a head repository")
    void reportsAHeadlessPullRequest() {
        int index = number();
        String baseSha = commit();
        on("GET", pullRequestPath(index), json(200, "{\"number\":" + index + ",\"title\":\"x\",\"state\":\"open\","
                + "\"user\":{\"login\":\"" + owner + "\"},\"base\":{\"ref\":\"main\",\"sha\":\"" + baseSha
                + "\"},\"head\":{\"ref\":\"f\",\"sha\":\"" + commit() + "\"},\"merged\":false}"));
        on("GET", filesPath(index), noFiles());
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertAll("the absent head",
                () -> assertTrue(result.isOk(), "the pull request read succeeds"),
                () -> assertEquals(Optional.empty(), result.value().headRepository(),
                        "an answer without a head repository reports none"),
                () -> assertFalse(result.value().headWritable(), "an absent head is not writable"));
    }

    @Test
    @DisplayName("ci.pr-view reports a fork with the maintainer edit as writable")
    void reportsAForkWithTheMaintainerEdit() {
        int index = number();
        String fork = word() + "/" + word();
        String body = pullRequestBody(index, "open", false, "main", commit(), commit(), commit(), true, owner, fork)
                .replace("\"allow_maintainer_edit\":false", "\"allow_maintainer_edit\":true");
        on("GET", pullRequestPath(index), json(200, body));
        on("GET", filesPath(index), noFiles());
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertAll("the maintainer edit",
                () -> assertEquals(Optional.of(fork), result.value().headRepository().map(
                        ref -> ref.ownerOrPath() + "/" + ref.name()), "the fork is the head"),
                () -> assertTrue(result.value().headWritable(), "the maintainer edit makes the fork writable"));
    }

    @Test
    @DisplayName("ci.pr-view reports a same-repository head without push as not writable")
    void reportsASameRepositoryWithoutPush() {
        int index = number();
        on("GET", pullRequestPath(index), json(200, pullRequestBody(index, "open", false, "main", commit(), commit(),
                commit(), true, owner, owner + "/" + name)));
        on("GET", filesPath(index), noFiles());
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(false)));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertFalse(result.value().headWritable(), "a read-only credential cannot write the head");
    }

    @Test
    @DisplayName("ci.pr-view reports a head repository that is no repository path")
    void reportsAHeadRepositoryThatIsNoPath() {
        int index = number();
        String body = pullRequestBody(index, "open", false, "main", commit(), commit(), commit(), true, owner,
                "noslash").replace("\"allow_maintainer_edit\":false", "\"allow_maintainer_edit\":true");
        on("GET", pullRequestPath(index), json(200, body));
        on("GET", filesPath(index), noFiles());
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertAll("the invalid head",
                () -> assertTrue(result.isOk(), "the pull request read succeeds"),
                () -> assertEquals(Optional.empty(), result.value().headRepository(),
                        "a value that is no owner/name pair is no repository"),
                () -> assertFalse(result.value().headWritable(), "an unreadable head is not writable"));
    }

    @Test
    @DisplayName("ci.pr-view reports a head repository with a refused name")
    void reportsAHeadRepositoryWithARefusedName() {
        int index = number();
        String body = pullRequestBody(index, "open", false, "main", commit(), commit(), commit(), true, owner,
                "owner/..").replace("\"allow_maintainer_edit\":false", "\"allow_maintainer_edit\":true");
        on("GET", pullRequestPath(index), json(200, body));
        on("GET", filesPath(index), noFiles());
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertAll("the refused name",
                () -> assertEquals(Optional.empty(), result.value().headRepository(),
                        "a refused repository name is no repository"),
                () -> assertFalse(result.value().headWritable(), "an unreadable head is never writable"));
    }

    @Test
    @DisplayName("ci.pr-view reports the page cap of the file listing")
    void reportsTheFileListingPageCap() {
        int index = number();
        var full = new ArrayList<String>();
        for (int i = 0; i < ForgejoClient.PAGE_SIZE; i++) {
            full.add("a/" + i);
        }
        on("GET", pullRequestPath(index), json(200, pullRequestBody(index, "open", false, "main", commit(), commit(),
                commit(), true, owner, owner + "/" + name).replace("\"changed_files\":0",
                "\"changed_files\":" + (ForgejoClient.PAGE_SIZE * ForgejoClient.MAX_PAGES))));
        for (int page = 1; page <= ForgejoClient.MAX_PAGES; page++) {
            routing.on("GET", pullRequestPath(index) + "/files?limit=" + ForgejoClient.PAGE_SIZE + "&page=" + page,
                    request -> json(200, fileEntries(full)));
        }
        on("GET", repositoryPath(owner, name), json(200, repositoryBody(true)));

        Result<PullRequest> result = provider.prView(new PullRequestRef(repository, index));

        assertEquals(PullRequest.PathCompleteness.PAGE_CAP, result.value().pathCompleteness(),
                "a full page at the cap is a page cap");
    }

    @Test
    @DisplayName("ci.issue-comment refuses a comment on another origin")
    void refusesACommentOnAnotherOrigin() {
        var other = new RepositoryRef(FORGE, OTHER_ORIGIN, owner, name);

        Result<IssueComment> result = provider.issueComment(new IssueRef(other, number()), word());

        assertAll("the refusal",
                () -> assertEquals(Result.Outcome.REJECTED, result.outcome(), "another origin is refused"),
                () -> assertEquals(0, routing.requests().size(), "the refusal sends no request"));
    }

    @Test
    @DisplayName("ci.whoami reports a refused credential")
    void reportsARefusedCredential() {
        on("GET", "/api/v1/user", json(401, "{\"message\":\"token is required\"}"));

        assertEquals(Result.Outcome.AUTH_FAILED, provider.whoami(repository).outcome(),
                "a refused credential is auth failed");
    }

    @Test
    @DisplayName("ci.whoami reports a refused repository read")
    void reportsARefusedPermissionRead() {
        on("GET", "/api/v1/user", json(200, user(String.valueOf(number()), word())));
        on("GET", repositoryPath(owner, name), json(403, "{\"message\":\"forbidden\"}"));

        assertEquals(Result.Outcome.PERMISSION_DENIED, provider.whoami(repository).outcome(),
                "a refused repository read is a permission denial");
    }

    @Test
    @DisplayName("the operations Forgejo cannot perform answer the closed unsupported value")
    void everyUnimplementedOperationIsUnsupported() {
        Set<String> implemented = Set.of("id", "whoami", "issueView", "issueComment", "prView", "prObserve",
                "merge", "enqueue", "queueMembership", "checks", "createPullRequest", "editPullRequestBody",
                "findPullRequests", "closePullRequest", "orgRepos", "repoFile", "labels");
        Set<String> expectedUnsupported = guideUnsupportedMethods();
        var unimplemented = new TreeSet<String>();
        var unsupported = new TreeSet<String>();
        for (Method method : CiProvider.class.getMethods()) {
            if (!Modifier.isAbstract(method.getModifiers()) || implemented.contains(method.getName())) {
                continue;
            }
            unimplemented.add(method.getName());
            if (UnsupportedOperation.isUnsupported(invoke(method))) {
                unsupported.add(method.getName());
            }
        }

        assertAll("the unsupported answers",
                () -> assertFalse(expectedUnsupported.isEmpty(),
                        "the guide marks the Forgejo unsupported operations"),
                () -> assertEquals(expectedUnsupported, unimplemented,
                        "only the guide-marked operations are unimplemented"),
                () -> assertEquals(unimplemented, unsupported, "every unimplemented operation is unsupported"));
    }

    private static Set<String> guideUnsupportedMethods() {
        try {
            var lines = Files.readAllLines(GUIDE);
            var methods = new TreeSet<String>();
            for (var index = 0; index < lines.size(); index++) {
                var line = lines.get(index).strip();
                if (!Pattern.matches("\\|`ci\\.[a-z][a-z0-9-]*`", line) || index + 2 >= lines.size()) {
                    continue;
                }
                var owner = lines.get(index + 2).strip();
                if (!owner.toLowerCase(Locale.ROOT).contains("unsupported: forgejo")) {
                    continue;
                }
                var matcher = Pattern.compile("CiProvider#([A-Za-z][A-Za-z0-9]*)\\s*\\(").matcher(owner);
                while (matcher.find()) {
                    methods.add(matcher.group(1));
                }
            }
            return methods;
        } catch (IOException exception) {
            throw new UncheckedIOException("the guarded guide cannot be read: " + GUIDE, exception);
        }
    }

    /**
     * @param method an abstract operation of the interface other than the implemented ones
     * @return its answer on the provider
     */
    private Result<?> invoke(Method method) {
        Object[] arguments = Arrays.stream(method.getParameterTypes()).map(this::argument).toArray();
        try {
            return (Result<?>) method.invoke(provider, arguments);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("the operation " + method.getName() + " cannot be invoked", exception);
        }
    }

    /**
     * @param type a parameter type of an operation
     * @return a value of that type the operation accepts
     */
    private Object argument(Class<?> type) {
        if (type == RepositoryRef.class) {
            return repository;
        }
        if (type == IssueRef.class) {
            return new IssueRef(repository, 1);
        }
        if (type == PullRequestRef.class) {
            return new PullRequestRef(repository, 1);
        }
        if (type == GrantedTarget.class) {
            return GrantedTarget.organisation("acme");
        }
        if (type == PullRequestCreation.class) {
            return new PullRequestCreation(repository, "head", "base", "title", "", false);
        }
        if (type == MergeMethod.class) {
            return MergeMethod.MERGE;
        }
        if (type == String.class) {
            return "text";
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class) {
            return 0;
        }
        throw new IllegalArgumentException("the test has no argument for " + type.getName());
    }
}
