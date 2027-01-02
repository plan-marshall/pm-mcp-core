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
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;
import java.util.stream.Collectors;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ArgumentTemplateRules;
import de.planmarshall.core.store.ProjectEnrolment.Argv;

/**
 * Renders a {@code mutation} template from the caller's {@link MutationRenderInput} and the template's change group
 * (Domain Extensions § Change Group of a {@code mutation} Template; Job Runtime § Server-only {@code mutation} Verb).
 * <p>
 * The three change placeholders render from one parsed change list: {@code {changed_ranges}} the sorted
 * {@code <path>:<start>-<end>} entries, {@code {changed_files}} the sorted distinct paths and {@code {changed_classes}}
 * the sorted distinct ASCII binary class names derived from each path below its longest matching source root.
 * {@code {job_dir}} and {@code {workers}} are replaced in the template's literals, and {@code {module}} in the
 * module-argument group, which a whole-tree job omits. A value that cannot be rendered is a {@link Refused}, never a
 * partial argument vector.
 *
 * @since 0.1
 */
@UtilityClass
public final class MutationTemplateRenderer {

    /**
     * The outcome of rendering a mutation template.
     *
     * @since 0.1
     */
    public sealed interface Result permits Rendered, Refused {
    }

    /**
     * The rendered arguments after the verified executable.
     *
     * @param arguments the arguments, in order
     * @since 0.1
     */
    public record Rendered(List<String> arguments) implements Result {

        /** @throws NullPointerException if the list or an element is {@code null} */
        public Rendered {
            arguments = List.copyOf(Objects.requireNonNull(arguments, "arguments"));
        }
    }

    /**
     * The template or the change list could not be rendered; no job starts.
     *
     * @param reason why the template or the change list cannot be rendered
     * @since 0.1
     */
    public record Refused(String reason) implements Result {

        /**
         * @throws NullPointerException     if the reason is {@code null}
         * @throws IllegalArgumentException if the reason is blank
         */
        public Refused {
            Objects.requireNonNull(reason, "reason");
            if (reason.isBlank()) {
                throw new IllegalArgumentException("reason must not be blank");
            }
        }
    }

    /**
     * Renders the mutation template.
     *
     * @param template the mutation template, validated by {@link ArgumentTemplateRules}
     * @param module   the module of a module-scoped job; {@code null} for a whole-tree job
     * @param input    the caller's change list, source roots, job directory and worker count; {@code null} when absent
     * @return the rendered arguments or the refusal
     */
    public static Result render(Argv template, @Nullable String module, @Nullable MutationRenderInput input) {
        Objects.requireNonNull(template, "template");
        var violations = ArgumentTemplateRules.validate(ArgumentTemplateRules.MUTATION_VERB, template);
        if (!violations.isEmpty()) {
            return new Refused("the template breaks the argument template rules: "
                    + violations.getFirst().message());
        }
        if (input == null) {
            return new Refused("the mutation job carries no change list");
        }
        List<Change> changes;
        try {
            changes = parse(input.changes());
        } catch (IllegalArgumentException failure) {
            return new Refused("the change list cannot be rendered: " + failure.getMessage());
        }
        var placeholder = changePlaceholder(template);
        if (placeholder.isEmpty()) {
            return new Refused("the template carries no change placeholder");
        }
        String value;
        try {
            value = renderValue(placeholder.get(), changes, input);
        } catch (IllegalArgumentException failure) {
            return new Refused(failure.getMessage());
        }
        return new Rendered(renderElements(template, module, input, placeholder.get(), value));
    }

    private static String renderValue(String placeholder, List<Change> changes, MutationRenderInput input) {
        return switch (placeholder) {
            case ArgumentTemplateRules.CHANGED_CLASSES -> renderClasses(changes, input.sourceRoots());
            case ArgumentTemplateRules.CHANGED_RANGES -> renderRanges(changes);
            case ArgumentTemplateRules.CHANGED_FILES -> renderFiles(changes);
            default -> throw new IllegalStateException("unknown change placeholder");
        };
    }

    private static List<String> renderElements(Argv template, @Nullable String module, MutationRenderInput input,
            String placeholder, String value) {
        var arguments = new ArrayList<String>();
        for (var element : template.elements()) {
            switch (element) {
                case Argv.Literal(var literal) -> arguments.add(renderLiteral(literal, input));
                case Argv.ModuleGroup(var group) when module != null -> addModuleArguments(arguments, group, module);
                case Argv.ModuleGroup(_) -> {
                    // A whole-tree job omits the module-argument group.
                }
                case Argv.ChangeGroup(var group) -> addChangeArguments(arguments, group, placeholder, value);
            }
        }
        return arguments;
    }

    private static String renderLiteral(String literal, MutationRenderInput input) {
        return literal
                .replace(ArgumentTemplateRules.WORKERS_PLACEHOLDER, Integer.toString(input.workers()))
                .replace(ArgumentTemplateRules.JOB_DIR_PLACEHOLDER, input.jobDirectory());
    }

    private static void addModuleArguments(List<String> arguments, List<String> group, String module) {
        for (var argument : group) {
            arguments.add(argument.replace(ArgumentTemplateRules.MODULE_PLACEHOLDER, module));
        }
    }

    private static void addChangeArguments(List<String> arguments, List<String> group, String placeholder, String value) {
        for (var argument : group) {
            arguments.add(argument.replace(placeholder, value));
        }
    }

