/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.config;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.catalogue.EffectiveRecord;

/**
 * One record of the effective provider catalogue (Domain Extensions § Providers): its {@code provider_id}, the compiled
 * implementation it chooses, its CLI variant, its origins, its display name and its switch. The records are data read
 * through the catalogue mechanism; the five convenience values below name the shipped records.
 * <p>
 * The package lies in the runtime, so the closed compiled set may name the provider implementations; {@code pm-core}
 * holds no such name, as its architecture guard requires.
 *
 * @param providerId     the key of the record, the provider_id the operator values and {@code ci_provider} name
 * @param implementation an id of the closed compiled set of provider implementations
 * @param cliVariant     the host tool of the CLI variant, or {@code null} for a provider without one
 * @param origins        the origins of the provider's remote host
 * @param displayName    the name shown in both clients
 * @param enabled        whether the record is switched on
 * @since 0.1
 */
@Builder
@SuppressWarnings("java:S6213") // the specification calls every catalogue entry a record
public record Provider(String providerId, String implementation, @Nullable String cliVariant, List<String> origins,
String displayName, boolean enabled) {

    /** The git transport of a project. */
    public static final Provider GIT = shipped("git");
    /** GitHub as the CI provider and the host of the repository. */
    public static final Provider GITHUB = shipped("github");
    /** GitLab as the CI provider and the host of the repository. */
    public static final Provider GITLAB = shipped("gitlab");
    /** A Codeberg or other Forgejo forge. */
    public static final Provider FORGEJO = shipped("forgejo");
    /** SonarQube or SonarCloud. */
    public static final Provider SONAR = shipped("sonar");

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public Provider {
        Objects.requireNonNull(providerId, "providerId");
        Objects.requireNonNull(implementation, "implementation");
        origins = List.copyOf(Objects.requireNonNull(origins, "origins"));
        Objects.requireNonNull(displayName, "displayName");
    }

    /**
     * @param record an effective provider record
     * @return the typed provider record
     */
    public static Provider from(EffectiveRecord record) {
        Objects.requireNonNull(record, "record");
        var cliVariant = record.members().get("cli_variant");
        var origins = record.members().get("origins");
        var displayName = record.members().get("display_name");
        return new Provider(record.key(),
                record.members().get("implementation").text().orElseThrow(),
                cliVariant == null || cliVariant.isNull() ? null : cliVariant.text().orElse(null),
                origins == null || origins.isNull() ? List.of()
                        : origins.elements().stream().map(node -> node.text().orElseThrow()).toList(),
                displayName == null ? record.key() : displayName.text().orElse(record.key()),
                record.enabled());
    }

    /** @return the key of the provider in {@code providers} */
    public String wireName() {
        return providerId;
    }

    /** @return whether the provider has a CLI variant, so {@code cli} is a variant it may record */
    public boolean hasCliVariant() {
        return cliVariant != null;
    }

    /**
     * @param wireName a provider_id
     * @return the shipped provider record, or empty for a key outside the shipped set
     */
    public static Optional<Provider> of(String wireName) {
        return ProviderCatalogue.shipped().record(wireName).map(Provider::from);
    }

    private static Provider shipped(String providerId) {
        return ProviderCatalogue.shipped().record(providerId).map(Provider::from)
                .orElseThrow(() -> new IllegalStateException("The shipped provider record is absent: " + providerId));
    }
}
