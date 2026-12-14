/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.provider.http.Json;
import de.planmarshall.provider.http.PagedResult;
import de.planmarshall.provider.http.Result;

/**
 * The answer of {@code ci.labels}: the label list of one repository, with the completeness of the read.
 * <p>
 * The label names are remote text: this contract returns them unvalidated and says so, and the consumer that renders
 * them runs the level-1 validator before a model sees them. A list the page bound cut is
 * {@link CheckRuns.Completeness#PAGE_CAP}, never a repository without labels.
 *
 * @param labels       the label names, in the provider's order; never {@code null}
 * @param completeness whether the read is complete, or the bound that cut it
 * @since 0.1
 */
public record RepositoryLabels(List<String> labels, CheckRuns.Completeness completeness) {

    /**
     * @param labels       the label names
     * @param completeness the completeness of the read
     * @throws NullPointerException if a component is {@code null}
     */
    public RepositoryLabels {
        labels = List.copyOf(Objects.requireNonNull(labels, "labels"));
        Objects.requireNonNull(completeness, "completeness");
    }

    /**
     * The label list of a paged read of one repository, one entry per {@code name} member.
     *
     * @param pages the paged read
     * @return the label names with the completeness of the read; {@code FAILED} when a page is no JSON array or an
     *         entry carries no name
     */
    public static Result<RepositoryLabels> read(PagedResult pages) {
        if (pages.pages().isEmpty() || !pages.last().isOk()) {
            return Result.failed(pages.last());
        }
        var labels = new ArrayList<String>();
        for (String page : pages.pages()) {
            if (!(Json.parseOrNull(page).orElse(null) instanceof List<?> entries)) {
                return Result.of(Result.Outcome.FAILED, "a label page is not a JSON array");
            }
            for (Object entry : entries) {
                Optional<String> name = Json.string(entry, "name").filter(value -> !value.isBlank());
                if (name.isEmpty()) {
                    return Result.of(Result.Outcome.FAILED, "a label carries no name");
                }
                labels.add(name.get());
            }
        }
        return Result.ok(new RepositoryLabels(labels, pages.complete() ? CheckRuns.Completeness.COMPLETE
                : CheckRuns.Completeness.PAGE_CAP), pages.complete());
    }
}
