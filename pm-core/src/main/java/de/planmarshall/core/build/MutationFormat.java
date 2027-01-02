/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

/**
 * The format of a mutation report that {@link MutationReport} describes, with the unit its report locates a mutant by.
 * <p>
 * Each format names the identifier a build-system record carries as {@code mutation_parser} (Job Runtime § Native
 * Mutation Report Parsers) and the location style that decides the unit a changed range or method is judged in.
 *
 * @since 0.1
 */
public enum MutationFormat {

    /** PIT's XML mutation report ({@code mutations.xml}), which locates a mutant by class and line. */
    PIT_XML("pit-xml", LocatesBy.CLASS_AND_LINE),

    /** The mutation-testing-report-schema JSON, which locates a mutant by file and line range. */
    MUTATION_REPORT_JSON("mutation-report-json", LocatesBy.LINE_RANGE);

    /**
     * The unit a report locates a mutant by, as the mutation step names it.
     *
     * @since 0.1
     */
    public enum LocatesBy {

        /** The report names the mutated class, method and line. */
        CLASS_AND_LINE("class_and_line"),

        /** The report names the file and the line range of the mutant. */
        LINE_RANGE("line_range");

        private final String wireName;

        LocatesBy(String wireName) {
            this.wireName = wireName;
        }

        /**
         * @return the recorded name of the location style
         */
        public String wireName() {
            return wireName;
        }
    }

    private final String id;

    private final LocatesBy locatesBy;

    MutationFormat(String id, LocatesBy locatesBy) {
        this.id = id;
        this.locatesBy = locatesBy;
    }

    /**
     * Returns the identifier of this format.
     *
     * @return the identifier used as the build-system record's {@code mutation_parser} and in a refusal reason
     */
    public String id() {
        return id;
    }

    /**
     * Returns the unit this format locates a mutant by.
     *
     * @return the location style that decides the unit of a mutation run
     */
    public LocatesBy locatesBy() {
        return locatesBy;
    }
}
