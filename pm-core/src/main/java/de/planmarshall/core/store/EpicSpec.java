/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.text.HiddenCharacters;

/**
 * Reads and writes the staged plan sections of an epic's {@code spec.md} by anchor and parses each staged section's
 * claim section (Model Work § Server-Derived Landing Facts, item 2).
 * <p>
 * A staged plan section is introduced by a level-two ATX heading naming its anchor, {@code ## <anchor>}, whose anchor
 * takes the grammar of the Identifier Registry ({@value #ANCHOR_PATTERN}) and is unique within the file. The section
 * body runs until the next level-one or level-two heading; its subsections are level three and deeper. The claim
 * section is the exact-case heading {@code Claim Labels} followed by a bullet list whose top-level items are the claims:
 * a missing heading is {@code absent}, a heading with no content is {@code empty}, a table or prose, or a heading that
 * matches only case-insensitively, is {@code unreadable}, and at least one top-level claim bullet is {@code parsed}.
 * The deliverables under the {@code Deliverables} heading are the numbered items; more than
 * {@value #MAX_DELIVERABLES} is the {@code section_too_large} refusal.
 * <p>
 * The writer renders the sections deterministically and replaces the file by an atomic rename. Every anchor and text is
 * checked against the hidden-character table before one byte is written.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicSpec {

    /** The grammar of a section anchor, the Identifier Registry's pattern. */
    public static final String ANCHOR_PATTERN = "^[a-z0-9][a-z0-9_-]{0,127}$";

    /** The compiled grammar of a section anchor. */
    public static final Pattern ANCHOR = Pattern.compile(ANCHOR_PATTERN);

    /** The greatest number of deliverables a staged section may hold. */
    public static final int MAX_DELIVERABLES = 6;

    /** The greatest length of one staged section. */
    public static final int MAX_SECTION_LENGTH = 65536;

    private static final String HIDDEN_CHARACTERS = "hidden_characters";
    private static final String SPEC_FILE = "specFile";
    private static final String SECTION_TEXT = "sectionText";

    @SuppressWarnings("java:S8786") // the heading grammar is anchored and bounded; the fixtures pin its behaviour
    private static final Pattern SECTION_HEADING = Pattern.compile("^ {0,3}##[ \\t]+(.+?)(?:[ \\t]+#+)?[ \\t]*$");
    private static final Pattern SECTION_TERMINATOR = Pattern.compile("^ {0,3}#{1,2}(?:[ \\t].*)?$");
    private static final Pattern ANY_HEADING = Pattern.compile("^ {0,3}(#{1,6})(?:[ \\t].*)?$");
    private static final Pattern CLAIM_HEADING = Pattern.compile(
            "^ {0,3}#{1,6}[ \\t]+Claim Labels(?:[ \\t]+#+)?[ \\t]*$");
    private static final Pattern CLAIM_HEADING_CASE_INSENSITIVE = Pattern.compile(
            "^ {0,3}#{1,6}[ \\t]+Claim Labels(?:[ \\t]+#+)?[ \\t]*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern DELIVERABLES_HEADING = Pattern.compile(
            "^ {0,3}#{1,6}[ \\t]+Deliverables(?:[ \\t]+#+)?[ \\t]*$");
    @SuppressWarnings({"java:S8786", "java:S6353"}) // the bullet grammar is the stated grammar; the fixtures pin it
    private static final Pattern TOP_LEVEL_BULLET = Pattern.compile("^-[ \\t]+(.*)$");
    @SuppressWarnings({"java:S8786", "java:S6353"}) // the numbered-item grammar is the stated grammar; the fixtures pin it
    private static final Pattern NUMBERED_ITEM = Pattern.compile("^ {0,3}[0-9]+[.)][ \\t]+.*$");
    @SuppressWarnings("java:S8786") // the fence delimiter is a bounded line scan; the fixtures pin its behaviour
    private static final Pattern FENCE = Pattern.compile("^ {0,3}(`{3,}|~{3,})(.*)$");

    /**
     * The parse state of a staged section's claim section (Model Work § Server-Derived Landing Facts, item 2).
     *
     * @since 0.1
     */
    public enum ClaimSectionState {
        /** No claim section heading exists. */
        ABSENT("absent"),
        /** The claim section exists and holds no content. */
        EMPTY("empty"),
        /** The claim section holds prose or a table, or its heading matches only case-insensitively. */
        UNREADABLE("unreadable"),
        /** The claim section holds at least one top-level claim bullet. */
        PARSED("parsed");

        private final String wireName;

        ClaimSectionState(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the state in the specification */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * @param anchor an anchor
     * @return whether the anchor matches the Identifier Registry's grammar
     */
    public static boolean isAnchor(String anchor) {
        return ANCHOR.matcher(anchor).matches();
    }

    /**
     * Reads the sections of a {@code spec.md}. An absent file holds no sections.
     *
     * @param specFile the specification file
     * @return the sections by anchor, in document order
     * @throws IllegalArgumentException if a heading anchor is outside its grammar or appears twice
     * @throws UncheckedIOException     if the file cannot be read
     */
    public static Map<String, String> read(Path specFile) {
        Objects.requireNonNull(specFile, SPEC_FILE);
        var content = StoreSnapshot.read(specFile).content();
        if (content.isEmpty()) {
            return Map.of();
        }
        try {
            var text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content.get())).toString();
            return parse(text);
        } catch (CharacterCodingException e) {
            throw new UncheckedIOException("Epic specification cannot be read: " + specFile, e);
        }
    }

    /**
     * Parses the sections of a specification text.
     *
     * @param markdown the document text
     * @return the sections by anchor, in document order
     * @throws IllegalArgumentException if an anchor is invalid, a heading names no anchor, or an anchor appears twice
     */
    @SuppressWarnings("java:S3776") // the anchor-span scan is one pass over the document, by design
    public static Map<String, String> parse(String markdown) {
        Objects.requireNonNull(markdown, "markdown");
        var lines = splitLines(markdown);
        var fenced = fencedMask(lines);
        var sections = new LinkedHashMap<String, String>();
        var index = 0;
        while (index < lines.length) {
            if (!fenced.get(index) && SECTION_HEADING.matcher(lines[index]).matches()) {
                var matcher = SECTION_HEADING.matcher(lines[index]);
                matcher.matches();
                var anchor = matcher.group(1).trim();
                if (!isAnchor(anchor)) {
                    throw new IllegalArgumentException("'%s' is not a section anchor".formatted(anchor));
                }
                var bodyStart = index + 1;
                var bodyEnd = bodyStart;
                while (bodyEnd < lines.length
                        && (fenced.get(bodyEnd) || !SECTION_TERMINATOR.matcher(lines[bodyEnd]).matches())) {
                    bodyEnd++;
                }
                if (sections.containsKey(anchor)) {
                    throw new IllegalArgumentException("duplicate section anchor: " + anchor);
                }
                sections.put(anchor, body(lines, fenced, bodyStart, bodyEnd));
                index = bodyEnd;
            } else {
                index++;
            }
        }
        return Collections.unmodifiableMap(sections);
    }

    private static String body(String[] lines, BitSet fenced, int start, int end) {
        var from = start;
        if (from < end && !fenced.get(from) && lines[from].isBlank()) {
            from++;
        }
        var to = end;
        while (to > from && lines[to - 1].isBlank()) {
            to--;
        }
        return String.join("\n", Arrays.copyOfRange(lines, from, to));
    }

    /**
     * @param sectionText a staged plan section's text
     * @return whether the text holds no unfenced level-one/two heading and closes every code fence
     */
    public static boolean hasValidBoundary(String sectionText) {
        Objects.requireNonNull(sectionText, SECTION_TEXT);
        var lines = splitLines(sectionText);
        var scan = scanFences(lines);
        for (var index = 0; index < lines.length; index++) {
            if (!scan.mask().get(index) && SECTION_TERMINATOR.matcher(lines[index]).matches()) {
                return false;
            }
        }
        return scan.closed();
    }

    /**
     * Renders sections as a specification document, one section per anchor in the map's order.
     *
     * @param sections the sections by anchor
     * @return the document text
     */
    public static String render(Map<String, String> sections) {
        Objects.requireNonNull(sections, "sections");
        var text = new StringBuilder("# Epic Specification\n");
        for (var entry : sections.entrySet()) {
            var anchor = Objects.requireNonNull(entry.getKey(), "sections");
            var section = Objects.requireNonNull(entry.getValue(), "sections[]");
            requireAnchor(anchor, "sections[]");
            requireNoHiddenCharacters("sections." + anchor, section);
            if (!hasValidBoundary(section)) {
                throw new IllegalArgumentException("section '%s' breaks the section boundary".formatted(anchor));
            }
            text.append("\n## ").append(anchor).append("\n\n").append(section);
            if (!section.endsWith("\n")) {
                text.append('\n');
            }
        }
        return text.toString();
    }

    /**
     * Writes the sections to a {@code spec.md}, replacing the file atomically.
     *
     * @param specFile the file to write
     * @param sections the sections by anchor
     * @throws IllegalArgumentException if an anchor is invalid or a text holds a hidden character
     * @throws UncheckedIOException     if the file cannot be written
     */
    public static void write(Path specFile, Map<String, String> sections) {
        Objects.requireNonNull(specFile, SPEC_FILE);
        var rendered = render(sections);
        var parent = specFile.toAbsolutePath().normalize().getParent();
        try {
            Files.createDirectories(parent);
            var temporary = Files.createTempFile(parent, specFile.getFileName().toString(), ".tmp");
            try {
                Files.write(temporary, rendered.getBytes(StandardCharsets.UTF_8));
                try (var channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                    channel.force(true);
                }
                Files.move(temporary, specFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                SyncedFiles.forceDirectory(parent);
            } finally {
                Files.deleteIfExists(temporary);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Epic specification cannot be written: " + specFile, e);
        }
    }

    /**
     * Writes one section into a {@code spec.md}, keeping the other sections it holds.
     *
     * @param specFile the file to write
     * @param anchor   the section's anchor
     * @param text     the section's text
     * @throws IllegalArgumentException if the anchor is invalid or the text holds a hidden character
     * @throws UncheckedIOException     if the file cannot be read or written
     */
    public static void writeSection(Path specFile, String anchor, String text) {
        Objects.requireNonNull(specFile, SPEC_FILE);
        Objects.requireNonNull(anchor, "anchor");
        Objects.requireNonNull(text, "text");
        requireAnchor(anchor, "anchor");
        requireNoHiddenCharacters("text", text);
        var sections = new LinkedHashMap<>(read(specFile));
        sections.put(anchor, text);
        write(specFile, sections);
    }

    /**
     * Parses the claim section of one staged plan section into its state.
     *
     * @param sectionText the staged plan section's text
     * @return the claim section's state
     */
    public static ClaimSectionState claimSectionState(String sectionText) {
        Objects.requireNonNull(sectionText, SECTION_TEXT);
        var lines = splitLines(sectionText);
        var fenced = fencedMask(lines);
        var start = headingIndex(lines, fenced, CLAIM_HEADING);
        if (start < 0) {
            return headingIndex(lines, fenced, CLAIM_HEADING_CASE_INSENSITIVE) >= 0
                    ? ClaimSectionState.UNREADABLE : ClaimSectionState.ABSENT;
        }
        var end = nextHeading(lines, fenced, start + 1);
        var hasContent = false;
        var hasClaim = false;
        for (var index = start + 1; index < end; index++) {
            if (fenced.get(index) || lines[index].isBlank()) {
                continue;
            }
            hasContent = true;
            var matcher = TOP_LEVEL_BULLET.matcher(lines[index]);
            if (matcher.matches()) {
                var text = matcher.group(1).strip();
                if (!text.startsWith("verdict:") && !text.startsWith("⚙️")) {
                    hasClaim = true;
                }
            }
        }
        if (hasClaim) {
            return ClaimSectionState.PARSED;
        }
        return hasContent ? ClaimSectionState.UNREADABLE : ClaimSectionState.EMPTY;
    }

    /**
     * @param sectionText the staged plan section's text
     * @return the top-level claim bullets of its claim section, in order; empty when there are none
     */
    public static List<String> claims(String sectionText) {
        Objects.requireNonNull(sectionText, SECTION_TEXT);
        var lines = splitLines(sectionText);
        var fenced = fencedMask(lines);
        var start = headingIndex(lines, fenced, CLAIM_HEADING);
        if (start < 0) {
            return List.of();
        }
        var end = nextHeading(lines, fenced, start + 1);
        var claims = new ArrayList<String>();
        for (var index = start + 1; index < end; index++) {
            if (fenced.get(index)) {
                continue;
            }
            var matcher = TOP_LEVEL_BULLET.matcher(lines[index]);
            if (matcher.matches()) {
                var text = matcher.group(1).strip();
                if (!text.startsWith("verdict:") && !text.startsWith("⚙️")) {
                    claims.add(text);
                }
            }
        }
        return List.copyOf(claims);
    }

    /**
     * Counts the numbered deliverables of one staged plan section.
     *
     * @param sectionText the staged plan section's text
     * @return the number of numbered items under the {@code Deliverables} heading; zero when there is none
     */
    public static int deliverableCount(String sectionText) {
        Objects.requireNonNull(sectionText, SECTION_TEXT);
        var lines = splitLines(sectionText);
        var fenced = fencedMask(lines);
        var start = headingIndex(lines, fenced, DELIVERABLES_HEADING);
        if (start < 0) {
            return 0;
        }
        var level = headingLevel(lines[start]);
        var end = nextHeadingAtOrAbove(lines, fenced, start + 1, level);
        var count = 0;
        for (var index = start + 1; index < end; index++) {
            if (!fenced.get(index) && NUMBERED_ITEM.matcher(lines[index]).matches()) {
                count++;
            }
        }
        return count;
    }

    private static int headingLevel(String line) {
        var matcher = ANY_HEADING.matcher(line);
        return matcher.matches() ? matcher.group(1).length() : 0;
    }

    private static int nextHeadingAtOrAbove(String[] lines, BitSet fenced, int start, int level) {
        for (var index = start; index < lines.length; index++) {
            if (!fenced.get(index) && headingLevel(lines[index]) > 0 && headingLevel(lines[index]) <= level) {
                return index;
            }
        }
        return lines.length;
    }

    private static String[] splitLines(String text) {
        return text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
    }

    private static int headingIndex(String[] lines, BitSet fenced, Pattern heading) {
        for (var index = 0; index < lines.length; index++) {
            if (!fenced.get(index) && heading.matcher(lines[index]).matches()) {
                return index;
            }
        }
        return -1;
    }

    private static int nextHeading(String[] lines, BitSet fenced, int start) {
        for (var index = start; index < lines.length; index++) {
            if (!fenced.get(index) && ANY_HEADING.matcher(lines[index]).matches()) {
                return index;
            }
        }
        return lines.length;
    }

    private record FenceScan(BitSet mask, boolean closed) {
    }

    private static BitSet fencedMask(String[] lines) {
        return scanFences(lines).mask();
    }

    private static FenceScan scanFences(String[] lines) {
        var mask = new BitSet(lines.length);
        char openChar = 0;
        int openLength = 0;
        for (var index = 0; index < lines.length; index++) {
            Matcher matcher = FENCE.matcher(lines[index]);
            if (!matcher.matches()) {
                mask.set(index, openChar != 0);
            } else {
                var run = matcher.group(1);
                var info = matcher.group(2);
                if (openChar != 0) {
                    mask.set(index);
                    if (run.charAt(0) == openChar && run.length() >= openLength && info.strip().isEmpty()) {
                        openChar = 0;
                        openLength = 0;
                    }
                } else if (!(run.charAt(0) == '`' && info.indexOf('`') >= 0)) {
                    mask.set(index);
                    openChar = run.charAt(0);
                    openLength = run.length();
                }
            }
        }
        return new FenceScan(mask, openChar == 0);
    }

    private static void requireAnchor(String anchor, String member) {
        if (!isAnchor(anchor)) {
            throw new IllegalArgumentException("%s is not an anchor: %s".formatted(member, anchor));
        }
    }

    private static void requireNoHiddenCharacters(String field, String text) {
        var occurrence = HiddenCharacters.first(text);
        if (occurrence.isPresent()) {
            throw new IllegalArgumentException("%s in '%s' at position %d".formatted(HIDDEN_CHARACTERS, field,
                    occurrence.get().position()));
        }
    }
}
