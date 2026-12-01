/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The reserved keywords of the role-artifact validator are the specification's list: the set mirrors the
 * reserved-keyword bullet of the Workflow DSL grammar (the authority the workflow verifier's own parity test reads), so
 * a word the grammar leaves positional cannot drift back into the validator and refuse a role the verifier admits.
 */
@DisplayName("The role keyword parity with the specification")
class RoleKeywordsSpecificationParityTest {

    /** The specification part whose reserved-keyword bullet is the list. */
    private static final Path SPECIFICATION = Path.of("../doc/specification/workflow-dsl/01-grammar.adoc");

    /** The bullet that opens the list. */
    private static final String BULLET = "* *Reserved keywords*:";

    /** The sentence that ends the list in the bullet. */
    private static final String LIST_END = "are reserved.";

    private static final Pattern KEYWORD = Pattern.compile("`([a-z_]+)`");

    @Test
    @DisplayName("the validator's reserved words are the specification's list")
    void shouldMatchTheSpecification() throws Exception {
        var bullet = Files.readAllLines(SPECIFICATION, UTF_8).stream()
                .filter(line -> line.startsWith(BULLET))
                .findFirst()
                .orElseThrow(() -> new AssertionError("the reserved-keyword bullet is missing from " + SPECIFICATION));
        var list = bullet.substring(BULLET.length(), bullet.indexOf(LIST_END, BULLET.length()));
        var declared = KEYWORD.matcher(list).results().map(result -> result.group(1))
                .collect(Collectors.toCollection(TreeSet::new));

        assertEquals(new TreeSet<>(RoleArtifactValidator.RESERVED_KEYWORDS), declared,
                "the role validator and the specification name one set");
    }
}
