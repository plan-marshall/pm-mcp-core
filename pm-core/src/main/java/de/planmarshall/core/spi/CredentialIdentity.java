/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The identity of a forge credential as data (Provider CI, {@code CiProvider.whoami}; {@code Identity}). A GitHub App
 * acts as both its bot login and the operator whose user access token authors the writes, so the operator's forge
 * login is {@link #operatorLogin()} where present and {@link #login()} otherwise.
 *
 * @param forge         the forge the identity belongs to
 * @param login         the provider login the credential acts as
 * @param operatorLogin for a GitHub App the operator's login; {@code null} otherwise
 * @since 0.1
 */
public record CredentialIdentity(String forge, String login, @Nullable String operatorLogin) {

    /**
     * @throws NullPointerException if the forge or the login is {@code null}
     */
    public CredentialIdentity {
        Objects.requireNonNull(forge, "forge");
        Objects.requireNonNull(login, "login");
    }

    /**
     * @return the operator's forge login: the operator login of a GitHub App where reported, the credential's login
     *         otherwise
     */
    public String effectiveOperatorLogin() {
        return operatorLogin != null ? operatorLogin : login;
    }

    /**
     * @return the operator's login where reported; empty for a non-App credential
     */
    public Optional<String> reportedOperatorLogin() {
        return Optional.ofNullable(operatorLogin);
    }
}
