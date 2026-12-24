/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.domain.DiscoveryJobOutput;
import de.planmarshall.core.domain.DiscoveryJobOutput.ExternalDependency;

/**
 * The parse of the Gradle discovery job's text output into one {@link DiscoveryJobOutput} per project (Domain Extensions
 * § Server-Owned Module Discovery).
 * <p>
 * The job runs {@code properties}, {@code dependencies} and {@code tasks} with {@code --console=plain}. Its output
 * separates the projects with a line of dashes around {@code Root project '<name>'} or {@code Project ':<path>'}, names
 * the running task with {@code > Task :<path>:<task>}, and states the dependency trees of the {@code dependencies}
 * report per configuration. The parse is keyed by the Gradle project path the output names ({@code :} for the root
 * project, {@code :app} for a subproject).
 * <p>
 * A direct dependency stated as {@code project ':lib'} is a module dependency, every other one is external with the
 * configuration it is resolved in. The source sets come from the configurations' own descriptions ({@code for source
 * set 'main'}, {@code for source set 'test'}), and the applied plugins from a {@code plugins: [<id>]} property the report
 * states — Gradle 9 prints {@code plugins: Plugin collection} and then names no id, so a compiled-template run leaves
 * {@link DiscoveryJobOutput#plugins()} empty.
 * <p>
 * A project whose dependencies were not read completely is not reported ({@link DiscoveryJobOutput#reported()}), and its
 * diagnostics say why: the output holds no dependency report of it, it ends without the build's closing line inside that
 * report, or a line of a tree, at any depth, has no readable coordinate or stands under no configuration. An output
 * that ends without the closing line after the report costs no dependency, so it is a diagnostic of a reported project;
 * so is a dependency on files, which Gradle prints as {@code unspecified} because it has no coordinate.
 *
 * @since 0.1
 */
@UtilityClass
public final class GradleDiscoveryOutputParser {

    private static final String ROOT_PROJECT = "Root project '";
    private static final String PROJECT = "Project '";
    private static final String TASK = "> Task ";
    private static final String BUILD = "BUILD ";
    private static final String DASH = "-";
    private static final String PROJECT_SEPARATOR = ":";
    private static final String CONFIGURATION_SEPARATOR = " - ";
    private static final String PROJECT_DEPENDENCY = "project ";
    private static final String QUOTE = "'";
    private static final String NO_DEPENDENCY = "No dependencies";
    private static final String NO_CONFIGURATION = "No configurations";
    private static final String PLUS_BRANCH = "+--- ";
    private static final String LAST_BRANCH = "\\--- ";
    private static final String PIPE_INDENT = "|    ";
    private static final String SPACE_INDENT = "     ";
    private static final String PROPERTY_SEPARATOR = ": ";
    private static final String SOURCE_SETS = "sourceSets";
    private static final String PLUGINS = "plugins";
    private static final String LIST_START = "[";
    private static final String LIST_END = "]";
    private static final String ELEMENT_SEPARATOR = ",";
    private static final String SOURCE_SET = "source set ";
    private static final String PLUGIN_SUFFIX = "Plugin";
    private static final String GENERATED = "@";
    private static final String ROOT_PATH = ":";
    private static final String CONSTRAINT = "(c)";
    /** What Gradle prints in the place of the coordinate of a dependency on files. */
    private static final String FILE_DEPENDENCY = "unspecified";
    private static final int DIRECT_DEPTH = 1;
    private static final int MINIMUM_DASHES = 40;
    private static final Pattern SOURCE_SET_NAME = Pattern.compile("source set '([^']+)'");
    private static final Pattern FEATURE_NAME = Pattern.compile("the '([^']+)' feature");
    private static final Pattern PROPERTY_LINE = Pattern.compile("^[A-Za-z][A-Za-z0-9_.]*: .*$");
    private static final Pattern CONFIGURATION_LINE = Pattern.compile("^[A-Za-z_][A-Za-z0-9_.-]*$");
    /** The mark Gradle prints behind a heading, such as {@code (n)} for a configuration that is not resolved. */
    private static final Pattern HEADING_MARK = Pattern.compile(" \\([a-z]\\)$");

    /** The reporting task a section of the output belongs to. */
    private enum Section {
        NONE,
        PROPERTIES,
        DEPENDENCIES,
        TASKS
    }

    /**
     * @param output the job's text output, the three tasks' streams as one document
     * @return the parsed output per project path ({@code :} for the root project), in the order the output names them
     */
    public static Map<String, DiscoveryJobOutput> parse(String output) {
        Objects.requireNonNull(output, "output");
        var reading = new Reading();
        var state = new State();
        for (var line : output.lines().toList()) {
            read(reading, state, line);
        }
        reading.truncated(state);
        return reading.outputs();
    }

