/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The failure fingerprint the baseline proof compares by (Job Runtime § Evidence Gathering; Gate Honesty Verification,
 * item 4).
 * <p>
 * The fingerprint is the SHA-256 of the failure's class, its kind, its file and its normalised message — the definition
 * the failure envelope's {@code fingerprint} uses — so a repeated failure is recognised however the tool worded it
 * around a volatile detail. A build diagnostic's kind is its category name in the parser's vocabulary; a producer that
 * emits a failure envelope of the closed build kind set passes that kind to {@link #of(String, String, String, String)},
 * so the envelope's value and this one are computed by one function. The framing is one line each, {@code class}, {@code kind}, {@code file} and
 * {@code normalised message}, joined by line feeds, so no component can run into another; the digest is the lower-case
 * hex of the 32 bytes. An absent file is the empty line.
 * <p>
 * The normalisation is stated here once and in the ADR and the specification, because no source defined it before: the
 * message is put in Unicode NFC, every run of Unicode whitespace becomes one space, and the ends are stripped. Nothing
 * else is normalised, so a message that differs by one visible character is a different failure.
 *
 * @since 0.1
 */
@UtilityClass
public class FailureFingerprint {

    /** The failure class of a build diagnostic. */
    public static final String BUILD_CLASS = "build";

    private static final String ALGORITHM = "SHA-256";

    private static final String SEPARATOR = "\n";

    private static final Pattern WHITESPACE_RUN = Pattern.compile("(?U)\\s+");

    /**
     * Fingerprints a parsed build diagnostic.
     *
     * @param diagnostic the diagnostic
     * @return the fingerprint
     */
    public static String of(Diagnostic diagnostic) {
        return of(BUILD_CLASS, diagnostic.categoryName(), diagnostic.file(), diagnostic.message());
    }

    /**
     * Fingerprints one failure.
     *
     * @param failureClass the failure's class
     * @param kind         the failure's kind
     * @param file         the failure's file, or {@code null} where it names none
     * @param message      the failure's message
     * @return the fingerprint: the lower-case hex SHA-256 of the framed, normalised value
     */
    public static String of(String failureClass, String kind, @Nullable String file, String message) {
        Objects.requireNonNull(failureClass, "failureClass");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(message, "message");
        String framed = failureClass + SEPARATOR + kind + SEPARATOR + (file == null ? "" : file) + SEPARATOR
                + normalize(message);
        return HexFormat.of().formatHex(sha256(framed));
    }

    /**
     * Normalises a failure message as the fingerprint reads it.
     *
     * @param message the message
     * @return the message in Unicode NFC with every whitespace run collapsed to one space and the ends stripped
     */
    public static String normalize(String message) {
        return WHITESPACE_RUN.matcher(Normalizer.normalize(message, Normalizer.Form.NFC)).replaceAll(" ").strip();
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance(ALGORITHM).digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            // every Java runtime is required to provide SHA-256; a runtime without it cannot fingerprint at all
            throw new IllegalStateException("the runtime does not provide SHA-256", e);
        }
    }
}
