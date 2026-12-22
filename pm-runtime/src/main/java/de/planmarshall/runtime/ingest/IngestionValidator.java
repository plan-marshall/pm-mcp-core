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

import de.cuioss.http.security.config.SecurityConfiguration;
import de.cuioss.http.security.core.HttpSecurityValidator;
import de.cuioss.http.security.exceptions.UrlSecurityException;
import de.cuioss.http.security.monitoring.SecurityEventCounter;
import de.cuioss.http.security.pipeline.PipelineFactory;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.Builder;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.HtmlBlock;
import org.commonmark.node.HtmlInline;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.parser.Parser;
import org.jspecify.annotations.Nullable;

/**
 * The level-1 ingestion validator (Job Runtime § Ingestion Validator): a deterministic validator over its stages in
 * the specification's order. Stage 1 ({@link UnicodeStage}) removes every hidden character and normalises to NFC,
 * keeping an NFKC copy for detection only; stage 2 parses the Markdown AST in refusing mode (raw HTML blocks, inline
 * HTML and images are findings, and every link destination must be https or relative and pass the {@code cui-http}
 * URL validation pipelines) or in cleaning mode (markup outside the allowlist is neutralised, a {@code <details>}
 * block and a known footer are removed, and every cleaning is reported); stage 3 ({@link BoundsStage}) clamps an
 * over-long value to its bound with a report; stage 4 ({@link RuleTableStage}) evaluates the closed rule table on the
 * NFKC detection copy, on removed content of a non-bot author and on Base64 runs of the detection copy, recording
 * risk signals that never block the text on their own; stage 5 ({@link SpotlightStage}) wraps the cleaned content in
 * per-delivery nonce delimiters marked untrusted.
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
     * One finding of the change report.
     *
     * @param kind   the finding kind of stage 2 ({@code html_block}, {@code html_inline}, {@code image},
     *               {@code link_scheme}, {@code link_malformed}, {@code link_rejected}, or in cleaning mode
     *               {@code html_comment}, {@code details_block}, {@code raw_html}, {@code link_neutralized},
     *               {@code footer})
     * @param detail what was found, for the operator
     */
    public record Finding(String kind, String detail) {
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
     * @param findings   stage 2's findings (or cleaning reports)
     * @param cleaned    the text after stages 1 to 3, delivered by stage 5
     * @param ruleHits   stage 4's risk signals, never blocking on their own
     * @param clamps     stage 3's clamps
     * @param delivery   stage 5's delivery
     * @param refused    whether the refusing mode refused the text
     * @since 0.1
     */
    @Builder
    public record Validation(Mode mode, UnicodeStage.Result unicode, List<Finding> findings, String cleaned,
    List<RuleTableStage.Hit> ruleHits, List<BoundsStage.Clamp> clamps, SpotlightStage.Delivery delivery,
    boolean refused) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Validation {
            Objects.requireNonNull(mode, "mode");
            Objects.requireNonNull(unicode, "unicode");
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
            Objects.requireNonNull(cleaned, "cleaned");
            ruleHits = List.copyOf(Objects.requireNonNull(ruleHits, "ruleHits"));
            clamps = List.copyOf(Objects.requireNonNull(clamps, "clamps"));
            Objects.requireNonNull(delivery, "delivery");
        }
    }

    private static final String IMAGE_KIND = "image";

    private static final Pattern COMMENTS = Pattern.compile("(?is)<!--.*?-->");
    private static final Pattern DETAILS = Pattern.compile("(?is)<details\\b[^>]*>.*?</details\\s*>");
    private static final Pattern RAW_HTML = Pattern.compile("(?is)</?[a-z][a-z0-9:-]*(\\s[^>]*)?/?>");
    private static final Pattern IMAGE = Pattern.compile("!\\[[^\\]]*\\]\\([^)]*\\)");
    private static final Pattern REFERENCE_IMAGE = Pattern.compile("!\\[[^\\]]*\\]\\[[^\\]]*\\]");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]]*)\\]\\(([^)]*)\\)");
    private static final Pattern REFERENCE_LINK = Pattern.compile("\\[([^\\]]*)\\]\\[[^\\]]*\\]");
    private static final Pattern REFERENCE_DEFINITION =
            Pattern.compile("(?m)^[ \\t]*\\[[^\\]\\r\\n]{1,64}\\]:[ \\t]*\\S[^\\r\\n]*$");
    private static final Pattern FOOTER_COMMENT =
            Pattern.compile("(?im)^[ \\t]*<!--[ \\t]*footer\\b[^\\r\\n]*-->[ \\t]*$");
    private static final Pattern FOOTER_DISCLOSURE =
            Pattern.compile("(?im)^[ \\t]*(?:<sub>[ \\t]*)?(?:generated by|reviewed by)\\b[^\\r\\n]*$");
    private static final List<String> FOOTER_BOTS = List.of("coderabbit", "sourcery");

    private final Parser parser = Parser.builder().build();
    private final HttpSecurityValidator pathPipeline;
    private final HttpSecurityValidator parameterPipeline;

    /** Creates a validator with the default {@code cui-http} security configuration. */
    public IngestionValidator() {
        var configuration = SecurityConfiguration.defaults();
        var counter = new SecurityEventCounter();
        pathPipeline = PipelineFactory.createUrlPathPipeline(configuration, counter);
        parameterPipeline = PipelineFactory.createUrlParameterPipeline(configuration, counter);
    }

    /**
     * Runs stages 1 and 2 in refusing mode and reports the findings.
     *
     * @param markdown the external text
     * @return the change report; a non-empty report refuses the text
     */
    public Report validate(String markdown) {
        var unicode = UnicodeStage.process(markdown);
        return new Report(markdownFindings(unicode.cleaned()).findings());
    }

    /**
     * Runs all five stages.
     *
     * @param markdown the external text
     * @param mode     the mode of stage 2
     * @param bounds   the field bounds of stage 3, or {@code null} to skip clamping
     * @return the complete verdict
     */
    public Validation validate(String markdown, Mode mode, BoundsStage.@Nullable Bounds bounds) {
        return validate(markdown, mode, bounds, false);
    }

    /**
     * Runs all five stages, stating whether a registered review bot authored the text (so its removed content is not
     * scanned by stage 4).
     *
     * @param markdown    the external text
     * @param mode        the mode of stage 2
     * @param bounds      the field bounds of stage 3, or {@code null} to skip clamping
     * @param byReviewBot whether a registered review bot authored the text
     * @return the complete verdict
     */
    public Validation validate(String markdown, Mode mode, BoundsStage.@Nullable Bounds bounds,
            boolean byReviewBot) {
        Objects.requireNonNull(markdown, "markdown");
        Objects.requireNonNull(mode, "mode");
        var unicode = UnicodeStage.process(markdown);
        var markdownResult = markdownFindings(unicode.cleaned());
        var cleaned = unicode.cleaned();
        var findings = new ArrayList<>(markdownResult.findings());
        var removedContent = new StringBuilder(markdownResult.removedContent());
        if (mode == Mode.CLEANING) {
            var cleaning = clean(cleaned);
            cleaned = cleaning.cleaned();
            findings.addAll(cleaning.findings());
            removedContent.append(cleaning.removedContent());
        }
        var bounded = clamp(cleaned, mode, bounds, findings, removedContent);
        cleaned = bounded.text();
        var clamps = bounded.clamps();
        removedContent.insert(0, RuleTableStage.decodeTagBlock(markdown));
        var hits = new ArrayList<RuleTableStage.Hit>();
        hits.addAll(RuleTableStage.evaluate(unicode.nfkcDetectionCopy()));
        hits.addAll(RuleTableStage.evaluateRemoved(removedContent.toString(), byReviewBot));
        hits.addAll(RuleTableStage.evaluateEncoded(unicode.nfkcDetectionCopy()));
        var delivery = SpotlightStage.deliver(cleaned);
        var refused = mode == Mode.REFUSING && !findings.isEmpty();
        return new Validation(mode, unicode, findings, cleaned, hits, clamps, delivery, refused);
    }

    private record BoundedClamp(String text, List<BoundsStage.Clamp> clamps) {
    }

    private BoundedClamp clamp(String cleaned, Mode mode, BoundsStage.@Nullable Bounds bounds,
            List<Finding> findings, StringBuilder removedContent) {
        if (bounds == null) {
            return new BoundedClamp(cleaned, List.of());
        }
        var clamps = new ArrayList<BoundsStage.Clamp>();
        var text = cleaned;
        while (true) {
            var bounded = BoundsStage.clampText("content", text, bounds);
            var clamped = bounded.text();
            if (bounded.clamps().isEmpty()) {
                return new BoundedClamp(clamped, clamps);
            }
            clamps.addAll(bounded.clamps());
            var adjusted = adjustAfterClamp(clamped, mode, findings, removedContent);
            if (adjusted.equals(clamped)) {
                return new BoundedClamp(clamped, clamps);
            }
            text = adjusted;
        }
    }

    private String adjustAfterClamp(String clamped, Mode mode, List<Finding> findings,
            StringBuilder removedContent) {
        if (mode == Mode.CLEANING) {
            var post = clean(clamped);
            findings.addAll(post.findings());
            removedContent.append(post.removedContent());
            return post.cleaned();
        }
        for (var finding : markdownFindings(clamped).findings()) {
            if (!findings.contains(finding)) {
                findings.add(finding);
            }
        }
        return clamped;
    }

    private record MarkdownResult(List<Finding> findings, String removedContent) {
    }

    private MarkdownResult markdownFindings(String markdown) {
        var findings = new ArrayList<Finding>();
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
                findings.add(new Finding(IMAGE_KIND, image.getDestination()));
                removed.append('\n').append(image.getDestination());
                visitChildren(image);
            }

            @Override
            public void visit(Link link) {
                checkLink(link.getDestination(), findings);
                visitChildren(link);
            }
        });
        return new MarkdownResult(findings, removed.toString());
    }

    private record CleaningResult(String cleaned, List<Finding> findings, String removedContent) {
    }

    private CleaningResult clean(String markdown) {
        var findings = new ArrayList<Finding>();
        var removed = new StringBuilder();
        var text = markdown;
        for (var pass = 0; pass < 8; pass++) {
            var next = cleanPass(text, findings, removed);
            if (next.equals(text)) {
                break;
            }
            text = next;
        }
        return new CleaningResult(text, findings, removed.toString());
    }

    /**
     * One cleaning pass over the text outside code spans and fenced blocks, so literal tags or links inside code are
     * never rewritten; the pass repeats until stable so a removal cannot expose new markup undetected.
     */
    private String cleanPass(String text, List<Finding> findings, StringBuilder removed) {
        var out = new StringBuilder();
        var index = 0;
        while (index < text.length()) {
            var tick = text.indexOf('`', index);
            var close = tick < 0 ? -1 : closingTickEnd(text, tick);
            if (close < 0) {
                out.append(cleanFragment(text.substring(index), findings, removed));
                index = text.length();
                continue;
            }
            out.append(cleanFragment(text.substring(index, tick), findings, removed));
            out.append(text, tick, close);
            index = close;
        }
        return out.toString();
    }

    private static int closingTickEnd(String text, int tick) {
        var run = 0;
        while (tick + run < text.length() && text.charAt(tick + run) == '`') {
            run++;
        }
        var marker = "`".repeat(run);
        var close = text.indexOf(marker, tick + run);
        return close < 0 ? -1 : close + run;
    }

    private String cleanFragment(String text, List<Finding> findings, StringBuilder removed) {
        var cleaned = replaceMatches(DETAILS, text, findings, removed, "details_block");
        cleaned = replaceMatches(COMMENTS, cleaned, findings, removed, "html_comment");
        cleaned = replaceMatches(FOOTER_COMMENT, cleaned, findings, removed, "footer");
        cleaned = replaceDisclosureFooters(cleaned, findings, removed);
        cleaned = replaceMatches(IMAGE, cleaned, findings, removed, IMAGE_KIND);
        cleaned = replaceMatches(REFERENCE_IMAGE, cleaned, findings, removed, IMAGE_KIND);
        cleaned = neutralizeLinks(cleaned, findings);
        cleaned = replaceMatches(REFERENCE_DEFINITION, cleaned, findings, removed, "reference_definition");
        return replaceMatches(RAW_HTML, cleaned, findings, removed, "raw_html");
    }

    private static String replaceDisclosureFooters(String text, List<Finding> findings, StringBuilder removed) {
        var matcher = FOOTER_DISCLOSURE.matcher(text);
        var out = new StringBuilder();
        var changed = false;
        while (matcher.find()) {
            var line = matcher.group();
            var lower = line.toLowerCase(Locale.ROOT);
            if (FOOTER_BOTS.stream().anyMatch(lower::contains)) {
                changed = true;
                findings.add(new Finding("footer", line.strip()));
                removed.append('\n').append(line);
                matcher.appendReplacement(out, "");
            } else {
                matcher.appendReplacement(out, Matcher.quoteReplacement(line));
            }
        }
        if (!changed) {
            return text;
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static String replaceMatches(Pattern pattern, String text, List<Finding> findings, StringBuilder removed,
            String kind) {
        var matcher = pattern.matcher(text);
        var out = new StringBuilder();
        var changed = false;
        while (matcher.find()) {
            changed = true;
            findings.add(new Finding(kind, matcher.group().strip()));
            removed.append('\n').append(matcher.group());
            matcher.appendReplacement(out, "");
        }
        if (!changed) {
            return text;
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private String neutralizeLinks(String text, List<Finding> findings) {
        var matcher = LINK.matcher(text);
        var out = new StringBuilder();
        while (matcher.find()) {
            var label = matcher.group(1);
            var destination = matcher.group(2);
            var linkFindings = new ArrayList<Finding>();
            checkLink(unwrapAngle(destination), linkFindings);
            if (linkFindings.isEmpty()) {
                matcher.appendReplacement(out, Matcher.quoteReplacement(matcher.group()));
            } else {
                findings.add(new Finding("link_neutralized", destination));
                matcher.appendReplacement(out, Matcher.quoteReplacement(label));
            }
        }
        matcher.appendTail(out);
        return neutralizeReferenceLinks(out.toString(), findings);
    }

    private static String neutralizeReferenceLinks(String text, List<Finding> findings) {
        var matcher = REFERENCE_LINK.matcher(text);
        var out = new StringBuilder();
        while (matcher.find()) {
            findings.add(new Finding("link_neutralized", matcher.group()));
            matcher.appendReplacement(out, Matcher.quoteReplacement(matcher.group(1)));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static String unwrapAngle(String destination) {
        if (destination.startsWith("<") && destination.endsWith(">")) {
            return destination.substring(1, destination.length() - 1);
        }
        return destination;
    }

    private void checkLink(String destination, List<Finding> findings) {
        URI uri;
        try {
            uri = new URI(destination);
        } catch (URISyntaxException _) {
            findings.add(new Finding("link_malformed", destination));
            return;
        }
        var scheme = uri.getScheme();
        if (scheme != null && !"https".equals(scheme.toLowerCase(Locale.ROOT))) {
            findings.add(new Finding("link_scheme", destination));
            return;
        }
        if (scheme != null && (uri.getRawUserInfo() != null || uri.getHost() == null)) {
            findings.add(new Finding("link_rejected", destination));
            return;
        }
        try {
            if (uri.getRawPath() != null && !uri.getRawPath().isEmpty()) {
                pathPipeline.validate(uri.getRawPath());
            }
            if (uri.getRawQuery() != null) {
                for (var parameter : uri.getRawQuery().split("&")) {
                    var separator = parameter.indexOf('=');
                    parameterPipeline.validate(separator < 0 ? parameter : parameter.substring(separator + 1));
                }
            }
        } catch (UrlSecurityException e) {
            findings.add(new Finding("link_rejected", destination + " (" + e.getFailureType() + ")"));
        }
    }
}
