/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.config;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.Consent;
import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.config.ProviderUrl;
import de.planmarshall.core.config.TranscribeMethods;

/**
 * The machine's speech transcription value, {@code transcribe} of {@code machine-config.json} (Model Work Specification
 * § Speech Transcription (`transcribe`), Store Schemas § Machine Configuration Store): the methods the machine allows
 * ({@code browser}, {@code local}, {@code provider}), none by default (off), the local program {@code whisper-cli} with
 * the model file its check recorded, and the speech provider behind the {@code transcribe_provider} consent.
 * <p>
 * The machine's methods are the outer bound a project may only narrow, and a method is allowed only after its consent:
 * {@code local} needs a recorded {@code localModel} (a withdrawn {@code scan_speech_model} leaves a checked local
 * model in use), {@code browser} a remembered {@code transcribe_browser}
 * and {@code provider} a remembered {@code transcribe_provider} whose binding names this provider's id and base URL.
 * Another provider asks again, and a withdrawn consent leaves the method out of use.
 *
 * @param methods    the methods the machine allows, in the schema's closed list; empty means off
 * @param localModel the local model the check recorded; {@code null} where none is recorded
 * @param provider   the speech provider; {@code null} where none is recorded
 * @since 0.1
 */
@Builder
public record TranscribeConfiguration(List<String> methods, @Nullable LocalModel localModel,
@Nullable SpeechProvider provider) {

    /** The schema's closed list of transcription methods. */
    public static final List<String> VARIANTS = List.of("browser", "local", "provider");

    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
    private static final Pattern PROVIDER_ID = Pattern.compile("[a-z][a-z0-9-]{0,31}");
    private static final Pattern CREDENTIAL_KEY = Pattern.compile("[a-z0-9][a-z0-9-]{1,62}[a-z0-9]");

    /**
     * @throws NullPointerException     if the methods list is {@code null}
     * @throws IllegalArgumentException if a method is not one of the schema's closed list or is named twice
     */
    public TranscribeConfiguration {
        methods = List.copyOf(Objects.requireNonNull(methods, "methods"));
        if (methods.stream().distinct().count() != methods.size()) {
            throw new IllegalArgumentException("A machine names each transcription method once");
        }
        for (var method : methods) {
            if (!VARIANTS.contains(method)) {
                throw new IllegalArgumentException(
                        "Not a transcription method, one of %s: %s".formatted(VARIANTS, method));
            }
        }
    }

    /**
     * The local speech model the check recorded: the path and digest of its command and of its model file, whether that
     * model knows English only and the real-time factor its check measured.
     *
     * @param path           the absolute path of the program
     * @param sha256         the SHA-256 digest of the program
     * @param modelPath      the absolute path of the model file the operator named
     * @param modelSha256    the SHA-256 digest of the model file
     * @param englishOnly    whether the model knows English only, so that it transcribes a request for {@code en} alone
     * @param realTimeFactor the time the check's sample took divided by the sample's length
     * @since 0.1
     */
    @Builder
    public record LocalModel(String path, String sha256, String modelPath, String modelSha256, boolean englishOnly,
    double realTimeFactor) {

        /**
         * @throws NullPointerException     if a path or digest is missing
         * @throws IllegalArgumentException if a path is blank, a digest is no SHA-256 or the factor is not positive
         */
        public LocalModel {
            requireFile(path, "path", sha256, "sha256");
            requireFile(modelPath, "modelPath", modelSha256, "modelSha256");
            if (realTimeFactor <= 0.0 || Double.isInfinite(realTimeFactor)) {
                throw new IllegalArgumentException(
                        "The real-time factor must be a positive number: " + realTimeFactor);
            }
        }

        private static void requireFile(String path, String pathName, String digest, String digestName) {
            if (Objects.requireNonNull(path, pathName).isBlank()) {
                throw new IllegalArgumentException("The %s of the local model is blank".formatted(pathName));
            }
            if (!SHA256.matcher(Objects.requireNonNull(digest, digestName)).matches()) {
                throw new IllegalArgumentException(
                        "The %s of the local model is no SHA-256 digest: %s".formatted(digestName, digest));
            }
        }
    }

    /**
     * The speech provider the machine may call: its id, base URL, model id and credential key.
     *
     * @param providerId    the provider id the {@code transcribe_provider} consent is bound to
     * @param baseUrl       the provider's base URL
     * @param modelId       the model id the provider's call names
     * @param credentialKey the credential key the provider's token is stored under
     * @since 0.1
     */
    @Builder
    public record SpeechProvider(String providerId, String baseUrl, String modelId, String credentialKey) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if a provider id, base URL, model id or credential key is outside its
         *                                  grammar
         */
        public SpeechProvider {
            Objects.requireNonNull(providerId, "providerId");
            Objects.requireNonNull(baseUrl, "baseUrl");
            Objects.requireNonNull(modelId, "modelId");
            Objects.requireNonNull(credentialKey, "credentialKey");
            if (!PROVIDER_ID.matcher(providerId).matches()) {
                throw new IllegalArgumentException("Not a provider id of the speech provider: " + providerId);
            }
            if (!ProviderUrl.isHttpsBaseUrl(baseUrl)) {
                throw new IllegalArgumentException("Not a base URL of the speech provider: " + baseUrl);
            }
            if (modelId.isBlank() || modelId.length() > 128) {
                throw new IllegalArgumentException("Not a model id of the speech provider: " + modelId);
            }
            if (!CREDENTIAL_KEY.matcher(credentialKey).matches()) {
                throw new IllegalArgumentException(
                        "Not a credential key of the speech provider: " + credentialKey);
            }
        }
    }

    /** @return the transcription value with no method allowed (off) */
    public static TranscribeConfiguration off() {
        return new TranscribeConfiguration(List.of(), null, null);
    }

    /**
     * Narrows the machine's methods to the project's chosen subset.
     *
     * @param chosen the methods the project chose
     * @return the project's methods
     * @throws IllegalArgumentException with {@link TranscribeMethods#INVALID_ARGUMENTS} if a chosen method is not one
     *                                  the machine allows
     */
    public TranscribeMethods narrow(List<String> chosen) {
        return TranscribeMethods.chosen(chosen, methods);
    }

    /**
     * The methods of this machine that are allowed under the remembered consents: a method is allowed only after its
     * consent, and another provider or a withdrawn consent leaves it out of use.
     *
     * @param remembered the remembered consents
     * @return the allowed methods in the order of this value's methods
     */
    public List<String> allowedMethods(Collection<Consent> remembered) {
        Objects.requireNonNull(remembered, "remembered");
        var allowed = new ArrayList<String>();
        for (var method : methods) {
            if (isAllowed(method, remembered)) {
                allowed.add(method);
            }
        }
        return List.copyOf(allowed);
    }

    private boolean isAllowed(String method, Collection<Consent> remembered) {
        return switch (method) {
            case "local" -> localModel != null;
            case "browser" -> remembered.stream()
                    .anyMatch(consent -> consent.kind() == ConsentKind.TRANSCRIBE_BROWSER);
            case "provider" -> provider != null && remembered.stream().anyMatch(this::coversProvider);
            default -> false;
        };
    }

    private boolean coversProvider(Consent consent) {
        if (consent.kind() != ConsentKind.TRANSCRIBE_PROVIDER || consent.provider() == null || provider == null) {
            return false;
        }
        var binding = consent.provider();
        return binding.providerId().equals(provider.providerId())
                && binding.baseUrl().equals(provider.baseUrl());
    }
}
