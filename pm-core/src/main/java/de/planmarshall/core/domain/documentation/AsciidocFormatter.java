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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.domain.documentation.DocumentFinding.Severity;
import de.planmarshall.core.domain.documentation.DocumentVerbOutcome.Findings;

/**
 * The compiled, pure {@code asciidoc.format} house-rule formatter (Domain Extensions § Documentation Domain Verbs): a
 * closed list of five rules — no trailing whitespace outside literal or listing blocks
 * ({@code format.trailing-whitespace}), exactly one newline at the end of a file ({@code format.final-newline}), a
 * blank line between a paragraph and a following list, table or delimited block ({@code format.blank-line}), no tab
 * indentation outside literal blocks ({@code format.tab-indent}), and no CRLF or lone CR line ending
 * ({@code format.line-ending}). Every changed content line is a finding with its {@code format.<rule>} key, while a
 * CRLF or lone CR file yields one {@code format.line-ending} finding naming the first line; the formatter writes no
 * file and the {@code check} form returns the findings without the formatted text. A clean file is returned unchanged,
 * including block titles, compound blocks and wrapped list items, and a literal or listing block keeps its trailing
 * whitespace verbatim.
 *
 * @since 0.1
 */
@UtilityClass
public final class AsciidocFormatter {

    static final String RULE_TRAILING_WHITESPACE = "format.trailing-whitespace";
    static final String RULE_FINAL_NEWLINE = "format.final-newline";
    static final String RULE_BLANK_LINE = "format.blank-line";
    static final String RULE_TAB_INDENT = "format.tab-indent";
    static final String RULE_LINE_ENDING = "format.line-ending";

    private static final String REPEATED_DELIMITER_CHARACTERS = "-.=*_+/";
    private static final String TABLE_DELIMITER_SEPARATORS = "|,:!";

    /**
     * The formatted text and the findings of one formatting run.
     *
     * @param text     the formatted text
     * @param findings every changed line as a finding
     * @since 0.1
     */
    public record FormatResult(String text, List<DocumentFinding> findings) {

        /** @throws NullPointerException if the text or the findings are {@code null} */
        public FormatResult {
            if (text == null || findings == null) {
                throw new NullPointerException("text and findings are required");
            }
            findings = List.copyOf(findings);
        }
    }

