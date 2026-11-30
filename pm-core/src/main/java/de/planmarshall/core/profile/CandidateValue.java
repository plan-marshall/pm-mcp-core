/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One entry of the verification record's {@code values[]} (PM-CLIENT-5, Harness Profiles § Profile Verification): the
 * profile pointer a stage settles, the status of the value, the closed outcome code and the figures.
 * <p>
 * Every member is untrusted input: the pointer names a value of the draft, the code is a value of the stage vocabulary,
 * and the figures are the five closed integers. A value that carries a path, a control character or a string over the
 * bound is refused before it can reach a record.
 *
 * @param pointer the JSON Pointer of the profile value the stage settles
 * @param status  the status of the value
 * @param code    the closed outcome code of the stage; {@code null} when no code is recorded
 * @param figures the closed integer figures of the value, empty when none
 * @since 0.1
 */
@Builder
public record CandidateValue(String pointer, ValueStatus status, @Nullable String code, Map<String, Long> figures) {

    /** The longest profile pointer a value carries. */
    public static final int MAX_POINTER = 512;

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the pointer is not a bounded JSON Pointer, the code is not a code of the stage
     *                                  vocabulary, or a figure key is not one of the five
     */
    public CandidateValue {
        Objects.requireNonNull(status, "status");
        RecordTexts.pointer(pointer);
        if (code != null && !VerificationStages.isCode(code)) {
            throw new IllegalArgumentException("Not an outcome code of a stage: " + code);
        }
        figures = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(figures, "figures")));
        for (var entry : figures.entrySet()) {
            if (!VerificationStages.FIGURE_KEYS.contains(entry.getKey())) {
                throw new IllegalArgumentException("Not a figure key: " + entry.getKey());
            }
            if (entry.getValue() == null || entry.getValue() < 0) {
                throw new IllegalArgumentException("A figure is a non-negative integer: " + entry.getKey());
            }
        }
    }
}
