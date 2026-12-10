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
 * output (Rendering Invariant 1).
 * <p>
 * A section a technique guards is written between {@code {{#technique:<id>}}} and {@code {{/technique}}}. When the
 * {@link TechniqueStates} of the project say the technique is met, the span renders as it stands; when they do not, the
 * marker {@value #TECHNIQUE_NOT_ADOPTED_MARKER} takes the span's place (Rendering Invariant 6), and because the marker is
 * part of the rendered bytes the digest reflects the precondition result.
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
    private static final String SKILL_URI_SLOT = "{{uri}}";
    private static final String TOOLS = "tools";
    private static final String SKILL_LOADING = "skill_loading";
    private static final String LOAD_DIRECTIVE_TEMPLATE = "load_directive_template";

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
        for (var index = 0; index < segments.size(); index++) {
            if (segments.get(index) instanceof Segment.Placeholder(String token, String body)) {
                switch (resolve(document, body)) {
                    case Resolution.Resolved(String value) -> resolved[index] = value;
                    case Resolution.Unresolvable(var reason) -> {
                        return refuse(refusal(templateName, token, reason));
                    }
                }
            }
        }
        refused = structure(templateName, segments);
        if (refused.isPresent()) {
            return refuse(refused.get());
        }
        var emitted = emit(segments, resolved, techniques);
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
        return close < 0 ? emitted.substring(open) : emitted.substring(open, close + CLOSE.length());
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
        return Optional.of(refusal(templateName, template.substring(open),
                RenderOutcome.RenderRefusal.Reason.UNCLOSED_TOKEN));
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
            return malformedSection(templateName, new Segment.TechniqueOpen(token, technique));
        }
        segments.add(new Segment.TechniqueOpen(token, technique));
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

    /** Checks that the guarded-section markers close once, in order, and never nest. */
    private static Optional<RenderOutcome.RenderRefusal> structure(String templateName, List<Segment> segments) {
        var open = Optional.<Segment.TechniqueOpen>empty();
        for (var segment : segments) {
            if (segment instanceof Segment.TechniqueOpen techniqueOpen) {
                if (open.isPresent()) {
                    return malformedSection(templateName, techniqueOpen);
                }
                open = Optional.of(techniqueOpen);
            } else if (segment instanceof Segment.TechniqueClose techniqueClose) {
                if (open.isEmpty()) {
                    return malformedSection(templateName, techniqueClose);
                }
                open = Optional.empty();
            }
        }
        if (open.isPresent()) {
            return malformedSection(templateName, open.get());
        }
        return Optional.empty();
    }

    private static Optional<RenderOutcome.RenderRefusal> malformedSection(String templateName, Segment segment) {
        return Optional.of(refusal(templateName, segment.token(),
                RenderOutcome.RenderRefusal.Reason.MALFORMED_TECHNIQUE_SECTION));
    }

    /** Emits the segments, replacing an unadopted guarded span by its marker and suppressing its inner text. */
    private static String emit(List<Segment> segments, String[] resolved, TechniqueStates techniques) {
        var output = new StringBuilder();
        var suppressed = false;
        for (var index = 0; index < segments.size(); index++) {
            switch (segments.get(index)) {
                case Segment.Text(String text) -> output.append(suppressed ? "" : text);
                case Segment.Placeholder _ -> output.append(suppressed ? "" : resolved[index]);
                case Segment.TechniqueOpen(_, String technique) -> suppressed = adopt(technique, output, techniques,
                        suppressed);
                case Segment.TechniqueClose _ -> suppressed = false;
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

    private static RenderOutcome.RenderRefusal refuse(RenderOutcome.RenderRefusal refusal) {
        LOGGER.error(ERROR.TEMPLATE_DEFECT, refusal.template(), refusal.token(), refusal.reason().code());
        return refusal;
    }

    private static RenderOutcome.RenderRefusal refusal(String templateName, String token,
            RenderOutcome.RenderRefusal.Reason reason) {
        return new RenderOutcome.RenderRefusal(templateName, token, reason);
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
            Segment.TechniqueClose {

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
    }

    /** The outcome of resolving one placeholder body. */
    private sealed interface Resolution permits Resolution.Resolved, Resolution.Unresolvable {

        record Resolved(String value) implements Resolution {
        }

        record Unresolvable(RenderOutcome.RenderRefusal.Reason reason) implements Resolution {
        }
    }
}
