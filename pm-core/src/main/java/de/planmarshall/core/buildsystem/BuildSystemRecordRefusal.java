/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.buildsystem;

import java.io.Serial;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A build-system record refused as a whole (Domain Extensions § Catalogues as Data, Validation).
 * <p>
 * The refusal names the record file and the JSON Pointer of the member that broke a rule. The codes are a closed
 * vocabulary: {@link Outcome#BUILD_SYSTEM_RECORD_UNREADABLE} for content that is not JSON or breaks a reader bound,
 * {@link Outcome#BUILD_SYSTEM_RECORD_INVALID} for a document outside its closed schema, and
 * {@link Outcome#UNKNOWN_IMPLEMENTATION} for an implementation id outside the registries handed to the validator.
 *
 * @since 0.1
 */
public final class BuildSystemRecordRefusal extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** Why a build-system record was refused. The set is closed. */
    public enum Outcome {
        /** The file is not JSON, or breaks a bound of the reader. */
        BUILD_SYSTEM_RECORD_UNREADABLE("build_system_record_unreadable"),
        /** The document breaks the closed schema or one of its stated cross-member rules. */
        BUILD_SYSTEM_RECORD_INVALID("build_system_record_invalid"),
        /** An implementation id is not in the registries handed to the validator. */
        UNKNOWN_IMPLEMENTATION("unknown_implementation");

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

    private BuildSystemRecordRefusal(Outcome outcome, String document, String pointer, String detail) {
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
    public static BuildSystemRecordRefusal unreadable(String document, String pointer, String detail) {
        return new BuildSystemRecordRefusal(Outcome.BUILD_SYSTEM_RECORD_UNREADABLE, document, pointer, detail);
    }

    /**
     * @param document the record file, as a representation names it
     * @param pointer  the JSON Pointer of the member that broke a rule
     * @param detail   what is wrong with it
     * @return the refusal
     */
    public static BuildSystemRecordRefusal invalid(String document, String pointer, String detail) {
        return new BuildSystemRecordRefusal(Outcome.BUILD_SYSTEM_RECORD_INVALID, document, pointer, detail);
    }

    /**
     * @param document the record file, as a representation names it
     * @param pointer  the JSON Pointer of the member that names the unknown id
     * @param detail   what is unknown, naming the member and the id
     * @return the refusal
     */
    public static BuildSystemRecordRefusal unknownImplementation(String document, String pointer, String detail) {
        return new BuildSystemRecordRefusal(Outcome.UNKNOWN_IMPLEMENTATION, document, pointer, detail);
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

    /**
     * @param parent the pointer of an object
     * @param member the member name
     * @return the pointer of the member, RFC 6901 escaped
     */
    static String pointer(@Nullable String parent, String member) {
        var base = parent == null ? "" : parent;
        return base + "/" + member.replace("~", "~0").replace("/", "~1");
    }
}
