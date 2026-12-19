/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * The proposal rule for the two-letter pair of an identity mark (Provenance item 4).
 * <p>
 * The id (a project id or an epic title) is split into words of upper-case ASCII letters and digits; the leading words
 * it shares with another active id are dropped. A digit-only word carries no initial and is ignored when the rule
 * counts the remaining words; when no word with a letter remains (for example two ids that differ only in a
 * digit-only trailing word after the shared prefix), the fallback pair is {@code XX}. One remaining word gives its
 * first letter and its next consonant, two or more give the initials of the first two, and the candidate order then
 * continues with the next consonant, the next letter, the first letter with a digit ({@code 2} to {@code 9}) and
 * every other valid pair.
 *
 * @since 0.1
 */
@UtilityClass
public class IdentityLetters {

    private static final String VOWELS = "AEIOU";

    private static final List<String> ALL_PAIRS = allPairs();

    /**
     * @param id            the project id or the epic title
     * @param otherActiveIds the ids of the other active projects or epics of the project
     * @param takenPairs    the letters pairs already in use
     * @return the first proposed pair that is not taken
     * @throws NullPointerException  if an argument or an element is {@code null}
     * @throws IllegalStateException if every pair of the pair space is taken
     */
    public static String propose(String id, Collection<String> otherActiveIds, Set<String> takenPairs) {
        Objects.requireNonNull(takenPairs, "takenPairs");
        for (var candidate : candidates(id, otherActiveIds)) {
            if (!takenPairs.contains(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("No free identity letters pair is left for " + id);
    }

    /**
     * @param id             the project id or the epic title
     * @param otherActiveIds the ids of the other active projects or epics of the project
     * @param takenPairs     the letters pairs already in use
     * @param limit          how many free alternatives to return
     * @return the first free pairs in the candidate order, at most {@code limit}
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static List<String> freePairs(String id, Collection<String> otherActiveIds, Set<String> takenPairs,
            int limit) {
        Objects.requireNonNull(takenPairs, "takenPairs");
        if (limit < 0) {
            throw new IllegalArgumentException("A limit is not negative: " + limit);
        }
        if (limit == 0) {
            return List.of();
        }
        var free = new ArrayList<String>();
        for (var candidate : candidates(id, otherActiveIds)) {
            if (!takenPairs.contains(candidate)) {
                free.add(candidate);
                if (free.size() == limit) {
                    break;
                }
            }
        }
        return List.copyOf(free);
    }

    /**
     * @param id             the project id or the epic title
     * @param otherActiveIds the ids of the other active projects or epics of the project
     * @return every pair in the candidate order of the rule
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static List<String> candidates(String id, Collection<String> otherActiveIds) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(otherActiveIds, "otherActiveIds");
        var original = words(id);
        var effective = effectiveWords(original, otherActiveIds);
        var source = effective.isEmpty() ? original : effective;
        var candidates = new LinkedHashSet<String>();
        var withLetters = source.stream().filter(word -> firstLetter(word) >= 0).toList();
        if (withLetters.isEmpty()) {
            candidates.add("XX");
        } else if (withLetters.size() == 1) {
            singleWordCandidates(withLetters.getFirst(), candidates);
        } else {
            multipleWordCandidates(withLetters, candidates);
        }
        candidates.addAll(ALL_PAIRS);
        return List.copyOf(candidates);
    }

    private static List<String> effectiveWords(List<String> original, Collection<String> otherIds) {
        var drop = 0;
        for (var otherId : otherIds) {
            var other = words(Objects.requireNonNull(otherId, "otherActiveIds element"));
            var common = 0;
            while (common < original.size() && common < other.size()
                    && original.get(common).equals(other.get(common))) {
                common++;
            }
            drop = Math.max(drop, common);
        }
        if (drop == 0) {
            return original;
        }
        if (drop >= original.size()) {
            return List.of();
        }
        return List.copyOf(original.subList(drop, original.size()));
    }

    private static void singleWordCandidates(String word, Set<String> candidates) {
        var firstPosition = firstLetter(word);
        var first = word.charAt(firstPosition);
        var secondPosition = -1;
        for (var index = firstPosition + 1; index < word.length(); index++) {
            if (isConsonant(word.charAt(index))) {
                secondPosition = index;
                break;
            }
        }
        if (secondPosition < 0) {
            for (var index = firstPosition + 1; index < word.length(); index++) {
                if (isLetter(word.charAt(index))) {
                    secondPosition = index;
                    break;
                }
            }
        }
        if (secondPosition < 0) {
            secondPosition = firstPosition;
        }
        candidates.add(pair(first, word.charAt(secondPosition)));
        addStreamCandidates(candidates, first, word.substring(secondPosition + 1));
    }

    private static void multipleWordCandidates(List<String> words, Set<String> candidates) {
        var firstWord = words.get(0);
        var secondWord = words.get(1);
        var first = firstWord.charAt(firstLetter(firstWord));
        var secondPosition = firstLetter(secondWord);
        candidates.add(pair(first, secondWord.charAt(secondPosition)));
        var stream = new StringBuilder(secondWord.substring(secondPosition + 1));
        for (var index = 2; index < words.size(); index++) {
            stream.append(words.get(index));
        }
        addStreamCandidates(candidates, first, stream.toString());
    }

    private static void addStreamCandidates(Set<String> candidates, char first, String stream) {
        for (var index = 0; index < stream.length(); index++) {
            if (isConsonant(stream.charAt(index))) {
                candidates.add(pair(first, stream.charAt(index)));
            }
        }
        for (var index = 0; index < stream.length(); index++) {
            if (isLetter(stream.charAt(index))) {
                candidates.add(pair(first, stream.charAt(index)));
            }
        }
        for (var digit = '2'; digit <= '9'; digit++) {
            candidates.add(pair(first, digit));
        }
    }

    private static List<String> words(String id) {
        var words = new ArrayList<String>();
        var current = new StringBuilder();
        for (var index = 0; index < id.length(); index++) {
            var character = id.charAt(index);
            if (character >= 'a' && character <= 'z') {
                current.append((char) (character - 'a' + 'A'));
            } else if (character >= 'A' && character <= 'Z' || character >= '0' && character <= '9') {
                current.append(character);
            } else {
                flush(words, current);
            }
        }
        flush(words, current);
        return List.copyOf(words);
    }

    private static void flush(List<String> words, StringBuilder current) {
        if (!current.isEmpty()) {
            words.add(current.toString());
            current.setLength(0);
        }
    }

    private static int firstLetter(String word) {
        for (var index = 0; index < word.length(); index++) {
            if (isLetter(word.charAt(index))) {
                return index;
            }
        }
        return -1;
    }

    private static boolean isLetter(char character) {
        return character >= 'A' && character <= 'Z';
    }

    private static boolean isConsonant(char character) {
        return isLetter(character) && VOWELS.indexOf(character) < 0;
    }

    private static String pair(char first, char second) {
        return new String(new char[]{first, second});
    }

    private static List<String> allPairs() {
        var pairs = new ArrayList<String>(26 * 36);
        for (var first = 'A'; first <= 'Z'; first++) {
            for (var second = '0'; second <= '9'; second++) {
                pairs.add(pair(first, second));
            }
            for (var second = 'A'; second <= 'Z'; second++) {
                pairs.add(pair(first, second));
            }
        }
        return List.copyOf(pairs);
    }
}
