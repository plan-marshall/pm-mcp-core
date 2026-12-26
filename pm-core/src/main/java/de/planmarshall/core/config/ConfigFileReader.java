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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;

/**
 * The closed reader of one configuration file of Store Schemas 07 (PM-EXT-6, PM-EXT-7).
 * <p>
 * The reader walks the document against {@link EffectiveConfigKeys} and its value domains, so an undeclared key is the
 * finding {@code unknown_config_key} with the file and JSON pointer, and a value outside its domain is reported at its
 * pointer. The schema is the reader's contract and is compared with it by the tests; no schema is loaded at run time.
 * <p>
 * The root is checked to be an object before any field access. The format version is accepted at the binary's current
 * version only: an older version is {@code format_outdated}, a newer one {@code format_newer}, both naming the file and
 * both versions. An absent file is no deviation: it yields no value and no finding. An invalid team file refuses the
 * project's lifecycle ({@link ConfigConsequenceClass#REFUSE_LIFECYCLE}); an invalid operator file is reported with status
 * {@link Status#INVALID} and never folded into the defaults ({@link ConfigConsequenceClass#DEGRADE}).
 * <p>
 * The reader takes the file's content and name from its caller. Reading the path and confining it to the workspace is the
 * caller's act, the one {@code ProjectUnitLoader} performs.
 *
 * @since 0.1
 */
@UtilityClass
public class ConfigFileReader {

    /** The current format version of every configuration file (R13: it stays 1 before 1.0). */
    public static final int CURRENT_FORMAT_VERSION = 1;

    private static final Set<String> METADATA_KEYS =
            Set.of("project.format_version", "workflow.format_version", "local-config.format_version",
                    "local-config.revision");

    private static final Set<String> NULLABLE_KEYS =
            Set.of("local-config.integrations.provenance.credential_key");

    /** The key of the project's kit, whose domain is the rules of {@link ProjectKit}. */
    private static final String KIT_KEY = "local-config.kit";

    /**
     * Registered object keys whose schema node is open, so their members are not configuration keys and the reader
     * keeps the whole object as one value without descending.
     */
    private static final Set<String> OPEN_OBJECT_KEYS =
            Set.of("workflow.plan.phase-6-finalize.steps.*.params");

    /**
     * @return the registered object keys whose schema node is open; compared with the schema by the tests
     */
    static Set<String> openObjectKeys() {
        return OPEN_OBJECT_KEYS;
    }

    /** The three configuration files whose nodes are configuration values. */
    public enum Kind {

        /** The team file {@code project.json}. */
        PROJECT("project", "project.json", ConfigConsequenceClass.REFUSE_LIFECYCLE,
            "de/planmarshall/core/config/config-project.schema.json"),

        /** The team file {@code workflow.json}. */
        WORKFLOW("workflow", "workflow.json", ConfigConsequenceClass.REFUSE_LIFECYCLE,
                "de/planmarshall/core/config/config-workflow.schema.json"),

        /** The operator file {@code local-config.json}. */
        LOCAL_CONFIG("local-config", "local-config.json", ConfigConsequenceClass.DEGRADE,
                "de/planmarshall/core/config/local-config.schema.json");

        private final String stem;
        private final String fileName;
        private final ConfigConsequenceClass consequenceClass;
        private final String schemaResource;

        Kind(String stem, String fileName, ConfigConsequenceClass consequenceClass, String schemaResource) {
            this.stem = stem;
            this.fileName = fileName;
            this.consequenceClass = consequenceClass;
            this.schemaResource = schemaResource;
        }

        /** @return the effective-key stem of the file */
        public String stem() {
            return stem;
        }

        /** @return the file's name as a finding names it */
        public String fileName() {
            return fileName;
        }

        /** @return what an invalid file of this kind does */
        public ConfigConsequenceClass consequenceClass() {
            return consequenceClass;
        }

