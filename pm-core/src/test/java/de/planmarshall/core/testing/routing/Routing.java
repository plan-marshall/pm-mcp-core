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

import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import mockwebserver3.MockResponse;
import mockwebserver3.RecordedRequest;

/**
 * The one routing shape of the repository's {@code @ModuleDispatcher} HTTP tests (PLAN-V2-204, ADR 017 amended).
 * <p>
 * A test primes the answers that carry generated data, depend on the request or page, keyed by HTTP method and request
 * target (path and query); a request that was not primed gets no answer, so a test that sends a wrong method, path or
 * query fails instead of passing on a catch-all route. A static answer does not belong here: it goes through
 * {@code @MockResponseConfig} on the test class, so the library owns it and a wrong request cannot reach it.
 * <p>
 * The routing records every request it saw, in arrival order, so a test can assert what its client sent. A queued
 * answer is consumed once, so a paged read primes one answer per page; a branch answers every request to its target once
 * the queue of that key is empty, and decides from the request itself.
 * <p>
 * This class is published in {@code pm-core:tests} (ADR 012 and {@code CLAUDE.md} amended): every module of the
 * product can reach it, including {@code pm-runtime}, which depends on the foundation alone.
 */
public final class Routing {

    /** Queued answers by {@code METHOD target}; each answers one request, in the order it was primed. */
    private final Map<String, Deque<MockResponse>> queues = new ConcurrentHashMap<>();
    /**
     * Branches by {@code METHOD target}; each answers every request to its target once the queue of that key is empty.
     */
    private final Map<String, Function<RecordedRequest, MockResponse>> branches = new ConcurrentHashMap<>();
    /** The requests the routing saw, in arrival order. */
    private final List<RecordedRequest> requests = new CopyOnWriteArrayList<>();

    /**
     * Primes one answer for the next request of the given method and target. Two calls for the same method and target
     * answer the requests in the order they are primed, and a primed answer is served before the branch of the same key
     * for that request.
     *
     * @param method the HTTP method the request must carry, for example {@code GET}
     * @param target the request target the request must carry, the path with its query
     * @param response the answer of that request
     */
    public void on(String method, String target, MockResponse response) {
        queues.computeIfAbsent(method + " " + target, key -> new ConcurrentLinkedDeque<>()).add(response);
    }

    /**
     * Primes a branch that answers the requests of the given method and target once the queued answers of that key are
     * consumed, deciding from the request itself. A queued answer primed for the same method and target is served
     * first, one per request; the branch answers every request for which no queued answer remains. A second branch for
     * the same method and target replaces the first.
     *
     * @param method the HTTP method the request must carry, for example {@code POST}
     * @param target the request target the request must carry, the path with its query
     * @param branch the answer of each request whose queued answers are consumed
     */
    public void on(String method, String target, Function<RecordedRequest, MockResponse> branch) {
        branches.put(method + " " + target, branch);
    }

    /**
     * @return the requests the routing saw, in arrival order; the list is a read-only snapshot
     */
    public List<RecordedRequest> requests() {
        return List.copyOf(requests);
    }

    /**
     * Drops every primed answer, the branches and the request log, so a test instance shared across invocations starts
     * clean. The dispatcher element keeps serving the same routing, so a class that returns it once from
     * {@code getModuleDispatcher()} keeps working.
     */
    public void reset() {
        queues.clear();
        branches.clear();
        requests.clear();
    }

    /**
     * @param baseUrl the base URL the answers of this routing start with, the parent of the paths it answers
     * @param methods the HTTP methods the routing answers
     * @return the element the {@code @ModuleDispatcher} test returns from its {@code getModuleDispatcher()}
     */
    public ModuleDispatcherElement dispatcher(String baseUrl, HttpMethodMapper... methods) {
        var supported = Set.of(methods);
        return new ModuleDispatcherElement() {
            @Override
            public String getBaseUrl() {
                return baseUrl;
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
            public Optional<MockResponse> handleDelete(RecordedRequest request) {
                return answer(request);
            }

            @Override
            public Set<HttpMethodMapper> supportedMethods() {
                return supported;
            }
        };
    }

    private Optional<MockResponse> answer(RecordedRequest request) {
        requests.add(request);
        var key = request.getMethod() + " " + request.getTarget();
        var queue = queues.get(key);
        if (queue != null) {
            var primed = queue.poll();
            if (primed != null) {
                return Optional.of(primed);
            }
        }
        return Optional.ofNullable(branches.get(key)).map(branch -> branch.apply(request));
    }

    /**
     * @param status the status code of the answer
     * @param body the body of the answer
     * @return a JSON answer with the given status and body
     */
    public static MockResponse json(int status, String body) {
        return response(status, body, Map.of("Content-Type", "application/json"));
    }

    /**
     * @param status the status code of the answer
     * @param body the body of the answer
     * @param headers the headers of the answer
     * @return an answer with the given status, body and headers
     */
    public static MockResponse response(int status, String body, Map<String, String> headers) {
        var builder = new MockResponse.Builder().code(status);
        headers.forEach(builder::addHeader);
        if (!body.isEmpty()) {
            builder.body(body);
        }
        return builder.build();
    }
}
