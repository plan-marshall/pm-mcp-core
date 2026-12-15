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
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
 * Every target path is confined through the existing {@link PathConfinement}, never through a path check of this
 * class. The checker starts no process and changes no file.
 *
 * @since 0.1
 */
@UtilityClass
public final class AsciidocLinkChecker {

    static final String RULE_XREF = "asciidoc.xref";
    static final String RULE_ANCHOR = "asciidoc.anchor";
    static final String RULE_TARGET = "asciidoc.target";
    static final String RULE_ATTRIBUTE = "asciidoc.attribute";
    private static final String ANCHOR_PREFIX = "anchor '";

    private static final Pattern ATTRIBUTE_DEFINITION = Pattern.compile("^:!?(\\w[\\w.-]*)!?:");
    private static final Pattern XREF = Pattern.compile("xref:([^\\[\\n]+?)\\[[^\\]]*\\]");
    private static final Pattern ANGLE = Pattern.compile("<<([^,>]+?)(?:,[^>]*)?>>");
    private static final Pattern LINK = Pattern.compile("(?<!\\w)link:([^\\[\\n]+?)\\[[^\\]]*\\]");
    private static final Pattern IMAGE = Pattern.compile("image::?([^\\[\\n]+?)\\[[^\\]]*\\]");
    private static final Pattern INCLUDE = Pattern.compile("include::([^\\[\\n]+?)\\[[^\\]]*\\]");
    private static final Pattern ATTRIBUTE_REFERENCE = Pattern.compile("(?<!\\\\)\\{(\\w[\\w.-]*)\\}");
    private static final Pattern EXPLICIT_HASH = Pattern.compile("\\[#([^\\]\\s]+)");
    private static final Pattern EXPLICIT_BLOCK = Pattern.compile("\\[\\[([^\\[\\],\\s]+)");
    private static final Pattern EXPLICIT_ANCHOR_MACRO = Pattern.compile("anchor:([^\\[\\s]+)\\[");
    private static final Pattern HEADING = Pattern.compile("^={1,6}\\s+(\\S.*)$");
    private static final Pattern HTML_TAG = Pattern.compile("<[^>]+>");
    private static final Pattern NON_SECTION_ID = Pattern.compile("[^\\p{L}\\p{N}_\\-\\s]");

    private static final Set<String> BUILT_IN_ATTRIBUTES = Set.of(
            "docname", "docfile", "docdir", "docdate", "doctime", "docdatetime", "docauthor", "author", "authors",
            "email", "lang", "backend", "doctype", "safe-mode-name", "asciidoctor-version", "asciidoctor", "sectnums",
            "toc", "toclevels", "nofooter", "sectids", "source-highlighter", "compat-mode", "attribute-missing",
            "attribute-undefined", "empty", "sp", "nbsp", "zwsp", "wj", "apos", "quot", "lsquo", "rsquo", "ldquo",
            "rdquo", "ellipsis", "mdash", "ndash", "copy", "reg", "trade", "plus", "brvbar", "vbar", "amp", "lt", "gt",
            "startsb", "endsb", "caret", "asterisk", "tilde", "backslash", "backtick", "two-colons", "two-semicolons",
            "cpp", "cpp-version");

    private static final Set<String> EXTERNAL_PREFIXES = Set.of("http://", "https://", "mailto:", "ftp://", "ftps://",
            "//");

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
        var file = displayPath(root, document);
        String text;
        try {
            text = Files.readString(document, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return new Findings(List.of(new DocumentFinding(file, null, Severity.ERROR, "asciidoc.unreadable",
                    "cannot read the document: " + e.getMessage())));
        }
        var lines = text.split("\\R", -1);
        var defined = definedAttributes(lines);
        var anchors = new AnchorCache();
        var findings = new ArrayList<DocumentFinding>();
        var blocks = new BlockTracker();
        for (int index = 0; index < lines.length; index++) {
            var raw = lines[index];
            var stripped = raw.strip();
            var toggled = blocks.toggled(stripped);
            if (!toggled && !blocks.inside() && !stripped.startsWith("//")
                    && !ATTRIBUTE_DEFINITION.matcher(stripped).find()) {
                var line = index + 1;
                checkXrefs(roots, document, file, line, raw, anchors, findings);
                checkAngleReferences(roots, document, file, line, raw, anchors, findings);
                checkTargetMacros(roots, document, new Position(file, line), raw, findings);
                checkAttributes(file, line, raw, defined, findings);
            }
        }
        return new Findings(List.copyOf(findings));
    }

    private static void checkXrefs(WorkspaceRoots roots, Path document, String file, int line, String raw,
            AnchorCache anchors, List<DocumentFinding> findings) {
        for (Matcher match = XREF.matcher(raw); match.find(); ) {
            var token = match.group(1).strip();
            if (token.isEmpty() || isExternal(token) || token.contains("{")) {
                continue;
            }
            checkTargetReference(roots, document, file, line, token, anchors, findings);
        }
    }

    private static void checkTargetReference(WorkspaceRoots roots, Path document, String file, int line, String token,
            AnchorCache anchors, List<DocumentFinding> findings) {
        var hash = token.indexOf('#');
        var targetDocument = hash < 0 ? token : token.substring(0, hash).strip();
        var anchor = hash < 0 ? "" : token.substring(hash + 1).strip();
        if (targetDocument.isEmpty()) {
            if (!anchors.of(roots, document, document).contains(anchor)) {
                findings.add(new DocumentFinding(file, line, Severity.ERROR, RULE_ANCHOR,
                        ANCHOR_PREFIX + anchor + "' is not defined in this document"));
            }
            return;
        }
        var resolved = resolve(roots, document, targetDocument);
        if (resolved.isEmpty() || !Files.isRegularFile(resolved.get())) {
            findings.add(new DocumentFinding(file, line, Severity.ERROR, RULE_XREF,
                    "xref target document '" + token + "' does not exist"));
            return;
        }
        if (!anchor.isEmpty() && !anchors.of(roots, document, resolved.get()).contains(anchor)) {
            findings.add(new DocumentFinding(file, line, Severity.ERROR, RULE_ANCHOR,
                    ANCHOR_PREFIX + anchor + "' is not defined in '" + targetDocument + "'"));
        }
    }

