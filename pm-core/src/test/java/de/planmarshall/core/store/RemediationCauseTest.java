/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;

/**
 * The remediation causes of the status ({@link RemediationCause}) are the values the status schema declares for the
 * member {@code remediation_cause}: the expected set is read from the schema at run time, so a value added to one
 * side alone fails here.
 */
@DisplayName("Remediation cause")
class RemediationCauseTest {

    private static final String SCHEMA = "de/planmarshall/core/store/status.schema.json";

    @Test
    @DisplayName("the causes are the values of the schema's enumeration, in its order, and each reads back")
    void causesAreTheSchemasValues() {
        var member = SchemaResource.object(SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"))
                .get("remediation_cause"));
        var declared = SchemaResource.array(member.get("enum")).stream().filter(Objects::nonNull)
                .map(String::valueOf).toList();

        var named = Arrays.stream(RemediationCause.values()).map(RemediationCause::wireName).toList();

        assertAll("The remediation causes",
                () -> assertEquals(declared, named, "The enum mirrors the schema's values"),
                () -> assertEquals(Arrays.stream(RemediationCause.values()).map(Optional::of).toList(),
                        declared.stream().map(RemediationCause::fromWireName).toList(),
                        "Each declared value reads back as its cause"),
                () -> assertEquals(Optional.empty(), RemediationCause.fromWireName("remediation"),
                        "A value outside the schema is no cause"));
    }
}
