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
import lombok.experimental.UtilityClass;

import de.planmarshall.core.domain.DiscoveryJobOutput;
import de.planmarshall.core.domain.DiscoveryJobOutput.ExternalDependency;

/**
 * The parse of the Maven discovery job's text output into one {@link DiscoveryJobOutput} per reactor module (Domain
 * Extensions § Server-Owned Module Discovery).
 * <p>
 * The job runs {@code help:all-profiles dependency:tree -DoutputType=text}. The profiles arrive as one
 * {@code Listing Profiles for Project: <groupId>:<artifactId>:<type>:<version>} heading followed by its
 * {@code Profile Id: <id> (Active: true|false, Source: <source>)} entries, every reactor project beneath the first
 * module's execution. The dependencies arrive per module as a {@code --- dependency:<version>:tree (default-cli) @
 * <artifactId> ---} banner, the module's own coordinate and its tree. The parse is keyed by the artifact id the output
 * names: a direct dependency whose {@code groupId:artifactId} is a reactor module's is a module dependency, every other
 * one an external dependency with the scope Maven resolved it in.
 * <p>
 * A section the parser cannot read is a diagnostic of its module and never an empty dependency list posing as a
 * parsed one; an output that ends inside a dependency tree is truncated and yields that diagnostic as well. The Maven
 * template prints no list of the project's build plugins, so {@link DiscoveryJobOutput#plugins()} stays empty here.
 *
 * @since 0.1
 */
@UtilityClass
public final class MavenDiscoveryOutputParser {

    private static final String INFO = "[INFO] ";
    private static final String PROFILE_HEADING = "Listing Profiles for Project: ";
    private static final String PROFILE_ENTRY = "  Profile Id: ";
    private static final String TREE_BANNER = "--- ";
    private static final String TREE_BANNER_END = " ---";
    private static final String TREE_MARK = ":tree ";
    private static final String MODULE_SEPARATOR = " @ ";
    private static final String PLUS_BRANCH = "+- ";
    private static final String LAST_BRANCH = "\\- ";
    private static final String PIPE_INDENT = "|  ";
    private static final String SPACE_INDENT = "   ";
    private static final String ACTIVE = "Active: ";
    private static final String SOURCE = ", Source: ";
    private static final String NO_DEPENDENCY = "No dependencies";
    private static final int DIRECT_DEPTH = 1;
    private static final int MINIMUM_ROOT_FIELDS = 4;
    private static final int MINIMUM_DEPENDENCY_FIELDS = 5;

    /**
     * @param output the job's text output, both goals' streams as one document
     * @return the parsed output per module id (the Maven artifact id), in the order the output names the modules
     */
    public static Map<String, DiscoveryJobOutput> parse(String output) {
        Objects.requireNonNull(output, "output");
        var reading = new Reading();
        var pending = new ArrayList<String>();
        var state = new State();
        for (var raw : output.lines().toList()) {
            read(reading, state, pending, strip(raw));
        }
        reading.truncated(state);
        return reading.outputs();
    }

    private static void read(Reading reading, State state, List<String> pending, String line) {
        if (state.inTree) {
            if (line.isEmpty() || isSectionEnd(line)) {
                state.inTree = false;
                if (!isSectionEnd(line)) {
                    return;
                }
            } else if (state.expectRoot) {
                reading.root(state.treeModule, line, pending);
                state.expectRoot = false;
                return;
            } else {
                reading.dependency(state.treeModule, line);
                return;
            }
        }
        if (line.startsWith(PROFILE_HEADING)) {
            reading.profileHeading(artifactId(line.substring(PROFILE_HEADING.length())), pending);
        } else if (line.startsWith(PROFILE_ENTRY)) {
            reading.profile(line, pending);
        } else if (line.startsWith(TREE_BANNER) && line.contains(TREE_MARK) && line.endsWith(TREE_BANNER_END)) {
            var module = bannerModule(line);
            reading.heading(module, pending);
            state.treeModule = module;
            state.inTree = true;
            state.expectRoot = true;
        }
    }

    private static String strip(String raw) {
        return raw.startsWith(INFO) ? raw.substring(INFO.length()) : raw;
    }

    private static boolean isSectionEnd(String line) {
        return line.startsWith("---") || line.startsWith("BUILD ") || line.startsWith("Total time:")
                || line.startsWith("Finished at:") || line.startsWith("Reactor Summary");
    }

    private static String artifactId(String coordinate) {
        var fields = coordinate.trim().split(":");
        return fields.length >= 2 ? fields[1].trim() : "";
    }

    private static String bannerModule(String banner) {
        var at = banner.lastIndexOf(MODULE_SEPARATOR);
        if (at < 0) {
            return "";
        }
        var module = banner.substring(at + MODULE_SEPARATOR.length(), banner.length() - TREE_BANNER_END.length());
        return module.isBlank() || module.contains(" ") ? "" : module;
    }

    private static String groupAndArtifact(String coordinate) {
        var fields = coordinate.split(":");
        return fields.length < 2 ? "" : fields[0] + ":" + fields[1];
    }

