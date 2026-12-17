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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.provider.ci.MergeMethod;
import de.planmarshall.provider.http.Json;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The {@code gh api}/{@code gh pr}/{@code gh run} argument vectors.
 * <p>
 * Contract literals, kept by design: the {@code gh} words and flags, the GitHub REST paths, the GraphQL documents'
 * member names and the JSON member names of the request payloads; the host, owner, repository, numbers, branches,
 * commits and texts are generated.
 */
@EnableGeneratorController
@DisplayName("GhCommands")
class GhCommandsTest {

    private String host;
    private String owner;
    private String repository;
    private int number;
    private String sha;
    private GhCommands gh;

    @BeforeEach
    void start() {
        host = CoreGenerators.lowerCaseWords(3, 10).next() + "." + CoreGenerators.lowerCaseWords(3, 10).next();
        owner = CoreGenerators.lowerCaseWords(3, 10).next();
        repository = CoreGenerators.lowerCaseWords(3, 10).next();
        number = Generators.integers(1, 100_000).next();
        sha = Generators.strings("0123456789abcdef", 40, 40).next();
        gh = new GhCommands(host, owner + "/" + repository);
    }

    private String slug() {
        return host + "/" + owner + "/" + repository;
    }

    private List<String> api(String... tail) {
        var all = new ArrayList<>(List.of("gh", "api", "--hostname", host));
        all.addAll(List.of(tail));
        return all;
    }

    @Test
    @DisplayName("merges with the head bound by --match-head-commit and the strategy flag")
    void mergesWithHeadBound() {
        var invocation = gh.merge(number, sha, MergeMethod.SQUASH);

        assertAll("the merge vector",
                () -> assertEquals(List.of("gh", "pr", "merge", Integer.toString(number), "--repo", slug(),
                                "--squash", "--match-head-commit", sha), invocation.argv(),
                        "the merge vector carries the strategy and the head bind"),
                () -> assertNull(invocation.stdin(), "the merge carries no stdin payload"));
    }

    @Test
    @DisplayName("every merge method carries its own strategy flag on merge and enqueue")
    void everyMergeMethodCarriesItsStrategyFlag() {
        Map<MergeMethod, String> flags = Map.of(MergeMethod.MERGE, "--merge", MergeMethod.SQUASH, "--squash",
                MergeMethod.REBASE, "--rebase");

        assertAll("the merge strategies",
                () -> flags.forEach((method, flag) -> assertAll("the strategy " + method,
                        () -> assertTrue(gh.merge(number, sha, method).argv().contains(flag),
                                "the merge vector carries the strategy flag"),
                        () -> assertTrue(gh.enqueue(number, sha, method).argv().contains(flag),
                                "the enqueue vector carries the strategy flag"))));
    }

    @Test
    @DisplayName("enqueues with auto-merge, the strategy flag and the head bind")
    void enqueuesWithHeadBound() {
        var invocation = gh.enqueue(number, sha, MergeMethod.MERGE);

        assertEquals(List.of("gh", "pr", "merge", Integer.toString(number), "--repo", slug(), "--auto", "--merge",
                        "--match-head-commit", sha), invocation.argv(),
                "the enqueue vector carries auto, strategy and head bind");
    }

    @Test
    @DisplayName("reads the review threads over the GraphQL api with host, cursor and balanced braces")
    void readsReviewThreads() {
        var invocation = gh.reviewThreads(number);
        String query = invocation.argv().stream().filter(argument -> argument.startsWith("query=")).findFirst()
                .orElseThrow();
        long opening = query.chars().filter(character -> character == '{').count();
        long closing = query.chars().filter(character -> character == '}').count();

        assertAll("the review-thread read",
                () -> assertEquals("gh", invocation.argv().getFirst(), "the vector starts with gh"),
                () -> assertEquals("graphql", invocation.argv().get(2), "the read uses the GraphQL api"),
                () -> assertTrue(invocation.argv().contains(host), "the read carries the configured host"),
                () -> assertTrue(invocation.argv().contains("--hostname"), "the read names the host flag"),
                () -> assertTrue(query.contains("$endCursor"), "the query declares the pagination cursor"),
                () -> assertTrue(query.contains("pageInfo{hasNextPage endCursor}"), "the query reads the page info"),
                () -> assertEquals(2, query.split("pageInfo", -1).length - 1,
                        "the query reads the page info on comments too"),
                () -> assertEquals(opening, closing, "the query braces are balanced"),
                () -> assertTrue(invocation.argv().contains("owner=" + owner), "the owner variable is bound"),
                () -> assertTrue(invocation.argv().contains("name=" + repository), "the name variable is bound"),
                () -> assertTrue(invocation.argv().contains("number=" + number), "the number variable is bound"));
    }

