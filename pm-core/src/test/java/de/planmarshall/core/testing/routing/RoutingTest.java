/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.routing;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import mockwebserver3.MockResponse;
import mockwebserver3.RecordedRequest;
import okhttp3.Headers;
import okhttp3.HttpUrl;
import okio.ByteString;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The shared routing helper: an answer primed for a method and target is served once, a branch decides from the
 * request, an unprimed target gets no answer, and every request is recorded. The requests are built by hand here,
 * because the routing itself is what this test names; the HTTP tests of the modules prove it end to end.
 */
@EnableGeneratorController
@DisplayName("Routing")
class RoutingTest {

    private static RecordedRequest request(String method, String target, String body) {
        var url = HttpUrl.get("http://localhost" + target);
        var payload = body.isEmpty() ? ByteString.EMPTY : ByteString.Companion.encodeUtf8(body);
        return new RecordedRequest(0, 0, null, List.of(), method, target, "HTTP/1.1", url,
                Headers.Companion.of(), payload, body.length(), List.of(), null);
    }

    /** @return a generated word, safe in a path and a JSON string */
    private static String word() {
        return Generators.letterStrings(4, 16).next().toLowerCase(Locale.ROOT);
    }

    /** @return the answer of the element for the given method, as the library dispatches it */
    private static Optional<MockResponse> handle(ModuleDispatcherElement dispatcher, HttpMethodMapper method,
            RecordedRequest request) {
        return switch (method) {
            case GET -> dispatcher.handleGet(request);
            case POST -> dispatcher.handlePost(request);
            case PUT -> dispatcher.handlePut(request);
            case DELETE -> dispatcher.handleDelete(request);
            default -> throw new IllegalArgumentException("the four answered methods only: " + method);
        };
    }

    @Test
    @DisplayName("serves a primed answer once, in the order primed, then leaves the target unanswered")
    void servesQueuedAnswersInOrder() {
        var routing = new Routing();
        var target = "/" + word();
        var first = Routing.json(200, "{}");
        var second = Routing.json(500, "{}");
        routing.on("GET", target, first);
        routing.on("GET", target, second);
        var dispatcher = routing.dispatcher("/", HttpMethodMapper.GET);

        var one = dispatcher.handleGet(request("GET", target, ""));
        var two = dispatcher.handleGet(request("GET", target, ""));
        var three = dispatcher.handleGet(request("GET", target, ""));

        assertAll("the queued answers",
                () -> assertSame(first, one.orElseThrow(), "the first primed answer is served first"),
                () -> assertSame(second, two.orElseThrow(), "the second primed answer is served next"),
                () -> assertTrue(three.isEmpty(), "a consumed queue leaves the target unanswered"));
    }

    @Test
    @DisplayName("answers a branch that decides from the request itself")
    void answersABranchFromTheRequest() {
        var routing = new Routing();
        var target = "/" + word();
        var accepted = word();
        var refused = word();
        routing.on("POST", target, request -> {
            if (accepted.equals(request.getBody().utf8())) {
                return Routing.json(201, "{}");
            }
            return Routing.json(400, "{}");
        });
        var dispatcher = routing.dispatcher("/", HttpMethodMapper.POST);

        assertAll("the branching answer",
                () -> assertEquals(201,
                        dispatcher.handlePost(request("POST", target, accepted)).orElseThrow().getCode(),
                        "the branch reads the accepted body"),
                () -> assertEquals(400,
                        dispatcher.handlePost(request("POST", target, refused)).orElseThrow().getCode(),
                        "the branch reads the refused body"));
    }

    @Test
    @DisplayName("leaves another target of the primed method unanswered")
    void leavesAnotherTargetUnanswered() {
        var routing = new Routing();
        var target = "/" + word();
        routing.on("GET", target, Routing.json(200, "{}"));
        var dispatcher = routing.dispatcher("/", HttpMethodMapper.GET);

        assertTrue(dispatcher.handleGet(request("GET", "/" + word(), "")).isEmpty(),
                "another target gets no answer");
    }

    @Test
    @DisplayName("leaves the same target of another method unanswered")
    void leavesTheSameTargetOfAnotherMethodUnanswered() {
        var routing = new Routing();
        var target = "/" + word();
        routing.on("GET", target, Routing.json(200, "{}"));
        var dispatcher = routing.dispatcher("/", HttpMethodMapper.GET, HttpMethodMapper.POST);

        assertTrue(dispatcher.handlePost(request("POST", target, "")).isEmpty(),
                "another method gets no answer");
    }

    @Test
    @DisplayName("records every request it saw in arrival order and hands out a read-only list")
    void recordsEveryRequest() {
        var routing = new Routing();
        var first = request("GET", "/" + word(), "");
        var second = request("POST", "/" + word(), "");
        var dispatcher = routing.dispatcher("/", HttpMethodMapper.GET, HttpMethodMapper.POST);

        dispatcher.handleGet(first);
        dispatcher.handlePost(second);

        var read = routing.requests();
        assertAll("the recorded requests",
                () -> assertEquals(List.of(first, second), read, "the requests are kept in arrival order"),
                () -> assertThrows(UnsupportedOperationException.class, () -> read.add(first),
                        "the snapshot cannot be changed"));
    }

