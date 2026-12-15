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

import java.util.Objects;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.store.FailureEnvelope;
import de.planmarshall.core.store.JobId;

/**
 * Unknown-tool and unparsed-failure fallback parser producing an {@code unparsed} failure summary, canonical log
 * resource URI, and bounded redacted excerpt gated by {@link ExcerptValidator}.
 *
 * @since 0.1
 */
@UtilityClass
public class TailParser {

    /** Source name recorded when an unknown tool or unparsed tail fails a build. */
    public static final String SOURCE = "unknown";

    private static final String DEFAULT_MESSAGE = "Unknown build tool failed with unparsed output";
    private static final String REFUSED_EXCERPT_MESSAGE =
            "Unknown build tool failed with unparsed output (tail excerpt refused by validator)";

    /**
     * Result of parsing an unknown or unparsed failure log tail.
     *
     * @param kind           always {@link FailureEnvelope#KIND_UNPARSED}
     * @param source         always {@link #SOURCE}
     * @param message        redacted single-line summary within {@link FailureEnvelope#MAX_MESSAGE_CODE_POINTS}
     * @param excerptUri     canonical resource URI pointing to the full job log
     * @param excerpt        redacted bounded excerpt, or {@code null} if {@code excerptRefused} is {@code true}
     * @param excerptRefused whether {@link ExcerptValidator} refused the redacted tail
     * @param fingerprint    64-hex SHA-256 deduplication fingerprint
     * @since 0.1
     */
    @Builder
    public record Result(
    String kind,
    String source,
    String message,
    String excerptUri,
    @Nullable String excerpt,
    boolean excerptRefused,
    String fingerprint) {
    }

    /**
     * Parses a failed build log tail for an unknown tool (or a failed build with no structured diagnostics).
     *
     * @param planId    plan identifier
     * @param jobId     job identifier of the failed build
     * @param rawLog    raw untrusted build log text
     * @param validator ingestion validator port checking the bounded, redacted excerpt before persistence
     * @return parsed tail summary and gated excerpt
     */
    public static Result parse(String planId, JobId jobId, String rawLog, ExcerptValidator validator) {
        Objects.requireNonNull(planId, "planId");
        Objects.requireNonNull(jobId, "jobId");
        Objects.requireNonNull(rawLog, "rawLog");
        Objects.requireNonNull(validator, "validator");

        var evidence = UnparsedEvidence.of(planId, jobId, rawLog);
        boolean refused = validator.isRefused(evidence.excerpt());
        String summary = summaryMessage(evidence.excerpt(), refused, validator);
        String fingerprint = FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, FailureEnvelope.KIND_UNPARSED, null,
                summary);
        return new Result(
                FailureEnvelope.KIND_UNPARSED,
                SOURCE,
                summary,
                evidence.excerptUri(),
                refused ? null : evidence.excerpt(),
                refused,
                fingerprint);
    }

    private static String summaryMessage(String excerpt, boolean excerptRefused, ExcerptValidator validator) {
        if (excerptRefused) {
            return REFUSED_EXCERPT_MESSAGE;
        }
        String lastNonBlank = lastNonBlankLine(excerpt);
        if (lastNonBlank.isBlank()) {
            return DEFAULT_MESSAGE;
        }
        String redacted = SecretRedactor.redactText(lastNonBlank).orElseThrow()
                .replace('\r', ' ')
                .replace('\n', ' ')
                .strip();
        String bounded = FailureFingerprint.bounded(redacted);
        if (bounded.isBlank() || validator.isRefused(bounded)) {
            return DEFAULT_MESSAGE;
        }
        return bounded;
    }

    private static String lastNonBlankLine(String text) {
        var lines = text.split("\n", -1);
        for (int index = lines.length - 1; index >= 0; index--) {
            if (!lines[index].isBlank()) {
                return lines[index];
            }
        }
        return "";
    }
}
