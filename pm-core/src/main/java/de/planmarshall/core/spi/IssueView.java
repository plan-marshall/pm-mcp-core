/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The issue view a provider read hands to a start as data (State Catalogue § Issues by Number or URL). The title and
 * body are remote text, carried unvalidated; the structured fields are kept apart so no model reads them as
 * instructions.
 *
 * @param url         the issue's URL
 * @param title       the title text
 * @param body        the body text, empty when the issue has none
 * @param state       the issue state as the forge reports it
 * @param labels      the labels
 * @param milestone   the milestone; {@code null} when none is set
 * @param assignees   the assignee logins
 * @param publicIssue whether the issue is readable without a credential
 * @since 0.1
 */
@Builder
public record IssueView(String url, String title, String body, String state, List<String> labels,
@Nullable String milestone, List<String> assignees, boolean publicIssue) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public IssueView {
        Objects.requireNonNull(url, "url");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(state, "state");
        labels = List.copyOf(Objects.requireNonNull(labels, "labels"));
        assignees = List.copyOf(Objects.requireNonNull(assignees, "assignees"));
    }
}
