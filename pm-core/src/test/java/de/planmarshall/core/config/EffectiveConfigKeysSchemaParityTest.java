/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;

/**
 * Pins {@link EffectiveConfigKeys} to the closed schemas of Store Schemas 07 and 08 (R10): walks the three configuration
 * schemas and asserts, key by key, the effective-key set, each value domain and the existence of a compiled default.
 * <p>
 * The walk is the one of the plan's Decision 3: an internal {@code $ref} is resolved and its members are keys of their
 * own, an {@code allOf} of the operator file's {@code $defs/settings} contributes its members at the root, and a map node
 * (a {@code propertyNames} with an {@code additionalProperties} schema) contributes the wildcard segment {@code *}. An
 * external {@code $ref} contributes the referenced definition's domain and no member keys, because those members are
 * another store's.
 * <p>
 * The walk's {@code guardUnsupported} refuses a construct it would not enumerate. It does not list {@code propertyNames}
 * (the map form above), {@code not} or {@code pattern}. The domains it compares are COARSE: a {@code not} that excludes
 * values and a {@code pattern} that narrows a string are not modelled, so a change to either restriction is not caught
 * here, and the schemas may use them (the workflow schema's {@code not} excludes two order values). A construct that
 * changes the coarse type or a declared enumeration is refused rather than skipped.
 * <p>
 * Two external references are read: the review-bot registry record from this module's resources, and
 * {@code machine-config.json}'s {@code cleanup_duration} from {@code pm-runtime}'s resources. The second is read by path
 * relative to this module's base directory, because {@code pm-core} depends on no other module of the product and the
 * file is not on this module's class path.
 */
@DisplayName("Effective configuration key schema parity")
class EffectiveConfigKeysSchemaParityTest {

    private static final String CONFIG_DIRECTORY = "de/planmarshall/core/config/";

    /**
     * The machine-config schema of `pm-runtime`, read because the cleanup duration's definition is its. The path is
     * relative to the working directory, which Maven sets to this module's base directory for a Surefire run, and to
     * the repository root nowhere: a runner that starts the JVM elsewhere must set the working directory to the module
     * (or the test fails with the {@link java.io.UncheckedIOException} that names the path). The reader is
     * {@link #parseMachineConfig()}; the class Javadoc states why the file is read by path and not from the class path.
     */
    private static final String MACHINE_CONFIG =
            "../pm-runtime/src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json";
    private static final String REVIEW_BOT_REGISTRY = "de/planmarshall/core/findings/review-bot-registry.schema.json";
    private static final String SCHEMA_PREFIX = "https://cuioss.de/plan-marshall-mcp/schemas/";

    /** The three configuration files that hold configuration values, by file stem and resource name. */
    private static final Map<String, String> FILES = files();

    /**
     * The nodes whose compiled default the schema states only in its description: the fragment the description must
     * still contain, so a reworded or removed sentence forces a reclassification.
     */
    private static final Map<String, String> PROSE_DEFAULTS = Map.of(
            "project.review.optional_bots", "Default []",
            "project.review.operator_paths", "Default []",
            "workflow.plan.phase-5-execute.per_deliverable_verbs", "Default [\"compile\", \"module-tests\"]",
            "local-config.commit_trailer", "compiled default plan-marshall",
            "local-config.envelope_budget_tokens", "compiled fallback 400000");

    /**
     * The nodes whose description mentions a default that is NOT compiled: the fragment that states which kind of
     * default it is, so a reworded sentence forces a reclassification as well.
     */
    private static final Map<String, String> STATED_BUT_NOT_COMPILED = Map.of(
            "project.base_branch", "derived from origin/HEAD",
            "project.review.required_bots", "No default",
            "workflow.plan.phase-5-execute.final_verification", "derived from the build systems",
            "workflow.plan.phase-6-finalize.project_steps.*.order", "default steps",
            "local-config.integrations.provenance", "No machine default");

    /** The four file-metadata members the table leaves out, each with what they are instead. */
    private static final Map<String, String> LEFT_OUT = Map.of(
            "project.format_version", "the format version of the team file",
            "workflow.format_version", "the format version of the team file",
            "local-config.format_version", "the format version of the operator file",
            "local-config.revision", "the write revision of the operator file");

    private static final Pattern MENTIONS_DEFAULT =
            Pattern.compile("\\b(default|fallback)\\b", Pattern.CASE_INSENSITIVE);

