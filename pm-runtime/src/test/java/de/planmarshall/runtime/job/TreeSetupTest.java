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

import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.spi.TreeStatusPort;
import de.planmarshall.core.spi.TreeStatusPort.TreeStatus;

/**
 * When the change of a tree to another commit is told ({@link TreeSetup}). The jobs of a tree are proved by
 * {@link TreeSetupJobTest}.
 */
@EnableGeneratorController
@DisplayName("TreeSetup")
class TreeSetupTest {

    /** The enrolled path of the script: any file will do. */
    private static final String SCRIPT = "setup.sh";

    @TempDir
    Path tree;

    private final TreeSetup setup = new TreeSetup();
    private final List<Optional<TreeStatus>> told = new ArrayList<>();
    private String identity;
    private TreeStatus first;

    @BeforeEach
    void describe() throws IOException {
        Files.createFile(tree.resolve(SCRIPT));
        identity = Generators.letterStrings(4, 12).next();
        first = status("", List.of());
    }

    private static TreeStatus status(String more, List<String> changed) {
        return new TreeStatus(Generators.letterStrings(4, 12).next() + more, changed, List.of(), List.of());
    }

    /** Finds the script due in the tree, and asks once more after git has another answer. */
    private boolean isStillDue(TreeStatus second) throws IOException {
        TreeStatusPort git = createStrictMock(TreeStatusPort.class);
        expect(git.read(tree)).andReturn(first).andReturn(second);
        replay(git);
        setup.read(tree, identity, Instant.now(), new TreeSetup.History(List.of(), null), git, SCRIPT);
        return setup.isStillDue(tree, identity, SCRIPT, git, _ -> false,
                () -> told.add(setup.left(tree, identity)));
    }

    @Test
    @DisplayName("another commit is told before the tree is known to be there, so nobody finds it with the old installations")
    void toldFirst() throws Exception {
        var second = status("2", List.of());

        var due = isStillDue(second);

        assertAll(
                () -> assertTrue(due, "the script is due at the new commit as well"),
                () -> assertEquals(List.of(Optional.of(first)), told, "the old commit was known when it was told"),
                () -> assertEquals(Optional.of(second), setup.left(tree, identity), "the new commit is known then"));
    }

    @Test
    @DisplayName("an unchanged tree and one somebody works in tell no other commit")
    void notTold() throws Exception {
        var unchanged = isStillDue(first);
        identity += "2";
        var worked = isStillDue(status("2", List.of(SCRIPT)));

        assertAll(
                () -> assertTrue(unchanged, "the script is due in the unchanged tree"),
                () -> assertFalse(worked, "the script is not due beside somebody's work"),
                () -> assertEquals(List.of(), told, "no installation has to be forgotten"));
    }
}
