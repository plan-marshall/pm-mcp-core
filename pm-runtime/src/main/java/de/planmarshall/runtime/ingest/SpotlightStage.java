/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.ingest;

import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Objects;
import java.util.function.Supplier;
import lombok.experimental.UtilityClass;

/**
 * Stage 5 (Spotlighting at delivery) of the level-1 ingestion validator (Job Runtime § Ingestion Validator): wherever
 * the cleaned text reaches a model it is enclosed in delimiters with a per-delivery random nonce that the text is
 * checked not to contain, and marked untrusted.
 *
 * @since 0.1
 */
@UtilityClass
public class SpotlightStage {

    /**
     * The name of the nonce member of a delivery and of its delimiters.
     */
    public static final String NONCE = "nonce";

    private static final int SUPPLIER_ATTEMPTS = 10_000;

    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * One delivery of cleaned text to a model.
     *
     * @param content   the wrapped content, carrying the nonce in its delimiters
     * @param nonce     the per-delivery nonce
     * @param untrusted always {@code true}: the content is marked untrusted
     * @since 0.1
     */
    public record Delivery(String content, String nonce, boolean untrusted) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Delivery {
            Objects.requireNonNull(content, "content");
            Objects.requireNonNull(nonce, NONCE);
        }
    }

    /**
     * Wraps the cleaned content in a per-delivery random nonce that the text does not contain.
     *
     * @param cleaned the cleaned content
     * @return the delivery
     */
    public static Delivery deliver(String cleaned) {
        return deliver(cleaned, SpotlightStage::randomNonce);
    }

    /**
     * Wraps the cleaned content, taking the nonce from the supplier and asking again while the text contains it.
     *
     * @param cleaned     the cleaned content
     * @param nonceSource the nonce supplier
     * @return the delivery
     */
    public static Delivery deliver(String cleaned, Supplier<String> nonceSource) {
        Objects.requireNonNull(cleaned, "cleaned");
        Objects.requireNonNull(nonceSource, "nonceSource");
        var nonce = Objects.requireNonNull(nonceSource.get(), NONCE);
        for (var attempt = 0; attempt < SUPPLIER_ATTEMPTS && cleaned.contains(nonce); attempt++) {
            var candidate = Objects.requireNonNull(nonceSource.get(), NONCE);
            nonce = candidate.equals(nonce)
                    ? candidate + "-" + HexFormat.of().formatHex(randomBytes(4)) + "-" + (attempt + 1)
                    : candidate;
        }
        if (cleaned.contains(nonce)) {
            nonce = checkedSuffix(cleaned, nonce);
        }
        var wrapped = "<untrusted-content " + NONCE + "=\"" + nonce + "\">\n" + cleaned + "\n</untrusted-content "
                + NONCE + "=\"" + nonce + "\">";
        return new Delivery(wrapped, nonce, true);
    }

    private static String checkedSuffix(String text, String base) {
        var attempt = 1;
        var candidate = base + "-" + attempt;
        while (text.contains(candidate)) {
            attempt++;
            candidate = base + "-" + attempt;
        }
        return candidate;
    }

    private static String randomNonce() {
        return HexFormat.of().formatHex(randomBytes(16));
    }

    private static byte[] randomBytes(int count) {
        var bytes = new byte[count];
        RANDOM.nextBytes(bytes);
        return bytes;
    }
}
