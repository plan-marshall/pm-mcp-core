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

import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.requireArray;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Reads and writes the landing envelope (Phase Workflows Specification, Landing Envelope; Store Schemas § Landing
 * Record).
 * <p>
 * The codec is hand-written and strict. It refuses an unknown member of the closed top level, a missing member, a
 * member of another JSON kind, a fact that is no typed value with its provenance, a fact recovered by hand without
 * {@code verified_by}, {@code complete: false} without a non-empty {@code missing_facts}, and a merge fact present when
 * the plan did not merge — the rules the companion schema file states, which the parity test pins to this codec. The
 * rows of {@code fix_balance} and the two sizes are read by {@link LandingFixBalance}. The members whose shape the
 * specification only names ({@code steps}, {@code waivers_and_gaps}, {@code review}) are accepted as the coarse kind
 * they are: {@code steps} an array of open objects, {@code waivers_and_gaps} and {@code review} open objects.
 * <p>
 * The codec is the only reader and writer of an envelope: no production class validates a landing document against a
 * JSON schema. A member is carried as the raw JSON text it was read with, so an envelope that is read and written again
 * is unchanged.
 *
 * @since 0.1
 */
@UtilityClass
public class LandingEnvelopeCodec {

    /** The identity and merge facts. */
    public static final String FIELD_IDENTITY = "identity";

    /** The figures. */
    public static final String FIELD_FIGURES = "figures";

    /** The step record; its shape is not stated by the specification and it stays an array of open objects. */
    public static final String FIELD_STEPS = "steps";

    /** The name of the envelope document in a refusal; it is no file of its own. */
    private static final Path FILE = Path.of("landing-envelope.json");

    /** The waivers and gaps; its shape is not stated by the specification and it stays an open object. */
    public static final String FIELD_WAIVERS_AND_GAPS = "waivers_and_gaps";

    /** The review facts; their shape is not stated by the specification and they stay an open object. */
    public static final String FIELD_REVIEW = "review";

    /** The balance of the plan's fixes, one row per remediation round with a landed fix commit. */
    public static final String FIELD_FIX_BALANCE = "fix_balance";

    /** The size of the plan's change before its first fix. */
    public static final String FIELD_SIZE_BEFORE_FIX = "size_before_fix";

    /** The size of the plan's change at the landing. */
    public static final String FIELD_SIZE_AT_LANDING = "size_at_landing";

    /** The binary files the measured changes name; they count no lines. */
    public static final String FIELD_BINARY_FILES = "binary_files";

    /** The late findings and the quality report. */
    public static final String FIELD_LATE_FINDINGS = "late_findings";

    /** The quality report. */
    public static final String FIELD_QUALITY_REPORT = "quality_report";

    /** The plan's findings. */
    public static final String FIELD_FINDINGS = "findings";

    /** The narrative. */
    public static final String FIELD_NARRATIVE = "narrative";

    /** The plan's amendments. */
    public static final String FIELD_AMENDMENTS = "amendments";

    /** The answered question records. */
    public static final String FIELD_QUESTIONS = "questions";

    /** Whether the envelope is complete. */
    public static final String FIELD_COMPLETE = "complete";

    /** The facts a complete {@code false} names. */
    public static final String FIELD_MISSING_FACTS = "missing_facts";

    /** The members of the envelope, in the order of the schema file. */
    public static final List<String> MEMBERS = List.of(FIELD_IDENTITY, FIELD_FIGURES, FIELD_STEPS,
            FIELD_WAIVERS_AND_GAPS, FIELD_REVIEW, FIELD_FIX_BALANCE, FIELD_SIZE_BEFORE_FIX, FIELD_SIZE_AT_LANDING,
            FIELD_BINARY_FILES, FIELD_LATE_FINDINGS, FIELD_QUALITY_REPORT, FIELD_FINDINGS, FIELD_NARRATIVE,
            FIELD_AMENDMENTS, FIELD_QUESTIONS, FIELD_COMPLETE, FIELD_MISSING_FACTS);

    /** The members the envelope requires: every one of them. */
    public static final List<String> REQUIRED = MEMBERS;

    /** The value {@code quality_report} states when the retrospective did not run. */
    public static final String QUALITY_REPORT_NOT_RUN = "not_run";

