/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.architecture;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonList;
import de.planmarshall.core.role.corpus.JsonValue.JsonNumber;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.role.corpus.JsonValue.JsonString;
import de.planmarshall.core.role.corpus.MalformedJson;

/**
 * The closed, degrading reader of the architecture enrichment file
 * {@code .marshall/project-architecture/<module>/enriched.json} (Domain Extensions § Configuration File Kinds,
 * Architecture enrichment; PM-WATCH-EXT-43).
 * <p>
 * The reader answers one of three closed readings: {@link Reading.Absent} when the file does not exist,
 * {@link Reading.Present} with the parsed enrichment as an opaque {@link JsonValue} when the document satisfies the
 * closed schema {@code de/planmarshall/core/architecture/enriched.schema.json}, and {@link Reading.Refused} with a
 * {@link Refusal} naming the file and the rule when it does not. It never throws a schema error and never reads a file
 * outside the project root; a file that is not a regular file, an empty or oversized document, a malformed document,
 * an undeclared member, a missing required member, a wrong member type, an unknown {@code format_version} or a value
 * outside a closed enumeration is a refusal naming its file and its rule (R13: the format version stays 1).
 * <p>
 * The refusal travels in the {@code modules/{module_id}} query result as a typed member of the module answer, so the
 * module is answered without its enrichment and the caller that reads the answer alone sees why.
 *
 * @since 0.1
 */
@UtilityClass
public final class EnrichmentFile {

    /** The directory of the project's architecture enrichment files, relative to the project root. */
    public static final String RELATIVE_DIRECTORY = ".marshall/project-architecture";

    /** The one format version the enrichment file carries (R13). */
    public static final int FORMAT_VERSION = 1;

    /** The largest enrichment document the reader admits, in bytes. */
    public static final long MAX_BYTES = 1024L * 1024;

    /** The class-path location of the closed enrichment schema. */
    public static final String SCHEMA = "de/planmarshall/core/architecture/enriched.schema.json";

    /**
     * The outcome of reading one enrichment file: absent, present or refused.
     *
     * @since 0.1
     */
    public sealed interface Reading permits Reading.Absent, Reading.Present, Reading.Refused {

        /**
         * No enrichment file exists for the module; this is not a refusal.
         *
         * @param file the repository-relative file path
         * @since 0.1
         */
        record Absent(String file) implements Reading {

            /**
             * @throws NullPointerException if the file is {@code null}
             */
            public Absent {
                Objects.requireNonNull(file);
            }
        }

        /**
         * The enrichment document satisfied the closed schema.
         *
         * @param file       the repository-relative file path
         * @param enrichment the parsed document as an opaque JSON value
         * @since 0.1
         */
        record Present(String file, JsonValue enrichment) implements Reading {

            /**
             * @throws NullPointerException if a component is {@code null}
             */
            public Present {
                Objects.requireNonNull(file);
                Objects.requireNonNull(enrichment);
            }
        }

        /**
         * The enrichment file was refused.
         *
         * @param refusal the refusal naming the file and the rule
         * @since 0.1
         */
        record Refused(Refusal refusal) implements Reading {

            /**
             * @throws NullPointerException if the refusal is {@code null}
             */
            public Refused {
                Objects.requireNonNull(refusal);
            }
        }
    }

    /**
     * One refusal: the file that was refused and the closed rule it broke.
     *
     * @param file   the repository-relative file path
     * @param rule   the closed rule identifier
     * @param detail the human-readable statement of the violation
     * @since 0.1
     */
    public record Refusal(String file, String rule, String detail) {

        /** The document carries a member the closed schema does not declare. */
        public static final String UNDECLARED_MEMBER = "undeclared_member";

        /** The document carries no {@code format_version}. */
        public static final String MISSING_FORMAT_VERSION = "missing_format_version";

        /** The document's {@code format_version} is not the integer 1. */
        public static final String UNKNOWN_FORMAT_VERSION = "unknown_format_version";

        /** A member carries a value of the wrong JSON type. */
        public static final String WRONG_MEMBER_TYPE = "wrong_member_type";

        /** A required member is absent. */
        public static final String MISSING_MEMBER = "missing_member";

        /** A value is outside a closed enumeration. */
        public static final String INVALID_VALUE = "invalid_value";

        /** The document is empty. */
        public static final String EMPTY_DOCUMENT = "empty_document";

        /** The document exceeds {@link EnrichmentFile#MAX_BYTES}. */
        public static final String OVERSIZED_DOCUMENT = "oversized_document";

        /** The path is not a regular file. */
        public static final String NOT_REGULAR_FILE = "not_regular_file";

        /** The document is not well-formed JSON. */
        public static final String MALFORMED_DOCUMENT = "malformed_document";

        /** The file cannot be read. */
        public static final String UNREADABLE_DOCUMENT = "unreadable_document";

        /** The file lies outside the project root. */
        public static final String OUTSIDE_PROJECT_ROOT = "outside_project_root";

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Refusal {
            Objects.requireNonNull(file);
            Objects.requireNonNull(rule);
            Objects.requireNonNull(detail);
        }
    }

