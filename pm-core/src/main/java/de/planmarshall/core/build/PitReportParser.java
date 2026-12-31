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

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Objects;
import java.util.Set;
import javax.xml.stream.XMLResolver;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The native PIT XML mutation report parser ({@code pit-xml}).
 * <p>
 * The reader walks PIT's published XML report once as a stream through the hardened factory of {@link CoverageXmlReader},
 * never whole and within the byte cap of {@link CoverageReportStream}. A mutant is located by class and line: its
 * {@code sourceFile}, {@code mutatedClass}, {@code mutatedMethod}, {@code methodDescription}, {@code lineNumber},
 * {@code mutator} and {@code status} (the attribute or a {@code status} child element) become one
 * {@link MutationReport.Mutant}. Every status of the specification's table is mapped to its closed {@link
 * MutationStatus}; a status the parser does not know or a mutant without one is refused naming {@code pit-xml}.
 * {@code NON_VIABLE}, {@code MEMORY_ERROR} and {@code RUN_ERROR} are the non-viable outcome, {@code IGNORED} and
 * {@code EXCLUDED} the excluded one.
 * <p>
 * An XML report without a DTD is the contract: the factory turns DTD support and external entities off and resolves
 * nothing, and the walk refuses a {@code DTD} event and an entity reference rather than tolerating the declaration as
 * the coverage parsers do. Embedded source text — a {@code source} element, a {@code lineContent} or any other element
 * this walk does not read, and every text outside the known child elements of a {@code mutation} — is skipped and never
 * held in a buffer. The report's killed figure includes the timed-out mutants, as PIT's own score counts them, so the
 * mutation step's subtraction leaves a timed-out mutant never counted as killed.
 * <p>
 * A report file is read whatever the job's exit code was: no exit code is an input. A fresh report is read through
 * {@link MutationReportRead}, which refuses a file older than the job's start, a missing or unreadable file and a cut
 * or oversized report, each naming the format.
 *
 * @since 0.1
 */
@UtilityClass
public class PitReportParser {

    private static final MutationFormat FORMAT = MutationFormat.PIT_XML;

    private static final String MUTATIONS = "mutations";

    private static final String MUTATION = "mutation";

    private static final String SOURCE_FILE = "sourceFile";

    private static final String MUTATED_CLASS = "mutatedClass";

    private static final String MUTATED_METHOD = "mutatedMethod";

    private static final String METHOD_DESCRIPTION = "methodDescription";

    private static final String LINE_NUMBER = "lineNumber";

    private static final String MUTATOR = "mutator";

    private static final String STATUS = "status";

    private static final String STATUS_REASON = "statusReason";

    private static final Set<String> CAPTURED_FIELDS = Set.of(SOURCE_FILE, MUTATED_CLASS, MUTATED_METHOD,
            METHOD_DESCRIPTION, LINE_NUMBER, MUTATOR, STATUS, STATUS_REASON);

    /** Every external reference reads an empty stream; DTD support is off and a DTD is refused by the walk. */
    private static final XMLResolver EMPTY_RESOLVER =
            (publicId, systemId, baseUri, namespace) -> new ByteArrayInputStream(new byte[0]);

    /**
     * Parses a PIT XML report from its text.
     *
     * @param xml the report text
     * @return the parsed report, or a refusal naming the format and the reason
     */
    public static MutationParseResult parse(String xml) {
        Objects.requireNonNull(xml, "xml");
        try (CoverageXmlReader.Reader source = new CoverageXmlReader.Reader(
                CoverageXmlReader.factory(EMPTY_RESOLVER).createXMLStreamReader(new StringReader(xml)))) {
            return walk(source.stream());
        } catch (XMLStreamException | IllegalArgumentException e) {
            return MutationRefusals.of(FORMAT, e);
        }
    }

    /**
     * Parses a PIT XML report from a file, streaming it within the bound of {@link CoverageReportStream} and refusing a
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
     * Parses a PIT XML report from a file, streaming it within the given bound; the seam through which a test proves
     * that the file is read through {@link CoverageReportStream}.
     *
     * @param reportFile the report file
     * @param limit      the most bytes of the report that are read
     * @param jobStart   the start of the job the report belongs to
     * @return the parsed report, or a refusal naming the format and the reason
     */
    static MutationParseResult parse(Path reportFile, long limit, Instant jobStart) {
        return MutationReportRead.read(reportFile, limit, jobStart, FORMAT, PitReportParser::parse);
    }

    static MutationParseResult parse(InputStream xml) {
        try (CoverageXmlReader.Reader source = new CoverageXmlReader.Reader(
                CoverageXmlReader.factory(EMPTY_RESOLVER).createXMLStreamReader(xml))) {
            return walk(source.stream());
        } catch (XMLStreamException | IllegalArgumentException e) {
            return MutationRefusals.of(FORMAT, e);
        }
    }

