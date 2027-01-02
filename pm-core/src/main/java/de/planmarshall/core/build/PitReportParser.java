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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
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

    private static final String REPORT_FILE = "mutations.xml";

    /** The accepted child elements of a mutation, their wire names and the single assignment dispatch. */
    private enum CapturedField {
        SOURCE_FILE("sourceFile"),
        MUTATED_CLASS("mutatedClass"),
        MUTATED_METHOD("mutatedMethod"),
        METHOD_DESCRIPTION("methodDescription"),
        LINE_NUMBER("lineNumber"),
        MUTATOR("mutator"),
        STATUS("status"),
        STATUS_REASON("statusReason");

        private final String elementName;

        CapturedField(String elementName) {
            this.elementName = elementName;
        }

        private String elementName() {
            return elementName;
        }

        private static Optional<CapturedField> of(String elementName) {
            for (var field : values()) {
                if (field.elementName.equals(elementName)) {
                    return Optional.of(field);
                }
            }
            return Optional.empty();
        }
    }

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
     * Parses a PIT XML report from a file or from a job's report directory. A directory is read recursively for every
     * {@code mutations.xml} PIT wrote in its per-module timestamped subdirectories and the reports are combined before
     * classification, so a Maven reactor's modules never overwrite one another's survivors. Each file is streamed
     * within the bound of {@link CoverageReportStream}; a file older than the job's start, a report that is missing, a
     * directory with no report, or any refused report refuses the read. The read takes no exit code.
     *
     * @param reportFile the report file or the report directory
     * @param jobStart   the start of the job the report belongs to
     * @return the parsed or combined report, or a refusal naming the format and the reason; a file that cannot be read
     *         is refused naming its file name only
     */
    public static MutationParseResult parse(Path reportFile, Instant jobStart) {
        return parse(reportFile, CoverageReportStream.MAX_BYTES, jobStart);
    }

    /**
     * Parses a PIT XML report from a file or directory with the given byte bound; the seam through which a test proves
     * that each file is read through {@link CoverageReportStream}.
     *
     * @param reportFile the report file or the report directory
     * @param limit      the most bytes of each report that are read
     * @param jobStart   the start of the job the report belongs to
     * @return the parsed or combined report, or a refusal naming the format and the reason
     */
    static MutationParseResult parse(Path reportFile, long limit, Instant jobStart) {
        if (Files.isDirectory(reportFile)) {
            return MutationReportRead.readAll(reportFile, limit, jobStart, FORMAT, REPORT_FILE,
                    PitReportParser::parse);
        }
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
        return new Walker(reader).walk();
    }

    private static final class Walker {

        private final XMLStreamReader reader;
        private final ArrayDeque<String> path = new ArrayDeque<>();
        private final Fields fields = new Fields();
        private final List<MutationReport.Mutant> mutants = new ArrayList<>();
        private final StringBuilder text = new StringBuilder();
        private int killed;
        private boolean rootSeen;
        private boolean rootClosed;
        private boolean inMutation;
        private @Nullable CapturedField capturing;
        private int capturingDepth = -1;

        private Walker(XMLStreamReader reader) {
            this.reader = reader;
        }

        private MutationParseResult walk() throws XMLStreamException {
            while (reader.hasNext()) {
                int event = reader.next();
                switch (event) {
                    case XMLStreamConstants.DTD -> throw new IllegalArgumentException("a DTD is refused");
                    case XMLStreamConstants.ENTITY_REFERENCE ->
                        throw new IllegalArgumentException("entity reference refused");
                    case XMLStreamConstants.START_ELEMENT -> startElement();
                    case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA -> characters();
                    case XMLStreamConstants.END_ELEMENT -> endElement();
                    default -> {
                        // Comments, processing instructions and the document start carry no state.
                    }
                }
            }
            if (!rootSeen || !rootClosed || inMutation) {
                throw new IllegalArgumentException("the report is incomplete");
            }
            return new MutationParseResult.Parsed(new MutationReport(FORMAT, mutants, killed));
        }

        private void startElement() {
            String local = reader.getLocalName();
            if (path.isEmpty()) {
                startRoot(local);
            } else if (MUTATION.equals(local)) {
                startMutation();
            } else if (inMutation && path.size() == 2 && MUTATION.equals(path.peek())) {
                startCapturedField(local);
            }
            path.push(local);
        }

        private void startRoot(String local) {
            if (!MUTATIONS.equals(local)) {
                throw new IllegalArgumentException("the root element is " + local + ", not mutations");
            }
            rootSeen = true;
        }

        private void startMutation() {
            if (inMutation) {
                throw new IllegalArgumentException("a mutation is nested in another mutation");
            }
            if (!(path.size() == 1 && MUTATIONS.equals(path.peek()))) {
                throw new IllegalArgumentException("a mutation is not a direct child of the root mutations element");
            }
            inMutation = true;
            fields.reset();
            fields.assign(CapturedField.STATUS, attribute(reader, CapturedField.STATUS.elementName()).orElse(""));
            fields.statusReason = attribute(reader, CapturedField.STATUS_REASON.elementName()).orElse(null);
        }

        private void startCapturedField(String local) {
            var field = CapturedField.of(local);
            if (field.isPresent()) {
                capturing = field.get();
                capturingDepth = path.size() + 1;
                text.setLength(0);
            }
        }

        private void characters() {
            if (capturing != null && path.size() == capturingDepth) {
                text.append(reader.getText());
            }
        }

        private void endElement() {
            String local = reader.getLocalName();
            finishCapture(local);
            if (MUTATION.equals(local) && inMutation) {
                finishMutation();
            } else if (MUTATIONS.equals(local) && path.size() == 1) {
                rootClosed = true;
            }
            if (!path.isEmpty()) {
                path.pop();
            }
        }

        private void finishCapture(String local) {
            if (capturing != null && path.size() == capturingDepth && capturing.elementName().equals(local)) {
                fields.assign(capturing, text.toString().strip());
                capturing = null;
                capturingDepth = -1;
                text.setLength(0);
            }
        }

        private void finishMutation() {
            MutationReport.Mutant mutant = fields.mutant();
            mutants.add(mutant);
            if (mutant.status() == MutationStatus.KILLED || mutant.status() == MutationStatus.TIMED_OUT) {
                killed++;
            }
            inMutation = false;
            fields.reset();
        }

        private static Optional<String> attribute(XMLStreamReader reader, String name) {
            return Optional.ofNullable(reader.getAttributeValue(null, name)).map(String::strip);
        }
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

        private void assign(CapturedField field, String value) {
            switch (field) {
                case SOURCE_FILE -> sourceFile = value;
                case MUTATED_CLASS -> mutatedClass = value;
                case MUTATED_METHOD -> mutatedMethod = value;
                case METHOD_DESCRIPTION -> methodDescription = value;
                case LINE_NUMBER -> lineNumber = value;
                case MUTATOR -> mutator = value;
                case STATUS -> assignStatus(value);
                case STATUS_REASON -> statusReason = value.isBlank() ? statusReason : value;
            }
        }

        private void assignStatus(String value) {
            if (value.isBlank()) {
                return;
            }
            status(value);
            if (status != null && !status.equals(value)) {
                throw new IllegalArgumentException("a mutant carries conflicting status values");
            }
            status = value;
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
                    ? blankToNull(statusReason).orElse(null) : null;
            return MutationReport.Mutant.builder()
                    .status(mapped)
                    .filePath(sourceFile)
                    .line(line)
                    .endLine(null)
                    .mutator(mutator)
                    .className(blankToNull(mutatedClass).orElse(null))
                    .methodName(blankToNull(mutatedMethod).orElse(null))
                    .signature(blankToNull(methodDescription).orElse(null))
                    .exclusionReason(reason)
                    .build();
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

        private static Optional<String> blankToNull(@Nullable String value) {
            return Optional.ofNullable(value).filter(text -> !text.isBlank());
        }
    }
}
