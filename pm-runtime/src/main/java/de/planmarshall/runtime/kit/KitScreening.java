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

import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What level 2 found in an item (PM-SKILL-6): the screener's verdict per file or tool, the server's own flag on every
 * absolute address in a skill's cleaned text, and the verdict of the item. The flag's spans stand beside the screener's
 * and are never merged into them.
 *
 * @param verdict    {@link IntakeVerdict#CLEAN} or {@link IntakeVerdict#SUSPICIOUS}
 * @param parts      the verdict per screened file or tool
 * @param flagSpans  the spans of the server's flag per flagged file, each with the reason {@code absolute_url}
 * @param lostReason why the item counts as suspicious without a verdict: the reason of a screener task that closed
 *                   without one, or that the recorded item is untrusted; {@code null} otherwise
 * @since 0.1
 */
@Builder
public record KitScreening(String verdict, Map<String, Part> parts,
Map<Path, List<AbsoluteAddressScan.Span>> flagSpans, @Nullable String lostReason) {

    /**
     * The verdict on one file or tool.
     *
     * @param verdict {@link IntakeVerdict#CLEAN} or {@link IntakeVerdict#SUSPICIOUS}; a missing or invalid verdict and
     *                a lost task count as suspicious
     * @param spans   the screener's spans
     * @param cached  whether the verdict came from the cache
     * @since 0.1
     */
    public record Part(String verdict, List<AbsoluteAddressScan.Span> spans, boolean cached) {

        /** @throws NullPointerException if the verdict or the spans are {@code null} */
        public Part {
            Objects.requireNonNull(verdict, "verdict");
            spans = List.copyOf(Objects.requireNonNull(spans, "spans"));
        }
    }

    /**
     * @throws NullPointerException if the verdict, the parts or the flag spans are {@code null}
     */
    public KitScreening {
        Objects.requireNonNull(verdict, "verdict");
        parts = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(parts, "parts")));
        var spans = new LinkedHashMap<Path, List<AbsoluteAddressScan.Span>>();
        Objects.requireNonNull(flagSpans, "flagSpans").forEach((file, found) -> {
            if (!found.isEmpty()) {
                spans.put(file, List.copyOf(found));
            }
        });
        flagSpans = Collections.unmodifiableMap(spans);
    }

    /** @return whether the item goes to the operator's wait instead of the labeller */
    public boolean suspicious() {
        return IntakeVerdict.SUSPICIOUS.equals(verdict);
    }

    /** @return why the item counts as suspicious without a verdict; empty where the verdicts decide */
    public Optional<String> lostReasonValue() {
        return Optional.ofNullable(lostReason);
    }
}
