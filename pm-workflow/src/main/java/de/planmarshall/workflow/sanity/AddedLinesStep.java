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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

import de.planmarshall.core.text.HiddenCharacters;
import lombok.Builder;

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
 * An unreadable git input, or an untrusted-text plan with no instruction-rule port, is {@code indeterminate}.
 *
 * @since 0.1
 */
public final class AddedLinesStep implements SanityStep {

    /** The step id. */
    public static final String ID = "added-lines";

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
            new ProviderPrefix("github_token", "ghp_", 36, "A-Za-z0-9"),
            new ProviderPrefix("github_token", "gho_", 36, "A-Za-z0-9"),
            new ProviderPrefix("github_token", "ghu_", 36, "A-Za-z0-9"),
            new ProviderPrefix("github_token", "ghs_", 36, "A-Za-z0-9"),
            new ProviderPrefix("github_token", "ghr_", 36, "A-Za-z0-9"),
            new ProviderPrefix("github_fine_grained_pat", "github_pat_", 82, "A-Za-z0-9_"),
            new ProviderPrefix("gitlab_pat", "glpat-", 20, "A-Za-z0-9_-"),
            new ProviderPrefix("anthropic_key", "sk-ant-", 40, "A-Za-z0-9_-"),
            new ProviderPrefix("aws_access_key_id", "AKIA", 16, "A-Z0-9"),
            new ProviderPrefix("aws_temporary_access_key_id", "ASIA", 16, "A-Z0-9"),
            new ProviderPrefix("npm_token", "npm_", 36, "A-Za-z0-9"),
            new ProviderPrefix("google_api_key", "AIza", 35, "A-Za-z0-9_-"),
            new ProviderPrefix("slack_token", "xoxb-", 20, "A-Za-z0-9-"),
            new ProviderPrefix("slack_token", "xoxp-", 20, "A-Za-z0-9-"),
            new ProviderPrefix("slack_token", "xoxa-", 20, "A-Za-z0-9-"),
            new ProviderPrefix("slack_token", "xoxr-", 20, "A-Za-z0-9-"),
            new ProviderPrefix("slack_token", "xoxs-", 20, "A-Za-z0-9-"));

    /**
     * The documented example values of the pattern table (AWS's own {@code AKIAIOSFODNN7EXAMPLE} among them), which
     * are no item: they are published samples, not a credential.
     */
    public static final Set<String> DOCUMENTED_EXAMPLES = Set.of(
            "AKIAIOSFODNN7EXAMPLE",
            "ghp_exampleexampleexampleexampleexamplea",
            "github_pat_" + "example".repeat(12),
            "glpat-exampleexampleexample",
            "sk-ant-" + "example".repeat(6),
            "npm_" + "example".repeat(5) + "a",
            "AIza" + "example".repeat(5),
            "xoxb-exampleexampleexample");

    private static final Pattern PEM_PRIVATE_KEY_HEADER = Pattern.compile(
            "-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY(?: BLOCK)?-----");

    private static final List<CompiledPrefix> COMPILED_PREFIXES = compile();

    private record CompiledPrefix(String name, Pattern pattern) {
    }

    private static List<CompiledPrefix> compile() {
        var compiled = new ArrayList<CompiledPrefix>();
        for (var entry : PROVIDER_PREFIXES) {
            compiled.add(new CompiledPrefix(entry.name(), Pattern.compile(
                    Pattern.quote(entry.prefix()) + "[" + entry.alphabet() + "]{" + entry.length() + "}")));
        }
        return List.copyOf(compiled);
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public SanityStepResult run(SanityRun.Input input) {
        Objects.requireNonNull(input, "input");
        if (!input.git().readable()) {
            return SanityStepResult.indeterminate(ID, input.git().unreadable());
        }
        if (input.readUntrustedText() && input.instructionRules() == null) {
            return SanityStepResult.indeterminate(ID,
                    "the instruction-rule port is missing for a plan that read untrusted text");
        }
        var items = new LinkedHashMap<String, SanityItem>();
        for (var file : input.git().files()) {
            for (var line : file.lines()) {
                addHiddenCharacters(items, file.path(), line);
                if (input.readUntrustedText()) {
                    addInstructions(items, input, file.path(), line);
                }
            }
        }
        for (var commit : input.git().commits()) {
            for (var file : commit.files()) {
                for (var line : file.lines()) {
                    addCredentialShaped(items, input, line.text(),
                            file.path() + ":" + line.line() + " (commit " + commit.commit() + ")",
                            "line:" + commit.commit() + ":" + file.path() + ":" + SanityRun.digest(line.text()));
                }
            }
            addCredentialShaped(items, input, commit.message(), "commit message of " + commit.commit(),
                    "message:" + commit.commit() + ":" + SanityRun.digest(commit.message()));
        }
        return items.isEmpty() ? SanityStepResult.clean(ID)
                : SanityStepResult.items(ID, List.copyOf(items.values()));
    }

    private static final int ZERO_WIDTH_JOINER = 0x200D;

    private static void addHiddenCharacters(LinkedHashMap<String, SanityItem> items, String path,
            SanityRun.AddedLine line) {
        var occurrences = HiddenCharacters.detect(line.text()).stream()
                .filter(occurrence -> !insideEmojiSequence(line.text(), occurrence))
                .filter(occurrence -> !isFileStartByteOrderMark(line, occurrence)).toList();
        if (occurrences.isEmpty()) {
            return;
        }
        var named = new ArrayList<String>();
        for (var occurrence : occurrences) {
            named.add("U+%04X at %d".formatted(occurrence.codePoint(), occurrence.position()));
        }
        var item = SanityItem.of(ID, "hidden-characters:" + path + ":" + SanityRun.digest(line.text()),
                KIND_HIDDEN_CHARACTERS, path + ":" + line.line() + " " + String.join(", ", named), false);
        items.putIfAbsent(item.key(), item);
    }

    private static boolean insideEmojiSequence(String text, HiddenCharacters.Occurrence occurrence) {
        var variationSelector = occurrence.kind() == HiddenCharacters.Kind.VARIATION_SELECTOR;
        var joiner = occurrence.codePoint() == ZERO_WIDTH_JOINER;
        if (!variationSelector && !joiner) {
            return false;
        }
        var position = occurrence.position();
        if (position == 0) {
            return false;
        }
        var previous = text.codePointBefore(text.offsetByCodePoints(0, position));
        if (!joiner) {
            return isEmojiBase(previous);
        }
        var length = text.codePointCount(0, text.length());
        if (position + 1 >= length) {
            return false;
        }
        var next = text.codePointAt(text.offsetByCodePoints(0, position + 1));
        return isEmojiBase(previous) && isEmojiBase(next);
    }

    private static boolean isEmojiBase(int codePoint) {
        return Character.isEmoji(codePoint) || Character.isExtendedPictographic(codePoint)
                || Character.isEmojiModifierBase(codePoint) || Character.isEmojiPresentation(codePoint);
    }

    private static boolean isFileStartByteOrderMark(SanityRun.AddedLine line,
            HiddenCharacters.Occurrence occurrence) {
        return line.line() == 1 && occurrence.position() == 0 && occurrence.codePoint() == 0xFEFF;
    }

    private static void addInstructions(LinkedHashMap<String, SanityItem> items, SanityRun.Input input, String path,
            SanityRun.AddedLine line) {
        var nfkc = Normalizer.normalize(line.text(), Normalizer.Form.NFKC);
        for (var rule : input.instructionRules().match(nfkc)) {
            if (rule == null) {
                continue;
            }
            var item = SanityItem.of(ID,
                    "model-instruction:" + path + ":" + SanityRun.digest(line.text()) + ":" + rule,
                    KIND_MODEL_INSTRUCTION, rule + " in " + path + ":" + line.line(), false);
            items.putIfAbsent(item.key(), item);
        }
    }

    private static void addCredentialShaped(LinkedHashMap<String, SanityItem> items, SanityRun.Input input,
            String text, String location, String identity) {
        for (var compiled : COMPILED_PREFIXES) {
            var matcher = compiled.pattern().matcher(text);
            while (matcher.find()) {
                if (isDocumentedExample(text, matcher.start())) {
                    continue;
                }
                addCredentialItem(items, compiled.name(), location, identity);
            }
        }
        var pem = PEM_PRIVATE_KEY_HEADER.matcher(text);
        while (pem.find()) {
            addCredentialItem(items, PATTERN_PEM_PRIVATE_KEY, location, identity);
        }
        for (var value : input.redactionValues()) {
            if (!value.isEmpty() && text.contains(value)) {
                addCredentialItem(items, PATTERN_REDACTION_REGISTRY, location, identity);
            }
        }
    }

    private static boolean isDocumentedExample(String text, int start) {
        for (var example : DOCUMENTED_EXAMPLES) {
            if (text.startsWith(example, start)) {
                return true;
            }
        }
        return false;
    }

    private static void addCredentialItem(LinkedHashMap<String, SanityItem> items, String patternName,
            String location, String identity) {
        var item = SanityItem.of(ID, "credential-shaped:" + patternName + ":" + identity, KIND_CREDENTIAL_SHAPED,
                patternName + " in " + location, false);
        items.putIfAbsent(item.key(), item);
    }
}
