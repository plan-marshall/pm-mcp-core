/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.experimental.UtilityClass;

/**
 * The shared cross-reference scan of the {@code markdown} and {@code documentation} Axis-C resolvers: it reads the
 * documents of the module corpus, resolves their cross-references (relative targets and anchors, with both the exact
 * GitHub slug and the collapsed slug form), maps a resolved target to its owning module and reports every dropped
 * reference with its source file, locator and target.
 */
@UtilityClass
final class CrossRefDocuments {

    private static final String MARKDOWN_SUFFIX = ".md";
    private static final String ADOC_SUFFIX = ".adoc";
    private static final Set<String> SKIPPED_DIRECTORIES = Set.of(".git", ".gradle", ".idea", ".plan",
            "node_modules", "target", "build", "out", ".venv", "__pycache__");
    private static final Set<String> EXTERNAL_SCHEMES = Set.of("http://", "https://", "mailto:", "ftp://", "ftps://",
            "//");
    private static final String MARKETPLACE_PREFIX = "marketplace/bundles/";
    private static final Pattern INLINE_CODE = Pattern.compile("(`+)[^`\\n]*?\\1");
    private static final Pattern MARKDOWN_LINK = Pattern.compile("\\[[^\\]]*\\]\\(([^)\\s]+)\\)");
    private static final Pattern ANGLE_REFERENCE = Pattern.compile("<<([^,>]+?)(?:,[^>]*)?>>");
    private static final Pattern MACRO_REFERENCE = Pattern.compile("(xref|link|include)::?([^\\[\\s]+)\\[[^\\]]*\\]");
    private static final Pattern HEADING = Pattern.compile("^\\s*(={1,6}|#{1,6})\\s+(.+?)\\s*$");
    private static final Pattern CLOSING_HASHES = Pattern.compile("\\s+#+\\s*$");
    private static final Pattern EXPLICIT_BLOCK = Pattern.compile("\\[\\[([^\\],]+)");
    private static final Pattern EXPLICIT_HASH = Pattern.compile("\\[#([^\\]]+)\\]");
    private static final Pattern EXPLICIT_ANCHOR = Pattern.compile("anchor:([^\\[\\s]+)\\[");
    private static final Pattern EXPLICIT_ID = Pattern.compile("\\[id=[\"']?([\\w:.-]+)");
    private static final Pattern EXPLICIT_BRACE = Pattern.compile("\\{#([^\\}]+)\\}");
    private static final Pattern EXPLICIT_HTML = Pattern.compile("<a\\s+name=\"([^\"]+)\"");
    private static final Pattern ATTRIBUTE_REF = Pattern.compile("\\{[^\\}]+\\}");
    private static final Pattern LINK_MACRO = Pattern.compile("link:https?://[^\\[]+\\[[^\\]]+\\]");
    private static final Pattern NON_WORD = Pattern.compile("(?U)[^\\w\\s-]");
    private static final Pattern WHITESPACE = Pattern.compile("\\s");
    private static final Pattern HYPHEN_RUN = Pattern.compile("[\\s-]+");
    private static final Pattern EDGE_HYPHENS = Pattern.compile("^-+|-+$");
    private static final Pattern NON_ALNUM_RUN = Pattern.compile("[^a-z0-9]+");
    private static final Pattern EDGE_UNDERSCORES = Pattern.compile("^_+|_+$");

    /**
     * One document of the resolver corpus.
     *
     * @param moduleId       the module that owns the document
     * @param path           the absolute path of the document
     * @param repositoryPath the repository-relative path of the document
     */
    record Document(String moduleId, Path path, String repositoryPath) {
    }

    /**
     * A parsed cross-reference of one document.
     *
     * @param sourceFile the repository-relative path of the document
     * @param line       the 1-based line locator of the reference
     * @param token      the reference target as written
     * @param target     the target path part of the token, empty for a same-file anchor
     * @param anchor     the anchor part of the token, empty when none
     */
    @Builder
    record Reference(String sourceFile, int line, String token, String target, String anchor) {
    }

