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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.store.ProjectEnrolment.Argv;

/**
 * The one set of placeholder and group rules of an argument template, applied by the build-system record validator,
 * the enrolment policy and the job's argument check (Domain Extensions § Enrolled Argument Templates; § Build Systems).
 * <p>
 * A template carries literal arguments and at most one module-argument group, whose arguments may name only
 * {@code {module}} and at least one of them must. A template of the verb {@code mutation} holds exactly one change
 * group, whose arguments carry exactly one of {@code {changed_classes}}, {@code {changed_ranges}} and
 * {@code {changed_files}}, and its literals may name {@code {job_dir}} and {@code {workers}}. Every other template
 * holds no change group, and no other placeholder exists. A template carries at least one literal outside its groups.
 *
 * @since 0.1
 */
@UtilityClass
public final class ArgumentTemplateRules {

    /** The one placeholder of a module-argument group. */
    public static final String MODULE_PLACEHOLDER = "{module}";

    /** The placeholder rendering the changed production classes. */
    public static final String CHANGED_CLASSES = "{changed_classes}";

    /** The placeholder rendering the changed line ranges. */
    public static final String CHANGED_RANGES = "{changed_ranges}";

    /** The placeholder rendering the changed files. */
    public static final String CHANGED_FILES = "{changed_files}";

    /** The placeholder of the job's own directory, admitted in a mutation template. */
    public static final String JOB_DIR_PLACEHOLDER = "{job_dir}";

    /** The placeholder of the processors the job may use, admitted in a mutation template. */
    public static final String WORKERS_PLACEHOLDER = "{workers}";

    /** The verb whose template carries the change group and the job placeholders. */
    public static final String MUTATION_VERB = "mutation";

    /** The change placeholders a change group carries exactly one of. */
    public static final Set<String> CHANGE_PLACEHOLDERS = Set.of(CHANGED_CLASSES, CHANGED_RANGES, CHANGED_FILES);

    /**
     * The verbs only the runtime itself runs; a worker and pm_build.command cannot ask for them. Derived at run time
     * from the exclusion of {@code command_names} in {@code build-system-v1.schema.json}, so the schema is the one
     * authoritative list and the Java users cannot drift from it.
     */
    public static final Set<String> SERVER_ONLY_VERBS = readServerOnlyVerbs();

    /** The refusal message when a vector carries more than one module-argument group. */
    public static final String MULTIPLE_MODULE_GROUPS = "An argument vector has at most one module-argument group";

    private static final String BUILD_SYSTEM_SCHEMA =
            "/de/planmarshall/core/buildsystem/build-system-v1.schema.json";

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{[^{}]*}");

    /**
     * A build-tool property expression such as Maven's {@code ${project.artifactId}}, passed through by the server in a
     * mutation template's literal and expanded by the build tool for each module.
     */
    private static final Pattern BUILD_TOOL_EXPRESSION = Pattern.compile("\\$\\{[^{}]*}");

    private static final Set<String> JOB_PLACEHOLDERS = Set.of(JOB_DIR_PLACEHOLDER, WORKERS_PLACEHOLDER);

    private static Set<String> readServerOnlyVerbs() {
        try (var stream = ArgumentTemplateRules.class.getResourceAsStream(BUILD_SYSTEM_SCHEMA)) {
            if (stream == null) {
                throw new IllegalStateException("the build-system schema resource is absent");
            }
            var schema = JsonDocument.parse(stream.readAllBytes(), "build-system-v1.schema.json");
            var commandNames = schema.member("properties")
                    .flatMap(properties -> properties.member("command_names"))
                    .orElseThrow(() -> new IllegalStateException("the schema names no command_names"));
            var propertyNames = commandNames.member("propertyNames")
                    .orElseThrow(() -> new IllegalStateException("command_names names no propertyNames"));
            var exclusion = propertyNames.member("allOf")
                    .flatMap(allOf -> allOf.elements().stream()
                            .map(rule -> rule.member("not").flatMap(not -> not.member("enum")))
                            .flatMap(Optional::stream).findFirst())
                    .orElseThrow(() -> new IllegalStateException("command_names names no excluded verb enum"));
            var verbs = new TreeSet<String>();
            for (var element : exclusion.elements()) {
                verbs.add(element.text()
                        .orElseThrow(() -> new IllegalStateException("a server-only verb is not text")));
            }
            if (verbs.isEmpty()) {
                throw new IllegalStateException("the schema excludes no server-only verb");
            }
            return Collections.unmodifiableSet(verbs);
        } catch (IOException e) {
            throw new IllegalStateException("the build-system schema could not be read", e);
        }
    }

    /**
     * One rule violation of a template.
     *
     * @param elementIndex  the index of the violating element; {@code null} for a template-level violation
     * @param argumentIndex the index inside a group; {@code null} outside a group or for a group-level violation
     * @param message       what rule is broken
     * @since 0.1
     */
    public record Violation(@Nullable Integer elementIndex, @Nullable Integer argumentIndex, String message) {

        /** @throws NullPointerException if the message is {@code null} */
        public Violation {
            Objects.requireNonNull(message, "message");
        }
    }

