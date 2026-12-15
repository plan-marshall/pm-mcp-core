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

import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import javax.xml.stream.XMLStreamReader;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The native JaCoCo coverage report parser ({@code jacoco.xml}).
 * <p>
 * The reader walks the report once through {@link CoverageXmlReader} and takes the {@code INSTRUCTION}, {@code BRANCH},
 * {@code LINE} and {@code METHOD} counters of the report element as the overall percentages, each
 * {@code covered / (missed + covered)}. A counter the report does not carry leaves its metric absent, and so does a
 * counter of {@code 0/0}: nothing was measured, so there is no percentage. A report without a {@code LINE} counter, or
 * with an overall {@code LINE} counter of {@code 0/0}, is refused ({@code no lines measured}). Per class it takes the
 * {@code LINE} counter (and the {@code BRANCH} counter where the class carries one, absent when it is {@code 0/0}) and the
 * methods whose {@code METHOD} counter has a missed part as the {@code missed_methods} detail; a class without a
 * {@code LINE} counter or with one of {@code 0/0} is not an item. The constructors {@code <init>} and {@code <clinit>} are never part of that detail, because they are not
 * methods a test is expected to call.
 * <p>
 * JaCoCo writes each counter type at most once per element. A counter type that appears twice at the report root, or
 * twice directly within one class, is refused, naming the repeated type, so a later counter can never silently override
 * an earlier one.
 * <p>
 * JaCoCo writes a {@code DOCTYPE} with a system identifier; the reader tolerates the declaration and never resolves or
 * fetches it, and a document that references an entity is refused, never expanded.
 *
 * @since 0.1
 */
@UtilityClass
public class JacocoReportParser {

    private static final CoverageFormat FORMAT = CoverageFormat.JACOCO;

    private static final String REPORT = "report";

    private static final String GROUP = "group";

    private static final String PACKAGE = "package";

    private static final String SOURCEFILE = "sourcefile";

    private static final String SOURCEFILENAME = "sourcefilename";

    private static final String LINE_ELEMENT = "line";

    private static final String CLASS = "class";

    private static final String METHOD = "method";

    private static final String COUNTER = "counter";

    private static final String LINE = "LINE";

    private static final String BRANCH = "BRANCH";

    private static final String INSTRUCTION = "INSTRUCTION";

    private static final String METHOD_COUNTER = "METHOD";

    private static final String NAME = "name";

    /** The refusal reason of a report whose overall {@code LINE} counter is {@code 0/0}. */
    private static final String NO_LINES_MEASURED = "no lines measured";

    /**
     * Parses a JaCoCo XML report from its text.
     *
     * @param xml the report text
     * @return the parsed report, or a refusal naming the format and the reason
     */
    public static CoverageParseResult parse(String xml) {
        Objects.requireNonNull(xml, "xml");
        return CoverageXmlReader.parse(xml, FORMAT, new Walk());
    }

    /**
     * Parses a JaCoCo XML report from a file, streaming it within the bound of {@link CoverageReportStream}.
     *
     * @param reportFile the report file
     * @return the parsed report, or a refusal naming the format and the reason; a file that cannot be read is refused
     *         naming its file name only
     */
    public static CoverageParseResult parse(Path reportFile) {
        return parse(reportFile, CoverageReportStream.MAX_BYTES);
    }

    /**
     * Parses a JaCoCo XML report from a file, streaming it within the given bound; the seam through which a test proves
     * that the file is read through {@link CoverageReportStream}.
     *
     * @param reportFile the report file
     * @param limit      the most bytes of the report that are read
     * @return the parsed report, or a refusal naming the format and the reason
     */
    static CoverageParseResult parse(Path reportFile, long limit) {
        return CoverageXmlReader.parse(reportFile, limit, FORMAT, new Walk());
    }

    /**
     * The state of one walk over a report.
     */
    private static final class Walk implements CoverageXmlReader.Handler {

