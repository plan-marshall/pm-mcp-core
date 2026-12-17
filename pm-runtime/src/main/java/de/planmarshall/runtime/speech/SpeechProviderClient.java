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
import java.net.URI;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;

/**
 * The speech provider's call on the closed outbound list (Model Work Specification § Speech Transcription
 * (`transcribe`), Credentials &amp; Enrolment § Closed List of Outbound Calls): one {@code POST} of
 * {@code multipart/form-data} to its base URL's {@code /v1/audio/transcriptions} with the fields {@code file} (the WAV
 * recording), {@code model} and {@code response_format} {@code json}, answered with {@code {"text": …}}, within the 60
 * second transcription bound. The client calls through {@code cui-http} with the provider's credential; with
 * {@code transcribe_provider} off it opens no connection at all. Neither the recording nor the text is logged,
 * audited or stored.
 *
 * @since 0.1
 */
public final class SpeechProviderClient {

    /** The path of the speech provider's transcription on its base URL. */
    // java:S1075 does not apply: the protocol's fixed path is the contract of the speech provider.
    @SuppressWarnings("java:S1075")
    public static final String PATH = "/v1/audio/transcriptions";

    private static final String TRANSCRIPTION_FAILED = TranscriptionBounds.TRANSCRIPTION_FAILED;

    /** The connect timeout of the provider's call, in seconds. */
    public static final int CONNECT_TIMEOUT_SECONDS = 5;

    /** The read timeout of the provider's call, the 60 second transcription bound, in seconds. */
    public static final int READ_TIMEOUT_SECONDS = 60;

    /**
     * One call of the speech provider.
     *
     * @param baseUrl    the provider's base URL
     * @param modelId    the provider's model id
     * @param credential the provider's credential; {@code null} when none
     * @param wav        the recording as WAV bytes
     * @param duration   the length of the recording
     * @since 0.1
     */
    @Builder
    // java:S6218 does not apply: the compact constructor and accessor clone the recording array on both sides.
    @SuppressWarnings("java:S6218")
    public record ProviderCall(String baseUrl, String modelId, @Nullable String credential, byte[] wav,
    Duration duration) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the base URL is no HTTP(S) URL or the model id is blank
         */
        public ProviderCall {
            Objects.requireNonNull(baseUrl, "baseUrl");
            Objects.requireNonNull(modelId, "modelId");
            Objects.requireNonNull(wav, "wav");
            Objects.requireNonNull(duration, "duration");
            if (!allowedProviderUrl(baseUrl)) {
                throw new IllegalArgumentException("Not an HTTPS base URL of the speech provider: " + baseUrl);
            }
            if (modelId.isBlank()) {
                throw new IllegalArgumentException("The speech provider model id is blank");
            }
            wav = wav.clone();
        }

        private static boolean allowedProviderUrl(String baseUrl) {
            return baseUrl.startsWith("https://") || baseUrl.startsWith("http://127.0.0.1:")
                    || baseUrl.startsWith("http://[::1]:");
        }

        /** @return a copy of the recording bytes */
        @Override
        public byte[] wav() {
            return wav.clone();
        }
    }

    /** The outcome of a provider call. */
    public sealed interface Result permits Text, Refused {
    }

    /**
     * The provider's text.
     *
     * @param text the transcription text
     * @since 0.1
     */
    public record Text(String text) implements Result {

        /** @throws NullPointerException if the text is {@code null} */
        public Text {
            Objects.requireNonNull(text, "text");
        }
    }

    /**
     * The call was refused or the provider failed, with its reason.
     *
     * @param reasonCode the reason code, {@code invalid_arguments}, {@code transcription_not_allowed} or
     *                   {@code transcription_failed}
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
     * Calls the provider for one recording.
     *
     * @param call    the provider, its credential and the recording
     * @param allowed whether the {@code transcribe_provider} consent is remembered for this provider; when
     *                {@code false} no connection is opened
     * @return the provider's text, or why the call was refused or failed
     */
    public Result call(ProviderCall call, boolean allowed) {
        Objects.requireNonNull(call, "call");
        var violation = TranscriptionBounds.violation(call.duration(), call.wav().length);
        if (violation.isPresent()) {
            return new Refused(violation.get().reasonCode(), violation.get().detail());
        }
        if (!allowed) {
            return new Refused("transcription_not_allowed",
                    "the transcribe_provider consent is not remembered for this provider");
        }
        var uri = uri(call.baseUrl());
        var boundary = "pm-mcp-" + UUID.randomUUID().toString().replace("-", "");
        var loopbackCleartext = "http".equalsIgnoreCase(uri.getScheme());
        try (var handler = HttpHandler.builder().uri(uri)
                     .connectionTimeoutSeconds(CONNECT_TIMEOUT_SECONDS)
                     .readTimeoutSeconds(READ_TIMEOUT_SECONDS)
                     .allowInsecureHttp(loopbackCleartext).build()) {
            var request = handler.requestBuilder().uri(uri)
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary);
            if (call.credential() != null) {
                request.header("Authorization", "Bearer " + call.credential());
            }
            request.POST(BodyPublishers.ofByteArray(multipart(boundary, call)));
            var answer = handler.send(request.build(), HttpResponse.BodyHandlers.ofString());
            if (answer.statusCode() < 200 || answer.statusCode() > 299) {
                return new Refused(TRANSCRIPTION_FAILED,
                        "the provider answered %d".formatted(answer.statusCode()));
            }
            return parseText(answer.body());
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            return new Refused(TRANSCRIPTION_FAILED,
                    "the provider could not be reached: " + e.getClass().getSimpleName());
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return new Refused(TRANSCRIPTION_FAILED, "the provider call was interrupted");
        }
    }

    /**
     * @param baseUrl the provider's base URL
     * @return the transcription URL of the base URL
     */
    public static URI uri(String baseUrl) {
        var trimmed = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        return URI.create(trimmed + PATH);
    }

    private static Result parseText(String body) {
        try {
            var root = JsonDocument.parse(body.getBytes(StandardCharsets.UTF_8), "speech provider response");
            var text = root.member("text").flatMap(JsonNode::text);
            if (text.isPresent()) {
                return new Text(text.get());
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
