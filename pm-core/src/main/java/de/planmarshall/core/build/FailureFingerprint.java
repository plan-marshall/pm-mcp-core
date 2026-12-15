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

import de.planmarshall.core.queue.SecretRedactor;

/**
 * The failure fingerprint the baseline proof compares by (Job Runtime § Evidence Gathering; Gate Honesty Verification,
 * item 4).
 * <p>
 * The fingerprint is the SHA-256 of the failure's class, its kind, its file and its normalised message — the definition
 * the failure envelope's {@code fingerprint} uses — so a repeated failure is recognised however the tool worded it
 * around a volatile detail. A build diagnostic's kind is the failure envelope's closed build kind, mapped from its
 * category in {@link #of(Diagnostic)}, so the value a producer of an envelope computes for the same failure and this one
 * are computed by one function. The message is the envelope's, bounded at its {@code maxLength} before it is normalised.
 * The framing is one line each, {@code class}, {@code kind}, {@code file} and {@code normalised message}, joined by line
 * feeds, so no component can run into another; the digest is the lower-case hex of the 32 bytes. An absent file is the
 * empty line.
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

    /** The failure envelope's bound on its message, counted in code points: {@code failure-envelope.schema.json}. */
    private static final int MESSAGE_BOUND = 400;

    private static final String ALGORITHM = "SHA-256";

    private static final String SEPARATOR = "\n";

    private static final Pattern WHITESPACE_RUN = Pattern.compile("(?U)\\s+");

    /** Default non-blank message used when bounded redacted diagnostic text has no visible characters. */
    private static final String BLANK_FALLBACK_MESSAGE = "see build log";

    /**
     * Fingerprints a parsed build diagnostic using the same redacted, newline-collapsed, bounded message preparation
     * stored by failure gathering.
     *
     * @param diagnostic the diagnostic
     * @return the fingerprint, under the failure envelope's build kind of the diagnostic's category
     */
    public static String of(Diagnostic diagnostic) {
        return of(BUILD_CLASS, kindOf(diagnostic.category()), diagnostic.file(),
                prepareMessage(diagnostic.message()));
    }

    /**
     * Prepares a raw failure message identically for storage in a failure envelope and fingerprint computation:
     * redacts secrets, collapses CR/LF, cuts at {@value #MESSAGE_BOUND} code points, and substitutes
     * {@value #BLANK_FALLBACK_MESSAGE} when blank so reloaded envelope fields reproduce the same fingerprint.
     *
     * @param raw raw failure message
     * @return non-blank prepared envelope and fingerprint message
     */
    static String prepareMessage(String raw) {
        Objects.requireNonNull(raw, "raw");
        String redacted = SecretRedactor.redactText(raw).orElseThrow()
                .replace('\r', ' ')
                .replace('\n', ' ');
        String bounded = bounded(redacted);
        return bounded.isBlank() ? BLANK_FALLBACK_MESSAGE : bounded;
    }

    /**
     * The failure envelope's build kind of a parsed category.
     * <p>
     * The mapping is total and closed: the envelope's build kinds are {@code compile}, {@code test},
     * {@code quality_gate}, {@code arch_gate} and {@code unparsed}, of which no category produces {@code arch_gate} — that
     * kind is an architecture gate's, and the parsers file no diagnostic of it. The compilation, dependency, import and
     * npm failures are {@code compile}; a failing test is {@code test}; the quality checks of the build — Javadoc,
     * deprecation and unchecked warnings, the rewriting tool's lines, and the lint, type-checking and test-collection
     * findings — are {@code quality_gate}; and a line the parser could not place is {@code unparsed}. The switch carries no
     * {@code default}, so a category added without a kind does not compile.
     *
     * @param category the parsed category
     * @return the envelope's build kind
     */
    static String kindOf(Category category) {
        return switch (category) {
            case COMPILATION_ERROR, DEPENDENCY_ERROR, NPM_DEPENDENCY, NPM_ERROR, IMPORT_ERROR -> "compile";
            case TEST_FAILURE -> "test";
            case JAVADOC_WARNING, DEPRECATION_WARNING, UNCHECKED_WARNING, OPENREWRITE_INFO, LINT_ERROR, TYPE_ERROR,
                TEST_COLLECTION_ERROR -> "quality_gate";
            case UNRECOGNIZED, OTHER -> "unparsed";
        };
    }

    /**
     * Fingerprints one failure.
     * <p>
     * The message is bounded at the envelope's {@code maxLength} before it is normalised, so a message the envelope
     * stores shortened and the diagnostic that carries it in full are one value.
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
                + normalize(bounded(message));
        return HexFormat.of().formatHex(sha256(framed));
    }

    /**
     * Cuts a message to the envelope's bound, in code points, so no cut splits a surrogate pair.
     *
     * @param message the message
     * @return the message, or its first {@value #MESSAGE_BOUND} code points
     */
    static String bounded(String message) {
        return message.codePointCount(0, message.length()) <= MESSAGE_BOUND ? message
                : message.substring(0, message.offsetByCodePoints(0, MESSAGE_BOUND));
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
