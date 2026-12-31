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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Objects;
import java.util.function.Function;
import lombok.experimental.UtilityClass;

/**
 * The shared path read of the two mutation report parsers: the freshness of the report against the job's start and its
 * bounded stream within the coverage reports' byte cap.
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
}
