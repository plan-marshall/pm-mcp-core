/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import de.cuioss.tools.logging.CuiLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Compares what npm installed in a tree with the lockfile of the tree (PM-EXEC-4). {@code npm ci} deletes
 * {@code node_modules} before it installs, and with it a package the operator linked there by hand, so it runs in the
 * operator's checkout only where the two differ.
 * <p>
 * The lockfile names each package by its place ({@code node_modules/a/node_modules/b}). The folders themselves are read,
 * not {@code node_modules/.package-lock.json}: npm writes that file, and somebody who changes a folder does not.
 * <ul>
 *   <li>A package at a place has the name and the version the lockfile names there.</li>
 *   <li>A symbolic link is a package somebody linked, or one of the workspace. It fits as long as it leads
 *       somewhere. Where the lockfile names a link, a copy with the name and the version of its target fits too: some
 *       versions of npm copy such a package.</li>
 *   <li>An optional package that is not there is one npm left out on this machine: the lockfile names the packages of
 *       every platform, and those whose installation may fail.</li>
 *   <li>A package the lockfile does not name is a difference, because it can hide the one it names further up.</li>
 *   <li>What cannot be read, and a lockfile that names no places (written by npm before version 7), is a difference.</li>
 * </ul>
 * It opens files of the tree and is therefore asked outside every lock.
 *
 * @since 0.1
 */
@UtilityClass
final class InstalledPackages {

    private static final CuiLogger LOGGER = new CuiLogger(InstalledPackages.class);

    private static final JsonFactory JSON = new JsonFactory();

    private static final String MODULES = "node_modules";
    private static final String NAME = "name";
    private static final String VERSION = "version";

    /** The lockfiles of npm in the order it reads them. */
    static final List<String> LOCKFILES = List.of("npm-shrinkwrap.json", "package-lock.json");

    private static final String MISSING = "%s is missing";
    private static final String UNCOMPARED = "%s cannot be compared: %s";

    private static final long MAX_LOCKFILE_BYTES = 64L * 1024 * 1024;
    private static final long MAX_DESCRIPTOR_BYTES = 4L * 1024 * 1024;

    /**
     * A package by its name and version.
     *
     * @param name     its name; {@code null} where the file states none
     * @param version  its version; {@code null} where the file states none
     * @param target   the place a link of the lockfile leads to; {@code null} where it names none
     * @param optional whether nothing but an optional dependency needs it
     */
    @Builder
    private record Named(@Nullable String name, @Nullable String version, @Nullable String target, boolean optional) {
    }

    /**
     * @param tree the root of a working tree with a package of npm
     * @return everything by which the installation does not fit the lockfile; empty when it fits, and for a package
     *         without a lockfile as soon as there is an installation
     */
    static Set<String> differences(Path tree) {
        if (!Files.isDirectory(tree.resolve(MODULES))) {
            return Set.of(MISSING.formatted(MODULES));
        }
        var lockfile = LOCKFILES.stream().map(tree::resolve)
                .filter(file -> Files.exists(file, LinkOption.NOFOLLOW_LINKS)).findFirst();
        if (lockfile.isEmpty()) {
            return Set.of();
        }
        try {
            return new Comparison(tree, packagesOf(lockfile.get())).run();
        } catch (IOException | UncheckedIOException | InvalidPathException e) {
            LOGGER.debug(e, "What is installed in %s cannot be compared with its lockfile", tree);
            return Set.of(UNCOMPARED.formatted("it", e.getMessage()));
        }
    }

    /** One look at the folders of a tree. */
    private static final class Comparison {

        private final Path tree;
        private final SortedMap<String, Named> named;
        private final Set<String> found = new HashSet<>();
        private final Set<String> linked = new HashSet<>();
        private final Set<String> differences = new HashSet<>();

        private Comparison(Path tree, SortedMap<String, Named> named) {
            this.tree = tree;
            this.named = named;
        }

        private Set<String> run() throws IOException {
            // the root, and the packages of a workspace, which have their own node_modules
            for (var place : named.keySet()) {
                if (!isInstalled(place) && isInTree(place)) {
                    compareFolders(place);
                }
            }
            named.entrySet().stream()
                    .filter(entry -> isInstalled(entry.getKey()) && isInTree(entry.getKey()))
                    .filter(entry -> !entry.getValue().optional() && !found.contains(entry.getKey()))
                    .map(Map.Entry::getKey).filter(place -> linked.stream().noneMatch(link -> place.startsWith(link + "/")))
                    .map(MISSING::formatted).forEach(differences::add);
            return Set.copyOf(differences);
        }

        private void compareFolders(String owner) throws IOException {
            var prefix = owner.isEmpty() ? MODULES : owner + "/" + MODULES;
            var folder = tree.resolve(prefix);
            if (Files.isDirectory(folder)) {
                for (var name : packagesIn(folder)) {
                    compare(prefix + "/" + name, folder.resolve(name));
                }
            }
        }

        private void compare(String place, Path folder) throws IOException {
            if (Files.isSymbolicLink(folder)) {
                found.add(place);
                linked.add(place);
                if (!Files.exists(folder)) {
                    differences.add("%s leads nowhere".formatted(place));
                }
                return;
            }
            var descriptor = folder.resolve("package.json");
            var expected = expectedAt(place);
            if (!Files.isDirectory(folder) || expected.isEmpty() && !Files.exists(descriptor, LinkOption.NOFOLLOW_LINKS)) {
                // what a tool keeps there is no package
                return;
            }
            if (expected.isEmpty()) {
                differences.add("%s is not in the lockfile".formatted(place));
                return;
            }
            found.add(place);
            compareDescriptor(place, descriptor, expected.get());
            compareFolders(place);
        }

