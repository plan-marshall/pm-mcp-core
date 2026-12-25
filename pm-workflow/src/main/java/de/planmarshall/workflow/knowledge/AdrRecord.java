/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.knowledge;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One architecture decision record of a project, read from its file {@code NNN-<slug>.adoc} below a directory named
 * {@code adr} (PM-TOOL-3).
 * <p>
 * The identifier is the directory below {@code adr} and the number, so that the same number of two packages differs:
 * {@code doc/adr/007-x.adoc} is {@code 007} and {@code pm-core/doc/adr/core-store/007-y.adoc} is
 * {@code core-store/007}. The status is the text of the file, carried as it stands. A record is replaced when its
 * status begins with {@code Superseded by}: by the ADR of the project it names, or by something the project does not
 * hold.
 *
 * @param identifier   the directory below {@code adr} and the three-digit number
 * @param number       the number the file is named by
 * @param title        the title behind the number of the title line
 * @param status       the status text; empty when the file states none
 * @param date         the date the file states; {@code null} when it states none that parses
 * @param path         the repository-relative path of the file
 * @param text         the text of the file
 * @param supersededBy the repository-relative path of the ADR that replaced this one; {@code null} when the status
 *                     names none of the project's own
 * @param successorUnknown whether the status says that the record was replaced and names no ADR of the project
 * @since 0.1
 */
@Builder
public record AdrRecord(String identifier, int number, String title, String status, @Nullable LocalDate date,
String path, String text, @Nullable String supersededBy, boolean successorUnknown) {

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the record names its successor and calls it unknown
     */
    public AdrRecord {
        Objects.requireNonNull(identifier, "identifier");
        Objects.requireNonNull(title, "title");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(text, "text");
        if (supersededBy != null && successorUnknown) {
            throw new IllegalArgumentException("a successor that is named is not unknown: " + path);
        }
    }

    /** @return the path of the ADR that replaced this one; empty when the status names none of the project's own */
    public Optional<String> replacedBy() {
        return Optional.ofNullable(supersededBy);
    }

    /**
     * The values of this record in the index {@code facts.adr_index} of a task's facts.
     *
     * @param moduleIds the module ids the project's discovery knows
     * @return the identifier, the title, the status and the modules the record names
     */
    public IndexEntry indexEntry(Collection<String> moduleIds) {
        return new IndexEntry(identifier, title, status, ModuleMentions.in(text, moduleIds));
    }

    /**
     * One entry of {@code facts.adr_index}.
     *
     * @param identifier the identifier of the ADR
     * @param title      its title
     * @param status     its status text
     * @param modules    the module ids its text names, ordered
     * @since 0.1
     */
    @Builder
    public record IndexEntry(String identifier, String title, String status, List<String> modules) {

        /** @throws NullPointerException if a component is {@code null} */
        public IndexEntry {
            Objects.requireNonNull(identifier, "identifier");
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(status, "status");
            modules = List.copyOf(Objects.requireNonNull(modules, "modules"));
        }
    }
}
