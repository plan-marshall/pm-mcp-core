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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;


import lombok.Builder;

import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.sanity.SurfacerSelection;
import de.planmarshall.workflow.selfreview.BaseOccurrences;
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
     * @param path      the document at the head
     * @param phrase    the words that state something
     * @param stated    the stated number
     * @param actual    the sizes it does not fit, each once and in ascending order
     * @param differing the members only one of the two names, when the number is the same
     */
    @Builder
    record Mismatch(String path, String phrase, int stated, List<Integer> actual, List<String> differing) {

        /** A number that does not fit, whatever the order of the sizes; the path follows with the place. */
        static Mismatch ofCount(String phrase, int stated, List<Integer> actual) {
            return new Mismatch("", phrase, stated, actual.stream().distinct().sorted().toList(), List.of());
        }

        /** Other members in the same number; the path follows with the place. */
        static Mismatch ofMembers(String phrase, int stated, List<String> differing) {
            return new Mismatch("", phrase, stated, List.of(stated), differing);
        }

        private Mismatch at(String other) {
            return new Mismatch(other, phrase, stated, actual, differing);
        }

        private String reason() {
            return differing.isEmpty()
                    ? "states %d where the enumeration has %s".formatted(stated,
                    String.join(" or ", actual.stream().map(String::valueOf).toList()))
                    : "names other members than the enumeration: " + String.join(", ", differing);
        }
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

    private static final Subject NOTHING = new Subject(List.of(), 0, false);

    /** The words between a count and the colon of its list, at most, and those that lead away from it. */
    private static final int LEADING_WORDS = 3;
    private static final Set<String> AWAY = Set.of("to", "for", "of", "in", "on", "with", "from", "by", "and", "or",
            "as", "than", "that", "which");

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
        var atBase = new BaseOccurrences<>(all ? List.<Mismatch>of()
                : new Documents(files, ChangedContent::atBase, ChangedContent::pathAtBase).mismatches(reader).stream()
                .map(Located::mismatch).toList());
        return new Documents(files, ChangedContent::atHead, ChangedContent::path).mismatches(reader).stream()
                .filter(located -> !atBase.take(surface.earlierPaths(located.mismatch().path()),
                        located.mismatch()::at))
                .sorted((left, right) -> {
                    var paths = left.mismatch().path().compareTo(right.mismatch().path());
                    return paths == 0 ? Integer.compare(left.lines().first(), right.lines().first()) : paths;
                })
                .map(located -> SurfaceCandidate.atHead(detector, located.mismatch().path(), located.lines(),
                        located.mismatch().phrase(), located.mismatch().reason()))
                .toList();
    }

    private List<Located> mismatches(Reader reader) {
        var found = new ArrayList<Located>();
        byPath.forEach((path, document) -> {
            for (var section : document.sections()) {
                for (var text : section.texts()) {
                    for (var sentence : text.prose().sentences()) {
                        for (var mismatch : reader.read(sentence, text, subject(path, section, text, sentence))) {
                            found.add(new Located(mismatch.at(headPaths.getOrDefault(path, path)), sentence.lines()));
                        }
                    }
                }
            }
        });
        return found;
    }

    /**
     * The enumerations of a sentence: those it links to and the one it leads to, else those of its section. A link to a
     * document or a section without a known list says that the sentence is about something else.
     */
    private Subject subject(String path, Section section, Text text, Sentence sentence) {
        var pointed = new ArrayList<Enumeration>();
        var introduced = text.introduces();
        if (introduced != null && (text.place() == Place.CAPTION
                || text.prose().sentences().getLast().equals(sentence)
                && sentence.wording().stripTrailing().endsWith(":"))) {
            pointed.add(introduced);
        }
        var links = sentence.links().stream().filter(Documents::isDocument).toList();
        var subsections = 0;
        for (var link : links) {
            var target = target(path, link);
            pointed.addAll(target.enumerations());
            subsections = Math.max(subsections, target.subsections());
        }
        if (!pointed.isEmpty()) {
            return new Subject(List.copyOf(pointed), subsections, true);
        }
        return links.isEmpty() && text.place() != Place.ITEM && text.place() != Place.CAPTION
                ? new Subject(section.enumerations(), section.subsections(), false) : NOTHING;
    }

    private static boolean isDocument(Link link) {
        return link.path().isEmpty() || link.path().endsWith(".adoc") && !link.path().contains("://");
    }

    /** What a link leads to: the list with the anchor, or the lists of the section or the document. */
    private Subject target(String path, Link link) {
        var document = byPath.get(link.path().isEmpty() ? path : resolve(path, link.path()));
        if (document == null) {
            return NOTHING;
        }
        var anchor = link.anchor();
        var block = anchor == null ? Optional.<Enumeration>empty() : document.enumeration(anchor);
        if (block.isPresent()) {
            return new Subject(List.of(block.get()), 0, true);
        }
        var sections = anchor == null ? document.sections() : document.section(anchor).stream().toList();
        return new Subject(sections.stream().flatMap(section -> section.enumerations().stream()).toList(),
                sections.size() == 1 ? sections.getFirst().subsections() : 0, true);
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
     * @return the inline codes of the list that follows it in a bracket or behind a colon, when nothing but separators
     *         stands between them; empty when no list follows or it belongs to another noun
     */
    static List<String> inlineMembers(String text) {
        var open = text.indexOf('(');
        if (open >= 0 && text.substring(0, open).isBlank()) {
            var members = run(text, open + 1);
            if (!members.isEmpty()) {
                return members;
            }
        }
        var colon = text.indexOf(':');
        if (colon < 0 || text.substring(0, colon).indexOf('`') >= 0) {
            return List.of();
        }
        var between = List.of(text.substring(0, colon).strip().toLowerCase(Locale.ROOT).split("\\s+"));
        return between.size() <= LEADING_WORDS && between.stream().noneMatch(AWAY::contains) ? run(text, colon + 1)
                : List.of();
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
