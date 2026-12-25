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
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Scans a project for its {@code documentation} module (Domain Extensions § Server-Owned Module Discovery,
 * Documentation row; mirrors {@code pm-documents} {@code discover_modules}): a {@code doc/} or {@code docs/} directory
 * holding {@code .adoc} or {@code .md} files at any depth, or a root {@code README.adoc}.
 * <p>
 * The scan reads the file tree only and issues no child process. Each file and each reference target is confined to the
 * project root through its canonical path, and a document is read only through the confined, size-bounded read, so a
 * symbolic link that points outside the root is refused with a diagnostic and nothing of it is read. Its outbound
 * {@code component_refs} are the cross-document references materialized at discovery time: every relative
 * {@code link:}, {@code xref:} or Markdown link target that names an existing file inside the project root.
 *
 * @since 0.1
 */
@UtilityClass
public final class DocumentationScan {

    private static final String AS_CIIDOC = ".adoc";
    private static final String MARKDOWN = ".md";
    private static final String README = "README.adoc";
    private static final String LINK = "link:";
    private static final String XREF = "xref:";
    private static final String MARKDOWN_LINK = "](";

    /** The documentation folders of a project, in the order the scan asks for them. */
    static final List<String> FOLDERS = List.of("doc", "docs");

    /** The largest number of documentation files a scan reads. */
    static final int MAX_FILES = 2048;

    /** The largest documentation file a scan reads, in bytes. */
    static final long MAX_FILE_BYTES = 1024L * 1024;

    private static final Pattern SCHEME = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*:.*");

    /**
     * The {@code documentation} module of a project.
     *
     * @param documentationRoot the repository-relative documentation root, {@code "."} for a root {@code README.adoc}
     * @param componentRefs     the repository-relative cross-document references, sorted and unique
     * @since 0.1
     */
    public record DocumentedModule(String documentationRoot, List<String> componentRefs) {

        /**
         * @param documentationRoot the documentation root
         * @param componentRefs     the cross-document references
         */
        public DocumentedModule {
            componentRefs = List.copyOf(componentRefs);
        }
    }

    /**
     * The result of a documentation scan: the module of the project and the documents a confined read refused.
     *
     * @param module      the documentation module; {@code null} when the project carries none
     * @param diagnostics the documents a confined read refused, each named by its repository-relative path
     * @since 0.1
     */
    public record ScanResult(@Nullable DocumentedModule module, List<DiscoveryDiagnostic> diagnostics) {

        /**
         * @param module      the documentation module
         * @param diagnostics the refused documents
         */
        public ScanResult {
            diagnostics = List.copyOf(diagnostics);
        }
    }

    /**
     * Scans a project root.
     *
     * @param projectRoot the project root, canonical or not
     * @return the documentation module and the documents a confined read refused; the module is {@code null} when the
     *         project carries none
     * @throws DescriptorParseException if the documentation tree cannot be read
     */
    public static ScanResult scan(Path projectRoot) {
        return scan(projectRoot, Set.of());
    }

    /**
     * Scans a project root, omitting the git-ignored documentation roots and documents.
     *
     * @param projectRoot the project root, canonical or not
     * @param ignored     the normalized git-ignored paths
     * @return the documentation module and the documents a confined read refused; the module is {@code null} when the
     *         project carries none
     * @throws DescriptorParseException if the documentation tree cannot be read
     */
    public static ScanResult scan(Path projectRoot, Set<String> ignored) {
        Objects.requireNonNull(ignored, "ignored");
        var root = ConfinedFiles.canonicalRoot(projectRoot);
        var diagnostics = new ArrayList<DiscoveryDiagnostic>();
        var module = documentationModule(root, ignored, diagnostics);
        if (module == null) {
            module = readme(root, ignored, diagnostics);
        }
        return new ScanResult(module, diagnostics);
    }

    private static @Nullable DocumentedModule documentationModule(Path root, Set<String> ignored,
            List<DiscoveryDiagnostic> diagnostics) {
        var directories = new LinkedHashMap<String, Optional<Path>>();
        for (var name : FOLDERS) {
            var candidate = root.resolve(name);
            if (ModuleDiscovery.isIgnored(root, ignored, candidate)) {
                directories.put(name, Optional.empty());
                continue;
            }
            var directory = ConfinedFiles.canonicalUnder(root, candidate);
            directories.put(name, directory);
            reportDirectoryRefusal(root, candidate, name, directory, diagnostics);
        }
        for (var entry : directories.entrySet()) {
            var candidate = root.resolve(entry.getKey());
            var directory = entry.getValue();
            if (directory.isPresent() && Files.isDirectory(directory.get())
                    && !ThirdPartyTrees.contains(root, directory.get())
                    && !ModuleDiscovery.isIgnored(root, ignored, candidate)
                    && !ModuleDiscovery.isIgnored(root, ignored, directory.get())) {
                List<Path> files;
                try {
                    files = documents(root, directory.get(), ignored, diagnostics);
                } catch (DescriptorParseException e) {
                    diagnostics.add(new DiscoveryDiagnostic(entry.getKey(), e.getMessage()));
                    continue;
                }
                if (!files.isEmpty()) {
                    var documentationRoot = root.relativize(directory.get()).toString().replace('\\', '/');
                    return new DocumentedModule(documentationRoot, references(root, files, ignored, diagnostics));
                }
            }
        }
        return null;
    }