    @Test
    @DisplayName("replies to and resolves a review thread with the payload on stdin")
    void repliesAndResolves() {
        String thread = CoreGenerators.lowerCaseWords(4, 12).next();
        String body = CoreGenerators.lowerCaseWords(4, 12).next();
        var reply = gh.reply(number, thread, body);
        var resolve = gh.resolve(number, thread);

        assertAll("the thread mutations",
                () -> assertEquals(List.of("gh", "api", "graphql", "--hostname", host, "--method", "POST",
                        "--input", "-"), reply.argv(), "the reply vector streams the GraphQL payload to the host"),
                () -> assertTrue(reply.stdin() != null && reply.stdin().contains(thread),
                        "the reply payload names the thread"),
                () -> assertEquals(List.of("gh", "api", "graphql", "--hostname", host, "--method", "POST",
                                "--input", "-"), resolve.argv(),
                        "the resolve vector streams the GraphQL payload to the host"),
                () -> assertTrue(resolve.stdin() != null && resolve.stdin().contains(thread),
                        "the resolve payload names the thread"));
    }

    @Test
    @DisplayName("reads a job trace and the token identity over the REST api")
    void readsJobTraceAndIdentity() {
        long jobId = Generators.longs(1, 100_000).next();

        assertAll("the read vectors",
                () -> assertEquals(api("repos/" + owner + "/" + repository + "/actions/jobs/" + jobId + "/logs"),
                        gh.jobTrace(jobId).argv(), "the job trace reads the job log resource"),
                () -> assertEquals(api("user"), gh.tokenIdentity().argv(), "the identity reads the user resource"));
    }

    @Test
    @DisplayName("creates a pull request with the body on stdin")
    void createsPullRequest() {
        String source = "feature/" + CoreGenerators.lowerCaseWords(3, 8).next();
        String target = "main";
        String title = CoreGenerators.lowerCaseWords(3, 8).next();
        String body = CoreGenerators.lowerCaseWords(3, 8).next();

        var draft = gh.createPullRequest(source, target, title, body, true);
        var ready = gh.createPullRequest(source, target, title, body, false);

        assertAll("the creation vectors",
                () -> assertEquals(body, draft.stdin(), "the body travels on stdin"),
                () -> assertTrue(draft.argv().contains("--draft"), "a draft carries the draft flag"),
                () -> assertFalse(ready.argv().contains("--draft"), "a ready pull request carries no draft flag"),
                () -> assertTrue(draft.argv().contains("--body-file"),
                        "the body is read from the stdin marker"));
    }

    @Test
    @DisplayName("views and lists pull requests with the observation fields and the head filter")
    void viewsAndListsPullRequests() {
        var view = gh.prView(number);
        var own = gh.prList("feature/x", null);
        var fork = gh.prList("feature/x", "fork-owner");

        assertAll("the view and list vectors",
                () -> assertTrue(view.argv().contains("--json"), "the view names the observation fields"),
                () -> assertTrue(view.argv().getLast().contains("mergeStateStatus"),
                        "the view carries the merge state field"),
                () -> assertFalse(view.argv().getLast().contains("isInMergeQueue"),
                        "the view carries no unsupported json field"),
                () -> assertTrue(own.argv().contains("feature/x"), "the list filters by head branch"),
                () -> assertTrue(own.argv().contains("--limit"), "the list carries its row bound"),
                () -> assertTrue(own.argv().getLast().contains("headRepositoryOwner"),
                        "the list returns the head owner for the caller's filter"),
                () -> assertTrue(fork.argv().contains("feature/x"), "a fork head lists by branch alone"),
                () -> assertFalse(fork.argv().contains("fork-owner:feature/x"),
                        "the unsupported owner:branch filter is never emitted"));
    }

