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
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import mockwebserver3.MockResponse;
import mockwebserver3.MockWebServer;
import mockwebserver3.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.config.Consent;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.routing.Routing;

/**
 * The speech provider's call (Model Work Specification § Speech Transcription (`transcribe`)): a POST of
 * multipart/form-data with the file, the model and the response format, answered with its text; a provider failure
 * answered with its reason; a malformed URL refused; the credential and the transcript never printed; and with the
 * consent off or bound to another provider no request at all.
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
        SpeechProviderClient.allowLoopbackCleartextForTests(true);
        server = mockWebServer;
        var host = server.getSocketAddress().getAddress() instanceof Inet6Address ? "[::1]" : "127.0.0.1";
        base = "http://" + host + ":" + uriBuilder.build().getPort();
    }

    @AfterEach
    void stop() {
        SpeechProviderClient.allowLoopbackCleartextForTests(false);
    }

    private static String word() {
        return CoreGenerators.lowerCaseWords(4, 12).next();
    }

    private SpeechProviderClient.ProviderCall call(String providerId, String model, String recording, Duration duration) {
        return new SpeechProviderClient.ProviderCall(providerId, base, model, word(), recording.getBytes(UTF_8),
                duration, null);
    }

    private static List<Consent> consent(String providerId, String baseUrl) {
        return List.of(Consent.transcribeProvider(new Consent.ProviderBinding(providerId, baseUrl), Instant.EPOCH,
                Consent.Channel.CLI, null));
    }

    private RecordedRequest nextRequest() throws InterruptedException {
        var recorded = server.takeRequest(2, TimeUnit.SECONDS);
        assertNotNull(recorded, "a request reached the mock web server");
        return recorded;
    }

    @Test
    @DisplayName("the request carries the three fields and the text is answered")
    void requestCarriesThreeFieldsAndTextAnswered() throws Exception {
        var provider = word();
        var model = word();
        var text = CoreGenerators.lowerCaseWords(4, 12).next() + " " + word();
        var recording = "RIFF-" + word();
        routing.on("POST", SpeechProviderClient.PATH,
                Routing.response(200, "{\"text\":\"" + text + "\"}", Map.of()));
        var credential = word();

        var result = client.call(new SpeechProviderClient.ProviderCall(provider, base, model, credential,
                recording.getBytes(UTF_8), Duration.ofSeconds(2), null), consent(provider, base));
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
                () -> assertFalse(body.contains("name=\"language\""), "no language leaves the field out"),
                () -> assertEquals("Bearer " + credential, recorded.getHeaders().get("Authorization"),
                        "the credential is sent as a bearer token"));
    }

    private SpeechProviderClient.ProviderCall spoken(String provider, byte[] wav, String language) {
        return SpeechProviderClient.ProviderCall.builder().providerId(provider).baseUrl(base).modelId(word())
                .credential(word()).wav(wav).duration(Duration.ofSeconds(1)).language(language).build();
    }

    @Test
    @DisplayName("the request's language is the form field language")
    void languageIsAFormField() throws Exception {
        var provider = word();
        routing.on("POST", SpeechProviderClient.PATH, Routing.response(200, "{\"text\":\"ja\"}", Map.of()));

        client.call(spoken(provider, word().getBytes(UTF_8), "de"), consent(provider, base));
        var body = nextRequest().getBody().utf8();

        assertTrue(body.contains("name=\"language\"\r\n\r\nde\r\n"), "the language field holds the code");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "DE", "deu", "de-DE", "auto", "d\r"})
    @DisplayName("a language of another form is refused and opens no connection")
    void otherLanguageRefused(String language) {
        var provider = word();

        var result = client.call(spoken(provider, word().getBytes(UTF_8), language), consent(provider, base));

        var refused = assertInstanceOf(SpeechProviderClient.Refused.class, result, "the language is refused");
        assertAll("another form of language starts nothing",
                () -> assertEquals("invalid_arguments", refused.reasonCode(), "the refusal is invalid_arguments"),
                () -> assertEquals(0, server.getRequestCount(), "no request should reach the service"));
    }

    @Test
    @DisplayName("a silent recording is answered with an empty text and opens no connection")
    void silentRecordingOpensNoConnection() {
        var provider = word();

        var result = client.call(spoken(provider, SpeechRecordings.silent(Duration.ofSeconds(1)), null),
                consent(provider, base));
        var denied = client.call(spoken(provider, SpeechRecordings.silent(Duration.ofSeconds(1)), null), List.of());

        assertAll("silence never leaves the machine",
                () -> assertEquals(new SpeechProviderClient.Text(""), result, "silence gives an empty text"),
                () -> assertEquals("transcription_not_allowed", assertInstanceOf(SpeechProviderClient.Refused.class,
                        denied, "without the consent it is refused").reasonCode(), "the missing consent is named"),
                () -> assertEquals(0, server.getRequestCount(), "no request should reach the service"));
    }

    // the answers are the contract: an empty one, the notes a transcriber writes, and dictated brackets
    @ParameterizedTest
    @CsvSource({"'',''", "[BLANK_AUDIO],''", "(coughing),''", "*laughs*,''",
            "Rename the method (the old one stays),Rename the method (the old one stays)"})
    @DisplayName("an answer without a word is an empty text and brackets beside words stay")
    void nothingHeardIsAnAnswer(String answered, String expected) throws Exception {
        var provider = word();
        routing.on("POST", SpeechProviderClient.PATH,
                Routing.response(200, "{\"text\":\"" + answered + "\"}", Map.of()));
        var recording = SpeechRecordings.with(SpeechRecordings.silent(Duration.ofSeconds(110)),
                Duration.ofSeconds(50), Duration.ofMillis(100), SpeechRecordings.SPEECH_AMPLITUDE);

        var result = client.call(spoken(provider, recording, null), consent(provider, base));
        nextRequest();

        assertEquals(new SpeechProviderClient.Text(expected), result, "the answer is a text and no failure");
    }

    @Test
    @DisplayName("a failing provider is answered with its reason")
    void failingProviderAnsweredWithReason() throws Exception {
        var provider = word();
        routing.on("POST", SpeechProviderClient.PATH, Routing.response(500, "{\"error\":\"busy\"}", Map.of()));

        var result = client.call(call(provider, word(), "RIFF", Duration.ofSeconds(1)), consent(provider, base));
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
        var result = client.call(call(word(), word(), "RIFF", Duration.ofSeconds(1)), List.of());

        var refused = assertInstanceOf(SpeechProviderClient.Refused.class, result,
                "the client should refuse the call");
        assertAll("with the consent off no request is sent",
                () -> assertEquals("transcription_not_allowed", refused.reasonCode(),
                        "the refusal is transcription_not_allowed"),
                () -> assertEquals(0, server.getRequestCount(), "the service saw no request"));
    }

    @Test
    @DisplayName("a consent bound to another provider refuses the call and opens no connection")
    void consentForAnotherProviderRefuses() {
        var providerA = word();
        var providerB = word();
        var result = client.call(call(providerB, word(), "RIFF", Duration.ofSeconds(1)), consent(providerA, base));

        var refused = assertInstanceOf(SpeechProviderClient.Refused.class, result,
                "a consent for provider A refuses provider B");
        assertAll("a consent bound to another provider refuses",
                () -> assertEquals("transcription_not_allowed", refused.reasonCode(),
                        "the binding mismatch is transcription_not_allowed"),
                () -> assertEquals(0, server.getRequestCount(), "the service saw no request"));
    }

    @Test
    @DisplayName("a recording over the bounds is refused invalid_arguments before any call")
    void boundsRefusedBeforeCall() {
        var provider = word();
        var result = client.call(call(provider, word(), "RIFF", Duration.ofSeconds(121)), consent(provider, base));

        var refused = assertInstanceOf(SpeechProviderClient.Refused.class, result,
                "the client should refuse the call");
        assertAll("an oversized recording is refused before any call",
                () -> assertEquals("invalid_arguments", refused.reasonCode(), "the refusal is invalid_arguments"),
                () -> assertEquals(0, server.getRequestCount(), "no request should reach the service"));
    }

    @Test
    @DisplayName("a malformed or userinfo URL is refused, never an IllegalArgumentException")
    void malformedUrlRefused() {
        var provider = word();
        var malformed = new SpeechProviderClient.ProviderCall(provider, "http://127.0.0.1:1@evil.example/", word(),
                word(), "RIFF".getBytes(UTF_8), Duration.ofSeconds(1), null);
        var unparsable = new SpeechProviderClient.ProviderCall(provider, "https://[bad", word(), word(),
                "RIFF".getBytes(UTF_8), Duration.ofSeconds(1), null);

        var refusedUserinfo = assertInstanceOf(SpeechProviderClient.Refused.class,
                client.call(malformed, List.of()), "the userinfo URL is refused");
        var refusedMalformed = assertInstanceOf(SpeechProviderClient.Refused.class,
                client.call(unparsable, List.of()), "the malformed URL is refused");
        assertAll("a bad URL is a refusal",
                () -> assertEquals("transcription_failed", refusedUserinfo.reasonCode(),
                        "the userinfo URL is transcription_failed"),
                () -> assertEquals("transcription_failed", refusedMalformed.reasonCode(),
                        "the malformed URL is transcription_failed"),
                () -> assertEquals(0, server.getRequestCount(), "no request reached the mock server"));
    }

    @Test
    @DisplayName("ProviderCall and Text never print the credential or the transcript")
    void toStringHidesCredentialAndText() {
        var credential = "secret-" + Generators.letterStrings(12, 24).next();
        var text = "transcript-" + Generators.letterStrings(12, 24).next();
        var call = new SpeechProviderClient.ProviderCall(word(), "https://example.test", word(), credential,
                "RIFF-audio".getBytes(UTF_8), Duration.ofSeconds(1), null);
        var value = new SpeechProviderClient.Text(text);

        assertAll("record strings hide the secret and the text",
                () -> assertFalse(call.toString().contains(credential), "ProviderCall prints no credential"),
                () -> assertFalse(value.toString().contains(text), "Text prints no transcript"),
                () -> assertFalse(call.toString().contains("RIFF-audio"), "ProviderCall prints no recording"));
    }

    @Test
    @DisplayName("an oversized provider answer is refused with transcription_failed")
    void oversizedAnswerRefused() throws Exception {
        var provider = word();
        var huge = "{\"text\":\"" + "a".repeat(SpeechProviderClient.MAX_RESPONSE_BYTES) + "\"}";
        routing.on("POST", SpeechProviderClient.PATH, Routing.response(200, huge, Map.of()));

        var result = client.call(call(provider, word(), "RIFF", Duration.ofSeconds(1)), consent(provider, base));
        nextRequest();

        var refused = assertInstanceOf(SpeechProviderClient.Refused.class, result,
                "the oversized answer is refused");
        assertEquals("transcription_failed", refused.reasonCode(), "the refusal is transcription_failed");
    }

    @Test
    @DisplayName("a provider that stalls the body ends provider_timeout within the total deadline")
    void stalledBodyTimesOut() {
        var provider = word();
        routing.on("POST", SpeechProviderClient.PATH, new MockResponse.Builder()
                .code(200).addHeader("Content-Type", "application/json")
                .body("{\"text\":\"late\"}").bodyDelay(5, TimeUnit.SECONDS).build());
        var deadlineClient = new SpeechProviderClient(Duration.ofMillis(300));
        var started = System.nanoTime();

        var result = deadlineClient.call(call(provider, word(), "RIFF", Duration.ofSeconds(1)),
                consent(provider, base));
        var elapsed = Duration.ofNanos(System.nanoTime() - started);

        var refused = assertInstanceOf(SpeechProviderClient.Refused.class, result,
                "a stalled body is refused");
        assertAll("the stalled body ends provider_timeout within the bound",
                () -> assertEquals(SpeechProviderClient.PROVIDER_TIMEOUT, refused.reasonCode(),
                        "the refusal is provider_timeout"),
                () -> assertTrue(elapsed.compareTo(Duration.ofSeconds(2)) < 0,
                        "the call ends within the configured deadline"));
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
