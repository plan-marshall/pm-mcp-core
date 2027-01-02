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

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import lombok.experimental.UtilityClass;

/**
 * The shared path read of the two mutation report parsers: the freshness of the report against the job's start and its
 * bounded stream within the coverage reports' byte cap, and the combined read of a job's directory of per-module
 * reports.
 * <p>
 * The read takes no exit code. A mutation tool can end red below its own score threshold and still write a complete
 * report, so the report is read whatever the job's exit was and the exit alone never decides (Job Runtime § Native
 * Mutation Report Parsers). A report older than the job's start is refused naming the format, never read as this job's
 * run; a missing or unreadable report is refused by file name only; a report past the byte cap of
 * {@link CoverageReportStream} is refused naming the cap.
 *
 * @since 0.1
 */
@UtilityClass
class MutationReportRead {

    /**
     * Reads a mutation report from its file, checking its freshness and bounding the stream handed to the parser.
     *
     * @param reportFile the report file
     * @param limit      the most bytes of the report that are read
     * @param jobStart   the start of the job the report belongs to
     * @param format     the format the parser reads, whose id opens a refusal
     * @param parser     the streaming parser the bounded stream is handed to
     * @return the parser's result, or a refusal naming the format
     */
    static MutationParseResult read(Path reportFile, long limit, Instant jobStart, MutationFormat format,
            Function<InputStream, MutationParseResult> parser) {
        Objects.requireNonNull(reportFile, "reportFile");
        Objects.requireNonNull(jobStart, "jobStart");
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(parser, "parser");
        try {
            if (Files.getLastModifiedTime(reportFile).toInstant().isBefore(jobStart)) {
                return MutationRefusals.message(format, "the report is older than the job's start");
            }
        } catch (IOException e) {
            return MutationRefusals.of(format, reportFile, e);
        }
        try (InputStream source = new CoverageReportStream(Files.newInputStream(reportFile), limit)) {
            return parser.apply(source);
        } catch (IOException e) {
            return MutationRefusals.of(format, reportFile, e);
        }
    }

    /**
     * Reads every report file of the given name below a job directory, one after another, and combines the parsed
     * mutants and killed figures in path order. Each file is read with the same freshness and byte bounds as one
     * report; one missing witness, stale file or refused file refuses the whole directory.
     *
     * @param reportDirectory the job directory below which per-module reports were written
     * @param limit           the most bytes of each report that are read
     * @param jobStart        the start of the job the reports belong to
     * @param format          the format the parser reads, whose id opens a refusal
     * @param reportFileName  the report file name PIT writes in each per-module directory
     * @param parser          the streaming parser the bounded stream is handed to
     * @return the combined result, or a refusal naming the format
     */
    static MutationParseResult readAll(Path reportDirectory, long limit, Instant jobStart, MutationFormat format,
            String reportFileName, Function<InputStream, MutationParseResult> parser) {
        Objects.requireNonNull(reportDirectory, "reportDirectory");
        Objects.requireNonNull(jobStart, "jobStart");
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(reportFileName, "reportFileName");
        Objects.requireNonNull(parser, "parser");
        List<Path> reports;
        try {
            reports = reportsIn(reportDirectory, reportFileName);
        } catch (IOException e) {
            return MutationRefusals.of(format, reportDirectory, e);
        }
        if (reports.isEmpty()) {
            return MutationRefusals.message(format,
                    "no " + reportFileName + " report found in the report directory");
        }
        var mutants = new ArrayList<MutationReport.Mutant>();
        int killed = 0;
        for (var report : reports) {
            var result = read(report, limit, jobStart, format, parser);
            if (result instanceof MutationParseResult.Refused refused) {
                return refused;
            }
            var parsed = ((MutationParseResult.Parsed) result).report();
            mutants.addAll(parsed.mutants());
            killed += parsed.killedMutants();
        }
        return new MutationParseResult.Parsed(new MutationReport(format, mutants, killed));
    }

    private static List<Path> reportsIn(Path reportDirectory, String reportFileName) throws IOException {
        try (var paths = Files.walk(reportDirectory)) {
            return paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName() != null
                            && reportFileName.equals(path.getFileName().toString()))
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }
}
