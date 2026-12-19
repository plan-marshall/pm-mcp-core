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

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.BoundedDocumentRead;
import de.planmarshall.core.domain.DiagnosticText;
import de.planmarshall.core.domain.documentation.DocumentFinding.Severity;
import de.planmarshall.core.domain.documentation.DocumentVerbOutcome.Findings;
import de.planmarshall.core.store.ConfinementOutcome.Confined;
import de.planmarshall.core.store.ConfinementOutcome.Reason;
import de.planmarshall.core.store.ConfinementOutcome.Rejected;
import de.planmarshall.core.store.PathConfinement;
import de.planmarshall.core.store.PathConfinement.CanonicalizationFailure;
import de.planmarshall.core.store.PathConfinement.Classification;
import de.planmarshall.core.store.WorkspaceRoots;

/**
 * The compiled, line-based {@code asciidoc.verify-links} checker (Domain Extensions § Documentation Domain Verbs): it
 * reports an {@code xref:} or {@code <<id>>} target whose document does not exist or whose anchor is not defined there,
 * a {@code link:}, {@code image::} or {@code include::} target that does not exist inside the project root, and an
 * attribute reference the document neither defines nor receives as a built-in attribute. External {@code http},
 * {@code https} and {@code data} targets are never fetched or opened.
 * <p>
 * Defined attributes are expanded in target paths and an image target honours the document's {@code imagesdir}; a bare
 * local {@code xref:} id is an anchor reference, and an include directive is checked even inside an Asciidoctor
 * delimited listing block as Asciidoctor processes includes before block parsing, while a three-backtick listing fence
 * is skipped whole. The checked document and every anchor target are read through
 * {@link BoundedDocumentRead} confined by {@code PathConfinement}, never through a path check of this class. A target
 * refused because it lies outside the roots, or a denied filesystem probe outside the roots, is reported as the
 * warning {@code asciidoc.target-outside-roots} and never opened or existence-checked after the refusal — a file target
 * of {@code xref:} or {@code <<file.adoc#id>>} refused the same way is that warning too, its anchor not checked. The
 * roots classification of a refused path is read from {@code PathConfinement.Detailed.classification()} with no
 * second walk here. An
 * in-root denied probe is the error {@code asciidoc.target} with its own denied-probe message; a canonicalization
 * failure (a name too long, a symlink loop) names its reason, as an error inside the roots and as the outside-roots
 * warning outside them; a refused probe or canonicalization failure whose location cannot be classified is the error
 * {@code asciidoc.target} saying that the refused path has no location, never read as inside the roots; an unparseable
 * path or a {@code ..} after a missing component stays the target error. Every
 * finding
 * message passes {@link DiagnosticText}, so it is single-line and bounded. The checker starts no process, changes no
 * file and opens no connection; the outbound-call guard {@code OutboundCallsArchTest} of {@code pm-runtime} proves the
 * last for {@code pm-core}.
 *
 * @since 0.1
 */
@UtilityClass
public final class AsciidocLinkChecker {

    static final String RULE_XREF = "asciidoc.xref";
    static final String RULE_ANCHOR = "asciidoc.anchor";
    static final String RULE_TARGET = "asciidoc.target";
    static final String RULE_TARGET_OUTSIDE_ROOTS = "asciidoc.target-outside-roots";
    static final String RULE_ATTRIBUTE = "asciidoc.attribute";
    private static final String RULE_UNREADABLE = "asciidoc.unreadable";
    private static final String ANCHOR_PREFIX = "anchor '";
    private static final String THIS_DOCUMENT = "this document";
    private static final String TARGET_QUOTED = " target '";
    private static final String KIND_XREF = "xref";
    private static final String KIND_LINK = "link";
    private static final String KIND_IMAGE = "image";
    private static final String KIND_INCLUDE = "include";

