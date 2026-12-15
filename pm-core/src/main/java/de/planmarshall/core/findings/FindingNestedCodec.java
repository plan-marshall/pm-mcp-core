/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.time.Instant;
import java.util.HashSet;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Finding.CarriedTo;
import de.planmarshall.core.findings.Finding.Evidence;
import de.planmarshall.core.findings.Finding.IntroducedBy;

/**
 * The strict reading and writing of the nested objects of a {@link Finding} record that are not handled by
 * {@link FindingCodec} itself: {@code carried_to}, {@code introduced_by} and {@code evidence}. The layout and the
 * field rules are those of the finding-record schema; every refusal is an {@link IllegalArgumentException} naming what
 * is wrong.
 *
 * @since 0.1
 */
@UtilityClass
class FindingNestedCodec {

    static Optional<CarriedTo> readCarriedTo(JsonParser parser, String name) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        FindingCodec.requireObject(parser, name);
        CarriedTo.Target target = null;
        @Nullable String ref = null;
        @Nullable Instant carriedAt = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = FindingCodec.nextField(parser, seen);
            switch (field) {
                case FindingCodec.FIELD_TARGET -> target = FindingCodec.wireValue(parser, field,
                        CarriedTo.Target::fromWireName);
                case FindingCodec.FIELD_REF -> ref = FindingCodec.string(parser, field);
                case FindingCodec.FIELD_CARRIED_AT -> carriedAt = FindingCodec.instant(parser, field);
                default -> throw FindingCodec.undeclared(field);
            }
        }
        FindingCodec.requireFields(seen, name, FindingCodec.FIELD_TARGET, FindingCodec.FIELD_REF,
                FindingCodec.FIELD_CARRIED_AT);
        return Optional.of(new CarriedTo(target, ref, carriedAt));
    }

    static void writeCarriedTo(JsonGenerator generator, @Nullable CarriedTo carriedTo) throws IOException {
        if (carriedTo == null) {
            generator.writeNullField(FindingCodec.FIELD_CARRIED_TO);
            return;
        }
        generator.writeObjectFieldStart(FindingCodec.FIELD_CARRIED_TO);
        generator.writeStringField(FindingCodec.FIELD_TARGET, carriedTo.target().wireName());
        generator.writeStringField(FindingCodec.FIELD_REF, carriedTo.ref());
        FindingCodec.writeInstant(generator, FindingCodec.FIELD_CARRIED_AT, carriedTo.carriedAt());
        generator.writeEndObject();
    }

    static Optional<IntroducedBy> readIntroducedBy(JsonParser parser, String name) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        FindingCodec.requireObject(parser, name);
        RemediationClass remediationClass = null;
        @Nullable Integer round = null;
        @Nullable String commitSha = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = FindingCodec.nextField(parser, seen);
            switch (field) {
                case FindingCodec.FIELD_REMEDIATION_CLASS -> remediationClass = FindingCodec.wireValue(parser, field,
                        RemediationClass::fromWireName);
                case FindingCodec.FIELD_ROUND -> round = FindingCodec.integer(parser, field);
                case FindingCodec.FIELD_COMMIT_SHA -> commitSha = FindingCodec.string(parser, field);
                default -> throw FindingCodec.undeclared(field);
            }
        }
        FindingCodec.requireFields(seen, name, FindingCodec.FIELD_REMEDIATION_CLASS, FindingCodec.FIELD_ROUND,
                FindingCodec.FIELD_COMMIT_SHA);
        return Optional.of(new IntroducedBy(remediationClass, round, commitSha));
    }

    static void writeIntroducedBy(JsonGenerator generator, @Nullable IntroducedBy introducedBy)
            throws IOException {
        if (introducedBy == null) {
            generator.writeNullField(FindingCodec.FIELD_INTRODUCED_BY);
            return;
        }
        generator.writeObjectFieldStart(FindingCodec.FIELD_INTRODUCED_BY);
        generator.writeStringField(FindingCodec.FIELD_REMEDIATION_CLASS, introducedBy.remediationClass().wireName());
        generator.writeNumberField(FindingCodec.FIELD_ROUND, introducedBy.round());
        generator.writeStringField(FindingCodec.FIELD_COMMIT_SHA, introducedBy.commitSha());
        generator.writeEndObject();
    }

    static Optional<Evidence> readEvidence(JsonParser parser, String name) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        FindingCodec.requireObject(parser, name);
        Evidence.EvidenceClass evidenceClass = null;
        @Nullable String ref = null;
        @Nullable Boolean claimRefuted = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = FindingCodec.nextField(parser, seen);
            switch (field) {
                case FindingCodec.FIELD_CLASS -> evidenceClass = FindingCodec.wireValue(parser, field,
                        Evidence.EvidenceClass::fromWireName);
                case FindingCodec.FIELD_REF -> ref = FindingCodec.nullableString(parser, field).orElse(null);
                case FindingCodec.FIELD_CLAIM_REFUTED -> claimRefuted = FindingCodec.bool(parser, field);
                default -> throw FindingCodec.undeclared(field);
            }
        }
        FindingCodec.requireFields(seen, name, FindingCodec.FIELD_CLASS);
        return Optional.of(new Evidence(evidenceClass, ref, Boolean.TRUE.equals(claimRefuted)));
    }

    static void writeEvidence(JsonGenerator generator, @Nullable Evidence evidence) throws IOException {
        if (evidence == null) {
            generator.writeNullField(FindingCodec.FIELD_EVIDENCE);
            return;
        }
        generator.writeObjectFieldStart(FindingCodec.FIELD_EVIDENCE);
        generator.writeStringField(FindingCodec.FIELD_CLASS, evidence.evidenceClass().wireName());
        FindingCodec.writeNullableString(generator, FindingCodec.FIELD_REF, evidence.ref());
        generator.writeBooleanField(FindingCodec.FIELD_CLAIM_REFUTED, evidence.claimRefuted());
        generator.writeEndObject();
    }
}
