/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The level-1 ingestion validator as the engine reaches it (Job Runtime § Ingestion Validator; PM-SEC-1). Every text
 * from outside the machine passes {@link #clean} before it is stored, and a stored text that a model may read is handed
 * out through {@link #enclose}. The assembly fills the port from the validator of {@code pm-runtime}, which
 * {@code pm-workflow} cannot call, and with the origins the server derives for the project.
 *
 * @since 0.1
 */
public interface IngestionValidationPort {

    /**
     * Runs the validator in its cleaning mode.
     *
     * @param text      the external text, as it was fetched
     * @param sourceUrl the URL the text was fetched from, whose forge a link may name; {@code null} for a text without
     *                  one, such as a lesson derived from untrusted text
     * @return the cleaned text and everything the validator reports about it
     */
    Cleaned clean(String text, @Nullable String sourceUrl);

    /**
     * Encloses a cleaned text in the spotlighting delimiters that mark it as untrusted, with a nonce of its own.
     *
     * @param cleaned a text {@link #clean} returned, as it is stored
     * @return the text between its delimiters
     */
    String enclose(String cleaned);

    /**
     * What the validator made of one text.
     *
     * @param text    the cleaned text
     * @param reports what was removed, neutralised, cut or recognised, in the validator's order; empty for a text that
     *                came through unchanged and hit no rule
     * @since 0.1
     */
    record Cleaned(String text, List<Report> reports) {

        /** @throws NullPointerException if a component is {@code null} */
        public Cleaned {
            Objects.requireNonNull(text, "text");
            reports = List.copyOf(Objects.requireNonNull(reports, "reports"));
        }
    }

    /**
     * One change the validator made, or one rule the text hit.
     *
     * @param kind   the kind, by the validator's name for it
     * @param detail what was found, for the operator and never for a model
     * @since 0.1
     */
    record Report(String kind, String detail) {

        /** @throws NullPointerException if a component is {@code null} */
        public Report {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(detail, "detail");
        }
    }
}
