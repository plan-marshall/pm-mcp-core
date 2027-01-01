/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What level 1 found in an item (PM-SKILL-6): every refused file or tool with the reason, the rule and, where the rule
 * names one, the refused line, so that the operator sees at once how much of a pack can be taken. The check never
 * strips a file: an item with one finding is refused as a whole.
 *
 * @param findings every finding, in the order of the files
 * @since 0.1
 */
public record KitLevelOneReport(List<Finding> findings) {

    /** A bound of a skill or a tool is exceeded, or a file has no place in a skill. */
    public static final String BOUNDS_EXCEEDED = "bounds_exceeded";

    /** A file is no UTF-8 text or cannot be read. */
    public static final String FILE_UNREADABLE = "file_unreadable";

    /** A stage of the ingestion validator would change the text, or a link leaves the skill. */
    public static final String CONTENT_REFUSED = "content_refused";

    /** The files on disk are no longer the digests the registry recorded. */
    public static final String CONTENT_CHANGED = "content_changed";

    /** The skill rule checker has a finding. */
    public static final String RULE_VIOLATION = "rule_violation";

    /** Two tools of a server map to one upstream tool name. */
    public static final String TOOL_NAME_COLLISION = "tool_name_collision";

    /**
     * One finding of level 1.
     *
     * @param file   the file of a skill or the tool of a server
     * @param reason the closed reason of the refusal
     * @param rule   the rule or the stage's finding kind
     * @param line   the refused line, for the rule {@code executable} a command line, or {@code null}
     * @since 0.1
     */
    @Builder
    public record Finding(String file, String reason, String rule, @Nullable String line) {

        /** @throws NullPointerException if the file, the reason or the rule is {@code null} */
        public Finding {
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(rule, "rule");
        }

        /** @return the refused line; empty where the finding names none */
        public Optional<String> lineValue() {
            return Optional.ofNullable(line);
        }
    }

    /**
     * @throws NullPointerException if the findings are {@code null}
     */
    public KitLevelOneReport {
        findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
    }

    /** @return whether level 1 refuses the item */
    public boolean refused() {
        return !findings.isEmpty();
    }

    /** @return the refused files or tools, in their order */
    public Set<String> files() {
        var files = new TreeSet<String>();
        findings.forEach(finding -> files.add(finding.file()));
        return files;
    }

    /**
     * @param file a file or tool
     * @return the refused lines of that file, in the order they were found
     */
    public List<String> refusedLines(String file) {
        return findings.stream().filter(finding -> finding.file().equals(file))
                .flatMap(finding -> finding.lineValue().stream()).toList();
    }
}
