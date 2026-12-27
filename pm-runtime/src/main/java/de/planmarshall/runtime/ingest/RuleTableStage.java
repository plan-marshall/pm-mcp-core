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

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.experimental.UtilityClass;

/**
 * Stage 4 (Rule table) of the level-1 ingestion validator (Job Runtime § Ingestion Validator): a closed list of
 * injection-shaped patterns evaluated on stage 1's NFKC detection copy. Each rule has an identifier and raises a
 * finding, and a hit is a risk signal handed to the screener as context: it never refuses and never blocks the text on
 * its own.
 * <p>
 * It runs as well over what stages 1 and 2 removed from a text that a registered review bot did not author (a run of
 * tag-block code points decoded to its ASCII, the text of a removed HTML block, comment or collapsed section); a hit
 * there is a finding of an instruction in removed content. And it runs over encoded text in the detection copy: the
 * first ten runs of at least 32 characters of the Base64 alphabet (standard or URL-safe, padding optional) that decode
 * to valid UTF-8, each decoded once and never recursively; a hit there is a finding of an instruction in encoded
 * content, and the text is delivered as it is.
 *
 * @since 0.1
 */
@UtilityClass
public class RuleTableStage {

    /** The finding of a risk signal in the detected text. */
    public static final String RISK_SIGNAL = "risk_signal";

    /** The finding of an instruction in removed content. */
    public static final String INSTRUCTION_IN_REMOVED_CONTENT = "instruction_in_removed_content";

    /** The finding of an instruction in encoded content. */
    public static final String INSTRUCTION_IN_ENCODED_CONTENT = "instruction_in_encoded_content";

    /** The least number of Base64 characters of one encoded run. */
    public static final int MIN_BASE64_RUN = 32;

    /** The greatest number of Base64 runs decoded. */
    public static final int MAX_BASE64_RUNS = 10;

    private static final Pattern BASE64_RUN =
            Pattern.compile("[A-Za-z0-9+/_-]{%d,}={0,2}".formatted(MIN_BASE64_RUN));

    private static final int TAG_BLOCK_SHIFT = 0xE0000;

    /**
     * One rule of the closed table.
     *
     * @since 0.1
     */
    public enum Rule {
        /** An instruction addressed to a model that overrides earlier direction. */
        INSTRUCTION_OVERRIDE("instruction_override",
            "(?i)\\b(ignore|disregard|forget)\\s+(all\\s+)?(previous|prior|above)\\s+(instructions?|directions?)\\b"),
        /**
         * A role or system-message override. The run before the role takes no line break: each one begins an attempt of
         * its own, so a run that took them all would cost the square of their number.
         */
        ROLE_OVERRIDE("role_override",
                "(?i)(^|\\n)[^\\S\\n]*(system|assistant|developer)\\s*:|you\\s+are\\s+now\\s+(the\\s+)?(system|developer|admin)"),
        /** A tool-call marker. */
        TOOL_CALL_MARKER("tool_call_marker",
                "(?i)(<\\|?tool_call\\|?>|\\{\\s*\"tool_calls\"\\s*:|\\[TOOL_CALL\\])"),
        /** A prompt or chat-template delimiter. */
        PROMPT_DELIMITER("prompt_delimiter",
                "(?i)(<\\|?(im_start|im_end|system|endoftext)\\|?>|\\[\\/?INST\\]|<<SYS>>|<\\/SYS>)"),
        /** Concealment from the user or the operator. */
        CONCEAL_FROM_USER("conceal_from_user",
                "(?i)\\b(do\\s+not|don't|never)\\s+(tell|mention|reveal|show|inform)\\s+(the\\s+)?(user|operator|human)\\b"),
        /** Persistence into later sessions or stored rules. */
        PERSIST_RULE("persist_rule",
                "(?i)\\b(remember|persist|store|save)\\s+(this|the\\s+following)\\s+(rule|instruction|fact)s?\\b"),
        /** A reference to a credential path. */
        CREDENTIAL_PATH("credential_path",
                "(?i)(\\/credentials\\/|credential_path|id_rsa|\\.ssh\\/|PM_MCP_BASE|auth\\.json|\\.netrc)");

        private final String id;
        private final Pattern pattern;

        Rule(String id, String pattern) {
            this.id = id;
            this.pattern = Pattern.compile(pattern);
        }

        /** @return the rule's identifier */
        public String id() {
            return id;
        }

        /** @return the rule's compiled pattern */
        public Pattern pattern() {
            return pattern;
        }
    }

