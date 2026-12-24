/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The ADR number confirmation at landing (Phase Workflows § ADR Number at Landing): a free number is kept, an ADR
 * updated rather than added keeps its number, and a taken number gets the next number free on the base and among the
 * plan's other new ADRs.
 * <p>
 * The confirmation is pure: the new ADRs, the base's numbers, the plan's changed files and their text enter as values.
 * A renumbered ADR's file is renamed, its title is rewritten and every reference to it in the plan's changed files is
 * rewritten; a number in prose that names no ADR path is listed as an unresolved reference and never blocks. The git
 * commit and push of the renaming are owed to {@code plan-marshall-mcp}; here the value is computed.
 *
 * @since 0.1
 */
@UtilityClass
@SuppressWarnings("java:S1075") // repository-relative ADR paths use '/' as their fixed separator
public class AdrLandingNumbers {

    private static final Pattern ADR_FILE_NAME = Pattern.compile("^(\\d{3})-([a-z0-9][a-z0-9-]*)\\.adoc$");
    private static final Pattern ADR_MENTION = Pattern.compile("\\bADR(?:(\\s+)([a-z][a-z0-9-]*))?([ -]?)(\\d{1,3})\\b");
    private static final Pattern ADR_TITLE = Pattern.compile("^= ADR (?:([a-z][a-z0-9-]*) )?(\\d+): (.*)$");
    private static final Pattern ADR_ID_NUMBER = Pattern.compile("\"adr_id\"(\\s*):(\\s*)\"(\\d{1,3})\"");
    private static final Pattern LINK_MACRO = Pattern.compile("(?:link|xref):([^\\s\\[\\]]+)\\[([^\\]]*)\\]");
    private static final int MAX_NUMBER = 999;

