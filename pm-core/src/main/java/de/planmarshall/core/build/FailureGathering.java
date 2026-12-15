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

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.FailureEnvelope;
import de.planmarshall.core.store.FailureEnvelope.FailureClass;
import de.planmarshall.core.store.JobId;

/**
 * Gathers {@code build}-class {@link FailureEnvelope} records from parsed build outputs, architectural-gate violations,
 * and unparsed build failures across all five closed build kinds: {@code compile}, {@code test},
 * {@code quality_gate}, {@code arch_gate}, and {@code unparsed}.
 *
 * @since 0.1
 */
@UtilityClass
public class FailureGathering {

    private static final String ARCH_GATE_SOURCE = "arch_gate";

    /**
     * Metadata supplied by the caller when gathering build failures for a plan/job state.
     *
     * @param planId        plan identifier
     * @param gatherJobId   id of the gathering job that executed, or {@code null} for store-only gathering
     * @param buildJobId    id of the failed build job (used for {@link TailParser} log URI even when
     *                      {@code gatherJobId} is {@code null}), or {@code null} to reuse {@code gatherJobId}
     * @param gatherStateId state or workflow step identifier that gathered the failure
     * @param gate          optional gate name, or {@code null}
     * @param source        tool or producer name (e.g. {@code maven}, {@code gradle}, {@code jest}, {@code pytest})
     * @param baseline      whether matched against baseline
     * @param waivable      whether failures in this batch are waivable
     * @param recordedAt    timestamp when failures were gathered
     * @since 0.1
     */
    @Builder
    public record Context(
    String planId,
    @Nullable JobId gatherJobId,
    @Nullable JobId buildJobId,
    String gatherStateId,
    @Nullable String gate,
    String source,
    boolean baseline,
    boolean waivable,
    Instant recordedAt) {

        /** Convenience 8-argument constructor defaulting {@code buildJobId} to {@code null}. */
        public Context(String planId, @Nullable JobId gatherJobId, String gatherStateId, @Nullable String gate,
                String source, boolean baseline, boolean waivable, Instant recordedAt) {
            this(planId, gatherJobId, null, gatherStateId, gate, source, baseline, waivable, recordedAt);
        }

        /** Validates required context components. */
        public Context {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(gatherStateId, "gatherStateId");
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(recordedAt, "recordedAt");
            if (planId.isBlank()) {
                throw new IllegalArgumentException("planId must not be blank");
            }
            if (gatherStateId.isBlank()) {
                throw new IllegalArgumentException("gatherStateId must not be blank");
            }
            if (source.isBlank()) {
                throw new IllegalArgumentException("source must not be blank");
            }
        }
    }

    /**
     * One architectural-boundary violation emitted by a module's {@code arch_gate} check.
     *
     * @param module  module where the violation occurred
     * @param file    optional repository-relative file path
     * @param line    optional line number
     * @param message violation description (redacted and bounded when gathered)
     * @since 0.1
     */
    @Builder
    public record ArchViolation(String module, @Nullable String file, @Nullable Integer line, String message) {

        /** Validates required fields. */
        public ArchViolation {
            Objects.requireNonNull(module, "module");
            Objects.requireNonNull(message, "message");
            if (module.isBlank()) {
                throw new IllegalArgumentException("module must not be blank");
            }
            if (message.isBlank()) {
                throw new IllegalArgumentException("message must not be blank");
            }
        }
    }

    /**
     * Result of gathering build failures: structured failure envelopes plus any gated tail excerpt for unparsed logs.
     *
     * @param envelopes      failure envelopes ready for storage or schema serialization (sequential {@code FL-1..})
     * @param excerptUri     log resource URI if a tail excerpt was captured, or {@code null}
     * @param excerpt        redacted bounded tail excerpt if accepted by {@link ExcerptValidator}, else {@code null}
     * @param excerptRefused whether {@link ExcerptValidator} refused the tail excerpt
     * @since 0.1
     */
    @Builder
    public record GatherResult(
    List<FailureEnvelope> envelopes,
    @Nullable String excerptUri,
    @Nullable String excerpt,
    boolean excerptRefused) {

        /** Defensively copies the envelopes list. */
        public GatherResult {
            envelopes = List.copyOf(envelopes);
        }
    }

    /**
     * Gathers {@code build}-class failure envelopes from a parsed build result, falling back to {@link TailParser} when
     * the build failed with no structured diagnostics ({@code failed_unparsed}).
     *
     * @param context   gathering context
     * @param parsed    parsed build output
     * @param rawLog    raw build log text when available (used for {@code failed_unparsed} tail excerpt), or {@code null}
     * @param validator ingestion validator gating untrusted tail excerpts
     * @return gathered failure envelopes and optional gated tail excerpt
     */
    public static GatherResult fromBuild(Context context, ParsedBuild parsed, @Nullable String rawLog,
            ExcerptValidator validator) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(parsed, "parsed");
        Objects.requireNonNull(validator, "validator");

