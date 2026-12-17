/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.config.LimitProperties;

/**
 * The overdue wait detection and its limits resource (Runtime Lifecycle Specification, Overdue Waits; Timeouts &amp;
 * Budgets Specification, Overdue Factor and Long-Wait Factor). The factor values and the stalled threshold block are the
 * specification's contract values; the fixture's spans are contract boundary values.
 */
@DisplayName("Overdue wait detection")
class OverdueWaitDetectorTest {

    @Nested
    @DisplayName("limits resource")
    class Limits {

        private static final String RESOURCE = StalledScopeDetector.LIMITS;
        private static final String OVERDUE_KEY = "pm.runtime.overdue-factor";
        private static final String LONG_WAIT_KEY = "pm.runtime.long-wait-factor";

        @Test
        @DisplayName("the overdue factor is read from the limits resource as three")
        void overdueFactorReadFromResource() {
            // contract: the overdue factor is 3 (Timeouts & Budgets Specification, Overdue Factor)
            assertEquals(3, LimitProperties.read(RESOURCE, OVERDUE_KEY), "the overdue factor is read as three");
        }

        @Test
        @DisplayName("the long-wait factor is read from the limits resource as ten")
        void longWaitFactorReadFromResource() {
            // contract: the long-wait factor is 10 (Timeouts & Budgets Specification, Long-Wait Factor)
            assertEquals(10, LimitProperties.read(RESOURCE, LONG_WAIT_KEY), "the long-wait factor is read as ten");
        }

        @Test
        @DisplayName("a missing factor key is a fault of the build, never defaulted")
        void missingFactorKeyFailsLoad() {
            var properties = new Properties();
            assertAll(
                    () -> assertThrows(IllegalStateException.class,
                            () -> LimitProperties.value(properties, OVERDUE_KEY, "limits"),
                            "a missing overdue factor key fails the load"),
                    () -> assertThrows(IllegalStateException.class,
                            () -> LimitProperties.value(properties, LONG_WAIT_KEY, "limits"),
                            "a missing long-wait factor key fails the load"));
        }

        @Test
        @DisplayName("a non-numeric factor value is a fault of the build, never defaulted")
        void nonNumericFactorValueFailsLoad() {
            var properties = new Properties();
            properties.setProperty(OVERDUE_KEY, "not-a-number");
            properties.setProperty(LONG_WAIT_KEY, "not-a-number");
            assertAll(
                    () -> assertThrows(IllegalStateException.class,
                            () -> LimitProperties.value(properties, OVERDUE_KEY, "limits"),
                            "a non-numeric overdue factor is refused"),
                    () -> assertThrows(IllegalStateException.class,
                            () -> LimitProperties.value(properties, LONG_WAIT_KEY, "limits"),
                            "a non-numeric long-wait factor is refused"));
        }

        @Test
        @DisplayName("the stalled threshold block between its tags stays byte-identical to the base text")
        void stalledThresholdBlockStaysByteIdentical() throws IOException {
            // contract: the include block of Timeouts & Budgets Specification, Stalled Threshold, at d9f4aa11
            var expected = "# tag::stalled-threshold[]\npm.runtime.stalled-threshold-seconds=600\n"
                    + "# end::stalled-threshold[]\n";
            try (var in = OverdueWaitDetectorTest.class.getResourceAsStream(RESOURCE)) {
                assertTrue(in != null, "the limits resource must be readable");
                var text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                assertTrue(text.contains(expected), "the stalled-threshold include block stays byte-identical");
            }
        }
    }
}
