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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.EffectiveConfigKeys;
import de.planmarshall.core.domain.BuildClass;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.id.RoleName;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;
import de.planmarshall.core.store.ArgumentTemplateRules;
import de.planmarshall.core.store.ProjectEnrolment.Argv;

/**
 * Validates one build-system record against its closed schema, {@code build-system-v1} (Domain Extensions § Catalogues
 * as Data, Build Systems; § Validation).
 * <p>
 * The validator is handed the ids of the registries the record resolves against: the compiled discovery parsers, the
 * build-log parsers, the coverage parsers and the mutation report parsers. An implementation id outside those sets is
 * refused as {@code unknown_implementation}, naming the member and the id. The {@code log_parser} member may also name
 * {@code project-script}, the operator's enrolled script; the other implementation members admit only a compiled
 * parser. The template checks are those of {@link ArgumentTemplateRules}, shared with the enrolment policy and the job's
 * argument check. A mutation template's literals and change group may begin with {@code -D}, which carries the
 * mutation tool's own options; the other forbidden free flags stay refused in every canonical template, and {@code -D}
 * stays refused in every other canonical template.
 *
 * @since 0.1
 */
@UtilityClass
public class BuildSystemRecordValidator {

    /** The record format version of the catalogue document. */
    public static final int FORMAT_VERSION = 1;

    /** The member names of the record schema. */
    public static final String NAME_BUILD_SYSTEM_ID = "build_system_id";
    public static final String NAME_SERVED_DOMAIN = "served_domain";
    public static final String NAME_CLASSIFY_GLOBS = "classify_globs";
    public static final String NAME_WRAPPERS = "wrappers";
    public static final String NAME_CANONICAL_TEMPLATES = "canonical_templates";
    public static final String NAME_COMMAND_NAMES = "command_names";
    public static final String NAME_DISCOVERY_TEMPLATES = "discovery_templates";
    public static final String NAME_DISCOVERY = "discovery";
    public static final String NAME_LOG_PARSER = "log_parser";
    public static final String NAME_COVERAGE_PARSER = "coverage_parser";
    public static final String NAME_MUTATION_PARSER = "mutation_parser";
    public static final String NAME_ENABLED = "enabled";

    /** The members a record may carry. */
    static final Set<String> MEMBERS = Set.of(NAME_BUILD_SYSTEM_ID, NAME_SERVED_DOMAIN, NAME_CLASSIFY_GLOBS,
            NAME_WRAPPERS, NAME_CANONICAL_TEMPLATES, NAME_COMMAND_NAMES, NAME_DISCOVERY_TEMPLATES, NAME_DISCOVERY,
            NAME_LOG_PARSER, NAME_COVERAGE_PARSER, NAME_MUTATION_PARSER, NAME_ENABLED);

    /** The members a record must carry. */
    static final Set<String> REQUIRED = Set.of(NAME_BUILD_SYSTEM_ID, NAME_SERVED_DOMAIN, NAME_CLASSIFY_GLOBS,
            NAME_WRAPPERS, NAME_CANONICAL_TEMPLATES, NAME_COMMAND_NAMES, NAME_DISCOVERY_TEMPLATES, NAME_DISCOVERY,
            NAME_LOG_PARSER);

    private static final String JSON_OBJECT = "'%s' is a JSON object";

    private static final String NAME_GLOB = "glob";
    private static final String NAME_ROLE = "role";
    private static final String NAME_BUILD_CLASS = "build_class";

    private static final Set<String> CLASSIFY_MEMBERS = Set.of(NAME_GLOB, NAME_ROLE, NAME_BUILD_CLASS);

    /** The build-system-id grammar of the identifier registry. */
    public static final String BUILD_SYSTEM_ID_PATTERN = "^[a-z][a-z0-9_-]{0,31}$";

    /** The served-domain grammar, the domain-id grammar. */
    public static final String SERVED_DOMAIN_PATTERN = RoleName.PATTERN.pattern();

    /** The implementation-id grammar the record members carry; the closed set is the handed registry's. */
    public static final String IMPLEMENTATION_ID_PATTERN = "^[a-z][a-z0-9.-]{0,63}$";

    /** The wrapper-name grammar. */
    public static final String WRAPPER_PATTERN = "^[a-z][a-z0-9._-]{0,31}$";

    /** The discovery-template-name grammar. */
    public static final String TEMPLATE_NAME_PATTERN = "^[a-z][a-z0-9-]{0,63}$";