    /** The one key whose schema admits {@code null} beside its type; every other type list is refused. */
    private static final String NULLABLE_KEY = "local-config.integrations.provenance.credential_key";

    @Test
    @DisplayName("Should hold exactly the keys of the three configuration schemas")
    void shouldHoldExactlyTheSchemaKeys() {
        var expected = new LinkedHashSet<>(walk().keySet());
        expected.removeAll(LEFT_OUT.keySet());
        var actual = new LinkedHashSet<String>();
        EffectiveConfigKeys.all().forEach(key -> actual.add(key.key()));

        assertEquals(expected.size(), EffectiveConfigKeys.all().size(),
                "The table should register every key once");
        assertEquals(new TreeSet<>(expected), new TreeSet<>(actual),
                "The table should hold exactly the schema keys");
    }

    @Test
    @DisplayName("Should carry the schema domain of every key")
    void shouldCarryTheSchemaDomains() {
        var expected = walk();
        var mismatches = new ArrayList<String>();
        for (var key : EffectiveConfigKeys.all()) {
            var schema = expected.get(key.key());
            if (schema == null) {
                mismatches.add(key.key() + ": no schema node");
            } else if (!schema.domain().equals(key.domain())) {
                mismatches.add("%s: table %s, schema %s".formatted(key.key(), key.domain(), schema.domain()));
            }
        }

        assertEquals(List.of(), mismatches, "Every domain should equal the schema's domain");
    }

    @Test
    @DisplayName("Should carry the compiled-default flag the schema and the prose defaults state")
    void shouldCarryTheCompiledDefaultFlag() {
        var expected = walk();
        var mismatches = new ArrayList<String>();
        for (var key : EffectiveConfigKeys.all()) {
            var schema = expected.get(key.key());
            var compiled = schema != null && (schema.keywordDefault() || PROSE_DEFAULTS.containsKey(key.key()));
            if (schema != null && schema.keywordDefault() && PROSE_DEFAULTS.containsKey(key.key())) {
                mismatches.add(key.key() + ": listed as a prose default although the keyword is present");
            }
            if (key.hasCompiledDefault() != compiled) {
                mismatches.add("%s: table %s, schema %s".formatted(key.key(), key.hasCompiledDefault(), compiled));
            }
        }

        assertEquals(List.of(), mismatches, "The default flag should follow the schema");
    }

    @Test
    @DisplayName("Should refuse a description that states an unclassified default")
    void shouldRefuseAnUndeclaredProseDefault() {
        var nodes = walk();
        var undeclared = new ArrayList<String>();
        nodes.forEach((key, node) -> {
            if (!node.keywordDefault() && MENTIONS_DEFAULT.matcher(node.description()).find()
                    && !PROSE_DEFAULTS.containsKey(key) && !STATED_BUT_NOT_COMPILED.containsKey(key)) {
                undeclared.add(key);
            }
        });

        assertEquals(List.of(), undeclared, "A stated default should be classified");
        var absent = STATED_BUT_NOT_COMPILED.keySet().stream().filter(key -> !nodes.containsKey(key)).toList();
        assertEquals(List.of(), absent, "A classified absence should name a real node");
        var proseAbsent = PROSE_DEFAULTS.keySet().stream().filter(key -> !nodes.containsKey(key)).toList();
        assertEquals(List.of(), proseAbsent, "A prose default should name a real node");
        var staleProse = PROSE_DEFAULTS.entrySet().stream()
                .filter(entry -> !nodes.get(entry.getKey()).description().contains(entry.getValue())).toList();
        assertEquals(List.of(), staleProse, "A prose default should state its evidence");
        var stale = STATED_BUT_NOT_COMPILED.entrySet().stream()
                .filter(entry -> !nodes.get(entry.getKey()).description().contains(entry.getValue())).toList();
        assertEquals(List.of(), stale, "A classified default should state its evidence");
    }

