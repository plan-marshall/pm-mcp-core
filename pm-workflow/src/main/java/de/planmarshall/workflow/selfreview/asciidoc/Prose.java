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
import java.util.List;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.finalize.LineRange;

/**
 * The sentences of one text, with the target of a link taken out of the wording and kept beside it.
 *
 * @param sentences the sentences in their order
 * @since 0.1
 */
record Prose(List<Sentence> sentences) {

    /**
     * A word or an inline code of a sentence.
     *
     * @param text  its text, without the backticks of an inline code
     * @param code  whether it is an inline code
     * @param start where it starts in the wording of the sentence
     * @param end   where it ends there
     */
    @Builder
    record Word(String text, boolean code, int start, int end) {
    }

    /**
     * A cross-reference or a link to a document.
     *
     * @param path   the relative path; empty for the document itself
     * @param anchor the anchor in it; {@code null} when the link names none
     */
    record Link(String path, @Nullable String anchor) {
    }

    /**
     * One sentence.
     *
     * @param wording its text without the targets of its links
     * @param words   its words
     * @param links   its links
     * @param lines   the lines it stands on
     */
    @Builder
    record Sentence(String wording, List<Word> words, List<Link> links, LineRange lines) {

        /**
         * @param word a position in the words
         * @return whether nothing but blanks and the marks of an emphasis stands between that word and the one after it
         */
        boolean joined(int word) {
            return word + 1 < words.size() && wording.substring(words.get(word).end(), words.get(word + 1).start())
                    .chars().allMatch(character -> Character.isWhitespace(character) || "`*_#".indexOf(character) >= 0);
        }
    }

    /**
     * @param lines the lines of a text
     * @return its sentences
     */
    static Prose of(List<ProseStructure.Line> lines) {
        var reader = new Reader();
        for (var line : lines) {
            reader.read(line);
        }
        reader.endSentence();
        return new Prose(List.copyOf(reader.sentences));
    }

    /** Collects the wording of the current sentence. */
    private static final class Reader {

        private static final String LINK_MACRO = "link:";

        private final List<Sentence> sentences = new ArrayList<>();
        private final StringBuilder wording = new StringBuilder();
        private final List<Link> links = new ArrayList<>();
        private int first;
        private int last;
        private boolean code;

        private void read(ProseStructure.Line line) {
            var text = line.text().strip();
            var position = 0;
            if (!wording.isEmpty()) {
                wording.append(' ');
            }
            while (position < text.length()) {
                if (first == 0) {
                    first = line.number();
                }
                last = line.number();
                var next = link(text, position);
                if (next > position) {
                    position = next;
                    continue;
                }
                var character = text.charAt(position);
                if (character == '`') {
                    code = !code;
                }
                wording.append(character);
                position++;
                if (!code && ".!?".indexOf(character) >= 0 && endsSentence(text, position)) {
                    endSentence();
                }
            }
        }

        /** Takes the target of a link that starts here out of the text and answers where the text goes on. */
        private int link(String text, int position) {
            if (text.startsWith("<<", position)) {
                return reference(text, position);
            }
            for (var macro : List.of("xref:", LINK_MACRO)) {
                if (text.startsWith(macro, position)) {
                    return macro(text, position, macro);
                }
            }
            return position;
        }

        private int reference(String text, int position) {
            var end = text.indexOf(">>", position);
            if (end <= position + 2) {
                return position;
            }
            var content = text.substring(position + 2, end);
            var comma = content.indexOf(',');
            links.add(target(comma < 0 ? content : content.substring(0, comma)));
            wording.append(comma < 0 ? "" : content.substring(comma + 1).strip());
            return end + 2;
        }

        private int macro(String text, int position, String macro) {
            var bracket = text.indexOf('[', position);
            var blank = text.indexOf(' ', position);
            if (bracket < 0 || blank >= 0 && blank < bracket) {
                return position;
            }
            var target = text.substring(position + macro.length(), bracket);
            // only a cross reference can name an anchor without a hash
            links.add(LINK_MACRO.equals(macro) && target.indexOf('#') < 0 ? new Link(target, null) : target(target));
            return bracket + 1;
        }

        private static Link target(String target) {
            var hash = target.indexOf('#');
            if (hash >= 0) {
                var anchor = target.substring(hash + 1);
                return new Link(target.substring(0, hash), anchor.isEmpty() ? null : anchor);
            }
            return target.endsWith(".adoc") || target.contains("/") ? new Link(target, null) : new Link("", target);
        }

        private static boolean endsSentence(String text, int position) {
            var rest = position;
            while (rest < text.length() && ")]*_\"".indexOf(text.charAt(rest)) >= 0) {
                rest++;
            }
            return rest == text.length() || Character.isWhitespace(text.charAt(rest))
                    && !text.startsWith("e.g.", Math.max(0, position - 4))
                    && !text.startsWith("i.e.", Math.max(0, position - 4));
        }

        private void endSentence() {
            var text = wording.toString();
            if (!text.isBlank()) {
                sentences.add(new Sentence(text, words(text), List.copyOf(links), new LineRange(first, last)));
            }
            wording.setLength(0);
            links.clear();
            first = 0;
            code = false;
        }

        private static List<Word> words(String text) {
            var words = new ArrayList<Word>();
            var position = 0;
            while (position < text.length()) {
                var character = text.charAt(position);
                var closing = character == '`' ? text.indexOf('`', position + 1) : -1;
                if (closing > position) {
                    words.add(new Word(text.substring(position + 1, closing), true, position, closing + 1));
                    position = closing + 1;
                } else if (Character.isLetterOrDigit(character)) {
                    var end = position;
                    while (end < text.length() && isWordPart(text, end)) {
                        end++;
                    }
                    words.add(new Word(text.substring(position, end), false, position, end));
                    position = end;
                } else {
                    position++;
                }
            }
            return List.copyOf(words);
        }

        private static boolean isWordPart(String text, int position) {
            var character = text.charAt(position);
            return Character.isLetterOrDigit(character) || "-_'.,".indexOf(character) >= 0
                    && position + 1 < text.length() && Character.isLetterOrDigit(text.charAt(position + 1));
        }
    }
}
