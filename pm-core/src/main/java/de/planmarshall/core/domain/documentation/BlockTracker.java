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
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.TreeMap;
import lombok.Builder;

/**
 * Tracks the delimited blocks of one AsciiDoc document — the listing ({@code ----}), literal ({@code ....}),
 * passthrough ({@code ++++}), comment ({@code ////}) and Markdown-style three-backtick fence blocks, the compound
 * blocks ({@code ====}, {@code ****}, {@code ____}, {@code --}) and the table blocks ({@code |===} and its separator
 * variants) — so the link checker and the formatter share one delimiter grammar (ADR core-domain/006).
 * <p>
 * A delimiter starts in column 0 and consists solely of one repeated character; an indented run of four or more
 * {@code -}, {@code .}, {@code +} or {@code /} is a literal paragraph and flips nothing, exactly three backticks open
 * a listing fence and a line of four or more backticks opens none. A literal-style block closes on a delimiter of the
 * same character and length, and its content is verbatim; the nested compound and table blocks close on the same
 * delimiter that opened them. A table's {@code separator} attribute may be quoted and multi-character or non-ASCII,
 * and it is scoped to the table block it immediately precedes; a {@code format=csv} or {@code format=dsv} table uses
 * its comma or colon separator, and a table opened by {@code ,===} or {@code :===} is a CSV or DSV table when it
 * carries no {@code format} attribute. The separator scan of a table cell line is linear in the line length (KMP).
 *
 * @since 0.1
 */
final class BlockTracker {

    private enum Kind {LITERAL_STYLE, COMPOUND, TABLE}

    private record Delimiter(char marker, int length, Kind kind) {
    }

    private record ColumnStyle(char style, int repeat) {
    }

    @Builder
    private record CellSpec(int colspan, int rowspan, int repeat, char explicitStyle) {
    }

    private record RowSpan(long end, long expireRow) {
    }

    private record Expiration(long expireRow, long start) implements Comparable<Expiration> {

        @Override
        public int compareTo(Expiration other) {
            return Long.compare(expireRow, other.expireRow);
        }
    }

    /**
     * The compact column layout of one table: compressed column runs are located by binary search over their
     * cumulative ends, spans move the position in bulk, rowspans occupy intervals with an absolute expiry row popped
     * from a priority queue, and adjacent intervals with one expiry are merged. A per-document (per-tracker-pass) work
     * budget ({@link #TABLE_WORK_BUDGET} units) shared across all tables of the pass degrades adversarial layouts to
     * default cells so total table-layout work stays bounded per pass (the formatter runs three passes).
     */
    private final class TableLayout {

        private final List<ColumnStyle> columns;
        private final long[] columnEnds;
        private final long totalColumns;
        private final NavigableMap<Long, RowSpan> occupied = new TreeMap<>();
        private final NavigableMap<Long, RowSpan> pendingSpans = new TreeMap<>();
        private final PriorityQueue<Expiration> expirations = new PriorityQueue<>();
        private long currentRow;
        private long position;

        private TableLayout(List<ColumnStyle> columns) {
            this.columns = columns;
            this.columnEnds = new long[columns.size()];
            var end = 0L;
            for (int index = 0; index < columns.size(); index++) {
                end += columns.get(index).repeat();
                columnEnds[index] = end;
            }
            this.totalColumns = Math.max(1L, end);
        }

        private boolean degraded() {
            return tableBudgetExhausted;
        }

        private boolean spend() {
            if (tableBudgetExhausted || tableWork >= TABLE_WORK_BUDGET) {
                tableBudgetExhausted = true;
                return false;
            }
            tableWork++;
            return true;
        }

        private boolean asciiDocCell(CellSpec spec) {
            if (!spend()) {
                return false;
            }
            skipOccupied();
            if (tableBudgetExhausted) {
                return false;
            }
            var style = spec.explicitStyle() == '\0' ? currentStyle() : spec.explicitStyle();
            var colspan = Math.clamp(spec.colspan(), 1L, Math.max(1L, totalColumns - position));
            if (spec.rowspan() > 1) {
                addSpan(pendingSpans, position, position + colspan, currentRow + spec.rowspan());
            }
            position += colspan;
            if (position >= totalColumns) {
                position = 0;
                finishRow();
            }
            return style == 'a';
        }

