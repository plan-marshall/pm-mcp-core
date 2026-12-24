/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.chat.ChatContextSummary.Knows;

/**
 * One reading of a chat's subject from the structured store: the parts of its pushed core in their order, and what
 * the role is given by it as entries of the context summary. {@link ChatCore} renders the core and derives the summary
 * from the same reading, so the two never disagree about the subject.
 *
 * @param parts the parts of the core, in their order
 * @param knows what the reading gives the role, in the order of the core
 * @since 0.1
 */
record ChatCoreReading(List<Part> parts, List<Knows> knows) {

    /** The length a line of a list is cut to, in characters; the element is read whole by the list's URI. */
    static final int LINE_CHARS = 200;

    private static final String ELLIPSIS = "...";

    ChatCoreReading {
        parts = List.copyOf(parts);
        knows = List.copyOf(knows);
    }

    /**
     * @param line the one line that says which store is missing
     * @return the reading of a subject whose store is missing: the line and nothing known
     */
    static ChatCoreReading missing(String line) {
        return new ChatCoreReading(List.of(new Line(line)), List.of());
    }

    /**
     * Reads the start of a text file of the store, without following a link.
     *
     * @param file the file
     * @return its first characters, one more than {@link ChatCore#TEXT_START_CHARS} at most, so a longer text is
     *         known to be longer; empty if the file does not exist or is no regular file
     * @throws UncheckedIOException if the file exists and cannot be read
     */
    static Optional<String> start(Path file) {
        try {
            if (!Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile()) {
                return Optional.empty();
            }
        } catch (NoSuchFileException _) {
            return Optional.empty();
        } catch (IOException e) {
            throw new UncheckedIOException("The text of the chat's subject cannot be read: " + file, e);
        }
        var buffer = new char[ChatCore.TEXT_START_CHARS + 1];
        var length = 0;
        try (var reader = new InputStreamReader(Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS),
                     StandardCharsets.UTF_8)) {
            var read = reader.read(buffer, 0, buffer.length);
            while (read > 0) {
                length += read;
                read = length < buffer.length ? reader.read(buffer, length, buffer.length - length) : -1;
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The text of the chat's subject cannot be read: " + file, e);
        }
        return Optional.of(new String(buffer, 0, length));
    }

    /** @return a reading under construction */
    static Draft draft() {
        return new Draft();
    }

    /**
     * Brings a text of the store onto one line of a list.
     *
     * @param text the text
     * @return the text with every run of white space as one blank, cut to {@link #LINE_CHARS} characters and never
     *         between the two halves of a surrogate pair
     */
    static String oneLine(String text) {
        var flat = text.strip().replaceAll("\\s+", " ");
        if (flat.length() <= LINE_CHARS) {
            return flat;
        }
        var cut = LINE_CHARS - ELLIPSIS.length();
        return flat.substring(0, Character.isHighSurrogate(flat.charAt(cut - 1)) ? cut - 1 : cut) + ELLIPSIS;
    }

    /**
     * A part of the core.
     *
     * @since 0.1
     */
    sealed interface Part permits Line, Listing {
    }

    /**
     * Text of the core that is never collapsed: a member, or a long text within its start length.
     *
     * @param text the text, one or more lines
     * @since 0.1
     */
    record Line(String text) implements Part {
    }

    /**
     * A list of the core: one line per element, or over the core budget its count with its URI.
     *
     * @param label what the list holds
     * @param uri   the {@code pm://} URI the list is read at when it is collapsed
     * @param lines the elements, one line each
     * @since 0.1
     */
    record Listing(String label, String uri, List<String> lines) implements Part {

        Listing {
            lines = List.copyOf(lines);
        }

        /** @return the list line by line, under its label and count */
        String open() {
            if (lines.isEmpty()) {
                return label + ": none";
            }
            var out = new StringBuilder(label).append(" (").append(lines.size()).append("):");
            for (var line : lines) {
                out.append("\n- ").append(line);
            }
            return out.toString();
        }

        /** @return the list as its count with its URI */
        String collapsed() {
            return "%s: %d, read at %s".formatted(label, lines.size(), uri);
        }
    }

    /**
     * A reading under construction: the readers of the subject kinds add the parts in the order of the core.
     *
     * @since 0.1
     */
    static final class Draft {

        private final List<Part> parts = new ArrayList<>();
        private final List<Knows> known = new ArrayList<>();

        private Draft() {
        }

        /**
         * @param text a line of the core
         * @return this draft
         */
        Draft line(String text) {
            parts.add(new Line(text));
            return this;
        }

        /**
         * Adds a member with its value on one line; a member the store does not hold is left out.
         *
         * @param label the name of the member
         * @param value the value; {@code null} leaves the member out
         * @return this draft
         */
        Draft member(String label, @Nullable Object value) {
            if (value != null) {
                parts.add(new Line(label + ": " + value));
            }
            return this;
        }

        /**
         * Adds a long text: whole up to {@link ChatCore#TEXT_START_CHARS} characters, else its first characters of
         * that length followed by its URI.
         *
         * @param label what the text is
         * @param text  the text, or its start of more than the start length when it was read no further
         * @param uri   the {@code pm://} URI the whole text is read at
         * @return this draft
         */
        Draft text(String label, String text, String uri) {
            if (text.length() <= ChatCore.TEXT_START_CHARS) {
                parts.add(new Line(label + ":\n" + text));
                return this;
            }
            var end = Character.isHighSurrogate(text.charAt(ChatCore.TEXT_START_CHARS - 1))
                    ? ChatCore.TEXT_START_CHARS - 1 : ChatCore.TEXT_START_CHARS;
            parts.add(new Line(label + " (its first " + end + " characters):\n" + text.substring(0, end)
                    + "\n(the whole text is read at " + uri + ")"));
            return this;
        }

        /**
         * @param label what the list holds
         * @param uri   the {@code pm://} URI the list is read at when it is collapsed
         * @param lines the elements, one line each
         * @return this draft
         */
        Draft list(String label, String uri, List<String> lines) {
            parts.add(new Listing(label, uri, lines));
            return this;
        }

        /**
         * @param entry what the role is given by the parts added so far
         * @return this draft
         */
        Draft knows(Knows entry) {
            known.add(Objects.requireNonNull(entry, "entry"));
            return this;
        }

        /** @return the reading */
        ChatCoreReading build() {
            return new ChatCoreReading(parts, known);
        }
    }
}