    /**
     * Formats one document's text and reports every changed line.
     *
     * @param text the document text
     * @param file the document, as the findings name it
     * @return the formatted text and the findings
     * @throws NullPointerException if an argument is {@code null}
     */
    public static FormatResult format(String text, String file) {
        var findings = new ArrayList<DocumentFinding>();
        if (text.isEmpty()) {
            return new FormatResult("", List.of());
        }
        addLineEndingFinding(text, file, findings);
        var input = text.replace("\r\n", "\n").replace('\r', '\n');
        var content = contentLines(input);
        if (content.isEmpty()) {
            if (!hasSingleFinalNewline(input)) {
                findings.add(new DocumentFinding(file, 1, Severity.WARNING, RULE_FINAL_NEWLINE,
                        "the file must end with exactly one newline"));
            }
            findings.sort(Comparator.comparing(DocumentFinding::line, Comparator.nullsLast(Comparator.naturalOrder()))
                    .thenComparing(DocumentFinding::rule));
            return new FormatResult("\n", List.copyOf(findings));
        }
        stripTrailingWhitespace(content, file, findings);
        replaceTabIndentation(content, file, findings);
        insertBlankLines(content, file, findings);
        var removedLine = -1;
        while (!content.isEmpty() && content.get(content.size() - 1).text().isEmpty()) {
            var removed = content.remove(content.size() - 1);
            if (removedLine == -1) {
                removedLine = removed.line();
            }
        }
        var formatted = content.isEmpty() ? "\n" : join(content) + "\n";
        if (!hasSingleFinalNewline(input) || removedLine != -1) {
            var finalLine = removedLine == -1 ? content.get(content.size() - 1).line() : removedLine;
            findings.add(new DocumentFinding(file, finalLine, Severity.WARNING,
                    RULE_FINAL_NEWLINE, "the file must end with exactly one newline"));
        }
        findings.sort(Comparator.comparing(DocumentFinding::line, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(DocumentFinding::rule));
        return new FormatResult(formatted, List.copyOf(findings));
    }

    /**
     * The {@code check} form: returns the findings without the formatted text and writes nothing.
     *
     * @param text the document text
     * @param file the document, as the findings name it
     * @return the findings outcome
     * @throws NullPointerException if an argument is {@code null}
     */
    public static DocumentVerbOutcome check(String text, String file) {
        return new Findings(format(text, file).findings());
    }

    private static void addLineEndingFinding(String text, String file, List<DocumentFinding> findings) {
        var line = 1;
        for (int index = 0; index < text.length(); index++) {
            var character = text.charAt(index);
            if (character == '\r') {
                findings.add(new DocumentFinding(file, line, Severity.WARNING, RULE_LINE_ENDING,
                        "the file uses CRLF or CR line endings"));
                return;
            }
            if (character == '\n') {
                line++;
            }
        }
    }

    private static List<Line> contentLines(String text) {
        if (text.isEmpty()) {
            return new ArrayList<>();
        }
        var raw = text.split("\n", -1);
        var end = raw.length;
        while (end > 0 && raw[end - 1].isEmpty()) {
            end--;
        }
        var lines = new ArrayList<Line>(end);
        for (int index = 0; index < end; index++) {
            lines.add(new Line(raw[index], index + 1));
        }
        return lines;
    }

    private static void stripTrailingWhitespace(List<Line> content, String file, List<DocumentFinding> findings) {
        var blocks = new BlockTracker();
        for (var line : content) {
            var text = line.text();
            var insideBefore = blocks.inside();
            var toggled = blocks.toggled(text);
            if (insideBefore && !toggled && blocks.literalOrListing()) {
                continue;
            }
            var end = text.length();
            while (end > 0 && (text.charAt(end - 1) == ' ' || text.charAt(end - 1) == '\t')) {
                end--;
            }
            if (end != text.length()) {
                findings.add(new DocumentFinding(file, line.line(), Severity.WARNING, RULE_TRAILING_WHITESPACE,
                        "the line has trailing whitespace"));
                line.replace(text.substring(0, end));
            }
        }
    }

    private static void replaceTabIndentation(List<Line> content, String file, List<DocumentFinding> findings) {
        var blocks = new BlockTracker();
        for (var line : content) {
            var toggled = blocks.toggled(line.text());
            if (!toggled && !blocks.inside()) {
                var text = line.text();
                var end = 0;
                while (end < text.length() && (text.charAt(end) == ' ' || text.charAt(end) == '\t')) {
                    end++;
                }
                var prefix = text.substring(0, end);
                if (prefix.indexOf('\t') >= 0) {
                    line.replace(prefix.replace("\t", "    ") + text.substring(end));
                    findings.add(new DocumentFinding(file, line.line(), Severity.WARNING, RULE_TAB_INDENT,
                            "the line is indented with a tab outside a literal block"));
                }
            }
        }
    }

    private static void insertBlankLines(List<Line> content, String file, List<DocumentFinding> findings) {
        var blocks = new BlockTracker();
        var compound = new CompoundBlocks();
        var expanded = new ArrayList<Line>();
        var listContext = false;
        for (int index = 0; index < content.size(); index++) {
            var current = content.get(index);
            var currentText = current.text();
            expanded.add(current);
            var toggled = blocks.toggled(currentText);
            var eligible = !toggled && !blocks.inside();
            if (eligible) {
                compound.toggled(currentText);
            }
            var continuation = false;
            if (eligible) {
                continuation = isContinuation(listContext, currentText);
                listContext = nextListContext(listContext, currentText);
            } else {
                listContext = false;
            }
            if (needsBlankLine(toggled, blocks, compound, content, index, continuation, currentText)) {
                var next = content.get(index + 1);
                expanded.add(new Line("", next.line()));
                findings.add(new DocumentFinding(file, next.line(), Severity.WARNING, RULE_BLANK_LINE,
                        "a blank line is required before a list, table or delimited block"));
            }
        }
        content.clear();
        content.addAll(expanded);
    }

    private static boolean isContinuation(boolean listContext, String currentText) {
        var stripped = currentText.strip();
        return listContext && !stripped.isEmpty() && !startsBlock(currentText) && !isBlockTitle(stripped)
                && isParagraph(currentText);
    }

    private static boolean nextListContext(boolean listContext, String currentText) {
        var stripped = currentText.strip();
        if (stripped.isEmpty()) {
            return false;
        }
        return isListItem(currentText) || listContext && isParagraph(currentText);
    }

    private static boolean needsBlankLine(boolean toggled, BlockTracker blocks, CompoundBlocks compound,
            List<Line> content, int index, boolean continuation, String currentText) {
        if (toggled || blocks.inside() || index + 1 >= content.size()) {
            return false;
        }
        var nextText = content.get(index + 1).text();
        var closingCompound = compound.inside() && compound.closes(nextText);
        return isParagraph(currentText) && startsBlock(nextText) && !closingCompound
                && !(continuation && isListItem(nextText));
    }

    private static boolean isParagraph(String line) {
        var stripped = line.strip();
        return !(stripped.isEmpty() || startsBlock(line) || isBlockTitle(stripped) || stripped.startsWith("[")
                || stripped.startsWith(":") || stripped.startsWith("//") || stripped.startsWith("=")
                || stripped.startsWith("|"));
    }

    private static boolean isBlockTitle(String stripped) {
        return stripped.length() > 1 && stripped.charAt(0) == '.' && !Character.isWhitespace(stripped.charAt(1));
    }

    private static boolean startsBlock(String line) {
        return isListItem(line) || isBlockDelimiter(line.strip());
    }

    private static boolean isBlockDelimiter(String stripped) {
        if ("--".equals(stripped)) {
            return true;
        }
        if (stripped.length() < 3) {
            return false;
        }
        var first = stripped.charAt(0);
        if (first == '`') {
            return allSame(stripped, '`', 0);
        }
        if (stripped.length() < 4) {
            return false;
        }
        if (REPEATED_DELIMITER_CHARACTERS.indexOf(first) >= 0) {
            return allSame(stripped, first, 0);
        }
        return TABLE_DELIMITER_SEPARATORS.indexOf(first) >= 0 && allSame(stripped, '=', 1);
    }

    private static boolean allSame(String text, char character, int start) {
        for (int index = start; index < text.length(); index++) {
            if (text.charAt(index) != character) {
                return false;
            }
        }
        return true;
    }

    private static boolean isListItem(String line) {
        var index = 0;
        while (index < line.length() && Character.isWhitespace(line.charAt(index))) {
            index++;
        }
        if (index >= line.length()) {
            return false;
        }
        var first = line.charAt(index);
        if (first == '*' || first == '.' || first == '-') {
            var marker = first;
            index++;
            while (marker != '-' && index < line.length() && line.charAt(index) == marker) {
                index++;
            }
            return index < line.length() && Character.isWhitespace(line.charAt(index));
        }
        if (Character.isDigit(first)) {
            index++;
            while (index < line.length() && Character.isDigit(line.charAt(index))) {
                index++;
            }
            return index + 1 < line.length() && line.charAt(index) == '.'
                    && Character.isWhitespace(line.charAt(index + 1));
        }
        return Character.isLetter(first) && index + 2 < line.length() && line.charAt(index + 1) == '.'
                && Character.isWhitespace(line.charAt(index + 2));
    }

    private static String join(List<Line> content) {
        var builder = new StringBuilder();
        for (int index = 0; index < content.size(); index++) {
            if (index > 0) {
                builder.append('\n');
            }
            builder.append(content.get(index).text());
        }
        return builder.toString();
    }

    private static boolean hasSingleFinalNewline(String text) {
        return !text.isEmpty() && text.endsWith("\n") && !text.endsWith("\n\n");
    }

    /** One mutable line paired with its 1-based line number in the input. */
    private static final class Line {

        private String text;
        private final int number;

        private Line(String text, int number) {
            this.text = text;
            this.number = number;
        }

        private String text() {
            return text;
        }

        private int line() {
            return number;
        }

        private void replace(String updated) {
            text = updated;
        }
    }

    /** Tracks the compound delimited blocks whose closing delimiter needs no preceding blank line. */
    private static final class CompoundBlocks {

        private final Deque<CompoundDelimiter> stack = new ArrayDeque<>();

        private boolean inside() {
            return !stack.isEmpty();
        }

        private boolean closes(String rawLine) {
            var top = stack.peek();
            return top != null && matches(rawLine.stripTrailing(), top);
        }

        private void toggled(String rawLine) {
            var stripped = rawLine.stripTrailing();
            var top = stack.peek();
            if (top != null && matches(stripped, top)) {
                stack.pop();
                return;
            }
            var opener = opener(stripped);
            if (opener.isPresent()) {
                stack.push(opener.get());
            }
        }

        private static boolean matches(String stripped, CompoundDelimiter delimiter) {
            return stripped.length() == delimiter.length()
                    && stripped.charAt(0) == delimiter.marker()
                    && runLength(stripped, delimiter.marker()) == stripped.length();
        }

        private static Optional<CompoundDelimiter> opener(String stripped) {
            if (stripped.isEmpty() || Character.isWhitespace(stripped.charAt(0))) {
                return Optional.empty();
            }
            if ("--".equals(stripped)) {
                return Optional.of(new CompoundDelimiter('-', 2));
            }
            var candidate = stripped.charAt(0);
            if (candidate != '=' && candidate != '*' && candidate != '_') {
                return Optional.empty();
            }
            var run = runLength(stripped, candidate);
            return run == stripped.length() && run >= 4
                    ? Optional.of(new CompoundDelimiter(candidate, run)) : Optional.empty();
        }

        private static int runLength(String text, char character) {
            var run = 0;
            while (run < text.length() && text.charAt(run) == character) {
                run++;
            }
            return run;
        }
    }

    private record CompoundDelimiter(char marker, int length) {
    }
}
