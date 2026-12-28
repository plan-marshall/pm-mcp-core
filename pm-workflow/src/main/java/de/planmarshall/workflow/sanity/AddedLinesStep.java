/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.sanity;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;


import lombok.Builder;

import de.planmarshall.core.text.HiddenCharacters;
import de.planmarshall.core.text.LedgerTextCheck;

/**
 * The {@code added-lines} step of the sanity check (Phase Workflows § Sanity Check, Steps, {@code added-lines}): the
 * mandatory step over every text file's added lines.
 * <p>
 * The step runs three stages over the values of the run's git {@link SanityRun.Input}:
 * <ul>
 * <li><em>Hidden characters</em>: the table of {@code HiddenCharacters} (the same table the ledger text check uses),
 * detected and never removed; a variation selector or zero-width joiner inside an emoji sequence and a byte-order mark
 * at the start of a file are no item, and an escape sequence spelling a code point in source text is no occurrence.
 * Each added line that holds one is one item of kind {@code hidden_characters}, naming the code points and their
 * positions. The ledger's free text keeps the table's full refusal with no exception ({@code LedgerTextCheck}); the
 * emoji-sequence exception belongs to the sanity check's added lines alone.</li>
 * <li><em>Instructions to a model</em>: the instruction-rule table over the NFKC copy of each added line through the
 * {@link SanityRun.InstructionRules} port, run only in a plan that read untrusted text. A hit is an item of kind
 * {@code model_instruction} naming the rule.</li>
 * <li><em>Credential-shaped values</em>: the lines each commit of {@code base_ref..HEAD} adds and each commit message,
 * scanned for a token of the compiled {@link #PROVIDER_PREFIXES} table, the header line of a PEM private key and the
 * exact values of the redaction registry. A hit is an item of kind {@code credential_shaped} naming the pattern and
 * the file and line or the commit, and never carrying the value. A prefix without a value of its format and a value of
 * the documented {@link #DOCUMENTED_EXAMPLES} set are no item.</li>
 * </ul>
 * A scan of every commit rather than only the final tree keeps a value one commit adds and a later one removes visible.
 * <p>
 * The key of every item digests the redacted line and never carries a line number, which a later commit shifts; equal
 * lines of one file are told apart by their occurrence.
 * <p>
 * An unreadable git input, or an untrusted-text plan with no instruction-rule port, is {@code indeterminate}.
 *
 * @since 0.1
 */
public final class AddedLinesStep implements SanityStep {

    /** The step id. */
    public static final String STEP_ID = "added-lines";

    /** The item kind of a hidden-character occurrence. */
    public static final String KIND_HIDDEN_CHARACTERS = "hidden_characters";

    /** The item kind of an instruction to a model. */
    public static final String KIND_MODEL_INSTRUCTION = "model_instruction";

    /** The item kind of a credential-shaped value. */
    public static final String KIND_CREDENTIAL_SHAPED = "credential_shaped";

    /** The pattern name of the header line of a PEM private key. */
    public static final String PATTERN_PEM_PRIVATE_KEY = "pem_private_key";

    /** The pattern name of an exact value of the redaction registry. */
    public static final String PATTERN_REDACTION_REGISTRY = "redaction_registry";

