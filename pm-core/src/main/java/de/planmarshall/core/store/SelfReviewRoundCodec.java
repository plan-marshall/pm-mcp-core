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

import static de.planmarshall.core.store.StrictJson.FIELD_FORMAT_VERSION;
import static de.planmarshall.core.store.StrictJson.array;
import static de.planmarshall.core.store.StrictJson.bool;
import static de.planmarshall.core.store.StrictJson.instant;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.nullableString;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.stringList;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;
import static de.planmarshall.core.store.StrictJson.writeInstant;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.validation.SelfReviewSubmission.RoundOutcome;
import de.planmarshall.core.store.SelfReviewRoundRecord.Outcome;
import de.planmarshall.core.store.SelfReviewRoundRecord.Scope;
import de.planmarshall.core.store.SelfReviewRoundRecord.Site;

/**
 * Reads and writes one line of {@code self-review-rounds.jsonl} (PM-IMPL-2): a {@link SelfReviewRoundRecord} in the one
 * shape {@code self-review-round.schema.json} declares.
 * <p>
 * The reader accepts every field exactly once and no other. The two counts of the findings are written beside the
 * findings they count, and a line whose counts do not fit its findings is refused.
 *
 * @since 0.1
 */
@UtilityClass
public class SelfReviewRoundCodec {

    private static final String RECORD = "self-review round";

    private static final String FIELD_ROUND = "round";
    private static final String FIELD_AT = "at";
    private static final String FIELD_SCOPE = "scope";
    private static final String FIELD_BASE = "base";
    private static final String FIELD_HEAD = "head_at_completion";
    private static final String FIELD_ANCHOR = "anchor";
    private static final String FIELD_OUTCOME = "outcome";
    private static final String FIELD_REASON = "reason";
    private static final String FIELD_VERDICT = "verdict";
    private static final String FIELD_MAY_CLOSE = "may_close";
    private static final String FIELD_DOMAINS = "domains";
    private static final String FIELD_DETECTORS = "detectors";
    private static final String FIELD_UNAPPLICABLE = "unapplicable";
    private static final String FIELD_NOT_SCANNED = "not_scanned";
    private static final String FIELD_UNCOVERED = "uncovered_content_classes";
    private static final String FIELD_UNKNOWN_TARGET = "unknown_target_class";
    private static final String FIELD_COHORT = "cohort_size";
    private static final String FIELD_COHORT_TOTAL = "cohort_size_total";
    private static final String FIELD_FINDINGS_TOTAL = "findings_total";
    private static final String FIELD_SELF_SEEDED_TOTAL = "findings_self_seeded";
    private static final String FIELD_FINDINGS = "findings";
    private static final String FIELD_OUT_OF_SURFACE = "observed_out_of_surface";
    private static final String FIELD_NOT_DERIVED = "consumers_not_derived";

    private static final String FIELD_FINDING_ID = "finding_id";
    private static final String FIELD_PATH = "path";
    private static final String FIELD_LINE = "line";
    private static final String FIELD_SELF_SEEDED = "self_seeded";
    private static final String FIELD_REPEAT_COUNT = "repeat_count";

