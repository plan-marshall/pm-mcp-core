/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import java.util.Arrays;
import java.util.Objects;

/**
 * What one render returns (Harness Profiles § Rendering Invariants 1 and 2): either the rendered bytes with the SHA-256
 * of exactly those bytes, or a refusal naming the template and the token that did not resolve.
 * <p>
 * The outcome is a value, never an exception. A template defect is data the caller decides about where the template is
 * rendered, so the renderer never fails a whole unit by throwing; the shipped profile test and the serving path read the
 * outcome and act on it.
 *
 * @since 0.1
 */
public sealed interface RenderOutcome permits RenderOutcome.Rendered, RenderOutcome.RenderRefusal {

    /**
     * The bytes rendered for one profile and its project, with the digest of exactly those bytes.
     *
     * @param bytes  the rendered UTF-8 bytes
     * @param digest the lower-case hexadecimal SHA-256 of {@link #bytes()}, the value published as
     *               {@code _meta["de.planmarshall.mcp/sha256"]}
     */
    record Rendered(byte[] bytes, String digest) implements RenderOutcome {

        /** Keeps the bytes so neither the digest nor the hash of the value can change from outside. */
        public Rendered {
            Objects.requireNonNull(bytes, "bytes");
            Objects.requireNonNull(digest, "digest");
            bytes = bytes.clone();
        }

        /** @return a copy of the rendered bytes */
        @Override
        public byte[] bytes() {
            return bytes.clone();
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Rendered(byte[] otherBytes, String otherDigest)
                    && Arrays.equals(bytes, otherBytes) && digest.equals(otherDigest);
        }

        @Override
        public int hashCode() {
            return Objects.hash(Arrays.hashCode(bytes), digest);
        }

        @Override
        public String toString() {
            return "Rendered[" + bytes.length + " bytes, digest=" + digest + "]";
        }
    }

    /**
     * A template that does not render: one token of it does not resolve against the profile, or the template is not
     * well formed.
     *
     * @param template the template, as the caller names it
     * @param token    the offending token, from its opening braces to its closing braces (or from its opening braces
     *                 when unclosed), cut to the renderer's bound
     * @param reason   why the token does not resolve
     */
    record RenderRefusal(String template, String token, Reason reason) implements RenderOutcome {

        /** Refuses a {@code null} component. */
        public RenderRefusal {
            Objects.requireNonNull(template, "template");
            Objects.requireNonNull(token, "token");
            Objects.requireNonNull(reason, "reason");
        }

        /** Why a template does not render. The set is closed, and its code travels in a representation. */
        public enum Reason {

            /** A {@code {{...}}} token outside the placeholder table. */
            UNKNOWN_PLACEHOLDER("unknown_placeholder"),
            /** A known placeholder whose member is absent from the profile, or is not a string. */
            MEMBER_ABSENT("member_absent"),
            /** An opening brace pair that never closes. */
            UNCLOSED_TOKEN("unclosed_token"),
            /** A token that carries another {@code {{} inside it. */
            NESTED_TOKEN("nested_token"),
            /** A {@code {{skill_load:<uri>}}} with no skill URI. */
            MALFORMED_SKILL_LOAD("malformed_skill_load"),
            /** A directive that still carries a placeholder after its {@code {{uri}}} slot was filled. */
            UNRESOLVED_DIRECTIVE("unresolved_directive"),
            /** A resolved value that carries a raw placeholder into the output, which a validated profile cannot. */
            RESIDUAL_PLACEHOLDER("residual_placeholder"),
            /** A guarded-section marker that is stray, unclosed, nested, or names no technique id of the grammar. */
            MALFORMED_TECHNIQUE_SECTION("malformed_technique_section"),
            /** An idiom-span marker that is stray, unclosed, nested, or names no idiom name. */
            MALFORMED_IDIOM_SECTION("malformed_idiom_section");

            private final String code;

            Reason(String code) {
                this.code = code;
            }

            /** @return the code of the reason in a representation */
            public String code() {
                return code;
            }
        }
    }
}
