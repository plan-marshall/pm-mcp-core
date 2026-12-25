/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.spi.validation.SelfReviewSubmission;
import de.planmarshall.core.spi.validation.SelfReviewSubmission.UnclaimedItem;

/**
 * The server-owned section {@code ## Unasked Changes} (PM-WF-29; Phase Workflows § Pull-Request Body Sections): every
 * behaviour the self-review found that no criterion and no deliverable claims and whose effect makes it no finding
 * ({@link SelfReviewSubmission#listedUnclaimed()}). A behaviour that is a finding is triaged as one and does not stand
 * here.
 * <p>
 * The renderer is a pure function over the accepted submission of the task {@code review-requirement}, which a composer
 * of the pull-request body calls; {@link #asFacts(SelfReviewSubmission)} is the same content as data. A submission
 * without such a behaviour has no section.
 *
 * @since 0.1
 */
@UtilityClass
public final class UnaskedChangesSection {

    /** The heading of the section. */
    public static final String HEADING = "## Unasked Changes";

    private static final String FIELD = "unclaimed[%d].%s";

    /**
     * @param submission the accepted submission of the self-review
     * @return the section in the order of the submission; omitted when no behaviour is listed; refused when a rendered
     *         value holds a hidden character, naming the field as {@code unclaimed[<n>].<member>}, counted over the
     *         listed behaviours
     * @throws NullPointerException if the submission is {@code null}
     */
    public static BodySection render(SelfReviewSubmission submission) {
        Objects.requireNonNull(submission, "submission");
        var items = submission.listedUnclaimed();
        if (items.isEmpty()) {
            return new BodySection.Omitted();
        }
        var lines = new ArrayList<String>();
        lines.add(HEADING);
        lines.add("");
        for (var index = 0; index < items.size(); index++) {
            var item = items.get(index);
            var effectField = FIELD.formatted(index, "effect");
            var refused = BodySection.check(FIELD.formatted(index, "file"), item.file())
                    .or(() -> BodySection.check(effectField, item.effect()));
            if (refused.isPresent()) {
                return refused.get();
            }
            lines.add("- `%s` (%s): %s".formatted(BodySection.oneLine(item.file()), severity(item),
                    BodySection.oneLine(item.effect())));
        }
        return new BodySection.Rendered(HEADING, String.join("\n", lines));
    }

    /**
     * @param submission the accepted submission of the self-review
     * @return the same content as data: per listed behaviour {@code file}, {@code effect} and {@code severity}
     * @throws NullPointerException if the submission is {@code null}
     */
    public static List<Map<String, Object>> asFacts(SelfReviewSubmission submission) {
        Objects.requireNonNull(submission, "submission");
        return submission.listedUnclaimed().stream().map(UnaskedChangesSection::fact).toList();
    }

    private static Map<String, Object> fact(UnclaimedItem item) {
        var fact = new LinkedHashMap<String, Object>();
        fact.put("file", item.file());
        fact.put("effect", item.effect());
        fact.put("severity", severity(item));
        return fact;
    }

    /** The severity of an accepted item, which the check of the submission requires. */
    private static String severity(UnclaimedItem item) {
        return Objects.requireNonNull(item.severity(), "severity").wireName();
    }
}
