/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.Objects;

/**
 * One diagnostic of a discovery crawl about a descriptor (Domain Extensions § Per-Descriptor Failure Isolation).
 * <p>
 * A malformed descriptor is reported with the repository-relative path of the descriptor and the parse diagnostic,
 * and it never aborts the discovery of the remaining modules. The message is bounded to the 2000 characters the
 * {@code module_discovery} schema admits. The {@link Kind} says whether the descriptor could not be read or parsed
 * or is only noted as no module; a reader decides by the kind and never by the text of the message. The kind is not a
 * member of the {@code module_discovery} fact.
 *
 * @param path    the repository-relative path of the descriptor, never {@code null}
 * @param message the diagnostic, never {@code null}, at most 2000 characters
 * @param kind    what the diagnostic says about the descriptor, never {@code null}
 * @since 0.1
 */
public record DiscoveryDiagnostic(String path, String message, Kind kind) {

    /** The largest diagnostic the {@code module_discovery} schema admits. */
    static final int MAX_MESSAGE = 2000;

    /**
     * What a diagnostic says about its descriptor.
     *
     * @since 0.1
     */
    public enum Kind {
        /** The descriptor, or the crawl input the path names, could not be read or parsed. */
        NOT_READ,
        /** The descriptor is excluded by the module-set rule: it is no module, and nothing failed. */
        NO_MODULE
    }

    /**
     * @param path    the repository-relative descriptor path
     * @param message the diagnostic
     * @param kind    what the diagnostic says about the descriptor
     * @throws NullPointerException if a value is {@code null}
     */
    public DiscoveryDiagnostic {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(kind, "kind");
        if (message.length() > MAX_MESSAGE) {
            message = message.substring(0, MAX_MESSAGE);
        }
    }

    /**
     * A diagnostic of a descriptor that could not be read or parsed.
     *
     * @param path    the repository-relative descriptor path
     * @param message the parse diagnostic
     * @throws NullPointerException if a value is {@code null}
     */
    public DiscoveryDiagnostic(String path, String message) {
        this(path, message, Kind.NOT_READ);
    }

    /**
     * @param path    the repository-relative descriptor path
     * @param message why the module-set rule excludes the descriptor
     * @return the note that the descriptor is no module
     * @throws NullPointerException if a value is {@code null}
     */
    public static DiscoveryDiagnostic noModule(String path, String message) {
        return new DiscoveryDiagnostic(path, message, Kind.NO_MODULE);
    }
}
