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

import de.cuioss.http.client.handler.HttpHandler;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.Consent;
import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.config.ProviderUrl;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;

/**
 * The speech provider's call on the closed outbound list (Model Work Specification § Speech Transcription
 * (`transcribe`), Credentials &amp; Enrolment § Closed List of Outbound Calls): one {@code POST} of
 * {@code multipart/form-data} to its base URL's {@code /v1/audio/transcriptions} with the fields {@code file} (the WAV
 * recording), {@code model}, {@code response_format} {@code json} and, where the request names one, {@code language},
 * answered with {@code {"text": …}}, within the 60 second transcription bound. A silent recording opens no connection,
 * and an answer that holds no word is an empty text ({@link HeardSpeech}). The client calls through {@code cui-http} with the provider's credential; with
 * {@code transcribe_provider} off, or a consent bound to another provider, it opens no connection at all. Neither the
 * recording nor the text is logged, audited or stored, and neither prints through {@code toString}.
 *
 * @since 0.1
 */
public final class SpeechProviderClient {

    /** The path of the speech provider's transcription on its base URL. */
    // java:S1075 does not apply: the protocol's fixed path is the contract of the speech provider.
    @SuppressWarnings("java:S1075")
    public static final String PATH = "/v1/audio/transcriptions";

    private static final String TRANSCRIPTION_FAILED = TranscriptionBounds.TRANSCRIPTION_FAILED;

    /** The connect timeout of the provider's call, in seconds (Timeouts &amp; Budgets § outbound HTTPS). */
    public static final int CONNECT_TIMEOUT_SECONDS = 10;

    /** The read timeout of the provider's call, the 60 second transcription bound, in seconds. */
    public static final int READ_TIMEOUT_SECONDS = 60;

    /** The largest response body read from the provider, in bytes. */
    public static final int MAX_RESPONSE_BYTES = 1_048_576;

    /** The reason code of a provider call that exceeded its one total deadline. */
    public static final String PROVIDER_TIMEOUT = "provider_timeout";

    private final Duration deadline;

    /** Creates the client with the one total deadline of {@value #READ_TIMEOUT_SECONDS} seconds. */
    public SpeechProviderClient() {
        this(Duration.ofSeconds(READ_TIMEOUT_SECONDS));
    }

    SpeechProviderClient(Duration deadline) {
        Objects.requireNonNull(deadline, "deadline");
        if (deadline.isZero() || deadline.isNegative()) {
            throw new IllegalArgumentException("The provider deadline is positive: " + deadline);
        }
        this.deadline = deadline;
    }

    /**
     * Enables or disables the named test seam of cleartext loopback HTTP; production code never calls it.
     *
     * @param allowed whether loopback HTTP is admitted for this test
     */
    static void allowLoopbackCleartextForTests(boolean allowed) {
        ProviderUrl.allowLoopbackCleartextForTests(allowed);
    }

    /**
     * One call of the speech provider.
     *
     * @param providerId the provider id the consent is bound to
     * @param baseUrl    the provider's base URL
     * @param modelId    the provider's model id
     * @param credential the provider's credential; {@code null} when none
     * @param wav        the recording as WAV bytes
     * @param duration   the length of the recording
     * @param language   the language the request names, an ISO 639-1 code; {@code null} for none
     * @since 0.1
     */
    @Builder
    // java:S6218 does not apply: the compact constructor and accessor clone the recording array on both sides.
    @SuppressWarnings("java:S6218")
    public record ProviderCall(String providerId, String baseUrl, String modelId, @Nullable String credential,
    byte[] wav, Duration duration, @Nullable String language) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the model id is blank
         */
        public ProviderCall {
            Objects.requireNonNull(providerId, "providerId");
            Objects.requireNonNull(baseUrl, "baseUrl");
            Objects.requireNonNull(modelId, "modelId");
            Objects.requireNonNull(wav, "wav");
            Objects.requireNonNull(duration, "duration");
            if (modelId.isBlank()) {
                throw new IllegalArgumentException("The speech provider model id is blank");
            }
            wav = wav.clone();
        }

        /** @return a copy of the recording bytes */
        @Override
        public byte[] wav() {
            return wav.clone();
        }

