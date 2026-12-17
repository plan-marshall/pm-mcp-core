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
import java.nio.channels.Channels;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.SecureDirectoryStream;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.Builder;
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
 * an undeclared member, a missing required member, a wrong member type, an unknown {@code format_version}, a value
 * outside a closed enumeration, a document whose stable {@code module_path} names another module or a file that
 * cannot be read through the checked directory is a refusal naming its file and its rule (R13: the format version
 * stays 1).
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

        /** The document's stable module path names another module than the queried one. */
        public static final String SUBJECT_MISMATCH = "subject_mismatch";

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

    private static final String MODULE_PATH_MEMBER = "module_path";

    private static final String PURPOSE = "purpose";

    private static final String KEY_PACKAGES = "key_packages";

    private static final String COMPONENTS_KEY = "components";

    private static final String SCHEMA_PROPERTIES = "properties";

    private static final String SCHEMA_REQUIRED = "required";

    private static final String SCHEMA_ITEMS = "items";

    private static final String SCHEMA_ENUM = "enum";

    private static final String SCHEMA_TYPE = "type";

    private static final String SCHEMA_STRING = "string";

    private static final String EMPTY_DETAIL = "the document is empty";

    private static final String NOT_STRING_DETAIL = " is not a string";

    private static final String OVERSIZED_DETAIL = "the document exceeds " + MAX_BYTES + " bytes";

    private static final SchemaShape SHAPE = SchemaShape.load();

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
     * @param module      the module id the enrichment file belongs to
     * @param modulePath  the stable repository-relative path of that module
     * @return absent, present with the opaque enrichment, or refused naming the file and the rule
     */
    public static Reading read(Path projectRoot, String module, String modulePath) {
        Objects.requireNonNull(projectRoot);
        Objects.requireNonNull(module);
        Objects.requireNonNull(modulePath);
        var relative = relativePath(module);
        Path file;
        try {
            file = projectRoot.resolve(relative);
        } catch (InvalidPathException _) {
            return refused(relative, Refusal.NOT_REGULAR_FILE, "the path is not a valid file path");
        }
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
            return new Reading.Absent(relative);
        }
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return refused(relative, Refusal.UNREADABLE_DOCUMENT, "the path cannot be inspected");
        }
        Path canonical;
        Path canonicalRoot;
        try {
            canonical = file.toRealPath();
            canonicalRoot = projectRoot.toRealPath();
        } catch (IOException _) {
            return refused(relative, Refusal.UNREADABLE_DOCUMENT, "the path cannot be resolved");
        }
        if (!canonical.startsWith(canonicalRoot)) {
            return refused(relative, Refusal.OUTSIDE_PROJECT_ROOT, "the file lies outside the project root");
        }
        BasicFileAttributes attributes;
        try {
            attributes = Files.readAttributes(canonical, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (IOException _) {
            return refused(relative, Refusal.UNREADABLE_DOCUMENT, "the file attributes cannot be read");
        }
        if (!attributes.isRegularFile()) {
            return refused(relative, Refusal.NOT_REGULAR_FILE, "the path is not a regular file");
        }
        var size = attributes.size();
        if (size == 0) {
            return refused(relative, Refusal.EMPTY_DOCUMENT, EMPTY_DETAIL);
        }
        if (size > MAX_BYTES) {
            return refused(relative, Refusal.OVERSIZED_DOCUMENT, OVERSIZED_DETAIL);
        }
        byte[] bytes;
        try {
            bytes = readBound(canonicalRoot, canonical);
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
        var violation = validate(document, modulePath);
        if (violation.isPresent()) {
            return refused(relative, violation.get().rule(), violation.get().detail());
        }
        return new Reading.Present(relative, document);
    }

    private static byte[] readBound(Path canonicalRoot, Path canonical) throws IOException {
        var relative = canonicalRoot.relativize(canonical);
        if (relative.getNameCount() == 0) {
            throw new IOException("the enrichment path is not below the project root");
        }
        try (var rootStream = Files.newDirectoryStream(canonicalRoot)) {
            if (!(rootStream instanceof SecureDirectoryStream<Path> secureRoot)) {
                throw new IOException("the file system cannot bind the read to the checked directory");
            }
            return readSecure(secureRoot, relative, 0);
        }
    }

    private static byte[] readSecure(SecureDirectoryStream<Path> directory, Path relative, int index)
            throws IOException {
        var name = relative.getName(index);
        if (index == relative.getNameCount() - 1) {
            try (var channel = directory.newByteChannel(name,
                    Set.<OpenOption>of(StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS));
                    var stream = Channels.newInputStream(channel)) {
                return stream.readNBytes((int) Math.min(MAX_BYTES + 1, Integer.MAX_VALUE));
            }
        }
        try (var next = directory.newDirectoryStream(name, LinkOption.NOFOLLOW_LINKS)) {
            return readSecure(next, relative, index + 1);
        }
    }

    private record Violation(String rule, String detail) {
    }

    private static Optional<Violation> validate(JsonValue document, String modulePath) {
        if (!(document instanceof JsonObject(var members))) {
            return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE, "the document is not a JSON object"));
        }
        var undeclared = undeclaredMember(members, SHAPE.members(), "the document");
        if (undeclared.isPresent()) {
            return undeclared;
        }
        return validateFormatVersion(members)
                .or(() -> validateRequiredMembers(members))
                .or(() -> validateStringMembers(members))
                .or(() -> validateSubject(members, modulePath))
                .or(() -> validatePurpose(members))
                .or(() -> validateKeyPackages(members));
    }

    private static Optional<Violation> validateSubject(Map<String, JsonValue> members, String expectedModulePath) {
        if (!(members.get(MODULE_PATH_MEMBER) instanceof JsonString(var actual))) {
            return Optional.empty();
        }
        if (!PathAttributionMerge.normalizeSpelling(actual)
                .equals(PathAttributionMerge.normalizeSpelling(expectedModulePath))) {
            return Optional.of(new Violation(Refusal.SUBJECT_MISMATCH,
                    "the " + MODULE_PATH_MEMBER + " does not name the queried module"));
        }
        return Optional.empty();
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

    private static Optional<Violation> validateRequiredMembers(Map<String, JsonValue> members) {
        for (var name : SHAPE.required()) {
            if (FORMAT_VERSION_MEMBER.equals(name)) {
                continue;
            }
            var value = members.get(name);
            if (value == null) {
                return Optional.of(new Violation(Refusal.MISSING_MEMBER, "the document carries no " + name));
            }
            if (SHAPE.stringMembers().contains(name) && !(value instanceof JsonString)) {
                return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE, name + NOT_STRING_DETAIL));
            }
        }
        return Optional.empty();
    }

    private static Optional<Violation> validateStringMembers(Map<String, JsonValue> members) {
        for (var name : SHAPE.stringMembers()) {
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
        if (!SHAPE.purposes().contains(purposeValue)) {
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
        var undeclared = undeclaredMember(members, SHAPE.packageMembers(), "a " + KEY_PACKAGES + " entry");
        if (undeclared.isPresent()) {
            return undeclared;
        }
        return validatePackageRequired(members).or(() -> validateComponents(members));
    }

    private static Optional<Violation> validatePackageRequired(Map<String, JsonValue> members) {
        for (var required : SHAPE.packageRequired()) {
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
        var components = members.get(COMPONENTS_KEY);
        if (components == null) {
            return Optional.empty();
        }
        if (!(components instanceof JsonList(var list))) {
            return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE,
                    "the " + KEY_PACKAGES + " " + COMPONENTS_KEY + " is not an array"));
        }
        for (var component : list) {
            if (!(component instanceof JsonString)) {
                return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE,
                        "a " + KEY_PACKAGES + " component is not a string"));
            }
        }
        return Optional.empty();
    }

    @Builder
    private record SchemaShape(Set<String> members, List<String> required, Set<String> stringMembers,
            Set<String> packageMembers, List<String> packageRequired, Set<String> purposes) {

        static SchemaShape load() {
            try (var stream = EnrichmentFile.class.getClassLoader().getResourceAsStream(SCHEMA)) {
                if (stream == null) {
                    throw new IllegalStateException("the schema resource " + SCHEMA + " is not on the class path");
                }
                var root = object(JsonValue.parse(stream.readAllBytes()), "the schema");
                var properties = object(requiredMember(root, SCHEMA_PROPERTIES), SCHEMA_PROPERTIES);
                var required = strings(arrayMember(root, SCHEMA_REQUIRED));
                var stringMembers = new TreeSet<String>();
                for (var entry : properties.members().entrySet()) {
                    if (isStringProperty(entry.getValue())) {
                        stringMembers.add(entry.getKey());
                    }
                }
                var purpose = object(requiredMember(properties, PURPOSE), PURPOSE);
                var purposes = Set.copyOf(strings(arrayMember(purpose, SCHEMA_ENUM)));
                var keyPackages = object(requiredMember(properties, KEY_PACKAGES), KEY_PACKAGES);
                var items = object(requiredMember(keyPackages, SCHEMA_ITEMS), SCHEMA_ITEMS);
                var packageProperties = object(requiredMember(items, SCHEMA_PROPERTIES),
                        "package properties");
                var packageRequired = strings(arrayMember(items, SCHEMA_REQUIRED));
                return new SchemaShape(Set.copyOf(properties.members().keySet()), List.copyOf(required),
                        Set.copyOf(stringMembers), Set.copyOf(packageProperties.members().keySet()),
                        List.copyOf(packageRequired), purposes);
            } catch (IOException e) {
                throw new IllegalStateException("the schema resource cannot be read", e);
            }
        }

        private static boolean isStringProperty(JsonValue value) {
            return value instanceof JsonObject property
                    && property.get(SCHEMA_TYPE).filter(JsonString.class::isInstance).map(JsonString.class::cast)
                            .map(JsonString::value).filter(SCHEMA_STRING::equals).isPresent();
        }

        private static JsonObject object(JsonValue value, String name) {
            if (value instanceof JsonObject object) {
                return object;
            }
            throw new IllegalStateException("the schema " + name + " is not an object");
        }

        private static JsonValue requiredMember(JsonObject object, String name) {
            return object.get(name).orElseThrow(() -> new IllegalStateException("the schema carries no " + name));
        }

        private static JsonList arrayMember(JsonObject object, String name) {
            if (requiredMember(object, name) instanceof JsonList list) {
                return list;
            }
            throw new IllegalStateException("the schema " + name + " is not an array");
        }

        private static List<String> strings(JsonList list) {
            return list.elements().stream().filter(JsonString.class::isInstance).map(JsonString.class::cast)
                    .map(JsonString::value).toList();
        }
    }

    private static Reading refused(String file, String rule, String detail) {
        return new Reading.Refused(new Refusal(file, rule, detail));
    }
}
