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
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lombok.experimental.UtilityClass;

/**
 * Scans a project for its {@code documentation} module (Domain Extensions § Server-Owned Module Discovery,
 * Documentation row; mirrors {@code pm-documents} {@code discover_modules}): a {@code doc/} or {@code docs/} directory
 * holding {@code .adoc} or {@code .md} files at any depth, or a root {@code README.adoc}.
 * <p>
 * The scan reads the file tree only and issues no child process. Each file and each reference target is confined to the
 * project root through its canonical path, so a symbolic link that points outside the root is not read. Its outbound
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
     * Scans a project root. The root is resolved into its real path first, so a root the caller reaches through a
     * symbolic link — a temporary directory below macOS' {@code /var}, a checkout below a linked directory — yields the
     * same module root and component references as its real path does.
     *
     * @param projectRoot the confined project root; it need not be canonical
     * @return the documentation module, or empty when the project carries none
     * @throws DescriptorParseException if the documentation tree cannot be read
     */
    public static Optional<DocumentedModule> scan(Path projectRoot) {
        return scanCanonical(ConfinedFiles.canonicalRoot(projectRoot));
    }

    private static Optional<DocumentedModule> scanCanonical(Path projectRoot) {
        for (var name : List.of("doc", "docs")) {
            var directory = ConfinedFiles.canonicalUnder(projectRoot, projectRoot.resolve(name));
            if (directory.isPresent() && Files.isDirectory(directory.get())) {
                var files = documents(projectRoot, directory.get());
                if (!files.isEmpty()) {
                    var root = projectRoot.relativize(directory.get()).toString().replace('\\', '/');
                    return Optional.of(new DocumentedModule(root, references(projectRoot, files)));
                }
            }
        }
        var readme = ConfinedFiles.canonicalUnder(projectRoot, projectRoot.resolve(README));
        if (readme.isPresent() && Files.isRegularFile(readme.get())) {
            return Optional.of(new DocumentedModule(".", references(projectRoot, List.of(readme.get()))));
        }
        return Optional.empty();
    }

    private static List<Path> documents(Path root, Path directory) {
        try (Stream<Path> walk = Files.walk(directory)) {
            return walk.filter(Files::isRegularFile)
                    .filter(DocumentationScan::isDocument)
                    .filter(file -> ConfinedFiles.canonicalUnder(root, file).isPresent())
                    .sorted()
                    .limit(MAX_FILES)
                    .toList();
        } catch (IOException | UncheckedIOException e) {
            throw new DescriptorParseException("%s: the documentation tree is not readable: %s"
                    .formatted(directory, e.getMessage()), e);
        }
    }

    private static boolean isDocument(Path file) {
        var name = file.getFileName().toString();
        return name.endsWith(AS_CIIDOC) || name.endsWith(MARKDOWN);
    }

    private static List<String> references(Path projectRoot, List<Path> files) {
        var references = new TreeSet<String>();
        for (var file : files) {
            if (oversized(file)) {
                continue;
            }
            for (var target : linkTargets(read(projectRoot, file))) {
                var cut = target.length();
                var hash = target.indexOf('#');
                var query = target.indexOf('?');
                if (hash >= 0) {
                    cut = Math.min(cut, hash);
                }
                if (query >= 0) {
                    cut = Math.min(cut, query);
                }
                add(projectRoot, file, target.substring(0, cut), references);
            }
        }
        return List.copyOf(references);
    }

    private static void add(Path root, Path file, String path, TreeSet<String> references) {
        if (path.isEmpty() || path.startsWith("/") || SCHEME.matcher(path).matches()) {
            return;
        }
        try {
            var resolved = ConfinedFiles.canonicalUnder(root, file.getParent().resolve(path).normalize());
            if (resolved.isPresent() && Files.isRegularFile(resolved.get())) {
                references.add(root.relativize(resolved.get()).toString().replace('\\', '/'));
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

    private static boolean oversized(Path file) {
        try {
            return Files.size(file) > MAX_FILE_BYTES;
        } catch (IOException _) {
            return true;
        }
    }

    private static String read(Path root, Path file) {
        var canonical = ConfinedFiles.canonicalUnder(root, file);
        if (canonical.isEmpty()) {
            return "";
        }
        try {
            return new String(Files.readAllBytes(canonical.get()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new DescriptorParseException("%s: not readable: %s".formatted(file, e.getMessage()), e);
        }
    }
}
