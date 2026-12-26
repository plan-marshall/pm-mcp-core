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

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.FixBalance;
import de.planmarshall.core.findings.RemediationClass;

/**
 * The fix balance of a plan as four members of its landing envelope (Phase Workflows § Landing Envelope, <em>Fix
 * Balance</em>; PM-WF-7): {@code fix_balance[]} with one closed row per round, and beside it {@code size_before_fix},
 * {@code size_at_landing} and {@code binary_files}. This class writes the members from a {@link FixBalance} and holds
 * the strict reading {@link LandingEnvelopeCodec} applies to them.
 * <p>
 * A figure that could not be read is the text {@value FixBalance#UNKNOWN}, never {@code 0}. The composer of the
 * envelope counts such a figure among the {@code missing_facts}, as it does for every other member. It counts
 * {@code fix_balance} itself among them when {@link FixBalance#complete()} is {@code false}: a round may then be missing
 * from the rows, which the envelope has no member to say.
 *
 * @since 0.1
 */
@UtilityClass
public class LandingFixBalance {

    private static final String REMEDIATION_CLASS = "remediation_class";
    private static final String ROUND = "round";
    private static final String COMMIT_SHA = "commit_sha";
    private static final String FINDINGS_CLEARED = "findings_cleared";
    private static final String FINDINGS_INTRODUCED = "findings_introduced";
    private static final String NET_WORSE = "net_worse";
    private static final String LINES_ADDED = "lines_added";
    private static final String LINES_REMOVED = "lines_removed";

    /** The members of a row, in the order of the schema file. */
    static final List<String> ROW_MEMBERS = List.of(REMEDIATION_CLASS, ROUND, COMMIT_SHA, FINDINGS_CLEARED,
            FINDINGS_INTRODUCED, NET_WORSE, LINES_ADDED, LINES_REMOVED);

    /** The members of a measured size, in the order of the schema file. */
    static final List<String> SIZE_MEMBERS = List.of(LINES_ADDED, LINES_REMOVED);

    private static final Pattern COMMIT = Pattern.compile("[0-9a-f]{40}");

    /** Writes one member's value. */
    @FunctionalInterface
    private interface ValueWriter {
        void write(JsonGenerator generator) throws IOException;
    }

    /**
     * @param envelope the envelope of the plan's landing
     * @param balance  the balance of the plan's fixes
     * @return the envelope with the four members of the balance, in place of those it held
     * @throws NullPointerException if an argument is {@code null}
     */
    public static LandingEnvelope withFixBalance(LandingEnvelope envelope, FixBalance balance) {
        Objects.requireNonNull(envelope, "envelope");
        Objects.requireNonNull(balance, "balance");
        var members = new LinkedHashMap<>(envelope.members());
        members.put(LandingEnvelopeCodec.FIELD_FIX_BALANCE, text(generator -> {
            generator.writeStartArray();
            for (var round : balance.rounds()) {
                writeRow(generator, round);
            }
            generator.writeEndArray();
        }));
        members.put(LandingEnvelopeCodec.FIELD_SIZE_BEFORE_FIX, size(balance.sizeBeforeFix()));
        members.put(LandingEnvelopeCodec.FIELD_SIZE_AT_LANDING, size(balance.sizeAtLanding()));
        members.put(LandingEnvelopeCodec.FIELD_BINARY_FILES, text(generator -> {
            generator.writeStartArray();
            for (var file : balance.binaryFiles()) {
                generator.writeString(file);
            }
            generator.writeEndArray();
        }));
        return new LandingEnvelope(members);
    }

    private static void writeRow(JsonGenerator generator, FixBalance.Round round) throws IOException {
        var size = round.size();
        generator.writeStartObject();
        generator.writeStringField(REMEDIATION_CLASS, round.remediation().remediationClass().wireName());
        generator.writeNumberField(ROUND, round.remediation().round());
        generator.writeStringField(COMMIT_SHA, round.commitSha());
        writeCount(generator, FINDINGS_CLEARED, round.findingsCleared());
        writeCount(generator, FINDINGS_INTRODUCED, round.findingsIntroduced());
        var netWorse = round.netWorse();
        if (netWorse.isPresent()) {
            generator.writeBooleanField(NET_WORSE, netWorse.get());
        } else {
            generator.writeStringField(NET_WORSE, FixBalance.UNKNOWN);
        }
        writeCount(generator, LINES_ADDED, size == null ? null : size.linesAdded());
        writeCount(generator, LINES_REMOVED, size == null ? null : size.linesRemoved());
        generator.writeEndObject();
    }

    private static void writeCount(JsonGenerator generator, String member, @Nullable Integer count)
            throws IOException {
        if (count == null) {
            generator.writeStringField(member, FixBalance.UNKNOWN);
        } else {
            generator.writeNumberField(member, count);
        }
    }

