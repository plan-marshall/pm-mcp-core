/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview.asciidoc;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.finalize.LineRange;

/**
 * The sections, texts, lists and tables of one AsciiDoc document, as far as the prose detectors need them. The reader
 * goes line by line: a verbatim block holds no text, a compound block holds texts and lists of its own, except
 * that the lists in one attached to a list item are not read, and a table whose cells do not fill its rows, like a list
 * or a table of which another file holds a part, has no known size, so no statement is held against it.
 *
 * @since 0.1
 */
final class ProseStructure {

    /** The size of an enumeration that could not be counted. */
    static final int UNKNOWN = -1;

    private static final Pattern HEADING = Pattern.compile("={1,6} +\\S.*");
    private static final Pattern BULLET = Pattern.compile("(\\*{1,5}|-|\\.{1,5}|\\d{1,3}\\.|<\\.>|<\\d{1,2}>) +\\S.*");
    private static final Pattern ANCHOR = Pattern.compile("\\[\\[([^\\],]+)(?:,[^\\]]*)?\\]\\]");
    private static final Pattern COLUMN_REPEAT = Pattern.compile("(\\d{1,3})\\*.*");
    private static final Pattern NOT_IN_ID = Pattern.compile("[^\\p{L}\\p{N}_ .-]+");
    private static final Pattern ID_SEPARATOR = Pattern.compile("[_ .-]+");
    private static final Pattern DIRECTIVE = Pattern.compile("(?:include|ifdef|ifndef|ifeval|endif)::.*");
    private static final String INCLUDE = "include::";
    private static final String FENCE = "```";
    private static final String OPEN_BLOCK = "--";

    /** Where a text stands. */
    enum Place {
        /** A paragraph. */
        PROSE,
        /** The title of a block. */
        CAPTION,
        /** The heading of a section. */
        HEADING,
        /** The text of a list item or of a table cell, which is a part of an enumeration itself. */
        ITEM
    }

    /**
     * A list or a table.
     *
     * @param lines   its lines
     * @param size    the items of its first level or the rows below its header; {@link #UNKNOWN} when not countable
     * @param total   the items of all levels
     * @param members the inline code at the start of each item, for the items that begin with it
     */
    @Builder
    record Enumeration(LineRange lines, int size, int total, List<String> members) {

        /**
         * @param count a stated count
         * @return whether the count fits: the items of the first level or of all levels
         */
        boolean fits(int count) {
            return size == UNKNOWN || size == count || total == count;
        }
    }

    /**
     * A text with the enumeration it leads to.
     *
     * @param place      where it stands
     * @param prose      its sentences
     * @param introduces the list or table that follows it at once; {@code null} when none does
     */
    record Text(Place place, Prose prose, @Nullable Enumeration introduces) {
    }

    /**
     * A section without its subsections.
     *
     * @param title       its title; empty for what stands before the first heading
     * @param level       the number of equals signs of its heading; 0 before the first
     * @param ids         the anchors a link can name it by
     * @param lines       its lines
     * @param texts       its texts
     * @param enumerations its lists and tables
     * @param subsections the sections one level below it
     */
    @Builder
    record Section(String title, int level, Set<String> ids, LineRange lines, List<Text> texts,
    List<Enumeration> enumerations, int subsections) {
    }

    private final List<Section> sections;
    private final List<LineRange> blocks;
    private final Map<String, Enumeration> anchored;

    private ProseStructure(List<Section> sections, List<LineRange> blocks, Map<String, Enumeration> anchored) {
        this.sections = List.copyOf(sections);
        this.anchored = Map.copyOf(anchored);
        this.blocks = List.copyOf(blocks);
    }

    /**
     * @param text the content of a document
     * @return its structure
     */
    static ProseStructure parse(String text) {
        return new Reader(text.split("\n", -1)).read();
    }

    /** @return the sections in the order of the document */
    List<Section> sections() {
        return sections;
    }

    /**
     * @param anchor the anchor of a link, without its {@code #}
     * @return the section it names; empty when the document has none
     */
    Optional<Section> section(String anchor) {
        return sections.stream().filter(section -> section.ids().contains(anchor)).findFirst();
    }

    /**
     * @param anchor the anchor of a link, without its {@code #}
     * @return the list or table that carries the anchor itself; empty when none does
     */
    Optional<Enumeration> enumeration(String anchor) {
        return Optional.ofNullable(anchored.get(anchor));
    }

