/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.architecture;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonBoolean;
import de.planmarshall.core.role.corpus.JsonValue.JsonNull;
import de.planmarshall.core.role.corpus.JsonValue.JsonNumber;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.role.corpus.JsonValue.JsonString;

/**
 * The machine-local resolver enablement of the {@code derivation_resolvers} member (Domain Extensions § Axis-C resolver
 * enablement): an absent section or entry means enabled, only an explicit {@code false} disables a resolver, and a
 * malformed entry is refused and never read as a setting. The member is the unit under test: the reader takes its JSON,
 * never the whole {@code local-config.json}. The resolver ids and the property-name rules are the specification's closed
 * set, so the member documents are written literally.
 */
@DisplayName("The resolver enablement binding")
class ResolverEnablementTest {

    private static final String MAVEN = "maven";

    private static final String LSP = "lsp";

    /** The longest admissible resolver id: one letter and the 31 characters the pattern admits. */
    private static final String MAX_NAME = "a" + "0".repeat(31);

    /** One character beyond the longest admissible resolver id. */
    private static final String OVERLONG_NAME = MAX_NAME + "0";

    /** @return the admissible resolver names the closed pattern admits */
    static Stream<String> admissibleNames() {
        return Stream.of("a", "a1", "a-b", MAX_NAME);
    }

    private static JsonObject member(String name, JsonValue value) {
        var entries = new LinkedHashMap<String, JsonValue>();
        entries.put(name, value);
        return new JsonObject(entries);
    }

    private static JsonObject enabled(String name, boolean value) {
        return member(name, new JsonObject(Map.of("enabled", new JsonBoolean(value))));
    }

    private static ResolverEnablement enablementOf(ResolverEnablement.Reading reading) {
        return assertInstanceOf(ResolverEnablement.Reading.Enabled.class, reading,
                "A well-formed member is read as its enablement").enablement();
    }

    private static String refusalOf(ResolverEnablement.Reading reading) {
        return assertInstanceOf(ResolverEnablement.Reading.Refused.class, reading,
                "A malformed member is refused and never read").diagnostic();
    }

    @Nested
    @DisplayName("of an absent section")
    class AbsentSection {

        @Test
        @DisplayName("enables every resolver, the registered ones included")
        void enablesEveryResolver() {
            var enablement = enablementOf(ResolverEnablement.read(null));

            assertAll("An absent section is no deviation",
                    () -> assertTrue(enablement.isEnabled(MAVEN), "An absent entry enables the resolver"),
                    () -> assertTrue(enablement.isEnabled("gradle"), "A second resolver is enabled too"),
                    () -> assertTrue(enablement.disabled().isEmpty(), "No resolver is disabled"));
        }
    }

    @Nested
    @DisplayName("of one entry")
    class OneEntry {

        @Test
        @DisplayName("disables the resolver only on an explicit false")
        void explicitFalseDisables() {
            var enablement = enablementOf(ResolverEnablement.read(enabled(LSP, false)));

            assertAll("An explicit false disables the resolver",
                    () -> assertFalse(enablement.isEnabled(LSP), "The named resolver is disabled"),
                    () -> assertTrue(enablement.isEnabled(MAVEN), "An unmentioned resolver stays enabled"),
                    () -> assertTrue(enablement.disabled().contains(LSP), "The disabled resolver is reported"));
        }

        @Test
        @DisplayName("keeps a resolver enabled on an explicit true")
        void explicitTrueKeepsItEnabled() {
            var enablement = enablementOf(ResolverEnablement.read(enabled(LSP, true)));

            assertAll("An explicit true keeps the resolver enabled",
                    () -> assertTrue(enablement.isEnabled(LSP), "The named resolver stays enabled"),
                    () -> assertTrue(enablement.disabled().isEmpty(), "No resolver is disabled"));
        }

        @Test
        @DisplayName("enables an absent entry beside a present one")
        void absentEntryIsEnabled() {
            var enablement = enablementOf(ResolverEnablement.read(enabled(LSP, false)));

            assertTrue(enablement.isEnabled("documentation"), "An absent entry means enabled");
        }
    }

