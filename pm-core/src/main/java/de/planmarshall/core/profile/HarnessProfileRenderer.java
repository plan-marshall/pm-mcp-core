/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static java.nio.charset.StandardCharsets.UTF_8;

import de.cuioss.tools.logging.CuiLogger;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.log.CoreLogMessages.ERROR;

/**
 * Renders a canonical template for one harness profile (Harness Profiles § Rendering Invariants): the seven tool
 * placeholders and {@code {{skill_load:<uri>}}} resolve from the profile, a technique-guarded section renders either its
 * binding wording or a marker, and the result carries the SHA-256 of exactly the rendered bytes.
 * <p>
 * The renderer is a pure function of (template, profile, project facts). It takes no model and no client id beyond the
 * profile, which is the Calibration Decision: one template renders the same for every model a harness hosts, and the
 * only variation is the profile's vocabulary and the project's technique status. Nothing but a resolved placeholder or
 * the technique marker differs between two renders, so a render varies no emphasis, scaffolding, structure or format
 * (Rendering Invariant 4).
 * <p>
 * The render fails closed. A token outside the placeholder table, a placeholder whose profile member is absent, an
 * unclosed or nested token, a skill-load directive with no URI or with a residual placeholder, a resolved value that
 * still carries a raw token, and a malformed guarded section all return a {@link RenderOutcome.RenderRefusal} naming the
 * template and the token, and the template defect is logged as {@code PM_CORE-201}; no raw placeholder ever reaches the
 * output (Rendering Invariant 1). The refused token is bounded to {@value #MAX_TOKEN_LENGTH} UTF-16 code units before
 * it is stored in the refusal and logged, never splitting a surrogate pair, so a large template is never carried whole.
 * <p>
 * A section a technique guards is written between {@code {{#technique:<id>}}} and {@code {{/technique}}}. When the
 * {@link TechniqueStates} of the project say the technique is met, the span renders as it stands; when they do not, the
 * marker {@value #TECHNIQUE_NOT_ADOPTED_MARKER} takes the span's place (Rendering Invariant 6), and because the marker is
 * part of the rendered bytes the digest reflects the precondition result.
 * <p>
 * A tool idiom is written between {@code {{#idiom:<name>}}} and {@code {{/idiom}}} and rendered from the profile's
 * {@code tools.idioms.<name>}, where {@code <name>} is a non-blank key of that map (the schema constrains no key
 * grammar, and a key that carries the opening or closing marker cannot be written in a template): {@code rewrite}
 * renders the member's replacement, {@code preserve} renders the span's canonical text as it stands and {@code omit}
 * renders nothing. An idiom name the profile does not declare renders the
 * canonical text as {@code preserve} does, and {@code idioms} stays optional. The markers are recognised before the
 * placeholder table as the technique markers are, a span never nests (in itself or in a technique section), a
 * {@code rewrite} without a replacement is refused {@code member_absent}, and a malformed span is a template defect
 * (ADR core-profile/026).
 *
 * @since 0.1
 */
@UtilityClass
public final class HarnessProfileRenderer {

    /** The text a technique-guarded section renders when the project does not satisfy the technique's precondition. */
    public static final String TECHNIQUE_NOT_ADOPTED_MARKER = "available technique, not adopted in this project";

    private static final String OPEN = "{{";
    private static final String CLOSE = "}}";
    private static final String TOOL_PREFIX = "tool:";
    private static final String SKILL_LOAD_PREFIX = "skill_load:";
    private static final String TECHNIQUE_OPEN_PREFIX = "#technique:";
    private static final String TECHNIQUE_CLOSE = "/technique";
    private static final String IDIOM_OPEN_PREFIX = "#idiom:";
    private static final String IDIOM_OPEN_WORD = "#idiom";
    private static final String IDIOM_CLOSE = "/idiom";
    private static final String SKILL_URI_SLOT = "{{uri}}";
    private static final String TOOLS = "tools";
    private static final String IDIOMS = "idioms";
    private static final String DISPOSITION = "disposition";
    private static final String REPLACEMENT = "replacement";
    private static final String SKILL_LOADING = "skill_loading";
    private static final String LOAD_DIRECTIVE_TEMPLATE = "load_directive_template";

    /** The most UTF-16 code units of a refusal token; a longer token is cut before it is stored and logged. */
    private static final int MAX_TOKEN_LENGTH = 256;

