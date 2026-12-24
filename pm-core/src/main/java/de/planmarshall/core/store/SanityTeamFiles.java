/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.config.ConfigConsequenceClass;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonList;
import de.planmarshall.core.role.corpus.JsonValue.JsonNumber;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.role.corpus.JsonValue.JsonString;
import de.planmarshall.core.role.corpus.MalformedJson;

/**
 * The two sanity-check team files under {@code .marshall/sanity/} (Phase Workflows § Sanity Check, Storage; Domain
 * Extensions § Configuration File Kinds, Sanity-check files): {@code dependencies.json}, the baseline of the accepted
 * coordinates with their versions per module, and {@code markers.json}, the accepted marker kinds.
 * <p>
 * Each file has its own closed schema in {@code de/planmarshall/core/store/} ({@link #DEPENDENCIES_SCHEMA} and
 * {@link #MARKERS_SCHEMA}) and the reader mirrors it: an absent file holds nothing, a valid one yields the typed value,
 * and an invalid one is refused {@code config_invalid} naming the file, the closed rule and the detail. The reader never
 * throws a schema error and never reads a path outside the project root. The writer replaces the file atomically,
 * stays inside the project root (a `.marshall/sanity` directory resolving outside it is refused) and only ever writes
 * a document its own reader accepts (its value types refuse a blank coordinate or marker).
 * <p>
 * Both carry the label {@link ConfigConsequenceClass#REFUSE_LIFECYCLE}; the label is metadata of the kind alone: no
 * lifecycle reader consumes a {@code Refused} reading to refuse a lifecycle step yet (the refusal consumer is owed to
 * the assembly).
 *
 * @since 0.1
 */
@UtilityClass
public class SanityTeamFiles {

    /** The directory of the sanity-check team files, relative to the project root. */
    public static final String RELATIVE_DIRECTORY = ".marshall/sanity";

    /** The dependencies baseline file name. */
    public static final String DEPENDENCIES_FILE = "dependencies.json";

    /** The dependencies baseline, relative to the project root. */
    public static final String DEPENDENCIES_RELATIVE = RELATIVE_DIRECTORY + "/" + DEPENDENCIES_FILE;

    /** The accepted marker kinds file name. */
    public static final String MARKERS_FILE = "markers.json";

    /** The one format version both files carry (R13: the format version stays 1). */
    public static final int FORMAT_VERSION = 1;

    /** The finding code of every refused team file. */
    public static final String CONFIG_INVALID = "config_invalid";

    /** The class-path location of the closed dependencies baseline schema. */
    public static final String DEPENDENCIES_SCHEMA = "de/planmarshall/core/store/sanity-dependencies.schema.json";

    /** The class-path location of the closed accepted markers schema. */
    public static final String MARKERS_SCHEMA = "de/planmarshall/core/store/sanity-markers.schema.json";

    /** The largest team file the reader admits, in bytes. */
    public static final long MAX_BYTES = 1024L * 1024;

    /** The detail of a document refused for its size. */
    private static final String OVERSIZED_DETAIL = "the document exceeds " + MAX_BYTES + " bytes";

    /** The rule of a document that is not well-formed JSON. */
    public static final String MALFORMED_DOCUMENT = "malformed_document";

    /** The rule of an empty or blank document. */
    public static final String EMPTY_DOCUMENT = "empty_document";

    /** The rule of a document above {@link #MAX_BYTES}. */
    public static final String OVERSIZED_DOCUMENT = "oversized_document";

    /** The rule of a path that is not a regular file. */
    public static final String NOT_REGULAR_FILE = "not_regular_file";

    /** The rule of a file that cannot be read. */
    public static final String UNREADABLE_DOCUMENT = "unreadable_document";

    /** The rule of a path that lies outside the project root. */
    public static final String OUTSIDE_PROJECT_ROOT = "outside_project_root";

    /** The rule of a member holding a value of the wrong JSON type. */
    public static final String WRONG_MEMBER_TYPE = "wrong_member_type";

    /** The rule of a member not declared by the closed schema. */
    public static final String UNDECLARED_MEMBER = "undeclared_member";

    /** The rule of a required member that is absent. */
    public static final String MISSING_MEMBER = "missing_member";

    /** The rule of a document carrying no {@code format_version}. */
    public static final String MISSING_FORMAT_VERSION = "missing_format_version";

    /** The rule of a {@code format_version} that is not the integer 1. */
    public static final String UNKNOWN_FORMAT_VERSION = "unknown_format_version";

    /** The rule of a string below its minimum length. */
    public static final String BLANK_VALUE = "blank_value";

