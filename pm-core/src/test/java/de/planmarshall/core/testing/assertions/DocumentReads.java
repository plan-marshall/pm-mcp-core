/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.assertions;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.experimental.UtilityClass;

/**
 * The scanner behind the rule that no test opens a document of the specification (ADR 016, <em>Own inputs only</em>).
 * <p>
 * A pull request that changes only such documents skips the build, so a test that reads one fails on {@code main} for
 * a state that is right: the specification is changed ahead of the code by design. The documents meant are the trees
 * {@code doc/specification}, {@code doc/plans} and {@code doc/implementation-watch} and the files
 * {@code doc/Traceability.adoc}, {@code doc/Specification.adoc} and {@code doc/ImplementationWatch.adoc}. The trees
 * {@code doc/adr} and {@code doc/developer} count as code for the skip and are no hit.
 * <p>
 * The scan reads the source text of a module's test tree through {@link CodeView} and looks at every string literal
 * that is code. A literal is a hit in one of three forms:
 * <ul>
 * <li>it names one of the documents itself, as {@code "../doc/specification/timeouts.adoc"} does;</li>
 * <li>it ends in the segment {@code doc} and what follows it is no literal, as in {@code Path.of("../doc", path)}: the
 * rest is a variable, so the path can open any of the documents;</li>
 * <li>it ends in the segment {@code doc} and the next literal starts with one of the documents, as in
 * {@code Path.of("..", "doc", "specification")} and {@code root.resolve("doc").resolve("specification")}.</li>
 * </ul>
 * A literal that ends in {@code doc} counts in these two forms when it only climbs to it ({@code "../doc"}, or
 * {@code "doc"} as the argument after {@code ".."}), wherever it stands, and otherwise only as an argument of a call
 * that makes a path ({@code Path.of}, {@code Paths.get}, {@code resolve}, {@code resolveSibling}, {@code new File}). A
 * climbing one that ends its path is a hit too, {@code Path.of("..", "doc")}: it is a base whose rest a later call
 * adds. A literal is read as the path it names: a segment that names no directory ({@code .}, an empty one) is left
 * out and a step back is taken, so {@code "../doc/./plans"} and {@code "../doc/x/../plans"} are read as
 * {@code "../doc/plans"}, and {@code "../doc/."} as {@code "../doc"}. A comment is no code and no hit, and neither is
 * the name a test or a parameterized test displays ({@code @DisplayName}, {@code @ParameterizedTest},
 * {@code @RepeatedTest}).
 * <p>
 * The scan reads text, not types, and these are its limits: a text block is not read; a path put together from parts
 * that are no path on their own ({@code "specif" + "ication"}, a format string, a constant that holds {@code "doc"})
 * is not found; a path that does not start its segment {@code doc} at the start of the literal or after a separator
 * ({@code "file:doc/plans"}) is not found; a {@code "doc"} below a found root whose rest is added by a later statement
 * or behind another call is not found; a path that ends in {@code resolve("doc")} below any root
 * ({@code Files.walk(root.resolve("doc"))}) is not found; and a literal that names a document without opening it is a
 * hit all the same.
 * For that last case a class is excepted by its simple name with the reason, which then covers every literal of that
 * class, and an exception that no hit needs any more fails the scan, so the list of exceptions can only fall.
 * <p>
 * A module adds the scan to its own test tree with a thin test that names its base package, as it does for
 * {@link AssertionMessages}.
 *
 * @since 0.1
 */
@UtilityClass
public class DocumentReads {

    /** The first segments below {@code doc} that no test opens. */
    private static final Set<String> DOCUMENTS =
            Set.of("specification", "plans", "implementation-watch", "Traceability.adoc", "Specification.adoc",
                    "ImplementationWatch.adoc");

    /**
     * A literal that names one of the documents itself, as two whole segments of a path: {@code doc/plans.adoc} and
     * {@code archive.doc/plans} name none.
     */
    private static final Pattern NAMED = Pattern.compile("(?<![^/])doc/("
            + DOCUMENTS.stream().sorted().map(Pattern::quote).collect(Collectors.joining("|"))
            + ")(?![^/])");

    /** The annotations whose text is a displayed name and no path. */
    private static final Set<String> DISPLAY_ANNOTATIONS = Set.of("DisplayName", "ParameterizedTest", "RepeatedTest");

    /** The last names of the calls that make a path of their arguments. */
    private static final Set<String> PATH_CALLS = Set.of("Path.of", "Paths.get", "resolve", "resolveSibling", "File");

    /**
     * A call chained to a path that adds a further part below it: {@code .resolve(}. {@code resolveSibling} puts its
     * argument beside the path and adds nothing below it.
     */
    private static final Pattern CHAINED = Pattern.compile("\\s*\\.\\s*resolve\\s*\\(\\s*");

    /** A path that only climbs to {@code doc}: {@code ../doc}, {@code ../../doc} and so on. */
    private static final Pattern CLIMB = Pattern.compile("(?:\\.\\./)+doc");

    private static final String DOC = "doc";

