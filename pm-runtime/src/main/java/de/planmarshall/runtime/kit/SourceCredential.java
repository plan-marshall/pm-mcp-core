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

import de.cuioss.tools.logging.CuiLogger;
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
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * The origin rule over {@code runtime.credentials} for the kit's fetches (Credentials &amp; Enrolment § The Kit's Fetches,
 * {@code PM-CRED-5}): a target URL carries the credential of the entry whose origin equals the target's origin, and no
 * credential at all when the host has no entry. The secret is read from the existing {@link SecretStore} on every call
 * and never cached; a credential is never logged, put in an exception message or carried in a refusal type. A store
 * that fails is its own outcome, {@link Lookup.StoreFailed}, and never reads as a host without an entry: a caller
 * that took it for one would send a request to a private source without the credential the operator gave it.
 * <p>
 * The plan adds no new store: the entry's origin and its account are passed by the operator-act path (the future
 * credential-entry reader of the assembly), and the secret lives where it already lives, in the recorded store.
 *
 * @since 0.1
 */
public final class SourceCredential {

    private static final CuiLogger LOGGER = new CuiLogger(SourceCredential.class);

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
         * @throws IllegalArgumentException if the origin is not an HTTPS origin; the message names the origin's
         *                                  scheme and host only, because an address that is refused for its user
         *                                  information carries a password
         */
        public Entry {
            Objects.requireNonNull(origin, "origin");
            Objects.requireNonNull(account, "account");
            var path = origin.getRawPath();
            if (!HTTPS.equalsIgnoreCase(origin.getScheme()) || origin.getHost() == null
                    || origin.getRawUserInfo() != null
                    || path != null && !path.isEmpty() && !"/".equals(path)
                    || origin.getRawQuery() != null || origin.getRawFragment() != null) {
                throw new IllegalArgumentException("Not an HTTPS credential origin: scheme " + origin.getScheme()
                        + ", host " + origin.getHost());
            }
        }
    }

    /**
     * What the origin rule answers for one target.
     *
     * @since 0.1
     */
    public sealed interface Lookup permits Lookup.Found, Lookup.None, Lookup.StoreFailed {

        /**
         * The target's origin has an entry and the store holds its secret.
         *
         * @param secret the credential to send to the target's origin and to no other
         * @since 0.1
         */
        record Found(String secret) implements Lookup {

            /** @throws NullPointerException if {@code secret} is {@code null} */
            public Found {
                Objects.requireNonNull(secret, "secret");
            }

            /** @return a text that names the outcome and never the secret */
            @Override
            public String toString() {
                return "Found[secret=<redacted>]";
            }
        }

        /**
         * The target's origin has no entry, or its entry has no secret in the store: the request carries no credential.
         *
         * @since 0.1
         */
        record None() implements Lookup {
        }

        /**
         * The target's origin has an entry and the store failed to answer for it: whether a credential belongs on the
         * request is unknown, so the caller sends nothing.
         *
         * @param reason why the store failed
         * @since 0.1
         */
        record StoreFailed(SecretStoreException.Reason reason) implements Lookup {

            /** @throws NullPointerException if {@code reason} is {@code null} */
            public StoreFailed {
                Objects.requireNonNull(reason, "reason");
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
     * Resolves the credential of the entry whose origin is the target's origin. A failing store is logged with the
     * origin and the store's reason, never with a secret.
     *
     * @param target the URL a request is about to be sent to
     * @return the secret of the entry of the target's origin, none when there is no entry or no secret, or the store's
     *         failure
     */
    public Lookup credentialFor(URI target) {
        if (target.getScheme() == null || target.getHost() == null) {
            return new Lookup.None();
        }
        var origin = originKey(target);
        var account = accountsByOrigin.get(origin);
        if (account == null) {
            return new Lookup.None();
        }
        try {
            return store.get(account).<Lookup>map(Lookup.Found::new).orElseGet(Lookup.None::new);
        } catch (SecretStoreException failure) {
            LOGGER.warn(WARN.KIT_CREDENTIAL_STORE_FAILED, origin, failure.reason().code());
            return new Lookup.StoreFailed(failure.reason());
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
