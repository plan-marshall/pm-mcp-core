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
 * Finds a count or an ordinal in a text, a heading or a caption that does not fit the list or the table it describes.
 * <p>
 * The enumeration is the one the sentence links to or the one a caption or a colon leads to, else the lists and
 * tables of its section; a sentence that links to a document nobody handed is held against nothing. A list written into
 * the sentence right behind the count comes first. Against the lists of the section alone
 * only a statement about the whole set is held ("the eight list flags"), and it fits when any of them has that size. A
 * mismatch the base had with the same words and the same sizes is not new, so a file with the content of its base has
 * no candidate unless another file changed the list it counts.
 *
 * @since 0.1
 */
public final class CountProseDetector implements Detector {

    /** The name of the detector and of its defect class. */
    public static final String DETECTOR = "stale_count";

    /** Creates the detector. */
    public CountProseDetector() {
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
        return Documents.candidates(DETECTOR, surface, CountProseDetector::read, false);
    }

    @Override
    public List<SurfaceCandidate> seed(ReviewSurface surface) {
        return Documents.candidates(DETECTOR, surface, CountProseDetector::read, true);
    }

    private static List<Mismatch> read(Sentence sentence, Text text, Subject subject) {
        var found = new ArrayList<Mismatch>();
        // the count of a closed set is the matter of the other detector
        var ofClosedSet = ClosedSetProseDetector.count(sentence).orElse(null);
        for (var statement : Statement.of(sentence).stream().filter(each -> !each.equals(ofClosedSet)).toList()) {
            var inline = Documents.inlineMembers(sentence.wording().substring(statement.end()));
            if (inline.size() > 1) {
                if (statement.kind() == Statement.Kind.COUNT && statement.value() != inline.size()) {
                    found.add(new Mismatch("", statement.phrase(), statement.value(), List.of(inline.size())));
                }
            } else if (subject.strong() || statement.definite()) {
                var actual = subject.contradicts(statement);
                if (!actual.isEmpty()) {
                    found.add(new Mismatch("", statement.phrase(), statement.value(), actual));
                }
            }
        }
        return found;
    }
}
