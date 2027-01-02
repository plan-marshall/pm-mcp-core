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

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.StreamReadFeature;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The native mutation-report-json parser ({@code mutation-report-json}) for the JSON mutation report Stryker writes for
 * JavaScript, .NET and Scala among others.
 * <p>
 * The reader streams the document field by field with Jackson rather than binding it to a tree, within the byte cap of
 * {@link CoverageReportStream}. The root's {@code files} object maps each file path to its file entry; each mutant of
 * the file's {@code mutants} array becomes one {@link MutationReport.Mutant} with the file path and the line range of
 * its {@code location}. Every status of the specification's table is mapped to its closed {@link MutationStatus}:
 * {@code Killed}, {@code Survived}, {@code NoCoverage}, {@code Timeout}/{@code TimedOut}, {@code Ignored},
 * {@code CompileError}, {@code RuntimeError} and {@code MemoryError} are the contract statuses; {@code Pending}, a
 * missing status and any unknown status are refused naming {@code mutation-report-json}, because a mutant without an
 * outcome makes the report incomplete. The report's killed figure includes the timed-out mutants, so the mutation
 * step's subtraction leaves a timed-out mutant never counted as killed.
 * <p>
 * Source text a report embeds per file or per test file ({@code source}) is skipped and never stored in the parsed
 * report; so are the description, replacement and covered-by fields. A report file is read whatever the job's exit code
 * was: no exit code is an input. A fresh report is read through {@link MutationReportRead}, which refuses a file older
 * than the job's start, a missing or unreadable file and a cut or oversized report, each naming the format.
 *
 * @since 0.1
 */
@UtilityClass
public class MutationReportJsonParser {

    private static final MutationFormat FORMAT = MutationFormat.MUTATION_REPORT_JSON;

    private static final String FILES = "files";

    private static final String MUTANTS = "mutants";

    private static final String MUTATOR_NAME = "mutatorName";

    private static final String STATUS = "status";

    private static final String STATUS_REASON = "statusReason";

    private static final String LOCATION = "location";

    /** The streaming factory; a duplicate key is refused, so a later status can never override an earlier one. */
    private static final JsonFactory JSON_FACTORY =
            JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();

    /**
     * Parses a mutation report from its JSON text.
     *
     * @param json the document text
     * @return the parsed report, or a refusal naming the format and the reason
     */
    public static MutationParseResult parse(String json) {
        Objects.requireNonNull(json, "json");
        try (JsonParser parser = JSON_FACTORY.createParser(json)) {
            return parse(parser);
        } catch (IOException | IllegalArgumentException e) {
            return MutationRefusals.of(FORMAT, e);
        }
    }

    /**
     * Parses a mutation report from a file, streaming it within the bound of {@link CoverageReportStream} and refusing a
     * file older than the job's start or missing. The read takes no exit code.
     *
     * @param reportFile the report file
     * @param jobStart   the start of the job the report belongs to
     * @return the parsed report, or a refusal naming the format and the reason; a file that cannot be read is refused
     *         naming its file name only
     */
    public static MutationParseResult parse(Path reportFile, Instant jobStart) {
        return parse(reportFile, CoverageReportStream.MAX_BYTES, jobStart);
    }

    /**
     * Parses a mutation report from a file, streaming it within the given bound; the seam through which a test proves
     * that the file is read through {@link CoverageReportStream}.
     *
     * @param reportFile the report file
     * @param limit      the most bytes of the report that are read
     * @param jobStart   the start of the job the report belongs to
     * @return the parsed report, or a refusal naming the format and the reason
     */
    static MutationParseResult parse(Path reportFile, long limit, Instant jobStart) {
        return MutationReportRead.read(reportFile, limit, jobStart, FORMAT, MutationReportJsonParser::parse);
    }

    static MutationParseResult parse(InputStream json) {
        try (JsonParser parser = JSON_FACTORY.createParser(json)) {
            return parse(parser);
        } catch (IOException | IllegalArgumentException e) {
            return MutationRefusals.of(FORMAT, e);
        }
    }

