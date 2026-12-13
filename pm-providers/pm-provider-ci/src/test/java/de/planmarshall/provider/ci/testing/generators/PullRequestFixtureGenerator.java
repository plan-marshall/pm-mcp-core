/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci.testing.generators;

import java.util.List;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;

/**
 * Generates a {@link PullRequestFixture} for either adapter of the CI contract: two non-blank texts, two generated
 * branches, a full commit id of 40 lower-case hexadecimal characters, three distinct paths in DESCENDING order (so an
 * implementation that sorts the paths of a change is detected) and a target project id from 1 to 1,000,000. The paths
 * share one generated file name and differ in their leading segment, so their order is the only thing that varies.
 * Every call draws fresh values.
 *
 * @since 0.1
 */
public final class PullRequestFixtureGenerator implements TypedGenerator<PullRequestFixture> {

    /** The leading segments of the three paths, high to low, so the drawn order is the descending one. */
    private static final List<String> PATH_SEGMENTS = List.of("z", "m", "a");

    /** The alphabet of a commit id (contract: the hexadecimal object name of a commit). */
    private static final String HEX = "0123456789abcdef";

    /** The length of a full commit id (contract: a SHA-1 object name). */
    private static final int COMMIT_ID_LENGTH = 40;

    @Override
    public PullRequestFixture next() {
        var file = segment() + "/" + segment() + ".java";
        return PullRequestFixture.builder()
                .title(Generators.nonBlankStrings().next())
                .body(Generators.nonBlankStrings().next())
                .author(Generators.letterStrings(3, 20).next())
                .baseBranch(branch())
                .headBranch(branch())
                .headSha(Generators.strings(HEX, COMMIT_ID_LENGTH, COMMIT_ID_LENGTH).next())
                .paths(PATH_SEGMENTS.stream().map(prefix -> prefix + "/" + file).toList())
                .targetProjectId(Generators.integers(1, 1_000_000).next())
                .build();
    }

    @Override
    public Class<PullRequestFixture> getType() {
        return PullRequestFixture.class;
    }

    private static String branch() {
        return Generators.letterStrings(3, 20).next();
    }

    private static String segment() {
        return Generators.letterStrings(2, 10).next();
    }
}
