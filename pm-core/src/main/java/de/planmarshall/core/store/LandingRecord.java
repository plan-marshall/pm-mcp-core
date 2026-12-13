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

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.Builder;

/**
 * One landing record of {@code landings.jsonl} (Store Schemas § Landing Record): the format version, the plan and the
 * landing envelope of link:../phase-workflows/05-finalize-review-metrics-descriptor.adoc[Phase Workflows
 * Specification, Landing Envelope], written as one document.
 * <p>
 * Every member is the member of the schema file {@code de/planmarshall/core/store/landing-record.schema.json} in that
 * file's order; the envelope is the schema file of {@code landing-envelope.json}, which this record references. The
 * schema files are pinned to {@link LandingRecordCodec} and {@link LandingEnvelopeCodec} by
 * {@code LandingRecordSchemaParityTest} and are never consulted at run time: the codec is the strict reader.
 * <p>
 * The record is one landing per {@code plan_id}; the store that appends it refuses a second record of one plan
 * ({@link LandingStore}).
 *
 * @param formatVersion the format version of the document; 1
 * @param planId        the plan the landing belongs to
 * @param envelope      the landing envelope
 * @since 0.1
 */
@Builder
public record LandingRecord(int formatVersion, String planId, LandingEnvelope envelope) {

    /** The one format version of the landing-record document. */
    public static final int FORMAT_VERSION = 1;

    /** The grammar of a plan id, the schema file's pattern. */
    static final Pattern PLAN_ID = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");

    /** The members of the record, in the order of the schema file. */
    public static final List<String> MEMBERS = List.of("format_version", "plan_id", "envelope");

    /** The members the record requires: every one of them. */
    public static final List<String> REQUIRED = MEMBERS;

    /**
     * @throws IllegalArgumentException if the format version is not the one of the document or the plan id is not one
     * @throws NullPointerException     if a value is {@code null}
     */
    public LandingRecord {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("'format_version' is %d: %d".formatted(FORMAT_VERSION, formatVersion));
        }
        Objects.requireNonNull(planId, "planId");
        if (!PLAN_ID.matcher(planId).matches()) {
            throw new IllegalArgumentException("'plan_id' is not a plan id: " + planId);
        }
        Objects.requireNonNull(envelope, "envelope");
        LandingEnvelopeCodec.planId(envelope).filter(envelopePlanId -> !envelopePlanId.equals(planId))
                .ifPresent(envelopePlanId -> {
                    throw new IllegalArgumentException(
                            "The envelope's plan_id is the record's: %s, not %s".formatted(planId, envelopePlanId));
                });
    }
}