    private static final Pattern ANGLE = Pattern.compile("<<([^,<>\\n]++)(?:,([^<>\\n]*+))?>>");
    private static final Pattern ATTRIBUTE_REFERENCE = Pattern.compile("(?<!\\\\)\\{(\\w[\\w.-]*)\\}");
    private static final Pattern EXPLICIT_HASH = Pattern.compile("\\[#([^\\]\\s]+)");
    private static final Pattern EXPLICIT_BLOCK = Pattern.compile("\\[\\[([^\\[\\],\\s]+)");
    private static final Pattern HEADING = Pattern.compile("^={1,6}\\s+(\\S.*)$");
    private static final Pattern INVALID_SECTION_ID = Pattern.compile("[^\\p{L}\\p{M}\\p{N}_\\-. ]");
    private static final Pattern ENTITY_REFERENCE = Pattern.compile(
            "&(#x[\\da-fA-F]{2,}|#\\d{2,}|[a-zA-Z][a-zA-Z\\d]+);");
    private static final String IMAGE_MACRO_PREFIX = "image:";
    private static final String[] INLINE_MACRO_PREFIXES = {"link:", "xref:", "mailto:", "https:", "http:",
            "ftp:", IMAGE_MACRO_PREFIX};
    private static final Set<String> URL_MACRO_SCHEMES = Set.of("https:", "http:", "ftp:");

    /**
     * The intrinsic attributes Asciidoctor documents (Asciidoctor Document Attributes Reference); the compiled checker
     * adds no Asciidoctor dependency and starts no process, so the list is maintained here. The attributes {@code copy},
     * {@code reg}, {@code trade}, {@code mdash}, {@code ndash}, {@code ellipsis} and {@code cpp-version} are not
     * intrinsic document attributes and are absent; {@code blank}, {@code deg}, {@code pp} and {@code cxx} are present
     * as the reference documents them (ADR core-domain/006).
     */
    private static final Set<String> BUILT_IN_ATTRIBUTES = Set.of(
            "docname", "docfile", "docdir", "docdate", "doctime", "docdatetime", "docauthor", "author", "authors",
            "docyear", "doctitle", "localdate", "localtime", "localdatetime", "localyear", "basebackend",
            "docfilesuffix", "outfilesuffix", "filetype", "email", "lang", "backend", "doctype", "safe-mode-name",
            "asciidoctor-version", "asciidoctor", "sectnums", "toc", "toclevels", "nofooter", "sectids",
            "source-highlighter", "compat-mode", "attribute-missing", "attribute-undefined", "empty", "sp", "nbsp",
            "zwsp", "wj", "apos", "quot", "lsquo", "rsquo", "ldquo", "rdquo", "blank", "deg", "plus", "brvbar",
            "vbar", "amp", "lt", "gt", "startsb", "endsb", "caret", "asterisk", "tilde", "backslash", "backtick",
            "two-colons", "two-semicolons", "cpp", "cxx", "pp");

    private static final Set<String> EXTERNAL_PREFIXES = Set.of("http://", "https://", "mailto:", "ftp://", "ftps://",
            "//", "data:");

    @FunctionalInterface
    interface TargetAccess {

        PathConfinement.Detailed access(WorkspaceRoots roots, String rawPath);

        TargetAccess SYSTEM = PathConfinement::confineDetailed;
    }

    @Builder
    private record Scan(WorkspaceRoots roots, Path document, String file, AnchorCache anchors,
    Map<String, String> defined, List<DocumentFinding> findings, TargetAccess targetAccess) {

        private Scan {
            Objects.requireNonNull(roots, "roots");
            Objects.requireNonNull(document, "document");
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(anchors, "anchors");
            Objects.requireNonNull(defined, "defined");
            Objects.requireNonNull(findings, "findings");
            Objects.requireNonNull(targetAccess, "targetAccess");
        }
    }

    private record AttributeEntry(String name, String value, boolean unset) {
    }

    private enum Location {CONFINED, INSIDE_ROOTS, OUTSIDE_ROOTS, UNLOCATED}

    @Builder
    private record Resolution(@Nullable Path path, @Nullable Reason reason, Location location,
    @Nullable CanonicalizationFailure failure) {

        private static Resolution confined(Path path) {
            return new Resolution(path, null, Location.CONFINED, null);
        }

        private static Resolution rejected(Reason reason, Location location,
                @Nullable CanonicalizationFailure failure) {
            return new Resolution(null, reason, location, failure);
        }

        private boolean outsideRoots() {
            return reason == Reason.OUTSIDE_WORKSPACE
                    || reason == Reason.PROBE_DENIED && location == Location.OUTSIDE_ROOTS
                    || reason == Reason.CANONICALIZATION_FAILED && location == Location.OUTSIDE_ROOTS;
        }

        private boolean unlocated() {
            return location == Location.UNLOCATED
                    && (reason == Reason.PROBE_DENIED || reason == Reason.CANONICALIZATION_FAILED);
        }
    }

