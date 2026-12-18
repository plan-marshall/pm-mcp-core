/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.github;

import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One open GitHub code scanning alert of a pull request's reference, in the shape the code analysis provider reads:
 * the alert number, the tool and the rule that produced it, the location and message of its most recent instance, and
 * the two severities GitHub reports for the rule.
 * <p>
 * The message and the rule's help are provider text (external text): they are carried as data only and the finding
 * keeps them in its untrusted text fields (`summary` and `body`), which the server's screening that precedes any model
 * covers; the provider fabricates no screen verdict.
 *
 * @param number           the alert number, at least 1
 * @param tool             the name of the code scanning tool, non-blank
 * @param ruleId           the rule's own id, non-blank
 * @param path             the path of the most recent instance, non-blank
 * @param line             the start line of the most recent instance, at least 1
 * @param securitySeverity the rule's security severity level ({@code critical}, {@code high}, {@code medium},
 *                         {@code low}); {@code null} when GitHub reports none
 * @param ruleLevel        the rule's level ({@code error}, {@code warning}, {@code note}); {@code null} when GitHub
 *                         reports none
 * @param message          the message of the most recent instance, non-blank
 * @param help             the rule's help text; {@code null} when GitHub reports none
 * @since 0.1
 */
@Builder
public record CodeScanningAlert(int number, String tool, String ruleId, String path, int line,
@Nullable String securitySeverity, @Nullable String ruleLevel, String message, @Nullable String help) {

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the alert number or line is below 1 or a required text is blank
     */
    public CodeScanningAlert {
        Objects.requireNonNull(tool, "tool");
        Objects.requireNonNull(ruleId, "ruleId");
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(message, "message");
        if (number < 1) {
            throw new IllegalArgumentException("the alert number is at least 1");
        }
        if (line < 1) {
            throw new IllegalArgumentException("the alert line is at least 1");
        }
        if (tool.isBlank() || ruleId.isBlank() || path.isBlank() || message.isBlank()) {
            throw new IllegalArgumentException("the alert tool, rule id, path and message are never blank");
        }
    }

    /**
     * One instance of a code scanning alert, as the ownership read uses it: the Git reference and the commit the
     * instance was reported for.
     *
     * @param ref       the Git reference of the instance, non-blank
     * @param commitSha the commit of the instance, non-blank
     * @since 0.1
     */
    public record Instance(String ref, String commitSha) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the reference or the commit is blank
         */
        public Instance {
            Objects.requireNonNull(ref, "ref");
            Objects.requireNonNull(commitSha, "commitSha");
            if (ref.isBlank() || commitSha.isBlank()) {
                throw new IllegalArgumentException("an alert instance carries a ref and a commit");
            }
        }
    }

    /**
     * One code scanning analysis of a commit for one tool. The tool is compared with the configured tool, so an
     * analysis of another tool never counts as the configured tool's report.
     *
     * @param tool      the name of the tool that uploaded the analysis, non-blank
     * @param commitSha the commit the analysis covers, non-blank
     * @param errors    whether the analysis reports errors
     * @since 0.1
     */
    public record Analysis(String tool, String commitSha, boolean errors) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the tool name or the commit is blank
         */
        public Analysis {
            Objects.requireNonNull(tool, "tool");
            Objects.requireNonNull(commitSha, "commitSha");
            if (tool.isBlank() || commitSha.isBlank()) {
                throw new IllegalArgumentException("an analysis carries a tool and a commit");
            }
        }
    }
}
