/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;


import lombok.experimental.UtilityClass;

/**
 * The golden files of the static verifier: for a group of units, every violation and every advisory the verifier
 * reports, with its rule, its place and its message, in the order it reports them. The files live below
 * {@code verify/golden/} of the test resources and pin every verdict, so a change of the verifier that keeps them
 * byte-identical has changed no finding.
 * <p>
 * A golden file is rewritten, instead of compared, by running its test with the system property
 * {@value #REGENERATE} set to {@code true}; the rewritten file is then reviewed and committed, the way the layout
 * golden files of the diagram tests are.
 */
// The contract of this class is the golden file path and the line format of a finding.
@UtilityClass
public class GoldenFindings {

    /** The system property that rewrites the golden files instead of comparing them. */
    public static final String REGENERATE = "planmarshall.verify-golden.regenerate";

    /** The directory of the golden files, below the test resources. */
    private static final String DIRECTORY = "verify/golden";

    /**
     * Renders the findings of one unit.
     *
     * @param name   the name the unit is listed under, for example its fixture resource
     * @param result what the verifier reported for it
     * @return the section of the unit: a heading and one line per finding, {@code (none)} when there is none
     */
    public static String section(String name, VerificationResult result) {
        var section = new StringBuilder("## ").append(name).append('\n');
        result.violations().forEach(violation -> section.append(line("violation", violation)));
        result.advisories().forEach(advisory -> section.append(line("advisory", advisory)));
        if (result.violations().isEmpty() && result.advisories().isEmpty()) {
            section.append("(none)\n");
        }
        return section.toString();
    }

    /**
     * Renders a list of lines that are no findings of the verifier, such as the refusal of a composition.
     *
     * @param name  the name the lines are listed under
     * @param lines the lines, in their order
     * @return the section: a heading and the lines, {@code (none)} when there is none
     */
    public static String section(String name, List<String> lines) {
        var section = new StringBuilder("## ").append(name).append('\n');
        lines.forEach(line -> section.append(escaped(line)).append('\n'));
        if (lines.isEmpty()) {
            section.append("(none)\n");
        }
        return section.toString();
    }

    /**
     * Compares the findings of a group with its golden file, or rewrites the golden file when the regeneration
     * property is set.
     *
     * @param group  the name of the group, the file name of its golden file without the extension
     * @param actual the rendered sections of the group
     */
    public static void assertGolden(String group, String actual) {
        var fileName = group + ".golden";
        if (Boolean.getBoolean(REGENERATE)) {
            var source = Path.of("src", "test", "resources", "verify", "golden", fileName);
            try {
                Files.createDirectories(source.getParent());
                Files.writeString(source, actual, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException("the golden file '%s' could not be written".formatted(source), e);
            }
            return;
        }
        assertEquals(VerifyFixtures.read(DIRECTORY + "/" + fileName), actual,
                "the findings equal the golden file");
    }

    private static String line(String kind, Violation finding) {
        var location = finding.location();
        return "%s %s rule=%d state=%s at=%s:%d:%d message=%s".formatted(kind, finding.rule(),
                finding.rule().specificationRule(), finding.stateId(), location.resourceName(), location.line(),
                location.column(), escaped(finding.message())) + "\n";
    }

    private static String escaped(String text) {
        return text.replace("\\", "\\\\").replace("\r", "\\r").replace("\n", "\\n");
    }
}
