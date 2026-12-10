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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * One value of a TOML document read by {@link TomlSubsetReader} (Domain Extensions § Server-Owned Module Discovery,
 * Python row).
 * <p>
 * The set is closed to the subset the reader supports: strings, integers, floats, booleans, arrays and tables. A
 * document that carries a construct outside the subset is refused before any value of it is used.
 *
 * @since 0.1
 */
public sealed interface TomlValue
        permits TomlValue.TomlString, TomlValue.TomlInteger, TomlValue.TomlFloat, TomlValue.TomlBoolean,
        TomlValue.TomlArray, TomlValue.TomlTable {

    /**
     * @return whether this value is a table
     */
    default boolean isTable() {
        return this instanceof TomlTable;
    }

    /**
     * @return this value as a table, or empty for another kind
     */
    default Optional<TomlTable> asTable() {
        return this instanceof TomlTable table ? Optional.of(table) : Optional.empty();
    }

    /**
     * @return this value as a string, or empty for another kind
     */
    default Optional<String> asString() {
        return this instanceof TomlString string ? Optional.of(string.value()) : Optional.empty();
    }

    /**
     * @return this value as a boolean, or empty for another kind
     */
    default Optional<Boolean> asBoolean() {
        return this instanceof TomlBoolean bool ? Optional.of(bool.value()) : Optional.empty();
    }

    /**
     * @return this value as an array, or empty for another kind
     */
    default Optional<TomlArray> asArray() {
        return this instanceof TomlArray array ? Optional.of(array) : Optional.empty();
    }

    /**
     * A string value.
     *
     * @param value the string, never {@code null}
     */
    record TomlString(String value) implements TomlValue {

        /**
         * @param value the string
         */
        public TomlString {
            Objects.requireNonNull(value, "value");
        }
    }

    /**
     * An integer value.
     *
     * @param value the integer
     */
    record TomlInteger(long value) implements TomlValue {
    }

    /**
     * A floating-point value.
     *
     * @param value the value
     */
    record TomlFloat(double value) implements TomlValue {
    }

    /**
     * A boolean value.
     *
     * @param value the value
     */
    record TomlBoolean(boolean value) implements TomlValue {
    }

    /**
     * An array value.
     *
     * @param elements the elements, in document order
     */
    record TomlArray(List<TomlValue> elements) implements TomlValue {

        /**
         * @param elements the elements
         */
        public TomlArray {
            elements = List.copyOf(elements);
        }
    }

    /**
     * A table value.
     *
     * @param members the members in document order
     */
    record TomlTable(Map<String, TomlValue> members) implements TomlValue {

        /**
         * @param members the members
         */
        public TomlTable {
            members = Collections.unmodifiableMap(new LinkedHashMap<>(members));
        }

        /**
         * @param name the member name
         * @return the member, or empty when the table does not carry it
         */
        public Optional<TomlValue> member(String name) {
            return Optional.ofNullable(members.get(name));
        }

        /**
         * @param name the member name
         * @return the member as a table, or empty when it is absent or not a table
         */
        public Optional<TomlTable> table(String name) {
            return member(name).flatMap(TomlValue::asTable);
        }
    }
}
