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
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.Builder;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.FencedCodeBlock;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.LinkReferenceDefinition;
import org.commonmark.node.Text;
import org.commonmark.parser.Parser;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.text.HiddenCharacters;

/**
 * The level-1 ingestion validator (Job Runtime § Ingestion Validator): a deterministic validator over its stages in
 * the specification's order. Stage 1 ({@link UnicodeStage}) removes every hidden character and normalises to NFC,
 * keeping an NFKC copy for detection only; stage 2 parses the Markdown AST in refusing mode (raw HTML, images and
 * links the {@link LinkRules} speak against are findings) or in cleaning mode ({@link MarkdownCleaner}: they are taken
 * out of the tree and the text is rendered back from it, each change reported once); stage 3 ({@link BoundsStage})
 * clamps an over-long value to its bound with a report; stage 4 ({@link RuleTableStage}) evaluates the closed rule
 * table on the NFKC detection copy, on removed content of a non-bot author and on Base64 runs of the detection copy,
 * recording risk signals that never block the text on their own; stage 5 ({@link SpotlightStage}) wraps the cleaned
 * content in per-delivery nonce delimiters marked untrusted.
 * <p>
 * What the validator cannot know is an input, the {@link Context} of the text: the origins a link may name and, for the
 * text of a registered review bot, the footers of the bot's catalogue record.
 *
 * @since 0.1
 */
public class IngestionValidator {

    /** The mode of stage 2. */
    public enum Mode {
        /** Markup outside the allowlist and unsafe links are findings; the text is refused. */
        REFUSING,
        /** Markup outside the allowlist is neutralised and reported; the text is delivered cleaned. */
        CLEANING
    }

    /**
     * Where a text comes from, as far as the validator's rules ask for it.
     *
     * @param allowedOrigins the origins a link may name, such as {@code https://github.com}, all derived by the server:
     *                       the project's push remote provider, its configured analysis providers and, for a source
     *                       fetched from another forge, that forge
     * @param byReviewBot    whether a registered review bot authored the text, so that its removed content is not
     *                       scanned by stage 4
     * @param footerPatterns the {@code footer_patterns} of the bot's record in the effective review-bot catalogue, each
     *                       a literal phrase; a line that holds one is removed
     * @since 0.1
     */
    public record Context(Set<String> allowedOrigins, boolean byReviewBot, List<String> footerPatterns) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if an origin is no {@code https} origin, if a footer pattern is blank, or if
         *                                  footer patterns are given for a text no review bot authored
         */
        public Context {
            allowedOrigins = Objects.requireNonNull(allowedOrigins, "allowedOrigins").stream()
                    .map(origin -> LinkRules.origin(origin).orElseThrow(() ->
                            new IllegalArgumentException("Not an https origin: " + origin)))
                    .collect(Collectors.toUnmodifiableSet());
            footerPatterns = List.copyOf(Objects.requireNonNull(footerPatterns, "footerPatterns"));
            if (footerPatterns.stream().anyMatch(String::isBlank)) {
                throw new IllegalArgumentException("A footer pattern is not blank");
            }
            if (!byReviewBot && !footerPatterns.isEmpty()) {
                throw new IllegalArgumentException("Footer patterns belong to the text of a review bot");
            }
        }

        /** @return the context of a text that may link to no other place and that no review bot authored */
        public static Context closed() {
            return new Context(Set.of(), false, List.of());
        }