    private record AnchorLookup(Set<String> anchors, @Nullable String failure) {
    }

    private record MacroStep(int nextIndex, @Nullable String target) {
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
        return check(roots, document, TargetAccess.SYSTEM);
    }

    static DocumentVerbOutcome check(WorkspaceRoots roots, Path document, TargetAccess targetAccess) {
        Objects.requireNonNull(targetAccess, "targetAccess");
        var root = roots.enrolledRoot().toAbsolutePath().normalize();
        var source = document.toAbsolutePath().normalize();
        var file = displayPath(root, source);
        var read = BoundedDocumentRead.read(roots, source);
        if (read instanceof BoundedDocumentRead.Oversized) {
            return new Findings(List.of(new DocumentFinding(file, null, Severity.ERROR, RULE_UNREADABLE,
                    DiagnosticText.sanitize("the document exceeds the " + BoundedDocumentRead.MAX_BYTES
                            + "-byte read limit"))));
        }
        if (read instanceof BoundedDocumentRead.Unreadable(var reason)) {
            return new Findings(List.of(new DocumentFinding(file, null, Severity.ERROR, RULE_UNREADABLE,
                    DiagnosticText.sanitize("cannot read the document: " + reason))));
        }
        var text = ((BoundedDocumentRead.Document) read).text();
        var scan = new Scan(roots, source, file, new AnchorCache(), new LinkedHashMap<>(), new ArrayList<>(),
                targetAccess);
        var lines = text.split("\\R", -1);
        var blocks = new BlockTracker();
        for (int index = 0; index < lines.length; index++) {
            var raw = lines[index];
            var stripped = raw.strip();
            var toggled = blocks.toggled(raw);
            var commentLine = stripped.startsWith("//");
            var attribute = !blocks.inside() && !toggled && !commentLine ? parseAttribute(stripped)
                    : Optional.<AttributeEntry>empty();
            attribute.ifPresent(entry -> applyAttribute(scan, entry));
            var line = index + 1;
            if (!toggled && !blocks.inside() && !commentLine && attribute.isEmpty()) {
                checkLine(scan, line, raw);
            }
            if (!blocks.commentBlock() && !blocks.backtickFence() && !commentLine && !stripped.startsWith("\\")) {
                checkInclude(scan, line, raw);
            }
        }
        return new Findings(List.copyOf(scan.findings()));
    }

