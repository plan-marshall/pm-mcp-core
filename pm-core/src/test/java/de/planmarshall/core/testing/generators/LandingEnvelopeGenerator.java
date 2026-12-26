/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.generators;

import de.cuioss.test.generator.TypedGenerator;
import java.util.LinkedHashMap;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.LandingEnvelope;
import de.planmarshall.core.store.LandingEnvelopeCodec;

/**
 * Generates a valid landing envelope with every member set: a merged landing whose figures, step record, waivers and
 * gaps, review facts, fix balance, late findings, findings, narrative, amendments and questions are present, and whose
 * completeness is stated.
 * <p>
 * The member values are the contract of the envelope (the outcomes, the fact states and the member names), so they are
 * written as literals here; the plan id is generated through the shared lower-case word generator.
 */
public final class LandingEnvelopeGenerator implements TypedGenerator<LandingEnvelope> {

    /** The one size of a plan without a fix, before its first fix and at the landing. */
    private static final String SIZE = "{\"lines_added\":4,\"lines_removed\":1}";

    private final TypedGenerator<String> words = new WordGenerator(4, 12);
    private final @Nullable String planId;

    /** Generates envelopes for a plan id chosen by the generator. */
    public LandingEnvelopeGenerator() {
        this.planId = null;
    }

    /**
     * @param planId the plan id every generated envelope names in its identity
     */
    public LandingEnvelopeGenerator(String planId) {
        this.planId = Objects.requireNonNull(planId, "planId");
    }

    @Override
    public LandingEnvelope next() {
        var id = planId == null ? "plan-" + words.next() : planId;
        var members = new LinkedHashMap<String, String>();
        members.put(LandingEnvelopeCodec.FIELD_IDENTITY, """
                {"plan_id":"%s","outcome":"merged","landing":"full","plan_sources":["description"],\
                "recipe":null,"prs":[1],\
                "merged_pr_numbers":{"value":[1],"provenance":"derived"},\
                "merge_commit_sha":{"value":"0123456789abcdef","provenance":"derived"},\
                "merge_state":{"value":"landed","provenance":"derived"},"owed":[]}"""
                .formatted(id));
        members.put(LandingEnvelopeCodec.FIELD_FIGURES, """
                {"total_tokens":{"value":{"total":1,"population":1},"provenance":"derived"},\
                "total_wall_seconds":{"value":1,"provenance":"derived"},\
                "wait_lapses":[{"value":1,"provenance":"derived"}],\
                "realized_footprint":{"value":["pm-core/src/main"],"provenance":"derived"},\
                "boundary":"provisional","measured_until":"2026-12-13T00:00:00Z","excluded_steps":[]}""");
        members.put(LandingEnvelopeCodec.FIELD_STEPS, "[]");
        members.put(LandingEnvelopeCodec.FIELD_WAIVERS_AND_GAPS, "{}");
        members.put(LandingEnvelopeCodec.FIELD_REVIEW, "{}");
        members.put(LandingEnvelopeCodec.FIELD_FIX_BALANCE, "[]");
        members.put(LandingEnvelopeCodec.FIELD_SIZE_BEFORE_FIX, SIZE);
        members.put(LandingEnvelopeCodec.FIELD_SIZE_AT_LANDING, SIZE);
        members.put(LandingEnvelopeCodec.FIELD_BINARY_FILES, "[]");
        members.put(LandingEnvelopeCodec.FIELD_LATE_FINDINGS, "[]");
        members.put(LandingEnvelopeCodec.FIELD_QUALITY_REPORT, "\"not_run\"");
        members.put(LandingEnvelopeCodec.FIELD_FINDINGS, "[]");
        members.put(LandingEnvelopeCodec.FIELD_NARRATIVE, "\"the landing of the plan\"");
        members.put(LandingEnvelopeCodec.FIELD_AMENDMENTS, "[]");
        members.put(LandingEnvelopeCodec.FIELD_QUESTIONS, "[]");
        members.put(LandingEnvelopeCodec.FIELD_COMPLETE, "true");
        members.put(LandingEnvelopeCodec.FIELD_MISSING_FACTS, "[]");
        return new LandingEnvelope(members);
    }
}