    /**
     * Checks a template against the shared rules.
     *
     * @param verb     the canonical build verb whose template it is; {@code null} for a discovery or provider vector
     * @param template the template
     * @return the violations, empty when the template complies
     */
    public static List<Violation> validate(@Nullable String verb, Argv template) {
        Objects.requireNonNull(template, "template");
        var mutation = MUTATION_VERB.equals(verb);
        var violations = new ArrayList<Violation>();
        var counts = new ElementCounts();
        for (var index = 0; index < template.elements().size(); index++) {
            validateElement(template.elements().get(index), index, mutation, violations, counts);
        }
        validateCounts(mutation, counts, violations);
        return List.copyOf(violations);
    }

    private static void validateElement(Argv.Element element, int index, boolean mutation,
            List<Violation> violations, ElementCounts counts) {
        switch (element) {
            case Argv.Literal(var value) -> {
                counts.literals++;
                validateLiteral(value, index, mutation, violations);
            }
            case Argv.ModuleGroup(var arguments) -> {
                counts.moduleGroups++;
                validateModuleGroup(arguments, index, violations);
            }
            case Argv.ChangeGroup(var arguments) -> {
                counts.changeGroups++;
                validateChangeGroup(arguments, index, violations);
            }
        }
    }

    private static void validateLiteral(String value, int index, boolean mutation, List<Violation> violations) {
        var checked = mutation ? BUILD_TOOL_EXPRESSION.matcher(value).replaceAll("") : value;
        for (var token : tokens(checked)) {
            if (!mutation || !JOB_PLACEHOLDERS.contains(token)) {
                violations.add(new Violation(index, null,
                        "a literal argument names no allowed placeholder: '%s'".formatted(token)));
            }
        }
    }

    private static void validateModuleGroup(List<String> arguments, int index, List<Violation> violations) {
        var module = false;
        var groupTokens = 0;
        for (var argumentIndex = 0; argumentIndex < arguments.size(); argumentIndex++) {
            for (var token : tokens(arguments.get(argumentIndex))) {
                groupTokens++;
                if (MODULE_PLACEHOLDER.equals(token)) {
                    module = true;
                } else {
                    violations.add(new Violation(index, argumentIndex,
                            "a module-argument group names no placeholder but {module}: '%s'".formatted(token)));
                }
            }
        }
        if (!module && groupTokens == 0) {
            violations.add(new Violation(index, null, "a module-argument group contains {module}"));
        }
    }

    private static void validateChangeGroup(List<String> arguments, int index, List<Violation> violations) {
        var tokens = new ArrayList<String>();
        for (var argumentIndex = 0; argumentIndex < arguments.size(); argumentIndex++) {
            var argument = arguments.get(argumentIndex);
            if (hasResidualBrace(argument)) {
                violations.add(new Violation(index, argumentIndex,
                        "a change-group argument carries a brace outside its change placeholder"));
                return;
            }
            tokens.addAll(tokens(argument));
        }
        if (tokens.size() != 1 || !CHANGE_PLACEHOLDERS.contains(tokens.getFirst())) {
            violations.add(new Violation(index, null, changeGroupMessage(tokens)));
        }
    }

    private static boolean hasResidualBrace(String argument) {
        var matcher = PLACEHOLDER.matcher(argument);
        var remainder = matcher.replaceAll("");
        return remainder.indexOf('{') >= 0 || remainder.indexOf('}') >= 0;
    }

    private static void validateCounts(boolean mutation, ElementCounts counts, List<Violation> violations) {
        if (counts.moduleGroups > 1) {
            violations.add(new Violation(null, null, MULTIPLE_MODULE_GROUPS));
        }
        if (mutation && counts.changeGroups != 1) {
            violations.add(new Violation(null, null, "a mutation template carries exactly one change group"));
        }
        if (!mutation && counts.changeGroups > 0) {
            violations.add(new Violation(null, null, "a template of another verb carries no change group"));
        }
        if (counts.literals == 0) {
            violations.add(new Violation(null, null,
                    "a template carries at least one literal argument outside its groups"));
        }
    }

    private static final class ElementCounts {

        private int moduleGroups;
        private int changeGroups;
        private int literals;
    }

    /**
     * Classifies a nested argument group by its placeholders: a group naming a change placeholder is a change group,
     * every other group is a module-argument group whose placeholders the shared rules check.
     *
     * @param arguments the arguments of the nested array
     * @return the group element
     */
    public static Argv.Element group(List<String> arguments) {
        for (var argument : arguments) {
            for (var token : tokens(argument)) {
                if (CHANGE_PLACEHOLDERS.contains(token)) {
                    return new Argv.ChangeGroup(arguments);
                }
            }
        }
        return new Argv.ModuleGroup(arguments);
    }

    private static String changeGroupMessage(List<String> tokens) {
        if (tokens.isEmpty()) {
            return "a change group carries exactly one of {changed_classes}, {changed_ranges}, {changed_files}";
        }
        if (tokens.size() == 1) {
            return "a change group names no placeholder but the change placeholders: '%s'".formatted(tokens.getFirst());
        }
        return "a change group carries exactly one of {changed_classes}, {changed_ranges}, {changed_files}";
    }

    private static List<String> tokens(String argument) {
        var matcher = PLACEHOLDER.matcher(argument);
        var tokens = new ArrayList<String>();
        while (matcher.find()) {
            tokens.add(matcher.group());
        }
        return tokens;
    }
}
