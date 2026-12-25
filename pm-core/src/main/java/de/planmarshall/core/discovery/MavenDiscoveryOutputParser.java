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
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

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
 * <artifactId> ---} banner, the module's own coordinate and its tree. The parse is keyed by the module's
 * {@code groupId:artifactId} — the identity a reactor distinguishes even when two modules share an artifact id — and a
 * direct dependency whose {@code groupId:artifactId} is a reactor module's is a module dependency while every other one
 * is external with the scope Maven resolved it in.
 * <p>
 * Between a banner and its tree the build prints lines of its own, a download or a warning. The tree starts at the
 * coordinate of the banner's module, and every line before it is skipped.
 * <p>
 * A module whose dependencies were not read completely is not reported ({@link DiscoveryJobOutput#reported()}), and its
 * diagnostics say why: a tree that ends with the output is cut off, a tree whose module coordinate never arrived has no
 * readable root, a branch without a readable coordinate, at any depth, hides a dependency, and a module can be named
 * without any tree. A line inside a tree that is neither a branch nor a line the build prints itself (a warning, an error,
 * a download) can be a branch in other characters, as {@code -Dtokens=extended} and {@code -Dtokens=whitespace} print
 * them, so it leaves the module unread as well; a line of the build hides no dependency and is a diagnostic of a reported
 * module. The Maven template prints no list of the project's
 * build plugins, so {@link DiscoveryJobOutput#plugins()} stays empty here.
 *
 * @since 0.1
 */
@UtilityClass
public final class MavenDiscoveryOutputParser {

    private static final String INFO = "[INFO] ";
    private static final String EMPTY_INFO = "[INFO]";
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
    /** How the lines start that the build prints itself between the lines of a tree. */
    private static final List<String> BUILD_LINES =
            List.of("[WARNING]", "[ERROR]", "Downloading from ", "Downloaded from ");
    private static final String NO_DEPENDENCY = "No dependencies";
    private static final int DIRECT_DEPTH = 1;
    private static final int MINIMUM_ROOT_FIELDS = 4;
    private static final int MINIMUM_DEPENDENCY_FIELDS = 5;

    /**
     * @param output the job's text output, both goals' streams as one document
     * @return the parsed output per module id (the module's {@code groupId:artifactId}, or its artifact id where the
     *         output never names a group), in the order the output names the modules
     */
    public static Map<String, DiscoveryJobOutput> parse(String output) {
        Objects.requireNonNull(output, "output");
        var reading = new Reading();
        var pending = new ArrayList<String>();
        var state = new State();
        for (var raw : output.lines().toList()) {
            read(reading, state, pending, strip(raw));
        }
        reading.unfinished(state);
        return reading.outputs();
    }

    private static void read(Reading reading, State state, List<String> pending, String line) {
        if (isSectionEnd(line)) {
            reading.close(state, pending);
            state.treeKey = "";
            readHeading(reading, state, pending, line);
        } else if (state.inTree) {
            readTree(reading, state, pending, line);
        } else if (looksLikeBranch(line)) {
            reading.lostBranch(state.treeKey, line);
        } else {
            readHeading(reading, state, pending, line);
        }
    }

    private static void readTree(Reading reading, State state, List<String> pending, String line) {
        if (!state.expectRoot) {
            if (line.isEmpty()) {
                reading.close(state, pending);
            } else {
                reading.dependency(state.treeKey, line);
            }
        } else if (isRoot(line, state.treeModule)) {
            reading.root(state, line, pending);
        }
    }

    /** Reads a line outside a tree; the banner of a tree starts as the end of a section does. */
    private static void readHeading(Reading reading, State state, List<String> pending, String line) {
        if (line.startsWith(PROFILE_HEADING)) {
            reading.profileHeading(line.substring(PROFILE_HEADING.length()), pending);
        } else if (line.startsWith(PROFILE_ENTRY)) {
            reading.profile(line, pending);
        } else if (line.startsWith(TREE_BANNER) && line.contains(TREE_MARK) && line.endsWith(TREE_BANNER_END)) {
            state.treeModule = bannerModule(line);
            state.treeKey = "";
            state.inTree = true;
            state.expectRoot = true;
        }
    }

    /**
     * @param line   a line after a banner
     * @param module the artifact id the banner names, empty when it names none
     * @return whether the line is the root of the tree: a coordinate of the banner's module, or any coordinate where the
     *         banner names no module
     */
    private static boolean isRoot(String line, String module) {
        var fields = firstToken(line).split(":");
        return fields.length >= MINIMUM_ROOT_FIELDS && Arrays.stream(fields).noneMatch(String::isBlank)
                && (module.isEmpty() || module.equals(fields[1]));
    }

    private static String firstToken(String text) {
        var end = text.indexOf(' ');
        return end < 0 ? text : text.substring(0, end);
    }

    /** @return whether a line starts as a branch of a tree does, so that a dependency is lost when it is not read */
    private static boolean looksLikeBranch(String line) {
        var text = line.stripLeading();
        return text.startsWith("+") || text.startsWith("\\") || text.startsWith("|");
    }

    /** @return whether a line inside a tree is one the build prints itself, which hides no dependency */
    private static boolean isLineOfTheBuild(String line) {
        return BUILD_LINES.stream().anyMatch(line::startsWith);
    }

    private static String strip(String raw) {
        if (EMPTY_INFO.equals(raw)) {
            return "";
        }
        return raw.startsWith(INFO) ? raw.substring(INFO.length()) : raw;
    }

    private static boolean isSectionEnd(String line) {
        return line.startsWith("---") || line.startsWith("BUILD ") || line.startsWith("Total time:")
                || line.startsWith("Finished at:") || line.startsWith("Reactor Summary");
    }

    private static String bannerModule(String banner) {
        var at = banner.lastIndexOf(MODULE_SEPARATOR);
        if (at < 0) {
            return "";
        }
        var module = banner.substring(at + MODULE_SEPARATOR.length(), banner.length() - TREE_BANNER_END.length());
        return module.isBlank() || module.contains(" ") ? "" : module;
    }

    /** The state of one parse across the lines of the output. */
    private static final class State {

        private boolean inTree;
        private boolean expectRoot;
        private String treeModule = "";
        private String treeKey = "";
    }

    /** The accumulating facts of one module of the output. */
    private static final class Facts {

        private final List<String> activeProfiles = new ArrayList<>();
        private final List<String> optionalProfiles = new ArrayList<>();
        private final List<Dependency> direct = new ArrayList<>();
        private final List<String> diagnostics = new ArrayList<>();
        private boolean dependencyTree;
        private boolean unread;

        /** Records why the dependencies of the module are not known completely. */
        private void unread(String reason) {
            unread = true;
            diagnostics.add(reason);
        }
    }

    /** The facts of every module the output names, and the open profile heading. */
    private static final class Reading {

        private final Map<String, Facts> facts = new LinkedHashMap<>();
        private @Nullable String profileKey;

        private void profileHeading(String coordinate, List<String> pending) {
            profileKey = null;
            var module = groupAndArtifact(coordinate.trim());
            if (module.isEmpty()) {
                pending.add("a profile heading names no module: " + coordinate.trim());
                return;
            }
            heading(module, pending);
            profileKey = module;
        }

        private void heading(String module, List<String> pending) {
            var entry = facts.computeIfAbsent(module, _ -> new Facts());
            entry.diagnostics.addAll(pending);
            pending.clear();
        }

        private void profile(String line, List<String> pending) {
            if (profileKey == null) {
                pending.add("a profile entry names no project: " + line.trim());
                return;
            }
            var entry = facts.get(profileKey);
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

        /** Reads the module coordinate of an open tree and keys its dependencies by it. */
        private void root(State state, String line, List<String> pending) {
            state.expectRoot = false;
            var coordinate = groupAndArtifact(line);
            if (!facts.containsKey(coordinate)) {
                heading(coordinate, pending);
            }
            var entry = facts.get(coordinate);
            entry.dependencyTree = true;
            state.treeKey = coordinate;
            pending.clear();
        }

        private void close(State state, List<String> pending) {
            if (state.expectRoot) {
                missingCoordinate(state.treeModule, pending);
            }
            state.inTree = false;
            state.expectRoot = false;
        }

        private void missingCoordinate(String module, List<String> pending) {
            if (module.isEmpty()) {
                pending.add("a dependency tree names no module");
                return;
            }
            var entry = facts.computeIfAbsent(module, _ -> new Facts());
            entry.dependencyTree = true;
            entry.diagnostics.addAll(pending);
            pending.clear();
            entry.unread("the dependency tree of %s states no readable module coordinate".formatted(module));
        }

        private void dependency(String module, String line) {
            if (module.isEmpty()) {
                return;
            }
            var entry = facts.computeIfAbsent(module, _ -> new Facts());
            entry.dependencyTree = true;
            if (line.startsWith(NO_DEPENDENCY)) {
                return;
            }
            var branch = branch(line);
            if (branch.isEmpty()) {
                var reason = "an unreadable dependency line: " + line.trim();
                if (isLineOfTheBuild(line)) {
                    entry.diagnostics.add(reason);
                } else {
                    entry.unread(reason);
                }
                return;
            }
            var fields = branch.get().coordinate().split(":");
            if (fields.length < MINIMUM_DEPENDENCY_FIELDS) {
                entry.unread("an unreadable dependency coordinate: " + line.trim());
                return;
            }
            if (branch.get().depth() != DIRECT_DEPTH) {
                return;
            }
            var groupAndArtifact = fields[0] + ":" + fields[1];
            var coordinate = groupAndArtifact + ":" + fields[fields.length - 2];
            entry.direct.add(new Dependency(groupAndArtifact, coordinate, fields[fields.length - 1]));
        }

        /** A branch after the empty line that ended a tree: the tree went on, so its module is not read completely. */
        private void lostBranch(String module, String line) {
            var entry = facts.get(module);
            if (entry != null) {
                entry.unread("a dependency line after the end of the tree of %s: %s".formatted(module, line.trim()));
            }
        }

        /** Settles the sections the output left open and every module it named without a dependency tree. */
        private void unfinished(State state) {
            if (state.inTree && state.expectRoot) {
                missingCoordinate(state.treeModule, new ArrayList<>());
            } else if (state.inTree && !state.treeKey.isEmpty()) {
                var entry = facts.get(state.treeKey);
                if (entry != null) {
                    entry.unread(
                            "the dependency tree of %s is truncated by the end of the output".formatted(state.treeKey));
                }
            }
            facts.forEach((module, entry) -> {
                if (!entry.dependencyTree) {
                    entry.unread("the output states no dependency tree of %s".formatted(module));
                }
            });
        }

        private Map<String, DiscoveryJobOutput> outputs() {
            var outputs = new LinkedHashMap<String, DiscoveryJobOutput>();
            facts.forEach((module, entry) -> outputs.put(module, output(entry)));
            return outputs;
        }

        private DiscoveryJobOutput output(Facts entry) {
            if (entry.unread) {
                return DiscoveryJobOutput.builder().outcome(DiscoveryJobOutput.Outcome.RAN).reported(false)
                        .diagnostics(entry.diagnostics).build();
            }
            var moduleDependencies = new LinkedHashSet<String>();
            var external = new LinkedHashSet<ExternalDependency>();
            for (var dependency : entry.direct) {
                if (facts.containsKey(dependency.module())) {
                    moduleDependencies.add(dependency.module());
                } else {
                    external.add(new ExternalDependency(dependency.coordinate(), dependency.scope()));
                }
            }
            return DiscoveryJobOutput.builder()
                    .outcome(DiscoveryJobOutput.Outcome.RAN)
                    .reported(true)
                    .activeProfiles(entry.activeProfiles)
                    .optionalProfiles(entry.optionalProfiles)
                    .moduleDependencies(List.copyOf(moduleDependencies))
                    .externalDependencies(List.copyOf(external))
                    .diagnostics(entry.diagnostics)
                    .build();
        }

        private static String groupAndArtifact(String coordinate) {
            var fields = coordinate.split(":");
            return fields.length < 2 ? "" : fields[0] + ":" + fields[1];
        }

        /** @return the branch of a Maven tree line: its depth and the coordinate token, or empty for no tree line */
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
            return Optional.of(new Branch(depth + 1, firstToken(value)));
        }
    }

    private record Profile(String name, boolean active) {
    }

    private record Dependency(String module, String coordinate, String scope) {
    }

    private record Branch(int depth, String coordinate) {
    }
}
