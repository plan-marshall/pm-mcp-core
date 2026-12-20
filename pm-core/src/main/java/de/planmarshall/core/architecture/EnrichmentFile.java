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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonBoolean;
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
 * stays 1). A module id outside the identifier grammar (a {@code /}, a {@code ..} or any other character the grammar
 * does not admit) is refused as {@code invalid_module_id} before any path is built.
 * <p>
 * The document rules are read from the schema resource at class-load time — the declared properties, their JSON
 * types, {@code const}, {@code enum}, {@code required}, {@code additionalProperties} and nested {@code items} — so a
 * property the schema adds is validated without a code change for those keywords and their supported types, and the
 * differential test in {@code EnrichmentFileSchemaParityTest} holds the two validators to agreement on them; a keyword
 * outside a supported combination (for example {@code const} on a boolean-typed node) is not enforced. The reader adds
 * only what a JSON Schema cannot state here: the stable {@code module_path} subject binding, the file-level refusals,
 * the module-id grammar check and the missing-versus-unknown {@code format_version} distinction.
 * <p>
 * The read is confined: the requested path is resolved to its real path and refused when the real path leaves the real
 * project root, and a symbolic link that already exists when the path is resolved is followed by that resolution and
 * read when its target lies inside the root. The file is then re-opened from the canonical root through a
 * {@link SecureDirectoryStream} with {@link LinkOption#NOFOLLOW_LINKS} at every component, which is the bound against
 * a component replaced by a link after the containment check; that replacement race is not exercised by a test (the
 * real path is resolved before the secure open). A filesystem whose directory streams are not secure streams (or whose
 * paths cannot be resolved) refuses the present file as {@code unreadable_document} rather than reading it unbound.
 * <p>
 * The refusal travels in the {@code modules/{module_id}} query result as a typed member of the module answer, so the
 * module is answered without its enrichment and the caller that reads the answer alone sees why.
 *
 * @since 0.1
 */
@UtilityClass
public final class EnrichmentFile {

    /** The directory of the project's architecture enrichment files, relative to the project root. */
    public static final String RELATIVE_DIRECTORY = String.join("/", ".marshall", "project-architecture");

    /** The one format version the enrichment file carries (R13). */
    public static final int FORMAT_VERSION = 1;

    /** The largest enrichment document the reader admits, in bytes. */
    public static final long MAX_BYTES = 1024L * 1024;

    /** The class-path location of the closed enrichment schema. */
    public static final String SCHEMA =
            String.join("/", "de", "planmarshall", "core", "architecture", "enriched.schema.json");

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

        /** The module id is outside the identifier grammar or carries a traversal. */
        public static final String INVALID_MODULE_ID = "invalid_module_id";

        /** The enrichment path is not a valid path of the file system. */
        public static final String INVALID_PATH = "invalid_path";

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

    private static final String REPOSITORY_WIDE_TEST_MODULE_MEMBER = "repository_wide_test_module";

    private static final String EMPTY_DETAIL = "the document is empty";

    private static final String OVERSIZED_DETAIL = "the document exceeds " + MAX_BYTES + " bytes";

    private static final String SCHEMA_TYPE = "type";

    private static final String SCHEMA_CONST = "const";

    private static final String SCHEMA_ADDITIONAL_PROPERTIES = "additionalProperties";

    private static final String SCHEMA_PROPERTIES = "properties";

    private static final String SCHEMA_REQUIRED = "required";

    private static final String SCHEMA_ITEMS = "items";

    private static final String SCHEMA_ENUM = "enum";

    /** The identifier grammar of a module id (identifiers.adoc, {@code module_id}). */
    private static final Pattern MODULE_ID = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_.-]{0,56}$");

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
     * Reads one module's repository-wide test-module override from its persisted enrichment file.
     *
     * @param projectRoot the confined project root
     * @param module      the module id the enrichment file belongs to
     * @param modulePath  the stable repository-relative path of that module
     * @return the declared override; empty when the file is absent or refused or declares no override
     */
    public static Optional<Boolean> repositoryWideTestModuleOverride(Path projectRoot, String module,
            String modulePath) {
        return switch (read(projectRoot, module, modulePath)) {
            case Reading.Present(_, var document) -> repositoryWideTestModuleOverride(document);
            case Reading.Absent _, Reading.Refused _ -> Optional.empty();
        };
    }

    /**
     * @param document the parsed enrichment document
     * @return the declared repository-wide test-module override; empty when the document declares none
     */
    public static Optional<Boolean> repositoryWideTestModuleOverride(JsonValue document) {
        if (document instanceof JsonObject(var members)
                && members.get(REPOSITORY_WIDE_TEST_MODULE_MEMBER) instanceof JsonBoolean(var value)) {
            return Optional.of(value);
        }
        return Optional.empty();
    }

    /**
     * Reads one module's enrichment file through the closed schema, never throwing a schema error.
     *
     * @param projectRoot the confined project root
     * @param module      the module id the enrichment file belongs to; refused as {@code invalid_module_id} when it is
     *                    outside the identifier grammar
     * @param modulePath  the stable repository-relative path of that module
     * @return absent, present with the opaque enrichment, or refused naming the file and the rule
     */
    public static Reading read(Path projectRoot, String module, String modulePath) {
        Objects.requireNonNull(projectRoot);
        Objects.requireNonNull(module);
        Objects.requireNonNull(modulePath);
        if (!MODULE_ID.matcher(module).matches()) {
            return refused(RELATIVE_DIRECTORY, Refusal.INVALID_MODULE_ID,
                    "the module id '" + module + "' is outside the identifier grammar");
        }
        var relative = relativePath(module);
        Path file;
        try {
            file = projectRoot.resolve(relative);
        } catch (InvalidPathException _) {
            return refused(relative, Refusal.INVALID_PATH, "the path is not a valid file path");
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

    /**
     * One node of the closed schema as the reader parses it: its JSON type, an optional {@code const}, the closed
     * {@code enum} values, whether additional properties are refused, the required members and the nested property and
     * item nodes. Every rule the validator applies is read from this tree, never restated in Java.
     */
    @Builder
    private record SchemaNode(@Nullable String type, @Nullable JsonValue constValue, Set<String> enumValues,
    boolean additionalProperties, List<String> required, Map<String, SchemaNode> properties,
    @Nullable SchemaNode items) {

        static SchemaNode parse(JsonValue value, String name) {
            if (!(value instanceof JsonObject(var members))) {
                throw new IllegalStateException("the schema " + name + " is not an object");
            }
            var type = members.get(SCHEMA_TYPE) instanceof JsonString(var declared) ? declared : null;
            var constValue = members.get(SCHEMA_CONST);
            if (type == null && constValue == null) {
                throw new IllegalStateException("the schema " + name + " declares neither a type nor a const");
            }
            var enumValues = members.get(SCHEMA_ENUM) instanceof JsonList(var list)
                    ? Set.copyOf(strings(list)) : Set.<String>of();
            var additional = true;
            if (members.get(SCHEMA_ADDITIONAL_PROPERTIES) instanceof JsonBoolean(var allowed)) {
                additional = allowed;
            }
            var required = members.get(SCHEMA_REQUIRED) instanceof JsonList(var list)
                    ? strings(list) : List.<String>of();
            var properties = new LinkedHashMap<String, SchemaNode>();
            if (members.get(SCHEMA_PROPERTIES) instanceof JsonObject(var declared)) {
                declared.forEach((propertyName, propertyValue) -> properties.put(propertyName,
                        parse(propertyValue, name + "." + propertyName)));
            }
            var items = members.get(SCHEMA_ITEMS) instanceof JsonValue itemValue
                    ? parse(itemValue, name + "[]") : null;
            return new SchemaNode(type, constValue, enumValues, additional, required,
                    Collections.unmodifiableMap(new LinkedHashMap<>(properties)), items);
        }
    }

    private record SchemaShape(SchemaNode root, BigDecimal formatVersion) {

        static SchemaShape load() {
            try (var stream = EnrichmentFile.class.getClassLoader().getResourceAsStream(SCHEMA)) {
                if (stream == null) {
                    throw new IllegalStateException("the schema resource " + SCHEMA + " is not on the class path");
                }
                var root = SchemaNode.parse(JsonValue.parse(stream.readAllBytes()), "the schema");
                var formatVersion = root.properties().get(FORMAT_VERSION_MEMBER);
                if (formatVersion == null
                        || !(formatVersion.constValue() instanceof JsonNumber(var value, boolean integral))
                        || !integral) {
                    throw new IllegalStateException("the schema const of " + FORMAT_VERSION_MEMBER + " is not an integer");
                }
                return new SchemaShape(root, value);
            } catch (IOException e) {
                throw new IllegalStateException("the schema resource cannot be read", e);
            }
        }
    }

    private static Optional<Violation> validate(JsonValue document, String modulePath) {
        if (!(document instanceof JsonObject(var members))) {
            return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE, "the document is not a JSON object"));
        }
        var undeclared = undeclaredMember(members, SHAPE.root(), "the document");
        if (undeclared.isPresent()) {
            return undeclared;
        }
        return validateFormatVersion(members)
                .or(() -> validateNode(document, SHAPE.root(), "the document"))
                .or(() -> validateSubject(members, modulePath));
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

    private static Optional<Violation> undeclaredMember(Map<String, JsonValue> members, SchemaNode node,
            String label) {
        if (node.additionalProperties()) {
            return Optional.empty();
        }
        for (var name : members.keySet()) {
            if (!node.properties().containsKey(name)) {
                return Optional.of(new Violation(Refusal.UNDECLARED_MEMBER,
                        label + " carries the undeclared member '" + name + "'"));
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
        if (!(version instanceof JsonNumber(var formatValue, boolean _))
                || formatValue.compareTo(SHAPE.formatVersion()) != 0) {
            return Optional.of(new Violation(Refusal.UNKNOWN_FORMAT_VERSION,
                    "the " + FORMAT_VERSION_MEMBER + " is not " + SHAPE.formatVersion()));
        }
        return Optional.empty();
    }

    private static Optional<Violation> validateNode(JsonValue value, SchemaNode node, String label) {
        if (node.type() == null) {
            return constantMatches(value, node.constValue()) ? Optional.empty()
                    : Optional.of(new Violation(Refusal.INVALID_VALUE, label + " is not the declared constant"));
        }
        return switch (node.type()) {
            case "object" -> validateObject(value, node, label);
            case "array" -> validateArray(value, node, label);
            case "string" -> validateString(value, node, label);
            case "boolean" -> value instanceof JsonBoolean ? Optional.empty()
                    : Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE, label + " is not a boolean"));
            case "integer", "number" -> validateNumber(value, node, label);
            default -> throw new IllegalStateException("the schema carries the unsupported type " + node.type());
        };
    }

    private static Optional<Violation> validateObject(JsonValue value, SchemaNode node, String label) {
        if (!(value instanceof JsonObject(var members))) {
            return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE, label + " is not an object"));
        }
        var undeclared = undeclaredMember(members, node, label);
        if (undeclared.isPresent()) {
            return undeclared;
        }
        for (var required : node.required()) {
            if (!members.containsKey(required)) {
                return Optional.of(new Violation(Refusal.MISSING_MEMBER, label + " carries no " + required));
            }
        }
        for (var entry : node.properties().entrySet()) {
            var memberValue = members.get(entry.getKey());
            if (memberValue == null || FORMAT_VERSION_MEMBER.equals(entry.getKey())
                    && node == SHAPE.root()) {
                continue;
            }
            var violation = validateNode(memberValue, entry.getValue(),
                    memberLabel(label, entry.getKey()));
            if (violation.isPresent()) {
                return violation;
            }
        }
        return Optional.empty();
    }

    private static String memberLabel(String label, String member) {
        return "the document".equals(label) ? member : label + " " + member;
    }

    private static Optional<Violation> validateArray(JsonValue value, SchemaNode node, String label) {
        if (!(value instanceof JsonList(var list))) {
            return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE, label + " is not an array"));
        }
        if (node.items() == null) {
            return Optional.empty();
        }
        var itemLabel = "key_packages".equals(label) ? "a key_packages entry" : label + " entry";
        for (var element : list) {
            var violation = validateNode(element, node.items(), itemLabel);
            if (violation.isPresent()) {
                return violation;
            }
        }
        return Optional.empty();
    }

    private static Optional<Violation> validateString(JsonValue value, SchemaNode node, String label) {
        if (!(value instanceof JsonString(var text))) {
            return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE, label + " is not a string"));
        }
        if (!node.enumValues().isEmpty() && !node.enumValues().contains(text)) {
            return Optional.of(new Violation(Refusal.INVALID_VALUE,
                    label + " '" + text + "' is not in the closed enumeration"));
        }
        if (node.constValue() != null && !constantMatches(value, node.constValue())) {
            return Optional.of(new Violation(Refusal.INVALID_VALUE, label + " is not the declared constant"));
        }
        return Optional.empty();
    }

    private static Optional<Violation> validateNumber(JsonValue value, SchemaNode node, String label) {
        if (!(value instanceof JsonNumber(var _, boolean integral))
                || "integer".equals(node.type()) && !integral) {
            return Optional.of(new Violation(Refusal.WRONG_MEMBER_TYPE, label + " is not a number"));
        }
        if (node.constValue() != null && !constantMatches(value, node.constValue())) {
            return Optional.of(new Violation(Refusal.INVALID_VALUE, label + " is not the declared constant"));
        }
        return Optional.empty();
    }

    private static boolean constantMatches(JsonValue value, @Nullable JsonValue expected) {
        if (expected == null) {
            return true;
        }
        if (value instanceof JsonNumber(var actual, boolean _) && expected instanceof JsonNumber(var wanted, boolean _)) {
            return actual.compareTo(wanted) == 0;
        }
        return value.equals(expected);
    }

    private static List<String> strings(List<JsonValue> list) {
        return list.stream().filter(JsonString.class::isInstance).map(JsonString.class::cast)
                .map(JsonString::value).toList();
    }

    private static Reading refused(String file, String rule, String detail) {
        return new Reading.Refused(new Refusal(file, rule, detail));
    }
}
