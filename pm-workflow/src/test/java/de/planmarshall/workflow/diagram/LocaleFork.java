/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.diagram;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Lays one fixture graph out in a fresh JVM under the Turkish default locale and writes the document to a file, so
 * that a test can compare it with the document the same graph gives in its own JVM (the guard of {@code PM-WATCH-DSL-37}).
 * <p>
 * Turkish is the locale that turns an unqualified {@code toLowerCase} into a different letter, so a layout that formats
 * a number or lower-cases a name through the default locale answers differently here and the comparison fails.
 * <p>
 * The class is run by {@code java} from a test, never by Surefire: its name matches no test naming pattern.
 */
public final class LocaleFork {

    private LocaleFork() {
    }

    /**
     * Lays the named fixture out and writes the document.
     *
     * @param args the fixture name, then the path the document is written to
     * @throws IOException if the document cannot be written
     */
    public static void main(String[] args) throws IOException {
        var document = LayoutFixtures.json(LayoutFixtures.graph(args[0]));
        Files.writeString(Path.of(args[1]), document, StandardCharsets.UTF_8);
    }
}