    @Test
    @DisplayName("Should name the three stems and leave the four metadata members out")
    void shouldNameTheThreeStemsAndLeaveTheMetadataOut() {
        assertEquals(Set.of("project", "workflow", "local-config"), EffectiveConfigKeys.stems(),
                "The stems should be the three configuration files");
        assertEquals(new TreeSet<>(FILES.keySet()), new TreeSet<>(EffectiveConfigKeys.stems()),
                "The schema files read should be the key stems");

        var leftOut = LEFT_OUT.keySet().stream()
                .filter(key -> EffectiveConfigKeys.find(key).isPresent())
                .toList();
        assertEquals(List.of(), leftOut, "A metadata member should be no configuration key");
        var walked = walk();
        var unread = LEFT_OUT.keySet().stream().filter(key -> !walked.containsKey(key)).toList();
        assertEquals(List.of(), unread, "The schema should still carry the metadata members");
        for (var stem : List.of("domains", "build-map")) {
            assertFalse(EffectiveConfigKeys.stems().contains(stem), "A records-only file should contribute no key");
        }
    }

    @Test
    @DisplayName("Should read the GitHub code scanning integration block from the schema")
    void shouldReadTheCodeScanningIntegrationBlock() {
        var schema = SchemaResource.load(CONFIG_DIRECTORY + "config-project.schema.json");
        var integrations = SchemaResource.object(SchemaResource.object(SchemaResource.object(schema.get("properties"))
                .get("integrations")).get("properties"));
        var block = SchemaResource.object(integrations.get("github-code-scanning"));
        var tools = SchemaResource.object(SchemaResource.object(block.get("properties")).get("tools"));
        var items = SchemaResource.object(tools.get("items"));
        var walked = walk();

        assertAll("The code scanning integration schema block",
                () -> assertEquals(List.of("tools"), SchemaResource.array(block.get("required")).stream()
                        .map(String::valueOf).toList(), "the block requires the tools list"),
                () -> assertEquals(Boolean.FALSE, block.get("additionalProperties"),
                        "the block admits no unknown member"),
                () -> assertEquals(1, ((Number) tools.get("minItems")).intValue(),
                        "the tools list holds at least one tool"),
                () -> assertEquals(64, ((Number) tools.get("maxItems")).intValue(),
                        "the tools list holds at most 64 tools"),
                () -> assertEquals("string", items.get("type"), "every tool name is a string"),
                () -> assertEquals(1, ((Number) items.get("minLength")).intValue(),
                        "a tool name is at least one character"),
                () -> assertEquals(128, ((Number) items.get("maxLength")).intValue(),
                        "a tool name is at most 128 characters"),
                () -> assertEquals(new ConfigValueDomain.Object(),
                        walked.get("project.integrations.github-code-scanning").domain(),
                        "the walked block carries the object domain"),
                () -> assertEquals(new ConfigValueDomain.ListOf(new ConfigValueDomain.Text()),
                        walked.get("project.integrations.github-code-scanning.tools").domain(),
                        "the walked tools node carries the list of text domain"));
    }

    @Test
    @DisplayName("Should read the cleanup duration from the machine-config definition")
    void shouldReadTheCleanupDurationFromMachineConfig() {
        var expected = walk().get("local-config.cleanup.plans_after_days");

        assertNotNull(expected, "The cleanup duration should be a key");
        assertEquals(new ConfigValueDomain.Union(List.of(new ConfigValueDomain.IntegerRange(7, null),
                        new ConfigValueDomain.Enumeration(List.of("never")))),
                expected.domain(), "The union should follow machine-config's definition");
        assertTrue(expected.keywordDefault(), "The cleanup duration should carry its default");
    }

    private static Map<String, String> files() {
        var files = new LinkedHashMap<String, String>();
        files.put("project", "config-project.schema.json");
        files.put("workflow", "config-workflow.schema.json");
        files.put("local-config", "local-config.schema.json");
        return Collections.unmodifiableMap(files);
    }

    /**
     * Walks the three configuration schemas.
     *
     * @return the schema node of every key of the three files, in stem and schema order
     */
    private static Map<String, SchemaNode> walk() {
        var walked = new LinkedHashMap<String, SchemaNode>();
        for (var file : FILES.entrySet()) {
            var schema = SchemaResource.load(CONFIG_DIRECTORY + file.getValue());
            guardRoot(schema, file.getKey());
            walkObject(schema, file.getKey(), walked, schema);
        }
        return walked;
    }

    /**
     * Refuses a construct the walk does not model at the root of a file, where {@code walkObject} would read only its
     * {@code properties} and {@code allOf}.
     */
    private static void guardRoot(Map<?, ?> schema, String stem) {
        for (var unsupported : List.of("oneOf", "anyOf", "if", "patternProperties")) {
            if (schema.containsKey(unsupported)) {
                fail("The root of '" + stem + "' uses " + unsupported + ", which the walk does not model");
            }
        }
    }