        private void skipOccupied() {
            while (true) {
                if (!spend()) {
                    return;
                }
                purgeExpired();
                if (position == 0 && coversWholeRow()) {
                    currentRow = minExpiryRow();
                    continue;
                }
                var covering = occupied.floorEntry(position);
                if (covering == null || covering.getValue().end() <= position) {
                    return;
                }
                position = covering.getValue().end();
                if (position >= totalColumns) {
                    position = 0;
                    finishRow();
                }
            }
        }

        private void purgeExpired() {
            while (!expirations.isEmpty() && expirations.peek().expireRow() <= currentRow) {
                var expired = expirations.poll();
                var span = occupied.get(expired.start());
                if (span != null && span.expireRow() <= currentRow) {
                    occupied.remove(expired.start());
                }
            }
        }

        private boolean coversWholeRow() {
            var covered = 0L;
            for (var entry : occupied.entrySet()) {
                if (!spend()) {
                    return false;
                }
                if (entry.getKey() > covered) {
                    return false;
                }
                if (entry.getValue().end() > covered) {
                    covered = entry.getValue().end();
                }
                if (covered >= totalColumns) {
                    return true;
                }
            }
            return false;
        }

        private long minExpiryRow() {
            var minimum = Long.MAX_VALUE;
            for (var span : occupied.values()) {
                if (!spend()) {
                    return minimum;
                }
                minimum = Math.min(minimum, span.expireRow());
            }
            return minimum;
        }

        private char currentStyle() {
            if (columns.isEmpty()) {
                return 'd';
            }
            var low = 0;
            var high = columnEnds.length - 1;
            while (low < high) {
                var middle = (low + high) >>> 1;
                if (columnEnds[middle] <= position) {
                    low = middle + 1;
                } else {
                    high = middle;
                }
            }
            return columns.get(low).style();
        }

        private void finishRow() {
            if (tableBudgetExhausted) {
                clearLayout();
                return;
            }
            for (var entry : pendingSpans.entrySet()) {
                if (!spend()) {
                    clearLayout();
                    return;
                }
                addSpan(occupied, entry.getKey(), entry.getValue().end(), entry.getValue().expireRow());
            }
            pendingSpans.clear();
            currentRow++;
            position = 0;
        }

        private void clearLayout() {
            occupied.clear();
            pendingSpans.clear();
            expirations.clear();
            position = 0;
        }

        private void addSpan(NavigableMap<Long, RowSpan> spans, long start, long end, long expireRow) {
            var previous = spans.floorEntry(start);
            if (previous != null && previous.getValue().end() == start
                    && previous.getValue().expireRow() == expireRow) {
                spans.remove(previous.getKey());
                start = previous.getKey();
            }
            var next = spans.ceilingEntry(start);
            while (next != null && next.getKey() == end && next.getValue().expireRow() == expireRow) {
                spans.remove(next.getKey());
                end = next.getValue().end();
                next = spans.ceilingEntry(end);
            }
            spans.put(start, new RowSpan(end, expireRow));
            if (spans == occupied) {
                expirations.add(new Expiration(expireRow, start));
            }
        }
    }

    /** Table-layout work budget shared across all tables of one {@code BlockTracker} document pass. */
    static final long TABLE_WORK_BUDGET = 100_000L;

    private static final String REPEATED_DELIMITER_CHARACTERS = "-.+/";
    private static final String COMPOUND_DELIMITER_CHARACTERS = "=*_";
    private static final String TABLE_DELIMITER_SEPARATORS = "|,:!";
    private static final String CELL_STYLE_LETTERS = "adehlmrsv";
    private static final String TABLE_SEPARATOR_ATTRIBUTE = "separator=";
    private static final String TABLE_FORMAT_ATTRIBUTE = "format=";
    private static final String TABLE_COLS_ATTRIBUTE = "cols=";
    private static final char FORMAT_NONE = '\0';
    private static final char FORMAT_CSV = 'C';
    private static final char FORMAT_DSV = 'D';
    private static final char FORMAT_OTHER = 'P';

    private final Deque<Delimiter> stack = new ArrayDeque<>();
    private final Deque<Boolean> tableCellAsciiDoc = new ArrayDeque<>();
    private final Deque<Boolean> tableCsv = new ArrayDeque<>();
    private final Deque<Separator> tableCellSeparators = new ArrayDeque<>();
    private final Deque<TableLayout> tableLayouts = new ArrayDeque<>();
    private final Map<String, Separator> separators = new HashMap<>();
    private String pendingTableSeparator = "";
    private char pendingTableFormat = FORMAT_NONE;
    private List<ColumnStyle> pendingTableColumns = List.of();
    private boolean tableCellStyleConflict;
    private long tableWork;
    private boolean tableBudgetExhausted;

