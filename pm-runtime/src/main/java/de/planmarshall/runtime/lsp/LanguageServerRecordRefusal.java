/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.lsp;

import java.io.Serial;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A language-server record refused as a whole (Domain Extensions § Catalogues as Data, Validation).
 *
 * @since 0.1
 */
public final class LanguageServerRecordRefusal extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** Why a record was refused. The set is closed. */
    public enum Outcome {
        /** The file is not JSON, or breaks a bound of the reader. */
        LANGUAGE_SERVER_RECORD_UNREADABLE("language_server_record_unreadable"),
        /** The document breaks the closed schema. */
        LANGUAGE_SERVER_RECORD_INVALID("language_server_record_invalid");

        private final String code;

        Outcome(String code) {
            this.code = code;
        }

        /** @return the code of the outcome in a representation */
        public String code() {
            return code;
        }
    }

    private final Outcome outcome;
    private final String document;
    private final String pointer;
    private final String detail;

    private LanguageServerRecordRefusal(Outcome outcome, String document, String pointer, String detail) {
        super("%s: %s at '%s': %s".formatted(document, outcome.code(), pointer, detail));
        this.outcome = Objects.requireNonNull(outcome, "outcome");
        this.document = Objects.requireNonNull(document, "document");
        this.pointer = pointer;
        this.detail = detail;
    }

    /**
     * @param document the record file, as a representation names it
     * @param pointer  the JSON Pointer of the value that broke a bound
     * @param detail   why it cannot be read
     * @return the refusal
     */
    public static LanguageServerRecordRefusal unreadable(String document, String pointer, String detail) {
        return new LanguageServerRecordRefusal(Outcome.LANGUAGE_SERVER_RECORD_UNREADABLE, document, pointer, detail);
    }

    /**
     * @param document the record file, as a representation names it
     * @param pointer  the JSON Pointer of the member that broke a rule
     * @param detail   what is wrong with it
     * @return the refusal
     */
    public static LanguageServerRecordRefusal invalid(String document, String pointer, String detail) {
        return new LanguageServerRecordRefusal(Outcome.LANGUAGE_SERVER_RECORD_INVALID, document, pointer, detail);
    }

    /** @return why the record was refused */
    public Outcome outcome() {
        return outcome;
    }

    /** @return the code of {@link #outcome()} in a representation */
    public String code() {
        return outcome.code();
    }

    /** @return the refused record file */
    public String document() {
        return document;
    }

    /** @return the JSON Pointer of the member that broke a rule; empty for a refusal of the file as a whole */
    public String pointer() {
        return pointer;
    }

    /** @return what is wrong, naming the value */
    public String detail() {
        return detail;
    }

    static String pointer(@Nullable String parent, String member) {
        var base = parent == null ? "" : parent;
        return base + "/" + member.replace("~", "~0").replace("/", "~1");
    }
}