    /** The members of a line, in the order of the schema; every one is required. */
    static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_ROUND, FIELD_AT, FIELD_SCOPE, FIELD_BASE,
            FIELD_HEAD, FIELD_ANCHOR, FIELD_OUTCOME, FIELD_REASON, FIELD_VERDICT, FIELD_MAY_CLOSE, FIELD_DOMAINS,
            FIELD_DETECTORS, FIELD_UNAPPLICABLE, FIELD_NOT_SCANNED, FIELD_UNCOVERED, FIELD_UNKNOWN_TARGET,
            FIELD_COHORT, FIELD_COHORT_TOTAL, FIELD_FINDINGS_TOTAL, FIELD_SELF_SEEDED_TOTAL, FIELD_FINDINGS,
            FIELD_OUT_OF_SURFACE, FIELD_NOT_DERIVED);

    /** The members of a finding, in the order of the schema; every one is required. */
    static final List<String> SITE_MEMBERS = List.of(FIELD_FINDING_ID, FIELD_PATH, FIELD_LINE, FIELD_SELF_SEEDED,
            FIELD_REPEAT_COUNT);

    /**
     * @param round a round
     * @return the round as one JSON object, UTF-8 encoded, without a newline
     */
    public static byte[] write(SelfReviewRoundRecord round) {
        Objects.requireNonNull(round, RECORD);
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, SelfReviewRoundRecord.FORMAT_VERSION);
            generator.writeNumberField(FIELD_ROUND, round.round());
            writeInstant(generator, FIELD_AT, round.at());
            generator.writeStringField(FIELD_SCOPE, round.scope().wireName());
            generator.writeStringField(FIELD_BASE, round.base());
            generator.writeStringField(FIELD_HEAD, round.headAtCompletion());
            generator.writeStringField(FIELD_ANCHOR, round.anchor());
            generator.writeStringField(FIELD_OUTCOME, round.outcome().wireName());
            generator.writeStringField(FIELD_REASON, round.reason());
            var verdict = round.verdict();
            generator.writeStringField(FIELD_VERDICT, verdict == null ? null : verdict.wireName());
            generator.writeBooleanField(FIELD_MAY_CLOSE, round.mayClose());
            writeList(generator, FIELD_DOMAINS, round.domains());
            writeList(generator, FIELD_DETECTORS, round.detectors());
            writeList(generator, FIELD_UNAPPLICABLE, round.unapplicable());
            writeList(generator, FIELD_NOT_SCANNED, round.notScanned());
            writeList(generator, FIELD_UNCOVERED, round.uncoveredContentClasses());
            generator.writeStringField(FIELD_UNKNOWN_TARGET, round.unknownTargetClass());
            generator.writeNumberField(FIELD_COHORT, round.cohortSize());
            generator.writeNumberField(FIELD_COHORT_TOTAL, round.cohortSizeTotal());
            generator.writeNumberField(FIELD_FINDINGS_TOTAL, round.findingsTotal());
            generator.writeNumberField(FIELD_SELF_SEEDED_TOTAL, round.findingsSelfSeeded());
            generator.writeArrayFieldStart(FIELD_FINDINGS);
            for (var site : round.findings()) {
                writeSite(generator, site);
            }
            generator.writeEndArray();
            writeList(generator, FIELD_OUT_OF_SURFACE, round.observedOutOfSurface());
            generator.writeNumberField(FIELD_NOT_DERIVED, round.consumersNotDerived());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("A self-review round cannot be written", e);
        }
        return out.toByteArray();
    }

    private static void writeSite(JsonGenerator generator, Site site) throws IOException {
        generator.writeStartObject();
        generator.writeStringField(FIELD_FINDING_ID, site.findingId());
        generator.writeStringField(FIELD_PATH, site.path());
        var line = site.line();
        if (line == null) {
            generator.writeNullField(FIELD_LINE);
        } else {
            generator.writeNumberField(FIELD_LINE, line);
        }
        generator.writeBooleanField(FIELD_SELF_SEEDED, site.selfSeeded());
        generator.writeNumberField(FIELD_REPEAT_COUNT, site.repeatCount());
        generator.writeEndObject();
    }

    private static void writeList(JsonGenerator generator, String field, List<String> values) throws IOException {
        generator.writeArrayFieldStart(field);
        for (var value : values) {
            generator.writeString(value);
        }
        generator.writeEndArray();
    }

    /**
     * @param file     the file the line was read from, named by a refusal
     * @param document one line, UTF-8 encoded
     * @return the round
     * @throws StoreRefusal if the line declares another format version or does not have the one shape of a round
     */
    public static SelfReviewRoundRecord read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, SelfReviewRoundRecord.FORMAT_VERSION, SelfReviewRoundCodec::readObject);
    }

    private static SelfReviewRoundRecord readObject(JsonParser parser) throws IOException {
        requireObject(parser, RECORD);
        var round = SelfReviewRoundRecord.builder();
        var findings = List.<Site>of();
        var findingsTotal = 0;
        var selfSeeded = 0;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> number(parser, field);
                case FIELD_ROUND -> round.round(number(parser, field));
                case FIELD_AT -> round.at(instant(parser, field));
                case FIELD_SCOPE -> round.scope(value(field, Scope.fromWireName(string(parser, field))));
                case FIELD_BASE -> round.base(string(parser, field));
                case FIELD_HEAD -> round.headAtCompletion(string(parser, field));
                case FIELD_ANCHOR -> round.anchor(nullableString(parser, field).orElse(null));
                case FIELD_OUTCOME -> round.outcome(value(field, Outcome.fromWireName(string(parser, field))));
                case FIELD_REASON -> round.reason(nullableString(parser, field).orElse(null));
                case FIELD_VERDICT -> round.verdict(verdict(parser, field));
                case FIELD_MAY_CLOSE -> round.mayClose(bool(parser, field));
                case FIELD_DOMAINS -> round.domains(stringList(parser, field));
                case FIELD_DETECTORS -> round.detectors(stringList(parser, field));
                case FIELD_UNAPPLICABLE -> round.unapplicable(stringList(parser, field));
                case FIELD_NOT_SCANNED -> round.notScanned(stringList(parser, field));
                case FIELD_UNCOVERED -> round.uncoveredContentClasses(stringList(parser, field));
                case FIELD_UNKNOWN_TARGET -> round.unknownTargetClass(nullableString(parser, field).orElse(null));
                case FIELD_COHORT -> round.cohortSize(number(parser, field));
                case FIELD_COHORT_TOTAL -> round.cohortSizeTotal(number(parser, field));
                case FIELD_FINDINGS_TOTAL -> findingsTotal = number(parser, field);
                case FIELD_SELF_SEEDED_TOTAL -> selfSeeded = number(parser, field);
                case FIELD_FINDINGS -> findings = array(parser, field, (each, _) -> readSite(each));
                case FIELD_OUT_OF_SURFACE -> round.observedOutOfSurface(stringList(parser, field));
                case FIELD_NOT_DERIVED -> round.consumersNotDerived(number(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, RECORD, MEMBERS.toArray(String[]::new));
        try {
            var read = round.findings(findings).build();
            if (read.findingsTotal() != findingsTotal || read.findingsSelfSeeded() != selfSeeded) {
                throw unreadable("%s: the counts %d and %d do not fit its findings".formatted(RECORD, findingsTotal,
                        selfSeeded));
            }
            return read;
        } catch (IllegalArgumentException e) {
            throw unreadable("%s: %s".formatted(RECORD, e.getMessage()), e);
        }
    }

    private static Site readSite(JsonParser parser) throws IOException {
        requireObject(parser, FIELD_FINDINGS);
        var site = Site.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FINDING_ID -> site.findingId(string(parser, field));
                case FIELD_PATH -> site.path(nullableString(parser, field).orElse(null));
                case FIELD_LINE -> site.line(parser.currentToken() == JsonToken.VALUE_NULL ? null
                        : number(parser, field));
                case FIELD_SELF_SEEDED -> site.selfSeeded(bool(parser, field));
                case FIELD_REPEAT_COUNT -> site.repeatCount(number(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, FIELD_FINDINGS, SITE_MEMBERS.toArray(String[]::new));
        try {
            return site.build();
        } catch (IllegalArgumentException e) {
            throw unreadable("%s: %s".formatted(RECORD, e.getMessage()), e);
        }
    }

    private static int number(JsonParser parser, String field) throws IOException {
        var number = StrictJson.integer(parser, field);
        if (number < 0 || number > Integer.MAX_VALUE) {
            throw unreadable("'%s' is out of range: %d".formatted(field, number));
        }
        return (int) number;
    }

    private static @Nullable RoundOutcome verdict(JsonParser parser, String field) throws IOException {
        var name = nullableString(parser, field);
        return name.isEmpty() ? null : value(field, Arrays.stream(RoundOutcome.values())
                .filter(outcome -> outcome.wireName().equals(name.get())).findFirst());
    }

    private static <T> T value(String field, Optional<T> value) {
        return value.orElseThrow(() -> unreadable("'%s' has a value the schema does not know".formatted(field)));
    }
}
