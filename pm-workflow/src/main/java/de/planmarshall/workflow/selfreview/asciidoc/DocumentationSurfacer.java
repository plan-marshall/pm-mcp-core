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
import java.util.Set;

import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.sanity.SurfacerSelection;
import de.planmarshall.workflow.selfreview.ChangedContent;
import de.planmarshall.workflow.selfreview.DeclaredSymbol;
import de.planmarshall.workflow.selfreview.Detector;
import de.planmarshall.workflow.selfreview.Surfacer;

/**
 * The surfacer of the documentation domain over AsciiDoc.
 *
 * @since 0.1
 */
public final class DocumentationSurfacer implements Surfacer {

    /** The domain the surfacer is registered for. */
    public static final String DOMAIN = "documentation";

    private final List<Detector> detectors = List.of(new CountProseDetector(), new ClosedSetProseDetector());

    /** Creates the surfacer. */
    public DocumentationSurfacer() {
        // the detectors are fixed
    }

    @Override
    public String domainId() {
        return DOMAIN;
    }

    @Override
    public Set<String> contentClasses() {
        return Set.of(SurfacerSelection.ASCIIDOC);
    }

    @Override
    public List<Detector> detectors() {
        return detectors;
    }

    @Override
    public String scopeStatement() {
        return "Counts, ordinals and closed sets a text states about a list or a table of its section or of its link.";
    }

    @Override
    public String structuralLimit() {
        return "A statement about a set that is no list and no table of a handed document is not seen, "
                + "nor is one that names no number, except a text that calls a set closed and names two or more of its "
                + "members in it.";
    }

    @Override
    public String deltaCoverage() {
        return "A changed document with the section, list, table or block around each hunk, "
                + "and every document of the footprint that links to it.";
    }

    @Override
    public LineRange enclosingPassage(String text, LineRange lines) {
        return ProseStructure.parse(text).passage(lines);
    }

    /** A document declares no symbol: another document names it by its path. */
    @Override
    public List<DeclaredSymbol> changedSymbols(ChangedContent file) {
        return List.of();
    }
}
