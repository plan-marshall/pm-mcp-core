/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The reader of a numeric limit from a properties resource (PM-ARCH-8, PM-IMPL-5): the present resource is read, and
 * an absent resource, an absent key, a non-numeric value and a negative value fail the load instead of defaulting. The
 * int-ranged read reads up to {@link Integer#MAX_VALUE} and refuses a larger value the same way, by name; the two edge
 * values are the contract of that range.
 */
@EnableGeneratorController
@DisplayName("LimitProperties")
class LimitPropertiesTest {

    private static final String RESOURCE = "/de/planmarshall/core/config/alternate-limits.properties";
    private static final String KEY = "pm.core.test.limit";

    @Test
    @DisplayName("reads the value of the resource")
    void readsTheValue() {
        assertEquals(42, LimitProperties.read(RESOURCE, KEY), "the reader must return the resource value");
    }

    @Test
    @DisplayName("an absent resource fails the load instead of defaulting")
    void anAbsentResourceFails() {
        assertThrows(IllegalStateException.class,
                () -> LimitProperties.read("/de/planmarshall/core/config/absent.properties", KEY),
                "an absent resource must fail the load");
    }

    @Test
    @DisplayName("an absent key fails the load instead of defaulting")
    void anAbsentKeyFails() {
        var properties = new Properties();

        assertThrows(IllegalStateException.class, () -> LimitProperties.value(properties, KEY, "limits"),
                "an absent key must fail the load");
    }

    @Test
    @DisplayName("a non-numeric value fails the load instead of defaulting")
    void aNonNumericValueFails() {
        var properties = new Properties();
        var key = CoreGenerators.lowerCaseWords(3, 12).next();
        properties.setProperty(key, CoreGenerators.lowerCaseWords(3, 12).next());

        assertThrows(IllegalStateException.class, () -> LimitProperties.value(properties, key, "limits"),
                "a non-numeric value must fail the load");
    }

    @Test
    @DisplayName("a negative value fails the load instead of defaulting")
    void aNegativeValueFails() {
        var properties = new Properties();
        var key = CoreGenerators.lowerCaseWords(3, 12).next();
        properties.setProperty(key, "-" + Generators.longs(1, 1_000).next());

        assertThrows(IllegalStateException.class, () -> LimitProperties.value(properties, key, "limits"),
                "a negative value must fail the load");
    }

    @Test
    @DisplayName("a malformed escape fails the load, naming the resource and the key")
    void aMalformedEscapeFails() {
        // contract: the malformed escape is the content of the fixture resource, its key the key it is written under
        var malformed = "/de/planmarshall/core/config/malformed-limits.properties";
        var malformedKey = "pm.core.test.malformed";

        var refusal = assertThrows(IllegalStateException.class,
                () -> LimitProperties.read(malformed, malformedKey), "a malformed escape must fail the load");

        assertAll("the malformed-escape refusal",
                () -> assertTrue(refusal.getMessage().contains("malformed escape"),
                        "the refusal says the escape is malformed"),
                () -> assertTrue(refusal.getMessage().contains(malformedKey), "the refusal names the limit key"),
                () -> assertTrue(refusal.getMessage().contains(malformed), "the refusal names the resource"));
    }

    @Test
    @DisplayName("a non-hex escape in a key fails the load, naming the key as written")
    void aNonHexKeyEscapeFails() {
        // contract: the non-hex escape is the content of the fixture's key, written with a backslash-u escape
        var malformed = "/de/planmarshall/core/config/malformed-key-limits.properties";
        var key = "pm.core.test.bad\\u00ZZ";

        var refusal = assertThrows(IllegalStateException.class,
                () -> LimitProperties.read(malformed, "pm.core.test.limit"),
                "a non-hex escape in a key must fail the load");

        assertAll("the key-escape refusal",
                () -> assertTrue(refusal.getMessage().contains(key), "the refusal names the key as written"),
                () -> assertTrue(refusal.getMessage().contains(malformed), "the refusal names the resource"));
    }

    @Test
    @DisplayName("a truncated escape in a key fails the load, naming the key as written")
    void aTruncatedKeyEscapeFails() {
        // contract: the truncated escape is the content of the fixture's key, written with a backslash-u escape
        var malformed = "/de/planmarshall/core/config/truncated-key-limits.properties";
        var key = "pm.core.test.bad\\u00";

        var refusal = assertThrows(IllegalStateException.class,
                () -> LimitProperties.read(malformed, "pm.core.test.limit"),
                "a truncated escape in a key must fail the load");

        assertAll("the truncated-key refusal",
                () -> assertTrue(refusal.getMessage().contains(key), "the refusal names the key as written"),
                () -> assertTrue(refusal.getMessage().contains(malformed), "the refusal names the resource"));
    }

    @Test
    @DisplayName("a key with a valid escape reads, so the refusal is specific to the fault")
    void aValidKeyEscapeReads() {
        // contract: the fixture's key, written with a valid backslash-u escape, decodes to pm.core.test.badA
        var control = "/de/planmarshall/core/config/escaped-key-control-limits.properties";

        assertEquals(42, LimitProperties.read(control, "pm.core.test.badA"),
                "the valid key escape must read its value");
    }

    @Test
    @DisplayName("a well-formed escape before the malformed one is not the key that is named")
    void aWellFormedEscapeIsNotNamed() {
        // contract: the resource holds a valid escape under pm.core.test.escaped before the malformed one
        var malformed = "/de/planmarshall/core/config/malformed-limits.properties";

        var refusal = assertThrows(IllegalStateException.class,
                () -> LimitProperties.read(malformed, "pm.core.test.malformed"), "the malformed escape must fail");

        assertAll("the scanned refusal",
                () -> assertTrue(refusal.getMessage().contains("pm.core.test.malformed"),
                        "the malformed key is named"),
                () -> assertFalse(refusal.getMessage().contains("pm.core.test.escaped"),
                        "the well-formed key is not named"));
    }

    @Test
    @DisplayName("a malformed escape on a line without a separator names no key but names the resource")
    void aMalformedEscapeWithoutAKeyNamesTheResource() {
        // contract: the resource's only line has a malformed escape and no key separator
        var nameless = "/de/planmarshall/core/config/malformed-key-less-limits.properties";

        var refusal = assertThrows(IllegalStateException.class,
                () -> LimitProperties.read(nameless, "pm.core.test.limit"), "the nameless escape must fail");

        assertAll("the nameless refusal",
                () -> assertTrue(refusal.getMessage().contains("an unnamed key"), "the refusal names no key"),
                () -> assertTrue(refusal.getMessage().contains(nameless), "the refusal names the resource"));
    }

    @Test
    @DisplayName("an escaped key is named decoded, not with its escape characters")
    void anEscapedKeyIsNamedDecoded() {
        // contract: the fixture's key is written with escaped separators; the refusal names the decoded key
        var escaped = "/de/planmarshall/core/config/escaped-key-limits.properties";

        var refusal = assertThrows(IllegalStateException.class,
                () -> LimitProperties.read(escaped, "pm.core.test.limit"), "the malformed escape must fail");

        assertTrue(refusal.getMessage().contains("'pm.core.test.limit'"), "the decoded key is named");
    }

    @Test
    @DisplayName("a continued value keeps the key of its logical line")
    void aContinuedValueKeepsItsKey() {
        // contract: the malformed escape sits on the continuation line of pm.core.test.limit
        var continued = "/de/planmarshall/core/config/continued-limits.properties";

        var refusal = assertThrows(IllegalStateException.class,
                () -> LimitProperties.read(continued, "pm.core.test.limit"), "the malformed escape must fail");

        assertTrue(refusal.getMessage().contains("'pm.core.test.limit'"), "the logical line's key is named");
    }

    @Test
    @DisplayName("a truncated escape names its key instead of no key")
    void aTruncatedEscapeNamesItsKey() {
        // contract: the fixture's escape has fewer than four hex digits
        var truncated = "/de/planmarshall/core/config/truncated-limits.properties";

        var refusal = assertThrows(IllegalStateException.class,
                () -> LimitProperties.read(truncated, "pm.core.test.limit"), "the truncated escape must fail");

        assertTrue(refusal.getMessage().contains("'pm.core.test.limit'"), "the truncated escape's key is named");
    }

    @Test
    @DisplayName("an escaped backslash before the fault is not named")
    void anEscapedBackslashIsNotNamed() {
        // contract: the first line's \\u00ZZ is a literal backslash and text, the second line is the fault
        var escaped = "/de/planmarshall/core/config/escaped-backslash-limits.properties";

        var refusal = assertThrows(IllegalStateException.class,
                () -> LimitProperties.read(escaped, "pm.core.test.limit"), "the malformed escape must fail");

        assertFalse(refusal.getMessage().contains("'literal'"), "the escaped-backslash key is not named");
    }

    @Test
    @DisplayName("reads an int-ranged value of the resource")
    void readsAnIntRangedValue() {
        assertEquals(42, LimitProperties.readInt(RESOURCE, KEY), "the int reader must return the resource value");
    }

    @Test
    @DisplayName("reads the largest int value")
    void readsTheLargestIntValue() {
        assertEquals(Integer.MAX_VALUE, LimitProperties.intRanged(Integer.MAX_VALUE, KEY, RESOURCE),
                "the largest int value must be read");
    }

    @Test
    @DisplayName("a value above the int range fails the load, naming the resource and key")
    void aValueAboveTheIntRangeFails() {
        // contract: the overflowing value is the content of the fixture resource, under pm.core.test.overflow
        var overflowKey = "pm.core.test.overflow";
        var value = LimitProperties.read(RESOURCE, overflowKey);

        var refusal = assertThrows(IllegalStateException.class,
                () -> LimitProperties.intRanged(value, overflowKey, RESOURCE),
                "a value above the int range must fail the load");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains(overflowKey), "the refusal must name the limit key"),
                () -> assertTrue(refusal.getMessage().contains(RESOURCE), "the refusal must name the resource"));
    }

    @Test
    @DisplayName("an int-ranged resource value above the range fails, naming resource and key")
    void aResourceValueAboveTheIntRangeFails() {
        // contract: the overflowing value is the content of the fixture resource, under this key
        var overflowKey = "pm.core.test.overflow";

        var refusal = assertThrows(IllegalStateException.class,
                () -> LimitProperties.readInt(RESOURCE, overflowKey), "an overflowing value must fail the load");

        assertAll("the overflow refusal",
                () -> assertTrue(refusal.getMessage().contains(overflowKey), "the refusal names the limit key"),
                () -> assertTrue(refusal.getMessage().contains(RESOURCE), "the refusal names the resource"));
    }
}