    private static Optional<AttributeEntry> parseAttribute(String stripped) {
        if (!BlockTracker.isAttributeEntry(stripped)) {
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
        for (var rawTarget : macroTargets(raw, KIND_XREF)) {
            var token = expandAttributes(scan.defined(), rawTarget.strip());
            if (!token.isEmpty() && !isExternal(token)) {
                checkTargetReference(scan, line, token);
            }
        }
    }

    private static void checkTargetReference(Scan scan, int line, String token) {
        var hash = token.indexOf('#');
        if (hash < 0 && !token.contains(".") && !token.contains("/")) {
            checkAnchorDefined(scan, line, scan.document(), THIS_DOCUMENT, token);
            return;
        }
        var targetDocument = hash < 0 ? token : token.substring(0, hash).strip();
        var anchor = hash < 0 ? "" : token.substring(hash + 1).strip();
        if (targetDocument.isEmpty()) {
            checkAnchorDefined(scan, line, scan.document(), THIS_DOCUMENT, anchor);
            return;
        }
        if (targetDocument.contains("{")) {
            return;
        }
        var resolved = resolve(scan, targetDocument);
        if (xrefRefusalReported(scan, line, token, resolved)) {
            return;
        }
        var targetPath = resolved.path();
        if (targetPath == null || !Files.isRegularFile(targetPath)) {
            var message = resolved.reason() == Reason.CANONICALIZATION_FAILED
                    ? "xref target document does not exist inside the project root: "
                    + failurePhrase(resolved.failure()) + namedTarget(token)
                    : "xref target document '" + token + "' does not exist";
            addFinding(scan, line, Severity.ERROR, RULE_XREF, message);
            return;
        }
        if (!anchor.isEmpty()) {
            checkAnchorDefined(scan, line, targetPath, "'" + targetDocument + "'", anchor);
        }
    }

    private static boolean xrefRefusalReported(Scan scan, int line, String token, Resolution resolved) {
        if (resolved.outsideRoots()) {
            var message = resolved.reason() == Reason.CANONICALIZATION_FAILED
                    ? "xref target is outside the project roots: " + failurePhrase(resolved.failure())
                    + namedTarget(token)
                    : "xref target '" + token + "' is outside the project roots";
            addFinding(scan, line, Severity.WARNING, RULE_TARGET_OUTSIDE_ROOTS, message);
            return true;
        }
        if (resolved.unlocated()) {
            addFinding(scan, line, Severity.ERROR, RULE_TARGET,
                    "xref target cannot be classified inside or outside the project root: "
                            + "the refused path has no location" + namedTarget(token));
            return true;
        }
        if (resolved.reason() == Reason.PROBE_DENIED) {
            addFinding(scan, line, Severity.ERROR, RULE_TARGET,
                    "xref target cannot be read inside the project root: the filesystem probe was denied"
                            + namedTarget(token));
            return true;
        }
        return false;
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
        checkAnchorDefined(scan, line, scan.document(), THIS_DOCUMENT, anchor);
    }

    private static void checkAnchorDefined(Scan scan, int line, Path target, String display, String anchor) {
        var lookup = scan.anchors().of(scan, target);
        if (lookup.anchors().contains(anchor)) {
            return;
        }
        var failure = lookup.failure();
        if (failure == null) {
            addFinding(scan, line, Severity.ERROR, RULE_ANCHOR,
                    ANCHOR_PREFIX + anchor + "' is not defined in " + display);
        } else {
            addFinding(scan, line, Severity.ERROR, RULE_ANCHOR,
                    failure + " anchor target: " + ANCHOR_PREFIX + anchor + "' is not defined in " + display);
        }
    }

    private static void checkTargetMacros(Scan scan, int line, String raw) {
        checkTargets(scan, line, raw, KIND_LINK);
        checkTargets(scan, line, raw, KIND_IMAGE);
    }

    private static void checkInclude(Scan scan, int line, String raw) {
        checkTargets(scan, line, raw, KIND_INCLUDE);
    }

    private static void checkTargets(Scan scan, int line, String raw, String kind) {
        for (var rawTarget : macroTargets(raw, kind)) {
            var token = expandAttributes(scan.defined(), rawTarget.strip());
            if (isCheckableTarget(token)) {
                reportTarget(scan, line, kind, token);
            }
        }
    }

    private static List<String> macroTargets(String raw, String kind) {
        var lastClose = raw.lastIndexOf(']');
        if (lastClose < 0) {
            return List.of();
        }
        var prefix = macroPrefix(kind);
        var nextOpen = nextOpenPositions(raw);
        var targets = new ArrayList<String>();
        var index = 0;
        while (index < lastClose) {
            var at = raw.indexOf(prefix, index);
            if (at < 0 || at >= lastClose) {
                return targets;
            }
            var step = macroStep(raw, kind, prefix, at, lastClose, nextOpen);
            var target = step.target();
            if (target != null) {
                targets.add(target);
            }
            index = step.nextIndex();
        }
        return targets;
    }

    private static int[] nextOpenPositions(String raw) {
        var positions = new int[raw.length() + 1];
        positions[raw.length()] = -1;
        var next = -1;
        for (int index = raw.length() - 1; index >= 0; index--) {
            if (raw.charAt(index) == '[') {
                next = index;
            }
            positions[index] = next;
        }
        return positions;
    }

    private static String macroPrefix(String kind) {
        return switch (kind) {
            case KIND_XREF -> "xref:";
            case KIND_LINK -> "link:";
            case KIND_IMAGE -> IMAGE_MACRO_PREFIX;
            default -> "include::";
        };
    }

    private static MacroStep macroStep(String raw, String kind, String prefix, int at, int lastClose,
            int[] nextOpen) {
        if (!macroBoundary(raw, at, kind)) {
            return new MacroStep(at + 1, null);
        }
        var targetStart = at + prefix.length();
        if (KIND_IMAGE.equals(kind) && targetStart < lastClose && raw.charAt(targetStart) == ':') {
            targetStart++;
        }
        if (targetStart >= lastClose || !isTargetStart(raw.charAt(targetStart))) {
            return new MacroStep(at + 1, null);
        }
        var open = nextOpen[targetStart];
        if (open < 0 || open >= lastClose) {
            return new MacroStep(lastClose, null);
        }
        var close = raw.indexOf(']', open + 1);
        if (close < 0) {
            return new MacroStep(lastClose, null);
        }
        return new MacroStep(close + 1, raw.substring(targetStart, open));
    }

    private static boolean macroBoundary(String raw, int at, String kind) {
        if (at == 0) {
            return true;
        }
        var previous = raw.charAt(at - 1);
        if (previous == '\\' && (KIND_XREF.equals(kind) || KIND_INCLUDE.equals(kind))) {
            return false;
        }
        return KIND_INCLUDE.equals(kind) || !isAsciiWord(previous);
    }

    private static boolean isAsciiWord(char character) {
        return character >= 'a' && character <= 'z' || character >= 'A' && character <= 'Z'
                || character >= '0' && character <= '9' || character == '_';
    }

    private static boolean isTargetStart(char character) {
        return !Character.isWhitespace(character) && character != '[';
    }

    private static boolean isCheckableTarget(String token) {
        return !token.isEmpty() && !isExternal(token) && !token.startsWith("#") && !token.contains("{");
    }

    private static void reportTarget(Scan scan, int line, String kind, String token) {
        var target = stripTargetSuffix(token);
        if (KIND_IMAGE.equals(kind)) {
            target = withImagesDirectory(scan.defined(), target);
        }
        var resolved = resolve(scan, target);
        if (resolved.path() != null) {
            if (!Files.exists(resolved.path())) {
                addFinding(scan, line, Severity.ERROR, RULE_TARGET,
                        kind + TARGET_QUOTED + token + "' does not exist inside the project root");
            }
            return;
        }
        if (resolved.outsideRoots()) {
            var message = resolved.reason() == Reason.CANONICALIZATION_FAILED
                    ? kind + " target is outside the project roots: " + failurePhrase(resolved.failure())
                    + namedTarget(token)
                    : kind + TARGET_QUOTED + token + "' is outside the project roots";
            addFinding(scan, line, Severity.WARNING, RULE_TARGET_OUTSIDE_ROOTS, message);
        } else if (resolved.unlocated()) {
            addFinding(scan, line, Severity.ERROR, RULE_TARGET,
                    kind + " target cannot be classified inside or outside the project root: "
                            + "the refused path has no location" + namedTarget(token));
        } else if (resolved.reason() == Reason.PROBE_DENIED) {
            addFinding(scan, line, Severity.ERROR, RULE_TARGET,
                    kind + " target cannot be read inside the project root: the filesystem probe was denied"
                            + namedTarget(token));
        } else if (resolved.reason() == Reason.CANONICALIZATION_FAILED) {
            addFinding(scan, line, Severity.ERROR, RULE_TARGET,
                    kind + " target does not exist inside the project root: "
                            + failurePhrase(resolved.failure()) + namedTarget(token));
        } else {
            addFinding(scan, line, Severity.ERROR, RULE_TARGET,
                    kind + TARGET_QUOTED + token + "' does not exist inside the project root");
        }
    }

    private static String namedTarget(String token) {
        return " (target '" + token + "')";
    }

    private static String failurePhrase(@Nullable CanonicalizationFailure failure) {
        if (failure == null) {
            return "the path cannot be resolved";
        }
        return switch (failure) {
            case NAME_TOO_LONG -> "the name is too long";
            case SYMLINK_LOOP -> "a symbolic link loop prevents resolution";
            case OTHER -> "the path cannot be resolved";
        };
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
            addFinding(scan, line, Severity.WARNING, RULE_ATTRIBUTE,
                    "attribute reference '" + name + "' is neither defined nor a built-in attribute");
        }
    }