    /** One table separator with its KMP failure table, so every line is scanned once. */
    private record Separator(String value, int[] failure) {

        @Override
        public boolean equals(Object other) {
            return other instanceof Separator(String otherValue, int[] otherFailure)
                    && value.equals(otherValue) && Arrays.equals(failure, otherFailure);
        }

        @Override
        public int hashCode() {
            return 31 * value.hashCode() + Arrays.hashCode(failure);
        }

        @Override
        public String toString() {
            return "Separator[value=" + value + ", failure=" + Arrays.toString(failure) + "]";
        }

        static Separator of(String value) {
            return new Separator(value, failureTable(value));
        }

        private static int[] failureTable(String value) {
            var failure = new int[value.length()];
            var matched = 0;
            for (int index = 1; index < value.length(); index++) {
                while (matched > 0 && value.charAt(matched) != value.charAt(index)) {
                    matched = failure[matched - 1];
                }
                if (value.charAt(matched) == value.charAt(index)) {
                    matched++;
                }
                failure[index] = matched;
            }
            return failure;
        }

        int indexOf(String text) {
            return indexOf(text, 0);
        }

        int indexOf(String text, int from) {
            if (value.isEmpty()) {
                return -1;
            }
            var matched = 0;
            for (int index = from; index < text.length(); index++) {
                while (matched > 0 && text.charAt(index) != value.charAt(matched)) {
                    matched = failure[matched - 1];
                }
                if (text.charAt(index) == value.charAt(matched)) {
                    matched++;
                }
                if (matched == value.length()) {
                    return index - value.length() + 1;
                }
            }
            return -1;
        }
    }

    /** @return whether the scan is inside a literal-style block whose content is not rendered text */
    boolean inside() {
        return !stack.isEmpty() && stack.peek().kind() == Kind.LITERAL_STYLE;
    }

    /** @return whether the scan is inside a comment block whose content is no rendered macro text */
    boolean commentBlock() {
        return inside() && stack.peek().marker() == '/';
    }

    /** @return whether the scan is inside a three-backtick listing fence */
    boolean backtickFence() {
        return inside() && stack.peek().marker() == '`';
    }

    /**
     * @return whether the scan is inside a literal, listing, passthrough or backtick-fence block whose content stays
     *         verbatim
     */
    boolean verbatim() {
        return inside() && stack.peek().marker() != '/';
    }

    /** @return whether the scan is inside a compound block */
    boolean insideCompound() {
        return !stack.isEmpty() && stack.peek().kind() == Kind.COMPOUND;
    }

    /** @return whether the scan is inside a table block */
    boolean insideTable() {
        return !stack.isEmpty() && stack.peek().kind() == Kind.TABLE;
    }

    /** @return whether the innermost table is a CSV or DSV table whose lines are cell rows */
    boolean csvTable() {
        return insideTable() && Boolean.TRUE.equals(tableCsv.peek());
    }

    /** @return the active table cell separator, or the empty string when the scan is outside a table */
    String tableSeparator() {
        return insideTable() ? tableCellSeparators.peek().value() : "";
    }

    /** @return whether the innermost table cell's content is AsciiDoc ({@code a} style) */
    boolean asciiDocTableCell() {
        return insideTable() && Boolean.TRUE.equals(tableCellAsciiDoc.peek());
    }

    /** @return the table-layout work units spent so far across all tables in this tracker pass */
    long tableWorkSpent() {
        return tableWork;
    }

    /**
     * @return whether the last scanned table line held a repeated cell whose copies have different styles; resets the
     *         marker
     */
    boolean takeTableCellStyleConflict() {
        var conflict = tableCellStyleConflict;
        tableCellStyleConflict = false;
        return conflict;
    }

    /**
     * @param stripped one stripped line
     * @return whether the line is a table cell line of the active table
     */
    boolean isTableCellLine(String stripped) {
        if (!insideTable()) {
            return false;
        }
        var separator = tableCellSeparators.peek();
        if (separator.value().isEmpty()) {
            return false;
        }
        if (Boolean.TRUE.equals(tableCsv.peek())) {
            return !stripped.isEmpty();
        }
        var separatorIndex = separator.indexOf(stripped);
        return separatorIndex >= 0 && cellStyle(stripped.substring(0, separatorIndex)) != '\0';
    }