    /** @return the branch of a Maven tree line: its depth and its coordinates, or empty for no dependency line */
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
        var end = value.indexOf(' ');
        var coordinate = end < 0 ? value : value.substring(0, end);
        var fields = coordinate.split(":");
        if (fields.length < MINIMUM_DEPENDENCY_FIELDS) {
            return Optional.of(new Branch(depth + 1, "", "", ""));
        }
        var version = fields[fields.length - 2];
        return Optional.of(new Branch(depth + 1, groupAndArtifact(coordinate), coordinate(coordinate, version),
                fields[fields.length - 1]));
    }

    private static String coordinate(String coordinate, String version) {
        var fields = coordinate.split(":");
        return fields[0] + ":" + fields[1] + ":" + version;
    }

    /** The state of one parse across the lines of the output. */
    private static final class State {

        private boolean inTree;
        private boolean expectRoot;
        private String treeModule = "";
    }

    /** The accumulating facts of one module of the output. */
    private static final class Facts {

        private final List<String> activeProfiles = new ArrayList<>();
        private final List<String> optionalProfiles = new ArrayList<>();
        private final List<Dependency> direct = new ArrayList<>();
        private final List<String> diagnostics = new ArrayList<>();
        private String coordinate = "";
    }

    /** The facts of every module the output names, and the open profile heading. */
    private static final class Reading {

        private final Map<String, Facts> facts = new LinkedHashMap<>();
        private final Set<String> modules = new LinkedHashSet<>();
        private String profileModule;

        private void heading(String module, List<String> pending) {
            if (module.isEmpty()) {
                pending.add("a section of the output names no module");
                return;
            }
            var entry = facts.computeIfAbsent(module, key -> new Facts());
            entry.diagnostics.addAll(pending);
            pending.clear();
        }

        private void profileHeading(String module, List<String> pending) {
            heading(module, pending);
            if (!module.isEmpty()) {
                profileModule = module;
            }
        }

        private void profile(String line, List<String> pending) {
            if (profileModule == null) {
                pending.add("a profile entry names no project: " + line.trim());
                return;
            }
            var entry = facts.get(profileModule);
            var parsed = profileEntry(line);
            if (parsed.isEmpty()) {
                entry.diagnostics.add("an unreadable profile entry: " + line.trim());
                return;
            }
            if (parsed.get().active()) {
                entry.activeProfiles.add(parsed.get().name());
            } else {
                entry.optionalProfiles.add(parsed.get().name());
            }
        }

        private static Optional<Profile> profileEntry(String line) {
            var rest = line.substring(PROFILE_ENTRY.length());
            var active = rest.indexOf(ACTIVE);
            var source = rest.indexOf(SOURCE);
            if (active < 0 || source < active || !rest.endsWith(")")) {
                return Optional.empty();
            }
            var id = rest.substring(0, rest.indexOf(' '));
            var flag = rest.substring(active + ACTIVE.length(), source);
            return id.isEmpty() ? Optional.empty() : Optional.of(new Profile(id, "true".equals(flag)));
        }

        private void root(String module, String line, List<String> pending) {
            if (module.isEmpty()) {
                pending.add("a dependency tree names no module: " + line.trim());
                return;
            }
            var fields = line.split(":");
            if (fields.length < MINIMUM_ROOT_FIELDS) {
                facts.get(module).diagnostics.add(
                        "the dependency tree of %s states no readable module coordinate: %s".formatted(module, line));
                return;
            }
            var coordinate = groupAndArtifact(line);
            facts.get(module).coordinate = coordinate;
            modules.add(coordinate);
        }

        private void dependency(String module, String line) {
            if (module.isEmpty()) {
                return;
            }
            var entry = facts.get(module);
            if (line.startsWith(NO_DEPENDENCY)) {
                return;
            }
            var branch = branch(line);
            if (branch.isEmpty()) {
                entry.diagnostics.add("an unreadable dependency line: " + line.trim());
                return;
            }
            if (branch.get().depth() != DIRECT_DEPTH) {
                return;
            }
            if (branch.get().module().isEmpty()) {
                entry.diagnostics.add("an unreadable dependency coordinate: " + line.trim());
                return;
            }
            entry.direct.add(new Dependency(branch.get().module(), branch.get().coordinate(), branch.get().scope()));
        }

        private void truncated(State state) {
            if (!state.inTree || state.treeModule.isEmpty()) {
                return;
            }
            var entry = facts.get(state.treeModule);
            if (entry == null) {
                return;
            }
            if (entry.coordinate.isEmpty()) {
                entry.diagnostics.add(
                        "the dependency tree of %s states no readable module coordinate".formatted(state.treeModule));
            } else {
                entry.diagnostics.add(
                        "the dependency tree of %s is truncated by the end of the output".formatted(state.treeModule));
            }
        }

        private Map<String, DiscoveryJobOutput> outputs() {
            var outputs = new LinkedHashMap<String, DiscoveryJobOutput>();
            facts.forEach((module, entry) -> outputs.put(module, output(entry)));
            return outputs;
        }

        private DiscoveryJobOutput output(Facts entry) {
            var moduleDependencies = new LinkedHashSet<String>();
            var external = new LinkedHashSet<ExternalDependency>();
            for (var dependency : entry.direct) {
                if (modules.contains(dependency.module())) {
                    moduleDependencies.add(dependency.module());
                } else {
                    external.add(new ExternalDependency(dependency.coordinate(), dependency.scope()));
                }
            }
            return DiscoveryJobOutput.builder()
                    .outcome(DiscoveryJobOutput.Outcome.RAN)
                    .activeProfiles(entry.activeProfiles)
                    .optionalProfiles(entry.optionalProfiles)
                    .moduleDependencies(List.copyOf(moduleDependencies))
                    .externalDependencies(List.copyOf(external))
                    .diagnostics(entry.diagnostics)
                    .build();
        }
    }

    private record Profile(String name, boolean active) {
    }

    private record Dependency(String module, String coordinate, String scope) {
    }

    private record Branch(int depth, String module, String coordinate, String scope) {
    }
}