    private static void reportDirectoryRefusal(Path root, Path candidate, String name,
            Optional<Path> directory, List<DiscoveryDiagnostic> diagnostics) {
        if (directory.isPresent() && ThirdPartyTrees.contains(root, directory.get())) {
            diagnostics.add(new DiscoveryDiagnostic(name,
                    "the documentation directory resolves into a third-party tree"));
        } else if (directory.isEmpty() && Files.isSymbolicLink(candidate)) {
            diagnostics.add(new DiscoveryDiagnostic(name,
                    "the documentation directory does not resolve inside the project root"));
        }
    }

    private static @Nullable DocumentedModule readme(Path root, Set<String> ignored,
            List<DiscoveryDiagnostic> diagnostics) {
        var readmePath = root.resolve(README);
        if (ModuleDiscovery.isIgnored(root, ignored, readmePath)) {
            return null;
        }
        var readme = ConfinedFiles.canonicalUnder(root, readmePath);
        if (readme.isPresent() && ModuleDiscovery.isIgnored(root, ignored, readme.get())) {
            return null;
        }
        if (readme.isPresent() && Files.isRegularFile(readme.get())
                && ThirdPartyTrees.contains(root, readme.get())) {
            diagnostics.add(new DiscoveryDiagnostic(README,
                    "the documentation file resolves into a third-party tree"));
        } else if (readme.isPresent() && Files.isRegularFile(readme.get())) {
            return new DocumentedModule(".", references(root, List.of(readmePath), ignored, diagnostics));
        } else if (Files.isSymbolicLink(readmePath)) {
            diagnostics.add(new DiscoveryDiagnostic(README,
                    "the documentation file does not resolve inside the project root"));
        }
        return null;
    }

