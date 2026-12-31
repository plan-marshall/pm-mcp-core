/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import java.util.Objects;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * The key a finding source and a finding responder are registered under (PM-IMPL-1): the kind of producer of the
 * findings store's {@code source} vocabulary, and for a kind that carries one
 * ({@link FindingSourceKind#carriesProvider()}) the id of its provider: the code analysis provider of
 * {@link FindingSourceKind#ANALYSIS}, the forge of {@link FindingSourceKind#REVIEW}. It mirrors the invariant of the
 * findings store, so a finding is fetched and answered under the key it is stored under.
 *
 * @param kind     the kind of producer
 * @param provider the id of the provider if {@code kind} is {@link FindingSourceKind#ANALYSIS} or
 *                 {@link FindingSourceKind#REVIEW}; {@code null} for every other kind
 * @since 0.1
 */
public record FindingSourceKey(FindingSourceKind kind, @Nullable String provider) {

    /**
     * The grammar of a provider id, from the Identifier Registry ({@code provider_id}): a lower-case letter, then up
     * to 31 lower-case letters, digits or hyphens.
     */
    public static final Pattern PROVIDER_ID = Pattern.compile("^[a-z][a-z0-9-]{0,31}$");

    /**
     * @throws NullPointerException     if the kind is {@code null}
     * @throws IllegalArgumentException if the provider is missing for {@code analysis} or {@code review}, present
     *                                  for another kind, does not match the provider id pattern, or is, for
     *                                  {@code analysis}, the wire name of a {@link FindingSourceKind}
     */
    public FindingSourceKey {
        Objects.requireNonNull(kind, "kind");
        if (kind.carriesProvider()) {
            if (provider == null) {
                throw new IllegalArgumentException("provider is required iff kind is analysis or review");
            }
            if (!isProviderId(provider)) {
                throw new IllegalArgumentException("provider must match " + PROVIDER_ID.pattern());
            }
            if (kind == FindingSourceKind.ANALYSIS && FindingSourceKind.fromWireName(provider).isPresent()) {
                throw new IllegalArgumentException(
                        "an analysis provider never has the name of a finding source: " + provider);
            }
        } else if (provider != null) {
            throw new IllegalArgumentException(
                    "provider is set only for kind analysis or review, not for " + kind.wireName());
        }
    }

    /**
     * @param kind a kind of producer that carries no provider
     * @return the key of that kind
     * @throws IllegalArgumentException if the kind is {@code analysis} or {@code review}, which needs a provider id
     */
    public static FindingSourceKey of(FindingSourceKind kind) {
        return new FindingSourceKey(kind, null);
    }

    /**
     * @param provider the id of a code analysis provider
     * @return the key of that provider's analysis findings
     * @throws IllegalArgumentException if the id does not match the provider id pattern or is the wire name of a
     *                                  {@link FindingSourceKind}
     */
    public static FindingSourceKey analysis(String provider) {
        return new FindingSourceKey(FindingSourceKind.ANALYSIS, provider);
    }

    /**
     * @param provider the id of the provider whose pull request or merge request the review comments are on
     * @return the key of that provider's review findings
     * @throws IllegalArgumentException if the id does not match the provider id pattern
     */
    public static FindingSourceKey review(String provider) {
        return new FindingSourceKey(FindingSourceKind.REVIEW, provider);
    }

    /**
     * Tells whether a value is a valid provider id: a lower-case letter first, then lower-case letters, digits and
     * hyphens, 1 to 32 characters. The same id names a code analysis provider in a finding, in its analysis result
     * record and in its registry, and the forge of a review finding.
     *
     * @param value the value to check; may be {@code null}
     * @return whether the value is a valid provider id
     */
    public static boolean isProviderId(@Nullable String value) {
        return value != null && PROVIDER_ID.matcher(value).matches();
    }
}
