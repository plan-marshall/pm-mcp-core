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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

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

    /** The verbs only the runtime itself runs; a worker and pm_build.command cannot ask for them. */
    public static final Set<String> SERVER_ONLY_VERBS = Set.of("prepare", MUTATION_VERB);

    /** The refusal message when a vector carries more than one module-argument group. */
    public static final String MULTIPLE_MODULE_GROUPS = "An argument vector has at most one module-argument group";

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{[^{}]*}");

    private static final Set<String> JOB_PLACEHOLDERS = Set.of(JOB_DIR_PLACEHOLDER, WORKERS_PLACEHOLDER);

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
        var moduleGroups = 0;
        var changeGroups = 0;
        var literals = 0;
        for (var index = 0; index < template.elements().size(); index++) {
            var element = template.elements().get(index);
            switch (element) {
                case Argv.Literal(var value) -> {
                    literals++;
                    for (var token : tokens(value)) {
                        if (mutation && JOB_PLACEHOLDERS.contains(token)) {
                            continue;
                        }
                        violations.add(new Violation(index, null,
                                "a literal argument names no allowed placeholder: '%s'".formatted(token)));
                    }
                }
                case Argv.ModuleGroup(var arguments) -> {
                    moduleGroups++;
                    var module = false;
                    var groupTokens = 0;
                    for (var argumentIndex = 0; argumentIndex < arguments.size(); argumentIndex++) {
                        for (var token : tokens(arguments.get(argumentIndex))) {
                            groupTokens++;
                            if (MODULE_PLACEHOLDER.equals(token)) {
                                module = true;
                            } else {
                                violations.add(new Violation(index, argumentIndex,
                                        "a module-argument group names no placeholder but {module}: '%s'"
                                                .formatted(token)));
                            }
                        }
                    }
                    if (!module && groupTokens == 0) {
                        violations.add(new Violation(index, null, "a module-argument group contains {module}"));
                    }
                }
                case Argv.ChangeGroup(var arguments) -> {
                    changeGroups++;
                    var tokens = new ArrayList<String>();
                    for (var argument : arguments) {
                        tokens.addAll(tokens(argument));
                    }
                    if (tokens.size() != 1 || !CHANGE_PLACEHOLDERS.contains(tokens.getFirst())) {
                        violations.add(new Violation(index, null, changeGroupMessage(tokens)));
                    }
                }
            }
        }
        if (moduleGroups > 1) {
            violations.add(new Violation(null, null, MULTIPLE_MODULE_GROUPS));
        }
        if (mutation && changeGroups != 1) {
            violations.add(new Violation(null, null, "a mutation template carries exactly one change group"));
        }
        if (!mutation && changeGroups > 0) {
            violations.add(new Violation(null, null, "a template of another verb carries no change group"));
        }
        if (literals == 0) {
            violations.add(new Violation(null, null,
                    "a template carries at least one literal argument outside its groups"));
        }
        return List.copyOf(violations);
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