    private static List<Path> documents(Path root, Path directory, Set<String> ignored,
            List<DiscoveryDiagnostic> diagnostics) {
        var candidates = new ArrayList<Path>();
        try {
            Files.walkFileTree(directory, new SimpleFileVisitor<>() {

                @Override
                public FileVisitResult preVisitDirectory(Path current, BasicFileAttributes attributes) {
                    if (!current.equals(directory) && (ThirdPartyTrees.contains(root, current)
                            || ModuleDiscovery.isIgnored(root, ignored, current))) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    if (ModuleDiscovery.isIgnored(root, ignored, file)) {
                        return FileVisitResult.CONTINUE;
                    }
                    if (attributes.isSymbolicLink() && Files.isDirectory(file)) {
                        reportRefused(root, file, diagnostics);
                    } else if (isDocument(file)) {
                        accept(root, file, ignored, candidates, diagnostics);
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException | UncheckedIOException e) {
            throw new DescriptorParseException("%s: the documentation tree is not readable: %s"
                    .formatted(directory, e.getMessage()), e);
        }
        candidates.sort(Comparator.naturalOrder());
        return List.copyOf(candidates.subList(0, Math.min(MAX_FILES, candidates.size())));
    }

    private static void accept(Path root, Path file, Set<String> ignored, List<Path> candidates,
            List<DiscoveryDiagnostic> diagnostics) {
        var canonical = ConfinedFiles.canonicalUnder(root, file);
        if (canonical.isPresent() && !Files.isRegularFile(canonical.get())) {
            return;
        }
        if (canonical.isPresent() && ThirdPartyTrees.contains(root, canonical.get())) {
            diagnostics.add(new DiscoveryDiagnostic(repositoryPath(root, file),
                    "the document resolves into a third-party tree"));
        } else if (canonical.isPresent() && !ModuleDiscovery.isIgnored(root, ignored, canonical.get())) {
            candidates.add(file);
        } else if (canonical.isEmpty() && Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            diagnostics.add(new DiscoveryDiagnostic(repositoryPath(root, file),
                    "the document resolves outside the project root"));
        }
    }

    private static void reportRefused(Path root, Path file, List<DiscoveryDiagnostic> diagnostics) {
        if (ConfinedFiles.canonicalUnder(root, file).isEmpty()) {
            diagnostics.add(new DiscoveryDiagnostic(repositoryPath(root, file),
                    "the documentation directory does not resolve inside the project root"));
        }
    }

    private static boolean isDocument(Path file) {
        var name = file.getFileName().toString();
        return name.endsWith(AS_CIIDOC) || name.endsWith(MARKDOWN);
    }

    private static List<String> references(Path projectRoot, List<Path> files, Set<String> ignored,
            List<DiscoveryDiagnostic> diagnostics) {
        var references = new TreeSet<String>();
        for (var file : files) {
            var content = ConfinedFiles.readBounded(projectRoot, file, MAX_FILE_BYTES);
            if (content.isEmpty()) {
                diagnostics.add(new DiscoveryDiagnostic(repositoryPath(projectRoot, file),
                        "the document is not a readable regular file inside the project root, or is larger than %d bytes"
                                .formatted(MAX_FILE_BYTES)));
                continue;
            }
            for (var target : linkTargets(new String(content.get(), StandardCharsets.UTF_8))) {
                var cut = target.length();
                var hash = target.indexOf('#');
                var query = target.indexOf('?');
                if (hash >= 0) {
                    cut = Math.min(cut, hash);
                }
                if (query >= 0) {
                    cut = Math.min(cut, query);
                }
                add(projectRoot, file, target.substring(0, cut), ignored, references, diagnostics);
            }
        }
        return List.copyOf(references);
    }

    private static String repositoryPath(Path root, Path path) {
        return root.relativize(path).toString().replace('\\', '/');
    }

    private static void add(Path root, Path file, String path, Set<String> ignored, TreeSet<String> references,
            List<DiscoveryDiagnostic> diagnostics) {
        if (path.isEmpty() || path.startsWith("/") || SCHEME.matcher(path).matches()) {
            return;
        }
        try {
            var candidate = file.getParent().resolve(path).normalize();
            if (ModuleDiscovery.isIgnored(root, ignored, candidate)) {
                return;
            }
            var resolved = ConfinedFiles.canonicalUnder(root, candidate);
            if (resolved.isPresent() && Files.isRegularFile(resolved.get())
                    && !ModuleDiscovery.isIgnored(root, ignored, resolved.get())) {
                references.add(root.relativize(resolved.get()).toString().replace('\\', '/'));
            } else if (resolved.isEmpty() && Files.isSymbolicLink(candidate)) {
                diagnostics.add(new DiscoveryDiagnostic(repositoryPath(root, file),
                        "the link target does not resolve inside the project root"));
            }
        } catch (InvalidPathException _) {
            // A target that is no path of the platform names no document.
        }
    }

    /**
     * Reads the link targets in one forward pass per dialect. A delimiter whose closing character does not occur again
     * is not searched again, so a text of repeated incomplete links stays linear.
     *
     * @param text the document text
     * @return the raw targets
     */
    static List<String> linkTargets(String text) {
        var targets = new ArrayList<String>();
        targets.addAll(asciidocTargets(text));
        targets.addAll(markdownTargets(text));
        return targets;
    }

    // One cursor advances across both macros; splitting it would obscure the shared position state.
    @SuppressWarnings("java:S3776")
    private static List<String> asciidocTargets(String text) {
        var targets = new ArrayList<String>();
        var nextLink = text.indexOf(LINK);
        var nextXref = text.indexOf(XREF);
        while (true) {
            var next = Math.min(nextLink < 0 ? text.length() : nextLink,
                    nextXref < 0 ? text.length() : nextXref);
            if (next >= text.length()) {
                return targets;
            }
            var start = next + LINK.length();
            var end = text.indexOf('[', start);
            if (end < 0) {
                return targets;
            }
            if (end > start) {
                targets.add(text.substring(start, end));
            }
            if (nextLink >= 0 && nextLink <= next) {
                nextLink = text.indexOf(LINK, end + 1);
            }
            if (nextXref >= 0 && nextXref <= next) {
                nextXref = text.indexOf(XREF, end + 1);
            }
        }
    }

    private static List<String> markdownTargets(String text) {
        var targets = new ArrayList<String>();
        var index = 0;
        while (index < text.length()) {
            var open = text.indexOf(MARKDOWN_LINK, index);
            if (open < 0) {
                return targets;
            }
            var start = open + MARKDOWN_LINK.length();
            var end = text.indexOf(')', start);
            if (end < 0) {
                return targets;
            }
            if (end > start) {
                targets.add(text.substring(start, end));
            }
            index = end + 1;
        }
        return targets;
    }
}
