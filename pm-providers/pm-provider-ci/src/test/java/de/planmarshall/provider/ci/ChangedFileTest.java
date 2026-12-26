/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;

/** The paths a forge's list of changed files stands for. */
@EnableGeneratorController
@DisplayName("A changed file of a pull request")
class ChangedFileTest {

    private final String path = "new/" + Generators.letterStrings(5, 20).next();
    private final String oldPath = "old/" + Generators.letterStrings(5, 20).next();

    @Test
    @DisplayName("a renamed file stands for its new and its old path, each path once and in the forge's order")
    void paths() {
        var other = new ChangedFile("other", "other", false);
        var renamed = new ChangedFile(path, oldPath, true);
        var twin = new ChangedFile(oldPath, null, false);

        assertAll("the changed paths",
                () -> assertEquals(List.of("other", path, oldPath), ChangedFile.paths(List.of(other, renamed)),
                        "the old path should follow the new one"),
                () -> assertEquals(List.of(path, oldPath), ChangedFile.paths(List.of(renamed, twin)),
                        "a path of another entry should stand once"),
                () -> assertEquals(List.of(), ChangedFile.paths(List.of()), "no entry changes no path"));
    }

    @Test
    @DisplayName("the entries name every path unless a renamed file does not say from where")
    void nameEveryPath() {
        assertAll("the completeness",
                () -> assertTrue(ChangedFile.nameEveryPath(List.of(new ChangedFile(path, oldPath, true),
                        new ChangedFile("other", null, false))), "both paths of the rename are named"),
                () -> assertFalse(ChangedFile.nameEveryPath(List.of(new ChangedFile(path, null, true))),
                        "the old path is missing"),
                () -> assertFalse(ChangedFile.nameEveryPath(List.of(new ChangedFile(path, path, true))),
                        "the new path is no old one"));
    }

    @Test
    @DisplayName("refuses an entry without a path")
    void refusesNoPath() {
        assertThrows(NullPointerException.class, () -> new ChangedFile(null, oldPath, true),
                "an entry should have a path");
    }
}
