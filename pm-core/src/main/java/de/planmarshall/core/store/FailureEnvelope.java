/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One persisted failure envelope in {@code plans/<plan_id>/evidence/failures.jsonl} (Store Schemas § Failure Envelope,
 * {@code failure-envelope.schema.json}).
 * <p>
 * The envelope is a uniform container emitted by every failure-gathering surface so downstream triage, deduplication
 * and baseline comparisons consume one schema across build, CI, review, analysis, merge-conflict and quality-gate
 * failures. Every instance of class {@link FailureClass#BUILD} uses the closed {@link #BUILD_KINDS} vocabulary.
 *
 * @param failureId     unique failure id ({@code FL-<n>})
 * @param gatherJobId   id of the job that gathered the failure ({@code ^[bcgp]-[0-9a-f]{16}$}), or {@code null}
 * @param gatherStateId state or step identifier during which the failure was gathered
 * @param failureClass  top-level failure class
 * @param kind          class-specific kind ({@link #BUILD_KINDS} when class is {@link FailureClass#BUILD})
 * @param source        tool or producer name (e.g. {@code maven}, {@code unknown}, {@code arch_gate})
 * @param file          repository-relative file path when known, or {@code null}
 * @param line          1-based line number when known, or {@code null}
 * @param message       single redacted line of untrusted diagnostic text, at most {@value #MAX_MESSAGE_CODE_POINTS} code
 *                      points
 * @param fingerprint   64-hex SHA-256 deduplication fingerprint
 * @param excerptUri    pointer to the full log or bounded excerpt when available, or {@code null}
 * @param baseline      whether this failure matched the recorded baseline
 * @param gate          gate name when emitted inside a gate check, or {@code null}
 * @param waivable      whether this failure may be waived
 * @param recordedAt    timestamp when the envelope was recorded
 * @since 0.1
 */
@Builder(toBuilder = true)
public record FailureEnvelope(
String failureId,
@Nullable String gatherJobId,
String gatherStateId,
FailureClass failureClass,
String kind,
String source,
@Nullable String file,
@Nullable Integer line,
String message,
String fingerprint,
@Nullable String excerptUri,
boolean baseline,
@Nullable String gate,
boolean waivable,
Instant recordedAt) {

    /** The format version written and accepted by {@link FailureEnvelopeCodec}. */
    public static final int FORMAT_VERSION = 1;

    /** Maximum length of {@link #message()} in Unicode code points ({@code maxLength} in the schema). */
    public static final int MAX_MESSAGE_CODE_POINTS = 400;

    /** Build failure kind for compilation and dependency resolution failures. */
    public static final String KIND_COMPILE = "compile";

    /** Build failure kind for test failures. */
    public static final String KIND_TEST = "test";

    /** Build failure kind for lint, type-check, rewrite, collection, and static quality checks. */
    public static final String KIND_QUALITY_GATE = "quality_gate";

    /** Build failure kind for architectural boundary constraint violations. */
    public static final String KIND_ARCH_GATE = "arch_gate";

    /** Build failure kind for unrecognized diagnostics or unparsed failed build tails. */
    public static final String KIND_UNPARSED = "unparsed";

    /** The closed set of {@link #kind()} values admitted for {@link FailureClass#BUILD}. */
    public static final Set<String> BUILD_KINDS = Set.of(KIND_COMPILE, KIND_TEST, KIND_QUALITY_GATE, KIND_ARCH_GATE,
            KIND_UNPARSED);

    private static final Pattern FAILURE_ID_PATTERN = Pattern.compile("^FL-\\d+$");
    private static final Pattern GATHER_JOB_ID_PATTERN = Pattern.compile("^[bcgp]-[0-9a-f]{16}$");
    private static final Pattern FINGERPRINT_PATTERN = Pattern.compile("^[0-9a-f]{64}$");

    /**
     * Closed failure classes declared by {@code failure-envelope.schema.json}.
     *
     * @since 0.1
     */
    public enum FailureClass {
        /** Continuous-integration workflow or check failures. */
        CI("ci"),
        /** Local or daemon build, test, quality-gate, or arch-gate failures. */
        BUILD("build"),
        /** Pull-request or merge-request review findings. */
        REVIEW("review"),
        /** External static-analysis findings such as Sonar. */
        ANALYSIS("analysis"),
        /** Git merge-conflict failures. */
        MERGE_CONFLICT("merge_conflict"),
        /** Final quality-gate failures. */
        QGATE("qgate");

        private final String wireName;

        FailureClass(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name written to JSON */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a wire name from JSON
         * @return the matching failure class, or empty if unknown
         */
        public static Optional<FailureClass> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * Validates every schema invariant on construction.
     *
     * @throws NullPointerException     if a non-null field is {@code null}
     * @throws IllegalArgumentException if any value violates the schema patterns, bounds, or closed vocabularies
     */
    public FailureEnvelope {
        Objects.requireNonNull(failureId, "failureId");
        Objects.requireNonNull(gatherStateId, "gatherStateId");
        Objects.requireNonNull(failureClass, "failureClass");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(fingerprint, "fingerprint");
        Objects.requireNonNull(recordedAt, "recordedAt");

        validateIdentifiers(failureId, gatherJobId, gatherStateId, failureClass, kind, source, fingerprint);
        validateLocation(file, line);
        validateMessage(message);
        validateOptionalMarkers(excerptUri, gate);
    }

    private static void validateIdentifiers(String failureId, @Nullable String gatherJobId, String gatherStateId,
            FailureClass failureClass, String kind, String source, String fingerprint) {
        if (!FAILURE_ID_PATTERN.matcher(failureId).matches()) {
            throw new IllegalArgumentException("Invalid failureId (expected FL-<digits>): " + failureId);
        }
        if (gatherJobId != null && !GATHER_JOB_ID_PATTERN.matcher(gatherJobId).matches()) {
            throw new IllegalArgumentException("Invalid gatherJobId: " + gatherJobId);
        }
        requireNonBlank(gatherStateId, "gatherStateId must not be blank");
        requireNonBlank(kind, "kind must not be blank");
        if (failureClass == FailureClass.BUILD && !BUILD_KINDS.contains(kind)) {
            throw new IllegalArgumentException("Invalid build failure kind: " + kind);
        }
        requireNonBlank(source, "source must not be blank");
        if (!FINGERPRINT_PATTERN.matcher(fingerprint).matches()) {
            throw new IllegalArgumentException("Invalid fingerprint (expected 64 lowercase hex chars): " + fingerprint);
        }
    }

    private static void validateLocation(@Nullable String file, @Nullable Integer line) {
        if (file != null && file.isBlank()) {
            throw new IllegalArgumentException("file must not be blank when present");
        }
        if (line != null && line < 1) {
            throw new IllegalArgumentException("line must be >= 1 when present: " + line);
        }
    }

    private static void validateMessage(String message) {
        requireNonBlank(message, "message must not be blank");
        if (message.indexOf('\n') >= 0 || message.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("message must be a single line");
        }
        if (message.codePointCount(0, message.length()) > MAX_MESSAGE_CODE_POINTS) {
            throw new IllegalArgumentException(
                    "message exceeds " + MAX_MESSAGE_CODE_POINTS + " code points");
        }
    }

    private static void validateOptionalMarkers(@Nullable String excerptUri, @Nullable String gate) {
        if (excerptUri != null && excerptUri.isBlank()) {
            throw new IllegalArgumentException("excerptUri must not be blank when present");
        }
        if (gate != null && gate.isBlank()) {
            throw new IllegalArgumentException("gate must not be blank when present");
        }
    }

    private static void requireNonBlank(String value, String errorMessage) {
        if (value.isBlank()) {
            throw new IllegalArgumentException(errorMessage);
        }
    }
}