    private static void addFinding(Scan scan, int line, Severity severity, String rule, String message) {
        scan.findings().add(new DocumentFinding(scan.file(), line, severity, rule, DiagnosticText.sanitize(message)));
    }

    private static String displayPath(Path root, Path document) {
        return document.startsWith(root) ? root.relativize(document).toString().replace('\\', '/')
                : document.toString();
    }

    private static Resolution resolve(Scan scan, String target) {
        try {
            var candidate = scan.document().getParent().resolve(target);
            var detail = scan.targetAccess().access(scan.roots(), candidate.toString());
            if (detail.outcome() instanceof Confined(var path)) {
                return Resolution.confined(path);
            }
            if (detail.outcome() instanceof Rejected(var reason)) {
                return Resolution.rejected(reason, location(detail.classification()), detail.failure());
            }
            return Resolution.rejected(Reason.CANONICALIZATION_FAILED, Location.UNLOCATED, null);
        } catch (InvalidPathException _) {
            return Resolution.rejected(Reason.UNPARSEABLE_PATH, Location.UNLOCATED, null);
        }
    }

    private static Location location(@Nullable Classification classification) {
        if (classification == null) {
            return Location.UNLOCATED;
        }
        return classification.insideRoots() ? Location.INSIDE_ROOTS : Location.OUTSIDE_ROOTS;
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

        private final Map<Path, AnchorLookup> anchors = new HashMap<>();

        private AnchorLookup of(Scan scan, Path target) {
            return anchors.computeIfAbsent(target, ignored -> read(scan, target));
        }

        private AnchorLookup read(Scan scan, Path target) {
            var read = BoundedDocumentRead.read(scan.roots(), target);
            if (read instanceof BoundedDocumentRead.Document(var text)) {
                return new AnchorLookup(extractAnchors(text), null);
            }
            if (read instanceof BoundedDocumentRead.Oversized) {
                return new AnchorLookup(Set.of(), "oversized");
            }
            return new AnchorLookup(Set.of(), "unreadable");
        }
    }

