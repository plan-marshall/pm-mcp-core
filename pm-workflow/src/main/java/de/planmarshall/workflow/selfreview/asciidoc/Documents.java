/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview.asciidoc;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import lombok.Builder;

import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.sanity.SurfacerSelection;
import de.planmarshall.workflow.selfreview.ChangedContent;
import de.planmarshall.workflow.selfreview.ReviewSurface;
import de.planmarshall.workflow.selfreview.SurfaceCandidate;
import de.planmarshall.workflow.selfreview.asciidoc.Prose.Link;
import de.planmarshall.workflow.selfreview.asciidoc.Prose.Sentence;
import de.planmarshall.workflow.selfreview.asciidoc.ProseStructure.Enumeration;
import de.planmarshall.workflow.selfreview.asciidoc.ProseStructure.Place;
import de.planmarshall.workflow.selfreview.asciidoc.ProseStructure.Section;
import de.planmarshall.workflow.selfreview.asciidoc.ProseStructure.Text;

/**
 * The AsciiDoc documents of a surface on one side of the change, and the enumeration a sentence of one of them speaks
 * about.
 *
 * @since 0.1
 */
final class Documents {

    /**
     * What a sentence contradicts, comparable between the two sides of a change.
     *
     * @param path   the document at the head
     * @param phrase the words that state something
     * @param stated the stated number
     * @param actual the sizes it does not fit
     */
    @Builder
    record Mismatch(String path, String phrase, int stated, List<Integer> actual) {
    }

    /**
     * A mismatch with its place.
     *
     * @param mismatch what does not fit
     * @param lines    the lines of the sentence
     */
    record Located(Mismatch mismatch, LineRange lines) {
    }

    /**
     * The enumerations a sentence can speak about.
     *
     * @param enumerations the lists and tables; empty when there is none, and then nothing is held against it
     * @param subsections  the subsections of the section, which a heading or a text can count too
     * @param strong       whether the sentence points at them by itself, with a link, as a caption or with a colon
     */
    record Subject(List<Enumeration> enumerations, int subsections, boolean strong) {

        /**
         * @param statement what a sentence states
         * @return the sizes the statement does not fit; empty when it fits one of them or none is known
         */
        List<Integer> contradicts(Statement statement) {
            if (enumerations.isEmpty() || statement.value() == subsections) {
                return List.of();
            }
            var fits = enumerations.stream().anyMatch(enumeration -> statement.kind() == Statement.Kind.COUNT
                    ? enumeration.fits(statement.value())
                    : enumeration.size() == ProseStructure.UNKNOWN
                    || Math.max(enumeration.size(), subsections) >= statement.value());
            return fits ? List.of() : enumerations.stream().map(Enumeration::size).toList();
        }
    }

    /** Finds the mismatches one sentence holds. */
    @FunctionalInterface
    interface Reader {

        /**
         * @param sentence a sentence
         * @param text     the text it is a part of
         * @param subject  what it can speak about
         * @return its mismatches, without their path
         */
        List<Mismatch> read(Sentence sentence, Text text, Subject subject);
    }

    private final Map<String, ProseStructure> byPath = new HashMap<>();
    private final Map<String, String> headPaths = new HashMap<>();

    private Documents(Collection<ChangedContent> files, Function<ChangedContent, Optional<String>> side,
            Function<ChangedContent, String> path) {
        for (var file : files) {
            side.apply(file).ifPresent(text -> {
                byPath.put(path.apply(file), ProseStructure.parse(text));
                headPaths.put(path.apply(file), file.path());
            });
        }
    }

    /**
     * The candidates of a detector over the documents of a surface.
     *
     * @param detector the name of the detector
     * @param surface  the files of the round
     * @param reader   what the detector reads out of a sentence
     * @param all      whether a mismatch the base had too is a candidate
     * @return the candidates, ordered by path and line
     */
    static List<SurfaceCandidate> candidates(String detector, ReviewSurface surface, Reader reader, boolean all) {
        var files = surface.files(SurfacerSelection.ASCIIDOC);
        var atBase = new LinkedHashSet<Mismatch>();
        if (!all) {
            new Documents(files, ChangedContent::atBase, ChangedContent::pathAtBase).mismatches(reader)
                    .forEach(located -> atBase.add(located.mismatch()));
        }
        return new Documents(files, ChangedContent::atHead, ChangedContent::path).mismatches(reader).stream()
                .filter(located -> !atBase.contains(located.mismatch()))
                .sorted((left, right) -> {
                    var paths = left.mismatch().path().compareTo(right.mismatch().path());
                    return paths != 0 ? paths : Integer.compare(left.lines().first(), right.lines().first());
                })
                .map(located -> SurfaceCandidate.atHead(detector, located.mismatch().path(), located.lines(),
                        located.mismatch().phrase(), "states %d where the enumeration has %s".formatted(
                                located.mismatch().stated(), sizes(located.mismatch().actual()))))
                .toList();
    }