        private void compareDescriptor(String place, Path descriptor, Named expected) {
            try {
                var installed = packageOf(descriptor);
                var name = Objects.requireNonNullElseGet(expected.name(), () -> nameOf(place));
                if (!name.equals(installed.name()) || !Objects.equals(expected.version(), installed.version())) {
                    differences.add("%s is %s %s".formatted(place, installed.name(), installed.version()));
                }
            } catch (IOException e) {
                differences.add(UNCOMPARED.formatted(place, e.getMessage()));
            }
        }

        /** @return the package of the lockfile at the place, for a link the one it leads to; empty when it names none */
        private Optional<Named> expectedAt(String place) {
            var entry = named.get(place);
            if (entry == null) {
                return Optional.empty();
            }
            var target = entry.target();
            return Optional.of(target == null ? entry : named.getOrDefault(target, entry));
        }

        /** @return whether the place is below a {@code node_modules}; the others are the root and the workspace */
        private static boolean isInstalled(String place) {
            return List.of(place.split("/")).contains(MODULES);
        }

        /** What a linked folder outside the tree needs is installed there, and is not the tree's. */
        private boolean isInTree(String place) {
            return tree.resolve(place).normalize().startsWith(tree) && !place.startsWith("../");
        }

        private static String nameOf(String place) {
            return place.substring(place.lastIndexOf(MODULES + "/") + MODULES.length() + 1);
        }

        /** @return the packages directly in a {@code node_modules}, those of a scope as {@code @scope/name}, sorted */
        private static List<String> packagesIn(Path folder) throws IOException {
            var packages = new TreeMap<String, Path>();
            for (var entry : entriesOf(folder)) {
                var name = entry.getFileName().toString();
                // a scope that is a link is one the operator linked as a whole
                if (name.startsWith("@") && Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS)) {
                    entriesOf(entry).forEach(scoped -> packages.put(name + "/" + scoped.getFileName(), scoped));
                } else {
                    packages.put(name, entry);
                }
            }
            return List.copyOf(packages.keySet());
        }

        /** A name with a dot in front is no package: {@code .bin}, {@code .package-lock.json}, the caches of the tools. */
        private static List<Path> entriesOf(Path folder) throws IOException {
            try (var entries = Files.list(folder)) {
                return entries.filter(entry -> !entry.getFileName().toString().startsWith(".")).toList();
            }
        }

        private static Named packageOf(Path descriptor) throws IOException {
            try (var parser = JSON.createParser(read(descriptor, MAX_DESCRIPTOR_BYTES))) {
                requireObject(parser.nextToken(), descriptor);
                var found = named(parser);
                requireEnd(parser, descriptor);
                return found;
            }
        }
    }

    private static SortedMap<String, Named> packagesOf(Path lockfile) throws IOException {
        try (var parser = JSON.createParser(read(lockfile, MAX_LOCKFILE_BYTES))) {
            requireObject(parser.nextToken(), lockfile);
            var places = Optional.<SortedMap<String, Named>>empty();
            // read to its end: a file that is cut off somewhere is not what npm writes
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var isPackages = "packages".equals(parser.currentName());
                var value = parser.nextToken();
                if (isPackages) {
                    requireObject(value, lockfile);
                    places = Optional.of(places(parser, lockfile));
                } else {
                    parser.skipChildren();
                }
            }
            requireEnd(parser, lockfile);
            return places.orElseThrow(
                    () -> new IOException("%s names no places".formatted(lockfile.getFileName())));
        }
    }

    private static SortedMap<String, Named> places(JsonParser parser, Path lockfile) throws IOException {
        var places = new TreeMap<String, Named>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var place = parser.currentName();
            requireObject(parser.nextToken(), lockfile);
            places.put(place, named(parser));
        }
        places.computeIfAbsent("", _ -> Named.builder().build());
        return places;
    }

    /** Reads the members of an object that tell a package. */
    private static Named named(JsonParser parser) throws IOException {
        var named = Named.builder();
        var link = false;
        String resolved = null;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var member = parser.currentName();
            var value = parser.nextToken();
            if (value == JsonToken.VALUE_STRING && NAME.equals(member)) {
                named.name(parser.getText());
            } else if (value == JsonToken.VALUE_STRING && VERSION.equals(member)) {
                named.version(parser.getText());
            } else if (value == JsonToken.VALUE_STRING && "resolved".equals(member)) {
                resolved = parser.getText();
            } else if (value == JsonToken.VALUE_TRUE && "link".equals(member)) {
                link = true;
            } else if (value == JsonToken.VALUE_TRUE && "optional".equals(member)) {
                named.optional(true);
            }
            parser.skipChildren();
        }
        return named.target(link ? resolved : null).build();
    }

    private static void requireObject(@Nullable JsonToken token, Path file) throws IOException {
        if (token != JsonToken.START_OBJECT) {
            throw new IOException("%s is not what npm writes".formatted(file.getFileName()));
        }
    }

    /** What stands behind the object may be the rest of another version of the file, so neither is trusted. */
    private static void requireEnd(JsonParser parser, Path file) throws IOException {
        if (parser.nextToken() != null) {
            throw new IOException("%s holds more than one object".formatted(file.getFileName()));
        }
    }

    /** A pipe or a device in the place of a file would never answer, so only a regular file is opened. */
    private static byte[] read(Path file, long limit) throws IOException {
        if (!Files.isRegularFile(file)) {
            throw new IOException("%s is no regular file".formatted(file));
        }
        try (var input = Files.newInputStream(file)) {
            var bytes = input.readNBytes((int) limit + 1);
            if (bytes.length > limit) {
                throw new IOException("%s is larger than %s bytes".formatted(file, limit));
            }
            return bytes;
        }
    }
}