    /**
     * @param root          the repository root
     * @param moduleId      the id of the module that owns the document
     * @param path          the document path
     * @return the document of the corpus
     */
    static Document document(Path root, String moduleId, Path path) {
        return new Document(moduleId, path, repositoryPath(root, path));
    }

    /**
     * @param root    the repository root
     * @param modules the discovered modules that own the documents
     * @return all markdown documents below the root, in a deterministic order
     * @throws ResolverException if the tree cannot be walked
     */
    static List<Document> markdownDocuments(Path root, List<DiscoveredModuleFacts> modules) throws ResolverException {
        var absoluteRoot = canonicalRoot(root);
        if (!Files.isDirectory(absoluteRoot)) {
            return List.of();
        }
        var documents = new ArrayList<Document>();
        try (Stream<Path> stream = Files.walk(absoluteRoot)) {
            stream.filter(file -> confinedRegularFile(absoluteRoot, file))
                    .filter(file -> file.getFileName().toString().endsWith(MARKDOWN_SUFFIX))
                    .filter(file -> !underSkippedDirectory(absoluteRoot, file))
                    .sorted()
                    .forEach(file -> moduleForPath(modules, repositoryPath(absoluteRoot, file))
                            .ifPresent(moduleId -> documents.add(document(absoluteRoot, moduleId, file))));
        } catch (IOException | UncheckedIOException e) {
            throw new ResolverException("the markdown documents cannot be walked: " + e.getMessage(), e);
        }
        return List.copyOf(documents);
    }

    /**
     * @param root the repository root
     * @param module the documentation module
     * @return the documentation documents of that module, in a deterministic order
     * @throws ResolverException if the tree cannot be walked
     */
    static List<Document> documentationDocuments(Path root, DiscoveredModuleFacts module) throws ResolverException {
        var absoluteRoot = canonicalRoot(root);
        var directory = absoluteRoot.resolve(module.path()).normalize();
        if (!directory.startsWith(absoluteRoot)) {
            return List.of();
        }
        var confinedDirectory = confined(absoluteRoot, directory);
        if (confinedDirectory.isEmpty() || !Files.isDirectory(confinedDirectory.get())) {
            return List.of();
        }
        var walkedDirectory = confinedDirectory.get();
        var documents = new ArrayList<Document>();
        try (Stream<Path> stream = Files.walk(walkedDirectory)) {
            stream.filter(file -> confinedRegularFile(absoluteRoot, file))
                    .filter(file -> isDocument(file.getFileName().toString()))
                    .filter(file -> !".".equals(module.path()) || walkedDirectory.equals(file.getParent()))
                    .filter(file -> !underSkippedDirectory(absoluteRoot, file))
                    .sorted()
                    .forEach(file -> documents.add(document(absoluteRoot, module.moduleId(), file)));
        } catch (IOException | UncheckedIOException e) {
            throw new ResolverException("the documentation documents cannot be walked: " + e.getMessage(), e);
        }
        return List.copyOf(documents);
    }

