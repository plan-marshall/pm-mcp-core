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
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import de.planmarshall.workflow.sanity.SurfacerSelection;
import de.planmarshall.workflow.selfreview.Detector;
import de.planmarshall.workflow.selfreview.ReviewSurface;
import de.planmarshall.workflow.selfreview.SurfaceCandidate;
import de.planmarshall.workflow.selfreview.asciidoc.Documents.Mismatch;
import de.planmarshall.workflow.selfreview.asciidoc.Documents.Subject;
import de.planmarshall.workflow.selfreview.asciidoc.Prose.Sentence;
import de.planmarshall.workflow.selfreview.asciidoc.ProseStructure.Enumeration;
import de.planmarshall.workflow.selfreview.asciidoc.ProseStructure.Text;

/**
 * Finds a text that calls a set closed and gives it another number of members than the list it stands at, with a
 * number ("a closed set of five values", "exactly four kinds") or by naming the members in the sentence, and one that
 * names other members in the same number.
 * <p>
 * Members named in the sentence count only when the list holds one of them, so a sentence about another set is left
 * alone.
 *
 * @since 0.1
 */
public final class ClosedSetProseDetector implements Detector {

    /** The name of the detector and of its defect class. */
    public static final String DETECTOR = "closed_set_prose";

    private static final String CLOSED = "closed";
    private static final String EXACTLY = "exactly";

    private static final Set<String> SET_NOUNS = Set.of("set", "list", "vocabulary", "enumeration", "enum", "table",
            "catalogue");

    /** The words that join a count with the set it is said to be. */
    private static final Set<String> LINKING = Set.of("is", "are", "form", "make", "up", "a", "the", "one");

    /** The words between a closed set and its verb, at most. */
    private static final int NAME_WORDS = 3;
    private static final Set<String> HOLDING = Set.of("has", "have", "holds", "contains");

    /** The words that lead from a closed set to the number of its members. */
    private static final Set<String> LEADING = Set.of("of", "has", "have", "holds", "contains", "with", "the", "these",
            "its", "is", "are", "only", EXACTLY);

    /** The words after which "exactly four" states the size of what the text is about. */
    private static final Set<String> STATING = Set.of("is", "are", "be", "these", "the", "of");

    /** Creates the detector. */
    public ClosedSetProseDetector() {
        // the detector holds no state
    }

    @Override
    public String name() {
        return DETECTOR;
    }

    @Override
    public Family family() {
        return Family.PROSE_CONTRACT;
    }

    @Override
    public Set<String> contentClasses() {
        return Set.of(SurfacerSelection.ASCIIDOC);
    }

    @Override
    public List<SurfaceCandidate> detect(ReviewSurface surface) {
        return Documents.candidates(DETECTOR, surface, ClosedSetProseDetector::read, false);
    }

    @Override
    public List<SurfaceCandidate> seed(ReviewSurface surface) {
        return Documents.candidates(DETECTOR, surface, ClosedSetProseDetector::read, true);
    }

    /**
     * The count of the members of a closed set: "the four closed values", "a closed set of four", "exactly four kinds"
     * where the sentence says no more than that there are so many, or "the list of the four kinds is closed". A count
     * of something else in the same sentence is none.
     *
     * @param sentence a sentence
     * @return the count; empty when the sentence calls nothing closed or gives no number of it
     */
    static Optional<Statement> count(Sentence sentence) {
        var closedAt = closedAt(sentence);
        if (closedAt.isEmpty()) {
            return Optional.empty();
        }
        var at = closedAt.getAsInt();
        return Statement.of(sentence).stream().filter(statement -> statement.kind() == Statement.Kind.COUNT)
                .filter(count -> count.start() <= at && at < count.end()
                        || at < count.start() && isOfTheSet(between(sentence, at, count.start()))
                        || count.end() <= at && isSaidToBe(sentence, count.end(), at))
                .findFirst();
    }

    /** Whether the words from "closed" or "exactly" to a count lead from the set to the number of its members. */
    private static boolean isOfTheSet(List<String> words) {
        if (EXACTLY.equals(words.getFirst())) {
            return words.size() == 1;
        }
        var noun = IntStream.range(0, words.size()).filter(index -> SET_NOUNS.contains(words.get(index))).findFirst();
        if (noun.isEmpty()) {
            return false;
        }
        var behind = words.subList(noun.getAsInt() + 1, words.size());
        // the name of the set or what it is a set of can stand in front of the verb
        var verb = IntStream.range(0, Math.min(behind.size(), NAME_WORDS + 1))
                .filter(index -> HOLDING.contains(behind.get(index))).findFirst().orElse(0);
        return LEADING.containsAll(behind.subList(verb, behind.size()));
    }