    private record ScanState(boolean pendingExplicitId, boolean documentTitleSeen) {
    }

    static Set<String> extractAnchors(String text) {
        var anchors = new LinkedHashSet<String>();
        var usedIds = new HashSet<String>();
        var nextSuffixes = new HashMap<String, Integer>();
        var blocks = new BlockTracker();
        var state = new ScanState(false, false);
        for (var raw : text.split("\\R", -1)) {
            var stripped = raw.strip();
            var toggled = blocks.toggled(raw);
            if (toggled || blocks.inside()) {
                state = new ScanState(false, state.documentTitleSeen());
            } else if (!stripped.startsWith("//")) {
                state = scanAnchorLine(raw, stripped, anchors, usedIds, nextSuffixes, state);
            }
        }
        return Set.copyOf(anchors);
    }

    private static ScanState scanAnchorLine(String raw, String stripped, Set<String> anchors, Set<String> usedIds,
            Map<String, Integer> nextSuffixes, ScanState state) {
        var explicitBlockId = addMatches(anchors, usedIds, EXPLICIT_HASH.matcher(raw));
        explicitBlockId |= addMatches(anchors, usedIds, EXPLICIT_BLOCK.matcher(raw));
        addAnchorMacros(anchors, usedIds, raw);
        var heading = HEADING.matcher(stripped);
        if (heading.matches()) {
            var title = heading.group(1).strip();
            anchors.add(title);
            anchors.add(title.toLowerCase(Locale.ROOT));
            var levelZero = isLevelZeroHeading(stripped);
            var documentTitle = levelZero && !state.documentTitleSeen();
            var generatedId = sectionId(title);
            if (!explicitBlockId && !state.pendingExplicitId() && !documentTitle) {
                var uniqueId = uniqueSectionId(generatedId, usedIds, nextSuffixes);
                if (!uniqueId.isEmpty()) {
                    anchors.add(uniqueId);
                }
            }
            return new ScanState(false, state.documentTitleSeen() || levelZero);
        }
        if (stripped.isEmpty()) {
            return state;
        }
        if (BlockTracker.isBlockMetadata(stripped)) {
            return new ScanState(state.pendingExplicitId() || explicitBlockId, state.documentTitleSeen());
        }
        return new ScanState(false, state.documentTitleSeen());
    }

