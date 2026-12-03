/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.onboarding;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;

/**
 * The {@code onboard_run} values of {@link OnboardRun} are the schema's: every run the code can persist is a value the
 * status schema admits, so the enum and the schema cannot drift apart unseen (the drift that left {@code auto} out of
 * the schema).
 */
@DisplayName("The onboard run parity with the status schema")
class OnboardRunSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/status.schema.json";

    @Test
    @DisplayName("every onboard run is a value of the schema's onboard_run enum")
    void everyRunIsInTheSchema() {
        var properties = SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));
        var onboardRun = SchemaResource.object(properties.get("onboard_run"));
        List<String> admitted = SchemaResource.array(onboardRun.get("enum")).stream().map(String::valueOf).toList();

        Arrays.stream(OnboardRun.values())
                .forEach(run -> assertTrue(admitted.contains(run.wireName()),
                        "the schema admits the onboard run " + run.wireName()));
    }
}