        private final Map<String, int[]> overall = new HashMap<>();
        private final List<CoverageItem> items = new ArrayList<>();
        private final CoverageLineRecords.Collector lineRecords = CoverageLineRecords.collector();
        private final Map<String, String> firstGroupByPath = new HashMap<>();
        private final Set<String> crossGroupAmbiguousPaths = new HashSet<>();
        private final Deque<String> groups = new ArrayDeque<>();
        private final Deque<String> path = new ArrayDeque<>();
        private ClassState current = ClassState.NONE;
        private String currentPackage = "";
        private @Nullable String currentSourceFile;

        @Override
        public void start(XMLStreamReader reader) {
            String parent = path.peek();
            String local = reader.getLocalName();
            if (path.isEmpty() && !REPORT.equals(local)) {
                throw new IllegalArgumentException("the root element is " + local + ", not a report");
            }
            switch (local) {
                case GROUP -> groups.push(CoverageXmlReader.attribute(reader, NAME).strip());
                case PACKAGE -> currentPackage = CoverageXmlReader.attribute(reader, NAME).strip();
                case CLASS -> startClass(reader);
                case SOURCEFILE -> startSourceFile(reader);
                case LINE_ELEMENT -> recordSourceLine(reader, parent);
                case METHOD -> startMethod(reader);
                case COUNTER -> counter(reader, parent);
                default -> { /* other JaCoCo elements carry no state for this walk */
                }
            }
            path.push(local);
        }

        private void startClass(XMLStreamReader reader) {
            if (current != ClassState.NONE) {
                throw new IllegalArgumentException("a class is nested in another class");
            }
            current = new ClassState(requiredName(reader));
            String sourceFilename = CoverageXmlReader.attribute(reader, SOURCEFILENAME).strip();
            if (!sourceFilename.isBlank()) {
                registerReportedSource(sourcePath(sourceFilename));
            }
        }

        private void startMethod(XMLStreamReader reader) {
            if (current != ClassState.NONE) {
                current.startMethod(CoverageXmlReader.attribute(reader, NAME));
            }
        }

        private void startSourceFile(XMLStreamReader reader) {
            String sourcefileName = CoverageXmlReader.attribute(reader, NAME).strip();
            if (!sourcefileName.isBlank()) {
                currentSourceFile = sourcePath(sourcefileName);
                registerReportedSource(currentSourceFile);
            }
        }

        private void registerReportedSource(String sourcePath) {
            String normalized = CoverageLineRecords.normalizePath(sourcePath);
            String groupKey = currentGroupKey();
            String priorGroup = firstGroupByPath.putIfAbsent(normalized, groupKey);
            if (priorGroup != null && !priorGroup.equals(groupKey)) {
                crossGroupAmbiguousPaths.add(normalized);
            }
            lineRecords.recordReportedFile(normalized);
        }

        private String currentGroupKey() {
            if (groups.isEmpty()) {
                return "";
            }
            return String.join("\0", groups);
        }

        private void recordSourceLine(XMLStreamReader reader, @Nullable String parent) {
            if (currentSourceFile == null || !SOURCEFILE.equals(parent)) {
                return;
            }
            int nr = count(reader, "nr");
            if (nr >= 1) {
                int coveredInstr = count(reader, "ci");
                int coveredBranch = count(reader, "cb");
                lineRecords.recordLine(currentSourceFile, nr, coveredInstr > 0 || coveredBranch > 0);
            }
        }

        @Override
        public void end(XMLStreamReader reader) {
            String local = reader.getLocalName();
            path.pop();
            if (METHOD.equals(local) && current != ClassState.NONE) {
                current.endMethod();
            } else if (CLASS.equals(local) && current != ClassState.NONE) {
                current.item().ifPresent(items::add);
                current = ClassState.NONE;
            } else if (SOURCEFILE.equals(local)) {
                currentSourceFile = null;
            } else if (PACKAGE.equals(local)) {
                currentPackage = "";
            } else if (GROUP.equals(local) && !groups.isEmpty()) {
                groups.pop();
            }
        }