    private static final String FORMAT_VERSION_MEMBER = "format_version";

    private static final String RESPONSIBILITY = "responsibility";

    private static final String RESPONSIBILITY_REASONING = "responsibility_reasoning";

    private static final String PURPOSE = "purpose";

    private static final String PURPOSE_REASONING = "purpose_reasoning";

    private static final String REASONING = "reasoning";

    private static final String KEY_PACKAGES = "key_packages";

    private static final String PACKAGE = "package";

    private static final String DESCRIPTION = "description";

    private static final String COMPONENTS = "components";

    private static final String EMPTY_DETAIL = "the document is empty";

    private static final String NOT_STRING_DETAIL = " is not a string";

    private static final String OVERSIZED_DETAIL = "the document exceeds " + MAX_BYTES + " bytes";

    private static final Set<String> DOCUMENT_MEMBERS = Set.of(FORMAT_VERSION_MEMBER, RESPONSIBILITY,
            RESPONSIBILITY_REASONING, PURPOSE, PURPOSE_REASONING, REASONING, KEY_PACKAGES);

    private static final Set<String> STRING_MEMBERS = Set.of(RESPONSIBILITY_REASONING, PURPOSE_REASONING, REASONING);

    private static final Set<String> PACKAGE_MEMBERS = Set.of(PACKAGE, DESCRIPTION, COMPONENTS);

    private static final Set<String> PURPOSES = Set.of("library", "extension", "deployment", "runtime", "parent",
            "bom", "integration-tests", "benchmark");

    /**
     * @param module the module the enrichment file belongs to
     * @return the repository-relative path of the module's enrichment file
     */
    public static String relativePath(String module) {
        Objects.requireNonNull(module);
        return RELATIVE_DIRECTORY + "/" + module + "/enriched.json";
    }