    private static final String FIELD_VALUE = "value";
    private static final String FIELD_PROVENANCE = "provenance";
    private static final String FIELD_VERIFIED_BY = "verified_by";
    private static final String FIELD_PLAN_ID = "plan_id";
    private static final String FIELD_OUTCOME = "outcome";
    private static final String FIELD_LANDING = "landing";
    private static final String FIELD_PLAN_SOURCES = "plan_sources";
    private static final String FIELD_RECIPE = "recipe";
    private static final String FIELD_PRS = "prs";
    private static final String FIELD_MERGED_PR_NUMBERS = "merged_pr_numbers";
    private static final String FIELD_MERGE_COMMIT_SHA = "merge_commit_sha";
    private static final String FIELD_MERGE_STATE = "merge_state";
    private static final String FIELD_OWED = "owed";
    private static final String FIELD_TOTAL_TOKENS = "total_tokens";
    private static final String FIELD_TOTAL_WALL_SECONDS = "total_wall_seconds";
    private static final String FIELD_WAIT_LAPSES = "wait_lapses";
    private static final String FIELD_REALIZED_FOOTPRINT = "realized_footprint";
    private static final String FIELD_BOUNDARY = "boundary";
    private static final String FIELD_MEASURED_UNTIL = "measured_until";
    private static final String FIELD_EXCLUDED_STEPS = "excluded_steps";
    private static final String FIELD_FINDING_ID = "finding_id";
    private static final String FIELD_SOURCE = "source";
    private static final String FIELD_SEVERITY = "severity";
    private static final String FIELD_CARRIED_TO = "carried_to";

    private static final String DERIVED = "derived";
    private static final String RECOVERED_BY_HAND = "recovered_by_hand";
    private static final String PROVISIONAL = "provisional";
    private static final String MERGED = "merged";
    private static final String NOT_APPLICABLE = "n/a";

    private static final List<String> IDENTITY_REQUIRED = List.of(FIELD_PLAN_ID, FIELD_OUTCOME, FIELD_LANDING,
            FIELD_PLAN_SOURCES, FIELD_RECIPE, FIELD_PRS, FIELD_MERGE_STATE, FIELD_OWED);
    private static final List<String> OUTCOMES = List.of(MERGED, "handed_back", "returned", "no_change");
    private static final List<String> PLAN_SOURCES = Arrays.stream(SourceManifest.Kind.values())
            .map(SourceManifest.Kind::wireName).toList();
    private static final List<String> FIGURES_REQUIRED = List.of(FIELD_TOTAL_TOKENS, FIELD_TOTAL_WALL_SECONDS,
            FIELD_WAIT_LAPSES, FIELD_REALIZED_FOOTPRINT);
    private static final List<String> LATE_FINDING_MEMBERS = List.of(FIELD_FINDING_ID, FIELD_SOURCE, FIELD_SEVERITY,
            FIELD_CARRIED_TO);

