/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.upstream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The owner of an upstream-server instance (Job Runtime § Local Upstream MCP Servers): a worker for a {@code per_worker}
 * template and a worktree for a {@code shared} template, each named by its type and id.
 * <p>
 * The worker id and worktree name are generated; the wire names {@code worker} and {@code worktree} are contract
 * literals.
 */
@EnableGeneratorController
@DisplayName("Upstream server owner")
class UpstreamServerOwnerTest {

    @Test
    @DisplayName("a worker owner keeps its worker id and wire name")
    void workerOwner() {
        var workerId = UpstreamFixture.workerId();

        var owner = UpstreamServerOwner.worker(workerId);

        assertAll("The worker owner",
                () -> assertEquals(UpstreamServerOwner.Type.WORKER, owner.type(), "the owner type is worker"),
                () -> assertEquals(workerId, owner.id(), "the worker id is kept"),
                () -> assertEquals("worker", owner.type().wireName(), "the wire name is worker"),
                () -> assertEquals(UpstreamServerOwner.Type.WORKER,
                        UpstreamServerOwner.Type.fromWireName("worker").orElseThrow(),
                        "the wire name parses back to worker"));
    }

    @Test
    @DisplayName("a worktree owner normalizes the absolute path and names worktree")
    void worktreeOwner(@TempDir Path worktree) {
        var owner = UpstreamServerOwner.worktree(worktree.resolve("..").resolve(worktree.getFileName()));
        var direct = new UpstreamServerOwner(UpstreamServerOwner.Type.WORKTREE,
                worktree.resolve("sub").resolve("..").toString());

        assertAll("The worktree owner",
                () -> assertEquals(UpstreamServerOwner.Type.WORKTREE, owner.type(), "the type is worktree"),
                () -> assertEquals(worktree.toAbsolutePath().normalize().toString(), owner.id(),
                        "the worktree id is the normalized absolute path"),
                () -> assertEquals(owner, direct, "a directly constructed worktree owner normalizes its id"),
                () -> assertEquals("worktree", owner.type().wireName(), "the wire name is worktree"),
                () -> assertEquals(Optional.empty(), UpstreamServerOwner.Type.fromWireName("owner"),
                        "an unknown wire name has no owner type"));
    }

    @Test
    @DisplayName("a blank id and a relative worktree are refused")
    void refusals(@TempDir Path worktree) {
        assertAll("The owner refusals",
                () -> assertThrows(IllegalArgumentException.class, () -> UpstreamServerOwner.worker("   "),
                        "a blank worker id is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new UpstreamServerOwner(UpstreamServerOwner.Type.WORKTREE, "wt"),
                        "a relative worktree owner id is refused"),
                () -> assertThrows(NullPointerException.class, () -> UpstreamServerOwner.worker(null),
                        "a null worker id is refused"),
                () -> assertTrue(worktree.toAbsolutePath().isAbsolute(), "the temp worktree is absolute"));
    }

    @Test
    @DisplayName("two owners are equal only for the same type and id")
    void equality(@TempDir Path worktree) {
        var one = UpstreamServerOwner.worktree(worktree);
        var two = UpstreamServerOwner.worktree(worktree);
        var worker = UpstreamServerOwner.worker(worktree.toString());

        assertAll("Owner equality",
                () -> assertEquals(one, two, "equal worktrees make equal owners"),
                () -> assertNotEquals(one, worker, "different types make different owners"),
                () -> assertFalse(one.equals(null), "an owner is never equal to null"));
    }
}
