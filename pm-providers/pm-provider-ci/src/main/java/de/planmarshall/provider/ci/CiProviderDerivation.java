/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DerivedFactKind;

/**
 * The derivation of the derived fact {@code ci_provider}: its spec constants (the kind and the three-value set) and
 * the rule that answers the provider from a host.
 * <p>
 * The three built-in hosts answer from the host table alone, without a call. Another host is asked of every probe; a
 * single {@link HostProbe.Answer.Detected} is the answer, two or more detected answers are undetermined (fail closed:
 * a conflict is reported, never decided, never by order), and no detected answer is undetermined with the outcome
 * {@code ci_provider_undetermined}. The fact carries the three values {@code github}, {@code gitlab} and
 * {@code forgejo} only; the outcome is never a stored value.
 * <p>
 * The host table is an input of the derivation, supplied by the assembly from the effective provider catalogue. The
 * shipped records carry the three built-in hosts; a record the operator adds names a compiled implementation with an
 * origin of its own, never a new protocol.
 *
 * @since 0.1
 */
public final class CiProviderDerivation {

    /** The derived-fact kind: the spec constant the assembly registers. */
    public static final DerivedFactKind DERIVED_FACT_KIND = DerivedFactKind.CI_PROVIDER;
    /** The three values the fact carries, in the shipped order. */
    public static final List<String> VALUE_SET = List.of(HostProbe.GITHUB, HostProbe.GITLAB, HostProbe.FORGEJO);
    /** The outcome of a derivation that finds no answer (or a conflict), never a stored value. */
    public static final String UNDETERMINED_OUTCOME = "ci_provider_undetermined";
    /** The outcome of a derivation that found exactly one provider. */
    public static final String DERIVED_OUTCOME = "derived";

    /**
     * The outcome of one derivation: the derived provider value, or the undetermined outcome.
     *
     * @param outcome  {@link #DERIVED_OUTCOME} or {@link #UNDETERMINED_OUTCOME}
     * @param provider the provider value; non-null exactly when derived
     */
    public record Derivation(String outcome, @Nullable String provider) {

        /**
         * @param outcome  the outcome
         * @param provider the provider
         */
        public Derivation {
            Objects.requireNonNull(outcome, "outcome");
            if (DERIVED_OUTCOME.equals(outcome) != (provider != null)) {
                throw new IllegalArgumentException("a derivation carries a provider exactly when it is derived");
            }
        }

        /**
         * @return whether the derivation answered a provider
         */
        public boolean isDerived() {
            return provider != null;
        }

        /**
         * @return the provider value; empty when the derivation is undetermined
         */
        public Optional<String> value() {
            return Optional.ofNullable(provider);
        }
    }

    private final Map<String, String> hostTable;
    private final List<HostProbe> probes;

    /**
     * @param hostTable the effective host-to-provider table, matched case-insensitively by host name
     * @param probes    the probes asked for a host the table does not name
     */
    public CiProviderDerivation(Map<String, String> hostTable, List<HostProbe> probes) {
        Objects.requireNonNull(hostTable, "hostTable");
        var byHost = new LinkedHashMap<String, String>();
        hostTable.forEach((host, provider) -> byHost.put(host.toLowerCase(Locale.ROOT), provider));
        this.hostTable = Map.copyOf(byHost);
        this.probes = List.copyOf(new ArrayList<>(Objects.requireNonNull(probes, "probes")));
    }

    /**
     * @param probes the probes asked for a host the shipped table does not name
     * @return the derivation over the shipped built-in host table
     */
    public static CiProviderDerivation withDefaultHosts(List<HostProbe> probes) {
        return new CiProviderDerivation(ForgeUrl.BUILT_IN_HOSTS, probes);
    }

    /**
     * @return the shipped value set of the fact
     */
    public static List<String> values() {
        return VALUE_SET;
    }

    /**
     * @return the derived-fact kind
     */
    public static DerivedFactKind kind() {
        return DERIVED_FACT_KIND;
    }

    /**
     * Derives the CI provider value of a host.
     *
     * @param host the host, optionally with its port
     * @return the derivation; {@link #UNDETERMINED_OUTCOME} for no answer, a conflict or an unusable host
     */
    public Derivation derive(@Nullable String host) {
        Optional<HostProbe.HostAddress> parsed = HostProbe.parseHost(host);
        if (parsed.isEmpty()) {
            return undetermined();
        }
        String hostName = parsed.get().name();
        String tableProvider = hostTable.get(hostName);
        if (tableProvider != null) {
            return VALUE_SET.contains(tableProvider) ? derived(tableProvider) : undetermined();
        }
        var detected = new ArrayList<String>();
        for (HostProbe probe : probes) {
            if (probe.probe(Objects.requireNonNull(host)) instanceof HostProbe.Answer.Detected(String provider)) {
                detected.add(provider);
            }
        }
        return detected.size() == 1 && VALUE_SET.contains(detected.getFirst())
                ? derived(detected.getFirst()) : undetermined();
    }

    private static Derivation derived(String provider) {
        return new Derivation(DERIVED_OUTCOME, provider);
    }

    private static Derivation undetermined() {
        return new Derivation(UNDETERMINED_OUTCOME, null);
    }
}
