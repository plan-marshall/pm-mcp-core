/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.io.Serial;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * A domain descriptor refused as a whole (Domain Extensions § Core Architectural Invariants; Core Domain Developer
 * Guide, The Descriptor and Its Validation).
 * <p>
 * A descriptor is never applied in part: the refusal names the file and the JSON Pointer of the member that broke a
 * rule, so the operator can go to the one key. The codes are a closed vocabulary of the loader:
 * {@link Outcome#DESCRIPTOR_UNREADABLE} for content that is not JSON or breaks a bound of the reader,
 * {@link Outcome#DESCRIPTOR_INVALID} for a document outside its closed schema, and
 * {@link Outcome#DESCRIPTOR_UNRESOLVED} for a {@code domain_id} that does not match its file, an {@code additive_to}
 * that names no descriptor, or an {@code additive_to} cycle.
 *
 * @since 0.1
 */
public final class DomainDescriptorRefusal extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** Why a descriptor was refused. The set is closed. */
    public enum Outcome {
        /** The file is not JSON, or breaks a bound of the reader. */
        DESCRIPTOR_UNREADABLE("descriptor_unreadable"),
        /** The document breaks the closed schema or one of its stated cross-member rules. */
        DESCRIPTOR_INVALID("descriptor_invalid"),
        /** The descriptor's identity cannot be resolved: file mismatch, unknown parent, or a cycle. */
        DESCRIPTOR_UNRESOLVED("descriptor_unresolved"),
        /** A skill or implementation id is not in the registries handed to the validator. */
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

    /** The typed rule a refusal of {@link Outcome#DESCRIPTOR_INVALID} names, for callers that classify it. */
    public enum Reason {
        /** A refusal outside the named label rules. */
        NONE,
        /** An optional skill carries no technology. */
        OPTIONAL_SKILL_WITHOUT_TECHNOLOGY,
        /** A descriptor that is a technology carries no applicability rule. */
        TECHNOLOGY_DETECTION_RULE,
        /** A {@code kit.skills} record names no listed skill of its descriptor. */
        ORPHAN_KIT_SKILL
    }

    private final Outcome outcome;
    private final Reason reason;
    private final String document;
    private final String pointer;
    private final String detail;

    private DomainDescriptorRefusal(Outcome outcome, Reason reason, String document, String pointer, String detail) {
        super("%s: %s at '%s': %s".formatted(document, outcome.code(), pointer, detail));
        this.outcome = outcome;
        this.reason = Objects.requireNonNull(reason, "reason");
        this.document = Objects.requireNonNull(document, "document");
        this.pointer = pointer;
        this.detail = detail;
    }

    /**
     * @param document the descriptor file, as a representation names it
     * @param detail   why it cannot be read
     * @return the refusal
     */
    public static DomainDescriptorRefusal unreadable(String document, String detail) {
        return new DomainDescriptorRefusal(Outcome.DESCRIPTOR_UNREADABLE, Reason.NONE, document, "", detail);
    }

    /**
     * @param document the descriptor file, as a representation names it
     * @param pointer  the JSON Pointer of the value that broke a bound; empty where the bound is the file's
     * @param detail   why it cannot be read
     * @return the refusal
     */
    public static DomainDescriptorRefusal unreadable(String document, String pointer, String detail) {
        return new DomainDescriptorRefusal(Outcome.DESCRIPTOR_UNREADABLE, Reason.NONE, document, pointer, detail);
    }

    /**
     * @param document the descriptor file, as a representation names it
     * @param pointer  the JSON Pointer of the member that broke a rule
     * @param detail   what is wrong with it
     * @return the refusal
     */
    public static DomainDescriptorRefusal invalid(String document, String pointer, String detail) {
        return invalid(document, pointer, Reason.NONE, detail);
    }

    /**
     * @param document the descriptor file, as a representation names it
     * @param pointer  the JSON Pointer of the member that broke a rule
     * @param reason   the typed label rule the refusal names
     * @param detail   what is wrong with it
     * @return the refusal
     */
    public static DomainDescriptorRefusal invalid(String document, String pointer, Reason reason, String detail) {
        return new DomainDescriptorRefusal(Outcome.DESCRIPTOR_INVALID, reason, document, pointer, detail);
    }

    /**
     * @param document the descriptor file, as a representation names it
     * @param pointer  the JSON Pointer of the value that cannot be resolved
     * @param detail   what cannot be resolved
     * @return the refusal
     */
    public static DomainDescriptorRefusal unresolved(String document, String pointer, String detail) {
        return new DomainDescriptorRefusal(Outcome.DESCRIPTOR_UNRESOLVED, Reason.NONE, document, pointer, detail);
    }

    /**
     * @param document the descriptor file, as a representation names it
     * @param pointer  the JSON Pointer of the member that names the unknown id
     * @param detail   what is unknown, naming the member and the id
     * @return the refusal
     */
    public static DomainDescriptorRefusal unknownImplementation(String document, String pointer, String detail) {
        return new DomainDescriptorRefusal(Outcome.UNKNOWN_IMPLEMENTATION, Reason.NONE, document, pointer, detail);
    }

    /** @return why the descriptor was refused */
    public Outcome outcome() {
        return outcome;
    }

    /** @return the typed rule a {@link Outcome#DESCRIPTOR_INVALID} refusal names; {@link Reason#NONE} otherwise */
    public Reason reason() {
        return reason;
    }

    /** @return the code of {@link #outcome()} in a representation */
    public String code() {
        return outcome.code();
    }

    /** @return the refused descriptor file */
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