    /**
     * Reads one module's enrichment file through the closed schema, never throwing a schema error.
     *
     * @param projectRoot the confined project root
     * @param module      the module the enrichment file belongs to
     * @return absent, present with the opaque enrichment, or refused naming the file and the rule
     */
    public static Reading read(Path projectRoot, String module) {
        Objects.requireNonNull(projectRoot);
        Objects.requireNonNull(module);
        var relative = relativePath(module);
        Path file;
        try {
            file = projectRoot.resolve(relative);
        } catch (InvalidPathException _) {
            return refused(relative, Refusal.NOT_REGULAR_FILE, "the path is not a valid file path");
        }
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return new Reading.Absent(relative);
        }
        Path canonical;
        Path canonicalRoot;
        try {
            canonical = file.toRealPath();
            canonicalRoot = projectRoot.toRealPath();
        } catch (IOException _) {
            return refused(relative, Refusal.NOT_REGULAR_FILE, "the path cannot be resolved");
        }
        if (!canonical.startsWith(canonicalRoot)) {
            return refused(relative, Refusal.OUTSIDE_PROJECT_ROOT, "the file lies outside the project root");
        }
        if (!Files.isRegularFile(canonical)) {
            return refused(relative, Refusal.NOT_REGULAR_FILE, "the path is not a regular file");
        }
        long size;
        try {
            size = Files.size(canonical);
        } catch (IOException _) {
            return refused(relative, Refusal.UNREADABLE_DOCUMENT, "the file size cannot be read");
        }
        if (size == 0) {
            return refused(relative, Refusal.EMPTY_DOCUMENT, EMPTY_DETAIL);
        }
        if (size > MAX_BYTES) {
            return refused(relative, Refusal.OVERSIZED_DOCUMENT, OVERSIZED_DETAIL);
        }
        byte[] bytes;
        try (var stream = Files.newInputStream(canonical)) {
            bytes = stream.readNBytes((int) Math.min(MAX_BYTES + 1, Integer.MAX_VALUE));
        } catch (IOException _) {
            return refused(relative, Refusal.UNREADABLE_DOCUMENT, "the file cannot be read");
        }
        if (bytes.length > MAX_BYTES) {
            return refused(relative, Refusal.OVERSIZED_DOCUMENT, OVERSIZED_DETAIL);
        }
        if (new String(bytes, StandardCharsets.UTF_8).isBlank()) {
            return refused(relative, Refusal.EMPTY_DOCUMENT, EMPTY_DETAIL);
        }
        JsonValue document;
        try {
            document = JsonValue.parse(bytes);
        } catch (MalformedJson e) {
            return refused(relative, Refusal.MALFORMED_DOCUMENT, e.getMessage());
        }
        var violation = validate(document);
        if (violation.isPresent()) {
            return refused(relative, violation.get().rule(), violation.get().detail());
        }
        return new Reading.Present(relative, document);
    }

    private record Violation(String rule, String detail) {
    }

    private static Optional<Violation> validate(JsonValue document) {
        if (!(document instanceof JsonObject(var members))) {
            return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE, "the document is not a JSON object"));
        }
        var undeclared = undeclaredMember(members, DOCUMENT_MEMBERS, "the document");
        if (undeclared.isPresent()) {
            return undeclared;
        }
        return validateFormatVersion(members)
                .or(() -> validateResponsibility(members))
                .or(() -> validateStringMembers(members))
                .or(() -> validatePurpose(members))
                .or(() -> validateKeyPackages(members));
    }

    private static Optional<Violation> undeclaredMember(Map<String, JsonValue> members, Set<String> allowed,
            String context) {
        for (var name : members.keySet()) {
            if (!allowed.contains(name)) {
                return Optional.of(new Violation(Refusal.UNDECLARED_MEMBER,
                        context + " carries the undeclared member '" + name + "'"));
            }
        }
        return Optional.empty();
    }

    private static Optional<Violation> validateFormatVersion(Map<String, JsonValue> members) {
        var version = members.get(FORMAT_VERSION_MEMBER);
        if (version == null) {
            return Optional.of(new Violation(Refusal.MISSING_FORMAT_VERSION,
                    "the document carries no " + FORMAT_VERSION_MEMBER));
        }
        if (!(version instanceof JsonNumber(var formatValue, boolean integral)) || !integral
                || formatValue.compareTo(BigDecimal.valueOf(FORMAT_VERSION)) != 0) {
            return Optional.of(new Violation(Refusal.UNKNOWN_FORMAT_VERSION,
                    "the " + FORMAT_VERSION_MEMBER + " is not the integer " + FORMAT_VERSION));
        }
        return Optional.empty();
    }

    private static Optional<Violation> validateResponsibility(Map<String, JsonValue> members) {
        if (!members.containsKey(RESPONSIBILITY)) {
            return Optional.of(new Violation(Refusal.MISSING_MEMBER, "the document carries no " + RESPONSIBILITY));
        }
        if (!(members.get(RESPONSIBILITY) instanceof JsonString)) {
            return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE, RESPONSIBILITY + NOT_STRING_DETAIL));
        }
        return Optional.empty();
    }

    private static Optional<Violation> validateStringMembers(Map<String, JsonValue> members) {
        for (var name : STRING_MEMBERS) {
            var value = members.get(name);
            if (value != null && !(value instanceof JsonString)) {
                return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE, name + NOT_STRING_DETAIL));
            }
        }
        return Optional.empty();
    }

    private static Optional<Violation> validatePurpose(Map<String, JsonValue> members) {
        var purpose = members.get(PURPOSE);
        if (purpose == null) {
            return Optional.empty();
        }
        if (!(purpose instanceof JsonString(var purposeValue))) {
            return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE, PURPOSE + NOT_STRING_DETAIL));
        }
        if (!PURPOSES.contains(purposeValue)) {
            return Optional.of(new Violation(Refusal.INVALID_VALUE,
                    PURPOSE + " '" + purposeValue + "' is not in the closed enumeration"));
        }
        return Optional.empty();
    }

    private static Optional<Violation> validateKeyPackages(Map<String, JsonValue> members) {
        var keyPackages = members.get(KEY_PACKAGES);
        if (keyPackages == null) {
            return Optional.empty();
        }
        if (!(keyPackages instanceof JsonList(var packages))) {
            return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE, KEY_PACKAGES + " is not an array"));
        }
        for (var entry : packages) {
            var violation = validatePackage(entry);
            if (violation.isPresent()) {
                return violation;
            }
        }
        return Optional.empty();
    }

    private static Optional<Violation> validatePackage(JsonValue entry) {
        if (!(entry instanceof JsonObject(var members))) {
            return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE,
                    "a " + KEY_PACKAGES + " entry is not an object"));
        }
        var undeclared = undeclaredMember(members, PACKAGE_MEMBERS, "a " + KEY_PACKAGES + " entry");
        if (undeclared.isPresent()) {
            return undeclared;
        }
        return validatePackageRequired(members).or(() -> validateComponents(members));
    }

    private static Optional<Violation> validatePackageRequired(Map<String, JsonValue> members) {
        for (var required : List.of(PACKAGE, DESCRIPTION)) {
            if (!members.containsKey(required)) {
                return Optional.of(new Violation(Refusal.MISSING_MEMBER,
                        "a " + KEY_PACKAGES + " entry carries no " + required));
            }
            if (!(members.get(required) instanceof JsonString)) {
                return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE,
                        "the " + KEY_PACKAGES + " " + required + NOT_STRING_DETAIL));
            }
        }
        return Optional.empty();
    }

    private static Optional<Violation> validateComponents(Map<String, JsonValue> members) {
        var components = members.get(COMPONENTS);
        if (components == null) {
            return Optional.empty();
        }
        if (!(components instanceof JsonList(var list))) {
            return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE,
                    "the " + KEY_PACKAGES + " " + COMPONENTS + " is not an array"));
        }
        for (var component : list) {
            if (!(component instanceof JsonString)) {
                return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE,
                        "a " + KEY_PACKAGES + " component is not a string"));
            }
        }
        return Optional.empty();
    }

    private static Reading refused(String file, String rule, String detail) {
        return new Reading.Refused(new Refusal(file, rule, detail));
    }
}