    /**
     * @param stripped one stripped line
     * @return whether the line is a block title ({@code .Title}, no whitespace after the dot)
     */
    static boolean isBlockTitle(String stripped) {
        return stripped.length() > 1 && stripped.charAt(0) == '.' && !Character.isWhitespace(stripped.charAt(1));
    }

    /**
     * @param stripped one stripped line
     * @return whether the line is a bracketed block attribute list
     */
    static boolean isAttributeList(String stripped) {
        return stripped.startsWith("[") && stripped.endsWith("]");
    }

    /**
     * @param stripped one stripped line
     * @return whether the line is block metadata the three readers share: a block title or an attribute list
     */
    static boolean isBlockMetadata(String stripped) {
        return isAttributeList(stripped) || isBlockTitle(stripped);
    }

    /**
     * @param rawLine one line as written, without its line terminator
     * @return whether the line is the closing delimiter of the innermost open block
     */
    boolean closes(String rawLine) {
        var top = stack.peek();
        return top != null && matches(top, rawLine.stripTrailing());
    }

    /**
     * Consumes one raw line and reports whether it toggled a block boundary.
     *
     * @param rawLine the line as written, without its line terminator
     * @return {@code true} when the line opened or closed a block
     */
    boolean toggled(String rawLine) {
        var stripped = rawLine.stripTrailing();
        var top = stack.peek();
        if (top != null && top.kind() == Kind.LITERAL_STYLE) {
            return closeLiteralIfMatching(top, stripped);
        }
        if (top != null && top.kind() == Kind.TABLE) {
            updateTableCellStyle(stripped);
        }
        if (top != null && matches(top, stripped)) {
            popBlock();
            clearPendingTableAttribute();
            return true;
        }
        if (readTableAttribute(stripped)) {
            return false;
        }
        var delimiter = delimiter(rawLine);
        if (delimiter.isEmpty()) {
            if (!keepsPendingTableAttribute(stripped)) {
                clearPendingTableAttribute();
            }
            return false;
        }
        return openBlock(delimiter.get(), top);
    }

    private boolean closeLiteralIfMatching(Delimiter top, String stripped) {
        if (!matches(top, stripped)) {
            return false;
        }
        popBlock();
        return true;
    }

    private boolean readTableAttribute(String stripped) {
        var separator = tableSeparatorAttribute(stripped);
        var format = tableFormatAttribute(stripped);
        var columns = tableColumnsAttribute(stripped);
        if (!separator.isEmpty()) {
            pendingTableSeparator = separator;
        }
        if (format != FORMAT_NONE) {
            pendingTableFormat = format;
        }
        if (!columns.isEmpty()) {
            pendingTableColumns = columns;
        }
        return !separator.isEmpty() || format != FORMAT_NONE || !columns.isEmpty();
    }

    private boolean openBlock(Delimiter opener, Delimiter top) {
        if (isNestedTableOutsideAsciiDocCell(opener, top)) {
            clearPendingTableAttribute();
            return false;
        }
        var cellSeparator = opener.kind() == Kind.TABLE ? tableSeparatorFor(opener) : "";
        var csv = opener.kind() == Kind.TABLE && isCsvOrDsvTable(opener);
        pushBlock(opener, cellSeparator, csv, pendingTableColumns);
        clearPendingTableAttribute();
        return true;
    }

    private boolean isCsvOrDsvTable(Delimiter opener) {
        if (isCsvFormat(pendingTableFormat)) {
            return true;
        }
        return pendingTableFormat == FORMAT_NONE && (opener.marker() == ',' || opener.marker() == ':');
    }

    private void clearPendingTableAttribute() {
        pendingTableSeparator = "";
        pendingTableFormat = FORMAT_NONE;
        pendingTableColumns = List.of();
    }

    private static boolean keepsPendingTableAttribute(String stripped) {
        return stripped.isEmpty() || isBlockMetadata(stripped) || stripped.startsWith("//")
                || isAttributeEntry(stripped);
    }