        @Override
        public CoverageParseResult result() {
            if (!overall.containsKey(LINE)) {
                throw new IllegalArgumentException("the report carries no LINE counter");
            }
            double line = percentage(LINE)
                    .orElseThrow(() -> new IllegalArgumentException(NO_LINES_MEASURED));
            CoverageMetrics metrics = CoverageMetrics.builder()
                    .line(line)
                    .instruction(percentage(INSTRUCTION).orElse(null))
                    .branch(percentage(BRANCH).orElse(null))
                    .function(percentage(METHOD_COUNTER).orElse(null))
                    .build();
            lineRecords.removeFiles(crossGroupAmbiguousPaths);
            return new CoverageParseResult.Parsed(
                    new CoverageReport(FORMAT, metrics, items, lineRecords.build()));
        }

        private String sourcePath(String sourcefileName) {
            return currentPackage.isBlank() ? sourcefileName : currentPackage + "/" + sourcefileName;
        }

        private void counter(XMLStreamReader reader, String parent) {
            String type = CoverageXmlReader.attribute(reader, "type");
            int missed = count(reader, "missed");
            int covered = count(reader, "covered");
            if (REPORT.equals(parent) && path.size() == 1) {
                if (overall.putIfAbsent(type, new int[]{missed, covered}) != null) {
                    throw new IllegalArgumentException("the report carries the " + type + " counter twice");
                }
            } else if (current != ClassState.NONE) {
                current.readCounter(parent, type, missed, covered);
            }
        }

        private Optional<Double> percentage(String type) {
            int[] counter = overall.get(type);
            return counter == null
                    ? Optional.empty()
                    : CoveragePercentages.percentage(counter[1], counter[0] + (long) counter[1]);
        }

        private String requiredName(XMLStreamReader reader) {
            String name = CoverageXmlReader.attribute(reader, NAME);
            if (name.isBlank()) {
                throw new IllegalArgumentException("a class carries no name");
            }
            return name;
        }

        private int count(XMLStreamReader reader, String name) {
            String value = CoverageXmlReader.attribute(reader, name);
            int count = value.isBlank() ? 0 : Integer.parseInt(value);
            if (count < 0) {
                throw new IllegalArgumentException("a negative counter: " + count);
            }
            return count;
        }
    }

    /**
     * The counters and methods of the class being walked.
     */
    private static final class ClassState {

        private static final ClassState NONE = new ClassState("");

        private final String name;
        private final List<String> missedMethods = new ArrayList<>();
        private final Set<String> classCounterTypes = new HashSet<>();
        private int lineMissed;
        private int lineCovered;
        private boolean lineSeen;
        private int branchMissed = -1;
        private int branchCovered;
        private String methodName = "";
        private int methodMissed;

        private ClassState(String name) {
            this.name = name;
        }

        private void startMethod(String name) {
            methodName = name;
            methodMissed = 0;
        }

        private void endMethod() {
            if (methodMissed > 0 && !"<init>".equals(methodName) && !"<clinit>".equals(methodName)) {
                missedMethods.add(methodName);
            }
            methodName = "";
            methodMissed = 0;
        }

        private void readCounter(String parent, String type, int missed, int covered) {
            if (CLASS.equals(parent) && !classCounterTypes.add(type)) {
                throw new IllegalArgumentException(
                        "the class " + name.replace('/', '.') + " carries the " + type + " counter twice");
            }
            if (CLASS.equals(parent) && LINE.equals(type)) {
                lineMissed = missed;
                lineCovered = covered;
                lineSeen = true;
            } else if (CLASS.equals(parent) && BRANCH.equals(type)) {
                branchMissed = missed;
                branchCovered = covered;
            } else if (METHOD.equals(parent) && METHOD_COUNTER.equals(type)) {
                methodMissed = missed;
            }
        }

        /**
         * Returns the item of the class, or empty when the class carries no {@code LINE} counter or one of {@code 0/0}.
         *
         * @return the item, or empty for a class without measured lines
         */
        private Optional<CoverageItem> item() {
            if (!lineSeen) {
                return Optional.empty();
            }
            return CoveragePercentages.percentage(lineCovered, lineMissed + (long) lineCovered)
                    .map(line -> CoverageItem.builder()
                            .name(name.replace('/', '.'))
                            .line(line)
                            .branch(branchMissed < 0
                                    ? null
                                    : CoveragePercentages.percentage(branchCovered, branchMissed + (long) branchCovered)
                                    .orElse(null))
                            .missedMethods(missedMethods)
                            .build());
        }
    }
}
