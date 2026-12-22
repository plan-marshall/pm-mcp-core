/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.SchemaResource;

/**
 * Loads the plain-file gate fixtures below {@code ported/gate} from the test class path.
 * <p>
 * Contract: the fixture data is the golden data and is never generated. The directory and the pinned commit are stated
 * in {@code PROVENANCE.txt}; a fixture file a test names must exist, so a renamed file fails the suite instead of
 * silently emptying a case.
 *
 * @since 0.1
 */
@UtilityClass
final class GateFixtures {

    private static final String DIRECTORY = "ported/gate/";

    /**
     * Loads one fixture as a JSON tree.
     *
     * @param name the file name below {@code ported/gate}
     * @return the parsed document
     * @throws IllegalStateException if the file is missing or unreadable
     */
    static Map<?, ?> load(String name) {
        try (InputStream stream = GateFixtures.class.getClassLoader().getResourceAsStream(DIRECTORY + name)) {
            if (stream == null) {
                throw new IllegalStateException("the gate fixture is missing: " + DIRECTORY + name);
            }
            return SchemaResource.object(SchemaResource.parse(new String(stream.readAllBytes(), StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new UncheckedIOException("the gate fixture is unreadable: " + name, e);
        }
    }

    /**
     * @param owner the object holding the member
     * @param name  the member name
     * @return the member's array as a list
     */
    static List<?> array(Map<?, ?> owner, String name) {
        return SchemaResource.array(Objects.requireNonNull(owner.get(name), name));
    }

    /**
     * @param owner the object holding the member
     * @param name  the member name
     * @return the member's object as a map
     */
    static Map<?, ?> object(Map<?, ?> owner, String name) {
        return SchemaResource.object(Objects.requireNonNull(owner.get(name), name));
    }

    /**
     * @param owner the object holding the member
     * @param name  the member name
     * @return the member's value as a string, or {@code null} for a JSON null
     */
    static String string(Map<?, ?> owner, String name) {
        Object value = owner.get(name);
        return value == null ? null : String.valueOf(value);
    }

    /**
     * @param value a JSON array
     * @return its elements as strings
     */
    static List<String> strings(Object value) {
        return SchemaResource.array(value).stream().filter(Objects::nonNull).map(String::valueOf).toList();
    }

    /**
     * @param owner the object holding the member
     * @param name  the member name
     * @return the member's array as strings, empty when the member is absent
     */
    static List<String> strings(Map<?, ?> owner, String name) {
        Object value = owner.get(name);
        return value == null ? List.of() : strings(value);
    }

    /**
     * @param owner the object holding the member
     * @param name  the member name
     * @return the member's value as an integer
     */
    static int number(Map<?, ?> owner, String name) {
        return ((Number) Objects.requireNonNull(owner.get(name), name)).intValue();
    }

    /**
     * @param value a JSON array of objects
     * @return each object, in order
     */
    static List<Map<?, ?>> objects(Object value) {
        if (value == null) {
            return List.of();
        }
        List<Map<?, ?>> objects = new ArrayList<>();
        for (Object element : SchemaResource.array(value)) {
            objects.add(SchemaResource.object(element));
        }
        return objects;
    }
}
