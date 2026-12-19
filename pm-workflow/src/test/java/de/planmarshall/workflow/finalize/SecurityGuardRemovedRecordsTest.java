/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.finalize.SecurityGuardRemoved.Candidate;
import de.planmarshall.workflow.finalize.SecurityGuardRemoved.RemovedLine;

/**
 * Proves that the builder of {@link Candidate} builds the value of its canonical constructor.
 */
// The file path fixture and SHA shape are contract literals of this test.
@EnableGeneratorController
@DisplayName("Removed guard candidate builder")
class SecurityGuardRemovedRecordsTest {

    @Test
    @DisplayName("the builder builds the candidate the canonical constructor builds")
    void candidateBuilderEqualsConstructor() {
        var file = "src/" + Generators.letterStrings(3, 12).next() + ".java";
        var baseFile = "src/" + Generators.letterStrings(3, 12).next() + ".java";
        var base = "%040x".formatted(Generators.longs().next());
        var head = "%040x".formatted(Generators.longs().next());
        var lines = List.of(new RemovedLine(Generators.integers(1, 500).next(),
                Generators.letterStrings(3, 20).next()));
        var constructed = new Candidate(file, baseFile, base, head, lines);
        var built = Candidate.builder().filePath(file).baseFilePath(baseFile).baseCommit(base).headCommit(head)
                .removedLines(lines).build();

        assertEquals(constructed, built, "the builder builds the same removed guard candidate");
    }

    @Test
    @DisplayName("the builder refuses a missing file like the constructor")
    void candidateBuilderRefusesMissingFile() {
        var builder = Candidate.builder().baseCommit("%040x".formatted(Generators.longs().next()))
                .headCommit("%040x".formatted(Generators.longs().next()))
                .removedLines(List.of(new RemovedLine(1, "x")));

        var exception = assertThrows(NullPointerException.class, builder::build,
                "the builder refuses a missing file");

        assertEquals("filePath", exception.getMessage(), "the refusal names the missing file");
    }
}