    private static Optional<String> changePlaceholder(Argv template) {
        for (var element : template.elements()) {
            if (element instanceof Argv.ChangeGroup(var group)) {
                for (var argument : group) {
                    for (var token : ArgumentTemplateRules.CHANGE_PLACEHOLDERS) {
                        if (argument.contains(token)) {
                            return Optional.of(token);
                        }
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static String renderRanges(List<Change> changes) {
        return changes.stream().map(Change::entry).collect(Collectors.joining(","));
    }

    private static String renderFiles(List<Change> changes) {
        var paths = new TreeSet<String>();
        changes.forEach(change -> paths.add(change.path()));
        return String.join(",", paths);
    }

    private static String renderClasses(List<Change> changes, List<String> sourceRoots) {
        var roots = new ArrayList<String>();
        for (var sourceRoot : sourceRoots) {
            var normalized = sourceRoot.replace('\\', '/');
            while (normalized.endsWith("/") && normalized.length() > 1) {
                normalized = normalized.substring(0, normalized.length() - 1);
            }
            roots.add(".".equals(normalized) ? "" : normalized);
        }
        roots.sort(Comparator.comparingInt(String::length).reversed());
        var classes = new TreeSet<String>();
        for (var change : changes) {
            if (isInfoFile(change.path())) {
                continue;
            }
            classes.add(classNameOf(change.path(), roots));
        }
        if (classes.isEmpty()) {
            throw new IllegalArgumentException("no changed class can be rendered");
        }
        return String.join(",", classes);
    }

    private static boolean isInfoFile(String path) {
        var name = path.substring(path.lastIndexOf('/') + 1);
        return "package-info.java".equals(name) || "module-info.java".equals(name);
    }

    private static String classNameOf(String path, List<String> roots) {
        var matched = matchingRoot(path, roots);
        var relative = matched.isEmpty() ? path : path.substring(matched.length() + 1);
        var slash = relative.lastIndexOf('/');
        var directory = slash < 0 ? "" : relative.substring(0, slash);
        var name = relative.substring(slash + 1);
        var stem = stemOf(name);
        var segments = new ArrayList<String>();
        if (!directory.isEmpty()) {
            for (var segment : directory.split("/", -1)) {
                requireAsciiIdentifier(segment);
                segments.add(segment);
            }
        }
        requireAsciiIdentifier(stem);
        segments.add(stem);
        return String.join(".", segments);
    }

    private static String matchingRoot(String path, List<String> roots) {
        for (var root : roots) {
            if (root.isEmpty() || path.startsWith(root + "/")) {
                return root;
            }
        }
        throw new IllegalArgumentException("a changed file lies outside every source root");
    }

    private static String stemOf(String name) {
        var dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) {
            throw new IllegalArgumentException("a changed file names no class");
        }
        return name.substring(0, dot);
    }

    private static void requireAsciiIdentifier(String value) {
        if (!isAsciiIdentifier(value)) {
            throw new IllegalArgumentException("a changed path is not a valid ASCII binary class name");
        }
    }

    private static boolean isAsciiIdentifier(String value) {
        if (value.isEmpty() || !isAsciiIdentifierStart(value.charAt(0))) {
            return false;
        }
        for (var index = 1; index < value.length(); index++) {
            if (!isAsciiIdentifierPart(value.charAt(index))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isAsciiIdentifierStart(char value) {
        return value >= 'a' && value <= 'z' || value >= 'A' && value <= 'Z' || value == '_' || value == '$';
    }

    private static boolean isAsciiIdentifierPart(char value) {
        return isAsciiIdentifierStart(value) || value >= '0' && value <= '9';
    }

    private static List<Change> parse(String changes) {
        if (changes.isBlank()) {
            throw new IllegalArgumentException("the change list is empty");
        }
        var parsed = new ArrayList<Change>();
        for (var raw : changes.split(",", -1)) {
            parsed.add(parseEntry(raw));
        }
        parsed.sort(Comparator.comparing(Change::path).thenComparingInt(Change::start).thenComparingInt(Change::end));
        return List.copyOf(parsed);
    }

    private static Change parseEntry(String raw) {
        if (raw.isEmpty()) {
            throw new IllegalArgumentException("an entry is empty");
        }
        var colon = raw.indexOf(':');
        if (colon <= 0 || raw.indexOf(':', colon + 1) >= 0) {
            throw new IllegalArgumentException("an entry is not <path>:<start>-<end>");
        }
        var path = raw.substring(0, colon);
        if (!isPrintablePath(path)) {
            throw new IllegalArgumentException("a path is not printable ASCII without a comma or a colon");
        }
        var range = raw.substring(colon + 1);
        var dash = range.indexOf('-');
        if (dash <= 0 || range.indexOf('-', dash + 1) >= 0) {
            throw new IllegalArgumentException("an entry is not <path>:<start>-<end>");
        }
        int start;
        int end;
        try {
            start = Integer.parseInt(range.substring(0, dash));
            end = Integer.parseInt(range.substring(dash + 1));
        } catch (NumberFormatException _) {
            throw new IllegalArgumentException("a line range is not an integer");
        }
        if (start < 1 || end < start) {
            throw new IllegalArgumentException("a line range is not a valid range");
        }
        return new Change(path, start, end);
    }

    private static boolean isPrintablePath(String path) {
        if (path.isEmpty()) {
            return false;
        }
        for (var index = 0; index < path.length(); index++) {
            var value = path.charAt(index);
            if (value < 0x20 || value > 0x7E || value == ',' || value == ':') {
                return false;
            }
        }
        return true;
    }

    /** One changed line range of one changed production file. */
    private record Change(String path, int start, int end) {

        /** @return the entry in the {@code <path>:<start>-<end>} grammar of the {@code changes} argument */
        private String entry() {
            return path + ":" + start + "-" + end;
        }
    }
}
