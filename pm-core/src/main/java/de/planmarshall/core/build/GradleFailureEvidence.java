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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Whether {@link GradleOutputParser} filed a diagnostic for every failure a Gradle log states (Job Runtime § Gate
 * Honesty Verification, item 4; {@link ParsedBuild#everyFailureFiled()}).
 * <p>
 * The parser files the lines its category table knows and drops every other one, so a compile error in other words, or
 * the findings of a task it does not know, leave no diagnostic. The log itself says how many failures there are, so the
 * filed lines are counted against that:
 * <ul>
 * <li>A test task states its failing tests, {@code N tests completed, M failed}. It has its evidence when as many filed
 * lines of its output name a failing test ({@link BuildToolLines#isFailingGradleTest(Diagnostic)}).</li>
 * <li>A compile task states its errors, {@code N errors} or {@code 1 error}. It has its evidence when as many filed lines
 * of its output are compile errors with a file. A compiler that prints no such line in this wording (Kotlin's, or
 * {@code javac} in another language) gives none, and neither does one that says that it did not show every error.</li>
 * <li>Any other failed task states no number, so it never has its evidence.</li>
 * </ul>
 * The answer is {@code true} only when the log names at least one failed task, every block {@code What went wrong:}
 * names a failed task, and each failed task has its evidence. A log that names no failed task, a successful one included,
 * answers {@code false}: there is nothing the filed lines could be counted against.
 * <p>
 * The output of a task is what follows its task line up to the next one, and Gradle prints the line of a task again
 * where its output goes on, so the parts are read together. Two failures that leave one diagnostic, because their lines
 * are equal in what the deduplication of the parser reads, are one failure too few and answer {@code false} as well.
 *
 * @since 0.1
 */
@UtilityClass
class GradleFailureEvidence {

    private static final String FAILED = "FAILED";

    /** The start of the part of the log in which Gradle reports the failures, which belongs to no task. */
    private static final String FAILURE_REPORT = "FAILURE: Build ";

    private static final String WHAT_WENT_WRONG = "* What went wrong:";

    private static final Pattern FAILED_TASK = Pattern.compile("^Execution failed for task '([^']+)'.*$");

    private static final Pattern COMPILE_ERRORS = Pattern.compile("^(\\d+) errors?$");

    /** The start of the line with which {@code javac} says that it printed fewer errors than it found. */
    private static final String ERRORS_NOT_SHOWN = "only showing the first ";

    /**
     * @param lines the bounded log lines
     * @return whether each failure the log states has a diagnostic of its own
     */
    static boolean everyFailureFiled(List<String> lines) {
        var log = new Log();
        lines.forEach(line -> log.accept(line.strip()));
        return log.everyFailureFiled();
    }

    /**
     * What the failed tasks of a log state, and the filed lines that stand for it.
     *
     * @param stated the number of failures the output states, or {@code -1} where it states none that can be read
     * @param filed  the lines of the output that are filed as such a failure
     */
    private record Evidence(long stated, List<String> filed) {

        boolean complete() {
            return stated > 0 && stated == filed.size();
        }
    }

    /** The output of each task and the failed tasks, collected line by line. */
    private static final class Log {

        private final Map<String, List<String>> outputs = new LinkedHashMap<>();
        private final Set<String> failedTasks = new LinkedHashSet<>();
        private @Nullable String task;
        private boolean causeExpected;
        private boolean causeWithoutTask;

        void accept(String line) {
            var taskLine = GradleOutputParser.parseTaskLine(line);
            if (taskLine.isPresent()) {
                task = taskLine.get().path();
                if (FAILED.equals(taskLine.get().outcome())) {
                    failedTasks.add(task);
                }
            } else if (WHAT_WENT_WRONG.equals(line)) {
                endCause();
                task = null;
                causeExpected = true;
            } else if (line.startsWith(FAILURE_REPORT)) {
                task = null;
            } else if (causeExpected && !line.isEmpty()) {
                readCause(line);
            } else if (task != null) {
                outputs.computeIfAbsent(task, _ -> new ArrayList<>()).add(line);
            }
        }

        /** Reads the first line of a block {@code What went wrong:}, which names the failed task where one failed. */
        private void readCause(String line) {
            causeExpected = false;
            Matcher failed = FAILED_TASK.matcher(line);
            if (failed.matches()) {
                failedTasks.add(failed.group(1));
            } else {
                causeWithoutTask = true;
            }
        }

        /** A block that ended before a line of its own names no failed task. */
        private void endCause() {
            causeWithoutTask |= causeExpected;
        }

        boolean everyFailureFiled() {
            endCause();
            if (failedTasks.isEmpty() || causeWithoutTask) {
                return false;
            }
            var filed = new ArrayList<String>();
            for (String failed : failedTasks) {
                var evidence = evidenceOf(failed, outputs.getOrDefault(failed, List.of()));
                if (!evidence.complete()) {
                    return false;
                }
                filed.addAll(evidence.filed());
            }
            return DiagnosticCollector.collect(filed, GradleOutputParser::filedDiagnostic).size() == filed.size();
        }

        private static Evidence evidenceOf(String taskPath, List<String> output) {
            String name = taskPath.substring(taskPath.lastIndexOf(':') + 1);
            if (GradleOutputParser.isTestTask(name)) {
                return new Evidence(stated(output, GradleOutputParser.COMPLETED_TESTS, 2),
                        output.stream().filter(Log::isFiledFailingTest).toList());
            }
            if (name.startsWith(GradleOutputParser.COMPILE_TASK_PREFIX)
                    && output.stream().noneMatch(line -> line.startsWith(ERRORS_NOT_SHOWN))) {
                return new Evidence(stated(output, COMPILE_ERRORS, 1),
                        output.stream().filter(Log::isFiledCompileError).toList());
            }
            return new Evidence(-1, List.of());
        }

        /** The sum of the counts the lines of one form state, or {@code -1} where one of them is no readable number. */
        private static long stated(List<String> output, Pattern form, int group) {
            long sum = 0;
            for (String line : output) {
                Matcher match = form.matcher(line);
                if (match.matches()) {
                    long count = GradleOutputParser.parseCount(match.group(group));
                    if (count < 0 || count > Integer.MAX_VALUE) {
                        return -1;
                    }
                    sum += count;
                }
            }
            return sum;
        }

        private static boolean isFiledFailingTest(String line) {
            return filedError(line).filter(BuildToolLines::isFailingGradleTest).isPresent();
        }

        private static boolean isFiledCompileError(String line) {
            return filedError(line).filter(diagnostic -> diagnostic.file() != null
                    && diagnostic.category() == Category.COMPILATION_ERROR).isPresent();
        }

        private static Optional<Diagnostic> filedError(String line) {
            return GradleOutputParser.filedDiagnostic(line)
                    .filter(diagnostic -> diagnostic.severity() == Severity.ERROR);
        }
    }
}