    /**
     * @param lines the lines of a hunk
     * @return the smallest list, table or delimited block that holds them, else their sections
     */
    LineRange passage(LineRange lines) {
        var block = blocks.stream()
                .filter(range -> range.first() <= lines.first() && range.last() >= lines.last())
                .min((left, right) -> Integer.compare(left.last() - left.first(), right.last() - right.first()));
        if (block.isPresent()) {
            return block.get();
        }
        var first = lines.first();
        var last = lines.last();
        for (var section : sections) {
            if (section.lines().first() <= lines.last() && section.lines().last() >= lines.first()) {
                first = Math.min(first, section.lines().first());
                last = Math.max(last, section.lines().last());
            }
        }
        return new LineRange(first, last);
    }

    /** The state of one pass over the lines. */
    private static final class Reader {

        private final String[] lines;
        private final List<Section> sections = new ArrayList<>();
        private final List<LineRange> blocks = new ArrayList<>();
        private final Map<String, Enumeration> anchored = new HashMap<>();
        private final Set<String> pendingIds = new HashSet<>();
        /** The ids of all blocks so far, which no section gets a second time. */
        private final Set<String> reserved = new HashSet<>();
        private BlockAttributes attributes = BlockAttributes.NONE;

        private String title = "";
        private int level;
        private Set<String> ids = new HashSet<>();
        private int sectionStart = 1;
        private final List<Draft> texts = new ArrayList<>();
        private final List<Enumeration> enumerations = new ArrayList<>();

        private final List<Line> paragraph = new ArrayList<>();
        private @Nullable ListDraft list;
        private boolean afterBlank;
        private boolean attached;
        /** The delimiter of the compound block that is attached to an item of the list. */
        private @Nullable String openBlock;
        /** The compound blocks that stand open, the outer ones first. */
        private final List<Compound> compounds = new ArrayList<>();
        private int index;

        private Reader(String[] lines) {
            this.lines = lines;
        }

        private ProseStructure read() {
            while (index < lines.length) {
                readLine(lines[index].stripTrailing());
                index++;
            }
            endSection(Math.max(1, lines.length));
            return new ProseStructure(withSubsections(), blocks, anchored);
        }

        private void readLine(String line) {
            if (line.isBlank()) {
                // an attached paragraph ends here, and only what a compound block holds stays attached
                attached &= paragraph.isEmpty() || openBlock != null;
                endParagraph();
                afterBlank = true;
                return;
            }
            if (isVerbatim(line) || OPEN_BLOCK.equals(line) && attributes.isVerbatim()) {
                breakListUnlessAttached();
                skipVerbatim(line);
            } else if (isTable(line)) {
                breakListUnlessAttached();
                readTable(line);
            } else if (HEADING.matcher(line).matches()) {
                startSection(line);
            } else if (DIRECTIVE.matcher(line).matches()) {
                readDirective(line);
            } else if (isCompound(line)) {
                readCompound(line);
            } else {
                readText(line);
            }
            afterBlank = false;
        }

        /** What another file or a condition adds is not known here, so a list it stands in has no known size. */
        private void readDirective(String line) {
            if (line.startsWith("endif::") && list != null) {
                // the items so far lie in the condition, and only another one behind it makes them a part of the list
                list.conditionEnded = true;
                list.last = index + 1;
            } else if (list != null) {
                list.partial = true;
                list.last = index + 1;
            } else if (line.startsWith(INCLUDE)) {
                endParagraph();
                add(new Enumeration(new LineRange(index + 1, index + 1), UNKNOWN, UNKNOWN, List.of()), index + 1);
            }
        }

        /** A block that is attached to no item ends the list, where it begins and where it ends. */
        private void readCompound(String delimiter) {
            noteCompound(delimiter);
            var isAttached = isAttachedHere();
            endParagraph();
            attributes = BlockAttributes.NONE;
            if (openBlock != null) {
                // a block inside the attached one is a part of it
                attached = !delimiter.equals(openBlock);
                openBlock = attached ? openBlock : null;
            } else if (isAttached && list != null) {
                openBlock = delimiter;
            } else {
                endList();
            }
        }