        /** @return a description that never prints the credential or the recording */
        @Override
        public String toString() {
            return """
                    ProviderCall[providerId=%s, baseUrl=%s, modelId=%s, credential=%s, wav=%d bytes, duration=%s, \
                    language=%s]""".formatted(providerId, baseUrl, modelId, credential == null ? "none" : "redacted",
                    wav.length, duration, language);
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof ProviderCall(var otherProviderId, var otherBaseUrl, var otherModelId,
                    var otherCredential, var otherWav, var otherDuration, var otherLanguage))) {
                return false;
            }
            return Objects.equals(providerId, otherProviderId) && Objects.equals(baseUrl, otherBaseUrl)
                    && Objects.equals(modelId, otherModelId) && Objects.equals(credential, otherCredential)
                    && Arrays.equals(wav, otherWav) && Objects.equals(duration, otherDuration)
                    && Objects.equals(language, otherLanguage);
        }

        @Override
        public int hashCode() {
            return Objects.hash(providerId, baseUrl, modelId, credential, Arrays.hashCode(wav), duration,
                    language);
        }
    }

    /** The outcome of a provider call. */
    public sealed interface Result permits Text, Refused {
    }

    /**
     * The provider's text.
     *
     * @param text the transcription text; empty when nothing was heard
     * @since 0.1
     */
    public record Text(String text) implements Result {

        /** @throws NullPointerException if the text is {@code null} */
        public Text {
            Objects.requireNonNull(text, "text");
        }

        /** @return a description that never prints the transcript */
        @Override
        public String toString() {
            return "Text[text=redacted]";
        }
    }

    /**
     * The call was refused or the provider failed, with its reason.
     *
     * @param reasonCode the reason code, {@code invalid_arguments}, {@code transcription_not_allowed},
     *                   {@code transcription_failed} or {@code provider_timeout}
     * @param detail     the reason in prose, never the recording or the text
     * @since 0.1
     */
    public record Refused(String reasonCode, String detail) implements Result {

        /** @throws NullPointerException if a component is {@code null} */
        public Refused {
            Objects.requireNonNull(reasonCode, "reasonCode");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * Calls the provider for one recording. The call site checks the remembered consent and its provider binding
     * itself: a consent bound to another provider, or none, opens no connection.
     *
     * @param call       the provider, its credential and the recording
     * @param remembered the remembered consents
     * @return the provider's text, or why the call was refused or failed
     */
    public Result call(ProviderCall call, Collection<Consent> remembered) {
        Objects.requireNonNull(call, "call");
        Objects.requireNonNull(remembered, "remembered");
        var wav = call.wav();
        var violation = TranscriptionBounds.violation(call.duration(), wav.length)
                .or(() -> SpeechLanguage.violation(call.language()));
        if (violation.isPresent()) {
            return new Refused(violation.get().reasonCode(), violation.get().detail());
        }
        var parsed = ProviderUrl.parseBaseUrl(call.baseUrl());
        if (parsed.isEmpty()) {
            return new Refused(TRANSCRIPTION_FAILED, "the provider base URL is not a valid HTTPS base URL");
        }
        if (!consentCovers(call, remembered)) {
            return new Refused(TranscriptionBounds.TRANSCRIPTION_NOT_ALLOWED,
                    "the transcribe_provider consent is not remembered for this provider");
        }
        if (HeardSpeech.isSilent(wav)) {
            return new Text("");
        }
        var uri = transcriptionUri(parsed.get());
        var boundary = "pm-mcp-" + UUID.randomUUID().toString().replace("-", "");
        var loopbackCleartext = "http".equalsIgnoreCase(uri.getScheme());
        var started = System.nanoTime();
        try (var handler = HttpHandler.builder().uri(uri)
                     .connectionTimeoutSeconds(CONNECT_TIMEOUT_SECONDS)
                     .readTimeoutSeconds(READ_TIMEOUT_SECONDS)
                     .allowInsecureHttp(loopbackCleartext).build()) {
            var request = handler.requestBuilder().uri(uri)
                    .timeout(remaining(started))
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary);
            if (call.credential() != null) {
                request.header("Authorization", "Bearer " + call.credential());
            }
            request.POST(BodyPublishers.ofByteArray(multipart(boundary, call)));
            var answer = handler.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
            byte[] body;
            try (var stream = answer.body()) {
                body = readBody(stream, started);
            }
            if (answer.statusCode() < 200 || answer.statusCode() > 299) {
                return new Refused(TRANSCRIPTION_FAILED,
                        "the provider answered %d".formatted(answer.statusCode()));
            }
            if (body.length > MAX_RESPONSE_BYTES) {
                return new Refused(TRANSCRIPTION_FAILED, "the provider answer is larger than the response cap");
            }
            return parseText(new String(body, StandardCharsets.UTF_8));
        } catch (ProviderTimeout | HttpTimeoutException _) {
            return timedOut();
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            if (Duration.ofNanos(System.nanoTime() - started).compareTo(deadline) >= 0) {
                return timedOut();
            }
            return new Refused(TRANSCRIPTION_FAILED,
                    "the provider could not be reached: " + e.getClass().getSimpleName());
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return new Refused(TRANSCRIPTION_FAILED, "the provider call was interrupted");
        }
    }

    private Refused timedOut() {
        return new Refused(PROVIDER_TIMEOUT,
                "the provider did not answer within %d seconds".formatted(deadline.toSeconds()));
    }

    private Duration remaining(long started) throws ProviderTimeout {
        var left = deadline.minusNanos(System.nanoTime() - started);
        if (left.isZero() || left.isNegative()) {
            throw new ProviderTimeout();
        }
        return left;
    }

    private byte[] readBody(InputStream stream, long started) throws IOException, InterruptedException {
        var left = remaining(started);
        var executor = Executors.newSingleThreadExecutor(task -> {
            var thread = new Thread(task, "speech-provider-body");
            thread.setDaemon(true);
            return thread;
        });
        try (executor) {
            try {
                var future = executor.submit(() -> {
                    try {
                        return stream.readNBytes(MAX_RESPONSE_BYTES + 1);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
                try {
                    return future.get(left.toNanos(), TimeUnit.NANOSECONDS);
                } catch (TimeoutException _) {
                    future.cancel(true);
                    throw new ProviderTimeout();
                } catch (ExecutionException e) {
                    if (e.getCause() instanceof UncheckedIOException unchecked) {
                        throw unchecked.getCause();
                    }
                    if (e.getCause() instanceof IOException io) {
                        throw io;
                    }
                    throw new IOException(e.getCause());
                }
            } finally {
                stream.close();
            }
        }
    }

    /** The deadline of one total provider call expired. */
    private static final class ProviderTimeout extends IOException {
        private static final long serialVersionUID = 1L;
    }

    private static boolean consentCovers(ProviderCall call, Collection<Consent> remembered) {
        return remembered.stream().anyMatch(consent -> consent.kind() == ConsentKind.TRANSCRIBE_PROVIDER
                && consent.provider() != null
                && consent.provider().providerId().equals(call.providerId())
                && consent.provider().baseUrl().equals(call.baseUrl()));
    }

    /**
     * @param baseUrl the provider's base URL
     * @return the transcription URL of the base URL
     * @throws IllegalArgumentException if the base URL is not a valid HTTPS base URL
     */
    public static URI uri(String baseUrl) {
        return transcriptionUri(ProviderUrl.valid(baseUrl, false)
                .orElseThrow(() -> new IllegalArgumentException("Not a speech provider base URL: " + baseUrl)));
    }

    private static URI transcriptionUri(URI base) {
        var text = base.toString();
        var trimmed = text.endsWith("/") ? text.substring(0, text.length() - 1) : text;
        return URI.create(trimmed + PATH);
    }

    private static Result parseText(String body) {
        try {
            var root = JsonDocument.parse(body.getBytes(StandardCharsets.UTF_8), "speech provider response");
            var text = root.member("text").flatMap(JsonNode::text);
            if (text.isPresent()) {
                return new Text(HeardSpeech.text(text.get()));
            }
            return new Refused(TRANSCRIPTION_FAILED, "the provider answered no text");
        } catch (ProfileRefusal _) {
            return new Refused(TRANSCRIPTION_FAILED, "the provider answered no JSON text");
        }
    }

    private static byte[] multipart(String boundary, ProviderCall call) throws IOException {
        var out = new ByteArrayOutputStream();
        formPart(out, boundary, "model", call.modelId());
        formPart(out, boundary, "response_format", "json");
        if (call.language() != null) {
            formPart(out, boundary, "language", call.language());
        }
        filePart(out, boundary, call.wav());
        out.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.US_ASCII));
        return out.toByteArray();
    }

    private static void formPart(ByteArrayOutputStream out, String boundary, String name, String value)
            throws IOException {
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        out.write(value.getBytes(StandardCharsets.UTF_8));
        out.write("\r\n".getBytes(StandardCharsets.US_ASCII));
    }

    private static void filePart(ByteArrayOutputStream out, String boundary, byte[] wav) throws IOException {
        out.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; "
                + "filename=\"recording.wav\"\r\nContent-Type: audio/wav\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        out.write(wav);
        out.write("\r\n".getBytes(StandardCharsets.US_ASCII));
    }
}