    @Test
    @DisplayName("drops every primed answer, the branches and the request log on reset")
    void resetsEveryPrimedAnswerAndTheRequestLog() {
        var routing = new Routing();
        var target = "/" + word();
        var branchTarget = "/" + word();
        routing.on("GET", target, Routing.json(200, "{}"));
        routing.on("GET", target, Routing.json(500, "{}"));
        routing.on("POST", branchTarget, request -> Routing.json(204, ""));
        var dispatcher = routing.dispatcher("/", HttpMethodMapper.GET, HttpMethodMapper.POST);
        dispatcher.handleGet(request("GET", target, ""));

        routing.reset();

        assertAll("the reset routing",
                () -> assertTrue(routing.requests().isEmpty(), "the request log is empty after the reset"),
                () -> assertTrue(dispatcher.handleGet(request("GET", target, "")).isEmpty(),
                        "a retained primed answer is gone after the reset"),
                () -> assertTrue(dispatcher.handlePost(request("POST", branchTarget, "")).isEmpty(),
                        "a retained branch is gone after the reset"));
    }

    @Test
    @DisplayName("answers the branch of a key after its queued answer is consumed")
    void answersTheBranchAfterTheQueue() {
        var routing = new Routing();
        var target = "/" + word();
        var queued = Routing.json(200, "{}");
        var branch = Routing.json(201, "{}");
        routing.on("GET", target, queued);
        routing.on("GET", target, request -> branch);
        var dispatcher = routing.dispatcher("/", HttpMethodMapper.GET);

        var first = dispatcher.handleGet(request("GET", target, ""));
        var second = dispatcher.handleGet(request("GET", target, ""));

        assertAll("the queue then the branch",
                () -> assertSame(queued, first.orElseThrow(), "the queued answer is served first"),
                () -> assertSame(branch, second.orElseThrow(), "the branch answers after the queue is empty"));
    }

    @Test
    @DisplayName("replaces the branch of a method and target with a second branch")
    void replacesTheBranchOfTheSameKey() {
        var routing = new Routing();
        var target = "/" + word();
        var first = Routing.json(200, "{}");
        var second = Routing.json(204, "{}");
        routing.on("GET", target, request -> first);
        routing.on("GET", target, request -> second);
        var dispatcher = routing.dispatcher("/", HttpMethodMapper.GET);

        assertSame(second, dispatcher.handleGet(request("GET", target, "")).orElseThrow(),
                "the second branch replaces the first");
    }

    @Test
    @DisplayName("sends no body when the given body is empty")
    void sendsNoBodyWhenTheBodyIsEmpty() {
        var body = "{\"key\":\"" + word() + "\"}";
        var empty = Routing.response(204, "", Map.of());
        var filled = Routing.response(200, body, Map.of());

        assertAll("the body of an answer",
                () -> assertNull(empty.getBody(), "an empty body adds no body"),
                () -> assertEquals(body.length(), filled.getBody().getContentLength(),
                        "a given body is carried unchanged"));
    }

    @ParameterizedTest(name = "serves {0} through its dispatcher method")
    @EnumSource(value = HttpMethodMapper.class, names = {"GET", "POST", "PUT", "DELETE"})
    @DisplayName("serves the four methods the element answers through the dispatcher")
    void servesTheFourMethods(HttpMethodMapper method) {
        var routing = new Routing();
        var target = "/" + word();
        var primed = Routing.json(200, "{}");
        routing.on(method.name(), target, primed);
        var dispatcher = routing.dispatcher("/", HttpMethodMapper.GET, HttpMethodMapper.POST, HttpMethodMapper.PUT,
                HttpMethodMapper.DELETE);

        var answer = handle(dispatcher, method, request(method.name(), target, ""));

        assertSame(primed, answer.orElseThrow(), "the primed answer is served for the method");
    }

    @Test
    @DisplayName("names the base URL and the supported methods of its element")
    void namesBaseUrlAndMethods() {
        var routing = new Routing();
        var baseUrl = "/" + word();
        var dispatcher = routing.dispatcher(baseUrl, HttpMethodMapper.GET, HttpMethodMapper.POST);

        assertAll("the dispatcher element",
                () -> assertEquals(baseUrl, dispatcher.getBaseUrl(), "the base URL is the parent of the answers"),
                () -> assertEquals(Set.of(HttpMethodMapper.GET, HttpMethodMapper.POST),
                        dispatcher.supportedMethods(), "the declared methods are the answers' methods"));
    }

    @Test
    @DisplayName("builds a JSON answer with its content type and an answer with the given headers")
    void buildsAnswers() {
        var body = "{\"key\":\"" + word() + "\"}";
        var json = Routing.json(404, body);
        var custom = Routing.response(429, body, Map.of("Retry-After", "60"));

        assertAll("the answers",
                () -> assertEquals(404, json.getCode(), "the JSON answer keeps its status"),
                () -> assertEquals("application/json", json.getHeaders().get("Content-Type"),
                        "the JSON answer names its content type"),
                () -> assertEquals("60", custom.getHeaders().get("Retry-After"),
                        "the custom answer keeps its header"),
                () -> assertNull(custom.getHeaders().get("Content-Type"),
                        "the custom answer adds no content type"));
    }
}