    /**
     * @param envelope the envelope
     * @return the envelope as one JSON document, UTF-8 encoded
     */
    public static byte[] write(LandingEnvelope envelope) {
        Objects.requireNonNull(envelope, "landingEnvelope");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            write(generator, envelope);
        } catch (IOException e) {
            throw new UncheckedIOException("The landing envelope cannot be written", e);
        }
        var document = out.toByteArray();
        read(FILE, document);
        return document;
    }

    /**
     * Writes the envelope in the order of the schema file.
     *
     * @param generator the generator
     * @param envelope  the envelope
     * @throws IOException if the generator cannot write, or a member's raw text is no single JSON value
     */
    public static void write(JsonGenerator generator, LandingEnvelope envelope) throws IOException {
        Objects.requireNonNull(generator, "generator");
        Objects.requireNonNull(envelope, "envelope");
        generator.writeStartObject();
        for (var name : MEMBERS) {
            var text = envelope.members().get(name);
            if (text == null) {
                continue;
            }
            generator.writeFieldName(name);
            copyRaw(generator, name, text);
        }
        generator.writeEndObject();
    }

    /**
     * Reads an envelope document, refusing it as a {@link StoreRefusal} naming the file.
     *
     * @param file     the file the document was read from, named by a refusal
     * @param document an envelope document, UTF-8 encoded
     * @return the envelope
     * @throws StoreRefusal if the document does not have the one shape this codec accepts
     */
    public static LandingEnvelope read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        try (var parser = StrictJson.factory().createParser(document)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw unreadable("not a JSON object");
            }
            var envelope = read(parser);
            if (parser.nextToken() != null) {
                throw unreadable("content after the document");
            }
            return envelope;
        } catch (StrictJson.Malformed e) {
            throw StoreRefusal.unreadable(file, LandingRecord.FORMAT_VERSION, e.getMessage(), e.getCause());
        } catch (IOException e) {
            throw StoreRefusal.unreadable(file, LandingRecord.FORMAT_VERSION, String.valueOf(e.getMessage()), e);
        }
    }

    /**
     * @param envelope the envelope
     * @return the plan id the envelope's identity names; empty when it names none or the member is unreadable
     */
    public static Optional<String> planId(LandingEnvelope envelope) {
        return identityText(envelope, FIELD_PLAN_ID);
    }

    /**
     * @param envelope the envelope
     * @return the plan's outcome the envelope's identity names; empty when it names none or the member is unreadable
     */
    public static Optional<String> outcome(LandingEnvelope envelope) {
        return identityText(envelope, FIELD_OUTCOME);
    }

    private static Optional<String> identityText(LandingEnvelope envelope, String name) {
        Objects.requireNonNull(envelope, "envelope");
        var identity = envelope.members().get(FIELD_IDENTITY);
        if (identity == null) {
            return Optional.empty();
        }
        try (var parser = StrictJson.factory().createParser(identity)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                return Optional.empty();
            }
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = parser.currentName();
                parser.nextToken();
                if (name.equals(field) && parser.currentToken() == JsonToken.VALUE_STRING) {
                    return Optional.of(parser.getText());
                }
                parser.skipChildren();
            }
            return Optional.empty();
        } catch (IOException _) {
            return Optional.empty();
        }
    }

    /**
     * Reads the envelope from a parser positioned on its opening brace.
     *
     * @param parser the parser
     * @return the envelope, its members in the order of the schema file
     * @throws IOException if the document does not parse as JSON
     * @throws StrictJson.Malformed if the envelope does not have the one shape this codec accepts
     */
    public static LandingEnvelope read(JsonParser parser) throws IOException {
        requireObject(parser, "the landing envelope");
        var captured = new LinkedHashMap<String, String>();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            if (!MEMBERS.contains(field)) {
                throw undeclared(field);
            }
            var text = capture(parser);
            validate(field, text);
            captured.put(field, text);
        }
        requireFields(seen, "landing envelope", REQUIRED.toArray(String[]::new));
        var ordered = new LinkedHashMap<String, String>();
        MEMBERS.forEach(name -> {
            if (captured.containsKey(name)) {
                ordered.put(name, captured.get(name));
            }
        });
        requireInvariants(ordered);
        return new LandingEnvelope(ordered);
    }

    /** Captures the value the parser is positioned on as its JSON text. */
    private static String capture(JsonParser parser) throws IOException {
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.copyCurrentStructure(parser);
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    private static void copyRaw(JsonGenerator generator, String name, String text) throws IOException {
        try (var parser = StrictJson.factory().createParser(text)) {
            if (parser.nextToken() == null) {
                throw unreadable("'%s' is no JSON value".formatted(name));
            }
            generator.copyCurrentStructure(parser);
            if (parser.nextToken() != null) {
                throw unreadable("'%s' is no single JSON value".formatted(name));
            }
        }
    }

    /** Validates the captured text of one member. */
    private static void validate(String member, String text) {
        if (FIELD_COMPLETE.equals(member)) {
            if (!"true".equals(text) && !"false".equals(text)) {
                throw unreadable("'complete' must be a boolean");
            }
            return;
        }
        try (var parser = StrictJson.factory().createParser(text)) {
            if (parser.nextToken() == null) {
                throw unreadable("'%s' is empty".formatted(member));
            }
            switch (member) {
                case FIELD_IDENTITY -> readIdentity(parser);
                case FIELD_FIGURES -> readFigures(parser);
                case FIELD_STEPS, FIELD_FINDINGS, FIELD_AMENDMENTS, FIELD_QUESTIONS ->
                    readObjectArray(parser, member);
                case FIELD_WAIVERS_AND_GAPS, FIELD_REVIEW -> readOpenObject(parser, member);
                case FIELD_FIX_BALANCE -> LandingFixBalance.readRows(parser, member);
                case FIELD_SIZE_BEFORE_FIX, FIELD_SIZE_AT_LANDING -> LandingFixBalance.readSize(parser, member);
                case FIELD_LATE_FINDINGS -> readLateFindings(parser);
                case FIELD_QUALITY_REPORT -> readQualityReport(parser);
                case FIELD_NARRATIVE -> requireNonEmpty(string(parser, member), member);
                case FIELD_MISSING_FACTS, FIELD_BINARY_FILES -> readNonEmptyStringArray(parser, member);
                default -> throw undeclared(member);
            }
            if (parser.nextToken() != null) {
                throw unreadable("'%s' carries content after its value".formatted(member));
            }
        } catch (IOException e) {
            throw unreadable("'%s' does not parse as JSON".formatted(member), e);
        }
    }

    private static void readIdentity(JsonParser parser) throws IOException {
        requireObject(parser, FIELD_IDENTITY);
        String outcome = null;
        String mergeSha = null;
        String mergedPrs = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_PLAN_ID -> requirePattern(string(parser, field), field);
                case FIELD_OUTCOME -> outcome = enumValue(parser, field, OUTCOMES);
                case FIELD_LANDING -> requireNonEmpty(string(parser, field), field);
                case FIELD_PLAN_SOURCES -> readEnumArray(parser, field, PLAN_SOURCES);
                case FIELD_RECIPE -> readNullableString(parser, field);
                case FIELD_PRS -> readPrNumbers(parser, field);
                case FIELD_MERGED_PR_NUMBERS -> mergedPrs = readFact(parser, field);
                case FIELD_MERGE_COMMIT_SHA -> mergeSha = readFact(parser, field);
                case FIELD_MERGE_STATE -> readFact(parser, field);
                case FIELD_OWED -> readObjectArray(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "landing identity", IDENTITY_REQUIRED.toArray(String[]::new));
        if (MERGED.equals(outcome)) {
            requireFields(seen, "a merged landing identity",
                    FIELD_MERGE_COMMIT_SHA, FIELD_MERGED_PR_NUMBERS);
            requireNotNotApplicable(FIELD_MERGE_COMMIT_SHA, mergeSha);
            requireNotNotApplicable(FIELD_MERGED_PR_NUMBERS, mergedPrs);
        } else {
            requireAbsent(seen, "a landing that did not merge", FIELD_MERGE_COMMIT_SHA, FIELD_MERGED_PR_NUMBERS);
        }
    }

    private static void readFigures(JsonParser parser) throws IOException {
        requireObject(parser, FIELD_FIGURES);
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_TOTAL_TOKENS, FIELD_TOTAL_WALL_SECONDS, FIELD_REALIZED_FOOTPRINT -> readFact(parser, field);
                case FIELD_WAIT_LAPSES -> readFactArray(parser, field);
                case FIELD_BOUNDARY -> enumValue(parser, field, List.of(PROVISIONAL));
                case FIELD_MEASURED_UNTIL -> requireNonEmpty(string(parser, field), field);
                case FIELD_EXCLUDED_STEPS -> readNonEmptyStringArray(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "the landing figures", FIGURES_REQUIRED.toArray(String[]::new));
    }

    private static @Nullable String readFact(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        var seen = new HashSet<String>();
        String provenance = null;
        String value = null;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_VALUE -> {
                    if (parser.currentToken() == JsonToken.VALUE_STRING) {
                        value = parser.getText();
                    } else {
                        parser.skipChildren();
                    }
                }
                case FIELD_PROVENANCE -> provenance = enumValue(parser, field, List.of(DERIVED, RECOVERED_BY_HAND));
                case FIELD_VERIFIED_BY -> requireNonEmpty(string(parser, field), field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_VALUE, FIELD_PROVENANCE);
        if (RECOVERED_BY_HAND.equals(provenance) && !seen.contains(FIELD_VERIFIED_BY)) {
            throw unreadable("'%s' is recovered_by_hand and requires 'verified_by'".formatted(name));
        }
        return value;
    }

    /** A merge fact is never {@code "n/a"} on a landing that merged (Phase Workflows § Landing Envelope, rules). */
    private static void requireNotNotApplicable(String name, @Nullable String value) {
        if (NOT_APPLICABLE.equals(value)) {
            throw unreadable("'%s' is never 'n/a' on a merged landing".formatted(name));
        }
    }

    private static void readFactArray(JsonParser parser, String name) throws IOException {
        requireArray(parser, name);
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            readFact(parser, name);
        }
    }

    private static void readLateFindings(JsonParser parser) throws IOException {
        requireArray(parser, FIELD_LATE_FINDINGS);
        var index = 0;
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            var name = FIELD_LATE_FINDINGS + "[" + index++ + "]";
            requireObject(parser, name);
            var seen = new HashSet<String>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = nextField(parser, seen);
                if (!LATE_FINDING_MEMBERS.contains(field)) {
                    throw undeclared(field);
                }
                requireNonEmpty(string(parser, field), field);
            }
            requireFields(seen, name, LATE_FINDING_MEMBERS.toArray(String[]::new));
        }
    }

    // java:S6916 does not apply: the guarded case is a statement switch arm whose guard calls the parser, and the
    // repository's precedent (JobConfinementComposer) keeps the explicit if for the same shape.
    @SuppressWarnings("java:S6916")
    private static void readQualityReport(JsonParser parser) throws IOException {
        var token = parser.currentToken();
        if (token == null) {
            throw unreadable("'quality_report' must be an object or '%s'"
                    .formatted(QUALITY_REPORT_NOT_RUN));
        }
        switch (token) {
            case START_OBJECT -> parser.skipChildren();
            case VALUE_STRING -> {
                if (!QUALITY_REPORT_NOT_RUN.equals(parser.getText())) {
                    throw unreadable("'quality_report' is an object or '%s'".formatted(QUALITY_REPORT_NOT_RUN));
                }
            }
            default -> throw unreadable("'quality_report' must be an object or '%s'"
                    .formatted(QUALITY_REPORT_NOT_RUN));
        }
    }

    private static void readOpenObject(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        parser.skipChildren();
    }

    private static void readObjectArray(JsonParser parser, String name) throws IOException {
        requireArray(parser, name);
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            requireObject(parser, name);
            parser.skipChildren();
        }
    }

    private static void readNonEmptyStringArray(JsonParser parser, String name) throws IOException {
        requireArray(parser, name);
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            requireNonEmpty(string(parser, name), name);
        }
    }

    private static void readEnumArray(JsonParser parser, String name, List<String> allowed) throws IOException {
        requireArray(parser, name);
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            enumValue(parser, name, allowed);
        }
    }

    private static void readPrNumbers(JsonParser parser, String name) throws IOException {
        requireArray(parser, name);
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            if (parser.currentToken() != JsonToken.VALUE_NUMBER_INT || parser.getLongValue() < 1) {
                throw unreadable("'%s' holds pull-request numbers".formatted(name));
            }
        }
    }

    private static void readNullableString(JsonParser parser, String name) throws IOException {
        if (parser.currentToken() != JsonToken.VALUE_NULL) {
            string(parser, name);
        }
    }

    private static String enumValue(JsonParser parser, String name, List<String> allowed) throws IOException {
        var value = string(parser, name);
        if (!allowed.contains(value)) {
            throw unreadable("'%s' has the undeclared value '%s'".formatted(name, value));
        }
        return value;
    }

    private static void requireNonEmpty(String value, String name) {
        if (value.isEmpty()) {
            throw unreadable("'%s' is at least one character".formatted(name));
        }
    }

    private static void requirePattern(String value, String name) {
        if (!LandingRecord.PLAN_ID.matcher(value).matches()) {
            throw unreadable("'%s' is not a plan id: %s".formatted(name, value));
        }
    }

    private static void requireAbsent(Set<String> seen, String object, String... absent) {
        for (var field : absent) {
            if (seen.contains(field)) {
                throw unreadable("'%s' must be absent on %s".formatted(field, object));
            }
        }
    }

    /** The invariants that span members: the completeness rule and the merge facts of a plan that did not merge. */
    private static void requireInvariants(Map<String, String> members) {
        var complete = Boolean.parseBoolean(members.get(FIELD_COMPLETE));
        if (!complete && countElements(members.get(FIELD_MISSING_FACTS)) < 1) {
            throw unreadable("'complete' is false and names no 'missing_facts'");
        }
    }

    private static long countElements(@Nullable String arrayText) {
        if (arrayText == null) {
            return 0;
        }
        try (var parser = StrictJson.factory().createParser(arrayText)) {
            if (parser.nextToken() != JsonToken.START_ARRAY) {
                return 0;
            }
            long count = 0;
            while (parser.nextToken() != JsonToken.END_ARRAY) {
                parser.skipChildren();
                count++;
            }
            return count;
        } catch (IOException e) {
            throw unreadable("'missing_facts' does not parse as JSON", e);
        }
    }
}