        String jobIdValue = context.gatherJobId() == null ? null : context.gatherJobId().value();
        var envelopes = new ArrayList<FailureEnvelope>();
        int nextId = 1;
        for (Diagnostic diagnostic : parsed.diagnostics()) {
            String kind = FailureFingerprint.kindOf(diagnostic.category());
            String message = FailureFingerprint.prepareMessage(diagnostic.message());
            String file = diagnostic.file();
            Integer line = validLine(diagnostic.line()).orElse(null);
            String fingerprint = FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, kind, file, message);
            envelopes.add(FailureEnvelope.builder()
                    .failureId("FL-" + nextId++)
                    .gatherJobId(jobIdValue)
                    .gatherStateId(context.gatherStateId())
                    .failureClass(FailureClass.BUILD)
                    .kind(kind)
                    .source(context.source())
                    .file(file)
                    .line(line)
                    .message(message)
                    .fingerprint(fingerprint)
                    .excerptUri(null)
                    .baseline(context.baseline())
                    .gate(context.gate())
                    .waivable(context.waivable())
                    .recordedAt(context.recordedAt())
                    .build());
        }

        if (envelopes.isEmpty() && parsed.status() == BuildStatus.FAILURE) {
            Optional<TailParser.Result> tailOpt = parseTail(context, rawLog, validator);
            String message = tailOpt.map(TailParser.Result::message).orElse("Build failed without parsed diagnostics");
            String fingerprint = tailOpt.map(TailParser.Result::fingerprint).orElseGet(
                    () -> FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, FailureEnvelope.KIND_UNPARSED, null,
                            message));
            String excerptUri = tailOpt.map(TailParser.Result::excerptUri).orElse(null);
            envelopes.add(FailureEnvelope.builder()
                    .failureId("FL-1")
                    .gatherJobId(jobIdValue)
                    .gatherStateId(context.gatherStateId())
                    .failureClass(FailureClass.BUILD)
                    .kind(FailureEnvelope.KIND_UNPARSED)
                    .source(TailParser.SOURCE)
                    .file(null)
                    .line(null)
                    .message(message)
                    .fingerprint(fingerprint)
                    .excerptUri(excerptUri)
                    .baseline(context.baseline())
                    .gate(context.gate())
                    .waivable(context.waivable())
                    .recordedAt(context.recordedAt())
                    .build());
            return new GatherResult(envelopes, excerptUri, tailOpt.map(TailParser.Result::excerpt).orElse(null),
                    tailOpt.map(TailParser.Result::excerptRefused).orElse(false));
        }

        return new GatherResult(envelopes, null, null, false);
    }

    /**
     * Gathers {@code build}-class failure envelopes of kind {@link FailureEnvelope#KIND_ARCH_GATE} from architectural
     * boundary violations.
     *
     * @param context    gathering context
     * @param violations architectural violations reported by the arch gate
     * @return failure envelopes for the violations
     */
    public static List<FailureEnvelope> fromArchViolations(Context context, List<ArchViolation> violations) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(violations, "violations");
        String jobIdValue = context.gatherJobId() == null ? null : context.gatherJobId().value();
        var envelopes = new ArrayList<FailureEnvelope>(violations.size());
        int nextId = 1;
        for (ArchViolation violation : violations) {
            String message = FailureFingerprint.prepareMessage(violation.message());
            String file = violation.file();
            Integer line = validLine(violation.line()).orElse(null);
            String fingerprint = FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, FailureEnvelope.KIND_ARCH_GATE,
                    file, message);
            envelopes.add(FailureEnvelope.builder()
                    .failureId("FL-" + nextId++)
                    .gatherJobId(jobIdValue)
                    .gatherStateId(context.gatherStateId())
                    .failureClass(FailureClass.BUILD)
                    .kind(FailureEnvelope.KIND_ARCH_GATE)
                    .source(ARCH_GATE_SOURCE)
                    .file(file)
                    .line(line)
                    .message(message)
                    .fingerprint(fingerprint)
                    .excerptUri(null)
                    .baseline(context.baseline())
                    .gate(context.gate())
                    .waivable(context.waivable())
                    .recordedAt(context.recordedAt())
                    .build());
        }
        return List.copyOf(envelopes);
    }

    private static Optional<TailParser.Result> parseTail(Context context, @Nullable String rawLog,
            ExcerptValidator validator) {
        JobId logJobId = context.buildJobId() != null ? context.buildJobId() : context.gatherJobId();
        if (rawLog == null || logJobId == null) {
            return Optional.empty();
        }
        return Optional.of(TailParser.parse(context.planId(), logJobId, rawLog, validator));
    }

    private static Optional<Integer> validLine(@Nullable Integer line) {
        return line != null && line >= 1 ? Optional.of(line) : Optional.empty();
    }
}
