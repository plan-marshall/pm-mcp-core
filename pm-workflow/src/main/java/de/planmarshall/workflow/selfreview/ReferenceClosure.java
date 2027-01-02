/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;


import lombok.experimental.UtilityClass;

import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.sanity.SurfacerSelection;

/**
 * The files of the footprint that name something that changed since the last reviewed round: a line an edit in another
 * file made stale stands in a file the edit did not touch.
 *
 * @since 0.1
 */
@UtilityClass
class ReferenceClosure {

    /** The name of the candidates. */
    static final String DETECTOR = "reference_closure";

    private static final Pattern WORD = Pattern.compile("[\\p{L}_$][\\p{L}\\p{N}_$]*");
    private static final Pattern PATH = Pattern.compile("[\\p{L}\\p{N}_$./-]+");
    private static final int LISTED_LINES = 5;

    /**
     * @param footprint the files of the footprint at the head
     * @param paths     the paths that changed since the last reviewed round
     * @param symbols   the symbols whose declaration changed since
     * @return one candidate per file that names one of them, ordered by path; the file that declares a symbol names it
     *         by its nature and is none for it
     */
    static List<SurfaceCandidate> of(List<ChangedContent> footprint, Collection<String> paths,
            Collection<DeclaredSymbol> symbols) {
        var declaredIn = symbols.stream().collect(Collectors.groupingBy(DeclaredSymbol::name,
                Collectors.mapping(DeclaredSymbol::path, Collectors.toSet())));
        var candidates = new ArrayList<SurfaceCandidate>();
        for (var file : footprint) {
            var text = file.atHead();
            if (text.isEmpty()) {
                continue;
            }
            var named = new TreeMap<String, TreeSet<Integer>>();
            var lines = text.get().split("\n", -1);
            for (var index = 0; index < lines.length; index++) {
                readSymbols(file.path(), lines[index], index + 1, declaredIn, named);
                readPaths(file.path(), lines[index], index + 1, paths, named);
            }
            if (!named.isEmpty()) {
                candidates.add(candidate(file.path(), named));
            }
        }
        return candidates.stream().sorted((left, right) -> left.path().compareTo(right.path())).toList();
    }

    private static void readSymbols(String path, String line, int number,
            Map<String, Set<String>> declaredIn, Map<String, TreeSet<Integer>> named) {
        var word = WORD.matcher(line);
        while (word.find()) {
            var declaring = declaredIn.get(word.group());
            if (declaring != null && !declaring.contains(path)
                    && (!isProse(path) || isCode(line, word.start(), word.end()))) {
                named.computeIfAbsent(word.group(), _ -> new TreeSet<>()).add(number);
            }
        }
    }

    private static boolean isProse(String path) {
        return SurfacerSelection.ASCIIDOC.equals(SurfacerSelection.contentClassOf(path)) || path.endsWith(".md");
    }

    /**
     * Whether a word of a document is written as a symbol: in backticks, as a call, or in a form no word of the
     * language has. A method called {@code of} would else be named by every sentence.
     */
    private static boolean isCode(String line, int start, int end) {
        var word = line.substring(start, end);
        return line.startsWith("(", end) || !word.equals(word.toLowerCase(Locale.ROOT)) || word.contains("_")
                || line.substring(0, start).chars().filter(character -> character == '`').count() % 2 == 1;
    }

    private static void readPaths(String path, String line, int number, Collection<String> changed,
            Map<String, TreeSet<Integer>> named) {
        var token = PATH.matcher(line);
        while (token.find()) {
            for (var target : changed) {
                if (!target.equals(path) && names(withoutFullStop(token.group()), target)
                        && (isPath(token.group()) || isWrittenAsPath(line, token.start(), token.end()))) {
                    named.computeIfAbsent(target, _ -> new TreeSet<>()).add(number);
                }
            }
        }
    }

    private static String withoutFullStop(String token) {
        var end = token.length();
        while (end > 0 && (token.charAt(end - 1) == '.' || token.charAt(end - 1) == '/')) {
            end--;
        }
        return token.substring(0, end);
    }

    /** Whether a path written in a text, relative or not, behind an attribute or absolute, can name the target. */
    private static boolean names(String written, String target) {
        var name = written;
        while (name.startsWith("./") || name.startsWith("../") || name.startsWith("/")) {
            name = name.startsWith("/") ? name.substring(1) : name.substring(name.indexOf('/') + 1);
        }
        return target.equals(name) || target.endsWith("/" + name);
    }

    private static boolean isPath(String written) {
        return written.contains("/") || withoutFullStop(written).contains(".");
    }

    /** Whether a single word is written as the name of a file: as the target of a link or between quotation marks. */
    private static boolean isWrittenAsPath(String line, int start, int end) {
        return line.startsWith("[", end) && line.substring(0, start).endsWith(":")
                || start > 0 && end < line.length() && "`\"'".indexOf(line.charAt(start - 1)) >= 0
                && line.charAt(start - 1) == line.charAt(end);
    }

    private static SurfaceCandidate candidate(String path, Map<String, TreeSet<Integer>> named) {
        var first = named.values().stream().mapToInt(TreeSet::first).min().orElseThrow();
        var reason = named.entrySet().stream().map(entry -> entry.getKey() + " in line " + entry.getValue().stream()
                .limit(LISTED_LINES).map(String::valueOf).collect(Collectors.joining(", "))
                + (entry.getValue().size() > LISTED_LINES ? " and later" : "")).collect(Collectors.joining("; "));
        return SurfaceCandidate.atHead(DETECTOR, path, new LineRange(first, first), String.join(", ", named.keySet()),
                "names what changed since the last reviewed round: " + reason);
    }
}