        /** Opens a block, or closes the last one of this delimiter with all that stand open in it. */
        private void noteCompound(String delimiter) {
            for (var position = compounds.size() - 1; position >= 0; position--) {
                if (compounds.get(position).delimiter().equals(delimiter)) {
                    blocks.add(new LineRange(compounds.get(position).first(), index + 1));
                    compounds.subList(position, compounds.size()).clear();
                    return;
                }
            }
            compounds.add(new Compound(delimiter, index + 1));
        }

        private void readText(String line) {
            if (line.startsWith("//")) {
                if (afterBlank && !attached) {
                    // a comment between two lists keeps them apart
                    endList();
                }
                return;
            }
            if ("+".equals(line)) {
                endParagraph();
                if (list != null) {
                    list.needsText = false;
                }
                attached = true;
                return;
            }
            if (isAttributes(line) && paragraph.isEmpty()) {
                readAttributes(line);
            } else if (isCaption(line) && paragraph.isEmpty()) {
                breakListUnlessAttached();
                texts.add(new Draft(Place.CAPTION, List.of(new Line(line.substring(1), index + 1))));
            } else if (isShownAsWritten(line)) {
                skipAsWritten(isIndented(line));
            } else {
                marker(line).ifPresentOrElse(marker -> readItem(line, marker), () -> readPlain(line));
            }
        }

        /** Whether a text begins here that states nothing: one of a verbatim style, or an indented one without any. */
        private boolean isShownAsWritten(String line) {
            if (!paragraph.isEmpty() || isNextItem(line, false)) {
                // the next item also ends a style that got no text
                return false;
            }
            return attributes.isVerbatim() || isIndented(line) && attributes.style().isEmpty()
                    && marker(line).isEmpty() && !isTextOfATerm();
        }

        private static boolean isIndented(String line) {
            return line.startsWith(" ") || line.startsWith("\t");
        }

        /** Whether the item is a term without a text so far, which takes the next one also behind a blank line. */
        private boolean isTextOfATerm() {
            return list != null && list.needsText;
        }

        /** Reads over a text to its end. Behind an item, also without a {@code +}, it is a part of the item. */
        private void skipAsWritten(boolean isIndented) {
            while (index + 1 < lines.length && !endsText(lines[index + 1].stripTrailing(), isIndented)) {
                index++;
            }
            if (list != null) {
                list.last = index + 1;
            }
            attributes = BlockAttributes.NONE;
            pendingIds.clear();
            attached = openBlock != null;
        }

        private boolean endsText(String line, boolean isIndented) {
            if (line.isBlank() || "+".equals(line) || isNextItem(line, isIndented)) {
                return true;
            }
            var isDelimiter = isVerbatim(line) || isTable(line) || isCompound(line);
            if (attributes.isWhole()) {
                // only the end of the block or of the list it stands in ends it
                return isDelimiter && (isOpen(line) || list != null && openBlock == null);
            }
            return isDelimiter || isAttributes(line);
        }

        private boolean isOpen(String delimiter) {
            return compounds.stream().anyMatch(compound -> compound.delimiter().equals(delimiter));
        }

        /** Whether the list goes on at the line. A marker that no item had yet is a part of the text. */
        private boolean isNextItem(String line, boolean isIndented) {
            // an indented text takes the items behind it with it, only a term ends it
            return list != null && openBlock == null && marker(line).filter(marker -> list.markers.contains(marker)
                    && (!isIndented || isOfTerm(marker))).isPresent();
        }

        private void readPlain(String line) {
            if (list != null && afterBlank && !attached && !list.needsText) {
                endList();
            }
            if (list != null) {
                list.last = index + 1;
                list.needsText = false;
            }
            paragraph.add(new Line(line, index + 1));
            attributes = BlockAttributes.NONE;
            if (list == null) {
                pendingIds.clear();
            }
        }

        private void readAttributes(String line) {
            breakListUnlessAttached();
            var anchor = ANCHOR.matcher(line);
            if (anchor.matches()) {
                nameNext(anchor.group(1));
                return;
            }
            attributes = attributes.and(line);
            BlockAttributes.NONE.and(line).id().ifPresent(this::nameNext);
        }

        private void nameNext(String id) {
            pendingIds.add(id);
            reserved.add(id);
        }

