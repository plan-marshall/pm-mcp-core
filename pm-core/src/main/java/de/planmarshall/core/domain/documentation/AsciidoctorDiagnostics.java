/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain.documentation;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.domain.documentation.AsciidoctorInvocation.Missing;
import de.planmarshall.core.domain.documentation.DocumentFinding.Severity;
import de.planmarshall.core.domain.documentation.DocumentVerbOutcome.CapabilityMissing;
import de.planmarshall.core.domain.documentation.DocumentVerbOutcome.FailedUnparsed;
import de.planmarshall.core.domain.documentation.DocumentVerbOutcome.Findings;
import de.planmarshall.core.store.ProjectEnrolment;

/**
 * The parser of {@code asciidoctor}'s {@code stderr} for {@code asciidoc.validate} (Domain Extensions § Documentation
 * Domain Verbs): the lines {@code asciidoctor: WARNING: <file>: line <n>: <message>} and
 * {@code asciidoctor: ERROR: <file>: line <n>: <message>} become findings with rule {@code asciidoctor}, and the same
 * forms without {@code line <n>} become findings without a line. A non-zero exit without a parsable line is
 * {@link FailedUnparsed}, never a pass; a missing enrolment is {@link CapabilityMissing}.
 * <p>
 * The parser starts no process: the caller runs the argument vector of {@link AsciidoctorInvocation} and hands the
 * captured {@code stderr} and exit code here.
 *
 * @since 0.1
 */
@UtilityClass
public final class AsciidoctorDiagnostics {

    /** The stable rule key of every diagnostic finding of {@code asciidoctor}. */
    static final String RULE = "asciidoctor";

    private static final Pattern WITH_LINE = Pattern
            .compile("^asciidoctor: (WARNING|ERROR): (.+?): line (\\d+): (.*)$");
    private static final Pattern WITHOUT_LINE = Pattern.compile("^asciidoctor: (WARNING|ERROR): (.+?): (.*)$");

    /**
     * Validates one file from the enrolment: when {@code asciidoctor} or its Ruby interpreter is not enrolled the
     * outcome is {@code capability_missing}; otherwise the captured {@code stderr} and exit code are parsed.
     *
     * @param enrolment the project's enrolment
     * @param file      the document, as the argument vector names it
     * @param stderr    the captured standard error of the tool
     * @param exitCode  the tool's exit code
     * @return the findings, {@code failed_unparsed} or {@code capability_missing}
     * @throws NullPointerException if an argument is {@code null}
     */
    public static DocumentVerbOutcome validate(ProjectEnrolment enrolment, String file, String stderr, int exitCode) {
        var invocation = AsciidoctorInvocation.prepare(enrolment, file);
        if (invocation instanceof Missing missing) {
            return missing.outcome();
        }
        return parse(stderr, exitCode);
    }

    /**
     * Parses the captured standard error and exit code into findings or {@code failed_unparsed}.
     *
     * @param stderr   the captured standard error of {@code asciidoctor}
     * @param exitCode the tool's exit code
     * @return the findings, or {@code failed_unparsed} for a non-zero exit without a parsable line
     * @throws NullPointerException if the stderr is {@code null}
     */
    public static DocumentVerbOutcome parse(String stderr, int exitCode) {
        Objects.requireNonNull(stderr, "stderr");
        var findings = new ArrayList<DocumentFinding>();
        for (var raw : stderr.split("\\R", -1)) {
            var line = raw.stripTrailing();
            if (line.isBlank()) {
                continue;
            }
            var parsed = parseLine(line);
            if (parsed != null) {
                findings.add(parsed);
            }
        }
        if (findings.isEmpty() && exitCode != 0) {
            return new FailedUnparsed(
                    "asciidoctor exited with " + exitCode + " without a parsable diagnostic line");
        }
        return new Findings(List.copyOf(findings));
    }

    private static DocumentFinding parseLine(String line) {
        var withLine = WITH_LINE.matcher(line);
        if (withLine.matches()) {
            return new DocumentFinding(withLine.group(2), Integer.valueOf(withLine.group(3)),
                    severity(withLine.group(1)), RULE, withLine.group(4));
        }
        var withoutLine = WITHOUT_LINE.matcher(line);
        if (withoutLine.matches()) {
            return new DocumentFinding(withoutLine.group(2), null, severity(withoutLine.group(1)), RULE,
                    withoutLine.group(3));
        }
        return null;
    }

    private static Severity severity(String word) {
        return "ERROR".equals(word) ? Severity.ERROR : Severity.WARNING;
    }
}
