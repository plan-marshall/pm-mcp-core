/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.report;

import java.util.List;
import java.util.Objects;


import org.jspecify.annotations.Nullable;

/**
 * An aspect a domain adds to the quality report (PM-EXT-5, Domain Extensions § Retrospective Aspect Extension Point).
 * It is compiled in, runs inside the engine and only for a plan whose realized change holds its domain. Like every
 * instrument it gates nothing.
 *
 * @since 0.1
 */
public interface RetrospectiveAspectInstrument {

    /** @return the domain it belongs to */
    String domainId();

    /** @return its name within the domain */
    String aspect();

    /** @return what it declares about itself */
    Instrument.Declaration declaration();

    /**
     * @param inputs the records of a plan its domain was detected for
     * @return what it found, or why it could not look
     */
    Result examine(QualityInputs inputs);

    /** @return its name in the report */
    default String instrument() {
        return domainId() + "/" + aspect();
    }

    /**
     * What an aspect found in one plan.
     *
     * @param unmeasured why it could not read its inputs; {@code null} when it could
     * @param findings   what it found, also when a part of its inputs was missing
     */
    record Result(@Nullable String unmeasured, List<Observation> findings) {

        /**
         * @throws NullPointerException     if the findings are {@code null}
         * @throws IllegalArgumentException if the reason is blank
         */
        public Result {
            findings = List.copyOf(findings);
            if (unmeasured != null && unmeasured.isBlank()) {
                throw new IllegalArgumentException("the reason why an aspect did not measure has a text");
            }
        }
    }

    /**
     * One thing an aspect found.
     *
     * @param code   what kind of finding it is
     * @param detail what it is about
     */
    record Observation(String code, String detail) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the code is blank
         */
        public Observation {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(detail, "detail");
            if (code.isBlank()) {
                throw new IllegalArgumentException("a finding of an aspect has a code");
            }
        }
    }
}
