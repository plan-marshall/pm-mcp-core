/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.ingest;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.Builder;
import org.commonmark.node.Code;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HardLineBreak;
import org.commonmark.node.Heading;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.IndentedCodeBlock;
import org.commonmark.node.Link;
import org.commonmark.node.LinkReferenceDefinition;
import org.commonmark.node.Node;
import org.commonmark.node.Paragraph;
import org.commonmark.node.SoftLineBreak;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.markdown.MarkdownRenderer;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.text.HiddenCharacters;
import de.planmarshall.runtime.ingest.IngestionValidator.Context;
import de.planmarshall.runtime.ingest.IngestionValidator.Finding;
import de.planmarshall.runtime.ingest.IngestionValidator.UrlFlag;

/**
 * Stage 2 of the ingestion validator in cleaning mode (PM-SEC-1): parses the text into its Markdown tree, takes out of
 * the tree what may not be delivered, and renders the text back from what is left. Nothing is decided on the source
 * text, so a construct that a pattern would read differently than the parser does cannot pass, and the renderer escapes
 * every character of the remaining text that would start markup.
 * <p>
 * Removed are raw HTML, images, collapsed sections with everything between their tags, link reference definitions and
 * the disclosure footers the bot's catalogue record names; a link that {@link LinkRules} speak against becomes its
 * label. Each is one finding. A text whose tree needs no change is delivered as it came. The rendered text is parsed
 * again until nothing is left to change, because a block can mean something else beside its new neighbour; a text that
 * does not settle within the passes is withheld.
 *
 * @since 0.1
 */
final class MarkdownCleaner {

    /** The passes a text has to settle in. */
    static final int MAX_PASSES = 8;

    /** The finding of a text that did not settle and is not delivered. */
    static final String WITHHELD = "markup_withheld";

    /** The finding of a hidden character that the text wrote as a character reference. */
    static final String HIDDEN_CHARACTER = "hidden_character";

    /** The finding of an image. */
    static final String IMAGE = "image";

    private final Parser parser = Parser.builder().build();
    private final MarkdownRenderer renderer = MarkdownRenderer.builder().build();
    private final LinkRules links;
    private final int maxPasses;

    MarkdownCleaner(LinkRules links, int maxPasses) {
        this.links = links;
        this.maxPasses = maxPasses;
    }

    /**
     * A cleaned text.
     *
     * @param text           the text to deliver
     * @param findings       one finding per change
     * @param urlFlags       the flagged URLs
     * @param removedContent the text that was removed
     */
    @Builder
    record Cleaning(String text, List<Finding> findings, List<UrlFlag> urlFlags, String removedContent) {

        Cleaning {
            findings = List.copyOf(findings);
            urlFlags = List.copyOf(urlFlags);
        }
    }

    /**
     * @param markdown the text after stage 1
     * @param context  where the text comes from
     * @return the cleaned text with its report
     */
    Cleaning clean(String markdown, Context context) {
        var walk = new Walk(context);
        var text = markdown;
        for (var pass = 0; pass < maxPasses; pass++) {
            var next = walk.pass(text);
            if (next.isEmpty()) {
                return walk.result(text);
            }
            text = next.get();
        }
        walk.report(WITHHELD, text);
        return walk.result("");
    }

    /** One walk over the tree of a text, with the report it writes. */
    private final class Walk {

        private final Context context;
        private final List<Finding> findings = new ArrayList<>();
        private final List<UrlFlag> urlFlags = new ArrayList<>();
        private final StringBuilder removed = new StringBuilder();
        private final StringBuilder section = new StringBuilder();
        private int openSections;
        private int changes;

        Walk(Context context) {
            this.context = context;
        }

        Cleaning result(String text) {
            return new Cleaning(text, findings, urlFlags, removed.toString());
        }

        /** @return the rendered text after the changes; empty when the text needs none */
        Optional<String> pass(String text) {
            changes = 0;
            openSections = 0;
            var document = parser.parse(text);
            children(document);
            closeSection();
            if (!context.footerPatterns().isEmpty()) {
                footers(document);
            }
            if (changes == 0) {
                return Optional.empty();
            }
            var unicode = UnicodeStage.process(renderer.render(document));
            unicode.removals().forEach(removal -> report(HIDDEN_CHARACTER, removal.kind()));
            var rendered = unicode.cleaned();
            return Optional.of(text.endsWith("\n") ? rendered : rendered.stripTrailing());
        }

        void report(String kind, String content) {
            findings.add(new Finding(kind, content.strip()));
            removed.append('\n').append(content);
        }

        private void children(Node parent) {
            var before = changes;
            var node = parent.getFirstChild();
            while (node != null) {
                var next = node.getNext();
                node(node);
                node = next;
            }
            if (changes != before) {
                tidy(parent);
            }
        }

        private void node(Node node) {
            switch (node) {
                case HtmlBlock html -> html(html, html.getLiteral(), "html_block");
                case HtmlInline html -> html(html, html.getLiteral(), "html_inline");
                case Link link -> link(link);
                case Image image -> takeOut(image, IMAGE,
                        plainText(image) + " " + target(image.getDestination(), image.getTitle()));
                case LinkReferenceDefinition definition -> definition(definition);
                case Text text when openSections == 0 -> text(text);
                default -> other(node);
            }
        }

        private void other(Node node) {
            if (node.getFirstChild() != null) {
                children(node);
            } else if (openSections > 0) {
                section.append(literal(node));
                unlink(node);
            }
        }

