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
import java.nio.file.Path;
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
 * The scan reads the file tree only and issues no child process. Its outbound {@code component_refs} are the
 * cross-document references materialized at discovery time: every relative {@code link:}, {@code xref:} or Markdown
 * link target that names an existing file inside the project root.
 *
 * @since 0.1
 */
@UtilityClass
public final class DocumentationScan {

    private static final String AS_CIIDOC = ".adoc";
    private static final String MARKDOWN = ".md";
    private static final String README = "README.adoc";

    /** The largest number of documentation files a scan reads. */
    static final int MAX_FILES = 2048;

    /** The largest documentation file a scan reads, in bytes. */
    static final long MAX_FILE_BYTES = 1024L * 1024;

    private static final Pattern AS_CIIDOC_LINK = Pattern.compile("(?:link|xref):([^\\[\\s]+)\\[");
    private static final Pattern MARKDOWN_LINK = Pattern.compile("\\]\\(([^)\\s]+)\\)");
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
     * Scans a project root.
     *
     * @param projectRoot the confined project root
     * @return the documentation module, or empty when the project carries none
     * @throws DescriptorParseException if the documentation tree cannot be read
     */
    public static Optional<DocumentedModule> scan(Path projectRoot) {
        for (var name : List.of("doc", "docs")) {
            var directory = projectRoot.resolve(name);
            if (Files.isDirectory(directory)) {
                var files = documents(directory);
                if (!files.isEmpty()) {
                    return Optional.of(new DocumentedModule(name, references(projectRoot, files)));
                }
            }
        }
        var readme = projectRoot.resolve(README);
        if (Files.isRegularFile(readme)) {
            return Optional.of(new DocumentedModule(".", references(projectRoot, List.of(readme))));
        }
        return Optional.empty();
    }

    private static List<Path> documents(Path directory) {
        try (Stream<Path> walk = Files.walk(directory)) {
            return walk.filter(Files::isRegularFile)
                    .filter(DocumentationScan::isDocument)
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
            var text = read(file);
            collect(file, projectRoot, text, AS_CIIDOC_LINK, references);
            collect(file, projectRoot, text, MARKDOWN_LINK, references);
        }
        return List.copyOf(references);
    }

    private static boolean oversized(Path file) {
        try {
            return Files.size(file) > MAX_FILE_BYTES;
        } catch (IOException _) {
            return true;
        }
    }

    private static void collect(Path file, Path projectRoot, String text, Pattern pattern,
            TreeSet<String> references) {
        var matcher = pattern.matcher(text);
        while (matcher.find()) {
            var target = matcher.group(1);
            var anchor = target.indexOf('#');
            var query = target.indexOf('?');
            var cut = anchor < 0 ? target.length() : anchor;
            if (query >= 0 && query < cut) {
                cut = query;
            }
            var path = target.substring(0, cut);
            if (path.isEmpty() || path.startsWith("/") || SCHEME.matcher(path).matches()) {
                continue;
            }
            var resolved = file.getParent().resolve(path).normalize();
            if (resolved.startsWith(projectRoot) && Files.isRegularFile(resolved)) {
                references.add(projectRoot.relativize(resolved).toString().replace('\\', '/'));
            }
        }
    }

    private static String read(Path file) {
        try {
            return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new DescriptorParseException("%s: not readable: %s".formatted(file, e.getMessage()), e);
        }
    }
}
