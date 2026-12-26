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

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/**
 * The closed lists of the lines a build tool prints itself, which the baseline proof (Job Runtime § Gate Honesty
 * Verification, item 4) reads apart from the text of a failure. The lists are stated here and nowhere else, and every
 * form names no file.
 * <p>
 * <strong>Lines with a run time.</strong> Two runs of one failing build print another run time, so the run time of these
 * forms takes no part in the {@link FailureFingerprint}:
 * <ul>
 * <li>Maven's line of a failing test, {@code <test> -- Time elapsed: N s <<< FAILURE!} or {@code <<< ERROR!} as surefire 3
 * prints it, and {@code <method>(<class>) Time elapsed: N s <<< FAILURE!} as surefire 2 does, which is the one form
 * read without the {@code --} before {@code Time elapsed:};</li>
 * <li>Maven's count line of a test class,
 * {@code Tests run: N, Failures: N, Errors: N, Skipped: N, Time elapsed: N s}, with {@code <<< FAILURE!} or
 * {@code <<< ERROR!} and {@code -- in <class>} or {@code - in <class>} after it where surefire prints them;</li>
 * <li>Gradle's banner {@code BUILD FAILED in <duration>}, where the duration is one or more of {@code Nh}, {@code Nm},
 * {@code Ns} and {@code Nms}, each separated by one space.</li>
 * </ul>
 * The run time of a Maven line is a figure with the unit {@code s} or {@code sec}. A form is matched on the whole line: a
 * line that only holds {@code Time elapsed: 5 s} somewhere, as an assertion message can, is none of them and keeps its
 * run time, and so does every other number of every line.
 * <p>
 * <strong>Lines that name what failed.</strong> A line without a file explains a red ({@link BaselineRedRow}) only where
 * it names what failed ({@link #namesWhatFailed(Diagnostic)}): it is the line that names a failing test, or it names the
 * artifact that could not be resolved, as a {@link Category#DEPENDENCY_ERROR} does and Maven's
 * {@code Failed to execute goal on project …}, the line it prints where no goal ran. Every other line without a file
 * says that the build failed and not what failed, whatever its wording, because a tool can print such a line in a form
 * no list foresees: Gradle's {@code BUILD FAILED}, {@code 1: Task failed with an exception.} and
 * {@code Execution failed for task '<task>'…}, and Maven's {@code Failed to execute goal <goal> on project …} of a
 * plugin goal.
 * <p>
 * <strong>Lines of one failing test.</strong> A failing test prints several lines, of which one names it: Maven's line
 * of a failing test above, Gradle's {@code <class> > <test> FAILED}, and the title {@code <suite> › <test>} the Jest
 * parser files without a file where the log names no test file. The count of the failing tests the base proves reads
 * these, so the lines of one test are never counted as two tests.
 *
 * @since 0.1
 */
@UtilityClass
public class BuildToolLines {

    private static final String TIME_ELAPSED = "Time elapsed: ";

    private static final String MAVEN_FAILED_GOAL = "Failed to execute goal ";

    /** The end of the execution in brackets and the words before the project; the name of an execution can hold those. */
    private static final String MAVEN_ON_PROJECT = ") on project ";

    private static final String MAVEN_ENDING = ": ";

    private static final String MAVEN_TEST_FAILURES = "There are test failures.";

    private static final String MAVEN_COMPILATION_FAILURE = "Compilation failure";

    /** What a Maven line holds in the place of its run time in the fingerprint. */
    private static final String TIME_ELAPSED_WITHOUT_TIME = "Time elapsed:";

    private static final String MAVEN_COUNT_PREFIX = "Tests run:";

    /** The separator between the count part of a Maven count line and its run time. */
    private static final String MAVEN_COUNT_SEPARATOR = ", ";

    private static final List<String> MAVEN_TIME_UNITS = List.of(" s", " sec");

    private static final List<String> MAVEN_RESULT_MARKERS = List.of(" <<< FAILURE!", " <<< ERROR!");

    private static final List<String> MAVEN_CLASS_SEPARATORS = List.of(" -- in ", " - in ");

    /** What surefire 3 prints between the name of a test and its run time. */
    private static final String MAVEN_NAME_SEPARATOR = " --";

    /** The start of the line Maven prints where no goal ran, which names the artifact it could not resolve. */
    private static final String MAVEN_FAILED_BEFORE_A_GOAL = "Failed to execute goal on project ";

    /** Gradle's banner with its run time, and what the banner holds in the place of the run time in the fingerprint. */
    private static final String GRADLE_TIMED_BANNER = "BUILD FAILED in";

    private static final List<String> GRADLE_TIME_UNITS = List.of("h", "m", "s", "ms");

    private static final String GRADLE_TEST_SEPARATOR = " > ";