    private static void read(Reading reading, State state, String line) {
        if (line.startsWith(BUILD)) {
            state.closed = true;
            return;
        }
        if (line.startsWith(TASK)) {
            state.section = section(line);
            state.configuration = null;
            var project = taskProject(line);
            project.ifPresent(path -> {
                state.project = path;
                reading.project(path);
            });
            return;
        }
        if (isSeparator(line)) {
            state.heading = true;
            return;
        }
        if (state.heading) {
            state.heading = false;
            var project = projectPath(line, state.project);
            if (project.isPresent()) {
                reading.project(project.get());
                state.project = project.get();
                state.configuration = null;
                return;
            }
        }
        if (line.isEmpty()) {
            return;
        }
        switch (state.section) {
            case PROPERTIES -> reading.property(state.project, line);
            case DEPENDENCIES -> readDependency(reading, state, line);
            case TASKS -> {
                // The tasks report names the projects of the build and states no fact of the shape.
            }
            case NONE -> {
                // A line before the first reporting task belongs to the build's own log.
            }
        }
    }

    private static void readDependency(Reading reading, State state, String line) {
        if (line.startsWith(NO_DEPENDENCY) || line.startsWith(NO_CONFIGURATION)) {
            reading.dependencyReport(state.project);
            return;
        }
        var branch = branch(line);
        if (branch.isPresent()) {
            reading.dependencyReport(state.project);
            if (state.configuration == null) {
                reading.unreadable(state.project, "a dependency line names no configuration: " + line.trim());
                return;
            }
            reading.dependency(state.project, state.configuration, branch.get());
            return;
        }
        if (isConfiguration(line)) {
            state.configuration = configurationName(line);
            reading.sourceSets(state.project, line);
            return;
        }
        if (looksLikeTree(line)) {
            reading.dependencyReport(state.project);
            reading.unreadable(state.project, "an unreadable dependency line: " + line.trim());
        }
    }

    /** @return whether a line starts a dependency tree, so that a line of it the parser cannot read is a diagnostic */
    private static boolean looksLikeTree(String line) {
        var text = line.stripLeading();
        return text.startsWith("+") || text.startsWith("\\") || text.startsWith("|");
    }

    private static boolean isSeparator(String line) {
        return line.length() >= MINIMUM_DASHES && line.chars().allMatch(character -> DASH.charAt(0) == character);
    }

    private static Optional<String> projectPath(String line, String currentProject) {
        if (line.startsWith(ROOT_PROJECT)) {
            return quotedName(line, ROOT_PROJECT).map(_ -> ROOT_PATH);
        }
        if (line.startsWith(PROJECT)) {
            var expected = PROJECT + currentProject + QUOTE;
            if (!ROOT_PATH.equals(currentProject) && line.startsWith(expected)
                    && (line.length() == expected.length()
                    || line.startsWith(CONFIGURATION_SEPARATOR, expected.length()))) {
                return Optional.of(currentProject);
            }
            return quotedName(line, PROJECT);
        }
        return Optional.empty();
    }

    /**
     * Reads the quoted project name of a heading line; a heading may carry a description after the closing quote
     * ({@code Root project 'x' - <description>}), and Gradle does not escape an apostrophe inside a project name. The
     * line is a project heading only when a quote is followed by the end of the line or by a spaced dash and a
     * non-empty description; the first such quote closes the name.
     */
    private static Optional<String> quotedName(String line, String prefix) {
        var rest = line.substring(prefix.length());
        for (int end = 1; end < rest.length(); end++) {
            if (rest.charAt(end) != '\'') {
                continue;
            }
            var suffix = rest.substring(end + 1);
            if (suffix.isEmpty() || suffix.startsWith(CONFIGURATION_SEPARATOR)
                    && suffix.length() > CONFIGURATION_SEPARATOR.length()) {
                return Optional.of(rest.substring(0, end));
            }
        }
        return Optional.empty();
    }

    /** @return the project path a task line names, {@code :app} for {@code > Task :app:dependencies} */
    private static Optional<String> taskProject(String line) {
        var path = line.substring(TASK.length()).trim();
        var last = path.lastIndexOf(PROJECT_SEPARATOR);
        if (last <= 0) {
            return Optional.empty();
        }
        return Optional.of(path.substring(0, last));
    }

    private static Section section(String line) {
        if (line.endsWith(":properties")) {
            return Section.PROPERTIES;
        }
        if (line.endsWith(":dependencies")) {
            return Section.DEPENDENCIES;
        }
        if (line.endsWith(":tasks")) {
            return Section.TASKS;
        }
        return Section.NONE;
    }

    private static boolean isConfiguration(String line) {
        return CONFIGURATION_LINE.matcher(configurationName(line)).matches();
    }