    private static void walkObject(Map<?, ?> schema, String path, Map<String, SchemaNode> into,
            Map<?, ?> document) {
        for (var entry : properties(schema, document).entrySet()) {
            var name = String.valueOf(entry.getKey());
            var childPath = path.isEmpty() ? name : path + "." + name;
            var child = asObject(entry.getValue());
            recordNode(childPath, child, into, document);
            walkNode(child, childPath, into, document);
        }
        for (var entry : additionalProperties(schema, document).entrySet()) {
            var childPath = path.isEmpty() ? "*" : path + ".*";
            recordNode(childPath, entry.getValue(), into, document);
            walkNode(entry.getValue(), childPath, into, document);
        }
    }

    private static void walkNode(Map<?, ?> node, String path, Map<String, SchemaNode> into, Map<?, ?> document) {
        var resolved = resolve(node, document);
        guardUnsupported(resolved, "'" + path + "'");
        var oneOf = resolved.get("oneOf");
        if (oneOf != null) {
            for (var entry : SchemaResource.array(oneOf)) {
                var alternative = resolve(asObject(entry), document);
                if (!properties(alternative, document).isEmpty()
                        || !additionalProperties(alternative, document).isEmpty()) {
                    fail("The oneOf alternative of '" + path + "' holds members the walk does not enumerate");
                }
            }
            return;
        }
        walkObject(resolved, path, into, document);
    }

    private static void recordNode(String path, Map<?, ?> node, Map<String, SchemaNode> into, Map<?, ?> document) {
        var resolved = resolve(node, document);
        var description = resolved.get("description");
        into.put(path, new SchemaNode(domain(resolved, document, path), resolved.containsKey("default"),
                description == null ? "" : String.valueOf(description)));
    }

    private static Map<String, Map<?, ?>> properties(Map<?, ?> schema, Map<?, ?> document) {
        var resolved = resolve(schema, document);
        var properties = new LinkedHashMap<String, Map<?, ?>>();
        var own = resolved.get("properties");
        if (own != null) {
            asObject(own).forEach((name, value) -> properties.put(String.valueOf(name), asObject(value)));
        }
        var allOf = resolved.get("allOf");
        if (allOf != null) {
            for (var entry : SchemaResource.array(allOf)) {
                var branch = asObject(entry);
                guardUnsupported(branch, "an allOf branch of '" + schema + "'");
                properties.putAll(properties(branch, document));
            }
        }
        return properties;
    }

    /**
     * Refuses a construct the walk does not model: one whose members or conditions it would never enumerate.
     */
    private static void guardUnsupported(Map<?, ?> node, String where) {
        for (var unsupported : List.of("patternProperties", "anyOf", "if", "then", "else")) {
            if (node.containsKey(unsupported)) {
                fail("The node " + where + " uses " + unsupported + ", which the walk does not model");
            }
        }
    }

    private static Map<String, Map<?, ?>> additionalProperties(Map<?, ?> schema, Map<?, ?> document) {
        var resolved = resolve(schema, document);
        var additional = resolved.get("additionalProperties");
        if (additional == null || !(additional instanceof Map<?, ?>)) {
            return Map.of();
        }
        return Map.of("*", asObject(additional));
    }

    private static ConfigValueDomain domain(Map<?, ?> node, Map<?, ?> document, String path) {
        var resolved = resolve(node, document);
        var oneOf = resolved.get("oneOf");
        if (oneOf != null) {
            return new ConfigValueDomain.Union(SchemaResource.array(oneOf).stream()
                    .map(entry -> domain(asObject(entry), document, path)).toList());
        }
        var type = resolved.get("type");
        if (type instanceof List<?> types) {
            var only = types.stream().map(String::valueOf).filter(name -> !"null".equals(name)).toList();
            if (only.size() == 1 && (types.size() == 1 || NULLABLE_KEY.equals(path))) {
                return domainOf(resolved, only.get(0), document, path);
            }
            fail("The node '" + path + "' declares the type list " + types + ", which the walk does not model");
        }
        return domainOf(resolved, type == null ? "object" : String.valueOf(type), document, path);
    }

