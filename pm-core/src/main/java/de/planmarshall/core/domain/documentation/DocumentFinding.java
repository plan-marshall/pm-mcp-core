/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain.documentation;

import java.util.Objects;
import java.util.OptionalInt;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One finding of a documentation domain verb (Domain Extensions § Documentation Domain Verbs): the document it was
 * found in, the line it was found on where one applies, its severity, the stable rule that names the defect and what
 * is wrong.
 * <p>
 * The shape is closed and separate from {@code Finding} (which has no rule member) and from {@code ContentViolation}
 * (which has no file or severity): the verbs carry five members and no caller tells findings apart by their message
 * (ADR core-domain/006).
 *
 * @param file     the document, repository-relative where the verb knows the root
 * @param line     the 1-based line the finding applies to; {@code null} where it concerns no single line
 * @param severity the severity of the finding
 * @param rule     the stable rule key; a caller tells findings apart by it, never by the message
 * @param message  what is wrong, naming the offending content
 * @since 0.1
 */
@Builder
public record DocumentFinding(String file, @Nullable Integer line, Severity severity, String rule, String message) {

    /**
     * @throws NullPointerException     if the file, severity, rule or message is {@code null}
     * @throws IllegalArgumentException if the line is present but not at least 1
     */
    public DocumentFinding {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(rule, "rule");
        Objects.requireNonNull(message, "message");
        if (line != null && line < 1) {
            throw new IllegalArgumentException("line must be at least 1: " + line);
        }
    }

    /**
     * @return the line, absent where the finding concerns no single line
     */
    public OptionalInt lineNumber() {
        return line == null ? OptionalInt.empty() : OptionalInt.of(line);
    }

    /**
     * The severity of a documentation domain finding.
     *
     * @since 0.1
     */
    public enum Severity {
        /** A warning the document renders with. */
        WARNING("warning"),
        /** An error that fails the document. */
        ERROR("error");

        private final String wireName;

        Severity(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the severity in a representation */
        public String wireName() {
            return wireName;
        }
    }
}
