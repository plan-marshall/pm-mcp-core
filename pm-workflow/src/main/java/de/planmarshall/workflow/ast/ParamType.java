/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.ast;

import java.util.HashSet;
import java.util.List;


import org.jspecify.annotations.Nullable;

/**
 * The type of a parameter: of a free parameter of a link, of a scalar of a link parameter list, or of the result of a
 * sub-workflow (PM-IMPL-5). A frontmatter input carries its own {@link InputType}, the three closed forms a call site
 * binds.
 *
 * @since 0.1
 */
public sealed interface ParamType
        permits ParamType.Text, ParamType.Secret, ParamType.Int, ParamType.EnumOf, ParamType.SchemaRef,
        ParamType.ListOf {

    /**
     * {@code text}: a string with optional length bounds. The source form of the bounds is the range
     * {@code [<low>..<high>]}, so the two bounds are both present or both {@code null}.
     *
     * @param minLength the least length, {@code null} exactly when {@code maxLength} is
     * @param maxLength the greatest length, {@code null} exactly when {@code minLength} is
     */
    record Text(@Nullable Integer minLength, @Nullable Integer maxLength) implements ParamType {

        /**
         * Refuses a single bound.
         *
         * @param minLength the least length, {@code null} exactly when {@code maxLength} is
         * @param maxLength the greatest length, {@code null} exactly when {@code minLength} is
         * @throws IllegalArgumentException if exactly one of the two bounds is present
         */
        public Text {
            requirePairedBounds(minLength != null, maxLength != null);
        }
    }

    /**
     * {@code secret}: a text the operator enters and nothing repeats: a credential, a token, a password. Its bounds
     * are those of {@link Text}, and a value is checked as a text. It is a type of its own and no flag on a text, so a
     * reader that does not know it refuses the unit instead of treating the value as an ordinary text. A secret is
     * never the element of a list, never fills a slot and never stands on a link a model follows.
     *
     * @param minLength the least length, {@code null} exactly when {@code maxLength} is
     * @param maxLength the greatest length, {@code null} exactly when {@code minLength} is
     */
    record Secret(@Nullable Integer minLength, @Nullable Integer maxLength) implements ParamType {

        /**
         * Refuses a single bound.
         *
         * @param minLength the least length, {@code null} exactly when {@code maxLength} is
         * @param maxLength the greatest length, {@code null} exactly when {@code minLength} is
         * @throws IllegalArgumentException if exactly one of the two bounds is present
         */
        public Secret {
            requirePairedBounds(minLength != null, maxLength != null);
        }
    }

    /**
     * {@code int}: an integer with optional bounds. The source form of the bounds is the range
     * {@code [<low>..<high>]}, so the two bounds are both present or both {@code null}.
     *
     * @param min the least value, {@code null} exactly when {@code max} is
     * @param max the greatest value, {@code null} exactly when {@code min} is
     */
    record Int(@Nullable Integer min, @Nullable Integer max) implements ParamType {

        /**
         * Refuses a single bound.
         *
         * @param min the least value, {@code null} exactly when {@code max} is
         * @param max the greatest value, {@code null} exactly when {@code min} is
         * @throws IllegalArgumentException if exactly one of the two bounds is present
         */
        public Int {
            requirePairedBounds(min != null, max != null);
        }
    }

    /**
     * {@code enum[...]}: one of a closed set of values.
     *
     * @param values the admitted values in declaration order, none of them twice
     */
    record EnumOf(List<String> values) implements ParamType {

        /**
         * Copies the values into an immutable list and refuses a value that occurs twice.
         *
         * @param values the admitted values in declaration order, none of them twice
         * @throws IllegalArgumentException if a value occurs more than once
         */
        public EnumOf {
            values = List.copyOf(values);
            var seen = new HashSet<String>();
            for (var value : values) {
                if (!seen.add(value)) {
                    throw new IllegalArgumentException("the value '%s' occurs twice in the set".formatted(value));
                }
            }
        }
    }

    /**
     * {@code schema[<schemaName>]}: a JSON object validated against the named closed schema.
     *
     * @param schemaName the name of the schema
     */
    record SchemaRef(String schemaName) implements ParamType {
    }

    /**
     * {@code list<...>}: a list of elements of one type; the element type is never a list itself and never a secret.
     *
     * @param elementType the type of the elements
     */
    record ListOf(ParamType elementType) implements ParamType {

        /**
         * Refuses a list of secrets.
         *
         * @param elementType the type of the elements
         * @throws IllegalArgumentException if the element type is {@link Secret}
         */
        public ListOf {
            if (elementType instanceof Secret) {
                throw new IllegalArgumentException("a secret is never the element of a list");
            }
        }
    }

    private static void requirePairedBounds(boolean lowPresent, boolean highPresent) {
        if (lowPresent != highPresent) {
            throw new IllegalArgumentException("a range needs both bounds or none, but only the %s bound is present"
                    .formatted(lowPresent ? "low" : "high"));
        }
    }
}
