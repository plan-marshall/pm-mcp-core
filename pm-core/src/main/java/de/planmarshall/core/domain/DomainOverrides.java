/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.io.Serial;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The project overrides of the derived domain detection, read from the sparse team file
 * {@code .marshall/config/domains.json} (Store Schemas § Team File {@code domains.json}; Domain Extensions §
 * Configuration).
 * <p>
 * The file says only where the derivation is wrong for the repository: per domain id, a forced activation
 * ({@code enabled}), the floor ({@code always_on}), replacement detection globs ({@code file_globs}) and the profiles
 * never activated for the domain ({@code disabled_profiles}). An absent file is {@link #none()}, which overrides
 * nothing; a file outside the closed schema is a {@link Refusal} and is never read as "no overrides".
 * <p>
 * The values are read here and applied by their reader. The domain detector applies three of them:
 * {@link #isDisabled(String)} — a disabled domain, and a domain any link of whose additive chain is disabled, is never
 * offered; {@link #alwaysOn(String, boolean)} — the floor, overriding the descriptor's {@code always_on}; and
 * {@link #detectionGlobs(String, List)} — the replacement detection globs, overriding the descriptor's
 * {@code provides_file_globs}. {@link #isEnabled(String)} is the forced activation the setup state machine applies,
 * and {@link #disabledProfiles(String)} the one the profile resolution applies. The accessors with a descriptor default
 * answer the override only where it is present, so a caller never distinguishes an absent override from an absent
 * member by itself.
 *
 * @param formatVersion the file's format version, {@value #FORMAT_VERSION}
 * @param domains       the overrides keyed by domain id, in domain-id order
 * @since 0.1
 */
public record DomainOverrides(int formatVersion, Map<String, DomainOverrides.Override> domains) {

    /** The format version of the override file; format versions stay 1. */
    public static final int FORMAT_VERSION = 1;

    /**
     * @throws IllegalArgumentException if the format version is not the compiled one
     * @throws NullPointerException     if the map is {@code null}
     */
    public DomainOverrides {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("The override format version is %d".formatted(FORMAT_VERSION));
        }
        domains = Collections.unmodifiableMap(new TreeMap<>(Objects.requireNonNull(domains, "domains")));
    }

    /** @return the overrides of a project whose team file declares none */
    public static DomainOverrides none() {
        return new DomainOverrides(FORMAT_VERSION, Map.of());
    }

    /**
     * @param domainId the domain id
     * @return the override of that domain; empty where the file says nothing about it
     */
    public Optional<Override> override(String domainId) {
        return Optional.ofNullable(domains.get(domainId));
    }

    /**
     * @param domainId the domain id
     * @return whether the file disables the domain, so the detector never offers it
     */
    public boolean isDisabled(String domainId) {
        return enabled(domainId).filter(Boolean.FALSE::equals).isPresent();
    }

    /**
     * @param domainId the domain id
     * @return whether the file forces the activation of the domain
     */
    public boolean isEnabled(String domainId) {
        return enabled(domainId).filter(Boolean.TRUE::equals).isPresent();
    }

    /**
     * @param domainId         the domain id
     * @param descriptorDefault the descriptor's {@code always_on}
     * @return the override's flag where the file declares one, else the descriptor's
     */
    public boolean alwaysOn(String domainId, boolean descriptorDefault) {
        var override = override(domainId).orElse(Override.NONE);
        var declared = override.alwaysOn();
        return declared == null ? descriptorDefault : declared;
    }

    /**
     * @param domainId         the domain id
     * @param descriptorGlobs  the descriptor's {@code provides_file_globs}
     * @return the override's detection globs where the file declares them, else the descriptor's
     */
    public List<String> detectionGlobs(String domainId, List<String> descriptorGlobs) {
        var override = override(domainId).orElse(Override.NONE);
        var declared = override.fileGlobs();
        return declared == null ? List.copyOf(descriptorGlobs) : declared;
    }

    /**
     * @param domainId the domain id
     * @return the profiles the file never activates for the domain; empty where it declares none
     */
    public Set<ActivatableProfile> disabledProfiles(String domainId) {
        return override(domainId).map(Override::disabledProfiles).orElse(Set.of());
    }

    private Optional<Boolean> enabled(String domainId) {
        return override(domainId).flatMap(Override::forcedActivation);
    }

    /**
     * The override of one domain. A member the file does not declare is {@code null} on its component and an
     * {@link Optional} through the accessor that reads it: the file is sparse, and an absent member means "the
     * derivation's value", never a compiled default.
     *
     * @param enabled          the forced activation; {@code null} where the file declares none
     * @param alwaysOn         the floor of the detection; {@code null} where the file declares none
     * @param fileGlobs        the replacement detection globs; {@code null} where the file declares none
     * @param disabledProfiles the profiles the domain is never activated for
     * @since 0.1
     */
    @Builder
    public record Override(@Nullable Boolean enabled, @Nullable Boolean alwaysOn, @Nullable List<String> fileGlobs,
    Set<ActivatableProfile> disabledProfiles) {

        /** The override of a domain the file does not name: it declares nothing. */
        static final Override NONE = new Override(null, null, null, Set.of());

        /** @throws NullPointerException if the disabled profiles are {@code null} */
        public Override {
            fileGlobs = fileGlobs == null ? null : List.copyOf(fileGlobs);
            var profiles = Objects.requireNonNull(disabledProfiles, "disabledProfiles");
            disabledProfiles = profiles.isEmpty() ? Set.of() : Collections.unmodifiableSet(EnumSet.copyOf(profiles));
        }

        /** @return the forced activation; empty where the file declares none */
        public Optional<Boolean> forcedActivation() {
            return Optional.ofNullable(enabled);
        }

        /** @return the floor; empty where the file declares none */
        public Optional<Boolean> floor() {
            return Optional.ofNullable(alwaysOn);
        }

        /** @return the replacement detection globs; empty where the file declares none */
        public Optional<List<String>> detectionGlobs() {
            return Optional.ofNullable(fileGlobs);
        }
    }

    /**
     * A {@code domains.json} refused as a whole (Domain Extensions § Core Architectural Invariants; Core Domain
     * Developer Guide, The Domain Detection).
     * <p>
     * The file carries project overrides, so a document that breaks a rule is refused with the file, the closed reason
     * and the JSON Pointer of the member that broke it, and none of its overrides is applied. The codes are the closed
     * vocabulary of the reader: {@link Reason#UNREADABLE} for content that is not JSON or breaks a bound,
     * {@link Reason#INVALID} for a document outside its closed schema — another format version, a member the schema does
     * not declare, a value of the wrong kind, a glob that does not parse — and {@link Reason#UNKNOWN_DOMAIN} for an
     * override of a domain no catalogue holds.
     *
     * @since 0.1
     */
    public static final class Refusal extends RuntimeException {

        @Serial
        private static final long serialVersionUID = 1L;

        /** Why the override file was refused. The set is closed. */
        public enum Reason {
            /** The file is not JSON, or breaks a bound of the reader. */
            UNREADABLE("overrides_unreadable"),
            /** The document breaks the closed schema of the file. */
            INVALID("overrides_invalid"),
            /** The document overrides a domain no catalogue holds. */
            UNKNOWN_DOMAIN("overrides_unknown_domain");

            private final String code;

            Reason(String code) {
                this.code = code;
            }

            /** @return the code of the reason in a representation */
            public String code() {
                return code;
            }
        }

        private final Reason outcome;
        private final String document;
        private final String pointer;
        private final String detail;

        private Refusal(Reason outcome, String document, String pointer, String detail) {
            super("%s: %s at '%s': %s".formatted(document, outcome.code(), pointer, detail));
            this.outcome = outcome;
            this.document = Objects.requireNonNull(document, "document");
            this.pointer = pointer;
            this.detail = detail;
        }

        /**
         * @param document the file, as a representation names it
         * @param detail   why it cannot be read
         * @return the refusal
         */
        public static Refusal unreadable(String document, String detail) {
            return new Refusal(Reason.UNREADABLE, document, "", detail);
        }

        /**
         * @param document the file, as a representation names it
         * @param pointer  the JSON Pointer of the member that broke a rule
         * @param detail   what is wrong with it
         * @return the refusal
         */
        public static Refusal invalid(String document, String pointer, String detail) {
            return new Refusal(Reason.INVALID, document, pointer, detail);
        }

        /**
         * @param document the file, as a representation names it
         * @param pointer  the JSON Pointer of the domain the catalogue does not hold
         * @param detail   which domain id it is
         * @return the refusal
         */
        public static Refusal unknownDomain(String document, String pointer, String detail) {
            return new Refusal(Reason.UNKNOWN_DOMAIN, document, pointer, detail);
        }

        /** @return why the file was refused */
        public Reason outcome() {
            return outcome;
        }

        /** @return the code of {@link #outcome()} in a representation */
        public String code() {
            return outcome.code();
        }

        /** @return the refused file */
        public String document() {
            return document;
        }

        /** @return the JSON Pointer of the member that broke a rule; empty for the file as a whole */
        public String pointer() {
            return pointer;
        }

        /** @return what is wrong, naming the value */
        public String detail() {
            return detail;
        }
    }

}
