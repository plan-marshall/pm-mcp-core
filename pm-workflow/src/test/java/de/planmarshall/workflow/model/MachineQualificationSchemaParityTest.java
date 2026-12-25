/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.model;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.qualification.RoleTopics;
import de.planmarshall.core.role.qualification.Topic;
import de.planmarshall.core.store.StoreRefusal;

/**
 * Pins the required members of {@link MachineQualification} and their bounds to {@code machine-config.schema.json} of
 * {@code pm-runtime}: a value at a bound of the schema is read, the next one beyond it is refused. The schema is read by
 * path relative to this module's base directory, the working directory of a Surefire run, because {@code pm-workflow}
 * may not depend on {@code pm-runtime} (ADR {@code workflow-model/006}).
 */
@DisplayName("Machine qualification schema parity")
class MachineQualificationSchemaParityTest {

    private static final Path SCHEMA =
            Path.of("../pm-runtime/src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json");

    @TempDir
    Path base;

    static Stream<String> requiredMembers() {
        return SchemaResource.array(schema().get("required")).stream().map(String.class::cast);
    }

    @Test
    @DisplayName("a document of the schema's required members alone is read, so the class requires no other")
    void requiredMembersSuffice() {
        var document = minimalDocument();

        assertAll(
                () -> assertFalse(document.isEmpty(), "the schema requires members of the document"),
                () -> assertTrue(reads(document), "the required members of the schema suffice"));
    }

    @ParameterizedTest
    @MethodSource("requiredMembers")
    @DisplayName("a member the schema requires is required")
    void requiredMemberIsRequired(String member) {
        var document = minimalDocument();
        document.remove(member);

        assertFalse(reads(document), "a document without the required member is refused");
    }

    @ParameterizedTest
    @MethodSource("requiredMembers")
    @DisplayName("the bounds of a required member are those of the schema")
    void boundsAreThoseOfTheSchema(String member) {
        var property = SchemaResource.object(properties().get(member));
        var minimum = bound(property, "minimum");
        var maximum = property.containsKey("maximum") || property.containsKey("const")
                ? bound(property, "maximum") : Long.MAX_VALUE;

        assertAll(
                () -> assertTrue(reads(with(member, minimum)), "the lower bound of the schema is read"),
                () -> assertFalse(reads(with(member, minimum - 1)), "a value below the lower bound is refused"),
                () -> assertTrue(reads(with(member, maximum)), "the upper bound of the schema is read"),
                () -> assertEquals(maximum == Long.MAX_VALUE, reads(with(member, maximum == Long.MAX_VALUE
                                ? maximum : maximum + 1)), "only a value above a stated bound is refused"));
    }

    private static long bound(Map<?, ?> property, String keyword) {
        return ((Number) (property.containsKey("const") ? property.get("const") : property.get(keyword))).longValue();
    }

    private static Map<String, Long> minimalDocument() {
        var document = new LinkedHashMap<String, Long>();
        requiredMembers().forEach(member -> document.put(member,
                bound(SchemaResource.object(properties().get(member)), "minimum")));
        return document;
    }

    private static Map<String, Long> with(String member, long value) {
        var document = minimalDocument();
        document.put(member, value);
        return document;
    }

    /** Whether the class reads the document: a role without a record is then unqualified, else the call is refused. */
    private boolean reads(Map<String, Long> document) {
        var file = base.resolve("machine-config.json");
        try {
            Files.writeString(file, document.entrySet().stream()
                    .map(entry -> "\"%s\":%s".formatted(entry.getKey(), entry.getValue()))
                    .collect(Collectors.joining(",", "{", "}")), UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        var lookup = new MachineQualification(GraderFixtures.store(base.resolve("qualification")), file, List::of,
                role -> new RoleTopics(EnumSet.of(Topic.OWN)), GraderFixtures.CORPUS_REVISION);
        try {
            return lookup.qualifiedForm(GraderFixtures.ROLE, GraderFixtures.role().qualificationDigest(),
                    RoleForm.FRESH).isEmpty();
        } catch (StoreRefusal _) {
            return false;
        }
    }

    private static Map<?, ?> properties() {
        return SchemaResource.object(schema().get("properties"));
    }

    private static Map<?, ?> schema() {
        try {
            return SchemaResource.object(SchemaResource.parse(Files.readString(SCHEMA, UTF_8)));
        } catch (IOException e) {
            throw new UncheckedIOException("the schema of the machine configuration is not at " + SCHEMA, e);
        }
    }
}