    private static final String GRADLE_FAILED_TEST = " FAILED";

    /** What Jest prints between the suite and the name of a test. */
    private static final String JEST_TITLE_SEPARATOR = " \u203A ";

    /**
     * A Maven line with a run time, cut at the run time.
     *
     * @param head the line before {@code Time elapsed:}
     * @param tail the line after the run time and its unit
     */
    private record MavenTimedLine(String head, String tail) {

        boolean countLine() {
            return head.startsWith(MAVEN_COUNT_PREFIX);
        }

        String withoutRunTime() {
            return head + TIME_ELAPSED_WITHOUT_TIME + tail;
        }
    }

    /**
     * Removes the run time of a line of the closed list.
     *
     * @param message the line in the form the fingerprint normalises it to, with single spaces and stripped ends
     * @return the line without its run time where it is one of the forms with a run time, else the line unchanged
     */
    static String withoutRunTime(String message) {
        if (isTimedGradleBanner(message)) {
            return GRADLE_TIMED_BANNER;
        }
        return mavenTimedLine(message).map(MavenTimedLine::withoutRunTime).orElse(message);
    }

    /**
     * Whether two lines are Maven's goal line of one plugin goal that failed in two projects, with an ending that says
     * that the failures of the project have lines of their own: {@code Failed to execute goal <goal> on project <project>:
     * There are test failures.}, or an ending that begins with {@code Compilation failure}. Maven prints each failing
     * test and each compile error on an {@code [ERROR]} line, and the parser files those, so the second goal line names
     * no failure that would be missing without it. A goal that reads the results of an earlier run prints no test;
     * {@link MavenFailureEvidence} finds that in the log.
     * <p>
     * The two lines have to differ in the project alone. Every other ending (a rule of the enforcer, a crashed test
     * process, a missed coverage check) is the only line of its failure.
     *
     * @param first  the message of one diagnostic
     * @param second the message of the other one
     * @return whether the messages are such a pair
     */
    static boolean isSameGoalOfAnotherProject(String first, String second) {
        Optional<MavenGoalLine> goal = mavenGoalLine(first);
        Optional<MavenGoalLine> other = mavenGoalLine(second);
        return goal.filter(MavenGoalLine::hasLinesOfItsOwn).isPresent()
                && goal.map(MavenGoalLine::withoutProject).equals(other.map(MavenGoalLine::withoutProject));
    }

    /**
     * @param message the message of a log line
     * @return Maven's goal line where it ends a goal with failing tests; empty for every other line
     */
    static Optional<MavenGoalLine> goalWithFailingTests(String message) {
        return mavenGoalLine(message).filter(line -> MAVEN_TEST_FAILURES.equals(line.ending()));
    }

    private static Optional<MavenGoalLine> mavenGoalLine(String message) {
        int project = message.indexOf(MAVEN_ON_PROJECT);
        int ending = project < 0 ? -1 : message.indexOf(MAVEN_ENDING, project + MAVEN_ON_PROJECT.length());
        if (ending < 0 || project <= MAVEN_FAILED_GOAL.length() || !message.startsWith(MAVEN_FAILED_GOAL)) {
            return Optional.empty();
        }
        return Optional.of(new MavenGoalLine(message.substring(MAVEN_FAILED_GOAL.length(), project),
                message.substring(project + MAVEN_ON_PROJECT.length(), ending),
                message.substring(ending + MAVEN_ENDING.length())));
    }

    /**
     * The parts of Maven's goal line.
     *
     * @param goal    the goal with its execution
     * @param project the project it failed in
     * @param ending  how it failed
     */
    record MavenGoalLine(String goal, String project, String ending) {

        /** The parts that are equal for two projects that fail in one goal in one way. */
        private List<String> withoutProject() {
            return List.of(goal, ending);
        }

        private boolean hasLinesOfItsOwn() {
            return MAVEN_TEST_FAILURES.equals(ending) || ending.startsWith(MAVEN_COMPILATION_FAILURE);
        }
    }

    /**
     * Whether a diagnostic names what failed, so that it is evidence of one failure and not only of a failed build: it
     * has a file, it is the line that names a failing test ({@link #isFailingTest(Diagnostic)}), or it names the
     * artifact that could not be resolved. Every other diagnostic without a file names nothing, also in a form no
     * list foresees, so a doubtful line counts against the proof and never for it.
     * <p>
     * A test-count summary names nothing either; {@link TestCountSummaries} recognises one that carries a file.
     *
     * @param diagnostic the diagnostic to classify
     * @return whether the diagnostic names a place, a failing test or an unresolved artifact
     */
    public static boolean namesWhatFailed(Diagnostic diagnostic) {
        Objects.requireNonNull(diagnostic, "diagnostic");
        return diagnostic.file() != null || isFailingTest(diagnostic)
                || diagnostic.category() == Category.DEPENDENCY_ERROR
                || FailureFingerprint.normalize(diagnostic.message()).startsWith(MAVEN_FAILED_BEFORE_A_GOAL);
    }

