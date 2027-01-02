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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The shared mutation report model, its closed status and location-style enumerations, and the two states of the parse
 * result.
 *
 * @since 0.1
 */
@DisplayName("MutationReport")
class MutationReportTest {

    @Test
    @DisplayName("names the format id and the unit a report locates a mutant by")
    void formatsCarryIdAndLocationStyle() {
        assertAll(
                () -> assertEquals("pit-xml", MutationFormat.PIT_XML.id(), "PIT's parser id is pit-xml"),
                () -> assertEquals("class_and_line", MutationFormat.PIT_XML.locatesBy().wireName(),
                        "PIT locates by class and line"),
                () -> assertEquals("mutation-report-json", MutationFormat.MUTATION_REPORT_JSON.id(),
                        "The JSON parser id is mutation-report-json"),
                () -> assertEquals("line_range", MutationFormat.MUTATION_REPORT_JSON.locatesBy().wireName(),
                        "The JSON report locates by line range"),
                () -> assertEquals(2, MutationFormat.values().length,
                        "Exactly two mutation formats are compiled"));
    }

    @Test
    @DisplayName("validates the report components and freezes the mutant list")
    void validatesTheReport() {
        MutationReport report = new MutationReport(MutationFormat.PIT_XML, List.of(), 0);
        List<MutationReport.Mutant> withNullMutant = Arrays.asList((MutationReport.Mutant) null);

        assertAll(
                () -> assertEquals(MutationFormat.PIT_XML, report.format(), "The report keeps its format"),
                () -> assertTrue(report.mutants().isEmpty(), "The empty report keeps no mutant"),
                () -> assertEquals(0, report.killedMutants(), "The report keeps its killed figure"),
                () -> assertThrows(NullPointerException.class,
                        () -> new MutationReport(null, List.of(), 0),
                        "A report without a format is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new MutationReport(MutationFormat.PIT_XML, null, 0),
                        "A report without a mutant list is refused"),
                () -> assertThrows(NullPointerException.class,
                        () -> new MutationReport(MutationFormat.PIT_XML, withNullMutant, 0),
                        "A null mutant in the list is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new MutationReport(MutationFormat.PIT_XML, List.of(), -1),
                        "A negative killed figure is refused"));
    }

    @Test
    @DisplayName("validates a mutant's status, location, mutator and optional names")
    void validatesAMutant() {
        MutationReport.Mutant mutant = MutationReport.Mutant.builder()
                .status(MutationStatus.SURVIVED)
                .filePath("src/A.java")
                .line(10)
                .endLine(12)
                .mutator("MathMutator")
                .className("a.A")
                .methodName("m")
                .signature("(I)V")
                .exclusionReason("comment")
                .build();
        var withoutStatus = MutationReport.Mutant.builder().filePath("A.java").line(1).mutator("M");
        var withBlankFilePath = MutationReport.Mutant.builder().status(MutationStatus.KILLED).filePath(" ")
                .line(1).mutator("M");
        var withLineZero = MutationReport.Mutant.builder().status(MutationStatus.KILLED).filePath("A.java")
                .line(0).mutator("M");
        var withEndBeforeStart = MutationReport.Mutant.builder().status(MutationStatus.KILLED).filePath("A.java")
                .line(5).endLine(4).mutator("M");
        var withBlankMutator = MutationReport.Mutant.builder().status(MutationStatus.KILLED).filePath("A.java")
                .line(1).mutator(" ");
        var withBlankClass = MutationReport.Mutant.builder().status(MutationStatus.KILLED).filePath("A.java")
                .line(1).mutator("M").className(" ");
        var withBlankMethod = MutationReport.Mutant.builder().status(MutationStatus.KILLED).filePath("A.java")
                .line(1).mutator("M").methodName(" ");
        var withBlankSignature = MutationReport.Mutant.builder().status(MutationStatus.KILLED).filePath("A.java")
                .line(1).mutator("M").signature(" ");
        var withBlankExclusion = MutationReport.Mutant.builder().status(MutationStatus.KILLED).filePath("A.java")
                .line(1).mutator("M").exclusionReason(" ");

        assertAll(
                () -> assertEquals(MutationStatus.SURVIVED, mutant.status(), "The mutant keeps its status"),
                () -> assertEquals(10, mutant.line(), "The mutant keeps its line"),
                () -> assertEquals(12, mutant.endLine(), "The mutant keeps its optional end line"),
                () -> assertThrows(NullPointerException.class, withoutStatus::build,
                        "A mutant without a status is refused"),
                () -> assertThrows(IllegalArgumentException.class, withBlankFilePath::build,
                        "A blank file path is refused"),
                () -> assertThrows(IllegalArgumentException.class, withLineZero::build,
                        "A line below one is refused"),
                () -> assertThrows(IllegalArgumentException.class, withEndBeforeStart::build,
                        "An end line before the start line is refused"),
                () -> assertThrows(IllegalArgumentException.class, withBlankMutator::build,
                        "A blank mutator is refused"),
                () -> assertThrows(IllegalArgumentException.class, withBlankClass::build,
                        "A blank class name is refused"),
                () -> assertThrows(IllegalArgumentException.class, withBlankMethod::build,
                        "A blank method name is refused"),
                () -> assertThrows(IllegalArgumentException.class, withBlankSignature::build,
                        "A blank signature is refused"),
                () -> assertThrows(IllegalArgumentException.class, withBlankExclusion::build,
                        "A blank exclusion reason is refused"));
    }

    @Test
    @DisplayName("carries the parsed report or the refusal naming its format")
    void carriesTheTwoParseStates() {
        MutationReport report = new MutationReport(MutationFormat.PIT_XML, List.of(), 0);
        String reason = "pit-xml: broken";

        MutationParseResult parsed = new MutationParseResult.Parsed(report);
        MutationParseResult refused = new MutationParseResult.Refused(MutationFormat.PIT_XML, reason);

        assertAll(
                () -> assertInstanceOf(MutationParseResult.Parsed.class, parsed,
                        "A parsed result is a Parsed value"),
                () -> assertEquals(report, ((MutationParseResult.Parsed) parsed).report(),
                        "The parsed result keeps the report"),
                () -> assertEquals(MutationFormat.PIT_XML, ((MutationParseResult.Refused) refused).format(),
                        "The refusal names its format"),
                () -> assertEquals(reason, ((MutationParseResult.Refused) refused).reason(),
                        "The refusal keeps its reason"),
                () -> assertThrows(NullPointerException.class,
                        () -> new MutationParseResult.Parsed(null),
                        "A parsed result needs a report"),
                () -> assertThrows(NullPointerException.class,
                        () -> new MutationParseResult.Refused(null, reason),
                        "A refusal needs a format"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new MutationParseResult.Refused(MutationFormat.PIT_XML, " "),
                        "A refusal needs a non-blank reason"));
    }
}