        private void readItem(String line, String marker) {
            endParagraph();
            if (openBlock != null) {
                // the list inside the block is no part of the one the block is attached to
                paragraph.add(new Line(line, index + 1));
                return;
            }
            if (list == null) {
                list = new ListDraft(marker, index + 1, pendingIds);
                pendingIds.clear();
            }
            list.partial |= list.conditionEnded;
            list.last = index + 1;
            list.total++;
            var isTerm = isOfTerm(marker);
            list.needsText = isTerm && line.endsWith(marker);
            list.markers.add(marker);
            // the marker is the normalized one, and the one of the line can be longer
            var text = isTerm ? line : line.strip().substring(line.strip().indexOf(' ')).strip();
            if (marker.equals(list.marker)) {
                list.size++;
                leadingCode(text).ifPresent(list.members::add);
            }
            paragraph.add(new Line(text, index + 1));
            attached = false;
            attributes = BlockAttributes.NONE;
        }

        private void endParagraph() {
            if (!paragraph.isEmpty()) {
                texts.add(new Draft(list == null ? Place.PROSE : Place.ITEM, List.copyOf(paragraph)));
                paragraph.clear();
            }
        }

        /** Whether a block at this line belongs to the item: behind the {@code +}, not behind a text attached by it. */
        private boolean isAttachedHere() {
            return openBlock != null || attached && paragraph.isEmpty();
        }

        private void breakListUnlessAttached() {
            var isAttached = isAttachedHere();
            endParagraph();
            if (list != null && isAttached) {
                list.last = index + 1;
            } else {
                endList();
            }
        }

        private void endList() {
            endParagraph();
            if (list != null) {
                var range = new LineRange(list.first, list.last);
                add(new Enumeration(range, list.partial ? UNKNOWN : list.size, list.partial ? UNKNOWN : list.total,
                        List.copyOf(list.members)), list.first, list.ids);
                list = null;
            }
            openBlock = null;
            attached = false;
        }

        /** Adds an enumeration under the anchors that stand in front of it. */
        private void add(Enumeration enumeration, int first) {
            add(enumeration, first, Set.copyOf(pendingIds));
            pendingIds.clear();
        }

        /** Adds the enumeration and names it as the one the text right before it leads to. */
        private void add(Enumeration enumeration, int first, Set<String> named) {
            enumerations.add(enumeration);
            blocks.add(enumeration.lines());
            named.forEach(id -> anchored.put(id, enumeration));
            var position = texts.size() - 1;
            while (position >= 0 && texts.get(position).lastLine() >= first) {
                // a cell of the table itself
                position--;
            }
            if (position >= 0 && leadsTo(texts.get(position), first)) {
                var draft = texts.get(position);
                draft.introduces = enumeration;
                var before = position == 0 ? null : texts.get(position - 1);
                if (draft.place == Place.CAPTION && before != null && before.place != Place.CAPTION
                        && leadsTo(before, draft.lines.getFirst().number())) {
                    before.introduces = enumeration;
                }
            }
        }

        private boolean leadsTo(Draft draft, int first) {
            return draft.place != Place.ITEM && draft.place != Place.HEADING && onlyBlankBetween(draft, first);
        }

        private boolean onlyBlankBetween(Draft draft, int first) {
            for (var number = draft.lastLine() + 1; number < first; number++) {
                var line = lines[number - 1].strip();
                if (!line.isEmpty() && !line.startsWith("[") && !line.startsWith("//")) {
                    return false;
                }
            }
            return true;
        }

        private void skipVerbatim(String delimiter) {
            var start = index;
            var end = delimiter.startsWith(FENCE) ? FENCE : delimiter;
            index++;
            while (index < lines.length && !lines[index].stripTrailing().equals(end)) {
                index++;
            }
            blocks.add(new LineRange(start + 1, Math.min(index + 1, lines.length)));
            if (!delimiter.startsWith("/")) {
                // a comment leaves what stands in front of it to the block behind it
                attributes = BlockAttributes.NONE;
                pendingIds.clear();
            }
            attached = openBlock != null;
        }

        private void readTable(String delimiter) {
            var start = index;
            var table = new TableDraft(attributes, delimiter.startsWith("|"));
            attributes = BlockAttributes.NONE;
            index++;
            while (index < lines.length && !lines[index].stripTrailing().equals(delimiter)) {
                table.add(lines[index], index + 1);
                index++;
            }
            var range = new LineRange(start + 1, Math.min(index + 1, lines.length));
            var rows = table.rows();
            table.cells.forEach(cell -> texts.add(new Draft(Place.ITEM, List.of(cell))));
            add(new Enumeration(range, rows, rows, table.members()), start + 1);
            attached = openBlock != null;
        }

