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

import java.util.List;
import java.util.Locale;
import java.util.Set;

import de.planmarshall.workflow.sanity.SurfacerSelection;
import de.planmarshall.workflow.selfreview.Detector;
import de.planmarshall.workflow.selfreview.ReviewSurface;
import de.planmarshall.workflow.selfreview.SurfaceCandidate;
import de.planmarshall.workflow.selfreview.asciidoc.Documents.Mismatch;
import de.planmarshall.workflow.selfreview.asciidoc.Documents.Subject;
import de.planmarshall.workflow.selfreview.asciidoc.Prose.Sentence;
import de.planmarshall.workflow.selfreview.asciidoc.ProseStructure.Text;

/**
 * Finds a text that calls a set closed and gives it another number of members than the list it stands at: with a
 * number ("a closed set of five values", "exactly four kinds"), or by naming the members in the sentence.
 * <p>
 * Members named in the sentence count only when the list holds one of them, so a sentence about another set is left
 * alone.
 *
 * @since 0.1
 */
public final class ClosedSetProseDetector implements Detector {

    /** The name of the detector and of its defect class. */
    public static final String DETECTOR = "closed_set_prose";

    private static final Set<String> SET_NOUNS = Set.of("set", "list", "vocabulary", "enumeration", "enum", "table",
            "catalogue");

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
     * @param sentence a sentence
     * @return whether it says that a set has no further member
     */
    static boolean callsClosed(Sentence sentence) {
        var words = sentence.words().stream().map(word -> word.text().toLowerCase(Locale.ROOT)).toList();
        for (var position = 0; position + 1 < words.size(); position++) {
            var next = words.get(position + 1);
            var closed = "closed".equals(words.get(position))
                    && (SET_NOUNS.contains(next) || position + 2 < words.size()
                    && SET_NOUNS.contains(words.get(position + 2)));
            var exact = "exactly".equals(words.get(position)) && Numerals.cardinal(next).orElse(0) > 1;
            if (closed || exact) {
                return true;
            }
        }
        return !words.isEmpty() && "closed".equals(words.getLast());
    }

    private static List<Mismatch> read(Sentence sentence, Text text, Subject subject) {
        if (!callsClosed(sentence)) {
            return List.of();
        }
        var counts = Statement.of(sentence).stream()
                .filter(statement -> statement.kind() == Statement.Kind.COUNT).toList();
        var inline = counts.isEmpty() ? Documents.firstMembers(sentence.wording())
                : Documents.inlineMembers(sentence.wording().substring(counts.getFirst().end()));
        if (!counts.isEmpty()) {
            var count = counts.getFirst();
            if (inline.size() > 1) {
                return count.value() == inline.size() ? List.of()
                        : List.of(new Mismatch("", count.phrase(), count.value(), List.of(inline.size())));
            }
            var actual = subject.contradicts(count);
            return actual.isEmpty() ? List.of()
                    : List.of(new Mismatch("", count.phrase(), count.value(), actual));
        }
        var listed = subject.enumerations().stream()
                .filter(enumeration -> enumeration.members().stream().anyMatch(inline::contains)).toList();
        if (inline.size() < 2 || listed.isEmpty()
                || listed.stream().anyMatch(enumeration -> enumeration.fits(inline.size()))) {
            return List.of();
        }
        return List.of(new Mismatch("", String.join(", ", inline), inline.size(),
                listed.stream().map(ProseStructure.Enumeration::size).toList()));
    }
}