    private static String configurationName(String line) {
        var end = line.indexOf(CONFIGURATION_SEPARATOR);
        return HEADING_MARK.matcher(line.substring(0, end < 0 ? line.length() : end).trim()).replaceFirst("");
    }

    private static Optional<Branch> branch(String line) {
        var depth = 0;
        var text = line;
        while (text.startsWith(PIPE_INDENT) || text.startsWith(SPACE_INDENT)) {
            depth++;
            text = text.substring(PIPE_INDENT.length());
        }
        if (!text.startsWith(PLUS_BRANCH) && !text.startsWith(LAST_BRANCH)) {
            return Optional.empty();
        }
        var value = text.substring(PLUS_BRANCH.length()).trim();
        if (value.startsWith(PROJECT_DEPENDENCY) && !value.contains(CONSTRAINT)) {
            var path = value.substring(PROJECT_DEPENDENCY.length()).trim();
            var end = path.indexOf(' ');
            return Optional.of(new Branch(depth + 1,
                    projectReference(path.substring(0, end < 0 ? path.length() : end)), Kind.PROJECT));
        }
        var end = value.indexOf(' ');
        var coordinate = end < 0 ? value : value.substring(0, end);
        if (value.contains(CONSTRAINT)) {
            return Optional.of(new Branch(depth + 1, coordinate, Kind.CONSTRAINT));
        }
        if (FILE_DEPENDENCY.equals(coordinate)) {
            return Optional.of(new Branch(depth + 1, coordinate, Kind.FILES));
        }
        return Optional.of(new Branch(depth + 1, coordinate,
                coordinate.split(PROJECT_SEPARATOR).length >= 2 ? Kind.EXTERNAL : Kind.UNREADABLE));
    }

    /** @return the Gradle project path of a dependency line's project reference, {@code ':lib'} and {@code lib} both */
    private static String projectReference(String reference) {
        var path = reference;
        if (path.length() >= 2 && path.startsWith(QUOTE) && path.endsWith(QUOTE)) {
            path = path.substring(1, path.length() - 1);
        }
        return path.startsWith(PROJECT_SEPARATOR) ? path : PROJECT_SEPARATOR + path;
    }

    /** The state of one parse across the lines of the output. */
    private static final class State {

        private Section section = Section.NONE;
        private String project = ROOT_PATH;
        private String configuration;
        private boolean heading;
        private boolean closed;
    }

    /** The accumulating facts of one project of the output. */
    private static final class Facts {

        private final List<String> plugins = new ArrayList<>();
        private final Set<String> sourceSets = new LinkedHashSet<>();
        private final Set<String> moduleDependencies = new LinkedHashSet<>();
        private final Set<ExternalDependency> externalDependencies = new LinkedHashSet<>();
        private final List<String> diagnostics = new ArrayList<>();
        private boolean dependencyReport;
        private boolean unread;

        /** Records why the dependencies of the project are not known completely. */
        private void unread(String reason) {
            unread = true;
            diagnostics.add(reason);
        }
    }

    /** The facts of every project the output names. */
    private static final class Reading {

        private final Map<String, Facts> facts = new LinkedHashMap<>();

        private Facts factsOf(String project) {
            return facts.computeIfAbsent(project, _ -> new Facts());
        }

        private void project(String project) {
            factsOf(project);
        }

        private void property(String project, String line) {
            if (!PROPERTY_LINE.matcher(line).matches()) {
                return;
            }
            var separator = line.indexOf(PROPERTY_SEPARATOR);
            var name = line.substring(0, separator);
            var value = line.substring(separator + PROPERTY_SEPARATOR.length()).trim();
            var entry = factsOf(project);
            if (SOURCE_SETS.equals(name)) {
                entry.sourceSets.addAll(sourceSets(value));
            } else if (PLUGINS.equals(name)) {
                entry.plugins.addAll(plugins(value));
            }
        }

        /**
         * Reads the source sets a configuration's description names: the report describes a configuration of a source set
         * ("for source set 'main'", "of source set 'test'") and of a feature ("the 'main' feature").
         */
        private void sourceSets(String project, String line) {
            var named = new LinkedHashSet<String>();
            var sourceSet = SOURCE_SET_NAME.matcher(line);
            while (sourceSet.find()) {
                named.add(sourceSet.group(1));
            }
            var feature = FEATURE_NAME.matcher(line);
            while (feature.find()) {
                named.add(feature.group(1));
            }
            if (!named.isEmpty()) {
                factsOf(project).sourceSets.addAll(named);
            }
        }

        private static List<String> sourceSets(String value) {
            return values(value).stream()
                    .filter(sourceSet -> sourceSet.startsWith(SOURCE_SET))
                    .map(sourceSet -> sourceSet.substring(SOURCE_SET.length()).trim())
                    .filter(sourceSet -> !sourceSet.isEmpty())
                    .toList();
        }