    private static MutationParseResult walk(XMLStreamReader reader) throws XMLStreamException {
        var path = new ArrayDeque<String>();
        var fields = new Fields();
        var mutants = new ArrayList<MutationReport.Mutant>();
        var text = new StringBuilder();
        int killed = 0;
        boolean rootSeen = false;
        boolean rootClosed = false;
        boolean inMutation = false;
        @Nullable String capturing = null;
        while (reader.hasNext()) {
            int event = reader.next();
            switch (event) {
                case XMLStreamConstants.DTD -> throw new IllegalArgumentException("a DTD is refused");
                case XMLStreamConstants.ENTITY_REFERENCE ->
                        throw new IllegalArgumentException("entity reference refused");
                case XMLStreamConstants.START_ELEMENT -> {
                    String local = reader.getLocalName();
                    if (path.isEmpty()) {
                        if (!MUTATIONS.equals(local)) {
                            throw new IllegalArgumentException("the root element is " + local + ", not mutations");
                        }
                        rootSeen = true;
                    } else if (MUTATION.equals(local) && inMutation) {
                        throw new IllegalArgumentException("a mutation is nested in another mutation");
                    } else if (MUTATION.equals(local) && MUTATIONS.equals(path.peek())) {
                        inMutation = true;
                        fields.reset();
                        fields.status = attribute(reader, STATUS);
                        fields.statusReason = attribute(reader, STATUS_REASON);
                    } else if (inMutation && MUTATION.equals(path.peek()) && CAPTURED_FIELDS.contains(local)) {
                        capturing = local;
                        text.setLength(0);
                    }
                    path.push(local);
                }
                case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA -> {
                    if (capturing != null) {
                        text.append(reader.getText());
                    }
                }
                case XMLStreamConstants.END_ELEMENT -> {
                    String local = reader.getLocalName();
                    if (capturing != null && capturing.equals(local)) {
                        fields.assign(local, text.toString().strip());
                        capturing = null;
                        text.setLength(0);
                    }
                    if (MUTATION.equals(local) && inMutation) {
                        MutationReport.Mutant mutant = fields.mutant();
                        mutants.add(mutant);
                        if (mutant.status() == MutationStatus.KILLED
                                || mutant.status() == MutationStatus.TIMED_OUT) {
                            killed++;
                        }
                        inMutation = false;
                        fields.reset();
                    } else if (MUTATIONS.equals(local) && path.size() == 1) {
                        rootClosed = true;
                    }
                    if (!path.isEmpty()) {
                        path.pop();
                    }
                }
                default -> {
                    // Comments, processing instructions and the document start carry no state for this walk.
                }
            }
        }
        if (!rootSeen || !rootClosed || inMutation) {
            throw new IllegalArgumentException("the report is incomplete");
        }
        return new MutationParseResult.Parsed(new MutationReport(FORMAT, mutants, killed));
    }

    private static @Nullable String attribute(XMLStreamReader reader, String name) {
        String value = reader.getAttributeValue(null, name);
        return value == null ? null : value.strip();
    }

    private static MutationStatus status(String value) {
        return switch (value) {
            case "KILLED" -> MutationStatus.KILLED;
            case "SURVIVED" -> MutationStatus.SURVIVED;
            case "NO_COVERAGE" -> MutationStatus.NO_COVERAGE;
            case "TIMED_OUT" -> MutationStatus.TIMED_OUT;
            case "NON_VIABLE", "MEMORY_ERROR", "RUN_ERROR" -> MutationStatus.NON_VIABLE;
            case "IGNORED", "EXCLUDED" -> MutationStatus.IGNORED;
            default -> throw new IllegalArgumentException("unknown mutant status '" + value + "'");
        };
    }

    private static int lineNumber(String value) {
        try {
            int line = Integer.parseInt(value);
            if (line < 1) {
                throw new IllegalArgumentException("lineNumber must be at least 1");
            }
            return line;
        } catch (NumberFormatException _) {
            throw new IllegalArgumentException("lineNumber '" + value + "' is not a whole number");
        }
    }

    private static @Nullable String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /**
     * The fields of the mutation element being walked. Every field is reset when a mutation ends; only the text of the
     * known child elements is collected, so embedded source text is never held.
     */
    private static final class Fields {

        private @Nullable String sourceFile;
        private @Nullable String mutatedClass;
        private @Nullable String mutatedMethod;
        private @Nullable String methodDescription;
        private @Nullable String lineNumber;
        private @Nullable String mutator;
        private @Nullable String status;
        private @Nullable String statusReason;

        private void reset() {
            sourceFile = null;
            mutatedClass = null;
            mutatedMethod = null;
            methodDescription = null;
            lineNumber = null;
            mutator = null;
            status = null;
            statusReason = null;
        }

        private void assign(String field, String value) {
            switch (field) {
                case SOURCE_FILE -> sourceFile = value;
                case MUTATED_CLASS -> mutatedClass = value;
                case MUTATED_METHOD -> mutatedMethod = value;
                case METHOD_DESCRIPTION -> methodDescription = value;
                case LINE_NUMBER -> lineNumber = value;
                case MUTATOR -> mutator = value;
                case STATUS -> {
                    if (!value.isBlank()) {
                        status = value;
                    }
                }
                case STATUS_REASON -> {
                    if (!value.isBlank()) {
                        statusReason = value;
                    }
                }
                default -> {
                    // Unknown fields are never captured.
                }
            }
        }

        private MutationReport.Mutant mutant() {
            if (status == null || status.isBlank()) {
                throw new IllegalArgumentException("a mutant carries no status");
            }
            MutationStatus mapped = status(status);
            if (sourceFile == null || sourceFile.isBlank()) {
                throw new IllegalArgumentException("a mutant carries no sourceFile");
            }
            if (lineNumber == null || lineNumber.isBlank()) {
                throw new IllegalArgumentException("a mutant carries no lineNumber");
            }
            int line = lineNumber(lineNumber);
            if (mutator == null || mutator.isBlank()) {
                throw new IllegalArgumentException("a mutant carries no mutator");
            }
            @Nullable String reason = mapped == MutationStatus.IGNORED
                    ? blankToNull(statusReason) : null;
            return MutationReport.Mutant.builder()
                    .status(mapped)
                    .filePath(sourceFile)
                    .line(line)
                    .endLine(null)
                    .mutator(mutator)
                    .className(blankToNull(mutatedClass))
                    .methodName(blankToNull(mutatedMethod))
                    .signature(blankToNull(methodDescription))
                    .exclusionReason(reason)
                    .build();
        }
    }
}
