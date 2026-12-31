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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Reads the declared fields of an npm {@code package.json} with Jackson's streaming API (Domain Extensions §
 * Server-Owned Module Discovery, npm row): the name, the version, the {@code workspaces} globs, the declared dependency
 * coordinates and the script names.
 * <p>
 * The document is untrusted content, so it is bounded before any value of it is used ({@link JsonTreeReader}). What a
 * build tool computes from the file — resolved dependency trees, lifecycle behaviour — is never parsed here.
 *
 * @since 0.1
 */
@UtilityClass
public final class PackageJsonParser {

    /**
     * The facts a {@code package.json} declares literally.
     *
     * @param name            the package name, {@code null} where the file declares none
     * @param version         the package version, {@code null} where the file declares none
     * @param packageManager  the declared {@code packageManager} field, {@code null} where the file declares none
     * @param workspaces      the declared {@code workspaces} globs, in document order
     * @param scripts         the declared script names
     * @param dependencies    the {@code dependencies} coordinates as {@code name@range}
     * @param devDependencies the {@code devDependencies} coordinates as {@code name@range}
     * @since 0.1
     */
    @Builder
    public record PackageJsonDescriptor(@Nullable String name, @Nullable String version,
    @Nullable String packageManager, List<String> workspaces, Set<String> scripts, List<String> dependencies,
    List<String> devDependencies) {

        /**
         * @param name            the package name
         * @param version         the package version
         * @param packageManager  the declared package manager field
         * @param workspaces      the declared workspace globs
         * @param scripts         the declared script names
         * @param dependencies    the declared dependencies
         * @param devDependencies the declared development dependencies
         */
        public PackageJsonDescriptor {
            workspaces = List.copyOf(workspaces);
            scripts = Set.copyOf(scripts);
            dependencies = List.copyOf(dependencies);
            devDependencies = List.copyOf(devDependencies);
        }

        /**
         * @return the declared dependency coordinates, runtime and development together
         */
        public List<String> declaredDependencies() {
            var combined = new ArrayList<String>(dependencies);
            combined.addAll(devDependencies);
            return List.copyOf(combined);
        }
    }

    /**
     * Parses one {@code package.json}.
     *
     * @param content        the UTF-8 bytes of the file
     * @param descriptorPath the descriptor path, as a diagnostic names it
     * @return the declared facts
     * @throws DescriptorParseException if the document is too large, is not JSON, or breaks a bound of the reader
     */
    public static PackageJsonDescriptor parse(byte[] content, String descriptorPath) {
        var root = JsonTreeReader.read(content, descriptorPath);
        if (!(root instanceof Map<?, ?> members)) {
            throw new DescriptorParseException("%s: the document is not a JSON object".formatted(descriptorPath));
        }
        return descriptor(members);
    }

    private static PackageJsonDescriptor descriptor(Map<?, ?> members) {
        return new PackageJsonDescriptor(text(members.get("name")), text(members.get("version")),
                text(members.get("packageManager")), workspaces(members.get("workspaces")),
                keys(members.get("scripts")), coordinates(members.get("dependencies")),
                coordinates(members.get("devDependencies")));
    }

    private static List<String> workspaces(Object value) {
        Object declared = value;
        if (value instanceof Map<?, ?> object) {
            declared = object.get("packages");
        }
        return stringList(declared);
    }

    private static List<String> coordinates(Object value) {
        if (!(value instanceof Map<?, ?> object)) {
            return List.of();
        }
        return object.entrySet().stream().map(entry -> {
            var name = String.valueOf(entry.getKey());
            return entry.getValue() instanceof String range ? name + "@" + range : name;
        }).toList();
    }

    private static Set<String> keys(Object value) {
        return value instanceof Map<?, ?> object
                ? object.keySet().stream().map(String::valueOf).collect(Collectors.toUnmodifiableSet())
                : Set.of();
    }

    private static @Nullable String text(Object value) {
        return value instanceof String text ? text : null;
    }

    private static List<String> stringList(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        var result = new ArrayList<String>();
        for (var element : list) {
            if (element instanceof String text) {
                result.add(text);
            }
        }
        return result;
    }
}