    private static boolean isLevelZeroHeading(String stripped) {
        var marker = 0;
        while (marker < stripped.length() && stripped.charAt(marker) == '=') {
            marker++;
        }
        return marker == 1;
    }

    private static String uniqueSectionId(String base, Set<String> usedIds, Map<String, Integer> nextSuffixes) {
        var candidate = base;
        if (!usedIds.add(candidate)) {
            var suffix = nextSuffixes.getOrDefault(base, 2);
            do {
                candidate = base + "_" + suffix;
                suffix++;
            } while (!usedIds.add(candidate));
            nextSuffixes.put(base, suffix);
        }
        return candidate;
    }

    private static boolean addMatches(Set<String> anchors, Set<String> usedIds, Matcher matcher) {
        var found = false;
        while (matcher.find()) {
            var id = matcher.group(1).strip();
            if (!id.isEmpty()) {
                anchors.add(id);
                usedIds.add(id);
                found = true;
            }
        }
        return found;
    }

    private static void addAnchorMacros(Set<String> anchors, Set<String> usedIds, String raw) {
        var prefix = "anchor:";
        var index = 0;
        while (index < raw.length()) {
            var at = raw.indexOf(prefix, index);
            if (at < 0) {
                return;
            }
            var start = at + prefix.length();
            var end = start;
            while (end < raw.length() && raw.charAt(end) != '[' && !Character.isWhitespace(raw.charAt(end))) {
                end++;
            }
            if (end > start && end < raw.length() && raw.charAt(end) == '[') {
                var id = raw.substring(start, end).strip();
                if (!id.isEmpty()) {
                    anchors.add(id);
                    usedIds.add(id);
                }
                index = end + 1;
            } else {
                index = end;
            }
        }
    }

    /**
     * Derives the section id as Asciidoctor does (Asciidoctor {@code Section#generate_id}) for the recorded pure-title
     * cases (Asciidoctor 2.0.26, {@code section-ids.tsv}): the common named entity references are reduced to their
     * character, a numeric character reference of at least two digits in either the decimal or the lower-case hex
     * form is dropped (a single-digit reference is left literal and contributes its digits), an unknown named entity
     * stays literal, inline macros of the link, xref, mailto, http(s), ftp and image schemes are reduced (an image
     * macro contributes nothing, a label contributes the label), the {@code (C)}, {@code (R)} and {@code (TM)}
     * replacements and {@code --} and {@code ...} replacements are applied, and angle brackets are not stripped (the
     * filter removes them and keeps the tag name); then lower case, every character outside letters, marks
     * ({@code \p{M}}), digits, {@code _}, {@code -}, space and {@code .} removed, space, {@code .} and {@code -}
     * translated to the separator {@code _}, every run of {@code _} squeezed to one, a trailing {@code _} removed,
     * and the result prefixed with {@code _} only when it is non-empty and does not already begin with {@code _}; an
     * empty result stays empty, and a repeated empty title takes the next numeric suffix such as {@code _2}. Inline
     * footnote macros (whose number is a document-order counter) are outside the verb's scope.
     *
     * @param title the heading title without its markers
     * @return the Asciidoctor section id, or the empty string for an empty title
     */
    static String sectionId(String title) {
        var cleaned = reduceTitle(title.strip()).toLowerCase(Locale.ROOT);
        cleaned = INVALID_SECTION_ID.matcher(cleaned).replaceAll("").strip();
        var id = cleaned.replaceAll("[ .\\-]+", "_").replaceAll("_+", "_");
        while (id.endsWith("_")) {
            id = id.substring(0, id.length() - 1);
        }
        if (id.isEmpty()) {
            return "";
        }
        return id.startsWith("_") ? id : "_" + id;
    }

    private static String reduceTitle(String title) {
        var macrosReduced = reduceInlineMacros(title);
        var entity = ENTITY_REFERENCE.matcher(macrosReduced);
        var entitiesReduced = new StringBuilder();
        while (entity.find()) {
            var replacement = decodeEntity(entity.group(1)).orElse(entity.group());
            entity.appendReplacement(entitiesReduced, Matcher.quoteReplacement(replacement));
        }
        entity.appendTail(entitiesReduced);
        return entitiesReduced.toString()
                .replace("(C)", "\u00A9")
                .replace("(R)", "\u00AE")
                .replace("(TM)", "\u2122")
                .replace(" -- ", "\u2009\u2014\u2009")
                .replace("--", "\u2014")
                .replace("...", "\u2026");
    }