    @Nested
    @DisplayName("of a malformed member")
    class MalformedMember {

        @Test
        @DisplayName("refuses a section that is no object")
        void refusesASectionThatIsNoObject() {
            var diagnostic = refusalOf(ResolverEnablement.read(new JsonString("lsp")));

            assertTrue(diagnostic.contains("derivation_resolvers"),
                    "The refusal names the member it could not read");
        }

        @Test
        @DisplayName("refuses an entry whose value is no object")
        void refusesAnEntryThatIsNoObject() {
            var diagnostic = refusalOf(ResolverEnablement.read(member(LSP, new JsonBoolean(true))));

            assertTrue(diagnostic.contains(LSP), "The refusal names the malformed entry");
        }

        @Test
        @DisplayName("refuses an entry that carries no enabled member")
        void refusesAnEntryWithoutEnabled() {
            var diagnostic = refusalOf(ResolverEnablement.read(member(LSP, new JsonObject(Map.of()))));

            assertTrue(diagnostic.contains("enabled"), "The refusal names the missing member");
        }

        @Test
        @DisplayName("refuses an enabled value that is no boolean")
        void refusesANonBooleanEnabled() {
            var diagnostic = refusalOf(ResolverEnablement.read(member(LSP, new JsonObject(Map.of("enabled", new JsonNumber(BigDecimal.ONE, true))))));

            assertTrue(diagnostic.contains("enabled"), "The refusal names the non-boolean value");
        }

        @Test
        @DisplayName("refuses an entry beside its enabled member")
        void refusesAnAdditionalMember() {
            var entries = new LinkedHashMap<String, JsonValue>();
            entries.put("enabled", new JsonBoolean(false));
            entries.put("reason", new JsonString("locally broken"));
            var diagnostic = refusalOf(ResolverEnablement.read(member(LSP, new JsonObject(entries))));

            assertTrue(diagnostic.contains("reason"), "The refusal names the unknown member");
        }

        @Test
        @DisplayName("refuses a property name outside the closed pattern")
        void refusesAnUnknownPropertyName() {
            var diagnostic = refusalOf(ResolverEnablement.read(enabled("LSP", false)));

            assertTrue(diagnostic.contains("LSP"), "The refusal names the inadmissible property");
        }

        @Test
        @DisplayName("refuses an entry for the project-script resolver")
        void refusesTheProjectScript() {
            var diagnostic = refusalOf(ResolverEnablement.read(enabled("project-script", false)));

            assertAll("The project-script resolver carries no entry",
                    () -> assertTrue(diagnostic.contains("project-script"), "The refusal names the resolver"),
                    () -> assertTrue(enablementOf(ResolverEnablement.read(null)).isEnabled("project-script"),
                            "Its enrolment is its enablement"));
        }

        @Test
        @DisplayName("refuses a JSON null member")
        void refusesAJsonNull() {
            var diagnostic = refusalOf(ResolverEnablement.read(new JsonNull()));

            assertTrue(diagnostic.contains("derivation_resolvers"),
                    "An explicit null is no object and is refused");
        }
    }

    @Nested
    @DisplayName("of the property-name pattern")
    class PropertyNames {

        @ParameterizedTest
        @MethodSource("de.planmarshall.core.architecture.ResolverEnablementTest#admissibleNames")
        @DisplayName("accepts a name the pattern admits")
        void acceptsAnAdmissibleName(String name) {
            var enablement = enablementOf(ResolverEnablement.read(enabled(name, false)));

            assertAll("The admissible name is read",
                    () -> assertFalse(enablement.isEnabled(name), "The named resolver is disabled"),
                    () -> assertTrue(enablement.disabled().contains(name), "The name is reported disabled"));
        }

        @Test
        @DisplayName("refuses a name longer than the pattern admits")
        void refusesAnOverlongName() {
            var diagnostic = refusalOf(ResolverEnablement.read(enabled(OVERLONG_NAME, false)));

            assertTrue(diagnostic.contains(OVERLONG_NAME), "A name beyond the maximum is refused");
        }
    }
}