    private static final String FORMAT_VERSION_MEMBER = "format_version";
    private static final String MODULES = "modules";
    private static final String COORDINATES = "coordinates";
    private static final String ACCEPTED = "accepted";
    private static final String GROUP = "group";
    private static final String ARTIFACT = "artifact";
    private static final String VERSION = "version";
    private static final String SCOPE = "scope";
    private static final String PARAM_DEPENDENCIES = "dependencies";
    private static final String PARAM_MARKERS = "markers";
    private static final String PARAM_PROJECT_ROOT = "projectRoot";
    private static final String SCHEMA_PROPERTIES = "properties";
    private static final String SCHEMA_REQUIRED = "required";
    private static final String SCHEMA_ADDITIONAL_PROPERTIES = "additionalProperties";
    private static final String SCHEMA_ITEMS = "items";
    private static final String MODULE_CONTEXT = "module";
    private static final String COORDINATE_CONTEXT = "coordinate";
    private static final String DEPENDENCIES_ROOT_CONTEXT = "dependencies root";
    private static final String MARKERS_ROOT_CONTEXT = "markers root";

    private static final SchemaShape SCHEMAS = SchemaShape.load();
    private static final Set<String> DEPENDENCIES_ROOT_MEMBERS = SCHEMAS.dependenciesRootMembers();
    private static final List<String> DEPENDENCIES_ROOT_REQUIRED = SCHEMAS.dependenciesRootRequired();
    private static final Set<String> MODULE_MEMBERS = SCHEMAS.moduleMembers();
    private static final List<String> MODULE_REQUIRED = SCHEMAS.moduleRequired();
    private static final Set<String> COORDINATE_MEMBERS = SCHEMAS.coordinateMembers();
    private static final List<String> COORDINATE_REQUIRED = SCHEMAS.coordinateRequired();
    private static final Set<String> MARKERS_ROOT_MEMBERS = SCHEMAS.markersRootMembers();
    private static final List<String> MARKERS_ROOT_REQUIRED = SCHEMAS.markersRootRequired();

    /**
     * The kind of sanity-check team file.
     *
     * @since 0.1
     */
    public enum Kind {

        /** The dependencies baseline {@code dependencies.json}. */
        DEPENDENCIES(DEPENDENCIES_FILE),

        /** The accepted marker kinds {@code markers.json}. */
        MARKERS(MARKERS_FILE);

        private final String fileName;

        Kind(String fileName) {
            this.fileName = fileName;
        }

        /** @return the file's name below {@link #RELATIVE_DIRECTORY} */
        public String fileName() {
            return fileName;
        }

        /**
         * @return the consequence-class label of the kind, {@code refuse_lifecycle}; the label of the kind alone, not
         *         consumed by a lifecycle reader yet
         */
        public ConfigConsequenceClass consequenceClass() {
            return ConfigConsequenceClass.REFUSE_LIFECYCLE;
        }
    }

    /**
     * One accepted third-party coordinate with its version.
     *
     * @param group    the group or scope
     * @param artifact the artifact name
     * @param version  the resolved version
     * @param scope    the dependency scope, empty when the build tool reports none
     * @since 0.1
     */
    @Builder
    public record Coordinate(String group, String artifact, String version, String scope) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if group, artifact or version is empty
         */
        public Coordinate {
            Objects.requireNonNull(group, GROUP);
            Objects.requireNonNull(artifact, ARTIFACT);
            Objects.requireNonNull(version, VERSION);
            Objects.requireNonNull(scope, SCOPE);
            if (group.isEmpty() || artifact.isEmpty() || version.isEmpty()) {
                throw new IllegalArgumentException("a coordinate's group, artifact and version are non-empty");
            }
        }

