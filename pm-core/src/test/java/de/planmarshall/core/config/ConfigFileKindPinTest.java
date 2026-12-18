/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Pins every schema file of {@code pm-core} with its format version and SHA-256 (PM-WATCH-STORE-65): a shape edit under
 * an unchanged version changes the pin, the matched pair is exercised on a fixture, and the population is never empty.
 * <p>
 * In-place format-version-1 changes covered by this pin:
 * <ul>
 * <li>{@code de/planmarshall/core/store/job-record.schema.json}: adds required {@code gate_facts.uncovered_changes} in
 * place under {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-build/021-the-failure-gathering-tail-parser-and-uncovered-changes.adoc}.</li>
 * <li>{@code de/planmarshall/core/store/review-draft.schema.json}: adds the disposition's {@code trigger} and the drafted
 * row's shape under {@code format_version: 1} per standing rule R13 — decided by ADR
 * {@code pm-core/doc/adr/core-store/121-the-review-draft-carries-the-watch-trigger-and-the-drafted-row-with-its-section-text.adoc}.</li>
 * <li>{@code de/planmarshall/core/role/qualification/qualification-record.schema.json}: drops the required
 * {@code missed_sources} in place under {@code format_version: 1}; no record of the old shape is shipped, because the
 * daemon does not grade yet. The two schemas of the corpus sources left {@code pm-core} for the repository
 * {@code pm-mcp-verification} (ADR 001 of that repository, which supersedes ADR 036).</li>
 * <li>{@code de/planmarshall/core/role/corpus/verification-item.schema.json}: added, moved from the corpus {@code pm-corpus}
 * with a new {@code $id} and a constant {@code $schema}, and {@code de/planmarshall/core/role/corpus/imported-item.schema.json}:
 * gains the optional {@code $schema} member naming that id, in place (the schema carries no format version) — decided by
 * ADR {@code pm-core/doc/adr/core-role-corpus/010-the-item-schema-once-in-pm-core.adoc}.</li>
 * </ul>
 */
@DisplayName("pm-core configuration file kind pin")
class ConfigFileKindPinTest {

    /**
     * Pin updated for {@code job-record.schema.json} ({@code gate_facts.uncovered_changes}) in place under version 1
     * per {@code pm-core} ADR {@code core-build/021} and R13 (changed key: {@code gate_facts.uncovered_changes}), for
     * {@code epic-intent-v1.schema.json} and {@code decomposition-draft.schema.json} in place under version 1 per
     * PLAN-CL-10, for {@code finding-record.schema.json} in place under version 1, for
     * {@code config-project.schema.json} (the {@code integrations.github-code-scanning} block) in place under version 1
     * per PLAN-PV-06 deliverable 1 and R13, for {@code review-draft.schema.json} in place under version 1 per
     * PLAN-CL-11, for {@code qualification-record.schema.json} ({@code missed_sources} dropped) in place under version
     * 1, with the two schemas of the corpus sources moved out of {@code pm-core}, for the {@code integrity} member of
     * {@code status.schema.json} in place under version 1 per PLAN-CL-17 (ADR core-store/122), including its condition
     * kind and cause kind constraints, for the {@code ci_waits} member of {@code status.schema.json} in place under
     * version 1 per PLAN-CL-18 (ADR core-store/123), for the architecture enrichment schema
     * {@code de/planmarshall/core/architecture/enriched.schema.json} added at version 1 by PLAN-AR-08, for
     * {@code consents.schema.json} (the three speech consent kinds and the provider binding) and
     * {@code job-record.schema.json} (the {@code speech} kind, its {@code s} id prefix and its machine-scope rule) in
     * place under version 1 per PLAN-CL-74, and for the {@code finding_type} member and {@code mutation} source value
     * of {@code finding-record.schema.json} in place under version 1 per PLAN-CL-52 deliverable 3 (R13, H22); in
     * place under version 1 for {@code change-ledger-record.schema.json} (build-only member rules and {@code modules},
     * ADR core-store/121) and {@code job-record.schema.json} ({@code uncovered_changes.reason} {@code not_computed},
     * ADR core-build/019), and for the two sanity-check team-file schemas {@code sanity-dependencies.schema.json} and
     * {@code sanity-markers.schema.json} added at version 1 by PLAN-CL-57, and for {@code job-record.schema.json}
     * (the worker endpoints, profile source and digest, build egress and hosts) and {@code lease-owner.schema.json}
     * (the recording build in the entry description) in place under version 1 per PLAN-CL-73 and R13.
     */
    private static final String PIN = "b4c2f6eebddf3d593a1b7bc2b22242eb9b83b79e7d890307259df9535f115918";

    private static final int COUNT = 75;

    private static final Pattern FORMAT_VERSION = Pattern.compile(
            "\"format_version\"\\s*:\\s*\\{[^}]*?\"const\"\\s*:\\s*(\\d+)", Pattern.DOTALL);

    @Test
    @DisplayName("Should pin every schema file with its version and SHA-256")
    void shouldPinEverySchemaFile() {
        var entries = entries();

        assertEquals(COUNT, entries.size(), "The pinned population should hold every schema file");
        assertEquals(PIN, aggregate(entries), "Every schema file should match its version and digest");
        assertTrue(entries.keySet().stream().anyMatch(path -> path.endsWith("config-project.schema.json")),
                "The population should hold the project configuration schema");
    }

    @Test
    @DisplayName("Should fail an edit under an unchanged version and pass the bumped pin")
    void shouldFailAnEditUnderAnUnchangedVersion() {
        var pinned = Map.of("config-project.schema.json@1", "digest-a");

        assertFalse(matches(pinned, "config-project.schema.json", 1, "digest-b"),
                "An edit under an unchanged version should fail the pin");
        assertTrue(matches(Map.of("config-project.schema.json@2", "digest-b"), "config-project.schema.json", 2,
                "digest-b"),
                "The same edit with the bumped pin should pass");
    }

    private static boolean matches(Map<String, String> pinned, String path, int version, String digest) {
        return digest.equals(pinned.get(path + "@" + version));
    }

    private static Map<String, String> entries() {
        var root = Path.of("src/main/resources");
        var entries = new TreeMap<String, String>();
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(path -> path.toString().endsWith(".schema.json")).sorted().forEach(path -> {
                var relative = root.relativize(path).toString().replace('\\', '/');
                var content = read(path);
                entries.put(relative, versionOf(content) + ":" + digest(content.getBytes(StandardCharsets.UTF_8)));
            });
        } catch (IOException exception) {
            throw new UncheckedIOException("The schema resources should be readable", exception);
        }
        return entries;
    }

    private static String aggregate(Map<String, String> entries) {
        var lines = new ArrayList<String>();
        entries.forEach((path, value) -> lines.add(path + "=" + value));
        return digest(String.join("\n", lines).getBytes(StandardCharsets.UTF_8));
    }

    private static int versionOf(String content) {
        var matcher = FORMAT_VERSION.matcher(content);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : 1;
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new UncheckedIOException("The schema should be readable at " + path, exception);
        }
    }

    private static String digest(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("The JDK provides no SHA-256", exception);
        }
    }
}