        private void startSection(String line) {
            var named = new HashSet<>(pendingIds);
            pendingIds.clear();
            endSection(Math.max(1, index));
            level = line.indexOf(' ');
            title = line.substring(level).strip();
            var behind = title.lastIndexOf(" [[");
            var trailing = ANCHOR.matcher(title.substring(behind + 1));
            if (behind > 0 && trailing.matches()) {
                named.add(trailing.group(1));
                title = title.substring(0, behind).strip();
            }
            ids = new HashSet<>(named);
            var inline = title;
            while (inline.startsWith("[[") && inline.contains("]]")) {
                ids.add(inline.substring(2, inline.indexOf("]]")));
                inline = inline.substring(inline.indexOf("]]") + 2).strip();
            }
            title = inline;
            if (named.isEmpty() && (level > 1 || sections.size() > 1)) {
                // neither a section with an id of its own nor the title of the document gets a generated one
                ids.add(freeId(generatedId(title)));
            }
            sectionStart = index + 1;
            texts.add(new Draft(Place.HEADING, List.of(new Line(title, index + 1))));
        }

        private void endSection(int last) {
            endList();
            var end = Math.max(sectionStart, last);
            sections.add(new Section(title, level, Set.copyOf(ids), new LineRange(sectionStart, end),
                    texts.stream().map(Draft::text).toList(), List.copyOf(enumerations), 0));
            texts.clear();
            enumerations.clear();
            attributes = BlockAttributes.NONE;
        }

        private List<Section> withSubsections() {
            var result = new ArrayList<Section>();
            for (var position = 0; position < sections.size(); position++) {
                var section = sections.get(position);
                var below = 0;
                for (var next = position + 1; next < sections.size()
                        && sections.get(next).level() > section.level(); next++) {
                    if (sections.get(next).level() == section.level() + 1) {
                        below++;
                    }
                }
                result.add(new Section(section.title(), section.level(), section.ids(), section.lines(),
                        section.texts(), section.enumerations(), below));
            }
            return result;
        }

        private static boolean isVerbatim(String line) {
            return line.startsWith(FENCE) || line.length() >= 4 && "-.+/".indexOf(line.charAt(0)) >= 0
                    && line.chars().allMatch(character -> character == line.charAt(0));
        }

        private static boolean isCompound(String line) {
            return OPEN_BLOCK.equals(line) || line.length() >= 4 && "=*_".indexOf(line.charAt(0)) >= 0
                    && line.chars().allMatch(character -> character == line.charAt(0));
        }

        private static boolean isTable(String line) {
            return line.length() >= 4 && "|,:!".indexOf(line.charAt(0)) >= 0
                    && line.substring(1).chars().allMatch(character -> character == '=');
        }

        private static boolean isAttributes(String line) {
            return line.startsWith("[") && line.endsWith("]");
        }

        private static boolean isCaption(String line) {
            return line.length() > 1 && line.charAt(0) == '.' && line.charAt(1) != '.' && line.charAt(1) != ' ';
        }

        /** The marker of a list item; for a description list the delimiter after the term. */
        private static Optional<String> marker(String line) {
            var text = line.strip();
            if (BULLET.matcher(text).matches()) {
                var marker = text.substring(0, text.indexOf(' '));
                return Optional.of(Character.isDigit(marker.charAt(0)) ? "1." : marker)
                        .map(found -> line.startsWith(" ") ? line.substring(0, line.indexOf(text)) + found : found);
            }
            for (var delimiter : List.of("::::", ":::", "::", ";;")) {
                if (!text.startsWith(delimiter) && (text.endsWith(delimiter) || text.contains(delimiter + " "))) {
                    return Optional.of(delimiter);
                }
            }
            return Optional.empty();
        }

        /** Whether the marker is the delimiter behind a term. */
        private static boolean isOfTerm(String marker) {
            return marker.endsWith("::") || marker.endsWith(";;");
        }

        /** The id, or with the first number from 2 behind it that no section or block in front of it has. */
        private String freeId(String id) {
            var free = id;
            for (var number = 2; isTaken(free); number++) {
                free = id + "_" + number;
            }
            return free;
        }

