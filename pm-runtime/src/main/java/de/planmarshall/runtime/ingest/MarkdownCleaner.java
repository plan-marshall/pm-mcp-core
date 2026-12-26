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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.Builder;
import org.commonmark.node.Block;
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
 * the characters of the remaining text that would start markup.
 * <p>
 * Removed are raw HTML, images, collapsed sections with everything between their tags, link reference definitions, the
 * titles of links and the disclosure footers the bot's catalogue record names; a link that {@link LinkRules} speak
 * against becomes its label. Each is one finding. A text whose tree needs no change is delivered as it came. The rendered text is parsed
 * again until nothing is left to change, because a block can mean something else beside its new neighbour and the renderer
 * leaves some marks unescaped, such as a tilde fence written as text; a text that does not settle within the passes is
 * withheld.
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

    /** The finding of the title of a link, which a reader sees only on the pointer. */
    static final String LINK_TITLE = "link_title";

    /** The finding of a link reference definition, whose label and title a reader never sees. */
    static final String REFERENCE_DEFINITION = "reference_definition";

    private static final String DETAILS_BLOCK = "details_block";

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
        private final Set<UrlFlag> urlFlags = new LinkedHashSet<>();
        private final StringBuilder removed = new StringBuilder();
        private final StringBuilder section = new StringBuilder();
        private HtmlTags tags = new HtmlTags();
        private String sectionKind = DETAILS_BLOCK;
        private int changes;

        Walk(Context context) {
            this.context = context;
        }

        Cleaning result(String text) {
            return new Cleaning(text, findings, List.copyOf(urlFlags), removed.toString());
        }

        /** @return the rendered text after the changes; empty when the text needs none */
        Optional<String> pass(String text) {
            changes = 0;
            tags = new HtmlTags();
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

        /** The hidden characters of what goes are reported as those of what stays are. */
        void report(String kind, String content) {
            var text = visible(content);
            findings.add(new Finding(kind, text.strip()));
            removed.append('\n').append(text);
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
            if (node instanceof Block && !section.isEmpty() && section.charAt(section.length() - 1) != '\n') {
                section.append('\n');
            }
            switch (node) {
                case HtmlBlock block -> html(block, block.getLiteral(), "html_block");
                case HtmlInline inline -> html(inline, inline.getLiteral(), "html_inline");
                case Link link -> link(link);
                case Image image -> image(image);
                case LinkReferenceDefinition definition -> definition(definition);
                case Text text when !tags.hiding() -> text.setLiteral(visible(text.getLiteral()));
                case FencedCodeBlock code when !tags.hiding() && code.getInfo() != null ->
                    code.setInfo(visible(code.getInfo()));
                default -> other(node);
            }
        }

        private void other(Node node) {
            if (node.getFirstChild() != null) {
                children(node);
            } else if (tags.hiding()) {
                section.append(literal(node));
                unlink(node);
            }
        }

        /** Raw HTML always goes; what it opens or closes says whether the nodes after it are hidden with it. */
        private void html(Node node, String literal, String kind) {
            var wasHiding = tags.hiding();
            var opened = tags.read(literal);
            var ownKind = HtmlTags.isComment(literal) ? "html_comment" : kind;
            unlink(node);
            if (!wasHiding && !opened && !tags.hiding()) {
                report(ownKind, literal);
                return;
            }
            if (!wasHiding) {
                sectionKind = opened ? DETAILS_BLOCK : ownKind;
            }
            section.append(literal);
            if (!tags.hiding()) {
                closeSection();
            }
        }

        private void closeSection() {
            if (!section.isEmpty()) {
                report(sectionKind, section.toString());
                section.setLength(0);
            }
        }

        private void takeOut(Node node, String kind, String content) {
            if (tags.hiding()) {
                section.append(content);
            } else {
                report(kind, content);
            }
            unlink(node);
        }

        private void image(Image image) {
            judge(image.getDestination());
            takeOut(image, IMAGE, plainText(image) + " " + target(image.getDestination(), image.getTitle()));
        }

        private void definition(LinkReferenceDefinition definition) {
            judge(definition.getDestination());
            takeOut(definition, REFERENCE_DEFINITION, "[" + definition.getLabel() + "]: "
                    + target(definition.getDestination(), definition.getTitle()));
        }

        private void link(Link link) {
            var hidden = tags.hiding();
            children(link);
            if (hidden && link.getFirstChild() == null) {
                judge(link.getDestination());
                section.append(target(link.getDestination(), link.getTitle()));
                unlink(link);
                return;
            }
            link.setDestination(visible(link.getDestination()));
            if (link.getTitle() != null) {
                link.setTitle(visible(link.getTitle()));
            }
            if (!judge(link.getDestination()).sound()) {
                neutralize(link, target(link.getDestination(), link.getTitle()));
            } else if (link.getTitle() != null) {
                title(link, link.getTitle());
            }
        }

        /** A reader sees the title of a link only on the pointer, so the link stays and its title goes. */
        private void title(Link link, String title) {
            if (tags.hiding()) {
                section.append(title);
            } else {
                report(LINK_TITLE, title);
            }
            link.setTitle(null);
            changes++;
        }

        /** The label stays as text, unless it repeats the destination, as the label of an autolink does. */
        private void neutralize(Link link, String target) {
            report("link_neutralized", target);
            if (!plainText(link).equals(link.getDestination())) {
                while (link.getFirstChild() != null) {
                    link.insertBefore(link.getFirstChild());
                }
            }
            unlink(link);
        }

        private LinkRules.Judgement judge(String destination) {
            var judgement = links.judge(destination, context.allowedOrigins());
            judgement.flags().forEach(flag -> urlFlags.add(new UrlFlag(flag, destination)));
            return judgement;
        }

        /**
         * A character reference puts a hidden character into the tree that stage 1 read as plain text.
         *
         * @return the text without its hidden characters, each reported
         */
        private String visible(String text) {
            if (!HiddenCharacters.isHidden(text)) {
                return text;
            }
            HiddenCharacters.detect(text).forEach(occurrence ->
                    findings.add(new Finding(HIDDEN_CHARACTER, occurrence.kind().wireName())));
            removed.append('\n').append(RuleTableStage.decodeTagBlock(text));
            changes++;
            return HiddenCharacters.remove(text);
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
            var leaves = new ArrayList<Node>();
            leaves(block, leaves);
            var before = changes;
            var line = new ArrayList<Node>();
            for (var leaf : leaves) {
                if (isBreak(leaf)) {
                    footerLine(block, line);
                    line.clear();
                }
                line.add(leaf);
            }
            footerLine(block, line);
            // Only now: the break a footer line leaves at an end of the block belongs to the line after it
            if (changes != before) {
                tidy(block);
            }
        }

        /** The nodes without children in their order: a line can begin or end inside an emphasis or a link. */
        private static void leaves(Node parent, List<Node> leaves) {
            for (var node = parent.getFirstChild(); node != null; node = node.getNext()) {
                if (node.getFirstChild() == null) {
                    leaves.add(node);
                } else {
                    leaves(node, leaves);
                }
            }
        }

        private void footerLine(Node block, List<Node> line) {
            var text = line.stream().map(MarkdownCleaner::literal).collect(Collectors.joining());
            if (context.footerPatterns().stream().anyMatch(text::contains)) {
                report("footer", text);
                line.forEach(leaf -> takeOffLine(block, leaf));
            }
        }

        private void takeOffLine(Node block, Node leaf) {
            var parent = leaf.getParent();
            unlink(leaf);
            while (parent != block) {
                var next = parent.getParent();
                if (parent.getFirstChild() == null) {
                    unlink(parent);
                } else {
                    tidy(parent);
                }
                parent = next;
            }
        }

        private void unlink(Node node) {
            node.unlink();
            changes++;
        }

        /** Takes the breaks off the ends of a changed node, with the spaces of a line block, and an empty node away. */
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
            if (!(block instanceof Block)) {
                moveBreaksOut(block);
            }
            if (block.getFirstChild() == null && block.getParent() != null && !(block instanceof Link)) {
                block.unlink();
            }
        }

        /** An emphasis that begins or ends with a line break would be written as marks no parser reads as one. */
        private static void moveBreaksOut(Node inline) {
            while (inline.getFirstChild() != null && isBreak(inline.getFirstChild())) {
                inline.insertBefore(inline.getFirstChild());
            }
            while (inline.getLastChild() != null && isBreak(inline.getLastChild())) {
                inline.insertAfter(inline.getLastChild());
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
            case FencedCodeBlock code -> Objects.toString(code.getInfo(), "") + "\n" + code.getLiteral();
            case IndentedCodeBlock code -> code.getLiteral();
            case SoftLineBreak _, HardLineBreak _ -> "\n";
            default -> "";
        };
    }
}