    /** The canonical build verb set, the effective configuration's closed build-verb set. */
    static final Set<String> CANONICAL_VERBS = EffectiveConfigKeys.buildVerbs();

    /** The verbs a project may name a command for: every canonical verb but the server-only ones. */
    static final Set<String> COMMAND_NAME_VERBS = CANONICAL_VERBS.stream()
            .filter(verb -> !ArgumentTemplateRules.SERVER_ONLY_VERBS.contains(verb))
            .collect(Collectors.toUnmodifiableSet());

    /** The reserved file-tree system ids, which are no build-system record ids. */
    public static final Set<String> RESERVED_IDS = Set.of("none", "documentation", "marshall-plugin");

    /** The system-property flag that carries a mutation template's own tool options. */
    private static final String PROPERTY_DEFINITION_FLAG = "-D";

    /** The forbidden short free flags of a canonical template, matched as prefixes. */
    public static final List<String> FORBIDDEN_SHORT_FLAGS = List.of(PROPERTY_DEFINITION_FLAG, "-f", "-s");

    /** The forbidden long free flags of a canonical template, matched alone or with {@code =value}. */
    public static final List<String> FORBIDDEN_LONG_FLAGS = List.of("--file", "--settings", "--init-script");

    /** The log_parser implementation id of an enrolled project script. */
    public static final String PROJECT_SCRIPT = "project-script";