        /** @return the class-path resource of the kind's schema */
        public String schemaResource() {
            return schemaResource;
        }
    }

    /** The state of a read. */
    public enum Status {

        /** The file was read and every value lies in its domain. */
        VALID,

        /** The file was read and refused; its values are not used. */
        INVALID,

        /** The file does not exist, which is no deviation. */
        ABSENT
    }

    /**
     * The outcome of one read: the file's values by effective key, every finding, and the state.
     *
     * @param kind     the kind of file
     * @param file     the file's name
     * @param status   the state of the read
     * @param values   the values by effective key, empty unless the read is valid
     * @param findings every finding of the read
     */
    @Builder
    public record Reading(Kind kind, String file, Status status, Map<String, JsonNode> values,
    List<ConfigFinding> findings) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Reading {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(status, "status");
            values = Map.copyOf(new TreeMap<>(values));
            findings = List.copyOf(findings);
        }

        /** @return whether the read is valid and its values may be used */
        public boolean usable() {
            return status == Status.VALID;
        }
    }

    /**
     * Reads a file's content by its kind.
     *
     * @param kind    the kind of file
     * @param content the content, or {@code null} when the file does not exist
     * @return the read
     */
    public static Reading read(Kind kind, @Nullable String content) {
        return read(kind, kind.fileName(), content);
    }

    /**
     * Reads a file's content by its kind and the name a finding carries.
     *
     * @param kind    the kind of file
     * @param file    the file's name
     * @param content the content, or {@code null} when the file does not exist
     * @return the read
     */
    public static Reading read(Kind kind, String file, @Nullable String content) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(file, "file");
        if (content == null) {
            return Reading.builder().kind(kind).file(file).status(Status.ABSENT).values(Map.of())
                    .findings(List.of()).build();
        }
        JsonNode root;
        try {
            root = JsonDocument.parse(content.getBytes(StandardCharsets.UTF_8), file);
        } catch (ProfileRefusal refusal) {
            return invalid(kind, file, refusal.pointer(), refusal.detail());
        }
        if (!root.isObject()) {
            return invalid(kind, file, "", "the root is not an object");
        }
        var version = root.member("format_version");
        if (version.isEmpty() || !version.get().isInteger()) {
            return invalid(kind, file, "/format_version", "'format_version' is missing or not an integer");
        }
        var found = version.get().integerValue().orElseThrow();
        if (found != CURRENT_FORMAT_VERSION) {
            var code = found < CURRENT_FORMAT_VERSION ? ConfigFinding.Code.FORMAT_OUTDATED
                    : ConfigFinding.Code.FORMAT_NEWER;
            var finding = ConfigFinding.builder().file(file).pointer("/format_version").code(code)
                    .reason("%s: the file declares format_version %d, the current version is %d"
                            .formatted(code.wireName(), found, CURRENT_FORMAT_VERSION))
                    .consequenceClass(kind.consequenceClass()).build();
            return Reading.builder().kind(kind).file(file).status(Status.INVALID).values(Map.of())
                    .findings(List.of(finding)).build();
        }
        if (kind == Kind.LOCAL_CONFIG) {
            var revision = root.member("revision");
            if (revision.isEmpty() || !revision.get().isInteger()
                    || revision.get().integerValue().orElseThrow() < 0) {
                return invalid(kind, file, "/revision", "'revision' is missing, not an integer, or negative");
            }
        }
        var values = new LinkedHashMap<String, JsonNode>();
        var findings = new ArrayList<ConfigFinding>();
        walk(kind, file, root, kind.stem(), "", values, findings);
        return Reading.builder().kind(kind).file(file)
                .status(findings.isEmpty() ? Status.VALID : Status.INVALID)
                .values(findings.isEmpty() ? values : Map.of()).findings(findings).build();
    }

    /**
     * Returns the project's typed kit of a local-configuration reading, or empty when the file records no {@code kit}.
     * <p>
     * Absence is distinct from an empty whitelist: a {@code kit} present with an empty {@code items} list is the
     * operator's choice of no item and is answered as a present {@link ProjectKit}; only an absent member answers
     * empty.
     *
     * @param reading a reading of the local-config file
     * @return the typed kit, or empty when the file records no {@code kit}
     * @throws NullPointerException     if the reading is {@code null}
     * @throws IllegalStateException    if the reading is refused, so it carries no usable value
     * @throws IllegalArgumentException if the reading is of another file kind, whose values never hold a kit, or its
     *                                  kit breaks the closed shape
     */
    public static Optional<ProjectKit> projectKit(Reading reading) {
        Objects.requireNonNull(reading, "reading");
        if (reading.kind() != Kind.LOCAL_CONFIG) {
            throw new IllegalArgumentException(
                    "a reading of '%s' carries no kit".formatted(reading.kind().fileName()));
        }
        if (reading.status() == Status.INVALID) {
            throw new IllegalStateException("a refused local-config reading carries no kit");
        }
        var kit = reading.values().get(KIT_KEY);
        return kit == null ? Optional.empty() : Optional.of(ProjectKit.from(kit));
    }

    private static Reading invalid(Kind kind, String file, String pointer, String detail) {
        var finding = ConfigFinding.builder().file(file).pointer(pointer).code(ConfigFinding.Code.CONFIG_INVALID)
                .reason("%s: %s".formatted(ConfigFinding.Code.CONFIG_INVALID.wireName(), detail))
                .consequenceClass(kind.consequenceClass()).build();
        return Reading.builder().kind(kind).file(file).status(Status.INVALID).values(Map.of())
                .findings(List.of(finding)).build();
    }

    @Builder
    private record WalkContext(Kind kind, String file, String path, String pointer,
    Map<String, JsonNode> values, List<ConfigFinding> findings) {
    }

    private static void walk(Kind kind, String file, JsonNode object, String path, String pointer,
            Map<String, JsonNode> values, List<ConfigFinding> findings) {
        var context = new WalkContext(kind, file, path, pointer, values, findings);
        for (var member : object.members().entrySet()) {
            walkMember(context, member.getKey(), member.getValue());
        }
    }

    private static void walkMember(WalkContext context, String name, JsonNode child) {
        var kind = context.kind();
        var childPath = context.path() + "." + name;
        var childPointer = context.pointer() + "/" + name.replace("~", "~0").replace("/", "~1");
        if (name.indexOf('.') >= 0) {
            addFinding(context.findings(), kind, context.file(), childPointer,
                    ConfigFinding.Code.UNKNOWN_CONFIG_KEY,
                    "%s: the member name '%s' contains a dot and names no key"
                            .formatted(ConfigFinding.Code.UNKNOWN_CONFIG_KEY.wireName(), name));
            return;
        }
        if (METADATA_KEYS.contains(childPath)) {
            return;
        }
        var registered = EffectiveConfigKeys.find(childPath);
        if (registered.isEmpty()) {
            addFinding(context.findings(), kind, context.file(), childPointer,
                    ConfigFinding.Code.UNKNOWN_CONFIG_KEY,
                    "%s: the file declares '%s', which no configuration key of '%s' declares"
                            .formatted(ConfigFinding.Code.UNKNOWN_CONFIG_KEY.wireName(), childPath, kind.stem()));
            return;
        }
        var key = registered.get();
        if (!admits(key.domain(), child, childPath)) {
            addFinding(context.findings(), kind, context.file(), childPointer,
                    ConfigFinding.Code.VALUE_OUT_OF_DOMAIN,
                    outOfDomain(childPath, child, key.domain()));
            return;
        }
        if ("project.integrations.github-code-scanning".equals(childPath) && child.isObject()
                && child.member("tools").isEmpty()) {
            addFinding(context.findings(), kind, context.file(), childPointer,
                    ConfigFinding.Code.VALUE_OUT_OF_DOMAIN,
                    "%s: '%s' requires the 'tools' list"
                            .formatted(ConfigFinding.Code.VALUE_OUT_OF_DOMAIN.wireName(), childPath));
            return;
        }
        context.values().put(childPath, child);
        if (child.isObject() && !OPEN_OBJECT_KEYS.contains(key.key())) {
            walk(kind, context.file(), child, childPath, childPointer, context.values(), context.findings());
        }
    }

    /** The kit's domain is a set of rules, so its reason names the broken one instead of the value and the domain. */
    private static String outOfDomain(String path, JsonNode value, ConfigValueDomain domain) {
        var code = ConfigFinding.Code.VALUE_OUT_OF_DOMAIN.wireName();
        return (KIT_KEY.equals(path) ? ProjectKit.refusal(value) : Optional.<String>empty())
                .map(rule -> "%s: %s".formatted(code, rule))
                .orElseGet(() -> "%s: '%s' has the value %s, which lies outside %s".formatted(code, path, value, domain));
    }

    private static void addFinding(List<ConfigFinding> findings, Kind kind, String file, String pointer,
            ConfigFinding.Code code, String reason) {
        findings.add(ConfigFinding.builder().file(file).pointer(pointer).code(code).reason(reason)
                .consequenceClass(kind.consequenceClass()).build());
    }

    private static final Pattern PROVIDER_ID = Pattern
            .compile("^[a-z][a-z0-9-]{0,31}$");
    private static final Pattern CREDENTIAL_KEY = Pattern
            .compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");

    static boolean admits(ConfigValueDomain domain, JsonNode value, String key) {
        if (KIT_KEY.equals(key)) {
            return ProjectKit.refusal(value).isEmpty();
        }
        var special = specialAdmits(key, value);
        if (special.isPresent()) {
            return special.orElseThrow();
        }
        return switch (domain) {
            case ConfigValueDomain.Enumeration(var values) -> value.isString()
                    && values.contains(value.text().orElseThrow());
            case ConfigValueDomain.IntegerRange(var min, var max) -> value.isInteger()
                    && (min == null || value.integerValue().orElseThrow() >= min)
                    && (max == null || value.integerValue().orElseThrow() <= max);
            case ConfigValueDomain.Bool _ -> value.isBoolean();
            case ConfigValueDomain.Text _ -> value.isString();
            case ConfigValueDomain.ListOf(var element) -> value.isArray()
                    && value.elements().stream().allMatch(child -> admits(element, child, key));
            case ConfigValueDomain.Object _ -> value.isObject();
            case ConfigValueDomain.Union(var alternatives) -> alternatives.stream()
                    .anyMatch(alternative -> admits(alternative, value, key));
        };
    }

    private static Optional<Boolean> specialAdmits(String key, JsonNode value) {
        if (value.isNull()) {
            return Optional.of(NULLABLE_KEYS.contains(key));
        }
        if (key.startsWith("local-config.integrations.") && key.endsWith(".credential_key")) {
            return Optional.of(value.isString() && CREDENTIAL_KEY.matcher(value.text().orElse("")).matches());
        }
        if ("local-config.epic.parallelization_scope".equals(key) && value.isInteger()
                && value.integerValue().orElseThrow() > Integer.MAX_VALUE) {
            return Optional.of(false);
        }
        return switch (key) {
            case "project.ci_provider" -> Optional.of(
                    value.isString() && PROVIDER_ID.matcher(value.text().orElse("")).matches());
            case "project.integrations.github-code-scanning.tools" -> Optional.of(isCodeScanningTools(value));
            default -> Optional.empty();
        };
    }

    private static boolean isCodeScanningTools(JsonNode value) {
        return value.isArray() && !value.elements().isEmpty() && value.elements().size() <= 64
                && value.elements().stream().allMatch(child -> child.isString()
                && child.text().map(text -> !text.isEmpty()
                && text.codePointCount(0, text.length()) <= 128).orElse(false));
    }
}
