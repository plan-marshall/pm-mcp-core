/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.id;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.fail;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;

/**
 * The one definition keeps parity with the schemas that restate the two name grammars: the {@code name} pattern of the
 * role artifact schema ({@code id-role-name}) and the {@code harness} definition of the metrics schema
 * ({@code id-harness-id}). The patterns of the command and correlation ids are pinned beside them to the rows of the
 * identifier registry.
 * <p>
 * The schemas are read from the class path through {@link SchemaResource}, so a grammar that changes in a schema
 * without {@link RoleName} or {@link HarnessId} fails here instead of drifting between the code and its contract. The
 * pattern texts are contracts; nothing is generated.
 */
@DisplayName("Identifier pattern parity")
class IdentifierPatternParityTest {

    private static final String ROLE_ARTIFACT_SCHEMA = "de/planmarshall/core/role/role-artifact-v1.schema.json";

    private static final String METRICS_SCHEMA = "de/planmarshall/core/store/metrics.schema.json";

    /**
     * The pattern of a command id, the contract: the row {@code id-command-id} of the Identifier Registry
     * ({@code doc/specification/identifiers/01-general-rules-and-registry.adoc}).
     */
    private static final String SPECIFIED_COMMAND_ID = "^cmd-[0-9a-f]{16}$";

    /** The pattern of a correlation id, the contract: the row {@code id-correlation-id} of the same registry. */
    private static final String SPECIFIED_CORRELATION_ID = "^cor-[0-9a-f]{16}$";

    @Test
    @DisplayName("the name pattern of the role artifact schema is the role-name pattern")
    void roleNameEqualsSchema() {
        var expected = patternAt(ROLE_ARTIFACT_SCHEMA, "properties", "name");

        assertFalse(expected.isBlank(), "The schema should name the role-name pattern");
        assertEquals(RoleName.PATTERN.pattern(), expected, "The role name should equal the schema pattern");
    }

    @Test
    @DisplayName("the harness pattern of the metrics schema is the harness-id pattern")
    void harnessIdEqualsSchema() {
        var expected = patternAt(METRICS_SCHEMA, "$defs", "harness");

        assertFalse(expected.isBlank(), "The schema should name the harness-id pattern");
        assertEquals(HarnessId.PATTERN.pattern(), expected, "The harness id should equal the schema pattern");
    }

    @Test
    @DisplayName("the patterns of the command and correlation ids are the registry's patterns")
    void commandAndCorrelationIdsEqualRegistry() {
        assertAll(
                () -> assertEquals(SPECIFIED_COMMAND_ID, CommandId.PATTERN.pattern(),
                        "the command id should have the registry's pattern"),
                () -> assertEquals(SPECIFIED_CORRELATION_ID, CorrelationId.PATTERN.pattern(),
                        "the correlation id should have the registry's pattern"));
    }

    private static String patternAt(String schemaResource, String... path) {
        Object current = SchemaResource.load(schemaResource);
        for (var member : path) {
            current = SchemaResource.object(current).get(member);
        }
        var pattern = SchemaResource.object(current).get("pattern");
        if (pattern == null) {
            return fail("the schema declares no pattern at the named path");
        }
        return pattern.toString();
    }
}
