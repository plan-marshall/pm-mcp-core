/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.analysis;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.core.findings.FindingSourceKey;
import de.planmarshall.core.findings.FindingSourceKind;

/**
 * The code analysis providers of a runtime, each found by its id (PM-IMPL-1). The members are the ones passed to
 * the constructor; nothing is looked up on the classpath. The registry is immutable after construction. An id that
 * is not registered is answered as empty, which is not an {@link AnalysisOutcome}.
 * <p>
 * An id that is the wire name of a {@link FindingSourceKind} is refused: the waiver keys {@code findings:<class>} and
 * {@code findings:<provider>} share one grammar, so {@code findings:review} would name the source and the provider.
 *
 * @since 0.1
 */
public final class CodeAnalysisProviderRegistry {

    private final Map<String, CodeAnalysisProvider> providers;

    /**
     * @param providers the code analysis providers, at most one per id
     * @throws NullPointerException     if the collection, a provider or a provider's id is {@code null}
     * @throws IllegalArgumentException if an id is the wire name of a {@link FindingSourceKind}, does not match the
     *                                  provider id pattern, or is shared by two providers
     */
    public CodeAnalysisProviderRegistry(Collection<? extends CodeAnalysisProvider> providers) {
        Objects.requireNonNull(providers, "providers");
        var byId = new LinkedHashMap<String, CodeAnalysisProvider>();
        for (CodeAnalysisProvider provider : providers) {
            Objects.requireNonNull(provider, "provider");
            var id = Objects.requireNonNull(provider.id(), "provider id");
            // before the pattern, so that every such id is refused for this reason, also one the pattern refuses too
            if (FindingSourceKind.fromWireName(id).isPresent()) {
                throw new IllegalArgumentException(("the provider id '%s' is the name of a finding source, so a waiver"
                        + " of its findings could not tell the provider from the source").formatted(id));
            }
            if (!FindingSourceKey.isProviderId(id)) {
                throw new IllegalArgumentException("the provider id '%s' does not match the provider id pattern"
                        .formatted(id));
            }
            if (byId.putIfAbsent(id, provider) != null) {
                throw new IllegalArgumentException("a second provider is registered under the id '%s'".formatted(id));
            }
        }
        this.providers = Collections.unmodifiableMap(byId);
    }

    /**
     * @param id the id of a code analysis provider
     * @return the provider registered under the id; empty if none is
     */
    public Optional<CodeAnalysisProvider> find(String id) {
        return Optional.ofNullable(providers.get(id));
    }

    /**
     * @return the registered ids, in the order the providers were passed
     */
    public Set<String> ids() {
        return providers.keySet();
    }
}