    private static final Pattern BUILD_SYSTEM_ID = Pattern.compile(BUILD_SYSTEM_ID_PATTERN);
    private static final Pattern SERVED_DOMAIN = Pattern.compile(SERVED_DOMAIN_PATTERN);
    private static final Pattern IMPLEMENTATION_ID = Pattern.compile(IMPLEMENTATION_ID_PATTERN);
    private static final Pattern WRAPPER = Pattern.compile(WRAPPER_PATTERN);
    private static final Pattern TEMPLATE_NAME = Pattern.compile(TEMPLATE_NAME_PATTERN);
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]*)}");

    /**
     * The ids of the registries a record resolves against.
     *
     * @param discoveryParsers the ids of the compiled discovery parsers
     * @param logParsers       the ids of the compiled build-log parsers
     * @param coverageParsers  the ids of the compiled coverage parsers
     * @param mutationParsers  the ids of the compiled mutation report parsers
     * @since 0.1
     */
    @Builder
    public record Registries(Set<String> discoveryParsers, Set<String> logParsers, Set<String> coverageParsers,
    Set<String> mutationParsers) {

        /**
         * @throws NullPointerException if a set is {@code null}
         */
        public Registries {
            discoveryParsers = Set.copyOf(Objects.requireNonNull(discoveryParsers, "discoveryParsers"));
            logParsers = Set.copyOf(Objects.requireNonNull(logParsers, "logParsers"));
            coverageParsers = Set.copyOf(Objects.requireNonNull(coverageParsers, "coverageParsers"));
            mutationParsers = Set.copyOf(Objects.requireNonNull(mutationParsers, "mutationParsers"));
        }
    }

    /**
     * @param document   the record document, UTF-8 encoded
     * @param fileName   the record file, as a refusal names it
     * @param registries the ids the record resolves against
     * @return the validated record
     * @throws BuildSystemRecordRefusal if the document is unreadable or breaks a rule of the schema
     */
    public static BuildSystemRecord validate(byte[] document, String fileName, Registries registries) {
        JsonNode tree;
        try {
            tree = JsonDocument.parse(document, fileName);
        } catch (ProfileRefusal refusal) {
            throw BuildSystemRecordRefusal.unreadable(fileName, refusal.pointer(), refusal.detail());
        }
        return validate(tree, fileName, registries);
    }

    /**
     * @param document   the record tree
     * @param fileName   the record file, as a refusal names it
     * @param registries the ids the record resolves against
     * @return the validated record
     * @throws BuildSystemRecordRefusal if the document breaks a rule of the schema
     */
    public static BuildSystemRecord validate(JsonNode document, String fileName, Registries registries) {
        return new Checker(fileName, Objects.requireNonNull(registries, "registries")).check(document);
    }

    /** The checks of one record document; it carries the file name a refusal names and the registries. */
    static final class Checker {

        private final String document;
        private final Registries registries;

        private Checker(String document, Registries registries) {
            this.document = document;
            this.registries = registries;
        }

        private BuildSystemRecord check(JsonNode root) {
            object(root, "", "build-system record", Set.of(), MEMBERS);
            requireMembers(root, "", REQUIRED);
            var buildSystemId = id(required(root, "", NAME_BUILD_SYSTEM_ID), pointer("", NAME_BUILD_SYSTEM_ID),
                    NAME_BUILD_SYSTEM_ID, BUILD_SYSTEM_ID, "a build system id");
            if (RESERVED_IDS.contains(buildSystemId)) {
                throw BuildSystemRecordRefusal.invalid(document, pointer("", NAME_BUILD_SYSTEM_ID),
                        "'%s' is reserved for the file-tree systems and is no build system record id"
                                .formatted(buildSystemId));
            }
            var servedDomain = id(required(root, "", NAME_SERVED_DOMAIN), pointer("", NAME_SERVED_DOMAIN),
                    NAME_SERVED_DOMAIN, SERVED_DOMAIN, "a domain id");
            var classifyGlobs = classifyGlobs(required(root, "", NAME_CLASSIFY_GLOBS));
            var wrappers = wrappers(required(root, "", NAME_WRAPPERS));
            var canonicalTemplates = templates(required(root, "", NAME_CANONICAL_TEMPLATES), NAME_CANONICAL_TEMPLATES,
                    CANONICAL_VERBS, "a canonical verb");
            var commandNames = commandNames(required(root, "", NAME_COMMAND_NAMES));
            var discoveryTemplates = templates(required(root, "", NAME_DISCOVERY_TEMPLATES),
                    NAME_DISCOVERY_TEMPLATES, null, "a template name");
            var discovery = implementation(NAME_DISCOVERY, required(root, "", NAME_DISCOVERY),
                    registries.discoveryParsers(), false);
            var logParser = implementation(NAME_LOG_PARSER, required(root, "", NAME_LOG_PARSER),
                    registries.logParsers(), true);
            var coverageParser = coverageParser(root);
            var mutationParser = mutationParser(root);
            if (canonicalTemplates.containsKey(ArgumentTemplateRules.MUTATION_VERB) && mutationParser.isEmpty()) {
                throw BuildSystemRecordRefusal.invalid(document, pointer("", NAME_MUTATION_PARSER),
                        "'%s' is required by a mutation template".formatted(NAME_MUTATION_PARSER));
            }
            var enabled = optional(root, NAME_ENABLED)
                    .map(value -> bool(value, pointer("", NAME_ENABLED), NAME_ENABLED))
                    .orElse(true);
            return BuildSystemRecord.builder()
                    .buildSystemId(buildSystemId)
                    .servedDomain(servedDomain)
                    .classifyGlobs(classifyGlobs)
                    .wrappers(wrappers)
                    .canonicalTemplates(canonicalTemplates)
                    .commandNames(commandNames)
                    .discoveryTemplates(discoveryTemplates)
                    .discovery(discovery)
                    .logParser(logParser)
                    .coverageParser(coverageParser.orElse(null))
                    .mutationParser(mutationParser.orElse(null))
                    .enabled(enabled)
                    .build();
        }

        private String id(JsonNode node, String pointer, String name, Pattern pattern, String what) {
            var value = text(node, pointer, name, 128);
            if (!pattern.matcher(value).matches()) {
                throw BuildSystemRecordRefusal.invalid(document, pointer,
                        "'%s' is not %s: '%s'".formatted(name, what, value));
            }
            return value;
        }

        private List<BuildSystemRecord.ClassifyGlob> classifyGlobs(JsonNode node) {
            var pointer = pointer("", NAME_CLASSIFY_GLOBS);
            var elements = array(node, pointer, NAME_CLASSIFY_GLOBS, 0, 256);
            var globs = new ArrayList<BuildSystemRecord.ClassifyGlob>();
            var seenGlobs = new LinkedHashSet<String>();
            for (var index = 0; index < elements.size(); index++) {
                var elementPointer = pointer + "/" + index;
                var element = elements.get(index);
                object(element, elementPointer, "classify glob", CLASSIFY_MEMBERS, CLASSIFY_MEMBERS);
                requireMembers(element, elementPointer, CLASSIFY_MEMBERS);
                var glob = text(required(element, elementPointer, NAME_GLOB), pointer(elementPointer, NAME_GLOB),
                        NAME_GLOB, 1024);
                if (glob.isBlank()) {
                    throw BuildSystemRecordRefusal.invalid(document, pointer(elementPointer, NAME_GLOB),
                            "'glob' is not blank");
                }
                if (glob.contains("/") || glob.contains("\\") || ".".equals(glob) || "..".equals(glob)) {
                    throw BuildSystemRecordRefusal.invalid(document, pointer(elementPointer, NAME_GLOB),
                            "'glob' is a bare file name, not a path: '%s'".formatted(glob));
                }
                if (!seenGlobs.add(glob)) {
                    throw BuildSystemRecordRefusal.invalid(document, pointer(elementPointer, NAME_GLOB),
                            "the glob '%s' occurs twice in the record".formatted(glob));
                }
                var role = enumValue(required(element, elementPointer, NAME_ROLE), pointer(elementPointer, NAME_ROLE),
                        NAME_ROLE, BuildMapRole::fromWire);
                var buildClass = enumValue(required(element, elementPointer, NAME_BUILD_CLASS),
                        pointer(elementPointer, NAME_BUILD_CLASS), NAME_BUILD_CLASS, BuildClass::fromWire);
                globs.add(new BuildSystemRecord.ClassifyGlob(glob, role, buildClass));
            }
            return globs;
        }

        private <T> T enumValue(JsonNode node, String pointer, String name,
                Function<String, Optional<T>> parser) {
            var value = text(node, pointer, name, 128);
            return parser.apply(value).orElseThrow(() -> BuildSystemRecordRefusal.invalid(document, pointer,
                    "'%s' has the undeclared value '%s'".formatted(name, value)));
        }

        private List<String> wrappers(JsonNode node) {
            var pointer = pointer("", NAME_WRAPPERS);
            var elements = array(node, pointer, NAME_WRAPPERS, 0, 64);
            var wrappers = new ArrayList<String>();
            var seen = new LinkedHashSet<String>();
            for (var index = 0; index < elements.size(); index++) {
                var value = id(elements.get(index), pointer + "/" + index, NAME_WRAPPERS + "[" + index + "]",
                        WRAPPER, "a wrapper name");
                if (!seen.add(value)) {
                    throw BuildSystemRecordRefusal.invalid(document, pointer + "/" + index,
                            "the wrapper '%s' occurs twice".formatted(value));
                }
                wrappers.add(value);
            }
            return wrappers;
        }

        private Map<String, List<String>> commandNames(JsonNode node) {
            var pointer = pointer("", NAME_COMMAND_NAMES);
            if (!node.isObject()) {
                throw BuildSystemRecordRefusal.invalid(document, pointer, JSON_OBJECT.formatted(NAME_COMMAND_NAMES));
            }
            var names = new LinkedHashMap<String, List<String>>();
            for (var member : node.members().entrySet()) {
                var verb = member.getKey();
                if (!COMMAND_NAME_VERBS.contains(verb)) {
                    throw BuildSystemRecordRefusal.invalid(document, pointer(pointer, verb),
                            "'%s' names no verb a project may name: '%s'".formatted(NAME_COMMAND_NAMES, verb));
                }
                names.put(verb, commandNamesOfVerb(member.getValue(), verb));
            }
            return names;
        }

        private List<String> commandNamesOfVerb(JsonNode node, String verb) {
            var valuesPointer = pointer(pointer("", NAME_COMMAND_NAMES), verb);
            var elements = array(node, valuesPointer, verb, 1, 64);
            var verbNames = new ArrayList<String>();
            var seen = new LinkedHashSet<String>();
            for (var index = 0; index < elements.size(); index++) {
                var elementPointer = valuesPointer + "/" + index;
                var value = commandName(elements.get(index), elementPointer, verb + "[" + index + "]");
                if (!seen.add(value)) {
                    throw BuildSystemRecordRefusal.invalid(document, elementPointer,
                            "the command name '%s' occurs twice".formatted(value));
                }
                verbNames.add(value);
            }
            return List.copyOf(verbNames);
        }

        private String commandName(JsonNode node, String pointer, String name) {
            var value = text(node, pointer, name, 1024);
            if (value.isBlank()) {
                throw BuildSystemRecordRefusal.invalid(document, pointer, "a command name is not blank");
            }
            if (PLACEHOLDER.matcher(value).find()) {
                throw BuildSystemRecordRefusal.invalid(document, pointer,
                        "the command name '%s' carries a placeholder".formatted(value));
            }
            if (value.startsWith("-")) {
                throw BuildSystemRecordRefusal.invalid(document, pointer,
                        "the command name '%s' can be read as an option".formatted(value));
            }
            return value;
        }

        private Map<String, Argv> templates(JsonNode node, String name, @Nullable Set<String> allowedNames,
                String what) {
            var pointer = pointer("", name);
            if (!node.isObject()) {
                throw BuildSystemRecordRefusal.invalid(document, pointer, JSON_OBJECT.formatted(name));
            }
            var templates = new LinkedHashMap<String, Argv>();
            var canonical = allowedNames != null;
            for (var member : node.members().entrySet()) {
                var key = member.getKey();
                if (allowedNames != null && !allowedNames.contains(key)) {
                    throw BuildSystemRecordRefusal.invalid(document, pointer(pointer, key),
                            "'%s' names no %s: '%s'".formatted(name, what, key));
                }
                if (allowedNames == null && !TEMPLATE_NAME.matcher(key).matches()) {
                    throw BuildSystemRecordRefusal.invalid(document, pointer(pointer, key),
                            "not %s: '%s'".formatted(what, key));
                }
                templates.put(key, template(member.getValue(), pointer(pointer, key), canonical ? key : null,
                        canonical));
            }
            return templates;
        }

        private Argv template(JsonNode node, String pointer, @Nullable String verb, boolean canonical) {
            var mutation = ArgumentTemplateRules.MUTATION_VERB.equals(verb);
            var elements = array(node, pointer, "template", 1, 64);
            var argv = templateElements(elements, pointer, canonical, mutation);
            var template = new Argv(argv);
            validateTemplate(verb, template, pointer);
            return template;
        }

        private List<Argv.Element> templateElements(List<JsonNode> elements, String pointer, boolean canonical,
                boolean mutation) {
            var argv = new ArrayList<Argv.Element>();
            for (var index = 0; index < elements.size(); index++) {
                var element = elements.get(index);
                var elementPointer = pointer + "/" + index;
                if (element.isString()) {
                    argv.add(new Argv.Literal(templateArgument(element, elementPointer, canonical, mutation)));
                } else if (element.isArray()) {
                    argv.add(ArgumentTemplateRules.group(
                            argumentGroup(element, elementPointer, canonical, mutation)));
                } else {
                    throw BuildSystemRecordRefusal.invalid(document, elementPointer,
                            "a template element is a string or an argument group");
                }
            }
            return argv;
        }

        private String templateArgument(JsonNode element, String pointer, boolean canonical, boolean mutation) {
            var value = text(element, pointer, "argument", 1024);
            if (value.isEmpty()) {
                throw BuildSystemRecordRefusal.invalid(document, pointer, "an argument is not empty");
            }
            if (canonical) {
                rejectForbiddenFlag(value, pointer, mutation);
            }
            return value;
        }

        private void validateTemplate(@Nullable String verb, Argv template, String pointer) {
            var violations = ArgumentTemplateRules.validate(verb, template);
            if (violations.isEmpty()) {
                return;
            }
            var violation = violations.getFirst();
            throw BuildSystemRecordRefusal.invalid(document, violationPointer(pointer, violation),
                    violation.message());
        }

        private static String violationPointer(String pointer, ArgumentTemplateRules.Violation violation) {
            var violationPointer = pointer;
            if (violation.elementIndex() != null) {
                violationPointer = pointer + "/" + violation.elementIndex();
                if (violation.argumentIndex() != null) {
                    violationPointer = violationPointer + "/" + violation.argumentIndex();
                }
            }
            return violationPointer;
        }

        private List<String> argumentGroup(JsonNode node, String pointer, boolean canonical, boolean mutation) {
            var elements = node.elements();
            if (elements.isEmpty()) {
                throw BuildSystemRecordRefusal.invalid(document, pointer, "an argument group is not empty");
            }
            var arguments = new ArrayList<String>();
            for (var index = 0; index < elements.size(); index++) {
                var elementPointer = pointer + "/" + index;
                var value = text(elements.get(index), elementPointer, "group argument", 1024);
                if (value.isEmpty()) {
                    throw BuildSystemRecordRefusal.invalid(document, elementPointer,
                            "a group argument is not empty");
                }
                if (canonical) {
                    rejectForbiddenFlag(value, elementPointer, mutation);
                }
                arguments.add(value);
            }
            return arguments;
        }

        private void rejectForbiddenFlag(String value, String pointer, boolean mutation) {
            for (var flag : FORBIDDEN_SHORT_FLAGS) {
                if (mutation && PROPERTY_DEFINITION_FLAG.equals(flag)) {
                    continue;
                }
                if (value.startsWith(flag)) {
                    throw BuildSystemRecordRefusal.invalid(document, pointer,
                            "a canonical template argument is the forbidden free flag '%s'".formatted(flag));
                }
            }
            for (var flag : FORBIDDEN_LONG_FLAGS) {
                if (value.equals(flag) || value.startsWith(flag + "=")) {
                    throw BuildSystemRecordRefusal.invalid(document, pointer,
                            "a canonical template argument is the forbidden free flag '%s'".formatted(flag));
                }
            }
        }

        private String implementation(String name, JsonNode node, Set<String> allowed, boolean allowsProjectScript) {
            var pointer = pointer("", name);
            var value = text(node, pointer, name, 128);
            if (!IMPLEMENTATION_ID.matcher(value).matches()) {
                throw BuildSystemRecordRefusal.invalid(document, pointer,
                        "'%s' has the undeclared value '%s'".formatted(name, value));
            }
            if (!allowed.contains(value) && !(allowsProjectScript && PROJECT_SCRIPT.equals(value))) {
                throw BuildSystemRecordRefusal.unknownImplementation(document, pointer,
                        "'%s' names the unknown implementation id '%s'".formatted(name, value));
            }
            return value;
        }

        private Optional<String> coverageParser(JsonNode root) {
            var node = optional(root, NAME_COVERAGE_PARSER).orElse(null);
            if (node == null || node.isNull()) {
                return Optional.empty();
            }
            return Optional.of(implementation(NAME_COVERAGE_PARSER, node, registries.coverageParsers(), false));
        }

        private Optional<String> mutationParser(JsonNode root) {
            var node = optional(root, NAME_MUTATION_PARSER).orElse(null);
            if (node == null || node.isNull()) {
                return Optional.empty();
            }
            return Optional.of(implementation(NAME_MUTATION_PARSER, node, registries.mutationParsers(), false));
        }

        private void object(JsonNode node, String pointer, String name, Set<String> required, Set<String> allowed) {
            if (!node.isObject()) {
                throw BuildSystemRecordRefusal.invalid(document, pointer, JSON_OBJECT.formatted(name));
            }
            for (var member : node.members().keySet()) {
                if (!allowed.contains(member)) {
                    throw BuildSystemRecordRefusal.invalid(document, pointer(pointer, member),
                            "'%s' declares no member '%s'".formatted(name, member));
                }
            }
            for (var member : new TreeSet<>(required)) {
                if (node.member(member).isEmpty()) {
                    throw BuildSystemRecordRefusal.invalid(document, pointer(pointer, member),
                            "'%s' requires '%s'".formatted(name, member));
                }
            }
        }

        private void requireMembers(JsonNode node, String pointer, Set<String> required) {
            for (var member : new TreeSet<>(required)) {
                if (node.member(member).isEmpty()) {
                    throw BuildSystemRecordRefusal.invalid(document, pointer(pointer, member),
                            "the record requires '%s'".formatted(member));
                }
            }
        }

        private JsonNode required(JsonNode node, String pointer, String name) {
            return node.member(name).orElseThrow(() -> BuildSystemRecordRefusal.invalid(document, pointer(pointer, name),
                    "the record requires '%s'".formatted(name)));
        }

        private Optional<JsonNode> optional(JsonNode node, String name) {
            return node.member(name);
        }

        private List<JsonNode> array(JsonNode node, String pointer, String name, int min, int max) {
            if (!node.isArray()) {
                throw BuildSystemRecordRefusal.invalid(document, pointer, "'%s' is a JSON array".formatted(name));
            }
            var elements = node.elements();
            if (elements.size() < min || elements.size() > max) {
                throw BuildSystemRecordRefusal.invalid(document, pointer, "'%s' holds %d values, outside %d..%d"
                        .formatted(name, elements.size(), min, max));
            }
            return elements;
        }

        private String text(JsonNode node, String pointer, String name, int max) {
            var value = node.text().orElseThrow(() -> BuildSystemRecordRefusal.invalid(document, pointer,
                    "'%s' is a JSON string".formatted(name)));
            var characters = value.codePointCount(0, value.length());
            if (characters > max) {
                throw BuildSystemRecordRefusal.invalid(document, pointer, "'%s' has %d characters, more than %d"
                        .formatted(name, characters, max));
            }
            return value;
        }

        private boolean bool(JsonNode node, String pointer, String name) {
            return node.booleanValue().orElseThrow(() -> BuildSystemRecordRefusal.invalid(document, pointer,
                    "'%s' is a JSON boolean".formatted(name)));
        }

        private String pointer(String parent, String name) {
            return BuildSystemRecordRefusal.pointer(parent, name);
        }
    }
}