    /**
     * @param stripped one stripped line
     * @return whether the line is an attribute entry such as {@code :foo: bar} or {@code :!foo:}
     */
    static boolean isAttributeEntry(String stripped) {
        if (!stripped.startsWith(":")) {
            return false;
        }
        var second = stripped.indexOf(':', 1);
        if (second <= 1) {
            return false;
        }
        var name = stripped.substring(1, second);
        if (name.startsWith("!")) {
            name = name.substring(1);
        }
        if (name.endsWith("!")) {
            name = name.substring(0, name.length() - 1);
        }
        if (name.isEmpty()) {
            return false;
        }
        var first = name.charAt(0);
        if (!(Character.isLetterOrDigit(first) || first == '_')) {
            return false;
        }
        for (int index = 1; index < name.length(); index++) {
            var character = name.charAt(index);
            if (!(Character.isLetterOrDigit(character) || character == '_' || character == '.'
                    || character == '-')) {
                return false;
            }
        }
        return true;
    }

    private boolean isNestedTableOutsideAsciiDocCell(Delimiter opener, Delimiter top) {
        return opener.kind() == Kind.TABLE && top != null && top.kind() == Kind.TABLE
                && !Boolean.TRUE.equals(tableCellAsciiDoc.peek());
    }

    private String tableSeparatorFor(Delimiter opener) {
        if (!pendingTableSeparator.isEmpty()) {
            return pendingTableSeparator;
        }
        if (pendingTableFormat == FORMAT_CSV) {
            return ",";
        }
        if (pendingTableFormat == FORMAT_DSV) {
            return ":";
        }
        return String.valueOf(opener.marker());
    }

    private static boolean isCsvFormat(char format) {
        return format == FORMAT_CSV || format == FORMAT_DSV;
    }

    private void pushBlock(Delimiter delimiter, String cellSeparator, boolean csv, List<ColumnStyle> columns) {
        stack.push(delimiter);
        if (delimiter.kind() == Kind.TABLE) {
            tableCellAsciiDoc.push(false);
            tableCsv.push(csv);
            tableCellSeparators.push(separators.computeIfAbsent(cellSeparator, Separator::of));
            tableLayouts.push(new TableLayout(columns));
        }
    }

    private void popBlock() {
        var popped = stack.pop();
        if (popped.kind() == Kind.TABLE) {
            tableCellAsciiDoc.pop();
            tableCsv.pop();
            tableCellSeparators.pop();
            tableLayouts.pop();
        }
    }

    private void updateTableCellStyle(String stripped) {
        if (csvTable()) {
            return;
        }
        var separator = tableCellSeparators.peek();
        if (separator.value().isEmpty()) {
            return;
        }
        var layout = tableLayouts.peek();
        var start = 0;
        var scanPosition = 0;
        var trailingBackslashes = 0;
        var separatorIndex = separator.indexOf(stripped, start);
        while (separatorIndex >= 0) {
            if (separatorIndex > scanPosition) {
                var run = trailingBackslashes;
                for (int index = scanPosition; index < separatorIndex; index++) {
                    run = stripped.charAt(index) == '\\' ? run + 1 : 0;
                }
                trailingBackslashes = run;
                scanPosition = separatorIndex;
            }
            if (trailingBackslashes % 2 == 0) {
                var tokenStart = cellTokenStart(stripped, separatorIndex, separator);
                var spec = cellSpec(stripped.substring(tokenStart, separatorIndex));
                tableCellAsciiDoc.pop();
                tableCellAsciiDoc.push(applyCellStyle(layout, spec));
            }
            start = separatorIndex + separator.value().length();
            separatorIndex = separator.indexOf(stripped, start);
        }
    }

    private static int cellTokenStart(String stripped, int separatorIndex, Separator separator) {
        var tokenStart = separatorIndex;
        while (tokenStart > 0 && !Character.isWhitespace(stripped.charAt(tokenStart - 1))
                && stripped.charAt(tokenStart - 1) != separator.value().charAt(0)) {
            tokenStart--;
        }
        return tokenStart;
    }

    private boolean applyCellStyle(TableLayout layout, CellSpec spec) {
        var asciiDoc = false;
        var firstCopyAsciiDoc = false;
        var mixedStyles = false;
        for (int copy = 0; copy < spec.repeat() && !layout.degraded(); copy++) {
            asciiDoc = layout.asciiDocCell(spec);
            if (copy == 0) {
                firstCopyAsciiDoc = asciiDoc;
            } else if (asciiDoc != firstCopyAsciiDoc) {
                mixedStyles = true;
            }
        }
        if (layout.degraded()) {
            return false;
        }
        if (mixedStyles) {
            tableCellStyleConflict = true;
        }
        return asciiDoc;
    }