        private static List<String> plugins(String value) {
            return values(value).stream()
                    .map(Reading::pluginId)
                    .filter(plugin -> !plugin.isEmpty())
                    .toList();
        }

        private static String pluginId(String plugin) {
            var generated = plugin.indexOf(GENERATED);
            if (generated < 0) {
                // No generated rendering: the report states an id, whose namespace the parser keeps.
                return plugin;
            }
            var name = plugin.substring(0, generated);
            if (!name.endsWith(PLUGIN_SUFFIX)) {
                return plugin;
            }
            var dot = name.lastIndexOf('.');
            if (dot >= 0) {
                name = name.substring(dot + 1);
            }
            return kebabCase(name.substring(0, name.length() - PLUGIN_SUFFIX.length()));
        }

        private static String kebabCase(String name) {
            var builder = new StringBuilder(name.length() + 4);
            for (var index = 0; index < name.length(); index++) {
                var character = name.charAt(index);
                if (Character.isUpperCase(character) && index > 0) {
                    builder.append('-');
                }
                builder.append(Character.toLowerCase(character));
            }
            return builder.toString();
        }

        /**
         * @param value a property value as the report renders it
         * @return its elements; empty for a value that is no list, so a rendering such as {@code Plugin collection} names
         *         no element
         */
        private static List<String> values(String value) {
            var text = value.trim();
            if (!text.startsWith(LIST_START) || !text.endsWith(LIST_END)) {
                return List.of();
            }
            var values = new ArrayList<String>();
            for (var element : text.substring(1, text.length() - 1).split(ELEMENT_SEPARATOR)) {
                var trimmed = element.trim();
                if (!trimmed.isEmpty()) {
                    values.add(trimmed);
                }
            }
            return values;
        }

        private void dependency(String project, String configuration, Branch branch) {
            var entry = factsOf(project);
            if (branch.kind() == Kind.UNREADABLE) {
                entry.unread("an unreadable dependency coordinate of %s: %s".formatted(configuration,
                        branch.coordinate()));
                return;
            }
            if (branch.depth() != DIRECT_DEPTH) {
                return;
            }
            switch (branch.kind()) {
                case PROJECT -> entry.moduleDependencies.add(branch.coordinate());
                case EXTERNAL -> entry.externalDependencies.add(new ExternalDependency(branch.coordinate(),
                        configuration));
                case CONSTRAINT -> {
                    // A constraint is no dependency: it states a version another dependency resolves to.
                }
                case FILES -> entry.diagnostics.add(
                        "a dependency of %s on files, which has no coordinate".formatted(configuration));
                case UNREADABLE -> throw new IllegalStateException("an unreadable branch is answered before");
            }
        }

        private void unreadable(String project, String diagnostic) {
            factsOf(project).unread(diagnostic);
        }

        private void dependencyReport(String project) {
            factsOf(project).dependencyReport = true;
        }

        private void truncated(State state) {
            if (!state.closed && !facts.isEmpty()) {
                var entry = factsOf(state.project);
                var reason = "the output of %s ends without the build's closing line".formatted(state.project);
                if (state.section == Section.DEPENDENCIES) {
                    entry.unread(reason);
                } else {
                    entry.diagnostics.add(reason);
                }
            }
            facts.forEach((project, entry) -> {
                if (!entry.dependencyReport) {
                    entry.unread("the output states no dependency report of %s".formatted(project));
                }
            });
        }

        private Map<String, DiscoveryJobOutput> outputs() {
            var outputs = new LinkedHashMap<String, DiscoveryJobOutput>();
            facts.forEach((project, entry) -> outputs.put(project, output(entry)));
            return outputs;
        }

        private static DiscoveryJobOutput output(Facts entry) {
            var output = DiscoveryJobOutput.builder().outcome(DiscoveryJobOutput.Outcome.RAN)
                    .reported(!entry.unread).diagnostics(entry.diagnostics);
            if (entry.unread) {
                return output.build();
            }
            return output.plugins(entry.plugins)
                    .sourceSets(List.copyOf(entry.sourceSets))
                    .moduleDependencies(List.copyOf(entry.moduleDependencies))
                    .externalDependencies(List.copyOf(entry.externalDependencies))
                    .build();
        }
    }

    private record Branch(int depth, String coordinate, Kind kind) {
    }

    /** The kind of a dependency line of the Gradle report. */
    private enum Kind {
        /** A dependency on another project of the build. */
        PROJECT,
        /** A dependency outside the build. */
        EXTERNAL,
        /** A dependency constraint, which the report states is no dependency. */
        CONSTRAINT,
        /** A dependency on files, which Gradle prints without a coordinate. */
        FILES,
        /** A line of the tree the parser cannot read as a coordinate. */
        UNREADABLE
    }
}
