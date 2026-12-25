/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonToken;

import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.LandingEnvelope;
import de.planmarshall.core.store.LandingEnvelopeCodec;
import de.planmarshall.core.store.ReferencesRecord.UnplannedChange;
import de.planmarshall.core.store.StrictJson;

/**
 * The unplanned changes of a plan as a member of its landing envelope (PM-IMPL-7; Phase Workflows § Landing Envelope,
 * <em>Waivers &amp; Gaps</em>): {@code waivers_and_gaps.unplanned_changes}, one object per change with its path and
 * its provenance, the data of {@link UnplannedChangesSection#asFacts(List, Map)}.
 * <p>
 * The specification lists the changes among the waivers and gaps, and the envelope's schema leaves the members of that
 * object open, so neither the codec nor the schema changes. The composer of the envelope, which is the assembly's,
 * calls this after it wrote the other members; the members it wrote are kept, copied as the
 * codec of the envelope copies them.
 *
 * @since 0.1
 */
@UtilityClass
public final class LandingGaps {

    /** The member of {@code waivers_and_gaps} that holds the unplanned changes. */
    public static final String FIELD_UNPLANNED_CHANGES = "unplanned_changes";

    /**
     * @param envelope     the envelope of the plan's landing
     * @param changes      the unplanned changes of the persisted references record, in its order
     * @param deliverables the deliverable of each task by its task id
     *                     ({@link UnplannedChangesSection#deliverables(List)})
     * @return the envelope with every change under {@code waivers_and_gaps}, in place of a list it held; a plan
     *         without a change states an empty list
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the member {@code waivers_and_gaps} of the envelope is no JSON object
     */
    public static LandingEnvelope withUnplannedChanges(LandingEnvelope envelope, List<UnplannedChange> changes,
            Map<String, String> deliverables) {
        Objects.requireNonNull(envelope, "envelope");
        var facts = UnplannedChangesSection.asFacts(changes, deliverables);
        var gaps = envelope.member(LandingEnvelopeCodec.FIELD_WAIVERS_AND_GAPS).orElse("{}");
        var out = new StringWriter();
        try (var generator = StrictJson.factory().createGenerator(out)) {
            generator.writeStartObject();
            copyOthers(gaps, generator);
            generator.writeArrayFieldStart(FIELD_UNPLANNED_CHANGES);
            for (var fact : facts) {
                write(fact, generator);
            }
            generator.writeEndArray();
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("The unplanned changes cannot be written into the envelope", e);
        }
        var members = new LinkedHashMap<>(envelope.members());
        members.put(LandingEnvelopeCodec.FIELD_WAIVERS_AND_GAPS, out.toString());
        return new LandingEnvelope(members);
    }

    private static void copyOthers(String gaps, JsonGenerator generator) throws IOException {
        try (var parser = StrictJson.factory().createParser(gaps)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw new IllegalArgumentException("The member '%s' is no JSON object"
                        .formatted(LandingEnvelopeCodec.FIELD_WAIVERS_AND_GAPS));
            }
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var name = parser.currentName();
                parser.nextToken();
                if (FIELD_UNPLANNED_CHANGES.equals(name)) {
                    parser.skipChildren();
                } else {
                    generator.writeFieldName(name);
                    generator.copyCurrentStructure(parser);
                }
            }
        }
    }

    private static void write(Map<String, Object> fact, JsonGenerator generator) throws IOException {
        generator.writeStartObject();
        for (var member : fact.entrySet()) {
            generator.writeFieldName(member.getKey());
            if (member.getValue() instanceof Integer number) {
                generator.writeNumber(number);
            } else {
                generator.writeString(String.valueOf(member.getValue()));
            }
        }
        generator.writeEndObject();
    }
}