    private static CellSpec cellSpec(String token) {
        var colspan = 1;
        var rowspan = 1;
        var repeat = 1;
        var star = token.indexOf('*');
        if (star > 0) {
            repeat = positiveInt(token.substring(0, star), 1);
        } else {
            var plus = token.indexOf('+');
            if (plus > 0) {
                var span = token.substring(0, plus);
                var dot = span.indexOf('.');
                if (dot >= 0) {
                    colspan = positiveInt(span.substring(0, dot), 1);
                    rowspan = positiveInt(span.substring(dot + 1), 1);
                } else {
                    colspan = positiveInt(span, 1);
                }
            }
        }
        return new CellSpec(colspan, rowspan, repeat, explicitCellStyle(token));
    }

    private static int positiveInt(String text, int fallback) {
        try {
            return Math.clamp(Integer.parseInt(text.strip()), 1, 1_000_000);
        } catch (NumberFormatException _) {
            return fallback;
        }
    }

    /** @return the explicit style letter of a cell specifier token, or {@code 0} when none is present */
    private static char explicitCellStyle(String token) {
        if (token.isEmpty()) {
            return '\0';
        }
        var style = '\0';
        for (int index = 0; index < token.length(); index++) {
            var character = token.charAt(index);
            if (isCellPunctuation(character)) {
                continue;
            }
            if (style != '\0' || CELL_STYLE_LETTERS.indexOf(character) < 0) {
                return '\0';
            }
            style = character;
        }
        return style;
    }

    /** @return the cell style letter, {@code 'd'} for a default cell, or {@code 0} when the prefix is no specifier */
    private static char cellStyle(String prefix) {
        var style = '\0';
        for (int index = 0; index < prefix.length(); index++) {
            var character = prefix.charAt(index);
            if (isCellPunctuation(character)) {
                continue;
            }
            if (style != '\0' || CELL_STYLE_LETTERS.indexOf(character) < 0) {
                return 0;
            }
            style = character;
        }
        return style == '\0' ? 'd' : style;
    }

    private static boolean isCellPunctuation(char character) {
        return Character.isDigit(character) || character == '.' || character == '+' || character == '*'
                || character == '<' || character == '>' || character == '^';
    }

    private static String tableSeparatorAttribute(String stripped) {
        return attributeValue(stripped, TABLE_SEPARATOR_ATTRIBUTE);
    }

    private static List<ColumnStyle> tableColumnsAttribute(String stripped) {
        var value = attributeValue(stripped, TABLE_COLS_ATTRIBUTE);
        if (value.isBlank()) {
            return List.of();
        }
        var styles = new ArrayList<ColumnStyle>();
        for (var entry : value.split(",", -1)) {
            var token = entry.strip();
            var repeat = 1;
            var expression = token;
            var star = token.indexOf('*');
            if (star > 0) {
                try {
                    repeat = Math.max(1, Integer.parseInt(token.substring(0, star).strip()));
                } catch (NumberFormatException _) {
                    repeat = 1;
                }
                expression = token.substring(star + 1).strip();
            }
            var style = 'd';
            for (int index = 0; index < expression.length(); index++) {
                var character = expression.charAt(index);
                if (CELL_STYLE_LETTERS.indexOf(character) >= 0) {
                    style = character;
                    break;
                }
            }
            styles.add(new ColumnStyle(style, repeat));
        }
        return List.copyOf(styles);
    }

    private static char tableFormatAttribute(String stripped) {
        var value = attributeValue(stripped, TABLE_FORMAT_ATTRIBUTE).toLowerCase(Locale.ROOT);
        if (value.isEmpty()) {
            return FORMAT_NONE;
        }
        if ("csv".equals(value)) {
            return FORMAT_CSV;
        }
        if ("dsv".equals(value)) {
            return FORMAT_DSV;
        }
        return FORMAT_OTHER;
    }

