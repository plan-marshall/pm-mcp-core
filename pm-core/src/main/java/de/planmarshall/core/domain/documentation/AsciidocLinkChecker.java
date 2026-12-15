/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain.documentation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.domain.documentation.DocumentFinding.Severity;
import de.planmarshall.core.domain.documentation.DocumentVerbOutcome.Findings;
import de.planmarshall.core.store.ConfinementOutcome.Confined;
import de.planmarshall.core.store.PathConfinement;
import de.planmarshall.core.store.WorkspaceRoots;

/**
 * The compiled, line-based {@code asciidoc.verify-links} checker (Domain Extensions § Documentation Domain Verbs): it
 * reports an {@code xref:} or {@code <<id>>} target whose document does not exist or whose anchor is not defined there,
 * a {@code link:}, {@code image::} or {@code include::} target that does not exist inside the project root, and an
 * attribute reference the document neither defines nor receives as a built-in attribute. External {@code http} and
 * {@code https} targets are never fetched.
 * <p>
 * Defined attributes are expanded in target paths and an image target honours the document's {@code imagesdir}; a bare
 * local {@code xref:} id is an anchor reference, and an include directive is checked even inside a listing block as
 * Asciidoctor processes includes before block parsing. Every target path is confined through the existing
 * {@link PathConfinement}, never through a path check of this class. The checker starts no process and changes no file.
 *
 * @since 0.1
 */
@UtilityClass
public final class AsciidocLinkChecker {

    static final String RULE_XREF = "asciidoc.xref";
    static final String RULE_ANCHOR = "asciidoc.anchor";
    static final String RULE_TARGET = "asciidoc.target";
    static final String RULE_ATTRIBUTE = "asciidoc.attribute";
    private static final String RULE_UNREADABLE = "asciidoc.unreadable";
    private static final String ANCHOR_PREFIX = "anchor '";

    private static final Pattern XREF = Pattern.compile("xref:([^\\[\\n]+?)\\[[^\\]]*\\]");
    private static final Pattern ANGLE = Pattern.compile("<<([^,>]+?)(?:,([^>]*))?>>");
    private static final Pattern LINK = Pattern.compile("(?<!\\w)link:([^\\[\\n]+?)\\[[^\\]]*\\]");
    private static final Pattern IMAGE = Pattern.compile("image::?([^\\[\\n]+?)\\[[^\\]]*\\]");
    private static final Pattern INCLUDE = Pattern.compile("(?<!\\\\)include::([^\\[\\n]+?)\\[[^\\]]*\\]");
    private static final Pattern ATTRIBUTE_REFERENCE = Pattern.compile("(?<!\\\\)\\{(\\w[\\w.-]*)\\}");
    private static final Pattern EXPLICIT_HASH = Pattern.compile("\\[#([^\\]\\s]+)");
    private static final Pattern EXPLICIT_BLOCK = Pattern.compile("\\[\\[([^\\[\\],\\s]+)");
    private static final Pattern EXPLICIT_ANCHOR_MACRO = Pattern.compile("anchor:([^\\[\\s]+)\\[");
    private static final Pattern HEADING = Pattern.compile("^={1,6}\\s+(\\S.*)$");
    private static final Pattern HTML_TAG = Pattern.compile("<[^>]+>");
    private static final Pattern NON_SECTION_ID = Pattern.compile("[^\\p{L}\\p{N}_\\-\\s]");

    /**
     * The intrinsic attributes Asciidoctor defines (Asciidoctor Document Attributes Reference); the compiled checker
     * adds no Asciidoctor dependency and starts no process, so the list is maintained here.
     */
    private static final Set<String> BUILT_IN_ATTRIBUTES = Set.of(
            "docname", "docfile", "docdir", "docdate", "doctime", "docdatetime", "docauthor", "author", "authors",
            "docyear", "doctitle", "localdate", "localtime", "localdatetime", "localyear", "basebackend",
            "docfilesuffix", "outfilesuffix", "filetype", "email", "lang", "backend", "doctype", "safe-mode-name",
            "asciidoctor-version", "asciidoctor", "sectnums", "toc", "toclevels", "nofooter", "sectids",
            "source-highlighter", "compat-mode", "attribute-missing", "attribute-undefined", "empty", "sp", "nbsp",
            "zwsp", "wj", "apos", "quot", "lsquo", "rsquo", "ldquo", "rdquo", "ellipsis", "mdash", "ndash", "copy",
            "reg", "trade", "plus", "brvbar", "vbar", "amp", "lt", "gt", "startsb", "endsb", "caret", "asterisk",
            "tilde", "backslash", "backtick", "two-colons", "two-semicolons", "cpp", "cpp-version");