    /**
     * Whether a diagnostic is the one line of a failing test that names it: Maven's line of a failing test, Gradle's
     * {@code <class> > <test> FAILED} or Jest's title {@code <suite> › <test>}. An assertion text, a count line and a
     * line that only says that the build failed name no test. The category takes no part in the forms of Maven and
     * Gradle: the Maven parser files the line of a test that ended with {@code <<< ERROR!} as unrecognised, and that
     * test failed as well. Jest's title has no word for the failure, so it is read of a test failure alone.
     *
     * @param diagnostic the diagnostic to classify
     * @return whether the diagnostic names no file and is in one of the three forms
     */
    public static boolean isFailingTest(Diagnostic diagnostic) {
        Objects.requireNonNull(diagnostic, "diagnostic");
        if (diagnostic.file() != null) {
            return false;
        }
        String message = FailureFingerprint.normalize(diagnostic.message());
        return isFailingGradleTest(message)
                || diagnostic.category() == Category.TEST_FAILURE && message.contains(JEST_TITLE_SEPARATOR)
                || mavenTimedLine(message).filter(line -> !line.countLine()).isPresent();
    }

    /**
     * The failing tests a list of diagnostics proves, counted by test and not by line. A failing test prints several
     * lines, so the diagnostics are read as two groups, each counted by what it names: the test failures with a file,
     * by their place, and the lines that name the test ({@link #isFailingTest(Diagnostic)}), by their text without the
     * run time. One test has at most one entry in each group, so the larger group is the count.
     * <p>
     * The place of a test failure is its file with its line where its message holds that line itself, as Maven's
     * {@code <Class>.<method>:<line>} does: Maven prints that place under the class and again under
     * {@code Failures:}, and once more for every run of a repeated test, which is one place and one test. A test
     * failure whose message does not hold its line, or that has no line, is told from the others of its place by its
     * message, which for Jest and pytest is the name of the test or its own error: two tests that fail in one shared
     * line are two tests.
     * <p>
     * A test that fails at two lines of its file, as a repeated test can, has two places and counts twice. No wrong
     * {@code baseline_red} row follows from it alone: the plan's lines are matched against the base's one by one
     * before anything is counted, so a new failing test whose own lines are filed is plan-caused whatever this number
     * is, and one whose lines are not filed is a failure the parser did not file, for which
     * {@link ParsedBuild#everyFailureFiled()} withholds the row.
     * <p>
     * A count summary, a line that only says that the build failed and a test failure without a file that names no test
     * in a form {@link #isFailingTest(Diagnostic)} knows prove none: where the lines do not say which test they belong
     * to, no test is proven.
     *
     * @param diagnostics the diagnostics to read, as a baseline verdict holds those of the base
     * @return the number of failing tests the diagnostics prove
     */
    public static long failingTests(List<Diagnostic> diagnostics) {
        Objects.requireNonNull(diagnostics, "diagnostics");
        long located = diagnostics.stream()
                .filter(diagnostic -> diagnostic.file() != null && diagnostic.category() == Category.TEST_FAILURE)
                .map(BuildToolLines::placeOf).distinct().count();
        long named = diagnostics.stream().filter(BuildToolLines::isFailingTest)
                .map(diagnostic -> withoutRunTime(FailureFingerprint.normalize(diagnostic.message())))
                .distinct().count();
        return Math.max(located, named);
    }

    /**
     * The place of a located test failure: its file and its line where the message holds that line, and its file, its
     * line and its message where it does not or has no line.
     */
    private static List<String> placeOf(Diagnostic diagnostic) {
        String message = FailureFingerprint.normalize(diagnostic.message());
        Integer line = diagnostic.line();
        String at = line == null ? "" : ":" + line;
        boolean holdsItsLine = line != null && holdsNumber(message, at);
        return holdsItsLine ? List.of(String.valueOf(diagnostic.file()), at)
                : List.of(String.valueOf(diagnostic.file()), at, message);
    }

    /**
     * Whether the message holds the line as a whole number: {@code :12} is held by {@code fails:12 expected} and by
     * Maven's chained location {@code fails:12->helper:20}, and not by {@code :120}.
     */
    private static boolean holdsNumber(String message, String at) {
        int start = message.indexOf(at);
        while (start >= 0) {
            int end = start + at.length();
            if (end == message.length() || !Character.isDigit(message.charAt(end))) {
                return true;
            }
            start = message.indexOf(at, end);
        }
        return false;
    }

