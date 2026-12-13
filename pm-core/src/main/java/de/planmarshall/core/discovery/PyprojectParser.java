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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.discovery.TomlValue.TomlTable;

/**
 * Reads the declared facts of a Python {@code pyproject.toml} through {@link TomlSubsetReader} (Domain Extensions §
 * Server-Owned Module Discovery, Python row): the project metadata, the declared dependencies, whether the pytest, mypy
 * and ruff tables are configured, the declared test roots and the top-level package directories.
 * <p>
 * The Python import scan is deliberately not built: the specification states that Python imports are no edges and has
 * no import-scan text (Domain Extensions § What a File Declares, What the Build Tool Computes); adding one is a
 * specification change first.
 *
 * @since 0.1
 */
@UtilityClass
public final class PyprojectParser {

    private static final String PROJECT = "project";
    private static final String TOOL = "tool";
    private static final String PYTEST = "pytest";
    private static final String MYPY = "mypy";
    private static final String RUFF = "ruff";
    private static final String INIT = "__init__.py";

    /**
     * The facts a {@code pyproject.toml} declares literally.
     *
     * @param projectName        the {@code [project].name}, {@code null} where the file declares none
     * @param version            the {@code [project].version}, {@code null} where the file declares none
     * @param dependencies       the {@code [project.dependencies]} as declared
     * @param pytestConfigured   whether a {@code [tool.pytest]} table is configured
     * @param mypyConfigured     whether a {@code [tool.mypy]} table is configured
     * @param ruffConfigured     whether a {@code [tool.ruff]} table is configured
     * @param packageDirectories the top-level package directories
     * @param testRoots          the declared or conventional test roots
     * @param members            the workspace member globs from {@code [tool.uv.workspace].members}
     * @since 0.1
     */
    @Builder
    public record PyprojectDescriptor(@Nullable String projectName, @Nullable String version,
    List<String> dependencies, boolean pytestConfigured, boolean mypyConfigured, boolean ruffConfigured,
    List<String> packageDirectories, List<String> testRoots, List<String> members) {

        /**
         * @param projectName        the project name
         * @param version            the project version
         * @param dependencies       the declared dependencies
         * @param pytestConfigured   whether pytest is configured
         * @param mypyConfigured     whether mypy is configured
         * @param ruffConfigured     whether ruff is configured
         * @param packageDirectories the top-level package directories
         * @param testRoots          the test roots
         * @param members            the workspace member globs
         */
        public PyprojectDescriptor {
            dependencies = List.copyOf(dependencies);
            packageDirectories = List.copyOf(packageDirectories);
            testRoots = List.copyOf(testRoots);
            members = List.copyOf(members);
        }
    }

    /**
     * Parses one {@code pyproject.toml} and its module layout.
     *
     * @param content        the UTF-8 bytes of the file
     * @param moduleRoot     the directory that holds the file
     * @param descriptorPath the descriptor path, as a diagnostic names it
     * @return the declared facts
     * @throws DescriptorParseException if the document carries an unsupported TOML construct
     */
    public static PyprojectDescriptor parse(byte[] content, Path moduleRoot, String descriptorPath) {
        var root = TomlSubsetReader.parse(content, descriptorPath);
        var project = root.table(PROJECT).orElse(new TomlTable(Map.of()));
        var tool = root.table(TOOL).orElse(new TomlTable(Map.of()));
        var declaredTestRoots = testRoots(tool);
        return new PyprojectDescriptor(text(project, "name"), text(project, "version"),
                strings(project.member("dependencies").orElse(null)), tool.table(PYTEST).isPresent(),
                tool.table(MYPY).isPresent(), tool.table(RUFF).isPresent(), packageDirectories(moduleRoot),
                declaredTestRoots.isEmpty() ? conventionalTestRoots(moduleRoot) : declaredTestRoots,
                members(tool));
    }

    private static List<String> members(TomlTable tool) {
        return table(tool, "uv", "workspace").flatMap(settings -> settings.member("members"))
                .flatMap(TomlValue::asArray).map(PyprojectParser::strings).orElseGet(List::of);
    }

    private static List<String> testRoots(TomlTable tool) {
        return table(tool, PYTEST, "ini_options").flatMap(settings -> settings.member("testpaths"))
                .flatMap(TomlValue::asArray).map(PyprojectParser::strings).orElseGet(List::of);
    }

    private static List<String> strings(@Nullable TomlValue value) {
        return value == null ? List.of()
                : value.asArray().map(array -> array.elements().stream().flatMap(element -> element.asString().stream())
                .toList()).orElseGet(List::of);
    }

    private static @Nullable String text(TomlTable table, String name) {
        return table.member(name).flatMap(TomlValue::asString).orElse(null);
    }

    private static Optional<TomlTable> table(TomlTable root, String... path) {
        var current = Optional.of(root);
        for (var name : path) {
            current = current.flatMap(table -> table.table(name));
        }
        return current;
    }

    private static List<String> packageDirectories(Path moduleRoot) {
        var found = new ArrayList<String>();
        addPackageDirectories(moduleRoot, "", found);
        var source = moduleRoot.resolve("src");
        if (Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)) {
            addPackageDirectories(source, "src/", found);
        }
        return found;
    }

    private static void addPackageDirectories(Path parent, String prefix, List<String> found) {
        if (!Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (Stream<Path> children = Files.list(parent)) {
            children.filter(child -> Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS))
                    .filter(child -> Files.isRegularFile(child.resolve(INIT)))
                    .map(child -> prefix + child.getFileName())
                    .sorted()
                    .forEach(found::add);
        } catch (IOException | UncheckedIOException _) {
            // An unreadable layout contributes no package directory; the descriptor parse still stands.
        }
    }

    private static List<String> conventionalTestRoots(Path moduleRoot) {
        var roots = new ArrayList<String>();
        for (var name : List.of("tests", "test")) {
            if (Files.isDirectory(moduleRoot.resolve(name), LinkOption.NOFOLLOW_LINKS)) {
                roots.add(name);
            }
        }
        return roots;
    }
}
