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
 * The parse of the Gradle discovery job's text output into one {@link DiscoveryJobOutput} per project (Domain
 * Extensions § Server-Owned Module Discovery).
 * <p>
 * The job runs {@code properties}, {@code dependencies} and {@code tasks} with {@code --console=plain}. Its output
 * separates the projects with a line of dashes around {@code Root project '<name>'} or {@code Project ':<path>'}, and
 * names the running task with {@code > Task :<path>:<task>}. The {@code properties} report states the project's
 * {@code plugins} and {@code sourceSets} properties, the {@code dependencies} report its configurations with their
 * {@code +--- } / {@code \--- } trees, and the {@code tasks} report the runnable tasks of a project.
 * <p>
 * The parse is keyed by the Gradle project path the output names ({@code :} for the root project, {@code :app} for a
 * subproject). A direct dependency stated as {@code project :lib} is a module dependency, every other one is external
 * with the configuration it is resolved in. A dependency body the parser cannot read is a diagnostic of the project
 * and never an empty dependency list posing as a parsed one; an output that ends without the build's closing line is
 * truncated and yields that diagnostic too.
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
    private static final String CONFIGURATION_SEPARATOR = " - ";
    private static final String PROJECT_DEPENDENCY = "project ";
    private static final String NO_DEPENDENCY = "No dependencies";
    private static final String PLUS_BRANCH = "+--- ";
    private static final String LAST_BRANCH = "\\--- ";
    private static final String PIPE_INDENT = "|    ";
    private static final String SPACE_INDENT = "     ";
    private static final String PROPERTY_SEPARATOR = ": ";
    private static final String SOURCE_SET_PREFIX = "source set ";
    private static final String PLUGIN_SUFFIX = "Plugin";
    private static final String GENERATED = "@";
    private static final String COMPILE_TASK = "compile";
    private static final String JAVA_TASK = "Java";
    private static final String MAIN_SOURCE_SET = "main";
    private static final String ROOT_PATH = ":";
    private static final int DIRECT_DEPTH = 1;
    private static final int MINIMUM_DASHES = 40;
    private static final Pattern TASK_LINE = Pattern.compile("^compile([A-Z][A-Za-z0-9]*)Java - .*$");
    private static final Pattern PROPERTY_LINE = Pattern.compile("^[A-Za-z][A-Za-z0-9_.]*: .*$");
    private static final Pattern CONFIGURATION_LINE = Pattern.compile("^[A-Za-z][A-Za-z0-9_.]*( \\([a-z]\\))?$");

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
            return;
        }
        if (isSeparator(line)) {
            state.heading = true;
            return;
        }
        if (state.heading) {
            state.heading = false;
            var project = projectPath(line);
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
            case TASKS -> reading.task(state.project, line);
            case NONE -> {
                // A line before the first reporting task belongs to the build's own log.
            }
        }
    }

    private static void readDependency(Reading reading, State state, String line) {
        if (line.startsWith(NO_DEPENDENCY)) {
            return;
        }
        var branch = branch(line);
        if (branch.isPresent()) {
            if (state.configuration == null) {
                reading.unreadable(state.project, "a dependency line names no configuration: " + line.trim());
                return;
            }
            reading.dependency(state.project, state.configuration, branch.get());
            return;
        }
        if (isConfiguration(line)) {
            state.configuration = configurationName(line);
            return;
        }
        if (looksLikeTree(line)) {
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

    private static Optional<String> projectPath(String line) {
        if (line.startsWith(ROOT_PROJECT) && line.endsWith("'")) {
            return Optional.of(ROOT_PATH);
        }
        if (line.startsWith(PROJECT) && line.endsWith("'")) {
            return Optional.of(line.substring(PROJECT.length(), line.length() - 1));
        }
        return Optional.empty();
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
        var name = configurationName(line);
        return CONFIGURATION_LINE.matcher(name).matches();
    }

    private static String configurationName(String line) {
        var end = line.indexOf(CONFIGURATION_SEPARATOR);
        return end < 0 ? line.trim() : line.substring(0, end).trim();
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
        if (value.startsWith(PROJECT_DEPENDENCY)) {
            var path = value.substring(PROJECT_DEPENDENCY.length()).trim();
            var end = path.indexOf(' ');
            return Optional.of(new Branch(depth + 1, end < 0 ? path : path.substring(0, end), Kind.PROJECT));
        }
        var end = value.indexOf(' ');
        var coordinate = end < 0 ? value : value.substring(0, end);
        return Optional.of(new Branch(depth + 1, coordinate,
                coordinate.split(":").length >= 2 ? Kind.EXTERNAL : Kind.UNREADABLE));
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
        private final List<String> sourceSets = new ArrayList<>();
        private final Set<String> moduleDependencies = new LinkedHashSet<>();
        private final Set<ExternalDependency> externalDependencies = new LinkedHashSet<>();
        private final List<String> diagnostics = new ArrayList<>();
    }

    /** The facts of every project the output names. */
    private static final class Reading {

        private final Map<String, Facts> facts = new LinkedHashMap<>();

        private Facts factsOf(String project) {
            return facts.computeIfAbsent(project, key -> new Facts());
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
            if ("sourceSets".equals(name)) {
                entry.sourceSets.addAll(sourceSets(value));
            } else if ("plugins".equals(name)) {
                entry.plugins.addAll(plugins(value));
            }
        }

        private static List<String> sourceSets(String value) {
            return values(value).stream()
                    .filter(sourceSet -> sourceSet.startsWith(SOURCE_SET_PREFIX))
                    .map(sourceSet -> sourceSet.substring(SOURCE_SET_PREFIX.length()).trim())
                    .filter(sourceSet -> !sourceSet.isEmpty())
                    .toList();
        }

        private static List<String> plugins(String value) {
            return values(value).stream()
                    .map(plugin -> pluginType(plugin))
                    .filter(plugin -> !plugin.isEmpty())
                    .toList();
        }

        private static String pluginType(String plugin) {
            var name = plugin;
            var generated = name.indexOf(GENERATED);
            if (generated >= 0) {
                name = name.substring(0, generated);
            }
            var dot = name.lastIndexOf('.');
            if (dot >= 0) {
                name = name.substring(dot + 1);
            }
            if (name.endsWith(PLUGIN_SUFFIX)) {
                name = name.substring(0, name.length() - PLUGIN_SUFFIX.length());
            }
            return kebabCase(name);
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

        private static List<String> values(String value) {
            var text = value.trim();
            if (text.startsWith("[") && text.endsWith("]")) {
                text = text.substring(1, text.length() - 1);
            }
            var values = new ArrayList<String>();
            for (var element : text.split(",")) {
                var trimmed = element.trim();
                if (!trimmed.isEmpty()) {
                    values.add(trimmed);
                }
            }
            return values;
        }

        private void task(String project, String line) {
            var matcher = TASK_LINE.matcher(line);
            if (!matcher.matches()) {
                return;
            }
            var name = matcher.group(1);
            var entry = factsOf(project);
            if (entry.sourceSets.isEmpty()) {
                entry.sourceSets.add(MAIN_SOURCE_SET);
            }
            var sourceSet = Character.toLowerCase(name.charAt(0)) + name.substring(1);
            if (!entry.sourceSets.contains(sourceSet)) {
                entry.sourceSets.add(sourceSet);
            }
        }

        private void dependency(String project, String configuration, Branch branch) {
            if (branch.depth() != DIRECT_DEPTH) {
                return;
            }
            var entry = factsOf(project);
            switch (branch.kind()) {
                case PROJECT -> entry.moduleDependencies.add(branch.coordinate());
                case EXTERNAL -> entry.externalDependencies.add(new ExternalDependency(branch.coordinate(),
                        configuration));
                case UNREADABLE -> entry.diagnostics.add(
                        "an unreadable dependency coordinate of %s: %s".formatted(configuration,
                                branch.coordinate()));
            }
        }

        private void unreadable(String project, String diagnostic) {
            factsOf(project).diagnostics.add(diagnostic);
        }

        private void truncated(State state) {
            if (state.closed || facts.isEmpty()) {
                return;
            }
            factsOf(state.project).diagnostics.add(
                    "the output of %s ends without the build's closing line".formatted(state.project));
        }

        private Map<String, DiscoveryJobOutput> outputs() {
            var outputs = new LinkedHashMap<String, DiscoveryJobOutput>();
            facts.forEach((project, entry) -> outputs.put(project, DiscoveryJobOutput.builder()
                    .outcome(DiscoveryJobOutput.Outcome.RAN)
                    .plugins(entry.plugins)
                    .sourceSets(entry.sourceSets)
                    .moduleDependencies(List.copyOf(entry.moduleDependencies))
                    .externalDependencies(List.copyOf(entry.externalDependencies))
                    .diagnostics(entry.diagnostics)
                    .build()));
            return outputs;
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
        /** A line of the tree the parser cannot read as a coordinate. */
        UNREADABLE
    }
}