    /**
     * One provider-prefix entry of the compiled credential pattern table: the pattern name, the literal prefix, the
     * length of the value that must follow it, and the alphabet as a regular-expression character-class body.
     *
     * @param name     the pattern name the item names
     * @param prefix   the literal provider prefix
     * @param length   how many characters of the alphabet must follow the prefix
     * @param alphabet the alphabet of those characters, as a regular-expression character-class body
     * @since 0.1
     */
    @Builder
    public record ProviderPrefix(String name, String prefix, int length, String alphabet) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public ProviderPrefix {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(prefix, "prefix");
            Objects.requireNonNull(alphabet, "alphabet");
        }
    }

    /** The pattern name of the GitHub token prefixes. */
    private static final String GITHUB_TOKEN = "github_token";

    /** The pattern name of the Slack token prefixes. */
    private static final String SLACK_TOKEN = "slack_token";

    private static final String EXAMPLE = "example";
    private static final String REDACTED = "[redacted]";
    private static final String ALPHANUMERIC = "A-Za-z0-9";
    private static final String ALPHANUMERIC_HYPHEN = "A-Za-z0-9-";
    private static final String ALPHANUMERIC_UNDERSCORE_HYPHEN = "A-Za-z0-9_-";

    /**
     * The compiled provider-prefix table: each prefix with the length and alphabet of the value that follows it. The
     * GitHub classic tokens ({@code ghp_}, {@code gho_}, {@code ghu_}, {@code ghs_}, {@code ghr_}) take 36
     * alphanumerics; {@code github_pat_} 82 characters of alphanumerics and underscore; {@code glpat-} 20 characters of
     * alphanumerics, underscore and hyphen; {@code sk-ant-} at least 40 characters of alphanumerics, underscore and
     * hyphen; the AWS access key ids {@code AKIA} and {@code ASIA} 16 upper-case alphanumerics; {@code npm_} 36
     * alphanumerics; {@code AIza} 35 characters of alphanumerics, underscore and hyphen; and the Slack tokens
     * {@code xoxb-}, {@code xoxp-}, {@code xoxa-}, {@code xoxr-} and {@code xoxs-} 20 characters of alphanumerics and
     * hyphen.
     */
    public static final List<ProviderPrefix> PROVIDER_PREFIXES = List.of(
            new ProviderPrefix(GITHUB_TOKEN, "ghp_", 36, ALPHANUMERIC),
            new ProviderPrefix(GITHUB_TOKEN, "gho_", 36, ALPHANUMERIC),
            new ProviderPrefix(GITHUB_TOKEN, "ghu_", 36, ALPHANUMERIC),
            new ProviderPrefix(GITHUB_TOKEN, "ghs_", 36, ALPHANUMERIC),
            new ProviderPrefix(GITHUB_TOKEN, "ghr_", 36, ALPHANUMERIC),
            new ProviderPrefix("github_fine_grained_pat", "github_pat_", 82, "A-Za-z0-9_"),
            new ProviderPrefix("gitlab_pat", "glpat-", 20, ALPHANUMERIC_UNDERSCORE_HYPHEN),
            new ProviderPrefix("anthropic_key", "sk-ant-", 40, ALPHANUMERIC_UNDERSCORE_HYPHEN),
            new ProviderPrefix("aws_access_key_id", "AKIA", 16, "A-Z0-9"),
            new ProviderPrefix("aws_temporary_access_key_id", "ASIA", 16, "A-Z0-9"),
            new ProviderPrefix("npm_token", "npm_", 36, ALPHANUMERIC),
            new ProviderPrefix("google_api_key", "AIza", 35, ALPHANUMERIC_UNDERSCORE_HYPHEN),
            new ProviderPrefix(SLACK_TOKEN, "xoxb-", 20, ALPHANUMERIC_HYPHEN),
            new ProviderPrefix(SLACK_TOKEN, "xoxp-", 20, ALPHANUMERIC_HYPHEN),
            new ProviderPrefix(SLACK_TOKEN, "xoxa-", 20, ALPHANUMERIC_HYPHEN),
            new ProviderPrefix(SLACK_TOKEN, "xoxr-", 20, ALPHANUMERIC_HYPHEN),
            new ProviderPrefix(SLACK_TOKEN, "xoxs-", 20, ALPHANUMERIC_HYPHEN));

    /**
     * The documented example values of the pattern table (AWS's own {@code AKIAIOSFODNN7EXAMPLE} among them), which
     * are no item: they are published samples, not a credential.
     */
    public static final Set<String> DOCUMENTED_EXAMPLES = Set.of(
            "AKIAIOSFODNN7EXAMPLE",
            "ghp_" + EXAMPLE.repeat(5) + "a",
            "github_pat_" + EXAMPLE.repeat(12),
            "glpat-" + EXAMPLE.repeat(3),
            "sk-ant-" + EXAMPLE.repeat(6),
            "npm_" + EXAMPLE.repeat(5) + "a",
            "AIza" + EXAMPLE.repeat(5),
            "xoxb-" + EXAMPLE.repeat(3));

    private static final Pattern PEM_PRIVATE_KEY_HEADER = Pattern.compile(
            "-----BEGIN [A-Z0-9 ]*PRIVATE KEY(?: BLOCK)?-----");

    private static final List<CompiledPrefix> COMPILED_PREFIXES = compile();

    private record CompiledPrefix(String name, Pattern pattern) {
    }

    private static List<CompiledPrefix> compile() {
        var compiled = new ArrayList<CompiledPrefix>();
        for (var entry : PROVIDER_PREFIXES) {
            compiled.add(new CompiledPrefix(entry.name(), Pattern.compile(
                    Pattern.quote(entry.prefix()) + "[" + entry.alphabet() + "]{" + entry.length() + ",}")));
        }
        return List.copyOf(compiled);
    }

    @Override
    public String id() {
        return STEP_ID;
    }

    @Override
    public SanityStepResult run(SanityRun.Input input) {
        Objects.requireNonNull(input, "input");
        if (!input.git().readable()) {
            return SanityStepResult.indeterminate(STEP_ID, input.git().unreadable());
        }
        if (input.readUntrustedText() && input.instructionRules() == null) {
            return SanityStepResult.indeterminate(STEP_ID,
                    "the instruction-rule port is missing for a plan that read untrusted text");
        }
        var items = new LinkedHashMap<String, SanityItem>();
        var occurrences = new HashMap<String, Integer>();
        markAddedLines(items, occurrences, input);
        markCommits(items, occurrences, input);
        return items.isEmpty() ? SanityStepResult.clean(STEP_ID)
                : SanityStepResult.items(STEP_ID, List.copyOf(items.values()));
    }

    private static void markAddedLines(LinkedHashMap<String, SanityItem> items, Map<String, Integer> occurrences,
            SanityRun.Input input) {
        for (var file : input.git().files()) {
            var pathDigest = SanityRun.digest(file.path());
            var displayPath = redactedDisplayPath(file.path(), input);
            for (var line : file.lines()) {
                addHiddenCharacters(items, occurrences, input, pathDigest, displayPath, line);
                if (input.readUntrustedText()) {
                    addInstructions(items, occurrences, input, pathDigest, displayPath, line);
                }
            }
        }
    }

    /**
     * Marks the credential-shaped lines and messages of the commits in the order {@link SanityRun.GitInput#commits()}
     * hands them in, oldest first: the first equal redacted line keeps its key and each later one is numbered.
     */
    private static void markCommits(LinkedHashMap<String, SanityItem> items, Map<String, Integer> occurrences,
            SanityRun.Input input) {
        var commits = input.git().commits();
        for (var commitIndex = 0; commitIndex < commits.size(); commitIndex++) {
            var commit = commits.get(commitIndex);
            for (var file : commit.files()) {
                var displayPath = redactedDisplayPath(file.path(), input);
                var pathDigest = SanityRun.digest(file.path());
                for (var line : file.lines()) {
                    // the key holds no commit id, no line number and no digest of the credential-bearing text: a
                    // rebase and lines inserted above keep it, a changed redacted line changes it
                    var identity = "line:" + pathDigest + ":" + redactedDigest(line, input);
                    addCredentialShaped(items, occurrences, input, line.text(),
                            displayPath + ":" + line.line() + " (commit " + commit.commit() + ")", identity);
                }
            }
            var redactedMessage = redactedDisplayPath(commit.message(), input);
            var messageIdentity = "message:" + SanityRun.digest(redactedMessage);
            addCredentialShaped(items, occurrences, input, commit.message(), "commit message of " + commit.commit(),
                    messageIdentity);
        }
    }

    /** The digest a key carries of a line: over the redacted text, because a digest of a weak secret can be guessed. */
    static String redactedDigest(SanityRun.AddedLine line, SanityRun.Input input) {
        return SanityRun.digest(redactedDisplayPath(line.text(), input));
    }

    private static String distinguish(Map<String, Integer> occurrences, String baseIdentity) {
        var count = occurrences.merge(baseIdentity, 1, Integer::sum);
        return count == 1 ? baseIdentity : baseIdentity + "#" + count;
    }

    private record Span(int start, int end) {
    }

    static String redactedDisplayPath(String text, SanityRun.Input input) {
        var spans = redactionSpans(text, input);
        if (spans.isEmpty()) {
            return text;
        }
        var merged = mergeSpans(spans);
        var result = new StringBuilder();
        var cursor = 0;
        for (var span : merged) {
            result.append(text, cursor, span.start()).append(REDACTED);
            cursor = span.end();
        }
        return result.append(text, cursor, text.length()).toString();
    }

    private static List<Span> redactionSpans(String text, SanityRun.Input input) {
        var spans = new ArrayList<Span>();
        for (var value : input.redactionValues()) {
            if (value != null && !value.isEmpty()) {
                addValueSpans(spans, text, value);
            }
        }
        for (var compiled : COMPILED_PREFIXES) {
            addPatternSpans(spans, compiled.pattern(), text);
        }
        addPatternSpans(spans, PEM_PRIVATE_KEY_HEADER, text);
        return spans;
    }

    private static void addValueSpans(List<Span> spans, String text, String value) {
        var from = 0;
        while (from <= text.length() - value.length()) {
            var at = text.indexOf(value, from);
            if (at < 0) {
                break;
            }
            spans.add(new Span(at, at + value.length()));
            from = at + 1;
        }
    }

    private static void addPatternSpans(List<Span> spans, Pattern pattern, String text) {
        var matcher = pattern.matcher(text);
        while (matcher.find()) {
            spans.add(new Span(matcher.start(), matcher.end()));
        }
    }

    private static List<Span> mergeSpans(List<Span> spans) {
        spans.sort(Comparator.comparingInt(Span::start).thenComparingInt(Span::end));
        var merged = new ArrayList<Span>();
        for (var span : spans) {
            if (!merged.isEmpty() && span.start() <= merged.getLast().end()) {
                var last = merged.getLast();
                merged.set(merged.size() - 1, new Span(last.start(), Math.max(last.end(), span.end())));
            } else {
                merged.add(span);
            }
        }
        return List.copyOf(merged);
    }

    private static final int ZERO_WIDTH_JOINER = 0x200D;

    private static void addHiddenCharacters(LinkedHashMap<String, SanityItem> items, Map<String, Integer> occurrences,
            SanityRun.Input input, String pathDigest, String displayPath, SanityRun.AddedLine line) {
        var codePoints = line.text().codePoints().toArray();
        var hidden = LedgerTextCheck.hiddenOccurrences(line.text()).stream()
                .filter(occurrence -> !insideEmojiSequence(codePoints, occurrence))
                .filter(occurrence -> !isFileStartByteOrderMark(line, occurrence)).toList();
        if (hidden.isEmpty()) {
            return;
        }
        var named = new ArrayList<String>();
        for (var occurrence : hidden) {
            named.add("%s U+%04X at %d".formatted(occurrence.kind().wireName(), occurrence.codePoint(),
                    occurrence.position()));
        }
        var identity = distinguish(occurrences,
                "hidden-characters:" + pathDigest + ":" + redactedDigest(line, input));
        var item = SanityItem.of(STEP_ID, identity, KIND_HIDDEN_CHARACTERS,
                LedgerTextCheck.INVALID_LINK_ARGS + ": " + LedgerTextCheck.HIDDEN_CHARACTERS + " "
                        + displayPath + ":" + line.line() + " " + String.join(", ", named),
                false);
        items.putIfAbsent(item.key(), item);
    }

    private static boolean insideEmojiSequence(int[] codePoints, HiddenCharacters.Occurrence occurrence) {
        var position = occurrence.position();
        if (position == 0) {
            return false;
        }
        var previous = codePoints[position - 1];
        if (occurrence.kind() == HiddenCharacters.Kind.VARIATION_SELECTOR) {
            return isEmojiVariationSelector(occurrence.codePoint())
                    && isVariationSelectorBase(codePoints, position, previous);
        }
        if (occurrence.codePoint() != ZERO_WIDTH_JOINER) {
            return false;
        }
        if (!isEmojiBase(previous)) {
            if (!isEmojiVariationSelector(previous) || position < 2) {
                return false;
            }
            previous = codePoints[position - 2];
            if (!isEmojiBase(previous)) {
                return false;
            }
        }
        if (position + 1 >= codePoints.length) {
            return false;
        }
        return isEmojiBase(codePoints[position + 1]);
    }

    private static boolean isEmojiVariationSelector(int codePoint) {
        return codePoint == 0xFE0E || codePoint == 0xFE0F;
    }

    private static boolean isVariationSelectorBase(int[] codePoints, int position, int previous) {
        if (isEmojiBase(previous) || previous == 0xA9 || previous == 0xAE) {
            return true;
        }
        var keycapBase = (previous >= '0' && previous <= '9') || previous == '#' || previous == '*';
        return keycapBase && position + 1 < codePoints.length && codePoints[position + 1] == 0x20E3;
    }

    private static boolean isEmojiBase(int codePoint) {
        // Character.isEmoji is true for digits, '#', '*' and the copyright/registered signs; they are no joiner base
        if ((codePoint >= '0' && codePoint <= '9') || codePoint == '#' || codePoint == '*'
                || codePoint == 0xA9 || codePoint == 0xAE) {
            return false;
        }
        return Character.isExtendedPictographic(codePoint) || Character.isEmojiModifierBase(codePoint)
                || Character.isEmojiPresentation(codePoint);
    }

    private static boolean isFileStartByteOrderMark(SanityRun.AddedLine line,
            HiddenCharacters.Occurrence occurrence) {
        return line.line() == 1 && occurrence.position() == 0 && occurrence.codePoint() == 0xFEFF;
    }

    private static void addInstructions(LinkedHashMap<String, SanityItem> items, Map<String, Integer> occurrences,
            SanityRun.Input input, String pathDigest, String displayPath, SanityRun.AddedLine line) {
        var lineDigest = redactedDigest(line, input);
        var nfkc = Normalizer.normalize(line.text(), Normalizer.Form.NFKC);
        for (var rule : input.instructionRules().match(nfkc)) {
            if (rule == null) {
                continue;
            }
            var identity = distinguish(occurrences,
                    "model-instruction:" + pathDigest + ":" + lineDigest + ":" + rule);
            var item = SanityItem.of(STEP_ID, identity,
                    KIND_MODEL_INSTRUCTION, rule + " in " + displayPath + ":" + line.line(), false);
            items.putIfAbsent(item.key(), item);
        }
    }

    private static void addCredentialShaped(LinkedHashMap<String, SanityItem> items, Map<String, Integer> occurrences,
            SanityRun.Input input, String text, String location, String identity) {
        for (var pattern : credentialPatterns(text, input)) {
            // counted per pattern: a line another pattern matches does not number this one
            var distinguished = distinguish(occurrences, "credential-shaped:" + pattern + ":" + identity);
            var item = SanityItem.of(STEP_ID, distinguished, KIND_CREDENTIAL_SHAPED, pattern + " in " + location,
                    false);
            items.putIfAbsent(item.key(), item);
        }
    }

    /** The names of the patterns that find a credential in the text, each once, in the order of the table. */
    private static Set<String> credentialPatterns(String text, SanityRun.Input input) {
        var found = new LinkedHashSet<String>();
        for (var compiled : COMPILED_PREFIXES) {
            if (compiled.pattern().matcher(text).results()
                    .anyMatch(match -> !DOCUMENTED_EXAMPLES.contains(match.group()))) {
                found.add(compiled.name());
            }
        }
        if (PEM_PRIVATE_KEY_HEADER.matcher(text).find()) {
            found.add(PATTERN_PEM_PRIVATE_KEY);
        }
        if (input.redactionValues().stream().anyMatch(value -> !value.isEmpty() && text.contains(value))) {
            found.add(PATTERN_REDACTION_REGISTRY);
        }
        return found;
    }
}