        private boolean isTaken(String id) {
            return ids.contains(id) || reserved.contains(id)
                    || sections.stream().anyMatch(section -> section.ids().contains(id));
        }

        private static String generatedId(String title) {
            var words = NOT_IN_ID.matcher(title.toLowerCase(Locale.ROOT)).replaceAll("");
            var id = ID_SEPARATOR.matcher(words).replaceAll("_");
            var from = id.startsWith("_") ? 1 : 0;
            var to = id.endsWith("_") ? id.length() - 1 : id.length();
            return "_" + (from < to ? id.substring(from, to) : "");
        }
    }

    private static Optional<String> leadingCode(String text) {
        var start = text.startsWith("*`") ? 1 : 0;
        if (text.startsWith("`", start)) {
            var end = text.indexOf('`', start + 1);
            if (end > start + 1) {
                return Optional.of(text.substring(start + 1, end));
            }
        }
        return Optional.empty();
    }

    /**
     * One line of a text.
     *
     * @param text   its content
     * @param number its number in the document
     */
    record Line(String text, int number) {
    }

    /** A compound block that begins at a line. */
    private record Compound(String delimiter, int first) {
    }

    private static final class Draft {

        private final Place place;
        private final List<Line> lines;
        private @Nullable Enumeration introduces;

        private Draft(Place place, List<Line> lines) {
            this.place = place;
            this.lines = lines;
        }

        private int lastLine() {
            return lines.getLast().number();
        }

        private Text text() {
            return new Text(place, Prose.of(lines), introduces);
        }
    }

    private static final class ListDraft {

        private final String marker;
        private final int first;
        private final Set<String> ids;
        private final List<String> members = new ArrayList<>();
        /** The markers of its items on all levels. */
        private final Set<String> markers = new HashSet<>();
        private int last;
        private int size;
        private int total;
        private boolean partial;
        private boolean conditionEnded;
        /** Whether the last item is a term that has no text yet. */
        private boolean needsText;

        private ListDraft(String marker, int first, Set<String> ids) {
            this.marker = marker;
            this.first = first;
            this.ids = Set.copyOf(ids);
            this.last = first;
        }
    }

    /**
     * What one written cell fills.
     *
     * @param across its columns
     * @param down   its rows
     * @param name   the inline code it begins with; {@code null} without one
     */
    private record Span(int across, int down, @Nullable String name) {
    }

    /** The places of a table. A cell takes the next free one, so one over several rows moves those below it. */
    private static final class Grid {

        private final int width;
        private final BitSet taken = new BitSet();
        /** The names in the first column by their row. */
        private final Map<Integer, String> leading = new LinkedHashMap<>();
        private boolean broken;

        private Grid(List<Span> spans, int width) {
            this.width = width;
            spans.forEach(this::place);
        }

        private void place(Span span) {
            var start = taken.nextClearBit(0);
            var column = start % width;
            broken |= column + span.across() > width || !taken.get(start, start + span.across()).isEmpty();
            for (var row = 0; row < span.down(); row++) {
                taken.set(start + row * width, start + row * width + span.across());
            }
            if (column == 0 && span.name() != null) {
                leading.put(start / width, span.name());
            }
        }

        private int rows() {
            var end = taken.length();
            return broken || end == 0 || end % width != 0 || taken.cardinality() != end ? UNKNOWN : end / width;
        }
    }

    /** The cells of one table, read by their specifiers. */
    private static final class TableDraft {

        private final BlockAttributes attributes;
        private final List<Line> cells = new ArrayList<>();
        private final List<Span> spans = new ArrayList<>();
        private int firstLineCells;
        private final int columns;
        private final boolean header;
        private boolean seenContent;
        private boolean blankInFront;
        private boolean secondLineBlank;
        private boolean secondLine;
        private boolean partial;
        /** Whether the cells are written in another way than behind a line, so that none can be read. */
        private final boolean foreign;

        private TableDraft(BlockAttributes attributes, boolean isPlain) {
            this.attributes = attributes;
            this.foreign = !isPlain || !List.of("", "psv").contains(attributes.value("format"))
                    || !List.of("", "|").contains(attributes.value("separator"));
            this.header = attributes.hasOption("header");
            this.columns = declaredColumns(attributes);
        }