    private static MutationParseResult parse(JsonParser parser) throws IOException {
        if (parser.nextToken() != JsonToken.START_OBJECT) {
            throw new IOException("the document root is not an object");
        }
        var mutants = new ArrayList<MutationReport.Mutant>();
        boolean filesSeen = false;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            JsonToken value = parser.nextToken();
            if (FILES.equals(field)) {
                filesSeen = true;
                if (value != JsonToken.START_OBJECT) {
                    throw new IOException("files is not an object");
                }
                readFiles(parser, mutants);
            } else {
                skip(parser);
            }
        }
        if (parser.currentToken() != JsonToken.END_OBJECT) {
            throw new IOException("the document is truncated");
        }
        if (!filesSeen) {
            throw new IOException("the document carries no files");
        }
        if (parser.nextToken() != null) {
            throw new IOException("content after the document");
        }
        int killed = (int) mutants.stream()
                .filter(mutant -> mutant.status() == MutationStatus.KILLED
                        || mutant.status() == MutationStatus.TIMED_OUT)
                .count();
        return new MutationParseResult.Parsed(
                new MutationReport(FORMAT, mutants, killed));
    }

    private static void readFiles(JsonParser parser, List<MutationReport.Mutant> mutants) throws IOException {
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String path = parser.currentName();
            JsonToken value = parser.nextToken();
            if (value != JsonToken.START_OBJECT) {
                throw new IOException("the file '" + path + "' is not an object");
            }
            if (path.isBlank()) {
                throw new IOException("a file path is blank");
            }
            readFile(parser, path, mutants);
        }
        if (parser.currentToken() != JsonToken.END_OBJECT) {
            throw new IOException("files is truncated");
        }
    }

    private static void readFile(JsonParser parser, String path, List<MutationReport.Mutant> mutants)
            throws IOException {
        boolean mutantsSeen = false;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            JsonToken value = parser.nextToken();
            if (MUTANTS.equals(field)) {
                mutantsSeen = true;
                readMutants(parser, path, value, mutants);
            } else {
                skip(parser);
            }
        }
        if (parser.currentToken() != JsonToken.END_OBJECT) {
            throw new IOException("the file " + path + " is truncated");
        }
        if (!mutantsSeen) {
            throw new IOException("the file " + path + " carries no mutants array");
        }
    }

    private static void readMutants(JsonParser parser, String path, @Nullable JsonToken value,
            List<MutationReport.Mutant> mutants) throws IOException {
        if (value != JsonToken.START_ARRAY) {
            throw new IOException("the mutants of " + path + " is not an array");
        }
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            if (parser.currentToken() != JsonToken.START_OBJECT) {
                throw new IOException("a mutant of " + path + " is not an object");
            }
            readMutant(parser, path, mutants);
        }
    }

    private static void readMutant(JsonParser parser, String path, List<MutationReport.Mutant> mutants)
            throws IOException {
        @Nullable String mutatorName = null;
        @Nullable String statusText = null;
        @Nullable String statusReason = null;
        @Nullable Location location = null;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            JsonToken token = parser.nextToken();
            switch (field) {
                case MUTATOR_NAME -> mutatorName =
                        stringField(parser, token, "the mutatorName of a mutant is not a string");
                case STATUS -> statusText =
                        stringField(parser, token, "the status of a mutant is not a string");
                case STATUS_REASON -> statusReason =
                        nullableStringField(parser, token, "the statusReason of a mutant is not a string")
                                .orElse(null);
                case LOCATION -> location = readLocationField(parser, token);
                default -> skip(parser);
            }
        }
        if (parser.currentToken() != JsonToken.END_OBJECT) {
            throw new IOException("a mutant of " + path + " is truncated");
        }
        mutants.add(buildMutant(path, mutatorName, statusText, statusReason, location));
    }

    private static Location readLocationField(JsonParser parser, @Nullable JsonToken token) throws IOException {
        if (token != JsonToken.START_OBJECT) {
            throw new IOException("the location of a mutant is not an object");
        }
        return readLocation(parser);
    }

    private static String stringField(JsonParser parser, @Nullable JsonToken token, String message)
            throws IOException {
        if (token != JsonToken.VALUE_STRING) {
            throw new IOException(message);
        }
        return parser.getText();
    }

    private static Optional<String> nullableStringField(JsonParser parser, @Nullable JsonToken token,
            String message) throws IOException {
        return switch (token) {
            case VALUE_STRING -> Optional.of(parser.getText());
            case VALUE_NULL -> Optional.empty();
            case null, default -> throw new IOException(message);
        };
    }

    private static MutationReport.Mutant buildMutant(String path, @Nullable String mutatorName,
            @Nullable String statusText, @Nullable String statusReason, @Nullable Location location)
            throws IOException {
        if (statusText == null || statusText.isBlank()) {
            throw new IOException("a mutant of " + path + " carries no status");
        }
        MutationStatus status = status(statusText);
        if (mutatorName == null || mutatorName.isBlank()) {
            throw new IOException("a mutant of " + path + " carries no mutatorName");
        }
        if (location == null) {
            throw new IOException("a mutant of " + path + " carries no location.start.line");
        }
        if (location.end() != null && location.end() < location.startLine()) {
            throw new IOException("location.end.line is before start.line");
        }
        return MutationReport.Mutant.builder()
                .status(status)
                .filePath(path)
                .line(location.startLine())
                .endLine(location.end())
                .mutator(mutatorName)
                .className(null)
                .methodName(null)
                .signature(null)
                .exclusionReason(exclusionReason(status, statusReason).orElse(null))
                .build();
    }

    private static Optional<String> exclusionReason(MutationStatus status,
            @Nullable String statusReason) {
        if (status != MutationStatus.IGNORED || statusReason == null || statusReason.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(statusReason);
    }

    private static Location readLocation(JsonParser parser) throws IOException {
        @Nullable Position start = null;
        @Nullable Position end = null;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            JsonToken token = parser.nextToken();
            if ("start".equals(field)) {
                start = readPosition(parser, "location.start");
            } else if ("end".equals(field)) {
                end = readPosition(parser, "location.end");
            } else {
                skip(parser);
            }
            if (token == null) {
                throw new IOException("the location is truncated");
            }
        }
        if (parser.currentToken() != JsonToken.END_OBJECT) {
            throw new IOException("the location is truncated");
        }
        if (start == null) {
            throw new IOException("location.start.line is absent");
        }
        @Nullable Integer inclusiveEnd = null;
        if (end != null) {
            int endLine = end.line();
            if (end.line() > start.line() && end.column() != null && end.column() <= 1) {
                endLine--;
            }
            if (endLine < start.line()) {
                throw new IOException("location.end.line is before start.line");
            }
            inclusiveEnd = endLine;
        }
        return new Location(start.line(), inclusiveEnd);
    }

    private static Position readPosition(JsonParser parser, String label) throws IOException {
        if (parser.currentToken() != JsonToken.START_OBJECT) {
            throw new IOException(label + " is not an object");
        }
        @Nullable Integer line = null;
        @Nullable Integer column = null;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            String field = parser.currentName();
            JsonToken token = parser.nextToken();
            if ("line".equals(field)) {
                line = readLine(parser, token, label);
            } else if ("column".equals(field)) {
                column = readColumn(parser, token, label);
            } else {
                skip(parser);
            }
        }
        if (parser.currentToken() != JsonToken.END_OBJECT) {
            throw new IOException(label + " is truncated");
        }
        if (line == null) {
            throw new IOException(label + ".line is absent");
        }
        return new Position(line, column);
    }

    private static int readLine(JsonParser parser, @Nullable JsonToken token, String label) throws IOException {
        int value = intField(parser, token, label + ".line is not a whole number");
        if (value < 1) {
            throw new IOException(label + ".line is below 1");
        }
        return value;
    }

    private static int readColumn(JsonParser parser, @Nullable JsonToken token, String label) throws IOException {
        int value = intField(parser, token, label + ".column is not a whole number");
        if (value < 0) {
            throw new IOException(label + ".column is below 0");
        }
        return value;
    }

    private static int intField(JsonParser parser, @Nullable JsonToken token, String message) throws IOException {
        if (token != JsonToken.VALUE_NUMBER_INT) {
            throw new IOException(message);
        }
        return parser.getIntValue();
    }

    private static MutationStatus status(String value) throws IOException {
        return switch (value) {
            case "Killed" -> MutationStatus.KILLED;
            case "Survived" -> MutationStatus.SURVIVED;
            case "NoCoverage" -> MutationStatus.NO_COVERAGE;
            case "Timeout", "TimedOut" -> MutationStatus.TIMED_OUT;
            case "Ignored" -> MutationStatus.IGNORED;
            case "CompileError", "RuntimeError", "MemoryError" -> MutationStatus.NON_VIABLE;
            case "Pending" -> throw new IOException("a mutant status Pending has no outcome");
            default -> throw new IOException("unknown mutant status '" + value + "'");
        };
    }

    private static void skip(JsonParser parser) throws IOException {
        if (parser.currentToken() == JsonToken.START_OBJECT || parser.currentToken() == JsonToken.START_ARRAY) {
            parser.skipChildren();
        }
    }

    private record Location(int startLine, @Nullable Integer end) {
    }

    private record Position(int line, @Nullable Integer column) {
    }
}