    /** Whether a count in front of "closed" is said to be the set: nothing parts the two but a few joining words. */
    private static boolean isSaidToBe(Sentence sentence, int from, int to) {
        return LINKING.containsAll(between(sentence, from, to))
                && sentence.wording().substring(from, to).chars()
                .noneMatch(character -> ",;:()".indexOf(character) >= 0);
    }

    private static List<String> between(Sentence sentence, int from, int to) {
        return sentence.words().stream().filter(word -> word.start() >= from && word.end() <= to)
                .map(word -> word.text().toLowerCase(Locale.ROOT)).toList();
    }

    /** Where a sentence calls a set closed: "closed set", "exactly four", or "the set is closed". */
    private static OptionalInt closedAt(Sentence sentence) {
        var words = sentence.words().stream().map(word -> word.text().toLowerCase(Locale.ROOT)).toList();
        for (var position = 0; position + 1 < words.size(); position++) {
            var next = words.get(position + 1);
            var closed = CLOSED.equals(words.get(position))
                    && (SET_NOUNS.contains(next) || position + 2 < words.size()
                    && SET_NOUNS.contains(words.get(position + 2)));
            var exact = EXACTLY.equals(words.get(position)) && Numerals.cardinal(next).orElse(0) > 1
                    && isAboutTheSet(words.subList(0, position));
            if (closed || exact) {
                return OptionalInt.of(sentence.words().get(position).start());
            }
        }
        return !words.isEmpty() && CLOSED.equals(words.getLast()) && words.stream().anyMatch(SET_NOUNS::contains)
                ? OptionalInt.of(sentence.words().getLast().start()) : OptionalInt.empty();
    }

    /** Whether "exactly" follows words that only say that something is there, and no other thing that has so many. */
    private static boolean isAboutTheSet(List<String> before) {
        return before.isEmpty() || STATING.contains(before.getLast()) || before.stream().anyMatch(SET_NOUNS::contains);
    }

    private static List<Mismatch> read(Sentence sentence, Text text, Subject subject) {
        if (closedAt(sentence).isEmpty()) {
            return List.of();
        }
        var stated = count(sentence);
        if (stated.isPresent()) {
            return contradicted(sentence, stated.get(), subject);
        }
        var inline = Documents.firstMembers(sentence.wording());
        var listed = listed(inline, subject);
        if (inline.size() < 2 || listed.isEmpty()) {
            return List.of();
        }
        return listed.stream().anyMatch(enumeration -> enumeration.fits(inline.size())) ? otherMembers(inline, listed)
                : List.of(Mismatch.ofCount(String.join(", ", inline), inline.size(),
                listed.stream().map(Enumeration::size).toList()));
    }

    /** The lists that hold one of the members; without one the sentence is about another set. */
    private static List<Enumeration> listed(List<String> inline, Subject subject) {
        return subject.enumerations().stream()
                .filter(enumeration -> enumeration.members().stream().anyMatch(inline::contains)).toList();
    }

    /** Other members than those of a list with as many; none when one of the lists has them or names not all of its. */
    private static List<Mismatch> otherMembers(List<String> inline, List<Enumeration> listed) {
        var differing = new ArrayList<List<String>>();
        for (var enumeration : listed) {
            var known = enumeration.members();
            if (known.size() != enumeration.size() && enumeration.fits(inline.size())
                    || known.size() == inline.size() && Set.copyOf(known).equals(Set.copyOf(inline))) {
                return List.of();
            }
            if (known.size() == inline.size()) {
                differing.add(Stream.concat(known.stream().filter(each -> !inline.contains(each)),
                        inline.stream().filter(each -> !known.contains(each))).sorted().toList());
            }
        }
        return differing.isEmpty() ? List.of()
                : List.of(Mismatch.ofMembers(String.join(", ", inline), inline.size(), differing.getFirst()));
    }

    private static List<Mismatch> contradicted(Sentence sentence, Statement count, Subject subject) {
        var inline = Documents.inlineMembers(sentence.wording().substring(count.end()));
        if (inline.size() > 1) {
            return count.value() == inline.size() ? otherMembers(inline, listed(inline, subject))
                    : List.of(Mismatch.ofCount(count.phrase(), count.value(), List.of(inline.size())));
        }
        var actual = subject.contradicts(count);
        return actual.isEmpty() ? List.of() : List.of(Mismatch.ofCount(count.phrase(), count.value(), actual));
    }
}