        private void add(String line, int number) {
            if (foreign) {
                return;
            }
            if (line.isBlank()) {
                blankInFront |= !seenContent;
                secondLineBlank |= secondLine;
                secondLine = false;
                return;
            }
            if (line.startsWith("//") && !line.startsWith("///")) {
                return;
            }
            if (DIRECTIVE.matcher(line).matches()) {
                partial = true;
                return;
            }
            splitCells(line, number);
            if (!seenContent) {
                seenContent = true;
                secondLine = true;
                firstLineCells = spans.stream().mapToInt(Span::across).sum();
            } else {
                secondLine = false;
            }
        }

        private void splitCells(String line, int number) {
            var position = nextCell(line, 0);
            if (position < 0) {
                cells.add(new Line(line, number));
                return;
            }
            var specifier = specifierBefore(line, 0, position);
            while (position >= 0) {
                var next = nextCell(line, position + 1);
                var end = next < 0 ? line.length() : next - specifierBefore(line, position + 1, next).length();
                var text = line.substring(Math.min(position + 1, end), end).strip();
                addSpans(specifier, leadingCode(text).orElse(null));
                cells.add(new Line(text, number));
                specifier = next < 0 ? "" : specifierBefore(line, position + 1, next);
                position = next;
            }
        }

        private static int nextCell(String line, int from) {
            var position = line.indexOf('|', from);
            while (position > 0 && line.charAt(position - 1) == '\\') {
                position = line.indexOf('|', position + 1);
            }
            return position;
        }

        private static String specifierBefore(String line, int from, int position) {
            var start = position;
            while (start > from && "0123456789.+*<>^aehlmsd".indexOf(line.charAt(start - 1)) >= 0) {
                start--;
            }
            var standsAlone = start == 0 || Character.isWhitespace(line.charAt(start - 1));
            return standsAlone ? line.substring(start, position) : "";
        }

        /** Reads the factor of a cell: a span over columns and rows, or the number of cells it is repeated as. */
        private void addSpans(String specifier, @Nullable String name) {
            var operator = Math.max(specifier.indexOf('+'), specifier.indexOf('*'));
            var factor = specifier.substring(0, Math.max(operator, 0));
            var dot = factor.indexOf('.');
            var across = number(dot < 0 ? factor : factor.substring(0, dot));
            if (operator > 0 && specifier.charAt(operator) == '*') {
                spans.addAll(Collections.nCopies(across, new Span(1, 1, name)));
            } else {
                spans.add(new Span(across, dot < 0 ? 1 : number(factor.substring(dot + 1)), name));
            }
        }

        private static int number(String digits) {
            return digits.isEmpty() || digits.length() > 3 || !digits.chars().allMatch(Character::isDigit) ? 1
                    : Integer.parseInt(digits);
        }

        private static int declaredColumns(BlockAttributes attributes) {
            var value = attributes.value("cols");
            if (value.isEmpty()) {
                return 0;
            }
            var plain = number(value.replace(" ", ""));
            if (plain > 1) {
                // that many equal columns
                return plain;
            }
            var columns = 0;
            for (var column : value.split("[,;]", -1)) {
                var repeat = COLUMN_REPEAT.matcher(column.strip());
                columns += repeat.matches() ? Integer.parseInt(repeat.group(1)) : 1;
            }
            return columns;
        }

        private int width() {
            return columns > 0 ? columns : firstLineCells;
        }

        private int headerRows() {
            var isImplicit = secondLineBlank && !blankInFront && firstLineCells == width()
                    && !attributes.hasOption("noheader");
            return header || isImplicit ? 1 : 0;
        }

        private Grid grid() {
            return new Grid(spans, Math.max(1, width()));
        }

        private int rows() {
            if (foreign || partial || width() == 0) {
                return UNKNOWN;
            }
            var rows = grid().rows();
            var footerRows = attributes.hasOption("footer") ? 1 : 0;
            return rows == UNKNOWN ? UNKNOWN : Math.max(0, rows - headerRows() - footerRows);
        }

        /** The names the rows of data begin with; those of every row when a header or a footer cannot be told. */
        private List<String> members() {
            var rows = rows();
            var first = rows == UNKNOWN ? 0 : headerRows();
            var end = rows == UNKNOWN ? Integer.MAX_VALUE : first + rows;
            return grid().leading.entrySet().stream()
                    .filter(entry -> entry.getKey() >= first && entry.getKey() < end).map(Map.Entry::getValue).toList();
        }
    }
}
