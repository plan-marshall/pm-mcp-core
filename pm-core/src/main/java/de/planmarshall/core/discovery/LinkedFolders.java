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
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.discovery.MarshallPluginScan.BundleSource;
import de.planmarshall.core.discovery.ModuleCrawl.LinkedModule;
import de.planmarshall.core.domain.DiscoveredModuleFacts;

/**
 * The documentation module and the plugin bundles that one of the two trees of a {@link ModuleCrawl} reaches only
 * through a linked directory.
 * <p>
 * {@link DocumentationScan} and {@link MarshallPluginScan} follow a link to a directory inside the project and name
 * the module by the directory the link leads to. The tree at the base revision names the link and not its target, so
 * the two sides hold such a module at different paths, or one side does not hold it at all, although the plan changed
 * nothing. This class finds those modules after both crawls and leaves the discovery itself as it is.
 *
 * @since 0.1
 */
@UtilityClass
final class LinkedFolders {

    /** The path of the module at the project root. */
    private static final String ROOT = ".";

    /**
     * One side of the crawl.
     *
     * @param root     the crawled project root
     * @param snapshot what the crawl found there
     * @param bundles  the bundles the marketplace of that side names
     * @param notRead  the entries the side names and does not read; empty for the worktree
     */
    @Builder
    record Side(Path root, ModuleDiscoverySnapshot snapshot, List<BundleSource> bundles,
    List<String> notRead) {

        Side {
            Objects.requireNonNull(root, "root");
            Objects.requireNonNull(snapshot, "snapshot");
            bundles = List.copyOf(Objects.requireNonNull(bundles, "bundles"));
            notRead = List.copyOf(Objects.requireNonNull(notRead, "notRead"));
        }

        /** Whether the side can reach the project-relative path only through a link it follows or does not read. */
        private boolean linked(String path) {
            return below(path, notRead) || throughLink(path);
        }

        private boolean throughLink(String path) {
            var current = root;
            for (var segment : path.split("/")) {
                current = current.resolve(segment);
                if (Files.isSymbolicLink(current)) {
                    return true;
                }
            }
            return false;
        }

        /** Whether anything stands at the path itself, a link that leads nowhere included. */
        private boolean holds(String path) {
            return Files.exists(root.resolve(path), LinkOption.NOFOLLOW_LINKS);
        }

        private boolean holdsModule(String buildSystem, String path) {
            return snapshot.modules().stream()
                    .anyMatch(module -> module.path().equals(path) && module.hasBuildSystem(buildSystem));
        }

        /**
         * Whether the side holds a module at the path and reads what is there, so a module the other side holds at the
         * same path is compared with it.
         */
        private boolean reads(String path) {
            return !linked(path) && snapshot.modules().stream().anyMatch(module -> module.path().equals(path));
        }

        /** The path the crawl of this side names the directory by; empty when it leads to none inside the root. */
        private Optional<String> target(String path) {
            var canonicalRoot = ConfinedFiles.canonicalRoot(root);
            return ConfinedFiles.canonicalUnder(canonicalRoot, canonicalRoot.resolve(path))
                    .map(target -> canonicalRoot.relativize(target).toString().replace('\\', '/'));
        }
    }

    /**
     * Creates the directory of every bundle whose source lies at or below an entry the base tree does not read, so
     * the scan of the base finds the bundle its marketplace names. Without it the scan reports the marketplace
     * manifest as failed for a directory that is there and only not read.
     *
     * @param baseRoot the project root in the scratch directory
     * @param notRead  the entries the base tree names and does not read, relative to the project root
     * @throws IOException if a directory cannot be created
     */
    static void createUnreadBundles(Path baseRoot, List<String> notRead) throws IOException {
        for (var bundle : MarshallPluginScan.sources(baseRoot)) {
            if (below(bundle.path(), notRead)) {
                Files.createDirectories(baseRoot.resolve(bundle.path()));
            }
        }
    }

    /**
     * @param base the tree at the base revision
     * @param head the worktree
     * @return the modules a side reaches only through a linked directory, the documentation module first
     */
    static List<LinkedModule> of(Side base, Side head) {
        var linked = new ArrayList<LinkedModule>();
        documentation(base, head).ifPresent(linked::add);
        bundles(base, head, linked);
        return List.copyOf(linked);
    }