    /** The technique-id grammar of {@code technique_preconditions.items.technique.pattern}. */
    private static final Pattern TECHNIQUE_ID = Pattern.compile("^[a-z][a-z0-9-]{0,63}$");

    private static final HexFormat HEX = HexFormat.of();
    private static final CuiLogger LOGGER = new CuiLogger(HarnessProfileRenderer.class);

    /**
     * Renders one canonical template for a profile and a project's technique status.
     *
     * @param templateName how the template is named in a refusal and in the template-defect log record
     * @param template     the canonical template
     * @param profile      the validated profile whose vocabulary the template renders in
     * @param techniques   the evaluated technique-precondition results of the project
     * @return the rendered bytes with their digest, or a refusal naming the template and the token
     */
    public static RenderOutcome render(String templateName, String template, LoadedProfile profile,
            TechniqueStates techniques) {
        Objects.requireNonNull(templateName, "templateName");
        Objects.requireNonNull(template, "template");
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(techniques, "techniques");

        var segments = new ArrayList<Segment>();
        var refused = scan(templateName, template, segments);
        if (refused.isPresent()) {
            return refuse(refused.get());
        }
        var document = profile.document();
        var resolved = new String[segments.size()];
        var idioms = new IdiomDecision[segments.size()];
        for (var index = 0; index < segments.size(); index++) {
            if (segments.get(index) instanceof Segment.Placeholder(String token, String body)) {
                switch (resolve(document, body)) {
                    case Resolution.Resolved(String value) -> resolved[index] = value;
                    case Resolution.Unresolvable(var reason) -> {
                        return refuse(refusal(templateName, token, reason));
                    }
                }
            } else if (segments.get(index) instanceof Segment.IdiomOpen(String token, String name)) {
                switch (idiom(document, name)) {
                    case IdiomLookup.Declared(var decision) -> idioms[index] = decision;
                    case IdiomLookup.Undeclared _ -> idioms[index] = new IdiomDecision.Preserve();
                    case IdiomLookup.MissingReplacement _ -> {
                        return refuse(refusal(templateName, token,
                                RenderOutcome.RenderRefusal.Reason.MEMBER_ABSENT));
                    }
                }
            }
        }
        refused = structure(templateName, segments);
        if (refused.isPresent()) {
            return refuse(refused.get());
        }
        var emitted = emit(segments, resolved, idioms, techniques);
        if (emitted.contains(OPEN)) {
            return refuse(refusal(templateName, residualToken(emitted),
                    RenderOutcome.RenderRefusal.Reason.RESIDUAL_PLACEHOLDER));
        }
        var rendered = emitted.getBytes(UTF_8);
        return new RenderOutcome.Rendered(rendered, digest(rendered));
    }

    /** @return the residual token of the emitted text, bounded at its closing braces when it has them */
    private static String residualToken(String emitted) {
        var open = emitted.indexOf(OPEN);
        var close = emitted.indexOf(CLOSE, open + OPEN.length());
        return boundToken(close < 0 ? emitted.substring(open) : emitted.substring(open, close + CLOSE.length()));
    }

    /** @return the token cut at {@value #MAX_TOKEN_LENGTH} UTF-16 code units, never splitting a surrogate pair */
    private static String boundToken(String token) {
        if (token.length() <= MAX_TOKEN_LENGTH) {
            return token;
        }
        var end = MAX_TOKEN_LENGTH;
        if (Character.isHighSurrogate(token.charAt(end - 1))) {
            end--;
        }
        return token.substring(0, end);
    }

    /** Splits the template into text, placeholder and guarded-section segments. */
    private static Optional<RenderOutcome.RenderRefusal> scan(String templateName, String template,
            List<Segment> segments) {
        var index = 0;
        while (index < template.length()) {
            var open = template.indexOf(OPEN, index);
            if (open < 0) {
                segments.add(new Segment.Text(template.substring(index)));
                break;
            }
            if (open > index) {
                segments.add(new Segment.Text(template.substring(index, open)));
            }
            var close = template.indexOf(CLOSE, open + OPEN.length());
            if (close < 0) {
                return unclosed(templateName, template, open);
            }
            var refused = token(templateName, template.substring(open + OPEN.length(), close),
                    template.substring(open, close + CLOSE.length()), segments);
            if (refused.isPresent()) {
                return refused;
            }
            index = close + CLOSE.length();
        }
        return Optional.empty();
    }