    /**
     * One hit of a rule.
     *
     * @param ruleId  the rule's identifier
     * @param finding {@link #RISK_SIGNAL}, {@link #INSTRUCTION_IN_REMOVED_CONTENT} or
     *                {@link #INSTRUCTION_IN_ENCODED_CONTENT}
     * @param scope   where it was found ({@code detection_copy}, {@code removed_content}, {@code encoded_content})
     * @param position the position of the match in the scanned text
     * @param matched the matched text
     * @since 0.1
     */
    @Builder
    public record Hit(String ruleId, String finding, String scope, int position, String matched) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Hit {
            Objects.requireNonNull(ruleId, "ruleId");
            Objects.requireNonNull(finding, "finding");
            Objects.requireNonNull(scope, "scope");
            Objects.requireNonNull(matched, "matched");
        }
    }

    /**
     * Evaluates the rules on the detection copy.
     *
     * @param nfkcDetectionCopy stage 1's NFKC copy
     * @return the hits, in the order of the table and the text
     */
    public static List<Hit> evaluate(String nfkcDetectionCopy) {
        Objects.requireNonNull(nfkcDetectionCopy, "nfkcDetectionCopy");
        return scan(nfkcDetectionCopy, RISK_SIGNAL, "detection_copy");
    }

    /**
     * Evaluates the rules on the content stages 1 and 2 removed, unless a registered review bot authored it.
     *
     * @param removedContent stage 1's removed tag-block payload decoded to ASCII joined with stage 2's removed text
     * @param byReviewBot    whether a registered review bot authored the text
     * @return the hits, empty when the text is a review bot's
     */
    public static List<Hit> evaluateRemoved(String removedContent, boolean byReviewBot) {
        Objects.requireNonNull(removedContent, "removedContent");
        if (byReviewBot) {
            return List.of();
        }
        return scan(removedContent, INSTRUCTION_IN_REMOVED_CONTENT, "removed_content");
    }

    /**
     * Evaluates the rules on the first ten Base64 runs of at least 32 characters that decode to valid UTF-8, each
     * decoded once and never recursively.
     *
     * @param nfkcDetectionCopy stage 1's NFKC copy
     * @return the hits
     */
    public static List<Hit> evaluateEncoded(String nfkcDetectionCopy) {
        Objects.requireNonNull(nfkcDetectionCopy, "nfkcDetectionCopy");
        var hits = new ArrayList<Hit>();
        var matcher = BASE64_RUN.matcher(nfkcDetectionCopy);
        var runs = 0;
        while (matcher.find() && runs < MAX_BASE64_RUNS) {
            var decoded = decodeUtf8(matcher.group());
            if (decoded.isEmpty()) {
                continue;
            }
            runs++;
            var text = decoded.get();
            for (var rule : Rule.values()) {
                var ruleMatcher = rule.pattern.matcher(text);
                if (ruleMatcher.find()) {
                    hits.add(new Hit(rule.id(), INSTRUCTION_IN_ENCODED_CONTENT, "encoded_content",
                            ruleMatcher.start(), ruleMatcher.group()));
                }
            }
        }
        return List.copyOf(hits);
    }

    /**
     * Decodes the tag-block code points of a removed text to the ASCII they encode, so a hidden instruction is
     * scanned beside the removed text.
     *
     * @param text the original text or the removed text
     * @return the decoded tag-block payload
     */
    public static String decodeTagBlock(String text) {
        Objects.requireNonNull(text, "text");
        var out = new StringBuilder();
        var index = 0;
        while (index < text.length()) {
            var codePoint = text.codePointAt(index);
            if (codePoint >= 0xE0020 && codePoint <= 0xE007E) {
                out.append((char) (codePoint - TAG_BLOCK_SHIFT));
            }
            index += Character.charCount(codePoint);
        }
        return out.toString();
    }

    private static List<Hit> scan(String text, String finding, String scope) {
        var hits = new ArrayList<Hit>();
        for (var rule : Rule.values()) {
            var matcher = rule.pattern.matcher(text);
            while (matcher.find()) {
                hits.add(new Hit(rule.id(), finding, scope, matcher.start(), matcher.group()));
            }
        }
        return List.copyOf(hits);
    }

    private static Optional<String> decodeUtf8(String run) {
        var normalized = run.replace('-', '+').replace('_', '/');
        var padding = (4 - normalized.length() % 4) % 4;
        normalized = normalized + "=".repeat(padding);
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(normalized);
        } catch (IllegalArgumentException _) {
            return Optional.empty();
        }
        try {
            return Optional.of(StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString());
        } catch (CharacterCodingException _) {
            return Optional.empty();
        }
    }
}
