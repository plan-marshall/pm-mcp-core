/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

import de.planmarshall.runtime.credentials.CredentialAccount;
import de.planmarshall.runtime.credentials.SecretStore;
import de.planmarshall.runtime.credentials.SecretStoreException;

/**
 * The origin rule over {@code runtime.credentials} for the kit's fetches (Credentials &amp; Enrolment § The Kit's Fetches,
 * {@code PM-CRED-5}): a target URL carries the credential of the entry whose origin equals the target's origin, and no
 * credential at all when the host has no entry. The secret is read from the existing {@link SecretStore} on every call
 * and never cached; a credential is never logged, put in an exception message or carried in a refusal type.
 * <p>
 * The plan adds no new store: the entry's origin and its account are passed by the operator-act path (the future
 * credential-entry reader of the assembly), and the secret lives where it already lives, in the recorded store.
 *
 * @since 0.1
 */
public final class SourceCredential {

    private static final String HTTPS = "https";

    /**
     * One credential entry's origin and account.
     *
     * @param origin  the entry's HTTPS origin, {@code scheme://host[:port]}
     * @param account the entry's credential account
     * @since 0.1
     */
    public record Entry(URI origin, CredentialAccount account) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the origin is not an HTTPS origin
         */
        public Entry {
            Objects.requireNonNull(origin, "origin");
            Objects.requireNonNull(account, "account");
            var path = origin.getRawPath();
            if (!HTTPS.equalsIgnoreCase(origin.getScheme()) || origin.getHost() == null
                    || origin.getRawUserInfo() != null
                    || path != null && !path.isEmpty() && !"/".equals(path)
                    || origin.getRawQuery() != null || origin.getRawFragment() != null) {
                throw new IllegalArgumentException("Not an HTTPS credential origin: " + origin);
            }
        }
    }

    private final SecretStore store;
    private final Map<String, CredentialAccount> accountsByOrigin;

    /**
     * @param store   the machine's recorded credential store
     * @param entries the operator's credential entries, at most one per origin
     * @throws IllegalArgumentException if two entries name the same origin
     */
    public SourceCredential(SecretStore store, List<Entry> entries) {
        this.store = Objects.requireNonNull(store, "store");
        var accounts = new LinkedHashMap<String, CredentialAccount>();
        for (var entry : Objects.requireNonNull(entries, "entries")) {
            var key = originKey(entry.origin());
            if (accounts.putIfAbsent(key, entry.account()) != null) {
                throw new IllegalArgumentException("Two credential entries name the origin " + key);
            }
        }
        this.accountsByOrigin = Map.copyOf(accounts);
    }

    /**
     * @return a credential source with no entries, so every target resolves to no credential
     */
    public static SourceCredential none() {
        return new SourceCredential(EmptySecretStore.INSTANCE, List.of());
    }

    /**
     * Resolves the credential of the entry whose origin is the target's origin.
     *
     * @param target the URL a request is about to be sent to
     * @return the secret of the entry of the target's origin, or empty when there is none or the store fails
     */
    public Optional<String> credentialFor(URI target) {
        if (target.getScheme() == null || target.getHost() == null) {
            return Optional.empty();
        }
        var account = accountsByOrigin.get(originKey(target));
        if (account == null) {
            return Optional.empty();
        }
        try {
            return store.get(account);
        } catch (SecretStoreException _) {
            return Optional.empty();
        }
    }

    /**
     * @param origin an HTTPS origin
     * @return the normalized origin key, {@code scheme://host[:port]}
     */
    static String originKey(URI origin) {
        var scheme = origin.getScheme().toLowerCase(Locale.ROOT);
        var host = origin.getHost().toLowerCase(Locale.ROOT);
        var port = origin.getPort();
        var defaultPort = HTTPS.equals(scheme) ? 443 : 80;
        return port < 0 || port == defaultPort ? scheme + "://" + host : scheme + "://" + host + ":" + port;
    }

    /**
     * @param uri a URI
     * @return whether the URI names an HTTPS origin
     */
    static boolean httpsOrigin(@Nullable URI uri) {
        return uri != null && HTTPS.equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                && uri.getRawUserInfo() == null;
    }

    /** A store with no entries, used by {@link #none()}; it is never queried for an account. */
    private static final class EmptySecretStore implements SecretStore {

        private static final EmptySecretStore INSTANCE = new EmptySecretStore();

        @Override
        public String name() {
            return FILE;
        }

        @Override
        public void put(CredentialAccount account, String secret) {
            throw new UnsupportedOperationException("the absent credential source stores nothing");
        }

        @Override
        public Optional<String> get(CredentialAccount account) {
            return Optional.empty();
        }

        @Override
        public boolean delete(CredentialAccount account) {
            return false;
        }

        @Override
        public List<CredentialAccount> entries() {
            return List.of();
        }
    }
}