    /**
     * The documentation module, when a side reads it through a link. A root {@code README.adoc} is the module only
     * where no folder is, so the side that does not see the folder shows the module of the root in its place: that
     * module is not comparable either. A folder that is also the module of an ordinary descriptor, such as a
     * {@code package.json}, stays comparable where both sides hold that module.
     */
    private static Optional<LinkedModule> documentation(Side base, Side head) {
        var baseFolder = documentationFolder(base);
        var headFolder = documentationFolder(head);
        var headLinked = headFolder.filter(head::linked).isPresent();
        // A link that still stands and leads to no documentation says nothing about a change.
        var baseLinked = baseFolder.filter(base::linked)
                .filter(folder -> headFolder.isPresent() || !head.holds(folder)).isPresent();
        var modules = Stream.concat(documentationModule(head, base), documentationModule(base, head)).toList();
        // Every folder the head reads stands at the base as well: nothing is left that the trees cannot tell.
        var comparable = modules.isEmpty() && headFolder.isPresent();
        if (!headLinked && !baseLinked || comparable) {
            return Optional.empty();
        }
        return Optional.of(modules.isEmpty()
                ? new LinkedModule(ModuleDiscovery.DOCUMENTATION, baseFolder.stream().collect(Collectors.toSet()))
                : linkedModule(modules));
    }

    /**
     * The folder the side takes its documentation from: the first of {@code doc} and {@code docs} that holds
     * documentation, or that the side names and does not read.
     */
    private static Optional<String> documentationFolder(Side side) {
        return DocumentationScan.FOLDERS.stream().filter(name -> side.notRead().contains(name)
                || side.target(name).filter(target -> side.holdsModule(ModuleDiscovery.DOCUMENTATION, target))
                .isPresent())
                .findFirst();
    }

    /** The documentation module of a side, unless the other side reads a module at its path to compare it with. */
    private static Stream<DiscoveredModuleFacts> documentationModule(Side side, Side other) {
        return side.snapshot().modules().stream()
                .filter(module -> module.hasBuildSystem(ModuleDiscovery.DOCUMENTATION))
                .filter(module -> ROOT.equals(module.path())
                        ? module.buildSystems().equals(Set.of(ModuleDiscovery.DOCUMENTATION))
                        : !other.reads(module.path()));
    }

    private static void bundles(Side base, Side head, List<LinkedModule> linked) {
        var names = Stream.of(base, head).flatMap(LinkedFolders::linkedNames)
                .collect(Collectors.toCollection(TreeSet::new));
        for (var name : names) {
            var modules = Stream.concat(bundleModule(head, base, name), bundleModule(base, head, name)).toList();
            if (!modules.isEmpty()) {
                linked.add(linkedModule(modules));
            }
        }
    }

    /** The names of the bundles whose directory, or whose marketplace, the side reaches through a link. */
    private static Stream<String> linkedNames(Side side) {
        return side.bundles().stream()
                .filter(bundle -> side.linked(bundle.path()) || side.linked(ModuleDiscovery.MARKETPLACE_JSON))
                .filter(bundle -> side.target(bundle.path())
                        .filter(target -> side.holdsModule(ModuleDiscovery.MARSHALL_PLUGIN, target)).isPresent())
                .map(BundleSource::name);
    }

    /** The module of a bundle on a side, unless the other side reads a module at its path to compare it with. */
    private static Stream<DiscoveredModuleFacts> bundleModule(Side side, Side other, String name) {
        return side.bundles().stream().filter(bundle -> bundle.name().equals(name))
                .flatMap(bundle -> side.target(bundle.path()).stream())
                .filter(path -> !other.reads(path))
                .flatMap(path -> side.snapshot().modules().stream().filter(module -> module.path().equals(path)
                        && module.hasBuildSystem(ModuleDiscovery.MARSHALL_PLUGIN)));
    }

    /** Named by the id of the first of its modules, the head's where the head has one. */
    private static LinkedModule linkedModule(List<DiscoveredModuleFacts> modules) {
        return new LinkedModule(modules.getFirst().moduleId(),
                modules.stream().map(DiscoveredModuleFacts::path).collect(Collectors.toSet()));
    }

    private static boolean below(String path, List<String> entries) {
        return entries.stream().anyMatch(entry -> path.equals(entry) || path.startsWith(entry + "/"));
    }
}