    private static String reduceInlineMacros(String text) {
        var reduced = new StringBuilder(text.length());
        var index = 0;
        while (index < text.length()) {
            var match = nextInlineMacro(text, index);
            if (match.isEmpty()) {
                reduced.append(text, index, text.length());
                break;
            }
            var macro = match.get();
            reduced.append(text, index, macro.start());
            reduced.append(macro.replacement());
            index = macro.end();
        }
        return reduced.toString();
    }

    /**
     * The returned {@code Optional} is allocated once per inline macro found; the wrapper is bounded, so the
     * allocation is immaterial.
     *
     * @param text the title text
     * @param from the index to start scanning at
     * @return the next inline macro, or empty when none follows
     */
    private static Optional<InlineMacro> nextInlineMacro(String text, int from) {
        var searchFrom = from;
        while (searchFrom < text.length()) {
            var colon = text.indexOf(':', searchFrom);
            if (colon < 0) {
                return Optional.empty();
            }
            var scan = scanMacroAt(text, colon);
            if (scan.macro() != null) {
                return Optional.of(scan.macro());
            }
            searchFrom = scan.nextIndex();
        }
        return Optional.empty();
    }

    private static MacroScan scanMacroAt(String text, int colon) {
        var prefix = prefixEndingAt(text, colon);
        if (prefix.isEmpty() || !isMacroBoundary(text, colon + 1 - prefix.get().length())) {
            return new MacroScan(colon + 1, null);
        }
        var targetStart = colon + 1;
        var open = targetStart;
        while (open < text.length() && text.charAt(open) != '[' && text.charAt(open) != ']'
                && !Character.isWhitespace(text.charAt(open))) {
            open++;
        }
        if (open >= text.length()) {
            return new MacroScan(text.length(), null);
        }
        if (text.charAt(open) != '[') {
            return new MacroScan(open + 1, null);
        }
        var close = text.indexOf(']', open + 1);
        if (close < 0) {
            return new MacroScan(text.length(), null);
        }
        var target = text.substring(targetStart, open);
        var label = text.substring(open + 1, close);
        return new MacroScan(close + 1, new InlineMacro(colon + 1 - prefix.get().length(), close + 1,
                inlineReplacement(prefix.get(), target, label)));
    }

    private static String inlineReplacement(String prefix, String target, String label) {
        if (IMAGE_MACRO_PREFIX.equals(prefix)) {
            return "";
        }
        if (!label.isEmpty()) {
            return label;
        }
        return URL_MACRO_SCHEMES.contains(prefix) ? prefix + target : target;
    }

    /**
     * The returned {@code Optional} is allocated once per scanned colon; the scan is linear and bounded, so the
     * allocation is immaterial.
     *
     * @param text  the title text
     * @param colon the colon index
     * @return the inline-macro prefix ending at the colon, or empty when none does
     */
    private static Optional<String> prefixEndingAt(String text, int colon) {
        for (var prefix : INLINE_MACRO_PREFIXES) {
            var start = colon + 1 - prefix.length();
            if (start >= 0 && text.startsWith(prefix, start)) {
                return Optional.of(prefix);
            }
        }
        return Optional.empty();
    }

    private static boolean isMacroBoundary(String text, int index) {
        if (index == 0) {
            return true;
        }
        var previous = text.charAt(index - 1);
        return previous != '\\' && !Character.isLetterOrDigit(previous) && previous != '_';
    }

    private record MacroScan(int nextIndex, @Nullable InlineMacro macro) {
    }

    private record InlineMacro(int start, int end, String replacement) {
    }

    private static Optional<String> decodeEntity(String name) {
        if (name.startsWith("#")) {
            return Optional.of("");
        }
        return switch (name) {
            case "amp" -> Optional.of("&");
            case "lt" -> Optional.of("<");
            case "gt" -> Optional.of(">");
            case "quot" -> Optional.of("\"");
            case "apos" -> Optional.of("'");
            case "nbsp" -> Optional.of("\u00A0");
            default -> Optional.empty();
        };
    }
}