    /**
     * Resolves the documents' cross-references and adds the static component-reference edges.
     *
     * @param resolverId   the resolver id
     * @param root         the repository root
     * @param modules      the discovered modules
     * @param documents    the document corpus
     * @param staticEdges  the edges of the module component references
     * @param staticNotes  the notes of the module component references
     * @return the resolver result
     * @throws ResolverException if a document cannot be read
     */
    static ResolverExecutionResult resolve(String resolverId, Path root, List<DiscoveredModuleFacts> modules,
            List<Document> documents, List<RawEdge> staticEdges, List<String> staticNotes)
            throws ResolverException {
        var absoluteRoot = canonicalRoot(root);
        var edgeDetails = new TreeMap<EdgeKey, TreeSet<String>>();
        var notes = new ArrayList<String>(staticNotes);
        for (var edge : staticEdges) {
            if (edge.fromModule() != null && edge.toModule() != null && !edge.fromModule().equals(edge.toModule())) {
                addEdge(edgeDetails, edge.fromModule(), edge.toModule(), edge.detail());
            }
        }
        var anchors = new HashMap<Path, Set<String>>();
        for (var document : documents) {
            String text;
            try {
                text = Files.readString(document.path(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                notes.add(document.repositoryPath() + ":1: unreadable cross-reference source: " + e.getMessage());
                continue;
            }
            for (var reference : extractReferences(text, document.repositoryPath())) {
                resolveReference(absoluteRoot, modules, anchors, document, reference, edgeDetails, notes);
            }
        }
        var edges = new ArrayList<RawEdge>();
        edgeDetails.forEach((key, details) -> edges.add(new RawEdge(key.from(), key.to(),
                details.isEmpty() ? null : String.join("; ", details))));
        return ResolverSupport.ran(resolverId, List.copyOf(edges), List.copyOf(notes));
    }

    private static void resolveReference(Path root, List<DiscoveredModuleFacts> modules,
            Map<Path, Set<String>> anchors, Document document, Reference reference,
            Map<EdgeKey, TreeSet<String>> edges, List<String> notes) {
        var targetFile = reference.target().isEmpty() ? document.path()
                : document.path().getParent().resolve(reference.target()).normalize();
        var locator = reference.sourceFile() + ":" + reference.line();
        if (!targetFile.startsWith(root)) {
            notes.add(locator + ": dropped cross-reference " + reference.token()
                    + " (target escapes the repository root)");
            return;
        }
        var confinedTarget = confined(root, targetFile);
        if (confinedTarget.isEmpty()) {
            var reason = Files.exists(targetFile) ? "target escapes the repository root"
                    : "target file does not exist";
            notes.add(locator + ": dropped cross-reference " + reference.token() + " (" + reason + ")");
            return;
        }
        var target = confinedTarget.get();
        if (!Files.isRegularFile(target)) {
            notes.add(locator + ": dropped cross-reference " + reference.token() + " (target file does not exist)");
            return;
        }
        if (!reference.anchor().isEmpty() && isDocument(target.getFileName().toString())
                && !anchorsOf(root, target, anchors).contains(reference.anchor().toLowerCase(Locale.ROOT))) {
            notes.add(locator + ": dropped cross-reference " + reference.token() + " (anchor does not resolve)");
            return;
        }
        var targetModule = moduleOf(modules, repositoryPath(root, target));
        if (targetModule.isEmpty()) {
            notes.add(locator + ": dropped cross-reference " + reference.token() + " (no module owns the target)");
            return;
        }
        if (targetModule.get().equals(document.moduleId())) {
            notes.add(locator + ": dropped cross-reference " + reference.token() + " (self-reference)");
            return;
        }
        addEdge(edges, document.moduleId(), targetModule.get(), locator + " -> " + reference.token());
    }

    private static void addEdge(Map<EdgeKey, TreeSet<String>> edges, String from, String to, String detail) {
        var details = edges.computeIfAbsent(new EdgeKey(from, to), ignored -> new TreeSet<>());
        if (detail != null && !detail.isBlank()) {
            details.add(detail);
        }
    }

    /**
     * @param modules the discovered modules
     * @param path    the repository-relative target path
     * @return the target module id: the bundle id of a marketplace path (whether or not that bundle is discovered), or
     *         the longest matching discovered module path; empty when no discovered module owns the target
     */
    static Optional<String> moduleOf(List<DiscoveredModuleFacts> modules, String path) {
        var normalized = path;
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        if (normalized.startsWith(MARKETPLACE_PREFIX)) {
            var rest = normalized.substring(MARKETPLACE_PREFIX.length());
            var bundle = rest.split("/", 2)[0];
            if (!bundle.isEmpty()) {
                return Optional.of(moduleForPath(modules, MARKETPLACE_PREFIX + bundle).orElse(bundle));
            }
        }
        return moduleForPath(modules, normalized);
    }

    private static Optional<String> moduleForPath(List<DiscoveredModuleFacts> modules, String repositoryPath) {
        var normalized = repositoryPath;
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        DiscoveredModuleFacts best = null;
        var bestLength = -1;
        for (var module : modules) {
            var modulePath = module.path();
            var matches = ".".equals(modulePath) || normalized.equals(modulePath)
                    || normalized.startsWith(modulePath + "/");
            if (matches) {
                var length = ".".equals(modulePath) ? 0 : modulePath.length();
                if (length > bestLength || length == bestLength && best != null
                        && module.moduleId().compareTo(best.moduleId()) < 0) {
                    best = module;
                    bestLength = length;
                }
            }
        }
        return Optional.ofNullable(best).map(DiscoveredModuleFacts::moduleId);
    }

    private static List<Reference> extractReferences(String text, String sourceFile) {
        var references = new ArrayList<Reference>();
        var seen = new LinkedHashSet<String>();
        var inCodeBlock = false;
        var lines = text.split("\\R", -1);
        for (int index = 0; index < lines.length; index++) {
            var rawLine = lines[index];
            var stripped = rawLine.strip();
            if (stripped.startsWith("----") || stripped.startsWith("....") || stripped.startsWith("```")) {
                inCodeBlock = !inCodeBlock;
                continue;
            }
            if (inCodeBlock) {
                continue;
            }
            var line = INLINE_CODE.matcher(rawLine).replaceAll("");
            var lineNumber = index + 1;
            for (Matcher match = ANGLE_REFERENCE.matcher(line); match.find(); ) {
                var token = match.group(1).strip();
                addReference(references, seen, sourceFile, lineNumber, token,
                        !hasSuffix(token) && !token.contains("/"));
            }
            for (Matcher match = MACRO_REFERENCE.matcher(line); match.find(); ) {
                var token = match.group(2).strip();
                if (isExternal(token)) {
                    continue;
                }
                var target = token;
                var anchor = "";
                var hash = token.indexOf('#');
                if (hash >= 0) {
                    target = token.substring(0, hash).strip();
                    anchor = token.substring(hash + 1).strip();
                }
                if ("xref".equals(match.group(1)) && !target.isEmpty() && anchor.isEmpty()
                        && !hasSuffix(target) && !target.contains("/")) {
                    addReference(references, seen, sourceFile, lineNumber, token, true);
                } else {
                    addReference(references, seen, sourceFile, lineNumber, token, false);
                }
            }
            for (Matcher match = MARKDOWN_LINK.matcher(line); match.find(); ) {
                var token = match.group(1).strip();
                if (!isExternal(token)) {
                    addReference(references, seen, sourceFile, lineNumber, token, false);
                }
            }
        }
        return List.copyOf(references);
    }

    private static void addReference(List<Reference> references, Set<String> seen, String sourceFile, int line,
            String token, boolean sameFileAnchor) {
        if (token.isEmpty()) {
            return;
        }
        var target = token;
        var anchor = "";
        if (sameFileAnchor) {
            target = "";
            anchor = token;
        } else {
            var hash = token.indexOf('#');
            if (hash >= 0) {
                target = token.substring(0, hash).strip();
                anchor = token.substring(hash + 1).strip();
            }
            if (target.isEmpty() && anchor.isEmpty()) {
                return;
            }
        }
        if (!seen.add(line + "|" + token + "|" + target)) {
            return;
        }
        references.add(new Reference(sourceFile, line, token, target, anchor));
    }

    private static boolean hasSuffix(String token) {
        var path = token.split("#", 2)[0];
        var slash = path.lastIndexOf('/');
        var name = slash >= 0 ? path.substring(slash + 1) : path;
        return name.contains(".");
    }

    private static boolean isExternal(String token) {
        var lowered = token.strip().toLowerCase(Locale.ROOT);
        return EXTERNAL_SCHEMES.stream().anyMatch(lowered::startsWith);
    }

    private static boolean isDocument(String name) {
        return name.endsWith(MARKDOWN_SUFFIX) || name.endsWith(ADOC_SUFFIX);
    }

    private static boolean underSkippedDirectory(Path root, Path file) {
        var relative = root.relativize(file);
        for (var segment : relative) {
            if (SKIPPED_DIRECTORIES.contains(segment.toString())) {
                return true;
            }
        }
        return false;
    }

    static String repositoryPath(Path root, Path file) {
        return root.relativize(file).toString().replace('\\', '/');
    }

    private static Path canonicalRoot(Path root) {
        try {
            return root.toRealPath();
        } catch (IOException _) {
            return root.toAbsolutePath().normalize();
        }
    }

    private static Optional<Path> confined(Path root, Path candidate) {
        try {
            var canonical = candidate.toRealPath();
            return canonical.startsWith(root) ? Optional.of(canonical) : Optional.empty();
        } catch (IOException _) {
            return Optional.empty();
        }
    }

    private static boolean confinedRegularFile(Path root, Path file) {
        return confined(root, file).filter(Files::isRegularFile).isPresent();
    }

    private static Set<String> anchorsOf(Path root, Path file, Map<Path, Set<String>> cache) {
        return cache.computeIfAbsent(file, key -> {
            var confined = confined(root, key);
            if (confined.isEmpty()) {
                return Set.of();
            }
            try {
                return extractAnchors(Files.readString(confined.get(), StandardCharsets.UTF_8));
            } catch (IOException _) {
                return Set.of();
            }
        });
    }

    /**
     * @param text a document's text
     * @return every explicit anchor and every heading anchor form the document declares
     */
    static Set<String> extractAnchors(String text) {
        var anchors = new LinkedHashSet<String>();
        for (var line : text.split("\\R", -1)) {
            addAll(anchors, EXPLICIT_BLOCK.matcher(line));
            addAll(anchors, EXPLICIT_HASH.matcher(line));
            addAll(anchors, EXPLICIT_ANCHOR.matcher(line));
            addAll(anchors, EXPLICIT_ID.matcher(line));
            addAll(anchors, EXPLICIT_BRACE.matcher(line));
            addAll(anchors, EXPLICIT_HTML.matcher(line));
            var heading = HEADING.matcher(line);
            if (heading.matches()) {
                var title = CLOSING_HASHES.matcher(heading.group(2)).replaceFirst("").strip();
                anchors.addAll(headingForms(title));
            }
        }
        return Set.copyOf(anchors);
    }

    private static void addAll(Set<String> anchors, Matcher matcher) {
        while (matcher.find()) {
            var explicit = matcher.group(1).strip().toLowerCase(Locale.ROOT);
            if (!explicit.isEmpty()) {
                anchors.add(explicit);
            }
        }
    }

    /**
     * @param title a heading title
     * @return the exact GitHub slug, the collapsed slug form and, for a title containing whitespace, the raw
     *         lower-cased title that a natural AsciiDoc reference uses
     */
    static Set<String> headingForms(String title) {
        var cleaned = ATTRIBUTE_REF.matcher(title).replaceAll("");
        cleaned = LINK_MACRO.matcher(cleaned).replaceAll("");
        cleaned = cleaned.replaceAll("[`*_]", "").strip().toLowerCase(Locale.ROOT);
        var forms = new LinkedHashSet<String>();
        if (!cleaned.isEmpty() && cleaned.chars().anyMatch(Character::isWhitespace)) {
            forms.add(cleaned);
        }
        var slugSource = NON_WORD.matcher(cleaned).replaceAll("");
        if (!slugSource.isEmpty()) {
            var exact = EDGE_HYPHENS.matcher(WHITESPACE.matcher(slugSource).replaceAll("-")).replaceAll("");
            if (!exact.isEmpty()) {
                forms.add(exact);
            }
            var collapsed = EDGE_HYPHENS.matcher(HYPHEN_RUN.matcher(slugSource).replaceAll("-")).replaceAll("");
            if (!collapsed.isEmpty()) {
                forms.add(collapsed);
            }
        }
        var autoId = EDGE_UNDERSCORES.matcher(NON_ALNUM_RUN.matcher(cleaned).replaceAll("_")).replaceAll("");
        if (!autoId.isEmpty()) {
            forms.add("_" + autoId);
            forms.add(autoId);
        }
        return Set.copyOf(forms);
    }

    private record EdgeKey(String from, String to) implements Comparable<EdgeKey> {

        @Override
        public int compareTo(EdgeKey other) {
            return Comparator.comparing(EdgeKey::from).thenComparing(EdgeKey::to).compare(this, other);
        }
    }
}