        /**
         * @param origins the origins a link may name
         * @return the context of a text that no review bot authored
         */
        public static Context linkingTo(Set<String> origins) {
            return new Context(origins, false, List.of());
        }
    }

    /**
     * One finding of the change report.
     *
     * @param kind   the finding kind of stage 2: in refusing mode {@code html_block}, {@code html_inline},
     *               {@code image}, {@code hidden_character}, {@code link_scheme}, {@code link_malformed},
     *               {@code link_rejected}, {@code link_placeholder}, {@code link_ip_address},
     *               {@code link_outside_allowlist} or {@code reference_definition}; in cleaning mode {@code html_block}, {@code html_inline},
     *               {@code html_comment}, {@code details_block}, {@code image}, {@code link_neutralized},
     *               {@code link_title}, {@code reference_definition}, {@code footer}, {@code hidden_character} or
     *               {@code markup_withheld}
     * @param detail what was found, for the operator
     */
    public record Finding(String kind, String detail) {
    }

    /**
     * One URL of the text with the shape of one that carries data out.
     *
     * @param flag the shape: {@code scheme}, {@code credentials}, {@code ip_address} or {@code placeholder}
     * @param url  the URL
     * @since 0.1
     */
    public record UrlFlag(String flag, String url) {
    }

    /**
     * The change report of one text in refusing mode.
     *
     * @param findings every finding, in document order
     */
    public record Report(List<Finding> findings) {

        /**
         * @param findings every finding, in document order
         */
        public Report {
            findings = List.copyOf(findings);
        }

        /** @return {@code true} if the text is refused */
        public boolean refused() {
            return !findings.isEmpty();
        }
    }

    /**
     * The complete verdict of one text through all five stages.
     *
     * @param mode       the mode stage 2 ran in
     * @param unicode    stage 1's result
     * @param findings   stage 2's findings; in cleaning mode one per change
     * @param urlFlags   the URLs stage 2 flagged
     * @param cleaned    the text after stages 1 to 3, delivered by stage 5
     * @param ruleHits   stage 4's risk signals, never blocking on their own
     * @param clamps     stage 3's clamps
     * @param delivery   stage 5's delivery
     * @param refused    whether the refusing mode refused the text
     * @since 0.1
     */
    @Builder
    public record Validation(Mode mode, UnicodeStage.Result unicode, List<Finding> findings, List<UrlFlag> urlFlags,
    String cleaned, List<RuleTableStage.Hit> ruleHits, List<BoundsStage.Clamp> clamps,
    SpotlightStage.Delivery delivery, boolean refused) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Validation {
            Objects.requireNonNull(mode, "mode");
            Objects.requireNonNull(unicode, "unicode");
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
            urlFlags = List.copyOf(Objects.requireNonNull(urlFlags, "urlFlags"));
            Objects.requireNonNull(cleaned, "cleaned");
            ruleHits = List.copyOf(Objects.requireNonNull(ruleHits, "ruleHits"));
            clamps = List.copyOf(Objects.requireNonNull(clamps, "clamps"));
            Objects.requireNonNull(delivery, "delivery");
        }
    }

    private final Parser parser = Parser.builder().build();
    private final LinkRules links = new LinkRules();
    private final MarkdownCleaner cleaner;
    private final int maxPasses;

    /** Creates a validator with the default {@code cui-http} security configuration. */
    public IngestionValidator() {
        this(MarkdownCleaner.MAX_PASSES);
    }

    /**
     * @param maxPasses the passes a text has to settle in, in stage 2 and between the stages 2 and 3
     */
    IngestionValidator(int maxPasses) {
        this.maxPasses = maxPasses;
        cleaner = new MarkdownCleaner(links, maxPasses);
    }

    /**
     * Runs stages 1 and 2 in refusing mode and reports the findings.
     *
     * @param markdown the external text
     * @param context  where the text comes from
     * @return the change report; a non-empty report refuses the text
     */
    public Report validate(String markdown, Context context) {
        return new Report(refusals(UnicodeStage.process(markdown).cleaned(), context).findings());
    }

    /**
     * Runs all five stages.
     *
     * @param markdown the external text
     * @param mode     the mode of stage 2
     * @param bounds   the field bounds of stage 3, or {@code null} to skip clamping
     * @param context  where the text comes from
     * @return the complete verdict
     */
    public Validation validate(String markdown, Mode mode, BoundsStage.@Nullable Bounds bounds, Context context) {
        Objects.requireNonNull(markdown, "markdown");
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(context, "context");
        var unicode = UnicodeStage.process(markdown);
        var report = new ReportBuilder();
        var cleaned = clamp(markup(unicode.cleaned(), mode, context, report), mode, bounds, context, report);
        var hits = new ArrayList<>(RuleTableStage.evaluate(unicode.nfkcDetectionCopy()));
        hits.addAll(RuleTableStage.evaluateRemoved(RuleTableStage.decodeTagBlock(markdown) + report.removed,
                context.byReviewBot()));
        hits.addAll(RuleTableStage.evaluateEncoded(unicode.nfkcDetectionCopy()));
        return new Validation(mode, unicode, report.findings, List.copyOf(report.urlFlags), cleaned, hits, report.clamps,
                SpotlightStage.deliver(cleaned), mode == Mode.REFUSING && !report.findings.isEmpty());
    }

    /** What the stages 2 and 3 report, gathered over their repeated runs. */
    private static final class ReportBuilder {

        private final List<Finding> findings = new ArrayList<>();
        private final Set<UrlFlag> urlFlags = new LinkedHashSet<>();
        private final List<BoundsStage.Clamp> clamps = new ArrayList<>();
        private final StringBuilder removed = new StringBuilder();

        private void add(List<Finding> found, List<UrlFlag> flagged, String removedContent) {
            findings.addAll(found);
            urlFlags.addAll(flagged);
            removed.append(removedContent);
        }
    }

    /** Stage 2 in the mode, reported; the text only changes in cleaning mode. */
    private String markup(String text, Mode mode, Context context, ReportBuilder report) {
        if (mode == Mode.CLEANING) {
            var cleaning = cleaner.clean(text, context);
            report.add(cleaning.findings(), cleaning.urlFlags(), cleaning.removedContent());
            return cleaning.text();
        }
        // A second run is the one after a clamp: what the first run found and removed is reported already
        var refusals = refusals(text, context);
        var reported = Set.copyOf(report.findings);
        report.add(refusals.findings().stream().filter(finding -> !reported.contains(finding)).toList(),
                refusals.urlFlags(), report.removed.isEmpty() ? refusals.removedContent() : "");
        return text;
    }

    /**
     * Stage 3, with stage 2 run again on what a clamp left: a cut can end a code span or a fence and turn its content
     * into markup. A text that does not settle is withheld.
     */
    private String clamp(String cleaned, Mode mode, BoundsStage.@Nullable Bounds bounds, Context context,
            ReportBuilder report) {
        if (bounds == null) {
            return cleaned;
        }
        var text = cleaned;
        for (var pass = 0; pass < maxPasses; pass++) {
            var bounded = BoundsStage.clampText("content", text, bounds);
            if (bounded.clamps().isEmpty()) {
                return text;
            }
            report.clamps.addAll(bounded.clamps());
            text = markup(bounded.text(), mode, context, report);
            if (text.equals(bounded.text())) {
                return text;
            }
        }
        report.add(List.of(new Finding(MarkdownCleaner.WITHHELD, text)), List.of(), "\n" + text);
        return "";
    }

    private record Refusals(List<Finding> findings, List<UrlFlag> urlFlags, String removedContent) {
    }

    private Refusals refusals(String markdown, Context context) {
        var findings = new ArrayList<Finding>();
        var linkFindings = new HashSet<Finding>();
        var urlFlags = new LinkedHashSet<UrlFlag>();
        var removed = new StringBuilder();
        parser.parse(markdown).accept(new AbstractVisitor() {
            @Override
            public void visit(HtmlBlock htmlBlock) {
                findings.add(new Finding("html_block", htmlBlock.getLiteral().strip()));
                removed.append('\n').append(htmlBlock.getLiteral());
            }

            @Override
            public void visit(HtmlInline htmlInline) {
                findings.add(new Finding("html_inline", htmlInline.getLiteral()));
                removed.append('\n').append(htmlInline.getLiteral());
            }

            @Override
            public void visit(Image image) {
                findings.add(new Finding(MarkdownCleaner.IMAGE, image.getDestination()));
                removed.append('\n').append(image.getDestination());
                judge(image.getDestination());
                visitChildren(image);
            }

            @Override
            public void visit(Link link) {
                checkLink(link.getDestination());
                checkHidden(link.getDestination());
                checkHidden(link.getTitle());
                visitChildren(link);
            }

            @Override
            public void visit(LinkReferenceDefinition definition) {
                checkLink(definition.getDestination());
                var content = String.join(" ", definition.getLabel(), definition.getDestination(),
                        Objects.requireNonNullElse(definition.getTitle(), ""));
                findings.add(new Finding(MarkdownCleaner.REFERENCE_DEFINITION, content.strip()));
                removed.append('\n').append(content);
            }

            @Override
            public void visit(FencedCodeBlock code) {
                checkHidden(code.getInfo());
            }

            @Override
            public void visit(Text text) {
                checkHidden(text.getLiteral());
            }

            private void checkHidden(@Nullable String text) {
                if (text != null) {
                    HiddenCharacters.first(text).ifPresent(hidden -> findings.add(
                            new Finding(MarkdownCleaner.HIDDEN_CHARACTER, hidden.kind().wireName())));
                }
            }

            private void checkLink(String destination) {
                judge(destination).refusals().stream().findFirst().map(kind -> new Finding(kind, destination))
                        .filter(linkFindings::add).ifPresent(findings::add);
            }

            private LinkRules.Judgement judge(String destination) {
                var judgement = links.judge(destination, context.allowedOrigins());
                judgement.flags().forEach(flag -> urlFlags.add(new UrlFlag(flag, destination)));
                return judgement;
            }
        });
        return new Refusals(findings, List.copyOf(urlFlags), removed.toString());
    }
}