    private static final Set<String> EXTERNAL_PREFIXES = Set.of("http://", "https://", "mailto:", "ftp://", "ftps://",
            "//");

    @Builder
    private record Scan(WorkspaceRoots roots, Path document, String file, AnchorCache anchors,
    Map<String, String> defined, List<DocumentFinding> findings) {

        private Scan {
            Objects.requireNonNull(roots, "roots");
            Objects.requireNonNull(document, "document");
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(anchors, "anchors");
            Objects.requireNonNull(defined, "defined");
            Objects.requireNonNull(findings, "findings");
        }
    }

    private record AttributeEntry(String name, String value, boolean unset) {
    }

    /**
     * Checks one AsciiDoc document.
     *
     * @param roots    the enrolled project root and its live linked worktrees, against which every target path is
     *                 confined
     * @param document the document to check
     * @return the findings, or a findings outcome with an unreadable-document finding where the document cannot be read
     * @throws NullPointerException if an argument is {@code null}
     */
    public static DocumentVerbOutcome check(WorkspaceRoots roots, Path document) {
        var root = roots.enrolledRoot().toAbsolutePath().normalize();
        var source = document.toAbsolutePath().normalize();
        var file = displayPath(root, source);
        String text;
        try {
            text = Files.readString(source, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return new Findings(List.of(new DocumentFinding(file, null, Severity.ERROR, RULE_UNREADABLE,
                    "cannot read the document: " + e.getMessage())));
        }
        var scan = new Scan(roots, source, file, new AnchorCache(), new LinkedHashMap<>(), new ArrayList<>());
        var lines = text.split("\\R", -1);
        var blocks = new BlockTracker();
        for (int index = 0; index < lines.length; index++) {
            var raw = lines[index];
            var stripped = raw.strip();
            var toggled = blocks.toggled(stripped);
            var commentLine = stripped.startsWith("//");
            var attribute = !blocks.inside() && !toggled && !commentLine ? parseAttribute(stripped)
                    : Optional.<AttributeEntry>empty();
            attribute.ifPresent(entry -> applyAttribute(scan, entry));
            var line = index + 1;
            if (!toggled && !blocks.inside() && !commentLine && attribute.isEmpty()) {
                checkLine(scan, line, raw);
            }
            if (!blocks.commentBlock() && !commentLine && !stripped.startsWith("\\")) {
                checkInclude(scan, line, raw);
            }
        }
        return new Findings(List.copyOf(scan.findings()));
    }

    private static Optional<AttributeEntry> parseAttribute(String stripped) {
        if (!stripped.startsWith(":")) {
            return Optional.empty();
        }
        var second = stripped.indexOf(':', 1);
        if (second < 0) {
            return Optional.empty();
        }
        var rawName = stripped.substring(1, second);
        var unset = rawName.startsWith("!") || rawName.endsWith("!");
        var name = rawName.startsWith("!") ? rawName.substring(1) : rawName;
        if (name.endsWith("!")) {
            name = name.substring(0, name.length() - 1);
        }
        if (!isAttributeName(name)) {
            return Optional.empty();
        }
        return Optional.of(new AttributeEntry(name, stripped.substring(second + 1).strip(), unset));
    }

    private static boolean isAttributeName(String name) {
        if (name.isEmpty() || !isWordCharacter(name.charAt(0))) {
            return false;
        }
        for (int index = 1; index < name.length(); index++) {
            var character = name.charAt(index);
            if (!isWordCharacter(character) && character != '.' && character != '-') {
                return false;
            }
        }
        return true;
    }

    private static boolean isWordCharacter(char character) {
        return Character.isLetterOrDigit(character) || character == '_';
    }

    private static void applyAttribute(Scan scan, AttributeEntry entry) {
        if (entry.unset()) {
            scan.defined().remove(entry.name());
        } else {
            scan.defined().put(entry.name(), entry.value());
        }
    }

    private static void checkLine(Scan scan, int line, String raw) {
        checkXrefs(scan, line, raw);
        checkAngleReferences(scan, line, raw);
        checkTargetMacros(scan, line, raw);
        checkAttributes(scan, line, raw);
    }

    private static void checkXrefs(Scan scan, int line, String raw) {
        for (Matcher match = XREF.matcher(raw); match.find(); ) {
            var token = expandAttributes(scan.defined(), match.group(1).strip());
            if (!token.isEmpty() && !isExternal(token)) {
                checkTargetReference(scan, line, token);
            }
        }
    }

    private static void checkTargetReference(Scan scan, int line, String token) {
        var hash = token.indexOf('#');
        if (hash < 0 && !token.contains(".") && !token.contains("/")) {
            checkSameDocumentAnchor(scan, line, token);
            return;
        }
        var targetDocument = hash < 0 ? token : token.substring(0, hash).strip();
        var anchor = hash < 0 ? "" : token.substring(hash + 1).strip();
        if (targetDocument.isEmpty()) {
            if (!scan.anchors().of(scan, scan.document()).contains(anchor)) {
                scan.findings().add(new DocumentFinding(scan.file(), line, Severity.ERROR, RULE_ANCHOR,
                        ANCHOR_PREFIX + anchor + "' is not defined in this document"));
            }
            return;
        }
        if (targetDocument.contains("{")) {
            return;
        }
        var resolved = resolve(scan, targetDocument);
        if (resolved.isEmpty() || !Files.isRegularFile(resolved.get())) {
            scan.findings().add(new DocumentFinding(scan.file(), line, Severity.ERROR, RULE_XREF,
                    "xref target document '" + token + "' does not exist"));
            return;
        }
        if (!anchor.isEmpty() && !scan.anchors().of(scan, resolved.get()).contains(anchor)) {
            scan.findings().add(new DocumentFinding(scan.file(), line, Severity.ERROR, RULE_ANCHOR,
                    ANCHOR_PREFIX + anchor + "' is not defined in '" + targetDocument + "'"));
        }
    }

    private static void checkAngleReferences(Scan scan, int line, String raw) {
        for (Matcher match = ANGLE.matcher(raw); match.find(); ) {
            var token = expandAttributes(scan.defined(), match.group(1).strip());
            if (token.isEmpty() || isExternal(token)) {
                continue;
            }
            var labeled = match.group(2) != null;
            var hash = token.indexOf('#');
            if (hash == 0) {
                checkSameDocumentAnchor(scan, line, token.substring(1).strip());
            } else if (hash > 0 || !labeled && (token.contains(".adoc") || token.contains("/"))) {
                checkTargetReference(scan, line, token);
            } else {
                checkSameDocumentAnchor(scan, line, token);
            }
        }
    }

    private static void checkSameDocumentAnchor(Scan scan, int line, String anchor) {
        if (!scan.anchors().of(scan, scan.document()).contains(anchor)) {
            scan.findings().add(new DocumentFinding(scan.file(), line, Severity.ERROR, RULE_ANCHOR,
                    ANCHOR_PREFIX + anchor + "' is not defined in this document"));
        }
    }

    private static void checkTargetMacros(Scan scan, int line, String raw) {
        checkTargets(scan, line, raw, LINK, "link");
        checkTargets(scan, line, raw, IMAGE, "image");
    }

    private static void checkInclude(Scan scan, int line, String raw) {
        checkTargets(scan, line, raw, INCLUDE, "include");
    }

    private static void checkTargets(Scan scan, int line, String raw, Pattern pattern, String kind) {
        for (Matcher match = pattern.matcher(raw); match.find(); ) {
            var token = expandAttributes(scan.defined(), match.group(1).strip());
            if (token.isEmpty() || isExternal(token) || token.startsWith("#") || token.contains("{")) {
                continue;
            }
            var path = stripTargetSuffix(token);
            if ("image".equals(kind)) {
                path = withImagesDirectory(scan.defined(), path);
            }
            var resolved = resolve(scan, path);
            if (resolved.isEmpty() || !Files.exists(resolved.get())) {
                scan.findings().add(new DocumentFinding(scan.file(), line, Severity.ERROR, RULE_TARGET,
                        kind + " target '" + token + "' does not exist inside the project root"));
            }
        }
    }

    private static String withImagesDirectory(Map<String, String> defined, String path) {
        var imagesdir = defined.get("imagesdir");
        if (imagesdir == null || imagesdir.isBlank() || path.startsWith("/")) {
            return path;
        }
        var directory = imagesdir.strip();
        while (directory.endsWith("/")) {
            directory = directory.substring(0, directory.length() - 1);
        }
        return directory + "/" + path;
    }

    private static String expandAttributes(Map<String, String> defined, String token) {
        var matcher = ATTRIBUTE_REFERENCE.matcher(token);
        var expanded = new StringBuilder();
        var last = 0;
        while (matcher.find()) {
            var name = matcher.group(1);
            var value = defined.get(name);
            if (value != null) {
                expanded.append(token, last, matcher.start()).append(value);
                last = matcher.end();
            }
        }
        if (last == 0) {
            return token;
        }
        expanded.append(token, last, token.length());
        return expanded.toString();
    }

    private static void checkAttributes(Scan scan, int line, String raw) {
        var seen = new LinkedHashSet<String>();
        for (Matcher match = ATTRIBUTE_REFERENCE.matcher(raw); match.find(); ) {
            var name = match.group(1);
            if (scan.defined().containsKey(name) || BUILT_IN_ATTRIBUTES.contains(name) || !seen.add(name)) {
                continue;
            }
            scan.findings().add(new DocumentFinding(scan.file(), line, Severity.WARNING, RULE_ATTRIBUTE,
                    "attribute reference '" + name + "' is neither defined nor a built-in attribute"));
        }
    }

    private static String displayPath(Path root, Path document) {
        return document.startsWith(root) ? root.relativize(document).toString().replace('\\', '/')
                : document.toString();
    }

    private static Optional<Path> resolve(Scan scan, String target) {
        try {
            var candidate = scan.document().getParent().resolve(target);
            var outcome = PathConfinement.confine(scan.roots(), candidate.toString());
            return outcome instanceof Confined(var path) ? Optional.of(path) : Optional.empty();
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
    }

    private static String stripTargetSuffix(String token) {
        var end = token.length();
        var hash = token.indexOf('#');
        if (hash >= 0) {
            end = hash;
        }
        var query = token.indexOf('?');
        if (query >= 0 && query < end) {
            end = query;
        }
        return token.substring(0, end).strip();
    }

    private static boolean isExternal(String token) {
        var lowered = token.strip().toLowerCase(Locale.ROOT);
        return EXTERNAL_PREFIXES.stream().anyMatch(lowered::startsWith);
    }

    /** Reads and caches the anchors one document defines. */
    private static final class AnchorCache {

        private final Map<Path, Set<String>> anchors = new HashMap<>();

        private Set<String> of(Scan scan, Path target) {
            return anchors.computeIfAbsent(target, ignored -> read(scan, target));
        }

        private Set<String> read(Scan scan, Path target) {
            var confined = resolve(scan, target.toString());
            if (confined.isEmpty()) {
                return Set.of();
            }
            try {
                return extractAnchors(Files.readString(confined.get(), StandardCharsets.UTF_8));
            } catch (IOException _) {
                return Set.of();
            }
        }
    }

    static Set<String> extractAnchors(String text) {
        var anchors = new LinkedHashSet<String>();
        var blocks = new BlockTracker();
        for (var raw : text.split("\\R", -1)) {
            var stripped = raw.strip();
            var toggled = blocks.toggled(stripped);
            if (!toggled && !blocks.inside() && !stripped.startsWith("//")) {
                addMatches(anchors, EXPLICIT_HASH.matcher(raw));
                addMatches(anchors, EXPLICIT_BLOCK.matcher(raw));
                addMatches(anchors, EXPLICIT_ANCHOR_MACRO.matcher(raw));
                var heading = HEADING.matcher(stripped);
                if (heading.matches()) {
                    var title = heading.group(1).strip();
                    anchors.add(title);
                    anchors.add(title.toLowerCase(Locale.ROOT));
                    anchors.add(sectionId(title));
                }
            }
        }
        return Set.copyOf(anchors);
    }

    private static void addMatches(Set<String> anchors, Matcher matcher) {
        while (matcher.find()) {
            var id = matcher.group(1).strip();
            if (!id.isEmpty()) {
                anchors.add(id);
            }
        }
    }

    static String sectionId(String title) {
        var cleaned = HTML_TAG.matcher(title.strip()).replaceAll("").toLowerCase(Locale.ROOT);
        cleaned = NON_SECTION_ID.matcher(cleaned).replaceAll("").strip();
        return "_" + cleaned.replaceAll("\\s+", "_");
    }

    /** Tracks a literal, listing, passthrough or comment block whose lines are not scanned as macros. */
    private static final class BlockTracker {

        private char marker;
        private int length;
        private boolean open;

        private boolean inside() {
            return open;
        }

        private boolean commentBlock() {
            return open && marker == '/';
        }

        private boolean toggled(String stripped) {
            if (open) {
                if (!stripped.isEmpty() && stripped.charAt(0) == marker
                        && runLength(stripped, marker) == stripped.length() && stripped.length() == length) {
                    open = false;
                    marker = 0;
                    length = 0;
                    return true;
                }
                return false;
            }
            if (stripped.isEmpty()) {
                return false;
            }
            var candidate = stripped.charAt(0);
            var run = runLength(stripped, candidate);
            if (run != stripped.length() || run < 4
                    || candidate != '-' && candidate != '.' && candidate != '+' && candidate != '/') {
                return false;
            }
            marker = candidate;
            length = run;
            open = true;
            return true;
        }

        private static int runLength(String text, char character) {
            var run = 0;
            while (run < text.length() && text.charAt(run) == character) {
                run++;
            }
            return run;
        }
    }
}
