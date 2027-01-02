/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.buildsystem;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The caller-supplied mutation rendering input and the validation of its components.
 *
 * @since 0.1
 */
@DisplayName("MutationRenderInput")
class MutationRenderInputTest {

    @Test
    @DisplayName("validates the job directory, worker count and required components")
    void validatesInputComponents() {
        List<String> roots = List.of();

        assertAll(
                () -> assertThrows(NullPointerException.class,
                        () -> new MutationRenderInput(null, roots, "/tmp/job", 1),
                        "A mutation input needs a change list"),
                () -> assertThrows(NullPointerException.class,
                        () -> new MutationRenderInput("a/A.java:1-1", null, "/tmp/job", 1),
                        "A mutation input needs a source-root list"),
                () -> assertThrows(NullPointerException.class,
                        () -> new MutationRenderInput("a/A.java:1-1", roots, null, 1),
                        "A mutation input needs a job directory"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new MutationRenderInput("a/A.java:1-1", roots, " ", 1),
                        "A mutation input refuses a blank job directory"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new MutationRenderInput("a/A.java:1-1", roots, "/tmp/job", 0),
                        "A mutation input refuses a worker count below one"));
    }
}
