/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.GitMetadata;
import de.planmarshall.core.store.JobRecord.Seccomp;

/**
 * {@link LaunchReport} keeps parity with {@code launch-report.schema.json}: the nine members in schema order, the four
 * required members, the {@code confinement}, {@code seccomp}, {@code egress} and {@code git_metadata} enumerations, the
 * Landlock minimum and the closed object. The schema is the file beside the class, read from the class path through
 * {@link SchemaResource}.
 * <p>
 * Every datum in this class is a contract: the schema file, its members and bounds are the specification.
 */
@DisplayName("Launch report schema parity")
class LaunchReportSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/runtime/job/launch-report.schema.json";

    /** The members of the report in the order the schema declares them. */
    private static final List<String> MEMBERS = List.of("pm_exec", "pid", "process_started_at", "confinement",
            "landlock_abi", "seccomp", "egress", "git_metadata", "no_new_privs");

    private static Map<?, ?> schema;
    private static Map<?, ?> properties;

    @BeforeAll
    static void readSchema() {
        schema = SchemaResource.load(SCHEMA);
        properties = SchemaResource.object(schema.get("properties"));
    }

    @Test
    @DisplayName("the members and the required members are the schema's, in its order")
    void membersEqualSchema() {
        assertAll("the launch report members equal the schema's",
                () -> assertEquals(MEMBERS, names(properties.keySet()), "the properties follow the schema order"),
                () -> assertEquals(List.of("pid", "process_started_at", "confinement", "landlock_abi"),
                        names(SchemaResource.array(schema.get("required"))),
                        "the four members are required"),
                () -> assertEquals(Boolean.FALSE, schema.get("additionalProperties"),
                        "the schema stays closed"));
    }

    @Test
    @DisplayName("the enumerations and the Landlock minimum are the parser's")
    void valuesEqualParser() {
        assertAll("the values equal the parser's",
                () -> assertEquals(wireNames(Confinement.values(), Confinement::wireName),
                        enumOf("confinement"), "the confinement values are the parser's"),
                () -> assertEquals(wireNames(GitMetadata.values(), GitMetadata::wireName),
                        enumOf("git_metadata"), "the git metadata values are the parser's"),
                () -> assertEquals(wireNames(Seccomp.values(), Seccomp::wireName),
                        enumOf("seccomp"), "the seccomp values are the parser's"),
                () -> assertEquals(LaunchReport.EGRESS_VALUES, enumOf("egress"),
                        "the egress values are the parser's set"),
                () -> assertEquals(LaunchReport.MIN_LANDLOCK_ABI, ((Number) SchemaResource.object(
                        properties.get("landlock_abi")).get("minimum")).intValue(),
                        "the Landlock ABI minimum is the parser's"));
    }

    @Test
    @DisplayName("the two ABI rules are the parser's floor and partial level")
    void abiRulesEqualParser() {
        var allOf = SchemaResource.array(schema.get("allOf"));
        var confined = SchemaResource.object(allOf.getFirst());
        var partial = SchemaResource.object(allOf.get(1));
        var confinedAbi = SchemaResource.object(
                SchemaResource.object(SchemaResource.object(confined.get("then")).get("properties"))
                        .get("landlock_abi"));
        var partialAbi = SchemaResource.object(
                SchemaResource.object(SchemaResource.object(partial.get("then")).get("properties"))
                        .get("landlock_abi"));

        assertAll("The ABI rules are the parser's",
                () -> assertEquals("confined", constOf(confined, "if", "confinement"),
                        "the first rule is the confined level"),
                () -> assertEquals(LaunchReport.MIN_CONFINED_ABI, number(confinedAbi.get("minimum")),
                        "a confined report needs the parser's ABI floor"),
                () -> assertEquals("partial(abi=2)", constOf(partial, "if", "confinement"),
                        "the second rule is the ABI-2 level"),
                () -> assertEquals(LaunchReport.PARTIAL_ABI, number(partialAbi.get("const")),
                        "a partial(abi=2) report names the parser's ABI"));
    }

    private static Object constOf(Map<?, ?> rule, String branch, String name) {
        return SchemaResource.object(SchemaResource.object(
                SchemaResource.object(rule.get(branch)).get("properties")).get(name)).get("const");
    }

    private static int number(Object value) {
        return ((Number) value).intValue();
    }

    private static Set<String> enumOf(String member) {
        return SchemaResource.array(SchemaResource.object(properties.get(member)).get("enum")).stream()
                .filter(Objects::nonNull).map(String::valueOf).collect(Collectors.toUnmodifiableSet());
    }

    private static <E> Set<String> wireNames(E[] values, Function<E, String> wireName) {
        return Arrays.stream(values).map(wireName).collect(Collectors.toUnmodifiableSet());
    }

    private static List<String> names(Collection<?> values) {
        return values.stream().map(String::valueOf).toList();
    }
}