    /**
     * A number taken in an ADR directory on the base branch.
     *
     * @param directory  the repository-relative ADR directory
     * @param number     the number taken there
     * @param baseCommit the base commit that holds the number
     */
    public record BaseNumber(String directory, int number, String baseCommit) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the directory or commit is blank or the number is out of range
         */
        public BaseNumber {
            Objects.requireNonNull(directory, "directory");
            Objects.requireNonNull(baseCommit, "baseCommit");
            if (directory.isBlank() || baseCommit.isBlank()) {
                throw new IllegalArgumentException("a base number names its directory and base commit");
            }
            requireNumber(number);
        }
    }

    /**
     * A new ADR the plan added, with its provisional number.
     *
     * @param path   the repository-relative file path {@code <dir>/NNN-<slug>.adoc}
     * @param number the provisional number, matching the file name
     */
    public record NewAdr(String path, int number) {

        /**
         * @throws NullPointerException     if the path is {@code null}
         * @throws IllegalArgumentException if the path is not an ADR file of that number
         */
        public NewAdr {
            Objects.requireNonNull(path, "path");
            requireNumber(number);
            var fileName = fileName(path);
            var matcher = ADR_FILE_NAME.matcher(fileName);
            if (!matcher.matches() || Integer.parseInt(matcher.group(1)) != number) {
                throw new IllegalArgumentException(
                        "a new ADR names its number in NNN-slug.adoc form: " + path);
            }
            directory(path);
        }
    }

    /**
     * One changed file of the plan, with the ADR number it holds when it is an ADR file.
     *
     * @param path      the repository-relative changed path
     * @param adrNumber the number of an ADR file that the plan updated rather than added; {@code null} otherwise
     * @param text      the file's text
     */
    public record PlanFile(String path, @Nullable Integer adrNumber, String text) {

        /**
         * @throws NullPointerException     if the path or text is {@code null}
         * @throws IllegalArgumentException if the path is blank or the ADR number is out of range
         */
        public PlanFile {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(text, "text");
            if (path.isBlank()) {
                throw new IllegalArgumentException("a changed file names its path");
            }
            if (adrNumber != null) {
                requireNumber(adrNumber);
            }
        }
    }

    /**
     * One renumbered ADR.
     *
     * @param pathBefore   the path before the renumbering
     * @param pathAfter    the path after the renumbering
     * @param numberBefore the provisional number before
     * @param numberAfter  the number after
     * @param baseCommit   the base commit that held the taken number; {@code null} when the clash was only among the
     *                     plan's new ADRs
     */
    @Builder
    public record Renumbered(String pathBefore, String pathAfter, int numberBefore, int numberAfter,
    @Nullable String baseCommit) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Renumbered {
            Objects.requireNonNull(pathBefore, "pathBefore");
            Objects.requireNonNull(pathAfter, "pathAfter");
        }
    }

    /**
     * One changed file with its rewritten text.
     *
     * @param pathBefore the path before any renumbering
     * @param pathAfter  the path after any renumbering
     * @param text       the rewritten text
     */
    public record RewrittenFile(String pathBefore, String pathAfter, String text) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public RewrittenFile {
            Objects.requireNonNull(pathBefore, "pathBefore");
            Objects.requireNonNull(pathAfter, "pathAfter");
            Objects.requireNonNull(text, "text");
        }
    }

    /**
     * A number in prose that names no ADR path and could not be rewritten.
     *
     * @param file   the changed file
     * @param line   the one-based line number of the reference
     * @param number the old ADR number in the prose
     * @param text   the line text
     */
    @Builder
    public record UnresolvedReference(String file, int line, int number, String text) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public UnresolvedReference {
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(text, "text");
        }
    }

    /**
     * The result of the number confirmation.
     *
     * @param adrRenumbered        every renumbered ADR
     * @param rewrittenFiles       every changed file with its rewritten text and path
     * @param unresolvedReferences the prose references to a renumbered number that name no ADR path
     */
    public record Confirmation(List<Renumbered> adrRenumbered, List<RewrittenFile> rewrittenFiles,
    List<UnresolvedReference> unresolvedReferences) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Confirmation {
            adrRenumbered = List.copyOf(Objects.requireNonNull(adrRenumbered, "adrRenumbered"));
            rewrittenFiles = List.copyOf(Objects.requireNonNull(rewrittenFiles, "rewrittenFiles"));
            unresolvedReferences = List.copyOf(Objects.requireNonNull(unresolvedReferences, "unresolvedReferences"));
        }
    }

    /**
     * Confirms every new ADR number against the base and among the plan's new ADRs, and rewrites titles and
     * references over the plan's changed files.
     *
     * @param newAdrs     the new ADRs the plan added
     * @param baseNumbers the numbers held in each ADR directory on the base
     * @param planNumbers the plan's changed files, carrying the ADR number of an updated ADR
     * @return the renumberings, rewritten files and unresolved references
     */
    public static Confirmation confirm(List<NewAdr> newAdrs, List<BaseNumber> baseNumbers, List<PlanFile> planNumbers) {
        Objects.requireNonNull(newAdrs, "newAdrs");
        Objects.requireNonNull(baseNumbers, "baseNumbers");
        Objects.requireNonNull(planNumbers, "planNumbers");
        var baseByDirectory = baseByDirectory(baseNumbers);
        var usedByDirectory = usedByDirectory(baseByDirectory);
        var reservedNewByDirectory = reservedNewByDirectory(newAdrs);
        var updatedNumbers = updatedNumbers(planNumbers, newAdrs, usedByDirectory);
        var renumbered = allocateRenumberings(newAdrs, baseByDirectory, usedByDirectory, reservedNewByDirectory);
        var byPath = new LinkedHashMap<String, Renumbered>();
        for (var renumbering : renumbered) {
            byPath.put(renumbering.pathBefore(), renumbering);
        }
        var rewrittenFiles = new ArrayList<RewrittenFile>();
        var unresolved = new ArrayList<UnresolvedReference>();
        for (var file : planNumbers) {
            var pathAfter = byPath.containsKey(file.path()) ? byPath.get(file.path()).pathAfter() : file.path();
            var rewrittenText = rewriteText(file.path(), file.text(), renumbered,
                    byPath.containsKey(file.path()), unresolved, updatedNumbers);
            rewrittenFiles.add(new RewrittenFile(file.path(), pathAfter, rewrittenText));
        }
        return new Confirmation(renumbered, rewrittenFiles, unresolved);
    }

    /**
     * Reads the number an ADR file is named by. The form {@code NNN-<slug>.adoc} is stated here alone; every reader of
     * ADR files takes it from this method.
     *
     * @param fileName the name of a file, without its directory
     * @return the number of the ADR file; empty when the name is not of the form {@code NNN-<slug>.adoc}
     */
    public static Optional<Integer> fileNumber(String fileName) {
        var matcher = ADR_FILE_NAME.matcher(Objects.requireNonNull(fileName, "fileName"));
        return matcher.matches() ? Optional.of(Integer.parseInt(matcher.group(1))) : Optional.empty();
    }

    /**
     * Reads the title an ADR states behind its number in the title line {@code = ADR [<qualifier> ]<number>: <title>}.
     *
     * @param titleLine the first line of an ADR file, without its line end
     * @return the title behind the number; empty when the line is not of that form
     */
    public static Optional<String> titleText(String titleLine) {
        var matcher = ADR_TITLE.matcher(Objects.requireNonNull(titleLine, "titleLine"));
        return matcher.matches() ? Optional.of(matcher.group(3)) : Optional.empty();
    }

    private static Map<String, Map<Integer, String>> baseByDirectory(List<BaseNumber> baseNumbers) {
        var baseByDirectory = new LinkedHashMap<String, Map<Integer, String>>();
        for (var base : baseNumbers) {
            baseByDirectory.computeIfAbsent(base.directory(), key -> new LinkedHashMap<>())
                    .put(base.number(), base.baseCommit());
        }
        return baseByDirectory;
    }

    private static Map<String, Set<Integer>> usedByDirectory(Map<String, Map<Integer, String>> baseByDirectory) {
        var usedByDirectory = new LinkedHashMap<String, Set<Integer>>();
        for (var entry : baseByDirectory.entrySet()) {
            usedByDirectory.put(entry.getKey(), new TreeSet<>(entry.getValue().keySet()));
        }
        return usedByDirectory;
    }

    private static Map<String, Set<Integer>> reservedNewByDirectory(List<NewAdr> newAdrs) {
        var reservedNewByDirectory = new LinkedHashMap<String, Set<Integer>>();
        for (var adr : newAdrs) {
            reservedNewByDirectory.computeIfAbsent(directory(adr.path()), key -> new TreeSet<>()).add(adr.number());
        }
        return reservedNewByDirectory;
    }

    private static Set<Integer> updatedNumbers(List<PlanFile> planNumbers, List<NewAdr> newAdrs,
            Map<String, Set<Integer>> usedByDirectory) {
        var newPaths = new HashSet<String>();
        for (var adr : newAdrs) {
            newPaths.add(adr.path());
        }
        var updatedNumbers = new HashSet<Integer>();
        for (var file : planNumbers) {
            if (file.adrNumber() != null && !newPaths.contains(file.path())) {
                usedByDirectory.computeIfAbsent(directory(file.path()), key -> new TreeSet<>())
                        .add(file.adrNumber());
                updatedNumbers.add(file.adrNumber());
            }
        }
        return updatedNumbers;
    }

    private static List<Renumbered> allocateRenumberings(List<NewAdr> newAdrs,
            Map<String, Map<Integer, String>> baseByDirectory, Map<String, Set<Integer>> usedByDirectory,
            Map<String, Set<Integer>> reservedNewByDirectory) {
        var renumbered = new ArrayList<Renumbered>();
        var orderedNew = new ArrayList<>(newAdrs);
        orderedNew.sort(Comparator.comparing(NewAdr::path));
        for (var adr : orderedNew) {
            var dir = directory(adr.path());
            var baseHeld = baseByDirectory.getOrDefault(dir, Map.of());
            var used = usedByDirectory.computeIfAbsent(dir, key -> new TreeSet<>());
            var number = adr.number();
            if (used.contains(number)) {
                var next = nextFreeNumber(number, used, reservedNewByDirectory.getOrDefault(dir, Set.of()));
                if (next > MAX_NUMBER) {
                    throw new IllegalArgumentException("no free ADR number above " + number + " in " + dir);
                }
                var slug = fileName(adr.path()).substring(4);
                var newPath = dir + "/" + formatNumber(next) + "-" + slug;
                renumbered.add(new Renumbered(adr.path(), newPath, number, next, baseHeld.get(number)));
                used.add(next);
            } else {
                used.add(number);
            }
        }
        return renumbered;
    }

    private static int nextFreeNumber(int number, Set<Integer> used, Set<Integer> reservedNew) {
        var next = number + 1;
        while (next <= MAX_NUMBER && (used.contains(next) || reservedNew.contains(next))) {
            next++;
        }
        return next;
    }

    private static String rewriteText(String path, String text, List<Renumbered> renumbered, boolean renumberedAdr,
            List<UnresolvedReference> unresolved, Set<Integer> updatedNumbers) {
        if (renumbered.isEmpty()) {
            return text;
        }
        var lines = text.split("\n", -1);
        var out = new StringBuilder();
        var adrFile = ADR_FILE_NAME.matcher(fileName(path)).matches();
        for (var index = 0; index < lines.length; index++) {
            if (index > 0) {
                out.append('\n');
            }
            var line = lines[index];
            if (adrFile && index == 0 && isTitleLine(line)) {
                out.append(renumberedAdr ? rewriteTitle(path, line, renumbered) : line);
            } else {
                out.append(rewriteLine(path, index + 1, line, renumbered, unresolved, updatedNumbers));
            }
        }
        return out.toString();
    }

    private static boolean isTitleLine(String line) {
        var content = line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
        return ADR_TITLE.matcher(content).matches();
    }

    private static String rewriteTitle(String path, String line, List<Renumbered> renumbered) {
        var carriageReturn = line.endsWith("\r");
        var content = carriageReturn ? line.substring(0, line.length() - 1) : line;
        var title = ADR_TITLE.matcher(content);
        title.matches();
        var qualifier = title.group(1);
        var newNumber = titleNumber(path, Integer.parseInt(title.group(2)), qualifier, renumbered);
        if (newNumber == null) {
            return line;
        }
        var qualified = qualifier == null ? "" : qualifier + " ";
        return "= ADR " + qualified + formatNumber(newNumber) + ": " + title.group(3)
                + (carriageReturn ? "\r" : "");
    }

    private static @Nullable Integer titleNumber(String path, int oldNumber, @Nullable String qualifier,
            List<Renumbered> renumbered) {
        for (var renumbering : renumbered) {
            if (renumbering.pathBefore().equals(path)) {
                return renumbering.numberAfter();
            }
        }
        for (var renumbering : renumbered) {
            if (renumbering.numberBefore() == oldNumber && (qualifier == null
                    || qualifier.equals(directoryQualifier(renumbering)))) {
                return renumbering.numberAfter();
            }
        }
        return null;
    }

    private static String rewriteLine(String path, int lineNumber, String original, List<Renumbered> renumbered,
            List<UnresolvedReference> unresolved, Set<Integer> updatedNumbers) {
        var context = new RewriteContext(path, lineNumber, original, renumbered, unresolved, updatedNumbers);
        var onLine = new LinkedHashSet<Renumbered>();
        var rewritten = replaceReferences(context, onLine);
        rewritten = rewriteAdrIdNumbers(context, rewritten);
        var links = linkSpans(rewritten);
        var matcher = ADR_MENTION.matcher(rewritten);
        var replaced = new StringBuffer();
        while (matcher.find()) {
            var digits = matcher.group(4);
            var number = Integer.parseInt(digits);
            var qualifier = matcher.group(2);
            var newNumber = mentionNewNumber(context, rewritten, matcher, links, onLine, number, qualifier);
            if (newNumber != null) {
                var qualified = qualifier == null ? "" : matcher.group(1) + qualifier;
                var replacement = "ADR" + qualified + matcher.group(3) + formatNumberLike(digits, newNumber);
                matcher.appendReplacement(replaced, Matcher.quoteReplacement(replacement));
            } else {
                matcher.appendReplacement(replaced, Matcher.quoteReplacement(matcher.group(0)));
            }
        }
        matcher.appendTail(replaced);
        return replaced.toString();
    }

    private static @Nullable Integer mentionNewNumber(RewriteContext context, String rewritten, Matcher matcher,
            List<LinkSpan> links, Set<Renumbered> onLine, int number, @Nullable String qualifier) {
        var link = linkContaining(links, matcher.start(), matcher.end());
        if (link != null) {
            return renumberingForTarget(link.target(), context.renumbered())
                    .filter(renumbering -> renumbering.numberBefore() == number)
                    .map(Renumbered::numberAfter).orElse(null);
        }
        var candidates = onLine.stream().filter(renumbering -> renumbering.numberBefore() == number)
                .filter(renumbering -> qualifier == null
                        || qualifier.equals(directoryQualifier(renumbering)))
                .toList();
        if (candidates.size() == 1) {
            return candidates.getFirst().numberAfter();
        }
        if (candidates.size() > 1) {
            var nearest = nearestCandidateNumber(rewritten.substring(0, matcher.start()), candidates);
            if (nearest != null) {
                return nearest;
            }
        }
        if (renumberedMatchesNumberAndQualifier(context.renumbered(), number, qualifier)) {
            addUnresolved(context.unresolved(),
                    new UnresolvedReference(context.path(), context.lineNumber(), number, context.original()));
        }
        return null;
    }

    private static @Nullable Integer nearestCandidateNumber(String prefix, List<Renumbered> candidates) {
        Renumbered nearest = null;
        var nearestIndex = -1;
        for (var candidate : candidates) {
            var index = prefix.lastIndexOf(stemOf(candidate.pathAfter()));
            if (index > nearestIndex) {
                nearest = candidate;
                nearestIndex = index;
            }
        }
        return nearest != null && nearestIndex >= 0 ? nearest.numberAfter() : null;
    }

    private static boolean renumberedMatchesNumberAndQualifier(List<Renumbered> renumbered, int number,
            @Nullable String qualifier) {
        return renumbered.stream().anyMatch(renumbering -> renumbering.numberBefore() == number
                && (qualifier == null || qualifier.equals(directoryQualifier(renumbering))));
    }

    private static String replaceReferences(RewriteContext context, Set<Renumbered> onLine) {
        var original = context.original();
        var renumbered = context.renumbered();
        var stems = renumbered.stream().map(AdrLandingNumbers::stem).distinct().sorted(
                Comparator.comparingInt(String::length).reversed()).toList();
        if (stems.isEmpty()) {
            return original;
        }
        var alternation = stems.stream().map(Pattern::quote).collect(Collectors.joining("|"));
        var pattern = Pattern.compile("(?<![A-Za-z0-9-])(?:" + alternation + ")(?![A-Za-z0-9-])");
        var matcher = pattern.matcher(original);
        var replaced = new StringBuffer();
        while (matcher.find()) {
            var oldStem = matcher.group();
            var candidates = renumbered.stream().filter(r -> stem(r).equals(oldStem)).toList();
            var prefix = original.substring(0, matcher.start());
            var chosen = selectRenumbering(prefix, candidates);
            if (chosen.isPresent()) {
                onLine.add(chosen.get());
                matcher.appendReplacement(replaced, Matcher.quoteReplacement(stemOf(chosen.get().pathAfter())));
            } else {
                if (isAmbiguousReference(prefix, candidates)) {
                    addUnresolved(context.unresolved(), new UnresolvedReference(context.path(),
                            context.lineNumber(), candidates.getFirst().numberBefore(), original));
                }
                matcher.appendReplacement(replaced, Matcher.quoteReplacement(matcher.group(0)));
            }
        }
        matcher.appendTail(replaced);
        return replaced.toString();
    }

    private static Optional<Renumbered> selectRenumbering(String prefix, List<Renumbered> candidates) {
        var trailing = trailingPathSegments(prefix);
        if (trailing.isEmpty()) {
            return candidates.size() == 1 ? Optional.of(candidates.getFirst()) : Optional.empty();
        }
        Renumbered chosen = null;
        for (var candidate : candidates) {
            if (directoryMatchesTrailing(candidate, trailing)) {
                if (chosen != null) {
                    return Optional.empty();
                }
                chosen = candidate;
            }
        }
        return Optional.ofNullable(chosen);
    }

    private static boolean isAmbiguousReference(String prefix, List<Renumbered> candidates) {
        var trailing = trailingPathSegments(prefix);
        if (trailing.isEmpty()) {
            return candidates.size() > 1;
        }
        return candidates.stream().filter(candidate -> directoryMatchesTrailing(candidate, trailing)).count() > 1;
    }

    private static boolean directoryMatchesTrailing(Renumbered candidate, List<String> trailing) {
        var directorySegments = pathSegments(directory(candidate.pathBefore()));
        if (directorySegments.size() < trailing.size()) {
            return false;
        }
        var offset = directorySegments.size() - trailing.size();
        for (var index = 0; index < trailing.size(); index++) {
            if (!directorySegments.get(offset + index).equals(trailing.get(index))) {
                return false;
            }
        }
        return true;
    }

    private static List<LinkSpan> linkSpans(String text) {
        var links = new ArrayList<LinkSpan>();
        var matcher = LINK_MACRO.matcher(text);
        while (matcher.find()) {
            links.add(new LinkSpan(matcher.start(2), matcher.end(2), matcher.group(1)));
        }
        return links;
    }

    private static @Nullable LinkSpan linkContaining(List<LinkSpan> links, int start, int end) {
        for (var link : links) {
            if (start >= link.labelStart() && end <= link.labelEnd()) {
                return link;
            }
        }
        return null;
    }

    private static Optional<Renumbered> renumberingForTarget(String target, List<Renumbered> renumbered) {
        var pathPart = target;
        var fragment = pathPart.indexOf('#');
        if (fragment >= 0) {
            pathPart = pathPart.substring(0, fragment);
        }
        var targetSegments = pathSegments(pathPart);
        if (targetSegments.isEmpty()) {
            return Optional.empty();
        }
        Renumbered match = null;
        for (var renumbering : renumbered) {
            if (matchesSuffix(targetSegments, pathSegments(renumbering.pathAfter()))) {
                if (match != null) {
                    return Optional.empty();
                }
                match = renumbering;
            }
        }
        return Optional.ofNullable(match);
    }

    private static boolean matchesSuffix(List<String> needle, List<String> haystack) {
        if (needle.isEmpty() || needle.size() > haystack.size()) {
            return false;
        }
        var offset = haystack.size() - needle.size();
        for (var index = 0; index < needle.size(); index++) {
            if (!needle.get(index).equals(haystack.get(offset + index))) {
                return false;
            }
        }
        return true;
    }

    private static List<String> pathSegments(String path) {
        return Arrays.stream(path.split("/")).filter(segment -> !segment.isEmpty() && !".".equals(segment)
                && !"..".equals(segment)).toList();
    }

    private static String directoryQualifier(Renumbered renumbering) {
        var segments = pathSegments(directory(renumbering.pathBefore()));
        return segments.isEmpty() ? "" : segments.getLast();
    }

    private static List<String> trailingPathSegments(String prefix) {
        var start = prefix.length();
        while (start > 0) {
            var character = prefix.charAt(start - 1);
            if (character == '/' || character == '.' || character == '_' || character == '-'
                    || Character.isLetterOrDigit(character)) {
                start--;
            } else {
                break;
            }
        }
        var segments = new ArrayList<String>();
        for (var segment : prefix.substring(start).split("/")) {
            if (!segment.isEmpty() && !".".equals(segment) && !"..".equals(segment)) {
                segments.add(segment);
            }
        }
        return segments;
    }

    private static String rewriteAdrIdNumbers(RewriteContext context, String rewritten) {
        var matcher = ADR_ID_NUMBER.matcher(rewritten);
        var replaced = new StringBuffer();
        while (matcher.find()) {
            var digits = matcher.group(3);
            var number = Integer.parseInt(digits);
            Integer newNumber = null;
            var candidates = context.renumbered().stream()
                    .filter(renumbering -> renumbering.numberBefore() == number).toList();
            if (candidates.size() == 1 && !context.updatedNumbers().contains(number)) {
                newNumber = candidates.getFirst().numberAfter();
            } else if (!candidates.isEmpty()) {
                addUnresolved(context.unresolved(), new UnresolvedReference(context.path(),
                        context.lineNumber(), number, context.original()));
            }
            if (newNumber != null) {
                var replacement = "\"adr_id\"" + matcher.group(1) + ":" + matcher.group(2) + "\""
                        + formatNumberLike(digits, newNumber) + "\"";
                matcher.appendReplacement(replaced, Matcher.quoteReplacement(replacement));
            } else {
                matcher.appendReplacement(replaced, Matcher.quoteReplacement(matcher.group(0)));
            }
        }
        matcher.appendTail(replaced);
        return replaced.toString();
    }

    @Builder
    private record RewriteContext(String path, int lineNumber, String original, List<Renumbered> renumbered,
    List<UnresolvedReference> unresolved, Set<Integer> updatedNumbers) {
    }

    private record LinkSpan(int labelStart, int labelEnd, String target) {
    }

    private static String stem(Renumbered renumbering) {
        return stemOf(renumbering.pathBefore());
    }

    private static String stemOf(String path) {
        var name = fileName(path);
        return name.substring(0, name.length() - ".adoc".length());
    }

    private static void addUnresolved(List<UnresolvedReference> unresolved, UnresolvedReference reference) {
        var present = unresolved.stream().anyMatch(existing -> existing.file().equals(reference.file())
                && existing.line() == reference.line() && existing.number() == reference.number()
                && existing.text().equals(reference.text()));
        if (!present) {
            unresolved.add(reference);
        }
    }

    private static String formatNumberLike(String oldDigits, int newNumber) {
        return oldDigits.length() == 3 || oldDigits.startsWith("0")
                ? formatNumber(newNumber)
                : String.valueOf(newNumber);
    }

    private static String formatNumber(int number) {
        return String.format(Locale.ROOT, "%03d", number);
    }

    private static String directory(String path) {
        var slash = path.lastIndexOf('/');
        if (slash <= 0 || slash == path.length() - 1) {
            throw new IllegalArgumentException("an ADR path lies in a directory: " + path);
        }
        return path.substring(0, slash);
    }

    private static String fileName(String path) {
        var slash = path.lastIndexOf('/');
        return slash < 0 ? path : path.substring(slash + 1);
    }

    private static void requireNumber(int number) {
        if (number < 1 || number > MAX_NUMBER) {
            throw new IllegalArgumentException("an ADR number lies in 1 to " + MAX_NUMBER + ": " + number);
        }
    }
}