    /** The segment that steps back to the directory above. */
    private static final String UP = "..";

    private static final String JAVA_SUFFIX = ".java";

    /**
     * The result of one scan.
     *
     * @param files how many test sources were read
     * @param violations one line per hit that no exception covers, and one per exception that covers no hit
     */
    public record Scan(int files, List<String> violations) {

        /** Copies the list, so the result does not change with the caller's. */
        public Scan {
            violations = List.copyOf(violations);
        }
    }

    /**
     * @param sourceRoot the module's {@code src/test/java} directory
     * @param basePackage the package path below it that the scan covers, for example {@code de/planmarshall/core}
     * @param exceptions the simple names of the classes whose hits are accepted, each mapped to the reason: its
     *            literal opens no such file, or the check is the one the rule names as its exception
     * @return the files read and the violations: every hit outside the excepted classes, every exception without a
     *         reason and every exception that covers no hit; a package that holds no test source is a violation too
     */
    public static Scan scan(Path sourceRoot, String basePackage, Map<String, String> exceptions) {
        var base = sourceRoot.resolve(basePackage);
        if (!Files.isDirectory(base)) {
            return new Scan(0, List.of(basePackage + ": no test source was scanned"));
        }
        var files = new TreeMap<String, Path>();
        try (Stream<Path> walk = Files.walk(base)) {
            walk.filter(Files::isRegularFile)
                    .filter(file -> file.toString().endsWith(JAVA_SUFFIX))
                    .forEach(file -> files.put(sourceRoot.relativize(file).toString().replace('\\', '/'), file));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        if (files.isEmpty()) {
            return new Scan(0, List.of(basePackage + ": no test source was scanned"));
        }
        var violations = new ArrayList<String>();
        var used = new TreeSet<String>();
        files.forEach((path, file) -> {
            var hits = scanSource(path, read(file));
            var name = simpleName(path);
            if (hits.isEmpty()) {
                return;
            }
            if (exceptions.containsKey(name)) {
                used.add(name);
            } else {
                violations.addAll(hits);
            }
        });
        new TreeMap<>(exceptions).forEach((name, reason) -> {
            if (reason == null || reason.isBlank()) {
                violations.add(name + ": the exception gives no reason");
            } else if (!used.contains(name)) {
                violations.add(name + ": the exception covers no hit and is removed");
            }
        });
        return new Scan(files.size(), violations);
    }

    /**
     * @param scan the result of a scan
     * @return the empty text for a scan without a violation, else what to do instead with ADR 016 and the violations,
     *         one per line; a guard compares it with the empty text, so a failure prints it
     */
    public static String report(Scan scan) {
        if (scan.violations().isEmpty()) {
            return "";
        }
        return scan.violations().size() + " finding(s): a test opens no document of the specification (below doc: "
                + String.join(", ", new TreeSet<>(DOCUMENTS)) + "), because a pull request that"
                + " changes only those skips the build (ADR"
                + " doc/adr/016-schemas-are-files-of-the-implementing-module.adoc, Own inputs only). Hold the list or"
                + " the value as a literal in the test and name its section in a comment; a class whose literal opens"
                + " no such file is excepted by its name with the reason.\n    "
                + String.join("\n    ", scan.violations());
    }

    /**
     * @param path the path of the source below the source root, for the report
     * @param source the source text
     * @return one line per string literal of the source that is a hit, with its line and the form of the hit
     */
    static List<String> scanSource(String path, String source) {
        var view = CodeView.of(source).view();
        var hits = new ArrayList<String>();
        var open = view.indexOf('"');
        while (open >= 0) {
            var close = view.indexOf('"', open + 1);
            if (close < 0) {
                break;
            }
            var literal = new Literal(open, close, value(source, open, close));
            form(view, source, literal).ifPresent(form -> hits.add(
                    path + ":" + CodeView.lineAt(source, literal.open()) + ": \"" + literal.value() + "\" " + form));
            open = view.indexOf('"', close + 1);
        }
        return hits;
    }

    /** One string literal of a source: the indices of its quotes and its value with {@code /} as the separator. */
    private record Literal(int open, int close, String value) {
    }

    private static Optional<String> form(String view, String source, Literal literal) {
        var call = enclosingCall(view, literal.open());
        if (call.startsWith("@") && DISPLAY_ANNOTATIONS.contains(lastName(call.substring(1)))) {
            return Optional.empty();
        }
        var value = literal.value();
        var named = NAMED.matcher(value);
        if (named.find()) {
            return Optional.of("names doc/" + named.group(1));
        }
        var base = value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
        var bare = DOC.equals(base);
        if (!bare && !base.endsWith("/" + DOC)) {
            return Optional.empty();
        }
        var climbs = bare ? followsAClimb(view, source, literal.open()) : CLIMB.matcher(base).matches();
        if (!climbs && !isPathCall(call)) {
            return Optional.empty();
        }
        return formOfTheRest(view, source, literal.close(), climbs);
    }

    /** @return whether the argument before a bare {@code doc} is a literal that only climbs, as {@code ".."} does */
    private static boolean followsAClimb(String view, String source, int open) {
        var index = open - 1;
        while (index >= 0 && Character.isWhitespace(view.charAt(index))) {
            index--;
        }
        if (index < 0 || view.charAt(index) != ',') {
            return false;
        }
        index--;
        while (index >= 0 && Character.isWhitespace(view.charAt(index))) {
            index--;
        }
        if (index < 0 || view.charAt(index) != '"') {
            return false;
        }
        var before = view.lastIndexOf('"', index - 1);
        return before >= 0 && CLIMB.matcher(value(source, before, index) + "/" + DOC).matches();
    }

    /** Decides a literal that ends in {@code doc} by what follows it. */
    private static Optional<String> formOfTheRest(String view, String source, int close, boolean climbs) {
        var next = nextElement(view, close);
        if (next < 0) {
            return climbs ? Optional.of("names doc as a base, with the rest left to a later call") : Optional.empty();
        }
        if (view.charAt(next) != '"') {
            return Optional.of("names doc with a rest that is no literal");
        }
        var end = view.indexOf('"', next + 1);
        if (end < 0) {
            return Optional.empty();
        }
        var rest = value(source, next, end);
        var first = rest.startsWith("/") ? rest.substring(1) : rest;
        var segment = first.contains("/") ? first.substring(0, first.indexOf('/')) : first;
        return DOCUMENTS.contains(segment) ? Optional.of("names doc and " + segment + " as separate segments")
                : Optional.empty();
    }

    /**
     * @return the index at which the element after a literal starts: the next argument, the argument of a chained
     *         {@code resolve}, or the operand of a concatenation; {@code -1} when the literal ends its path
     */
    private static int nextElement(String view, int close) {
        var index = skipSpace(view, close + 1);
        if (index >= view.length()) {
            return -1;
        }
        var current = view.charAt(index);
        if (current == ',' || current == '+') {
            return skipSpace(view, index + 1);
        }
        if (current != ')') {
            return -1;
        }
        var chained = CHAINED.matcher(view);
        chained.region(index + 1, view.length());
        return chained.lookingAt() && chained.end() < view.length() && view.charAt(chained.end()) != ')'
                ? chained.end()
                : -1;
    }

    /**
     * @return the name before the parenthesis a literal stands in, with its qualifier and with a leading {@code @} for
     *         an annotation; the empty text when the literal stands in none
     */
    private static String enclosingCall(String view, int position) {
        var depth = 0;
        for (var index = position - 1; index >= 0; index--) {
            var current = view.charAt(index);
            if (current == ';' || (current == '(' && depth == 0)) {
                return current == ';' ? "" : nameBefore(view, index);
            }
            if (current == ')') {
                depth++;
            } else if (current == '(') {
                depth--;
            }
        }
        return "";
    }

    private static String nameBefore(String view, int parenthesis) {
        var end = parenthesis;
        while (end > 0 && Character.isWhitespace(view.charAt(end - 1))) {
            end--;
        }
        var start = end;
        while (start > 0 && isNamePart(view.charAt(start - 1))) {
            start--;
        }
        var name = view.substring(start, end);
        return start > 0 && view.charAt(start - 1) == '@' ? "@" + name : name;
    }

    private static boolean isNamePart(char current) {
        return Character.isJavaIdentifierPart(current) || current == '.';
    }

    private static boolean isPathCall(String call) {
        return PATH_CALLS.contains(call) || PATH_CALLS.contains(lastName(call))
                || PATH_CALLS.stream().anyMatch(known -> known.contains(".") && call.endsWith("." + known));
    }

    private static String lastName(String qualified) {
        return qualified.substring(qualified.lastIndexOf('.') + 1);
    }

    private static int skipSpace(String view, int from) {
        var index = from;
        while (index < view.length() && Character.isWhitespace(view.charAt(index))) {
            index++;
        }
        return index;
    }

    /**
     * @return the content between two quotes as the path it names: a backslash of either spelling read as the
     *         separator {@code /}, without the segments that name no directory ({@code .}, an empty one), and with a
     *         step back ({@code ..}) taken where a directory stands before it; a first and a last {@code /} stay
     */
    private static String value(String source, int open, int close) {
        var text = source.substring(open + 1, close).replace("\\\\", "/").replace('\\', '/');
        var segments = new ArrayList<String>();
        for (var segment : text.split("/")) {
            if (UP.equals(segment) && !segments.isEmpty() && !UP.equals(segments.getLast())) {
                segments.removeLast();
            } else if (!segment.isEmpty() && !".".equals(segment)) {
                segments.add(segment);
            }
        }
        var path = String.join("/", segments);
        return (text.startsWith("/") ? "/" : "") + path + (text.endsWith("/") && !path.isEmpty() ? "/" : "");
    }

    private static String simpleName(String path) {
        var file = path.substring(path.lastIndexOf('/') + 1);
        return file.endsWith(JAVA_SUFFIX) ? file.substring(0, file.length() - JAVA_SUFFIX.length()) : file;
    }

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
