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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.Optional;

import de.planmarshall.core.testing.routing.Routing;
import de.planmarshall.provider.github.GitHubClient.ReviewComment;
import de.planmarshall.provider.github.GitHubClient.ReviewThread;
import de.planmarshall.provider.http.HttpClient;
import de.planmarshall.provider.http.testing.generators.HttpGenerators;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The absent case of the review components this conversion changed, driven through the mapper that reads the GraphQL
 * answer: a comment whose author account was deleted carries no author, and a thread whose position is outdated or
 * file-level carries no line.
 * <p>
 * The member names and the {@code /graphql} target are GitHub's contract; the ids, the path and the body are generated.
 *
 * @since 0.1
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("GitHubClient: an absent review component")
class AbsenceContractsTest {

    /** The path the GraphQL answer is read from (contract: GitHub's GraphQL endpoint). */
    private static final String GRAPHQL = "/graphql";

    private final Routing routing = new Routing();
    private HttpClient http;
    private GitHubClient client;
    private String owner;
    private String repository;

    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/", HttpMethodMapper.GET, HttpMethodMapper.POST);
    }

    @BeforeEach
    void start(URIBuilder uriBuilder) {
        URI root = uriBuilder.build();
        var base = URI.create(root.getScheme() + "://" + root.getHost() + ":" + root.getPort() + "/");
        http = new HttpClient(HttpGenerators.endpointAt(base).next(),
                () -> Optional.of("ghs_" + Generators.letterStrings(8, 24).next()), InstallationTokens.HEADERS);
        client = new GitHubClient(http, GitHubClient.GRAPHQL_PATH);
        owner = Generators.letterStrings(4, 12).next();
        repository = Generators.letterStrings(4, 12).next();
    }

    @AfterEach
    void stop() {
        http.close();
    }

    @Test
    @DisplayName("a thread without comments carries none, read through the client")
    void threadWithoutComments() {
        var id = Generators.letterStrings(4, 12).next();
        routing.on("POST", GRAPHQL, Routing.json(200, emptyThread(id)));

        var result = client.reviewThreads(owner, repository, Generators.integers(1, 100_000).next());

        assertTrue(result.isOk(), "the empty thread read succeeds");
        var thread = result.value().getFirst();
        assertAll(
                () -> assertTrue(thread.comments().isEmpty(), "an empty thread carries no comments"),
                () -> assertTrue(thread.complete(), "the empty thread's page is complete"));
    }

    @Test
    @DisplayName("a deleted author and an outdated thread position are absent, not empty")
    void threadWithoutAnAuthorOrAPosition() {
        var id = Generators.letterStrings(4, 12).next();
        var path = Generators.letterStrings(4, 12).next() + "/" + Generators.letterStrings(4, 12).next();
        var body = Generators.letterStrings(4, 24).next();
        var login = Generators.letterStrings(4, 12).next();
        routing.on("POST", GRAPHQL, Routing.json(200, page(id, path, body, login)));

        var result = client.reviewThreads(owner, repository, Generators.integers(1, 100_000).next());

        assertTrue(result.isOk(), "the thread read succeeds");
        ReviewThread thread = result.value().getFirst();
        ReviewComment comment = thread.comments().getFirst();
        assertAll(
                () -> assertNull(thread.line(), "an outdated thread position has no line"),
                () -> assertNull(comment.author(), "a deleted author account has no login"),
                () -> assertEquals(1, thread.comments().size(), "the thread carries the one comment read"));
    }

    private static String emptyThread(String id) {
        return "{\"data\":{\"repository\":{\"pullRequest\":{\"reviewThreads\":{\"pageInfo\":{\"hasNextPage\":false,"
                + "\"endCursor\":null},\"nodes\":[{\"id\":\"" + id + "\",\"isResolved\":false,\"isOutdated\":false,"
                + "\"path\":\"file\",\"line\":1,\"comments\":{\"pageInfo\":{\"hasNextPage\":false},\"nodes\":[]}}]}}}}}";
    }

    private static String page(String id, String path, String body, String login) {
        return "{\"data\":{\"repository\":{\"pullRequest\":{\"reviewThreads\":{\"pageInfo\":{\"hasNextPage\":false,"
                + "\"endCursor\":null},\"nodes\":[{\"id\":\"" + id + "\",\"isResolved\":false,\"isOutdated\":true,"
                + "\"path\":\"" + path + "\",\"line\":null,\"originalLine\":12,\"startLine\":7,"
                + "\"comments\":{\"pageInfo\":{\"hasNextPage\":false},\"nodes\":[{\"id\":\"" + id + "\","
                + "\"databaseId\":1,\"author\":null,\"originalAuthor\":{\"login\":\"" + login + "\"},"
                + "\"body\":\"" + body + "\",\"createdAt\":\"2026-10-05T10:00:00Z\"}]}}]}}}}}";
    }
}