    private static void checkAngleReferences(WorkspaceRoots roots, Path document, String file, int line, String raw,
            AnchorCache anchors, List<DocumentFinding> findings) {
        for (Matcher match = ANGLE.matcher(raw); match.find(); ) {
            var token = match.group(1).strip();
            if (token.isEmpty() || isExternal(token) || token.contains("{")) {
                continue;
            }
            var hash = token.indexOf('#');
            if (hash == 0) {
                checkSameDocumentAnchor(roots, document, file, line, token.substring(1).strip(), anchors, findings);
            } else if (hash > 0) {
                checkTargetReference(roots, document, file, line, token, anchors, findings);
            } else if (token.contains(".adoc") || token.contains("/")) {
                checkTargetReference(roots, document, file, line, token, anchors, findings);
            } else {
                checkSameDocumentAnchor(roots, document, file, line, token, anchors, findings);
            }
        }
    }

    private static void checkSameDocumentAnchor(WorkspaceRoots roots, Path document, String file, int line,
            String anchor, AnchorCache anchors, List<DocumentFinding> findings) {
        if (!anchors.of(roots, document, document).contains(anchor)) {
            findings.add(new DocumentFinding(file, line, Severity.ERROR, RULE_ANCHOR,
                    ANCHOR_PREFIX + anchor + "' is not defined in this document"));
        }
    }

    private record Position(String file, int line) {
    }

    private static void checkTargetMacros(WorkspaceRoots roots, Path document, Position position, String raw,
            List<DocumentFinding> findings) {
        checkTargets(roots, document, position, raw, LINK, "link", findings);
        checkTargets(roots, document, position, raw, IMAGE, "image", findings);
        checkTargets(roots, document, position, raw, INCLUDE, "include", findings);
    }

    private static void checkTargets(WorkspaceRoots roots, Path document, Position position, String raw,
            Pattern pattern, String kind, List<DocumentFinding> findings) {
        for (Matcher match = pattern.matcher(raw); match.find(); ) {
            var token = match.group(1).strip();
            if (!token.isEmpty() && !isExternal(token) && !token.startsWith("#") && !token.contains("{")) {
                var path = stripTargetSuffix(token);
                var resolved = resolve(roots, document, path);
                if (resolved.isEmpty() || !Files.exists(resolved.get())) {
                    findings.add(new DocumentFinding(position.file(), position.line(), Severity.ERROR, RULE_TARGET,
                            kind + " target '" + token + "' does not exist inside the project root"));
                }
            }
        }
    }

    private static void checkAttributes(String file, int line, String raw, Set<String> defined,
            List<DocumentFinding> findings) {
        var seen = new LinkedHashSet<String>();
        for (Matcher match = ATTRIBUTE_REFERENCE.matcher(raw); match.find(); ) {
            var name = match.group(1);
            if (defined.contains(name) || BUILT_IN_ATTRIBUTES.contains(name) || !seen.add(name)) {
                continue;
            }
            findings.add(new DocumentFinding(file, line, Severity.WARNING, RULE_ATTRIBUTE,
                    "attribute reference '" + name + "' is neither defined nor a built-in attribute"));
        }
    }

    private static Set<String> definedAttributes(String[] lines) {
        var defined = new LinkedHashSet<String>();
        var blocks = new BlockTracker();
        for (var raw : lines) {
            var stripped = raw.strip();
            var toggled = blocks.toggled(stripped);
            if (!toggled && !blocks.inside() && !stripped.startsWith("//")) {
                var definition = ATTRIBUTE_DEFINITION.matcher(stripped);
                if (definition.find()) {
                    defined.add(definition.group(1));
                }
            }
        }
        return defined;
    }

    private static String displayPath(Path root, Path document) {
        var absolute = document.toAbsolutePath().normalize();
        return absolute.startsWith(root) ? root.relativize(absolute).toString().replace('\\', '/')
                : absolute.toString();
    }

    private static java.util.Optional<Path> resolve(WorkspaceRoots roots, Path document, String target) {
        var candidate = document.getParent().resolve(target).normalize();
        var outcome = PathConfinement.confine(roots, candidate.toString());
        return outcome instanceof Confined(var path) ? java.util.Optional.of(path) : java.util.Optional.empty();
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

        private final java.util.Map<Path, Set<String>> anchors = new java.util.HashMap<>();

        private Set<String> of(WorkspaceRoots roots, Path document, Path target) {
            return anchors.computeIfAbsent(target, ignored -> read(roots, document, target));
        }

        private Set<String> read(WorkspaceRoots roots, Path document, Path target) {
            var confined = resolve(roots, document, document.getParent().relativize(target).toString());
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
            if (!toggled && !blocks.inside()) {
                addMatches(anchors, EXPLICIT_HASH.matcher(raw));
                addMatches(anchors, EXPLICIT_BLOCK.matcher(raw));
                addMatches(anchors, EXPLICIT_ANCHOR_MACRO.matcher(raw));
                var heading = HEADING.matcher(stripped);
                if (heading.matches()) {
                    anchors.add(sectionId(heading.group(1)));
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

        private boolean toggled(String stripped) {
            if (open) {
                if (!stripped.isEmpty() && stripped.charAt(0) == marker
                        && runLength(stripped, marker) == stripped.length() && stripped.length() >= length) {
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