    private static Optional<RenderOutcome.RenderRefusal> unclosed(String templateName, String template, int open) {
        var remainder = template.substring(open);
        var reason = remainder.startsWith(OPEN + IDIOM_OPEN_WORD) || remainder.startsWith(OPEN + IDIOM_CLOSE)
                ? RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION
                : RenderOutcome.RenderRefusal.Reason.UNCLOSED_TOKEN;
        return Optional.of(refusal(templateName, boundToken(remainder), reason));
    }

    /** Classifies one token body into a segment, or a refusal when it is no placeholder and no directive. */
    private static Optional<RenderOutcome.RenderRefusal> token(String templateName, String body, String token,
            List<Segment> segments) {
        if (body.contains(OPEN)) {
            return Optional.of(refusal(templateName, token, RenderOutcome.RenderRefusal.Reason.NESTED_TOKEN));
        }
        if (TECHNIQUE_CLOSE.equals(body)) {
            segments.add(new Segment.TechniqueClose(token));
            return Optional.empty();
        }
        if (body.startsWith(TECHNIQUE_OPEN_PREFIX)) {
            return techniqueSection(templateName, body, token, segments);
        }
        if (IDIOM_CLOSE.equals(body)) {
            segments.add(new Segment.IdiomClose(token));
            return Optional.empty();
        }
        if (body.startsWith(IDIOM_OPEN_PREFIX)) {
            return idiomSection(templateName, body, token, segments);
        }
        if (IDIOM_OPEN_WORD.equals(body)) {
            return malformed(templateName, new Segment.IdiomOpen(token, body));
        }
        if (body.startsWith("#") || body.startsWith("/")) {
            return Optional.of(refusal(templateName, token, RenderOutcome.RenderRefusal.Reason.UNKNOWN_PLACEHOLDER));
        }
        segments.add(new Segment.Placeholder(token, body));
        return Optional.empty();
    }

    private static Optional<RenderOutcome.RenderRefusal> techniqueSection(String templateName, String body,
            String token, List<Segment> segments) {
        var technique = body.substring(TECHNIQUE_OPEN_PREFIX.length());
        if (!TECHNIQUE_ID.matcher(technique).matches()) {
            return malformed(templateName, new Segment.TechniqueOpen(token, technique));
        }
        segments.add(new Segment.TechniqueOpen(token, technique));
        return Optional.empty();
    }

    private static Optional<RenderOutcome.RenderRefusal> idiomSection(String templateName, String body,
            String token, List<Segment> segments) {
        var name = body.substring(IDIOM_OPEN_PREFIX.length());
        if (name.isBlank()) {
            return malformed(templateName, new Segment.IdiomOpen(token, name));
        }
        segments.add(new Segment.IdiomOpen(token, name));
        return Optional.empty();
    }

    /** Resolves one placeholder body against the profile document. */
    private static Resolution resolve(JsonNode document, String body) {
        if (body.startsWith(SKILL_LOAD_PREFIX)) {
            var uri = body.substring(SKILL_LOAD_PREFIX.length());
            if (uri.isBlank()) {
                return new Resolution.Unresolvable(RenderOutcome.RenderRefusal.Reason.MALFORMED_SKILL_LOAD);
            }
            return text(document, SKILL_LOADING, LOAD_DIRECTIVE_TEMPLATE)
                    .<Resolution>map(template -> directive(template, uri))
                    .orElseGet(() -> new Resolution.Unresolvable(
                            RenderOutcome.RenderRefusal.Reason.MEMBER_ABSENT));
        }
        if (body.startsWith(TOOL_PREFIX)) {
            var member = body.substring(TOOL_PREFIX.length());
            if (ToolPlaceholder.ofMember(member).isEmpty()) {
                return new Resolution.Unresolvable(RenderOutcome.RenderRefusal.Reason.UNKNOWN_PLACEHOLDER);
            }
            return text(document, TOOLS, member)
                    .<Resolution>map(Resolution.Resolved::new)
                    .orElseGet(() -> new Resolution.Unresolvable(
                            RenderOutcome.RenderRefusal.Reason.MEMBER_ABSENT));
        }
        return new Resolution.Unresolvable(RenderOutcome.RenderRefusal.Reason.UNKNOWN_PLACEHOLDER);
    }

