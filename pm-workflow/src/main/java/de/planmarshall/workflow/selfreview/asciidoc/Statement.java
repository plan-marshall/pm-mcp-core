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
import java.util.Set;


import lombok.Builder;

import de.planmarshall.workflow.selfreview.asciidoc.Prose.Sentence;
import de.planmarshall.workflow.selfreview.asciidoc.Prose.Word;

/**
 * A count or a position a sentence states about a set of things.
 *
 * @param kind     whether it states a count or a position
 * @param value    the stated number
 * @param definite whether it speaks of all of the set ("the eight flags", "Thirteen fields") and not of some things
 *                 that happen to be counted ("in two ways")
 * @param phrase   the words that state it
 * @param end      where the phrase ends in the wording of the sentence
 * @since 0.1
 */
@Builder
record Statement(Kind kind, int value, boolean definite, String phrase, int end) {

    /** What a statement gives. */
    enum Kind {
        /** How many members the set has. */
        COUNT,
        /** The position of one member. */
        POSITION
    }

    /** The words between a count and its noun, at most. */
    private static final int ADJECTIVES = 3;

    private static final Set<String> ALL_OF_THE_SET = Set.of("the", "these", "those", "all", "its", "their",
            "following", "exactly", "of");

    /** The words that end the search for the noun of a count. */
    private static final Set<String> STOP = Set.of("of", "in", "on", "at", "to", "for", "and", "or", "is", "are", "was",
            "were", "has", "have", "with", "from", "by", "that", "which", "the", "a", "an", "per", "than", "as", "it",
            "this", "does", "says", "holds", "gives", "names");

    /** Nouns that measure and do not count the members of a set, and the columns of a table. */
    private static final Set<String> MEASURES = Set.of("seconds", "minutes", "hours", "days", "weeks", "months",
            "years", "milliseconds", "bytes", "characters", "lines", "tokens", "times", "percent", "digits", "columns",
            "spaces", "points", "words", "bits", "attempts", "retries");

    /** Nouns that name a member of a list whatever the list is about. */
    private static final Set<String> MEMBER_NOUNS = Set.of("item", "entry", "row", "step", "rule", "bullet", "member",
            "element", "value", "band", "stage", "phase", "state", "field");

    /** Further nouns a number stands behind as a name. */
    private static final Set<String> NUMBERED = Set.of("section", "chapter", "table", "figure", "level", "version",
            "line", "gate", "part", "page", "java", "adr", "deliverable", "round");

    /** Nouns that name a whole set behind a compound count ("13-state vocabulary"). */
    private static final Set<String> SET_NOUNS = Set.of("vocabulary", "list", "set", "table", "enumeration", "enum",
            "sequence", "catalogue", "chain", "model", "machine", "scale");

    /**
     * @param sentence a sentence
     * @return what it states, in its order
     */
    static List<Statement> of(Sentence sentence) {
        var statements = new ArrayList<Statement>();
        for (var position = 0; position < sentence.words().size(); position++) {
            at(sentence, position).ifPresent(statements::add);
        }
        return List.copyOf(statements);
    }

    private static Optional<Statement> at(Sentence sentence, int position) {
        var word = sentence.words().get(position);
        if (word.code()) {
            return Optional.empty();
        }
        var count = Numerals.cardinal(word.text());
        if (count.isPresent() && count.getAsInt() > 1 && !isNumbering(sentence, position)) {
            return nounAfter(sentence, position)
                    .map(noun -> statement(sentence, Kind.COUNT, count.getAsInt(), position, noun));
        }
        var compound = compound(sentence, position);
        if (compound.isPresent()) {
            return compound;
        }
        var ordinal = Numerals.ordinal(word.text());
        if (ordinal.isPresent() && sentence.joined(position) && precededBy(sentence, position, Set.of("the", "its"))
                && MEMBER_NOUNS.contains(lower(sentence.words().get(position + 1)))) {
            return Optional.of(statement(sentence, Kind.POSITION, ordinal.getAsInt(), position, position + 1));
        }
        return Optional.empty();
    }

    /** Whether a number in digits names one member, as in "rule 8", and counts nothing. */
    private static boolean isNumbering(Sentence sentence, int position) {
        return Character.isDigit(sentence.words().get(position).text().charAt(0)) && (precededBy(sentence, position,
                MEMBER_NOUNS) || precededBy(sentence, position, NUMBERED));
    }

    /** A count joined to the noun it counts, followed by the noun of the set. */
    private static Optional<Statement> compound(Sentence sentence, int position) {
        var text = sentence.words().get(position).text();
        var dash = text.lastIndexOf('-');
        if (dash <= 0 || !sentence.joined(position)
                || !SET_NOUNS.contains(lower(sentence.words().get(position + 1)))) {
            return Optional.empty();
        }
        var count = Numerals.cardinal(text.substring(0, dash));
        return count.isPresent() && count.getAsInt() > 1
                ? Optional.of(new Statement(Kind.COUNT, count.getAsInt(), true, sentence.wording().substring(
                        sentence.words().get(position).start(), sentence.words().get(position + 1).end()),
                sentence.words().get(position + 1).end()))
                : Optional.empty();
    }

    private static Statement statement(Sentence sentence, Kind kind, int value, int first, int last) {
        var words = sentence.words();
        var definite = first == 0 || precededBy(sentence, first, ALL_OF_THE_SET);
        var end = words.get(last).end();
        return new Statement(kind, value, definite, sentence.wording().substring(words.get(first).start(), end), end);
    }

    /** The plural noun a count belongs to, over a few adjectives. */
    private static Optional<Integer> nounAfter(Sentence sentence, int position) {
        var next = position + 1;
        while (next <= position + 1 + ADJECTIVES && sentence.joined(next - 1)
                && !endsPhrase(sentence.words().get(next))) {
            var word = sentence.words().get(next);
            if (!word.code() && isPlural(lower(word))) {
                return Optional.of(next);
            }
            next++;
        }
        return Optional.empty();
    }

    private static boolean endsPhrase(Word word) {
        return !word.code() && (STOP.contains(lower(word)) || MEASURES.contains(lower(word)));
    }

    private static boolean isPlural(String word) {
        return word.length() > 3 && word.endsWith("s") && !word.endsWith("ss") && !word.endsWith("us")
                && !word.endsWith("is");
    }

    private static boolean precededBy(Sentence sentence, int position, Set<String> words) {
        return position > 0 && sentence.joined(position - 1)
                && words.contains(lower(sentence.words().get(position - 1)));
    }

    private static String lower(Word word) {
        return word.text().toLowerCase(Locale.ROOT);
    }

    /** @return where the phrase starts in the wording of the sentence */
    int start() {
        return end - phrase.length();
    }
}
