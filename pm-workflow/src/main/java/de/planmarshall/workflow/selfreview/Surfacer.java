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

import java.util.List;
import java.util.Set;

import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.sanity.SurfacerSelection;

/**
 * The self-review surfacer of one domain (PM-EXT-5): the content classes it covers, its detectors, and what it says
 * about its own limits. A domain has at most one.
 *
 * @since 0.1
 */
public interface Surfacer {

    /** @return the id of the domain the surfacer is registered for */
    String domainId();

    /** @return the content classes the surfacer covers; one without a detector shows as a gap in its reach */
    Set<String> contentClasses();

    /** @return the detectors, in the order they run */
    List<Detector> detectors();

    /** @return what the surfacer looks at, in one sentence */
    String scopeStatement();

    /** @return what the surfacer cannot see by its construction, in one sentence */
    String structuralLimit();

    /** @return what a delta round of the surfacer covers, in one sentence */
    String deltaCoverage();

    /**
     * Widens the lines of a hunk to the passage a reviewer needs to judge it.
     *
     * @param text  the content of the file at the head
     * @param lines the lines of the hunk
     * @return the lines of the whole passage around the hunk
     */
    LineRange enclosingPassage(String text, LineRange lines);

    /**
     * @param file a file of a content class the surfacer covers
     * @return the symbols the change declares, changes or removes, a changed body of a member included
     */
    List<DeclaredSymbol> changedSymbols(ChangedContent file);

    /** @return the surfacer as the selection by the realized footprint takes it */
    default SurfacerSelection.RegisteredSurfacer registration() {
        return new SurfacerSelection.RegisteredSurfacer(domainId(), contentClasses(),
                detectors().stream().map(Detector::name).toList());
    }
}