    private static ConfigValueDomain domainOf(Map<?, ?> node, String type, Map<?, ?> document, String path) {
        return switch (type) {
            case "string" -> enumeration(node).orElseGet(ConfigValueDomain.Text::new);
            case "integer" -> new ConfigValueDomain.IntegerRange(bound(node, "minimum"), bound(node, "maximum"));
            case "boolean" -> new ConfigValueDomain.Bool();
            case "array" -> new ConfigValueDomain.ListOf(domain(asObject(node.get("items")), document, path));
            case "object" -> new ConfigValueDomain.Object();
            default -> fail("The schema declares the unmodelled type '" + type + "', which the walk does not map");
        };
    }

    private static Optional<ConfigValueDomain> enumeration(Map<?, ?> node) {
        var values = node.get("enum");
        if (values != null) {
            return Optional.of(new ConfigValueDomain.Enumeration(
                    SchemaResource.array(values).stream().map(String::valueOf).toList()));
        }
        var constant = node.get("const");
        if (constant != null) {
            return Optional.of(new ConfigValueDomain.Enumeration(List.of(String.valueOf(constant))));
        }
        return Optional.empty();
    }

    private static Integer bound(Map<?, ?> node, String keyword) {
        var value = node.get(keyword);
        if (!(value instanceof Number number)) {
            return null;
        }
        var exact = number.longValue();
        if (exact < Integer.MIN_VALUE || exact > Integer.MAX_VALUE || number.doubleValue() != exact) {
            fail("The bound " + keyword + " = " + value + " does not fit in an int exactly");
        }
        return (int) exact;
    }

    /**
     * Refuses a node whose {@code $ref} carries a sibling keyword the walk would drop: following the reference loses the
     * sibling, so a {@code default} or a member stated beside it would never reach the comparison.
     */
    private static void guardReferenceSiblings(Map<?, ?> node) {
        if (!(node.get("$ref") instanceof String)) {
            return;
        }
        for (var sibling : List.of("default", "properties", "allOf", "items", "enum")) {
            if (node.containsKey(sibling)) {
                fail("The reference " + node.get("$ref") + " carries the sibling '" + sibling + "', which the walk drops");
            }
        }
    }

    /**
     * Resolves an internal or external {@code $ref} of a schema node, following chained references.
     */
    private static Map<?, ?> resolve(Map<?, ?> node, Map<?, ?> document) {
        var current = node;
        var seen = new LinkedHashSet<String>();
        while (current.get("$ref") instanceof String reference) {
            guardReferenceSiblings(current);
            if (!seen.add(reference)) {
                fail("The schema holds a reference cycle at " + reference);
            }
            current = asObject(target(reference, document));
        }
        return current;
    }

    private static Object target(String reference, Map<?, ?> document) {
        if (reference.startsWith("#/")) {
            Map<?, ?> node = document;
            for (var segment : reference.substring(2).split("/")) {
                node = asObject(node.get(segment));
            }
            return node;
        }
        var fragment = reference.contains("#") ? reference.substring(reference.indexOf('#') + 1) : "";
        Map<?, ?> external;
        if (reference.startsWith(SCHEMA_PREFIX + "machine-config.json")) {
            external = asObject(parseMachineConfig());
        } else if (reference.startsWith(SCHEMA_PREFIX + "review-bot-registry.json")) {
            external = SchemaResource.load(REVIEW_BOT_REGISTRY);
        } else {
            fail("The schema names an external reference this test does not know: " + reference);
            return null;
        }
        var node = external;
        if (!fragment.isEmpty()) {
            for (var segment : fragment.replaceFirst("^/", "").split("/")) {
                node = asObject(node.get(segment));
            }
        }
        return node;
    }

    private static Object parseMachineConfig() {
        try {
            return SchemaResource.parse(Files.readString(Path.of(MACHINE_CONFIG), StandardCharsets.UTF_8));
        } catch (IOException exception) {
            throw new UncheckedIOException("The machine-config schema should be readable at " + MACHINE_CONFIG,
                    exception);
        }
    }

    private static Map<?, ?> asObject(Object value) {
        return SchemaResource.object(value);
    }

    /**
     * The facts of one schema node the table is compared with.
     *
     * @param domain         the value domain the node's keywords express
     * @param keywordDefault whether the node carries the {@code default} keyword
     * @param description    the node's description, empty when it carries none
     */
    private record SchemaNode(ConfigValueDomain domain, boolean keywordDefault, String description) {
    }
}
