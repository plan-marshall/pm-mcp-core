/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.forgejo;

import java.util.Objects;

/**
 * The closed answer of the Forgejo host probe: whether the probed host is a Forgejo or Gitea forge, whether it answered
 * as something else, or whether the probe could not decide.
 * <p>
 * The value is module-local: {@link ForgejoHostProbe} answers the shared {@code HostProbe} interface of
 * {@code pm-provider-ci} through an adaptation of this result, kept for the module-local contract tests and the probe's
 * earlier callers. The three kinds are exhaustive, so a caller that matches on them handles every answer, and a probe
 * never reports "not this provider" for a host it could not read.
 *
 * @param kind   the answer's kind
 * @param detail the reason of the kind, for the report; the probe's own text, never a remote body
 * @since 0.1
 */
public record HostProbeResult(Kind kind, String detail) {

    /** The three answers of the probe. */
    public enum Kind {
        /** The host answered as a Forgejo or Gitea forge, or the host table names it as one. */
        DETECTED,
        /** The host answered, and its answer is not that of a Forgejo or Gitea forge. */
        NOT_THIS_PROVIDER,
        /** The host did not answer, or its answer could not be decided. */
        UNDETERMINED
    }

    /**
     * @param kind   the answer's kind
     * @param detail the reason of the kind
     * @throws NullPointerException if the kind is {@code null}
     */
    public HostProbeResult {
        Objects.requireNonNull(kind, "kind");
        detail = detail == null ? "" : detail;
    }

    /**
     * @param detail the reason the host is detected
     * @return the detected answer
     */
    public static HostProbeResult detected(String detail) {
        return new HostProbeResult(Kind.DETECTED, detail);
    }

    /**
     * @param detail the reason the host is another provider
     * @return the not-this-provider answer
     */
    public static HostProbeResult notThisProvider(String detail) {
        return new HostProbeResult(Kind.NOT_THIS_PROVIDER, detail);
    }

    /**
     * @param detail the reason the answer could not be decided
     * @return the undetermined answer
     */
    public static HostProbeResult undetermined(String detail) {
        return new HostProbeResult(Kind.UNDETERMINED, detail);
    }

    /**
     * @return whether the probe detected a Forgejo or Gitea forge
     */
    public boolean detected() {
        return kind == Kind.DETECTED;
    }
}