        /** Raw HTML always goes; what it opens or closes says whether the nodes after it are hidden with it. */
        private void html(Node node, String literal, String kind) {
            var wasOpen = openSections > 0;
            var sections = HtmlTags.sections(literal, openSections);
            openSections = sections.open();
            unlink(node);
            if (wasOpen || sections.opened()) {
                section.append(literal);
                if (openSections == 0) {
                    closeSection();
                }
            } else {
                report(HtmlTags.isComment(literal) ? "html_comment" : kind, literal);
            }
        }

        private void closeSection() {
            if (!section.isEmpty()) {
                report("details_block", section.toString());
                section.setLength(0);
            }
        }

        private void takeOut(Node node, String kind, String content) {
            if (openSections > 0) {
                section.append(content);
            } else {
                report(kind, content);
            }
            unlink(node);
        }

        private void definition(LinkReferenceDefinition definition) {
            flags(definition.getDestination(), links.judge(definition.getDestination(), context.allowedOrigins()));
            takeOut(definition, "reference_definition", "[" + definition.getLabel() + "]: "
                    + target(definition.getDestination(), definition.getTitle()));
        }

        private void link(Link link) {
            var hidden = openSections > 0;
            children(link);
            var target = target(link.getDestination(), link.getTitle());
            if (hidden && link.getFirstChild() == null) {
                section.append(target);
                unlink(link);
                return;
            }
            var judgement = links.judge(link.getDestination(), context.allowedOrigins());
            flags(link.getDestination(), judgement);
            if (!judgement.sound()) {
                neutralize(link, target);
            }
        }

        /** The label stays as text, unless it repeats the destination, as the label of an autolink does. */
        private void neutralize(Link link, String target) {
            report("link_neutralized", target);
            if (!plainText(link).contains(link.getDestination())) {
                while (link.getFirstChild() != null) {
                    link.insertBefore(link.getFirstChild());
                }
            }
            unlink(link);
        }

        private void flags(String destination, LinkRules.Judgement judgement) {
            for (var flag : judgement.flags()) {
                var urlFlag = new UrlFlag(flag, destination);
                if (!urlFlags.contains(urlFlag)) {
                    urlFlags.add(urlFlag);
                }
            }
        }

        /** A character reference puts a hidden character into the tree that stage 1 read as plain text. */
        private void text(Text text) {
            if (HiddenCharacters.isHidden(text.getLiteral())) {
                var hidden = text.getLiteral();
                HiddenCharacters.detect(hidden).forEach(occurrence ->
                        findings.add(new Finding(HIDDEN_CHARACTER, occurrence.kind().wireName())));
                removed.append('\n').append(RuleTableStage.decodeTagBlock(hidden));
                text.setLiteral(HiddenCharacters.remove(hidden));
                changes++;
            }
        }

        private void footers(Node parent) {
            var node = parent.getFirstChild();
            while (node != null) {
                var next = node.getNext();
                if (node instanceof Paragraph || node instanceof Heading) {
                    footerLines(node);
                } else {
                    footers(node);
                }
                node = next;
            }
        }

        private void footerLines(Node block) {
            var before = changes;
            var line = new ArrayList<Node>();
            for (var node = block.getFirstChild(); node != null; node = node.getNext()) {
                if (isBreak(node)) {
                    footerLine(line);
                    line.clear();
                }
                line.add(node);
            }
            footerLine(line);
            if (changes != before) {
                tidy(block);
            }
        }

        private void footerLine(List<Node> line) {
            var text = line.stream().map(MarkdownCleaner::plainText).collect(Collectors.joining());
            if (context.footerPatterns().stream().anyMatch(text::contains)) {
                report("footer", text);
                line.forEach(this::unlink);
            }
        }

        private void unlink(Node node) {
            node.unlink();
            changes++;
        }
    }

    /** Takes the breaks and spaces off the ends of a changed line block, and the block away when nothing is left. */
    private static void tidy(Node block) {
        if (block instanceof Paragraph || block instanceof Heading) {
            while (isBlank(block.getFirstChild())) {
                block.getFirstChild().unlink();
            }
            while (isBlank(block.getLastChild())) {
                block.getLastChild().unlink();
            }
            for (var node = block.getFirstChild(); node != null; node = node.getNext()) {
                if (node instanceof Text text && (node.getPrevious() == null || isBreak(node.getPrevious()))) {
                    text.setLiteral(text.getLiteral().stripLeading());
                }
            }
        }
        if (block.getFirstChild() == null && block.getParent() != null && !(block instanceof Link)) {
            block.unlink();
        }
    }

    private static boolean isBlank(@Nullable Node node) {
        return node != null && (isBreak(node) || node instanceof Text text && text.getLiteral().isBlank());
    }

    private static boolean isBreak(Node node) {
        return node instanceof SoftLineBreak || node instanceof HardLineBreak;
    }

    private static String target(String destination, @Nullable String title) {
        return title == null ? destination : destination + " " + title;
    }

    /** The text a node shows, its children's included. */
    static String plainText(Node node) {
        var text = new StringBuilder(literal(node));
        for (var child = node.getFirstChild(); child != null; child = child.getNext()) {
            text.append(plainText(child));
        }
        return text.toString();
    }

    private static String literal(Node node) {
        return switch (node) {
            case Text text -> text.getLiteral();
            case Code code -> code.getLiteral();
            case FencedCodeBlock code -> code.getLiteral();
            case IndentedCodeBlock code -> code.getLiteral();
            case SoftLineBreak _, HardLineBreak _ -> "\n";
            default -> "";
        };
    }
}