    private static Optional<String> text(JsonNode document, String block, String member) {
        return document.member(block).flatMap(node -> node.member(member)).flatMap(JsonNode::text);
    }

    /** Resolves one idiom name against the profile's {@code tools.idioms} block. */
    private static IdiomLookup idiom(JsonNode document, String name) {
        return idiomMember(document, name, DISPOSITION)
                .flatMap(IdiomDisposition::of)
                .<IdiomLookup>map(disposition -> resolveIdiom(document, name, disposition))
                .orElseGet(IdiomLookup.Undeclared::new);
    }

    private static IdiomLookup resolveIdiom(JsonNode document, String name, IdiomDisposition disposition) {
        return switch (disposition) {
            case REWRITE -> idiomMember(document, name, REPLACEMENT)
                    .<IdiomLookup>map(replacement -> new IdiomLookup.Declared(
                            new IdiomDecision.Rewrite(replacement)))
                    .orElseGet(IdiomLookup.MissingReplacement::new);
            case PRESERVE -> new IdiomLookup.Declared(new IdiomDecision.Preserve());
            case OMIT -> new IdiomLookup.Declared(new IdiomDecision.Omit());
        };
    }

    private static Optional<String> idiomMember(JsonNode document, String name, String member) {
        return document.member(TOOLS).flatMap(tools -> tools.member(IDIOMS))
                .flatMap(idioms -> idioms.member(name)).flatMap(idiom -> idiom.member(member))
                .flatMap(JsonNode::text);
    }

    /**
     * Fills the skill URI into the directive template. A directive that still carries a placeholder after the fill is a
     * template defect: the validator permits the other slots of a profile string, and only {@code {{uri}}} belongs in
     * this one, so a residual placeholder would otherwise reach the model.
     */
    private static Resolution directive(String template, String uri) {
        var rendered = template.replace(SKILL_URI_SLOT, uri);
        if (rendered.contains(OPEN)) {
            return new Resolution.Unresolvable(RenderOutcome.RenderRefusal.Reason.UNRESOLVED_DIRECTIVE);
        }
        return new Resolution.Resolved(rendered);
    }

    /** Checks that the guarded spans and idiom spans close once, in order, and never nest. */
    private static Optional<RenderOutcome.RenderRefusal> structure(String templateName, List<Segment> segments) {
        Segment open = null;
        for (var segment : segments) {
            if (isSpanOpen(segment)) {
                if (open != null) {
                    return malformed(templateName, segment);
                }
                open = segment;
            } else if (isSpanClose(segment)) {
                if (!closes(open, segment)) {
                    return malformed(templateName, segment);
                }
                open = null;
            }
        }
        return open == null ? Optional.empty() : malformed(templateName, open);
    }

    private static boolean isSpanOpen(Segment segment) {
        return segment instanceof Segment.TechniqueOpen || segment instanceof Segment.IdiomOpen;
    }

    private static boolean isSpanClose(Segment segment) {
        return segment instanceof Segment.TechniqueClose || segment instanceof Segment.IdiomClose;
    }

    private static boolean closes(@Nullable Segment open, Segment close) {
        return open instanceof Segment.TechniqueOpen && close instanceof Segment.TechniqueClose
                || open instanceof Segment.IdiomOpen && close instanceof Segment.IdiomClose;
    }

    private static Optional<RenderOutcome.RenderRefusal> malformed(String templateName, Segment segment) {
        var reason = segment instanceof Segment.IdiomOpen || segment instanceof Segment.IdiomClose
                ? RenderOutcome.RenderRefusal.Reason.MALFORMED_IDIOM_SECTION
                : RenderOutcome.RenderRefusal.Reason.MALFORMED_TECHNIQUE_SECTION;
        return Optional.of(refusal(templateName, segment.token(), reason));
    }

    /** Emits the segments, resolving each guarded or idiom span by its decision. */
    private static String emit(List<Segment> segments, String[] resolved, IdiomDecision[] idioms,
            TechniqueStates techniques) {
        var output = new StringBuilder();
        var suppressed = false;
        for (var index = 0; index < segments.size(); index++) {
            switch (segments.get(index)) {
                case Segment.Text(String text) -> output.append(suppressed ? "" : text);
                case Segment.Placeholder _ -> output.append(suppressed ? "" : resolved[index]);
                case Segment.TechniqueOpen(_, String technique) -> suppressed = adopt(technique, output, techniques,
                        suppressed);
                case Segment.TechniqueClose _ -> suppressed = false;
                case Segment.IdiomOpen _ -> suppressed = idiom(idioms[index], output, suppressed);
                case Segment.IdiomClose _ -> suppressed = false;
            }
        }
        return output.toString();
    }

