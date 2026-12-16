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
import java.util.Optional;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.domain.DiagnosticText;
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
 * forms without {@code line <n>} become findings without a line. A recognised diagnostic line whose body carries no
 * {@code : } separator becomes a finding with rule {@code asciidoc.unparsed} instead of being dropped. A non-zero
 * exit without a parsable line is {@link FailedUnparsed}, never a pass, and an exit code other than 0 and 1 is
 * {@link FailedUnparsed} even beside parsed lines, because it names a kill or timeout. The finding's file is the file
 * parameter, never a segment guessed from the message; every message passes {@link DiagnosticText}, so it is
 * single-line and bounded. A missing enrolment is {@link CapabilityMissing}.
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

    /** The rule key of a recognised diagnostic line whose body could not be parsed. */
    static final String RULE_UNPARSED = "asciidoc.unparsed";

    private static final String PREFIX = "asciidoctor: ";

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
        if (invocation instanceof Missing(var outcome)) {
            return outcome;
        }
        return parse(stderr, exitCode, file);
    }

    /**
     * Parses the captured standard error and exit code into findings or {@code failed_unparsed}.
     *
     * @param stderr   the captured standard error of {@code asciidoctor}
     * @param exitCode the tool's exit code
     * @param file     the document the findings name
     * @return the findings, or {@code failed_unparsed} for a non-zero exit without a parsable line or for an abnormal
     *         exit code
     * @throws NullPointerException if the stderr or the file is {@code null}
     */
    public static DocumentVerbOutcome parse(String stderr, int exitCode, String file) {
        Objects.requireNonNull(stderr, "stderr");
        Objects.requireNonNull(file, "file");
        var findings = new ArrayList<DocumentFinding>();
        for (var raw : stderr.split("\\R", -1)) {
            var line = raw.stripTrailing();
            if (line.isBlank()) {
                continue;
            }
            parseLine(line, file).ifPresent(findings::add);
        }
        if (exitCode != 0 && exitCode != 1) {
            return new FailedUnparsed(
                    "asciidoctor exited with " + exitCode + " without completing the validation");
        }
        if (findings.isEmpty() && exitCode != 0) {
            return new FailedUnparsed(
                    "asciidoctor exited with " + exitCode + " without a parsable diagnostic line");
        }
        return new Findings(List.copyOf(findings));
    }

    private static Optional<DocumentFinding> parseLine(String line, String file) {
        if (!line.startsWith(PREFIX)) {
            return Optional.empty();
        }
        var rest = line.substring(PREFIX.length());
        var severityEnd = rest.indexOf(": ");
        if (severityEnd < 0) {
            return Optional.empty();
        }
        var severity = severityWord(rest.substring(0, severityEnd));
        if (severity.isEmpty()) {
            return Optional.empty();
        }
        var body = rest.substring(severityEnd + 2);
        if (body.indexOf(": ") < 0) {
            return Optional.of(unparsed(file, severity.get(), body));
        }
        var remainder = sourceRemainder(body, file);
        if (remainder.isEmpty()) {
            return Optional.of(new DocumentFinding(file, null, severity.get(), RULE,
                    DiagnosticText.sanitize(body)));
        }
        var located = parseLocated(file, severity.get(), remainder.get());
        return located.isPresent() ? located
                : Optional.of(new DocumentFinding(file, null, severity.get(), RULE,
                        DiagnosticText.sanitize(remainder.get())));
    }

    private static Optional<String> sourceRemainder(String body, String file) {
        var pathPrefix = file + ": ";
        if (body.startsWith(pathPrefix)) {
            return Optional.of(body.substring(pathPrefix.length()));
        }
        var separator = Math.max(file.lastIndexOf('/'), file.lastIndexOf('\\'));
        if (separator >= 0) {
            var basePrefix = file.substring(separator + 1) + ": ";
            if (body.startsWith(basePrefix)) {
                return Optional.of(body.substring(basePrefix.length()));
            }
        }
        return Optional.empty();
    }

    private static Optional<DocumentFinding> parseLocated(String file, Severity severity, String remainder) {
        if (!remainder.startsWith("line ")) {
            return Optional.empty();
        }
        var rest = remainder.substring("line ".length());
        var separator = rest.indexOf(": ");
        if (separator <= 0) {
            return Optional.empty();
        }
        try {
            var number = Integer.parseInt(rest.substring(0, separator));
            if (number >= 1) {
                return Optional.of(new DocumentFinding(file, number, severity, RULE,
                        DiagnosticText.sanitize(rest.substring(separator + 2))));
            }
        } catch (NumberFormatException _) {
            // A line number outside the integer range is no location.
        }
        return Optional.empty();
    }

    private static DocumentFinding unparsed(String file, Severity severity, String message) {
        return new DocumentFinding(file, null, severity, RULE_UNPARSED, DiagnosticText.sanitize(message));
    }

    private static Optional<Severity> severityWord(String word) {
        if ("ERROR".equals(word)) {
            return Optional.of(Severity.ERROR);
        }
        return "WARNING".equals(word) ? Optional.of(Severity.WARNING) : Optional.empty();
    }
}
