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
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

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
    private static final String DROPPED_REFERENCE = ": dropped cross-reference ";
    private static final String TARGET_ESCAPES = "target escapes the repository root";
    private static final String TARGET_MISSING = "target file does not exist";
    private static final Pattern INLINE_CODE = Pattern.compile("(`+)[^`\\n]*?\\1");
    private static final Pattern MARKDOWN_LINK = Pattern.compile("\\[[^\\]]*\\]\\(([^)]*)\\)");
    private static final Pattern ANGLE_REFERENCE = Pattern.compile("<<([^,>]+?)(?:,[^>]*)?>>");
    private static final Pattern MACRO_REFERENCE = Pattern.compile("(xref|link|include)::?([^\\[\\s]+)\\[[^\\]]*\\]");
    private static final Pattern HEADING = Pattern.compile("^\\s*+(?:={1,6}|#{1,6}+)\\s++(\\S.*)$");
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
    private static final Pattern NON_ALNUM_RUN = Pattern.compile("[^a-z0-9]+");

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
     * A component-reference edge supplied by discovery, optionally with the repository path it names.
     *
     * @param fromModule the module that declares the reference
     * @param toModule   the module that owns the target
     * @param detail     the edge detail
     * @param targetPath the repository-relative target path, or {@code null} for a non-path reference
     */
    @Builder
    record StaticEdge(String fromModule, String toModule, @Nullable String detail, @Nullable String targetPath) {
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
     * @return all markdown documents below the root, in a deterministic order; empty when the root is not a directory,
     *         which the resolver reports as {@code NOT_RUN}/{@code ABSENT}, never a ran zero-edge scan
     * @throws ResolverException if the tree cannot be walked
     */
    static Optional<List<Document>> markdownDocuments(Path root, List<DiscoveredModuleFacts> modules)
            throws ResolverException {
        var absoluteRoot = canonicalRoot(root);
        if (!Files.isDirectory(absoluteRoot)) {
            return Optional.empty();
        }
        var files = walkFiles(absoluteRoot, absoluteRoot, false, name -> name.endsWith(MARKDOWN_SUFFIX),
                "the markdown documents cannot be walked");
        var documents = new ArrayList<Document>();
        for (var file : files) {
            moduleForPath(modules, repositoryPath(absoluteRoot, file))
                    .ifPresent(moduleId -> documents.add(document(absoluteRoot, moduleId, file)));
        }
        return Optional.of(List.copyOf(documents));
    }

    /**
     * @param root   the repository root
     * @param module the documentation module
     * @return the documentation documents of that module, in a deterministic order; empty when the module directory
     *         escapes the root or is missing, which the resolver reports as {@code NOT_RUN}/{@code ABSENT}, never a
     *         ran zero-edge scan
     * @throws ResolverException if the tree cannot be walked
     */
    static Optional<List<Document>> documentationDocuments(Path root, DiscoveredModuleFacts module)
            throws ResolverException {
        var absoluteRoot = canonicalRoot(root);
        var directory = absoluteRoot.resolve(module.path()).normalize();
        if (!directory.startsWith(absoluteRoot)) {
            return Optional.empty();
        }
        var confinedDirectory = confined(absoluteRoot, directory);
        if (confinedDirectory.isEmpty() || !Files.isDirectory(confinedDirectory.get())) {
            return Optional.empty();
        }
        var walkedDirectory = confinedDirectory.get();
        var directOnly = ".".equals(module.path());
        var files = walkFiles(walkedDirectory, absoluteRoot, directOnly, CrossRefDocuments::isDocument,
                "the documentation documents cannot be walked");
        var documents = new ArrayList<Document>();
        for (var file : files) {
            documents.add(document(absoluteRoot, module.moduleId(), file));
        }
        return Optional.of(List.copyOf(documents));
    }

    private static List<Path> walkFiles(Path start, Path root, boolean directOnly, Predicate<String> acceptName,
            String failureMessage) throws ResolverException {
        if (directOnly) {
            return listDirectFiles(start, root, acceptName, failureMessage);
        }
        var files = new ArrayList<Path>();
        try {
            Files.walkFileTree(start, new SimpleFileVisitor<>() {

                @Override
                public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                    if (!directory.equals(start)
                            && SKIPPED_DIRECTORIES.contains(directory.getFileName().toString())) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    if (acceptName.test(file.getFileName().toString()) && confinedRegularFile(root, file)) {
                        files.add(file);
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException exception) throws IOException {
                    if (isSkippedPath(start, file)) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    throw exception;
                }
            });
        } catch (IOException e) {
            throw new ResolverException(failureMessage + ": " + e.getMessage(), e);
        }
        files.sort(Comparator.naturalOrder());
        return List.copyOf(files);
    }

    private static List<Path> listDirectFiles(Path start, Path root, Predicate<String> acceptName,
            String failureMessage) throws ResolverException {
        var files = new ArrayList<Path>();
        try (var stream = Files.list(start)) {
            stream.filter(file -> acceptName.test(file.getFileName().toString()) && confinedRegularFile(root, file))
                    .forEach(files::add);
        } catch (IOException | UncheckedIOException e) {
            throw new ResolverException(failureMessage + ": " + e.getMessage(), e);
        }
        files.sort(Comparator.naturalOrder());
        return List.copyOf(files);
    }

    private static boolean isSkippedPath(Path start, Path file) {
        if (!file.startsWith(start) || file.equals(start)) {
            return false;
        }
        for (var segment : start.relativize(file)) {
            if (SKIPPED_DIRECTORIES.contains(segment.toString())) {
                return true;
            }
        }
        return false;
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
     */
    static ResolverExecutionResult resolve(String resolverId, Path root, List<DiscoveredModuleFacts> modules,
            List<Document> documents, List<StaticEdge> staticEdges, List<String> staticNotes) {
        var absoluteRoot = canonicalRoot(root);
        var resolution = new Resolution(absoluteRoot, modules, staticNotes);
        for (var document : documents) {
            var read = BoundedDocumentRead.read(absoluteRoot, document.path());
            if (read instanceof BoundedDocumentRead.Document(var text)) {
                for (var reference : extractReferences(text, document.repositoryPath())) {
                    resolution.resolve(document, reference);
                }
            } else if (read instanceof BoundedDocumentRead.Oversized) {
                resolution.notes.add(DiagnosticText.sanitize(document.repositoryPath() + ":1: skipped: the document"
                        + " exceeds the " + BoundedDocumentRead.MAX_BYTES + "-byte read limit"));
            } else if (read instanceof BoundedDocumentRead.Unreadable(var reason)) {
                resolution.notes.add(DiagnosticText.sanitize(document.repositoryPath()
                        + ":1: unreadable cross-reference source: " + reason));
            }
        }
        for (var edge : staticEdges) {
            if (!edge.fromModule().equals(edge.toModule())
                    && (edge.targetPath() == null || !resolution.droppedAnchorTargets.contains(edge.targetPath()))) {
                addEdge(resolution.edges, edge.fromModule(), edge.toModule(), edge.detail());
            }
        }
        var edges = new ArrayList<RawEdge>();
        resolution.edges.forEach((key, details) -> edges.add(new RawEdge(key.from(), key.to(),
                details.isEmpty() ? null : String.join("; ", details))));
        return ResolverSupport.ran(resolverId, List.copyOf(edges), List.copyOf(resolution.notes));
    }

    /** The state one cross-reference resolution collects. */
    private static final class Resolution {

        private final Path root;
        private final List<DiscoveredModuleFacts> modules;
        private final Map<Path, AnchorRead> anchors = new HashMap<>();
        private final Map<EdgeKey, TreeSet<String>> edges = new TreeMap<>();
        private final List<String> notes;
        private final Set<String> droppedAnchorTargets = new HashSet<>();

        private Resolution(Path root, List<DiscoveredModuleFacts> modules, List<String> staticNotes) {
            this.root = root;
            this.modules = modules;
            notes = new ArrayList<>(staticNotes);
        }

        private void resolve(Document document, Reference reference) {
            var locator = reference.sourceFile() + ":" + reference.line();
            var targetFile = targetFile(document, reference, locator);
            if (targetFile.isPresent()) {
                resolveTarget(document, reference, locator, targetFile.get());
            }
        }

        private Optional<Path> targetFile(Document document, Reference reference, String locator) {
            try {
                return Optional.of(reference.target().isEmpty() ? document.path()
                        : document.path().getParent().resolve(reference.target()).normalize());
            } catch (InvalidPathException _) {
                dropped(locator, reference.token(), "invalid path");
                return Optional.empty();
            }
        }

        private void resolveTarget(Document document, Reference reference, String locator, Path targetFile) {
            var target = confinedTarget(targetFile, reference, locator);
            if (target.isEmpty()) {
                return;
            }
            if (!anchorResolves(target.get(), reference, locator)) {
                return;
            }
            var targetModule = moduleOf(modules, repositoryPath(root, target.get()));
            if (targetModule.isEmpty()) {
                dropped(locator, reference.token(), "no module owns the target");
                return;
            }
            if (targetModule.get().equals(document.moduleId())) {
                dropped(locator, reference.token(), "self-reference");
                return;
            }
            addEdge(edges, document.moduleId(), targetModule.get(), locator + " -> " + reference.token());
        }

        private Optional<Path> confinedTarget(Path targetFile, Reference reference, String locator) {
            if (!targetFile.startsWith(root)) {
                dropped(locator, reference.token(), TARGET_ESCAPES);
                return Optional.empty();
            }
            var confinedTarget = confined(root, targetFile);
            if (confinedTarget.isEmpty()) {
                dropped(locator, reference.token(), Files.exists(targetFile) ? TARGET_ESCAPES : TARGET_MISSING);
                return Optional.empty();
            }
            if (!Files.isRegularFile(confinedTarget.get())) {
                dropped(locator, reference.token(), TARGET_MISSING);
                return Optional.empty();
            }
            return confinedTarget;
        }

        private boolean anchorResolves(Path target, Reference reference, String locator) {
            if (reference.anchor().isEmpty() || !isDocument(target.getFileName().toString())) {
                return true;
            }
            var targetAnchors = anchorsOf(target);
            if (targetAnchors instanceof AnchorRead.Failed(var reason)) {
                droppedAnchorFailure(locator, reference.token(), reason);
                droppedAnchorTargets.add(repositoryPath(root, target));
                return false;
            }
            var foundAnchors = ((AnchorRead.Found) targetAnchors).anchors();
            if (!foundAnchors.contains(reference.anchor().toLowerCase(Locale.ROOT))) {
                dropped(locator, reference.token(), "anchor does not resolve");
                droppedAnchorTargets.add(repositoryPath(root, target));
                return false;
            }
            return true;
        }

        private void dropped(String locator, String token, String reason) {
            notes.add(DiagnosticText.sanitize(locator + DROPPED_REFERENCE + token + " (" + reason + ")"));
        }

        private void droppedAnchorFailure(String locator, String token, String reason) {
            notes.add(DiagnosticText.sanitize(reason + " anchor target" + DROPPED_REFERENCE + locator + " -> " + token));
        }

        private AnchorRead anchorsOf(Path file) {
            return anchors.computeIfAbsent(file, key -> {
                var read = BoundedDocumentRead.read(root, key);
                if (read instanceof BoundedDocumentRead.Document(var text)) {
                    return new AnchorRead.Found(extractAnchors(text, key.getFileName().toString()));
                }
                if (read instanceof BoundedDocumentRead.Oversized) {
                    return new AnchorRead.Failed("oversized");
                }
                return new AnchorRead.Failed("unreadable");
            });
        }
    }

    private sealed interface AnchorRead permits AnchorRead.Found, AnchorRead.Failed {

        record Found(Set<String> anchors) implements AnchorRead {
        }

        record Failed(String reason) implements AnchorRead {
        }
    }

    private static void addEdge(Map<EdgeKey, TreeSet<String>> edges, String from, String to,
            @Nullable String detail) {
        var details = edges.computeIfAbsent(new EdgeKey(from, to), ignored -> new TreeSet<>());
        if (detail != null && !detail.isBlank()) {
            details.add(DiagnosticText.sanitize(detail));
        }
    }

    /**
     * @param modules the discovered modules
     * @param path    the repository-relative target path
     * @return the target module id: the bundle id of a marketplace path (whether or not that bundle is discovered), or
     *         the longest matching discovered module path; empty when no discovered module owns the target
     */
    static Optional<String> moduleOf(List<DiscoveredModuleFacts> modules, String path) {
        var normalized = stripLeadingDotSlash(path);
        if (normalized.startsWith(MARKETPLACE_PREFIX)) {
            var rest = normalized.substring(MARKETPLACE_PREFIX.length());
            var bundle = rest.split("/", 2)[0];
            if (!bundle.isEmpty()) {
                // A root module (".") owns repository paths in general, but never an undiscovered bundle's id:
                // the bundle id is returned instead so the merge drops the unknown module with its note.
                return Optional.of(moduleForPath(modules, MARKETPLACE_PREFIX + bundle, false).orElse(bundle));
            }
        }
        return moduleForPath(modules, normalized);
    }

    private static Optional<String> moduleForPath(List<DiscoveredModuleFacts> modules, String repositoryPath) {
        return moduleForPath(modules, repositoryPath, true);
    }

    private static Optional<String> moduleForPath(List<DiscoveredModuleFacts> modules, String repositoryPath,
            boolean includeRoot) {
        var normalized = stripLeadingDotSlash(repositoryPath);
        DiscoveredModuleFacts best = null;
        var bestLength = -1;
        for (var module : modules) {
            var modulePath = module.path();
            if ((!includeRoot && ".".equals(modulePath)) || !matchesModule(modulePath, normalized)) {
                continue;
            }
            var length = ".".equals(modulePath) ? 0 : modulePath.length();
            if (precedes(module, best, length, bestLength)) {
                best = module;
                bestLength = length;
            }
        }
        return Optional.ofNullable(best).map(DiscoveredModuleFacts::moduleId);
    }

    private static boolean precedes(DiscoveredModuleFacts module, @Nullable DiscoveredModuleFacts best, int length,
            int bestLength) {
        return best == null || length > bestLength
                || length == bestLength && module.moduleId().compareTo(best.moduleId()) < 0;
    }

    private static boolean matchesModule(String modulePath, String normalized) {
        return ".".equals(modulePath) || normalized.equals(modulePath) || normalized.startsWith(modulePath + "/");
    }

    private static String stripLeadingDotSlash(String path) {
        var normalized = path;
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        return normalized;
    }

    private static List<Reference> extractReferences(String text, String sourceFile) {
        var references = new ArrayList<Reference>();
        var seen = new LinkedHashSet<String>();
        var fences = new FenceTracker(sourceFile);
        var lines = text.split("\\R", -1);
        for (int index = 0; index < lines.length; index++) {
            var rawLine = lines[index];
            if (fences.toggled(rawLine.strip(), rawLine) || fences.inside()) {
                continue;
            }
            extractLine(INLINE_CODE.matcher(rawLine).replaceAll(""), index + 1, sourceFile, references, seen);
        }
        return List.copyOf(references);
    }

    private static void extractLine(String line, int lineNumber, String sourceFile, List<Reference> references,
            Set<String> seen) {
        for (Matcher match = ANGLE_REFERENCE.matcher(line); match.find(); ) {
            var token = match.group(1).strip();
            addReference(references, seen, sourceFile, lineNumber, token,
                    !hasSuffix(token) && !token.contains("/"));
        }
        for (Matcher match = MACRO_REFERENCE.matcher(line); match.find(); ) {
            var token = match.group(2).strip();
            if (!isExternal(token)) {
                addReference(references, seen, sourceFile, lineNumber, token,
                        "xref".equals(match.group(1)) && isAnchorOnlyXref(token));
            }
        }
        for (Matcher match = MARKDOWN_LINK.matcher(line); match.find(); ) {
            var token = markdownDestination(match.group(1));
            if (!token.isEmpty() && !isExternal(token)) {
                addReference(references, seen, sourceFile, lineNumber, token, false);
            }
        }
    }

    private static String markdownDestination(String raw) {
        var content = raw.strip();
        if (content.isEmpty()) {
            return "";
        }
        if (content.startsWith("<")) {
            var close = content.indexOf('>');
            return close > 1 ? content.substring(1, close).strip() : "";
        }
        var end = 0;
        while (end < content.length() && !Character.isWhitespace(content.charAt(end))) {
            end++;
        }
        return content.substring(0, end);
    }

    private static boolean isAnchorOnlyXref(String token) {
        return !token.isEmpty() && token.indexOf('#') < 0 && !hasSuffix(token) && !token.contains("/");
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
            var query = target.indexOf('?');
            if (query >= 0) {
                target = target.substring(0, query).strip();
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

    /**
     * @param text     a document's text
     * @param fileName the document file name, whose suffix selects the fence dialect
     * @return every explicit anchor and every heading anchor form the document declares outside code blocks
     */
    static Set<String> extractAnchors(String text, String fileName) {
        var anchors = new LinkedHashSet<String>();
        var fences = new FenceTracker(fileName);
        for (var rawLine : text.split("\\R", -1)) {
            if (fences.toggled(rawLine.strip(), rawLine) || fences.inside()) {
                continue;
            }
            addAll(anchors, EXPLICIT_BLOCK.matcher(rawLine));
            addAll(anchors, EXPLICIT_HASH.matcher(rawLine));
            addAll(anchors, EXPLICIT_ANCHOR.matcher(rawLine));
            addAll(anchors, EXPLICIT_ID.matcher(rawLine));
            addAll(anchors, EXPLICIT_BRACE.matcher(rawLine));
            addAll(anchors, EXPLICIT_HTML.matcher(rawLine));
            var heading = HEADING.matcher(rawLine);
            if (heading.matches()) {
                var title = CLOSING_HASHES.matcher(heading.group(1)).replaceFirst("").strip();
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
        cleaned = cleaned.replaceAll("[`*]", "").strip().toLowerCase(Locale.ROOT);
        var forms = new LinkedHashSet<String>();
        addHeadingForms(forms, cleaned);
        var withoutUnderscore = cleaned.replace("_", "");
        if (!withoutUnderscore.equals(cleaned)) {
            addHeadingForms(forms, withoutUnderscore);
        }
        return Set.copyOf(forms);
    }

    private static void addHeadingForms(Set<String> forms, String cleaned) {
        if (!cleaned.isEmpty() && cleaned.chars().anyMatch(Character::isWhitespace)) {
            forms.add(cleaned);
        }
        var slugSource = NON_WORD.matcher(cleaned).replaceAll("");
        if (!slugSource.isEmpty()) {
            var exact = stripEdges(WHITESPACE.matcher(slugSource).replaceAll("-"), "-");
            if (!exact.isEmpty()) {
                forms.add(exact);
            }
            var collapsed = stripEdges(HYPHEN_RUN.matcher(slugSource).replaceAll("-"), "-");
            if (!collapsed.isEmpty()) {
                forms.add(collapsed);
            }
        }
        var autoId = stripEdges(NON_ALNUM_RUN.matcher(cleaned).replaceAll("_"), "_");
        if (!autoId.isEmpty()) {
            forms.add("_" + autoId);
            forms.add(autoId);
        }
    }

    private static String stripEdges(String text, String edge) {
        var start = 0;
        var end = text.length();
        while (start < end && text.startsWith(edge, start)) {
            start += edge.length();
        }
        while (end > start && text.startsWith(edge, end - edge.length())) {
            end -= edge.length();
        }
        return text.substring(start, end);
    }

    /**
     * Tracks the fenced code block of one document: Markdown uses backtick or tilde fences of three or more characters
     * (a line of dashes is a thematic break, not a fence), while AsciiDoc uses four or more dashes or dots, or a
     * backtick fence. Only the matching character and at least the opening length closes the block.
     */
    private static final class FenceTracker {

        private final boolean markdown;
        private char marker;
        private int length;
        private boolean open;

        private FenceTracker(String fileName) {
            markdown = fileName.endsWith(MARKDOWN_SUFFIX);
        }

        private boolean inside() {
            return open;
        }

        private boolean toggled(String stripped, String rawLine) {
            if (open) {
                if (closes(stripped, rawLine)) {
                    open = false;
                    marker = 0;
                    length = 0;
                    return true;
                }
                return false;
            }
            if (opens(stripped, rawLine)) {
                open = true;
                return true;
            }
            return false;
        }

        private boolean opens(String stripped, String rawLine) {
            return markdown ? opensMarkdown(rawLine) : opensAsciiDoc(stripped);
        }

        private boolean opensMarkdown(String rawLine) {
            var indent = leadingSpaces(rawLine);
            if (indent > 3) {
                return false;
            }
            var content = rawLine.substring(indent);
            if (content.isEmpty()) {
                return false;
            }
            var candidate = content.charAt(0);
            if (candidate != '`' && candidate != '~') {
                return false;
            }
            var run = runLength(content, candidate);
            if (run < 3 || (candidate == '`' && content.indexOf('`', run) >= 0)) {
                return false;
            }
            return open(candidate, run);
        }

        private boolean opensAsciiDoc(String stripped) {
            if (stripped.isEmpty()) {
                return false;
            }
            var candidate = stripped.charAt(0);
            var run = runLength(stripped, candidate);
            if (run != stripped.length()) {
                return false;
            }
            if (candidate == '`') {
                return run >= 3 && open(candidate, run);
            }
            return (candidate == '-' || candidate == '.') && run >= 4 && open(candidate, run);
        }

        private boolean open(char candidate, int run) {
            marker = candidate;
            length = run;
            return true;
        }

        private boolean closes(String stripped, String rawLine) {
            if (markdown) {
                var indent = leadingSpaces(rawLine);
                if (indent > 3) {
                    return false;
                }
                var content = rawLine.substring(indent);
                if (content.isEmpty() || content.charAt(0) != marker) {
                    return false;
                }
                var run = runLength(content, marker);
                return run >= length && content.substring(run).isBlank();
            }
            return !stripped.isEmpty() && stripped.charAt(0) == marker
                    && runLength(stripped, marker) == stripped.length() && stripped.length() >= length;
        }

        private static int leadingSpaces(String line) {
            var count = 0;
            while (count < line.length() && line.charAt(count) == ' ' && count <= 3) {
                count++;
            }
            return count;
        }

        private static int runLength(String text, char character) {
            var run = 0;
            while (run < text.length() && text.charAt(run) == character) {
                run++;
            }
            return run;
        }
    }

    private record EdgeKey(String from, String to) implements Comparable<EdgeKey> {

        @Override
        public int compareTo(EdgeKey other) {
            return Comparator.comparing(EdgeKey::from).thenComparing(EdgeKey::to).compare(this, other);
        }
    }
}