    /** Appends the marker for an unadopted technique and returns whether its span is suppressed. */
    private static boolean adopt(String technique, StringBuilder output, TechniqueStates techniques,
            boolean suppressed) {
        if (techniques.isMet(technique)) {
            return suppressed;
        }
        output.append(TECHNIQUE_NOT_ADOPTED_MARKER);
        return true;
    }

    /** Appends an idiom span's rendering and returns whether its content is suppressed. */
    private static boolean idiom(IdiomDecision decision, StringBuilder output, boolean suppressed) {
        if (suppressed) {
            return true;
        }
        return switch (decision) {
            case IdiomDecision.Rewrite(String replacement) -> {
                output.append(replacement);
                yield true;
            }
            case IdiomDecision.Omit _ -> true;
            case IdiomDecision.Preserve _ -> false;
        };
    }

    private static RenderOutcome.RenderRefusal refuse(RenderOutcome.RenderRefusal refusal) {
        LOGGER.error(ERROR.TEMPLATE_DEFECT, refusal.template(), refusal.token(), refusal.reason().code());
        return refusal;
    }

    private static RenderOutcome.RenderRefusal refusal(String templateName, String token,
            RenderOutcome.RenderRefusal.Reason reason) {
        return new RenderOutcome.RenderRefusal(templateName, boundToken(token), reason);
    }

    private static String digest(byte[] rendered) {
        try {
            return HEX.formatHex(MessageDigest.getInstance("SHA-256").digest(rendered));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("The JDK provides no SHA-256", e);
        }
    }

    /** One segment of a scanned template. */
    private sealed interface Segment permits Segment.Text, Segment.Placeholder, Segment.TechniqueOpen,
            Segment.TechniqueClose, Segment.IdiomOpen, Segment.IdiomClose {

        /** @return the token the segment was read from; empty for literal text */
        String token();

        /** Literal text of the template. */
        record Text(String text) implements Segment {

            @Override
            public String token() {
                return "";
            }
        }

        /** A {@code {{...}}} placeholder, with the token and its body. */
        record Placeholder(String token, String body) implements Segment {
        }

        /** A {@code {{#technique:<id>}}} marker, with the technique it names. */
        record TechniqueOpen(String token, String technique) implements Segment {
        }

        /** A {@code {{/technique}}} marker. */
        record TechniqueClose(String token) implements Segment {
        }

        /** A {@code {{#idiom:<name>}}} marker, with the idiom it names. */
        record IdiomOpen(String token, String name) implements Segment {
        }

        /** A {@code {{/idiom}}} marker. */
        record IdiomClose(String token) implements Segment {
        }
    }

    /** How one idiom span renders. The set is closed. */
    private sealed interface IdiomDecision permits IdiomDecision.Rewrite, IdiomDecision.Preserve,
            IdiomDecision.Omit {

        /** @param replacement the member's replacement, rendered in place of the span's canonical text */
        record Rewrite(String replacement) implements IdiomDecision {
        }

        /** The span's canonical text renders as it stands. */
        record Preserve() implements IdiomDecision {
        }

        /** The span renders nothing. */
        record Omit() implements IdiomDecision {
        }
    }

    /** What one idiom name resolves to. The set is closed. */
    private sealed interface IdiomLookup permits IdiomLookup.Declared, IdiomLookup.Undeclared,
            IdiomLookup.MissingReplacement {

        /** @param decision how the span renders */
        record Declared(IdiomDecision decision) implements IdiomLookup {
        }

        /** The profile declares no such idiom, so the span renders its canonical text. */
        record Undeclared() implements IdiomLookup {
        }

        /** The idiom is a rewrite without a replacement. */
        record MissingReplacement() implements IdiomLookup {
        }
    }

    /** The outcome of resolving one placeholder body. */
    private sealed interface Resolution permits Resolution.Resolved, Resolution.Unresolvable {

        record Resolved(String value) implements Resolution {
        }

        record Unresolvable(RenderOutcome.RenderRefusal.Reason reason) implements Resolution {
        }
    }
}