    @Test
    @DisplayName("closes a pull request with a comment and cancels a run")
    void closesAndCancels() {
        long runId = Generators.longs(1, 100_000).next();
        String comment = "closing the plan";
        var close = gh.prClose(number, comment);
        var cancel = gh.runCancel(runId);

        assertAll("the close and cancel vectors",
                () -> assertEquals(List.of("gh", "pr", "close", Integer.toString(number), "--repo", slug(),
                        "--comment", comment), close.argv(), "the close carries its comment"),
                () -> assertEquals(List.of("gh", "run", "cancel", Long.toString(runId), "--repo", slug()),
                        cancel.argv(), "the cancel names the run"));
    }

    @Test
    @DisplayName("reads the checks and the code-scanning resources")
    void readsChecksAndCodeScanning() {
        long alert = Generators.longs(1, 100_000).next();
        String ref = "refs/heads/main";

        assertAll("the read vectors",
                () -> assertTrue(gh.checkRead(sha).argv().contains("repos/" + owner + "/" + repository
                                + "/commits/" + sha + "/check-runs?per_page=100"),
                        "the check read names the commit check runs"),
                () -> assertTrue(gh.codeScanningAlerts(ref).argv().contains(
                                "repos/" + owner + "/" + repository
                                        + "/code-scanning/alerts?state=open&ref=refs%2Fheads%2Fmain"),
                        "the alert read names the state and ref"),
                () -> assertTrue(gh.codeScanningAlertInstances(alert).argv().contains(
                                "repos/" + owner + "/" + repository + "/code-scanning/alerts/" + alert
                                        + "/instances?per_page=100"),
                        "the instance read names the alert"),
                () -> assertTrue(gh.codeScanningAnalyses(ref, "CodeQL").argv().contains(
                                "repos/" + owner + "/" + repository
                                        + "/code-scanning/analyses?ref=refs%2Fheads%2Fmain&tool_name=CodeQL"),
                        "the analysis read names the ref and tool"));
    }

    @Test
    @DisplayName("refuses option-like values, a path-like repository and an overlong value")
    void refusesInvalidValues() {
        String longTitle = Generators.strings("abcdefghij", 5000, 5000).next();

        assertAll("the refusals",
                () -> assertThrows(IllegalArgumentException.class, () -> new GhCommands(host, "a/b/c"),
                        "a repository with extra segments is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new GhCommands(host, "-owner/repo"),
                        "a repository starting with dash is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> gh.merge(number, "-" + sha,
                        MergeMethod.MERGE), "a sha starting with dash is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> gh.prList("-branch", null),
                        "a branch starting with dash is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> gh.prList("feature", "-owner"),
                        "a head owner starting with dash is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> gh.createPullRequest("head", "base",
                        "-title", "", false), "a title starting with dash is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> gh.createPullRequest("head", "base",
                        longTitle, "", false), "an overlong title is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> gh.merge(0, sha, MergeMethod.MERGE),
                        "a non-positive number is refused"));
    }

    @Test
    @DisplayName("gives no CLI vector to a native-only operation")
    void givesNoCliVectorToNativeOnlyOperations() {
        Set<String> vectorNames = Arrays.stream(GhCommands.class.getDeclaredMethods())
                .filter(method -> !method.isSynthetic())
                .map(java.lang.reflect.Method::getName)
                .collect(Collectors.toSet());

        assertAll("the negative control",
                () -> assertFalse(vectorNames.contains("prObserve"), "prObserve is native-only"),
                () -> assertFalse(vectorNames.contains("issueView"), "issueView is native-only"),
                () -> assertFalse(vectorNames.contains("issueComment"), "issueComment is native-only"),
                () -> assertFalse(vectorNames.contains("orgRepos"), "orgRepos is native-only"));
    }

    @Test
    @DisplayName("writes the GraphQL reply payload as the JSON body")
    void writesGraphqlPayload() {
        String thread = CoreGenerators.lowerCaseWords(4, 12).next();
        var invocation = gh.reply(number, thread, "a reply");

        @SuppressWarnings("unchecked")
        Map<String, Object> payload = (Map<String, Object>) Json.parse(invocation.stdin()).orElseThrow();

        assertAll("the GraphQL payload",
                () -> assertTrue(payload.containsKey("query"), "the payload carries the query"),
                () -> assertTrue(payload.containsKey("variables"), "the payload carries the variables"));
    }
}
