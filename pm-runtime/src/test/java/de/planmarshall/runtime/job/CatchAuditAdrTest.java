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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Keeps the file and line references of the generic-catch audit table in ADR 035 from drifting: every row of the table
 * names a source file that exists, a line of that file that holds a {@code catch}, and a method that encloses that
 * line. The ADR is the repository's record of each kept generic catch; a moved catch must re-derive its row.
 */
@DisplayName("ADR 035 catch table")
class CatchAuditAdrTest {

    private static final String ADR_FILE = "035-the-generic-catch-sweep-narrows-or-records-every-site.adoc";

    /** A table row: `| \`module/.../path/File.java:line method\` |`. */
    private static final Pattern ROW = Pattern.compile("^\\| `([^`]+):(\\d+) ([A-Za-z0-9_.]+)` \\|.*");

    private record Row(String path, int line, String method, String module) {
    }

    @Test
    @DisplayName("every table row names an existing catch line and its enclosing method")
    void rowsNameExistingCatchLinesAndMethods() throws IOException {
        var root = repositoryRoot();
        var adr = Files.readString(root.resolve(Path.of("doc", "adr", ADR_FILE)), StandardCharsets.UTF_8);
        var rows = parse(adr);
        var failures = new ArrayList<String>();
        for (var row : rows) {
            var source = root.resolve(sourcePath(row));
            if (!Files.isRegularFile(source)) {
                failures.add(row.path() + " does not exist as " + source);
                continue;
            }
            var lines = Files.readAllLines(source, StandardCharsets.UTF_8);
            if (row.line() < 1 || row.line() > lines.size()) {
                failures.add(row.path() + ":" + row.line() + " is outside the file");
                continue;
            }
            var cited = lines.get(row.line() - 1);
            if (!cited.contains("catch (")) {
                failures.add(row.path() + ":" + row.line() + " is not a catch line: " + cited.strip());
            }
            var simpleMethod = row.method().substring(row.method().lastIndexOf('.') + 1);
            if (!enclosingDeclaration(lines, row.line(), simpleMethod)) {
                failures.add(row.path() + ":" + row.line() + " is not enclosed by " + row.method());
            }
        }
        assertAll("ADR 035 catch table rows",
                () -> assertTrue(rows.size() >= 20, "the table has a substantial row population"),
                () -> assertTrue(failures.isEmpty(), "every row names a real catch: " + failures));
    }

    @Test
    @DisplayName("the table names the two restored audit sites as NECESSARY by contract text")
    void auditSitesAreNecessaryByContractText() throws IOException {
        var root = repositoryRoot();
        var adr = Files.readString(root.resolve(Path.of("doc", "adr", ADR_FILE)), StandardCharsets.UTF_8);

        assertAll("the restored audit sites",
                () -> assertTrue(adr.contains("SubprocessJobRunner.java:1809 auditSurvivors` | NECESSARY by contract text"),
                        "the survivor audit row is NECESSARY by contract text"),
                () -> assertTrue(adr.contains("SubprocessJobRunner.java:2298 reportChange` | NECESSARY by contract text"),
                        "the change report row is NECESSARY by contract text"),
                () -> assertFalse(adr.contains("narrowed to `UncheckedIOException"), "no audit site stays narrowed"));
    }

    @Test
    @DisplayName("the ADR file lives at the repository root above the module")
    void adrFileLivesAtTheRepositoryRoot() throws IOException {
        var root = repositoryRoot();
        assertTrue(Files.isRegularFile(root.resolve(Path.of("doc", "adr", ADR_FILE))),
                "the ADR file exists below the repository root");
    }

    private static List<Row> parse(String adr) {
        var rows = new ArrayList<Row>();
        for (var line : adr.split("\n")) {
            var matcher = ROW.matcher(line);
            if (matcher.matches()) {
                var path = matcher.group(1);
                rows.add(new Row(path, Integer.parseInt(matcher.group(2)), matcher.group(3),
                        path.substring(0, path.indexOf('/'))));
            }
        }
        return rows;
    }

    private static Path sourcePath(Row row) {
        var abbreviated = row.path();
        var marker = "/.../";
        var from = abbreviated.indexOf(marker);
        if (from < 0) {
            return Path.of(abbreviated);
        }
        var suffix = abbreviated.substring(from + marker.length());
        return Path.of(row.module(), "src", "main", "java", "de", "planmarshall", suffix);
    }

    private static boolean enclosingDeclaration(List<String> lines, int citedLine, String method) {
        var start = Math.max(0, citedLine - 121);
        for (var index = citedLine - 2; index >= start; index--) {
            var line = lines.get(index);
            if (!line.contains("catch (") && line.contains(method + "(") && !line.strip().startsWith("//")
                    && !line.strip().startsWith("*")) {
                return true;
            }
        }
        return false;
    }

    private static Path repositoryRoot() throws IOException {
        var current = Path.of("").toAbsolutePath().normalize();
        while (current != null) {
            if (Files.isRegularFile(current.resolve(Path.of("doc", "adr", ADR_FILE)))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IOException("The repository root with doc/adr/" + ADR_FILE + " was not found");
    }
}