        /** @return the coordinate identity {@code group:artifact} */
        public String id() {
            return group + ":" + artifact;
        }
    }

    /**
     * The accepted dependencies baseline: per module the accepted coordinates with their versions.
     *
     * @param modules the accepted coordinates by module id
     * @since 0.1
     */
    public record Dependencies(Map<String, List<Coordinate>> modules) {

        /**
         * @throws NullPointerException if the map, a module id or a coordinate list is {@code null}
         */
        public Dependencies {
            Objects.requireNonNull(modules, MODULES);
            var copy = new LinkedHashMap<String, List<Coordinate>>();
            for (var entry : modules.entrySet()) {
                var module = Objects.requireNonNull(entry.getKey(), MODULES);
                copy.put(module, List.copyOf(Objects.requireNonNull(entry.getValue(), module)));
            }
            modules = Collections.unmodifiableMap(copy);
        }

        /** @return a baseline that holds nothing */
        public static Dependencies empty() {
            return new Dependencies(Map.of());
        }

        /**
         * @param module the module id
         * @return the accepted coordinates of that module, or an empty list
         */
        public List<Coordinate> coordinates(String module) {
            return modules.getOrDefault(module, List.of());
        }
    }

    /**
     * The accepted marker kinds of the project.
     *
     * @param accepted the accepted marker literals
     * @since 0.1
     */
    public record Markers(Set<String> accepted) {

        /**
         * @throws NullPointerException     if the set or an entry is {@code null}
         * @throws IllegalArgumentException if an accepted marker is empty
         */
        public Markers {
            Objects.requireNonNull(accepted, ACCEPTED);
            for (var marker : accepted) {
                Objects.requireNonNull(marker, ACCEPTED);
                if (marker.isEmpty()) {
                    throw new IllegalArgumentException("an accepted marker is a non-empty literal");
                }
            }
            accepted = Collections.unmodifiableSet(new TreeSet<>(accepted));
        }

        /** @return a marker file that accepts none */
        public static Markers empty() {
            return new Markers(Set.of());
        }

        /**
         * @param marker a marker literal
         * @return whether the project accepted it for every later occurrence
         */
        public boolean accepts(String marker) {
            return accepted.contains(marker);
        }
    }

    /**
     * One refusal of a sanity-check team file.
     *
     * @param file   the repository-relative file path
     * @param rule   the closed rule the document broke
     * @param detail the human-readable statement of the violation
     * @since 0.1
     */
    public record Refusal(String file, String rule, String detail) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Refusal {
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(rule, "rule");
            Objects.requireNonNull(detail, "detail");
        }

        /** @return the finding code, always {@code config_invalid} */
        public String code() {
            return CONFIG_INVALID;
        }
    }

    /**
     * The outcome of reading the dependencies baseline: absent, present or refused.
     *
     * @since 0.1
     */
    public sealed interface DependenciesReading
            permits DependenciesReading.Absent, DependenciesReading.Present, DependenciesReading.Refused {

        /**
         * The file does not exist; it holds nothing and is no refusal.
         *
         * @since 0.1
         */
        record Absent() implements DependenciesReading {
        }

        /**
         * The file satisfied its closed schema.
         *
         * @param dependencies the parsed baseline
         * @since 0.1
         */
        record Present(Dependencies dependencies) implements DependenciesReading {

            /**
             * @throws NullPointerException if the baseline is {@code null}
             */
            public Present {
                Objects.requireNonNull(dependencies, PARAM_DEPENDENCIES);
            }
        }

        /**
         * The file is refused.
         *
         * @param refusal the refusal naming the file, the rule and the detail
         * @since 0.1
         */
        record Refused(Refusal refusal) implements DependenciesReading {

            /**
             * @throws NullPointerException if the refusal is {@code null}
             */
            public Refused {
                Objects.requireNonNull(refusal, "refusal");
            }
        }
    }

    /**
     * The outcome of reading the accepted markers: absent, present or refused.
     *
     * @since 0.1
     */
    public sealed interface MarkersReading
            permits MarkersReading.Absent, MarkersReading.Present, MarkersReading.Refused {

        /**
         * The file does not exist; it holds nothing and is no refusal.
         *
         * @since 0.1
         */
        record Absent() implements MarkersReading {
        }

        /**
         * The file satisfied its closed schema.
         *
         * @param markers the parsed accepted markers
         * @since 0.1
         */
        record Present(Markers markers) implements MarkersReading {

            /**
             * @throws NullPointerException if the markers are {@code null}
             */
            public Present {
                Objects.requireNonNull(markers, PARAM_MARKERS);
            }
        }

        /**
         * The file is refused.
         *
         * @param refusal the refusal naming the file, the rule and the detail
         * @since 0.1
         */
        record Refused(Refusal refusal) implements MarkersReading {

            /**
             * @throws NullPointerException if the refusal is {@code null}
             */
            public Refused {
                Objects.requireNonNull(refusal, "refusal");
            }
        }
    }

    /**
     * Reads the dependencies baseline {@code .marshall/sanity/dependencies.json} of a project.
     *
     * @param projectRoot the project root
     * @return absent, present with the baseline, or refused
     */
    public static DependenciesReading readDependencies(Path projectRoot) {
        Objects.requireNonNull(projectRoot, PARAM_PROJECT_ROOT);
        var relative = DEPENDENCIES_RELATIVE;
        var loaded = load(projectRoot, relative);
        return switch (loaded) {
            case Loaded.Absent _ -> new DependenciesReading.Absent();
            case Loaded.Refused(var refusal) -> new DependenciesReading.Refused(refusal);
            case Loaded.Content(var bytes) -> parseDependencies(relative, bytes);
        };
    }

    /**
     * Parses the bytes of a dependencies baseline that was not read from the project root, for example the blob of
     * {@code .marshall/sanity/dependencies.json} in the tree at a revision.
     *
     * @param bytes the bytes of the document
     * @return present with the baseline, or refused by the same closed schema and size bound as
     *         {@link #readDependencies(Path)}; never absent
     * @throws NullPointerException if the bytes are {@code null}
     */
    public static DependenciesReading parseDependencies(byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        var relative = DEPENDENCIES_RELATIVE;
        if (bytes.length > MAX_BYTES) {
            return new DependenciesReading.Refused(new Refusal(relative, OVERSIZED_DOCUMENT,
                    OVERSIZED_DETAIL));
        }
        return parseDependencies(relative, bytes);
    }

    /**
     * Reads the accepted markers {@code .marshall/sanity/markers.json} of a project.
     *
     * @param projectRoot the project root
     * @return absent, present with the accepted markers, or refused
     */
    public static MarkersReading readMarkers(Path projectRoot) {
        Objects.requireNonNull(projectRoot, PARAM_PROJECT_ROOT);
        var relative = RELATIVE_DIRECTORY + "/" + MARKERS_FILE;
        var loaded = load(projectRoot, relative);
        return switch (loaded) {
            case Loaded.Absent _ -> new MarkersReading.Absent();
            case Loaded.Refused(var refusal) -> new MarkersReading.Refused(refusal);
            case Loaded.Content(var bytes) -> parseMarkers(relative, bytes);
        };
    }

    /**
     * Writes the dependencies baseline {@code .marshall/sanity/dependencies.json}, replacing an existing file
     * atomically.
     *
     * @param projectRoot  the project root
     * @param dependencies the baseline to write
     * @throws IllegalArgumentException if the serialized document exceeds {@link #MAX_BYTES}
     * @throws UncheckedIOException     if the file cannot be written
     */
    public static void writeDependencies(Path projectRoot, Dependencies dependencies) {
        Objects.requireNonNull(dependencies, PARAM_DEPENDENCIES);
        write(projectRoot, DEPENDENCIES_FILE, serializeDependencies(dependencies));
    }

    /**
     * Writes the accepted markers {@code .marshall/sanity/markers.json}, replacing an existing file atomically.
     *
     * @param projectRoot the project root
     * @param markers     the accepted markers to write
     * @throws IllegalArgumentException if the serialized document exceeds {@link #MAX_BYTES}
     * @throws UncheckedIOException     if the file cannot be written
     */
    public static void writeMarkers(Path projectRoot, Markers markers) {
        Objects.requireNonNull(markers, PARAM_MARKERS);
        write(projectRoot, MARKERS_FILE, serializeMarkers(markers));
    }

    /**
     * Serializes a dependencies baseline into its closed JSON text, modules and coordinates in sorted order.
     *
     * @param dependencies the baseline
     * @return the JSON text ending in a newline
     */
    public static String serializeDependencies(Dependencies dependencies) {
        Objects.requireNonNull(dependencies, PARAM_DEPENDENCIES);
        var text = new StringBuilder();
        text.append("{\n  \"").append(FORMAT_VERSION_MEMBER).append("\": ").append(FORMAT_VERSION)
                .append(",\n  \"").append(MODULES).append("\": {");
        var modules = new TreeMap<>(dependencies.modules());
        var firstModule = true;
        for (var entry : modules.entrySet()) {
            if (!firstModule) {
                text.append(",");
            }
            firstModule = false;
            text.append("\n    ").append(new JsonString(entry.getKey()).toJson()).append(": {\n      \"")
                    .append(COORDINATES).append("\": [");
            var sorted = entry.getValue().stream().sorted(COORDINATE_ORDER).toList();
            for (var index = 0; index < sorted.size(); index++) {
                if (index > 0) {
                    text.append(",");
                }
                var coordinate = sorted.get(index);
                var object = new LinkedHashMap<String, JsonValue>();
                object.put(GROUP, new JsonString(coordinate.group()));
                object.put(ARTIFACT, new JsonString(coordinate.artifact()));
                object.put(VERSION, new JsonString(coordinate.version()));
                object.put(SCOPE, new JsonString(coordinate.scope()));
                text.append("\n        ").append(new JsonObject(object).toJson());
            }
            if (!sorted.isEmpty()) {
                text.append("\n      ");
            }
            text.append("]\n    }");
        }
        if (!modules.isEmpty()) {
            text.append("\n  ");
        }
        text.append("}\n}\n");
        return text.toString();
    }

    /**
     * Serializes accepted markers into their closed JSON text, in sorted order.
     *
     * @param markers the accepted markers
     * @return the JSON text ending in a newline
     */
    public static String serializeMarkers(Markers markers) {
        Objects.requireNonNull(markers, PARAM_MARKERS);
        var accepted = new ArrayList<JsonValue>();
        for (var marker : new TreeSet<>(markers.accepted())) {
            accepted.add(new JsonString(marker));
        }
        var root = new LinkedHashMap<String, JsonValue>();
        root.put(FORMAT_VERSION_MEMBER, new JsonNumber(BigDecimal.valueOf(FORMAT_VERSION), true));
        root.put(ACCEPTED, new JsonList(accepted));
        return new JsonObject(root).toJson() + "\n";
    }

    private static final Comparator<Coordinate> COORDINATE_ORDER = Comparator.comparing(Coordinate::group)
            .thenComparing(Coordinate::artifact).thenComparing(Coordinate::version).thenComparing(Coordinate::scope);

    private sealed interface Loaded permits Loaded.Absent, Loaded.Refused, Loaded.Content {

        record Absent() implements Loaded {
        }

        record Refused(Refusal refusal) implements Loaded {
        }

        record Content(byte[] bytes) implements Loaded {

            @Override
            public boolean equals(Object other) {
                return other instanceof Content(var that) && Arrays.equals(bytes, that);
            }

            @Override
            public int hashCode() {
                return Arrays.hashCode(bytes);
            }

            @Override
            public String toString() {
                return "Content" + Arrays.toString(bytes);
            }
        }
    }

    @Builder
    private record SchemaShape(Set<String> dependenciesRootMembers, List<String> dependenciesRootRequired,
    Set<String> moduleMembers, List<String> moduleRequired, Set<String> coordinateMembers,
    List<String> coordinateRequired, Set<String> markersRootMembers, List<String> markersRootRequired) {

        static SchemaShape load() {
            var dependencies = schema(PARAM_DEPENDENCIES, DEPENDENCIES_SCHEMA);
            var dependenciesProperties = properties(dependencies, DEPENDENCIES_ROOT_CONTEXT);
            var modules = object(member(dependenciesProperties, MODULES), MODULES);
            var module = object(member(modules, SCHEMA_ADDITIONAL_PROPERTIES), MODULE_CONTEXT);
            var moduleProperties = properties(module, MODULE_CONTEXT);
            var coordinates = object(member(moduleProperties, COORDINATES), COORDINATES);
            var coordinate = object(member(coordinates, SCHEMA_ITEMS), COORDINATE_CONTEXT);
            var markers = schema(PARAM_MARKERS, MARKERS_SCHEMA);
            var markersProperties = properties(markers, MARKERS_ROOT_CONTEXT);
            return new SchemaShape(Set.copyOf(dependenciesProperties.keySet()),
                    required(dependencies, DEPENDENCIES_ROOT_CONTEXT), Set.copyOf(moduleProperties.keySet()),
                    required(module, MODULE_CONTEXT), Set.copyOf(properties(coordinate, COORDINATE_CONTEXT).keySet()),
                    required(coordinate, COORDINATE_CONTEXT), Set.copyOf(markersProperties.keySet()),
                    required(markers, MARKERS_ROOT_CONTEXT));
        }

        private static Map<String, JsonValue> schema(String name, String resource) {
            try (var stream = SanityTeamFiles.class.getClassLoader().getResourceAsStream(resource)) {
                if (stream == null) {
                    throw new IllegalStateException("the " + name + " schema resource " + resource
                            + " is not on the class path");
                }
                return object(JsonValue.parse(stream.readAllBytes()), name + " schema");
            } catch (IOException e) {
                throw new IllegalStateException("the " + name + " schema resource " + resource + " cannot be read", e);
            }
        }

        private static Map<String, JsonValue> properties(Map<String, JsonValue> schema, String context) {
            return object(member(schema, SCHEMA_PROPERTIES), context + " properties");
        }

        private static Map<String, JsonValue> object(JsonValue value, String name) {
            if (value instanceof JsonObject(var members)) {
                return members;
            }
            throw new IllegalStateException("the " + name + " is not an object");
        }

        private static JsonValue member(Map<String, JsonValue> members, String name) {
            var value = members.get(name);
            if (value == null) {
                throw new IllegalStateException("the schema carries no " + name);
            }
            return value;
        }

        private static List<String> required(Map<String, JsonValue> schema, String context) {
            if (!(member(schema, SCHEMA_REQUIRED) instanceof JsonList(var items))) {
                throw new IllegalStateException("the " + context + " required member is not an array");
            }
            var names = new ArrayList<String>();
            for (var item : items) {
                if (!(item instanceof JsonString(var name))) {
                    throw new IllegalStateException("a " + context + " required entry is not a string");
                }
                names.add(name);
            }
            return List.copyOf(names);
        }
    }

    private static Loaded load(Path projectRoot, String relative) {
        Path file;
        try {
            file = projectRoot.resolve(relative);
        } catch (InvalidPathException _) {
            return new Loaded.Refused(new Refusal(relative, NOT_REGULAR_FILE, "the path is not a valid file path"));
        }
        try {
            if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
                return new Loaded.Absent();
            }
            if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
                return new Loaded.Refused(new Refusal(relative, UNREADABLE_DOCUMENT, "the path cannot be inspected"));
            }
            var canonical = file.toRealPath();
            var canonicalRoot = projectRoot.toRealPath();
            if (!canonical.startsWith(canonicalRoot)) {
                return new Loaded.Refused(
                        new Refusal(relative, OUTSIDE_PROJECT_ROOT, "the file lies outside the project root"));
            }
            if (hasSymbolicLink(projectRoot, relative) || Files.isSymbolicLink(file)) {
                return new Loaded.Refused(
                        new Refusal(relative, NOT_REGULAR_FILE, "the path is a symbolic link"));
            }
            if (!Files.isRegularFile(canonical, LinkOption.NOFOLLOW_LINKS)) {
                return new Loaded.Refused(new Refusal(relative, NOT_REGULAR_FILE, "the path is not a regular file"));
            }
            var size = Files.size(canonical);
            if (size == 0) {
                return new Loaded.Refused(new Refusal(relative, EMPTY_DOCUMENT, "the document is empty"));
            }
            if (size > MAX_BYTES) {
                return new Loaded.Refused(new Refusal(relative, OVERSIZED_DOCUMENT,
                        OVERSIZED_DETAIL));
            }
            var bytes = Files.readAllBytes(canonical);
            if (bytes.length > MAX_BYTES) {
                return new Loaded.Refused(new Refusal(relative, OVERSIZED_DOCUMENT,
                        OVERSIZED_DETAIL));
            }
            if (new String(bytes, StandardCharsets.UTF_8).isBlank()) {
                return new Loaded.Refused(new Refusal(relative, EMPTY_DOCUMENT, "the document is empty"));
            }
            return new Loaded.Content(bytes);
        } catch (IOException _) {
            return new Loaded.Refused(new Refusal(relative, UNREADABLE_DOCUMENT, "the file cannot be resolved or read"));
        }
    }

    private static boolean hasSymbolicLink(Path projectRoot, String relative) {
        var current = projectRoot;
        for (var component : Path.of(relative)) {
            current = current.resolve(component.toString());
            if (Files.isSymbolicLink(current)) {
                return true;
            }
        }
        return false;
    }

    private static DependenciesReading parseDependencies(String relative, byte[] bytes) {
        JsonValue document;
        try {
            document = JsonValue.parse(bytes);
        } catch (MalformedJson _) {
            return new DependenciesReading.Refused(new Refusal(relative, MALFORMED_DOCUMENT,
                    "the document is not well-formed JSON"));
        }
        if (!(document instanceof JsonObject(var members))) {
            return refusedDependencies(relative, WRONG_MEMBER_TYPE, "the document is not a JSON object");
        }
        var undeclared = undeclared(relative, members, DEPENDENCIES_ROOT_MEMBERS, "the document");
        if (undeclared.isPresent()) {
            return new DependenciesReading.Refused(undeclared.get());
        }
        var rootRefusal = dependenciesRootRefusal(relative, members);
        if (rootRefusal.isPresent()) {
            return new DependenciesReading.Refused(rootRefusal.get());
        }
        if (!(members.get(MODULES) instanceof JsonObject(var moduleEntries))) {
            return refusedDependencies(relative, WRONG_MEMBER_TYPE, "modules is not an object");
        }
        var modules = new LinkedHashMap<String, List<Coordinate>>();
        for (var entry : moduleEntries.entrySet()) {
            var parsed = parseModule(relative, entry.getKey(), entry.getValue());
            if (parsed.refusal().isPresent()) {
                return new DependenciesReading.Refused(parsed.refusal().get());
            }
            modules.put(entry.getKey(), parsed.coordinates());
        }
        return new DependenciesReading.Present(new Dependencies(modules));
    }

    private static Optional<Refusal> dependenciesRootRefusal(String relative, Map<String, JsonValue> members) {
        for (var required : DEPENDENCIES_ROOT_REQUIRED) {
            if (!members.containsKey(required)) {
                return Optional.of(new Refusal(relative,
                        FORMAT_VERSION_MEMBER.equals(required) ? MISSING_FORMAT_VERSION : MISSING_MEMBER,
                        "the document carries no " + required));
            }
            if (FORMAT_VERSION_MEMBER.equals(required)) {
                var versionRefusal = validFormatVersion(members.get(FORMAT_VERSION_MEMBER));
                if (versionRefusal.isPresent()) {
                    return Optional.of(new Refusal(relative, UNKNOWN_FORMAT_VERSION, versionRefusal.get()));
                }
            }
        }
        return Optional.empty();
    }

    private record ModuleResult(List<Coordinate> coordinates, Optional<Refusal> refusal) {
    }

    private static String moduleLabel(String moduleName) {
        return "module '" + moduleName + "'";
    }

    private static ModuleResult parseModule(String relative, String moduleName, JsonValue value) {
        if (!(value instanceof JsonObject(var members))) {
            return new ModuleResult(List.of(), Optional.of(
                    new Refusal(relative, WRONG_MEMBER_TYPE, moduleLabel(moduleName) + " is not an object")));
        }
        var undeclared = undeclared(relative, members, MODULE_MEMBERS, moduleLabel(moduleName));
        if (undeclared.isPresent()) {
            return new ModuleResult(List.of(), undeclared);
        }
        for (var required : MODULE_REQUIRED) {
            if (!members.containsKey(required)) {
                return new ModuleResult(List.of(), Optional.of(
                        new Refusal(relative, MISSING_MEMBER,
                                moduleLabel(moduleName) + " carries no " + required)));
            }
        }
        if (!(members.get(COORDINATES) instanceof JsonList(var elements))) {
            return new ModuleResult(List.of(), Optional.of(
                    new Refusal(relative, WRONG_MEMBER_TYPE, "coordinates of " + moduleLabel(moduleName)
                            + " is not an array")));
        }
        var coordinates = new ArrayList<Coordinate>();
        for (var element : elements) {
            if (!(element instanceof JsonObject(var coordinateMembers))) {
                return new ModuleResult(List.of(), Optional.of(
                        new Refusal(relative, WRONG_MEMBER_TYPE, "a coordinate of " + moduleLabel(moduleName)
                                + " is not an object")));
            }
            var result = parseCoordinate(relative, coordinateMembers);
            if (result instanceof CoordinateResult.Refused(var refusal)) {
                return new ModuleResult(List.of(), Optional.of(refusal));
            }
            coordinates.add(((CoordinateResult.Valid) result).coordinate());
        }
        return new ModuleResult(List.copyOf(coordinates), Optional.empty());
    }

    private sealed interface CoordinateResult permits CoordinateResult.Valid, CoordinateResult.Refused {

        record Valid(Coordinate coordinate) implements CoordinateResult {
        }

        record Refused(Refusal refusal) implements CoordinateResult {
        }
    }

    private static CoordinateResult parseCoordinate(String relative, Map<String, JsonValue> members) {
        var undeclared = undeclared(relative, members, COORDINATE_MEMBERS, "a coordinate");
        if (undeclared.isPresent()) {
            return new CoordinateResult.Refused(undeclared.get());
        }
        for (var required : COORDINATE_REQUIRED) {
            if (!members.containsKey(required)) {
                return new CoordinateResult.Refused(
                        new Refusal(relative, MISSING_MEMBER, "a coordinate carries no " + required));
            }
            if (!(members.get(required) instanceof JsonString(var text))) {
                return new CoordinateResult.Refused(
                        new Refusal(relative, WRONG_MEMBER_TYPE, "a coordinate's " + required + " is not a string"));
            }
            if (!SCOPE.equals(required) && text.isEmpty()) {
                return new CoordinateResult.Refused(
                        new Refusal(relative, BLANK_VALUE, "a coordinate's " + required + " is empty"));
            }
        }
        return new CoordinateResult.Valid(new Coordinate(
                ((JsonString) members.get(GROUP)).value(), ((JsonString) members.get(ARTIFACT)).value(),
                ((JsonString) members.get(VERSION)).value(), ((JsonString) members.get(SCOPE)).value()));
    }

    private static MarkersReading parseMarkers(String relative, byte[] bytes) {
        JsonValue document;
        try {
            document = JsonValue.parse(bytes);
        } catch (MalformedJson _) {
            return new MarkersReading.Refused(new Refusal(relative, MALFORMED_DOCUMENT,
                    "the document is not well-formed JSON"));
        }
        if (!(document instanceof JsonObject(var members))) {
            return refusedMarkers(relative, WRONG_MEMBER_TYPE, "the document is not a JSON object");
        }
        var undeclared = undeclared(relative, members, MARKERS_ROOT_MEMBERS, "the document");
        if (undeclared.isPresent()) {
            return new MarkersReading.Refused(undeclared.get());
        }
        var rootRefusal = markersRootRefusal(relative, members);
        if (rootRefusal.isPresent()) {
            return new MarkersReading.Refused(rootRefusal.get());
        }
        if (!(members.get(ACCEPTED) instanceof JsonList(var elements))) {
            return refusedMarkers(relative, WRONG_MEMBER_TYPE, "accepted is not an array");
        }
        var accepted = new TreeSet<String>();
        for (var element : elements) {
            if (!(element instanceof JsonString(var marker))) {
                return refusedMarkers(relative, WRONG_MEMBER_TYPE, "an accepted entry is not a string");
            }
            if (marker.isEmpty()) {
                return refusedMarkers(relative, BLANK_VALUE, "an accepted entry is empty");
            }
            accepted.add(marker);
        }
        return new MarkersReading.Present(new Markers(accepted));
    }

    private static Optional<Refusal> markersRootRefusal(String relative, Map<String, JsonValue> members) {
        for (var required : MARKERS_ROOT_REQUIRED) {
            if (!members.containsKey(required)) {
                return Optional.of(new Refusal(relative,
                        FORMAT_VERSION_MEMBER.equals(required) ? MISSING_FORMAT_VERSION : MISSING_MEMBER,
                        "the document carries no " + required));
            }
            if (FORMAT_VERSION_MEMBER.equals(required)) {
                var versionRefusal = validFormatVersion(members.get(FORMAT_VERSION_MEMBER));
                if (versionRefusal.isPresent()) {
                    return Optional.of(new Refusal(relative, UNKNOWN_FORMAT_VERSION, versionRefusal.get()));
                }
            }
        }
        return Optional.empty();
    }

    private static Optional<String> validFormatVersion(JsonValue value) {
        if (!(value instanceof JsonNumber(var number, _))
                || number.compareTo(BigDecimal.valueOf(FORMAT_VERSION)) != 0) {
            return Optional.of("the format_version is not the integer " + FORMAT_VERSION);
        }
        return Optional.empty();
    }

    private static Optional<Refusal> undeclared(String relative, Map<String, JsonValue> members,
            Set<String> allowed, String context) {
        for (var name : members.keySet()) {
            if (!allowed.contains(name)) {
                return Optional.of(new Refusal(relative, UNDECLARED_MEMBER,
                        context + " carries the undeclared member '" + name + "'"));
            }
        }
        return Optional.empty();
    }

    private static DependenciesReading refusedDependencies(String relative, String rule, String detail) {
        return new DependenciesReading.Refused(new Refusal(relative, rule, detail));
    }

    private static MarkersReading refusedMarkers(String relative, String rule, String detail) {
        return new MarkersReading.Refused(new Refusal(relative, rule, detail));
    }

    private static void write(Path projectRoot, String fileName, String content) {
        Objects.requireNonNull(projectRoot, PARAM_PROJECT_ROOT);
        var bytes = content.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_BYTES) {
            throw new IllegalArgumentException("the sanity team file exceeds " + MAX_BYTES + " bytes");
        }
        var directory = projectRoot.resolve(RELATIVE_DIRECTORY);
        var marshall = projectRoot.resolve(".marshall");
        try {
            var canonicalRoot = projectRoot.toRealPath();
            if (hasSymbolicLink(projectRoot, RELATIVE_DIRECTORY)
                    || hasSymbolicLink(projectRoot, RELATIVE_DIRECTORY + "/" + fileName)) {
                throw new IllegalArgumentException(
                        "the sanity team-file path is a symbolic link: " + directory.resolve(fileName));
            }
            if (Files.exists(marshall, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(marshall)) {
                checkInside(canonicalRoot, marshall);
            }
            if (Files.exists(directory, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(directory)) {
                checkInside(canonicalRoot, directory);
            }
            Files.createDirectories(directory);
            var canonicalDirectory = directory.toRealPath();
            checkInside(canonicalRoot, canonicalDirectory);
            var temporary = Files.createTempFile(canonicalDirectory, fileName, ".tmp");
            try {
                Files.write(temporary, bytes, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
                try (var channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                    channel.force(true);
                }
                Files.move(temporary, canonicalDirectory.resolve(fileName), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
                SyncedFiles.forceDirectory(canonicalDirectory);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Sanity team file cannot be written: " + directory.resolve(fileName), e);
        }
    }

    private static void checkInside(Path canonicalRoot, Path directory) throws IOException {
        var canonical = directory.toRealPath();
        if (!canonical.startsWith(canonicalRoot)) {
            throw new IllegalArgumentException(
                    "the sanity team-file directory lies outside the project root: " + directory);
        }
    }
}
