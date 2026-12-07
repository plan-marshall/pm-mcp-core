/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.http;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.net.URI;
import java.util.Map;
import java.util.Optional;


import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.mockresponse.MockResponseConfig;
import de.planmarshall.provider.http.testing.generators.HttpGenerators;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The absent case of the response components this conversion changed, driven through the production mapper that reads
 * them off the wire: a response without an {@code ETag} or a {@code Link} header carries neither, and the body and the
 * status are read as they arrive.
 * <p>
 * The header names, the status code and the configured body and path are the HTTP contract; the token is generated.
 *
 * @since 0.1
 */
@EnableMockWebServer
@EnableGeneratorController
@DisplayName("HttpClient: an absent response component")
class AbsenceContractsTest {

    /** The body the declared response answers with (contract: the fixture of this test). */
    private static final String BODY = "absent-body";

    /** The path the declared response answers (contract: the fixture of this test). */
    private static final String PATH = "/untagged";

    private HttpClient client;

    @BeforeEach
    void start(URIBuilder uriBuilder) {
        var root = uriBuilder.build();
        var base = URI.create(root.getScheme() + "://" + root.getHost() + ":" + root.getPort() + "/");
        client = new HttpClient(HttpGenerators.endpointAt(base).next(),
                () -> Optional.of(Generators.letterStrings(8, 24).next()), Map.of());
    }

    @AfterEach
    void stop() {
        client.close();
    }

    @Test
    @DisplayName("a non-ok result without a value or reset keeps both null")
    void resultWithoutValue() {
        var result = new Result<String>(Result.Outcome.NOT_FOUND, null, true, null, "missing");

        assertAll(
                () -> assertNull(result.value(), "a non-ok result carries no value"),
                () -> assertNull(result.resetAt(), "a non-rate-limited result has no reset"));
    }

    @Test
    @MockResponseConfig(path = PATH, method = HttpMethodMapper.GET, status = 200, stringContent = BODY,
            headers = "Content-Type=text/plain")
    @DisplayName("a response without an ETag or a Link header keeps both absent and reads its body")
    void responseWithoutOptionalParts() {
        var response = client.get(PATH);

        assertAll(
                () -> assertNull(response.etag(), "an absent ETag is null, not empty"),
                () -> assertNull(response.next(), "an absent next link is null, not empty"),
                () -> assertNull(response.resetAt(), "a response without a limit has no reset"),
                () -> assertEquals(BODY, response.body(), "the body is read as it arrives"),
                () -> assertEquals(200, response.status(), "the status is read as it arrives"));
    }
}
