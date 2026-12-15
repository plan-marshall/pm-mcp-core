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
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.domain.documentation.DocumentFinding.Severity;
import de.planmarshall.core.domain.documentation.DocumentVerbOutcome.Findings;

/**
 * The compiled, pure {@code asciidoc.format} house-rule formatter (Domain Extensions § Documentation Domain Verbs): a
 * closed list of four rules — no trailing whitespace ({@code format.trailing-whitespace}), exactly one newline at the
 * end of a file ({@code format.final-newline}), a blank line between a paragraph and a following list, table or
 * delimited block ({@code format.blank-line}), and no tab indentation outside literal blocks
 * ({@code format.tab-indent}). Every changed line is a finding with its {@code format.<rule>} key; the formatter
 * writes no file and the {@code check} form returns the findings without the formatted text.
 *
 * @since 0.1
 */
@UtilityClass
public final class AsciidocFormatter {

    static final String RULE_TRAILING_WHITESPACE = "format.trailing-whitespace";
    static final String RULE_FINAL_NEWLINE = "format.final-newline";
    static final String RULE_BLANK_LINE = "format.blank-line";
    static final String RULE_TAB_INDENT = "format.tab-indent";

    private static final Pattern DELIMITED_BLOCK = Pattern.compile("^([-./+=!])\\1{3,}$");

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
        var content = contentLines(text);
        if (content.isEmpty()) {
            return new FormatResult("", List.of());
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
        var formatted = content.isEmpty() ? "" : join(content) + "\n";
        if (!hasSingleFinalNewline(text) || removedLine != -1) {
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
        for (var line : content) {
            var text = line.text();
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
        var blocks = new LiteralBlocks();
        for (var line : content) {
            var toggled = blocks.toggled(line.text().strip());
            if (!toggled && !blocks.inside() && line.text().startsWith("\t")) {
                var text = line.text();
                var index = 0;
                while (index < text.length() && text.charAt(index) == '\t') {
                    index++;
                }
                line.replace("    ".repeat(index) + text.substring(index));
                findings.add(new DocumentFinding(file, line.line(), Severity.WARNING, RULE_TAB_INDENT,
                        "the line is indented with a tab outside a literal block"));
            }
        }
    }

    private static void insertBlankLines(List<Line> content, String file, List<DocumentFinding> findings) {
        var blocks = new LiteralBlocks();
        var expanded = new ArrayList<Line>();
        for (int index = 0; index < content.size(); index++) {
            var current = content.get(index);
            expanded.add(current);
            var toggled = blocks.toggled(current.text().strip());
            if (!toggled && !blocks.inside() && index + 1 < content.size()
                    && isParagraph(current.text()) && startsBlock(content.get(index + 1).text())) {
                var next = content.get(index + 1);
                expanded.add(new Line("", next.line()));
                findings.add(new DocumentFinding(file, next.line(), Severity.WARNING, RULE_BLANK_LINE,
                        "a blank line is required before a list, table or delimited block"));
            }
        }
        content.clear();
        content.addAll(expanded);
    }

    private static boolean isParagraph(String line) {
        var stripped = line.strip();
        return !(stripped.isEmpty() || startsBlock(line) || stripped.startsWith("[") || stripped.startsWith(":")
                || stripped.startsWith("//") || stripped.startsWith("=") || stripped.startsWith("|"));
    }

    private static boolean startsBlock(String line) {
        var stripped = line.strip();
        return isListItem(line) || stripped.startsWith("|===")
                || !stripped.isEmpty() && DELIMITED_BLOCK.matcher(stripped).matches();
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
        if (first == '*' || first == '-' || first == '.') {
            return index + 1 < line.length() && Character.isWhitespace(line.charAt(index + 1));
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

    /** Tracks whether the scan is inside a delimited literal-style block whose content tabs are kept. */
    private static final class LiteralBlocks {

        private char marker;
        private int length;
        private boolean open;

        private boolean inside() {
            return open;
        }

        private boolean toggled(String stripped) {
            if (open) {
                if (!stripped.isEmpty() && stripped.charAt(0) == marker
                        && runLength(stripped, marker) == stripped.length() && stripped.length() >= length) {
                    open = false;
                    marker = 0;
                    length = 0;
                    return true;
                }
                return false;
            }
            if (stripped.isEmpty()) {
                return false;
            }
            var candidate = stripped.charAt(0);
            var run = runLength(stripped, candidate);
            if (run != stripped.length() || run < 4
                    || candidate != '-' && candidate != '.' && candidate != '+' && candidate != '/') {
                return false;
            }
            marker = candidate;
            length = run;
            open = true;
            return true;
        }

        private static int runLength(String text, char character) {
            var run = 0;
            while (run < text.length() && text.charAt(run) == character) {
                run++;
            }
            return run;
        }
    }
}
