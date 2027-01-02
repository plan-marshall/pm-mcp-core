/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.text;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.experimental.UtilityClass;

/**
 * The compiled credential pattern table (Phase Workflows § Sanity Check, Steps, {@code added-lines}): the tokens of the
 * known providers, each by its prefix with the length and the alphabet of the value that follows, and the header line of
 * a PEM private key. The sanity check scans the added lines with it, and the catalogue of server templates the fixed
 * values of a record (PM-SVC-3).
 * <p>
 * It finds a token and nothing that merely looks like a label or an assignment, so that it can refuse a text:
 * {@code SecretRedactor}, which masks those too, would refuse a harmless one.
 *
 * @since 0.1
 */
@UtilityClass
public class CredentialShapes {

    /** The pattern name of the header line of a PEM private key. */
    public static final String PATTERN_PEM_PRIVATE_KEY = "pem_private_key";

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

    /** The pattern name of the GitHub token prefixes; no member of this module names a provider. */
    private static final String FORGE_TOKEN = "github_token";

    /** The pattern name of the Slack token prefixes. */
    private static final String SLACK_TOKEN = "slack_token";

    private static final String EXAMPLE = "example";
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
            new ProviderPrefix(FORGE_TOKEN, "ghp_", 36, ALPHANUMERIC),
            new ProviderPrefix(FORGE_TOKEN, "gho_", 36, ALPHANUMERIC),
            new ProviderPrefix(FORGE_TOKEN, "ghu_", 36, ALPHANUMERIC),
            new ProviderPrefix(FORGE_TOKEN, "ghs_", 36, ALPHANUMERIC),
            new ProviderPrefix(FORGE_TOKEN, "ghr_", 36, ALPHANUMERIC),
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

    /**
     * @param text a text
     * @return the names of the patterns that find a credential in the text, each once, in the order of the table; a
     *         documented example is none
     */
    public static Set<String> find(String text) {
        Objects.requireNonNull(text, "text");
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
        return found;
    }

    /**
     * @param text a text
     * @return every place of the text a pattern of the table matches, a documented example included, in the order of the
     *         table; for a caller that masks them
     */
    public static List<MatchResult> tokens(String text) {
        Objects.requireNonNull(text, "text");
        return Stream.concat(COMPILED_PREFIXES.stream().map(CompiledPrefix::pattern), Stream.of(PEM_PRIVATE_KEY_HEADER))
                .flatMap(pattern -> pattern.matcher(text).results()).toList();
    }
}