    private static String size(FixBalance.@Nullable Size size) {
        return text(generator -> {
            if (size == null) {
                generator.writeString(FixBalance.UNKNOWN);
                return;
            }
            generator.writeStartObject();
            generator.writeNumberField(LINES_ADDED, size.linesAdded());
            generator.writeNumberField(LINES_REMOVED, size.linesRemoved());
            generator.writeEndObject();
        });
    }

    private static String text(ValueWriter value) {
        var out = new StringWriter();
        try (var generator = StrictJson.factory().createGenerator(out)) {
            value.write(generator);
        } catch (IOException e) {
            throw new UncheckedIOException("The fix balance cannot be written into the envelope", e);
        }
        return out.toString();
    }

    /**
     * Reads {@code fix_balance[]} strictly.
     *
     * @param parser the parser, positioned on the value
     * @param member the name of the member
     * @throws IOException          if the text does not parse as JSON
     * @throws StrictJson.Malformed if a row does not have the one shape the schema file states, or its
     *                              {@code net_worse} disagrees with its counts
     */
    static void readRows(JsonParser parser, String member) throws IOException {
        requireArray(parser, member);
        var index = 0;
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            readRow(parser, "%s[%d]".formatted(member, index++));
        }
    }

    private static void readRound(JsonParser parser, String field, String name) throws IOException {
        if (count(parser, field) < 1) {
            throw unreadable("'%s' of %s is at least 1".formatted(field, name));
        }
    }

    private static void readCommit(JsonParser parser, String field, String name) throws IOException {
        if (!COMMIT.matcher(string(parser, field)).matches()) {
            throw unreadable("'%s' of %s is no full commit id".formatted(field, name));
        }
    }

    private static void readRow(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        var seen = new HashSet<String>();
        var cleared = OptionalInt.empty();
        var introduced = OptionalInt.empty();
        var netWorse = "";
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case REMEDIATION_CLASS -> readClass(parser, field);
                case ROUND -> readRound(parser, field, name);
                case COMMIT_SHA -> readCommit(parser, field, name);
                case FINDINGS_CLEARED -> cleared = countOrUnknown(parser, field);
                case FINDINGS_INTRODUCED -> introduced = countOrUnknown(parser, field);
                case NET_WORSE -> netWorse = readNetWorse(parser, field);
                case LINES_ADDED, LINES_REMOVED -> countOrUnknown(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, ROW_MEMBERS.toArray(String[]::new));
        if (!netWorse.equals(netWorse(cleared, introduced))) {
            throw unreadable("'net_worse' of %s disagrees with its counts".formatted(name));
        }
    }

    private static String netWorse(OptionalInt cleared, OptionalInt introduced) {
        return cleared.isEmpty() || introduced.isEmpty() ? FixBalance.UNKNOWN
                : String.valueOf(introduced.getAsInt() > cleared.getAsInt());
    }

    private static void readClass(JsonParser parser, String field) throws IOException {
        var name = string(parser, field);
        if (RemediationClass.fromWireName(name).isEmpty()) {
            throw unreadable("'%s' has the undeclared value '%s'".formatted(field, name));
        }
    }

    private static String readNetWorse(JsonParser parser, String field) throws IOException {
        return parser.currentToken() == JsonToken.VALUE_STRING ? requireUnknown(parser, field)
                : String.valueOf(StrictJson.bool(parser, field));
    }

    /**
     * Reads a size strictly: an object with both line counts, or {@value FixBalance#UNKNOWN}.
     *
     * @param parser the parser, positioned on the value
     * @param member the name of the member
     * @throws IOException          if the text does not parse as JSON
     * @throws StrictJson.Malformed if the value is neither
     */
    static void readSize(JsonParser parser, String member) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_STRING) {
            requireUnknown(parser, member);
            return;
        }
        requireObject(parser, member);
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            if (!SIZE_MEMBERS.contains(field)) {
                throw undeclared(field);
            }
            count(parser, field);
        }
        requireFields(seen, member, SIZE_MEMBERS.toArray(String[]::new));
    }

    private static OptionalInt countOrUnknown(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_STRING) {
            requireUnknown(parser, field);
            return OptionalInt.empty();
        }
        return OptionalInt.of(count(parser, field));
    }

    private static int count(JsonParser parser, String field) throws IOException {
        var count = StrictJson.integer(parser, field);
        if (count < 0 || count > Integer.MAX_VALUE) {
            throw unreadable("'%s' is no count: %d".formatted(field, count));
        }
        return Math.toIntExact(count);
    }

    private static String requireUnknown(JsonParser parser, String field) throws IOException {
        var text = parser.getText();
        if (!FixBalance.UNKNOWN.equals(text)) {
            throw unreadable("'%s' is a figure or '%s', not '%s'".formatted(field, FixBalance.UNKNOWN, text));
        }
        return text;
    }
}
