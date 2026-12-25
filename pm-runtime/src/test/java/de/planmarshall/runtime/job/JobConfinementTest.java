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

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The confinement of a job as {@code pm-exec} takes it (PM-SEC-5): every option is followed by its absolute, normalized
 * path, the order is stable and the empty confinement passes nothing.
 * <p>
 * Contract literals that stay: the launcher options {@code --write}, {@code --read}, {@code --read-only} and
 * {@code --deny-read}, and the {@code ..} segment the normalization removes. The paths are generated; their prefixes
 * {@code a-} and {@code b-} fix the sorted order the test expects, and the input lists them unsorted on purpose.
 */
@EnableGeneratorController
@DisplayName("Job confinement")
class JobConfinementTest {

    @Test
    @DisplayName("the launcher arguments are the options with their sorted, normalized paths")
    void launcherArguments() {
        var first = "/a-" + words().next();
        var second = "/b-" + words().next() + "/" + words().next();
        var read = "/" + words().next() + "/" + words().next();
        var readOnly = "/" + words().next() + "/" + words().next();
        var denied = "/" + words().next();
        var confinement = new JobConfinement(
                List.of(Path.of(second + "/../" + Path.of(second).getFileName()), Path.of(first), Path.of(first)),
                List.of(Path.of(read)),
                List.of(Path.of(readOnly)),
                List.of(Path.of(denied)));

        assertEquals(List.of(
                        "--write", first,
                        "--write", second,
                        "--read", read,
                        "--read-only", readOnly,
                        "--deny-read", denied), confinement.launcherArguments(),
                "the options carry sorted, normalized, distinct paths");
    }

    @Test
    @DisplayName("the empty confinement passes no option")
    void none() {
        assertEquals(List.of(), JobConfinement.none().launcherArguments(), "the empty confinement passes nothing");
    }

    @Test
    @DisplayName("a listed read set names its mode once and no denied path")
    void listedReadSet() {
        var read = "/" + words().next();
        var confinement = new JobConfinement(List.of(), List.of(Path.of(read)), List.of(), List.of(), true);

        assertEquals(List.of("--listed-read", "--read", read), confinement.launcherArguments(),
                "the listed mode precedes the read paths");
    }

    @Test
    @DisplayName("a socket list is the --socket options of its sorted paths")
    void socketList() {
        var first = "/a-" + words().next();
        var second = "/b-" + words().next() + "/" + words().next();
        var confinement = new JobConfinement(List.of(), List.of(), List.of(), List.of(), false,
                List.of(Path.of(second), Path.of(first)), List.of());

        assertEquals(List.of("--socket", first, "--socket", second), confinement.launcherArguments(),
                "the socket list is passed as --socket options");
    }

    @Test
    @DisplayName("withheld paths are held sorted and are no launcher argument until the launcher parses them")
    void withheldPathsAreNotRendered() {
        var first = Path.of("/a-" + words().next(), ".env");
        var second = Path.of("/b-" + words().next(), "server.key");
        var confinement = JobConfinement.builder().writePaths(List.of()).readPaths(List.of()).readOnlyPaths(List.of())
                .deniedPaths(List.of()).listedReadSet(true).socketPaths(List.of())
                .withheldPaths(List.of(second, first, second)).build();

        assertAll(
                () -> assertEquals(List.of(first, second), confinement.withheldPaths(),
                        "the withheld paths are sorted and distinct"),
                () -> assertEquals(List.of("--listed-read"), confinement.launcherArguments(),
                        "the launcher gets no option it refuses"));
    }

    @Test
    @DisplayName("a listed read set beside a denied path is refused")
    void listedWithDeniedRefused() {
        var denied = Path.of("/" + words().next());
        var none = List.<Path>of();
        var deniedPaths = List.<Path>of(denied);

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> new JobConfinement(none, none, none, deniedPaths, true),
                "the launcher refuses a listed read set with a denial");

        assertTrue(refusal.getMessage().contains(JobConfinement.DENY_READ),
                "the refusal names the deny-read option");
    }
}