    private static String attributeValue(String stripped, String attribute) {
        if (!stripped.startsWith("[") || !stripped.endsWith("]")) {
            return "";
        }
        var valueIndex = attributeValueStart(stripped, attribute);
        if (valueIndex < 0 || valueIndex >= stripped.length() - 1) {
            return "";
        }
        var first = stripped.charAt(valueIndex);
        if (first == '"' || first == '\'') {
            var end = stripped.indexOf(first, valueIndex + 1);
            return end < 0 ? "" : stripped.substring(valueIndex + 1, end);
        }
        var end = valueIndex;
        while (end < stripped.length() - 1 && stripped.charAt(end) != ','
                && !Character.isWhitespace(stripped.charAt(end))) {
            end++;
        }
        return stripped.substring(valueIndex, end).strip();
    }

    private static int attributeValueStart(String stripped, String attribute) {
        var limit = stripped.length() - 1;
        var index = 1;
        var found = -1;
        while (index < limit) {
            index = skipAttributeSeparators(stripped, index, limit);
            if (index >= limit) {
                break;
            }
            if (stripped.startsWith(attribute, index)) {
                found = index + attribute.length();
            }
            var next = skipAttribute(stripped, index, limit);
            index = next == index ? index + 1 : next;
        }
        return found;
    }

    private static int skipAttributeSeparators(String text, int index, int limit) {
        while (index < limit && (Character.isWhitespace(text.charAt(index)) || text.charAt(index) == ',')) {
            index++;
        }
        return index;
    }

    private static int skipAttribute(String text, int index, int limit) {
        var quote = '\0';
        while (index < limit) {
            var character = text.charAt(index);
            if (quote != '\0') {
                if (character == quote) {
                    quote = '\0';
                }
            } else if (character == '"' || character == '\'') {
                quote = character;
            } else if (character == ',') {
                break;
            }
            index++;
        }
        return index;
    }

    /**
     * @param rawLine one line as written, without its line terminator
     * @return whether the line is a block delimiter of the shared grammar
     */
    static boolean isDelimiter(String rawLine) {
        return delimiter(rawLine).isPresent();
    }

    private static Optional<Delimiter> delimiter(String rawLine) {
        var stripped = rawLine.stripTrailing();
        if (stripped.isEmpty() || Character.isWhitespace(stripped.charAt(0))) {
            return Optional.empty();
        }
        if ("--".equals(stripped)) {
            return Optional.of(new Delimiter('-', 2, Kind.COMPOUND));
        }
        var candidate = stripped.charAt(0);
        var run = runLength(stripped, candidate);
        if (candidate == '`') {
            return backtickFence(stripped, run);
        }
        if (COMPOUND_DELIMITER_CHARACTERS.indexOf(candidate) >= 0) {
            return compoundDelimiter(stripped, candidate, run);
        }
        if (TABLE_DELIMITER_SEPARATORS.indexOf(candidate) >= 0) {
            return tableDelimiter(stripped, candidate);
        }
        if (REPEATED_DELIMITER_CHARACTERS.indexOf(candidate) >= 0) {
            return literalStyleDelimiter(stripped, candidate, run);
        }
        return Optional.empty();
    }

    private static Optional<Delimiter> backtickFence(String stripped, int run) {
        return run == 3 && stripped.indexOf('`', run) < 0
                ? Optional.of(new Delimiter('`', 3, Kind.LITERAL_STYLE)) : Optional.empty();
    }

    private static Optional<Delimiter> compoundDelimiter(String stripped, char marker, int run) {
        return run == stripped.length() && run >= 4
                ? Optional.of(new Delimiter(marker, run, Kind.COMPOUND)) : Optional.empty();
    }

    private static Optional<Delimiter> tableDelimiter(String stripped, char marker) {
        return stripped.length() >= 4 && allSame(stripped, '=', 1)
                ? Optional.of(new Delimiter(marker, stripped.length(), Kind.TABLE)) : Optional.empty();
    }

    private static Optional<Delimiter> literalStyleDelimiter(String stripped, char marker, int run) {
        return run == stripped.length() && run >= 4
                ? Optional.of(new Delimiter(marker, run, Kind.LITERAL_STYLE)) : Optional.empty();
    }

    private static boolean matches(Delimiter delimiter, String stripped) {
        if (stripped.length() != delimiter.length()) {
            return false;
        }
        if (delimiter.kind() == Kind.TABLE) {
            return stripped.charAt(0) == delimiter.marker() && allSame(stripped, '=', 1);
        }
        return allSame(stripped, delimiter.marker(), 0);
    }

    private static boolean allSame(String text, char character, int start) {
        for (int index = start; index < text.length(); index++) {
            if (text.charAt(index) != character) {
                return false;
            }
        }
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
