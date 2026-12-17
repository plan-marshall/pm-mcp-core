/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.speech;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import java.net.Inet6Address;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.routing.Routing;

/**
 * The speech provider's call (Model Work Specification § Speech Transcription (`transcribe`)): a POST of
 * multipart/form-data with the file, the model and the response format, answered with its text; a provider failure
 * answered with its reason; and with the consent off no request at all.
 */
@EnableMockWebServer
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("Speech provider client")
class SpeechProviderClientTest {

    private final Routing routing = new Routing();
    private final SpeechProviderClient client = new SpeechProviderClient();
    private MockWebServer server;
    private String base;

    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/", HttpMethodMapper.POST);
    }

    @BeforeEach
    void start(MockWebServer mockWebServer, URIBuilder uriBuilder) {
        server = mockWebServer;
        var host = server.getSocketAddress().getAddress() instanceof Inet6Address ? "[::1]" : "127.0.0.1";
        base = "http://" + host + ":" + uriBuilder.build().getPort();
    }

    private static String word() {
        return CoreGenerators.lowerCaseWords(4, 12).next();
    }

    private SpeechProviderClient.ProviderCall call(String model, String recording, Duration duration) {
        return new SpeechProviderClient.ProviderCall(base, model, word(), recording.getBytes(UTF_8), duration);
    }

    private RecordedRequest nextRequest() throws InterruptedException {
        var recorded = server.takeRequest(2, TimeUnit.SECONDS);
        assertNotNull(recorded, "a request reached the mock web server");
        return recorded;
    }

    @Test
    @DisplayName("the request carries the three fields and the text is answered")
    void requestCarriesThreeFieldsAndTextAnswered() throws Exception {
        var model = word();
        var text = CoreGenerators.lowerCaseWords(4, 12).next() + " " + word();
        var recording = "RIFF-" + word();
        routing.on("POST", SpeechProviderClient.PATH,
                Routing.response(200, "{\"text\":\"" + text + "\"}", Map.of()));
        var credential = word();

        var result = client.call(new SpeechProviderClient.ProviderCall(base, model, credential,
                recording.getBytes(UTF_8), Duration.ofSeconds(2)), true);
        var recorded = nextRequest();
        var body = recorded.getBody().utf8();

        var answered = assertInstanceOf(SpeechProviderClient.Text.class, result, "the provider answers text");
        assertAll("the provider's call and its answer",
                () -> assertEquals(text, answered.text(), "the text is the provider's answer"),
                () -> assertEquals("POST", recorded.getMethod(), "the call must be sent as a POST request"),
                () -> assertEquals(SpeechProviderClient.PATH, recorded.getTarget(), "the path is the transcription"),
                () -> assertTrue(recorded.getHeaders().get("Content-Type").startsWith("multipart/form-data"),
                        "the body is multipart/form-data"),
                () -> assertTrue(body.contains("name=\"file\""), "the body carries the file field"),
                () -> assertTrue(body.contains(recording), "the file field carries the recording"),
                () -> assertTrue(body.contains("name=\"model\""), "the body carries the model field"),
                () -> assertTrue(body.contains(model), "the model field carries the model id"),
                () -> assertTrue(body.contains("name=\"response_format\""),
                        "the body carries the response format field"),
                () -> assertTrue(body.contains("\r\n\r\njson\r\n"), "the response format is json"),
                () -> assertEquals("Bearer " + credential, recorded.getHeaders().get("Authorization"),
                        "the credential is sent as a bearer token"));
    }

    @Test
    @DisplayName("a failing provider is answered with its reason")
    void failingProviderAnsweredWithReason() throws Exception {
        routing.on("POST", SpeechProviderClient.PATH, Routing.response(500, "{\"error\":\"busy\"}", Map.of()));

        var result = client.call(call(word(), "RIFF", Duration.ofSeconds(1)), true);
        nextRequest();

        var refused = assertInstanceOf(SpeechProviderClient.Refused.class, result, "the failure is refused");
        assertAll("a provider failure is refused with its reason",
                () -> assertEquals("transcription_failed", refused.reasonCode(),
                        "the refusal is transcription_failed"),
                () -> assertTrue(refused.detail().contains("500"), "the reason names the status"));
    }

    @Test
    @DisplayName("with the consent off the provider opens no connection at all")
    void consentOffOpensNoConnection() {
        var result = client.call(call(word(), "RIFF", Duration.ofSeconds(1)), false);

        var refused = assertInstanceOf(SpeechProviderClient.Refused.class, result,
                "the client should refuse the call");
        assertAll("with the consent off no request is sent",
                () -> assertEquals("transcription_not_allowed", refused.reasonCode(),
                        "the refusal is transcription_not_allowed"),
                () -> assertEquals(0, server.getRequestCount(), "the service saw no request"));
    }

    @Test
    @DisplayName("a recording over the bounds is refused invalid_arguments before any call")
    void boundsRefusedBeforeCall() {
        var result = client.call(call(word(), "RIFF", Duration.ofSeconds(121)), true);

        var refused = assertInstanceOf(SpeechProviderClient.Refused.class, result,
                "the client should refuse the call");
        assertAll("an oversized recording is refused before any call",
                () -> assertEquals("invalid_arguments", refused.reasonCode(), "the refusal is invalid_arguments"),
                () -> assertEquals(0, server.getRequestCount(), "no request should reach the service"));
    }

    @Test
    @DisplayName("the transcription URL is the base URL and the fixed path")
    void uri() {
        var port = Generators.integers(1024, 65_535).next();
        var host = word();
        var expected = "https://" + host + ".example:" + port + SpeechProviderClient.PATH;
        var baseUrl = "https://" + host + ".example:" + port + "/";

        assertEquals(expected, SpeechProviderClient.uri(baseUrl).toString(),
                "the transcription URL is fixed below the base URL");
    }
}
