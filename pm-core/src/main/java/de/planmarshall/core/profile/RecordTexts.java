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

import lombok.experimental.UtilityClass;

/**
 * The bounds every string of a verification record keeps before it is written (PM-CLIENT-5, Harness Profiles § Profile
 * Verification: "the record holds no path, no host name, no user name, no environment value, and no model output").
 * <p>
 * The values come from a draft and from a harness output, both untrusted. A token of the record is therefore a bounded
 * string of the model-readable character set: no path separator, no environment assignment, no control character, at most
 * {@value #MAX_TEXT} characters. A model id and a JSON Pointer are bounded on their own terms (a model id may be
 * provider-qualified with a `/`, and a pointer is path-shaped by definition), and a value that breaks its bound is
 * refused, never shortened or escaped into the record.
 *
 * @since 0.1
 */
@UtilityClass
final class RecordTexts {

    /** The longest string a record member carries. */
    static final int MAX_TEXT = 256;

    private static final int MAX_ID = 32;

    /** The longest model id a record carries, the bound the metrics row applies. */
    static final int MAX_MODEL = 128;

    /**
     * Bounds a token by its shape. The shape refuses a path (a {@code /} or a {@code \}), an environment assignment (a
     * {@code =}), a control character and a length over {@value #MAX_TEXT}; it cannot tell a host name, a user name, an
     * environment value written without its {@code NAME=}, or a short line of model output from a legitimate token, so
     * such a value passes. Keeping those out of the record is the caller's: the runner builds the members that carry a
     * token from its own observation, never from the draft or from harness output.
     *
     * @param value the value
     * @param name  the member, as a refusal names it
     * @return the value
     * @throws NullPointerException     if the value is {@code null}
     * @throws IllegalArgumentException if the value is blank, too long, carries a control character or a path separator
     */
    static String token(String value, String name) {
        if (value.isBlank() || value.length() > MAX_TEXT) {
            throw new IllegalArgumentException("'%s' must be 1 to %d characters".formatted(name, MAX_TEXT));
        }
        if (value.chars().anyMatch(character -> Character.isISOControl((char) character))) {
            throw new IllegalArgumentException("'%s' must carry no control character".formatted(name));
        }
        if (value.indexOf('/') >= 0 || value.indexOf('\\') >= 0) {
            throw new IllegalArgumentException("'%s' must carry no path".formatted(name));
        }
        if (value.indexOf('=') >= 0) {
            throw new IllegalArgumentException("'%s' must carry no environment assignment".formatted(name));
        }
        return value;
    }

    /**
     * @param value the harness id
     * @return the value
     * @throws IllegalArgumentException if the value is not a bounded identifier
     */
    static String identifier(String value) {
        if (value.isBlank() || value.length() > MAX_ID
                || !value.matches("^[a-z][a-z0-9-]*$")) {
            throw new IllegalArgumentException("Not a harness id: " + value);
        }
        return value;
    }

    /**
     * @param value the model id
     * @return the value
     * @throws IllegalArgumentException if the id is blank, over its bound, carries a control character, or is shaped like
     *                                  a path or an environment assignment; a provider-qualified {@code provider/model}
     *                                  stays valid
     */
    static String model(String value) {
        if (value.isBlank() || value.length() > MAX_MODEL) {
            throw new IllegalArgumentException("'model' must be 1 to %d characters".formatted(MAX_MODEL));
        }
        if (value.chars().anyMatch(character -> Character.isISOControl((char) character))) {
            throw new IllegalArgumentException("'model' must carry no control character");
        }
        if (value.startsWith("/") || value.indexOf('\\') >= 0 || value.indexOf('=') >= 0
                || (value.length() > 1 && value.charAt(1) == ':')) {
            throw new IllegalArgumentException("'model' must be no path and no environment value");
        }
        return value;
    }

    /**
     * @param pointer the profile pointer of a value
     * @return the pointer
     * @throws IllegalArgumentException if it is not a bounded JSON Pointer
     */
    static String pointer(String pointer) {
        if (pointer.isEmpty() || pointer.length() > CandidateValue.MAX_POINTER
                || !pointer.startsWith("/")) {
            throw new IllegalArgumentException("Not a bounded JSON Pointer: " + pointer);
        }
        if (pointer.chars().anyMatch(character -> Character.isISOControl((char) character))) {
            throw new IllegalArgumentException("A pointer carries no control character");
        }
        return pointer;
    }
}