    /**
     * Whether a diagnostic is Gradle's line of a failing test. A reader of a Gradle log asks this one: the text of an
     * assertion can hold the separator of a Jest title, and Gradle files it beside the line of the test.
     *
     * @param diagnostic the diagnostic to classify
     * @return whether the diagnostic names no file and is {@code <class> > <test> FAILED}
     */
    static boolean isFailingGradleTest(Diagnostic diagnostic) {
        return diagnostic.file() == null && isFailingGradleTest(FailureFingerprint.normalize(diagnostic.message()));
    }

    /** A normalised line has no space at its start, so the separator it holds always follows a class. */
    private static boolean isFailingGradleTest(String message) {
        return message.endsWith(GRADLE_FAILED_TEST) && message.contains(GRADLE_TEST_SEPARATOR);
    }

    private static boolean isTimedGradleBanner(String message) {
        if (!message.startsWith(GRADLE_TIMED_BANNER + " ")) {
            return false;
        }
        for (String part : message.substring(GRADLE_TIMED_BANNER.length() + 1).split(" ", -1)) {
            int digits = endOfDigits(part, 0);
            if (digits == 0 || !GRADLE_TIME_UNITS.contains(part.substring(digits))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Reads a Maven line with a run time. The last {@code Time elapsed:} of the line is the tool's, because the tool
     * prints it after the name of the test or after the counts; what follows it has to be the figure, its unit and one
     * of the closed ends, so a line that only quotes the words is not read.
     *
     * @param message the normalised line
     * @return the line cut at its run time, or empty where it is none of the Maven forms
     */
    private static Optional<MavenTimedLine> mavenTimedLine(String message) {
        int marker = message.lastIndexOf(TIME_ELAPSED);
        if (marker < 0) {
            return Optional.empty();
        }
        int figureEnd = endOfFigure(message, marker + TIME_ELAPSED.length());
        Optional<String> unit = MAVEN_TIME_UNITS.stream()
                .filter(candidate -> endsWord(message, figureEnd, candidate)).findFirst();
        return unit.map(found -> new MavenTimedLine(message.substring(0, marker),
                message.substring(figureEnd + found.length())))
                .filter(line -> line.countLine() ? isCountLine(line) : isFailingTestLine(line));
    }

    /**
     * A line of a failing test: the name of the test in one of the two forms the tool prints before the run time, and
     * exactly one result marker after it. Surefire 3 prints {@code <test> -- Time elapsed: ...}, surefire 2
     * {@code <method>(<class>) Time elapsed: ...}; a text that only ends like such a line, as an assertion message
     * can, has neither name before its run time and is not read.
     */
    private static boolean isFailingTestLine(MavenTimedLine line) {
        String name = line.head().stripTrailing();
        boolean separated = name.endsWith(MAVEN_NAME_SEPARATOR);
        boolean methodOfClass = name.endsWith(")") && name.contains("(") && !name.contains(" ");
        return (separated || methodOfClass) && MAVEN_RESULT_MARKERS.contains(line.tail());
    }

    /** A count line of a test class: the four counts before the run time; a marker and the class may follow it. */
    private static boolean isCountLine(MavenTimedLine line) {
        boolean counts = MavenCountLine.parse(line.head())
                .filter(count -> MAVEN_COUNT_SEPARATOR.equals(line.head().substring(count.end()))).isPresent();
        String afterMarker = MAVEN_RESULT_MARKERS.stream().filter(line.tail()::startsWith)
                .map(marker -> line.tail().substring(marker.length())).findFirst().orElse(line.tail());
        return counts && (afterMarker.isEmpty() || MAVEN_CLASS_SEPARATORS.stream()
                .anyMatch(separator -> afterMarker.startsWith(separator)
                        && afterMarker.length() > separator.length()));
    }

    /** Whether the word at an index is the given one: it stands there and the line or a space ends it. */
    private static boolean endsWord(String message, int index, String word) {
        int end = index + word.length();
        return index >= 0 && message.startsWith(word, index) && (end == message.length() || message.charAt(end) == ' ');
    }

    /**
     * The index after a run-time figure: digits, with groups of digits after a point or a comma.
     *
     * @return the index after the figure, or {@code -1} where no digit stands at the start
     */
    private static int endOfFigure(String message, int start) {
        int end = endOfDigits(message, start);
        if (end == start) {
            return -1;
        }
        while (end < message.length() - 1 && (message.charAt(end) == '.' || message.charAt(end) == ',')
                && endOfDigits(message, end + 1) > end + 1) {
            end = endOfDigits(message, end + 1);
        }
        return end;
    }

    private static int endOfDigits(String text, int start) {
        int end = start;
        while (end < text.length() && text.charAt(end) >= '0' && text.charAt(end) <= '9') {
            end++;
        }
        return end;
    }
}
