/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.sanity;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The {@code markers} step of the sanity check (Phase Workflows § Sanity Check, Steps, {@code markers}): a literal list
 * over the lines the plan adds against the base ref, reporting each occurrence of a marker the project has not
 * accepted in {@code .marshall/sanity/markers.json}.
 * <p>
 * The step reads only the run's git {@link SanityRun.Input} values. Each occurrence is an item keyed by the digest of
 * the file's path, the marker and the digest of the redacted added line, so a later commit that shifts line numbers
 * leaves the key unchanged; the evidence names the redacted display path and the line.
 * The call markers {@code xit(}, {@code xdescribe(}, {@code fit(} and {@code fdescribe(} and the skip marker
 * {@code test.skip} match only where a word starts, so {@code exit(}, {@code benefit(}, {@code pytest.skip(} and
 * {@code unittest.skip} give no extra item. The short form {@code nosem} matches as a word, so a line holding
 * {@code nosemgrep} gives one item of {@code nosemgrep} and no {@code nosem} item, and {@code nosem} inside word
 * characters is no item. Every item supports {@code accept_kind}: an accepted marker
 * kind is no item in any later run. An unreadable git input is {@code indeterminate}, never clean.
 *
 * @since 0.1
 */
public final class MarkersStep implements SanityStep {

    /** The step id. */
    public static final String STEP_ID = "markers";

    /** The item kind of a marker occurrence. */
    public static final String KIND = "marker";

    /**
     * The literal list of the step (Phase Workflows § Sanity Check, Steps, {@code markers}; added 2026-12-16 and
     * 2026-12-29): the suppression markers, the markers that take code out of a mutation run, and the markers that take
     * a test out of the run or skip every other test of their file.
     */
    public static final List<String> MARKERS = List.of("TODO", "FIXME", "@SuppressWarnings", "NOSONAR", "noinspection",
            "noqa", "type: ignore", "pylint: disable", "eslint-disable", "@ts-ignore", "@ts-expect-error", "nosemgrep",
            "nosem", "Stryker disable", "@DoNotMutate", "@CoverageIgnore", "pragma: no mutate", "@Disabled", "@Ignore",
            "pytest.mark.skip", "pytest.mark.xfail", "pytest.skip(", "unittest.skip", "it.skip", "test.skip",
            "describe.skip", "xit(", "xdescribe(", "it.only", "test.only", "describe.only", "fit(", "fdescribe(");

    /** The call markers that match only where a word starts. */
    private static final Set<String> WORD_START_MARKERS = Set.of("xit(", "xdescribe(", "fit(", "fdescribe(", "test.skip");

    /** The markers that match only as a whole word. */
    private static final Set<String> WORD_BOUNDED_MARKERS = Set.of("nosem");

    @Override
    public String id() {
        return STEP_ID;
    }

    @Override
    public SanityStepResult run(SanityRun.Input input) {
        Objects.requireNonNull(input, "input");
        if (!input.git().readable()) {
            return SanityStepResult.indeterminate(STEP_ID, input.git().unreadable());
        }
        var items = new LinkedHashMap<String, SanityItem>();
        var occurrences = new HashMap<String, Integer>();
        for (var file : input.git().files()) {
            addMarkers(items, occurrences, input, file);
        }
        return items.isEmpty() ? SanityStepResult.clean(STEP_ID)
                : SanityStepResult.items(STEP_ID, List.copyOf(items.values()));
    }

    private static void addMarkers(LinkedHashMap<String, SanityItem> items, Map<String, Integer> occurrences,
            SanityRun.Input input, SanityRun.FileAdditions file) {
        var displayPath = AddedLinesStep.redactedDisplayPath(file.path(), input);
        var pathDigest = SanityRun.digest(file.path());
        for (var line : file.lines()) {
            for (var marker : MARKERS) {
                if (input.markers().accepts(marker) || !occurs(marker, line.text())) {
                    continue;
                }
                var baseIdentity = "marker:" + pathDigest + ":" + marker + ":"
                        + AddedLinesStep.redactedDigest(line, input);
                var count = occurrences.merge(baseIdentity, 1, Integer::sum);
                var identity = count == 1 ? baseIdentity : baseIdentity + "#" + count;
                var item = SanityItem.of(STEP_ID, identity, KIND,
                        displayPath + ":" + line.line() + " " + marker, true);
                items.putIfAbsent(item.key(), item);
            }
        }
    }

    /**
     * @param marker a marker literal
     * @param text   a line's text
     * @return whether the line holds the marker; a call marker only where a word starts, a word-bounded marker only
     *         with a non-word character or the line end on both sides
     */
    static boolean occurs(String marker, String text) {
        if (WORD_BOUNDED_MARKERS.contains(marker)) {
            return occursWordBounded(marker, text);
        }
        if (!WORD_START_MARKERS.contains(marker)) {
            return text.contains(marker);
        }
        var from = 0;
        while (true) {
            var at = text.indexOf(marker, from);
            if (at < 0) {
                return false;
            }
            if (at == 0 || !isWordCharacter(text.codePointBefore(at))) {
                return true;
            }
            from = at + 1;
        }
    }

    private static boolean occursWordBounded(String marker, String text) {
        var from = 0;
        while (true) {
            var at = text.indexOf(marker, from);
            if (at < 0) {
                return false;
            }
            var end = at + marker.length();
            if ((at == 0 || !isWordCharacter(text.codePointBefore(at)))
                    && (end == text.length() || !isWordCharacter(text.codePointAt(end)))) {
                return true;
            }
            from = at + 1;
        }
    }

    private static boolean isWordCharacter(int codePoint) {
        return Character.isLetterOrDigit(codePoint) || codePoint == '_';
    }
}