    private static String sizes(List<Integer> sizes) {
        return String.join(" or ", sizes.stream().distinct().map(String::valueOf).toList());
    }

    private List<Located> mismatches(Reader reader) {
        var found = new ArrayList<Located>();
        byPath.forEach((path, document) -> {
            for (var section : document.sections()) {
                for (var text : section.texts()) {
                    for (var sentence : text.prose().sentences()) {
                        for (var mismatch : reader.read(sentence, text, subject(path, section, text, sentence))) {
                            found.add(new Located(new Mismatch(headPaths.getOrDefault(path, path), mismatch.phrase(),
                                    mismatch.stated(), mismatch.actual()), sentence.lines()));
                        }
                    }
                }
            }
        });
        return found;
    }

    /** The enumeration of a sentence: that of its link, then the one it leads to, then those of its section. */
    private Subject subject(String path, Section section, Text text, Sentence sentence) {
        for (var link : sentence.links()) {
            var target = target(path, link);
            if (target.isPresent()) {
                return target.get();
            }
        }
        var introduced = text.introduces();
        if (introduced != null && (text.place() == Place.CAPTION
                || text.prose().sentences().getLast().equals(sentence)
                && sentence.wording().stripTrailing().endsWith(":"))) {
            return new Subject(List.of(introduced), 0, true);
        }
        if (text.place() == Place.ITEM || text.place() == Place.CAPTION) {
            return new Subject(List.of(), 0, false);
        }
        return new Subject(section.enumerations(), section.subsections(), false);
    }

    private Optional<Subject> target(String path, Link link) {
        var document = byPath.get(link.path().isEmpty() ? path : resolve(path, link.path()));
        if (document == null) {
            return Optional.empty();
        }
        var anchor = link.anchor();
        var block = anchor == null ? Optional.<Enumeration>empty() : document.enumeration(anchor);
        if (block.isPresent()) {
            return Optional.of(new Subject(List.of(block.get()), 0, true));
        }
        var sections = anchor == null ? document.sections() : document.section(anchor).stream().toList();
        var enumerations = sections.stream().flatMap(section -> section.enumerations().stream()).toList();
        var subsections = sections.size() == 1 ? sections.getFirst().subsections() : 0;
        return enumerations.isEmpty() ? Optional.empty() : Optional.of(new Subject(enumerations, subsections, true));
    }

    private static String resolve(String from, String target) {
        var parts = new ArrayList<String>(List.of(from.split("/")));
        parts.removeLast();
        for (var part : target.split("/")) {
            if ("..".equals(part) && !parts.isEmpty()) {
                parts.removeLast();
            } else if (!".".equals(part)) {
                parts.add(part);
            }
        }
        return String.join("/", parts);
    }

    /**
     * @param text the wording behind a count
     * @return the inline codes a list behind a colon or in a bracket holds, when nothing but separators stands between
     *         them; empty when the wording holds no such list
     */
    static List<String> inlineMembers(String text) {
        var start = 0;
        while (start < text.length() && ":(".indexOf(text.charAt(start)) < 0) {
            var close = text.charAt(start) == '`' ? text.indexOf('`', start + 1) : -1;
            start = Math.max(start, close) + 1;
        }
        return start < text.length() ? run(text, start + 1) : List.of();
    }

    /**
     * @param text a wording
     * @return the inline codes from the first one on, as far as nothing but separators stands between them
     */
    static List<String> firstMembers(String text) {
        var start = text.indexOf('`');
        return start < 0 ? List.of() : run(text, start);
    }

    private static List<String> run(String text, int start) {
        var members = new ArrayList<String>();
        var position = start;
        while (position < text.length()) {
            var open = text.indexOf('`', position);
            var close = open < 0 ? -1 : text.indexOf('`', open + 1);
            if (close < 0 || !isSeparator(text.substring(position, open), members.isEmpty())) {
                break;
            }
            members.add(text.substring(open + 1, close));
            position = close + 1;
        }
        return List.copyOf(members);
    }

    private static boolean isSeparator(String between, boolean first) {
        var text = between.strip().toLowerCase(Locale.ROOT);
        return first ? text.isEmpty() : List.of(",", "and", "or", ", and", ", or", "/", ";").contains(text);
    }
}
