/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Pins every schema of {@code pm-workflow} as a per-kind table of path, format version and SHA-256
 * (PM-WATCH-STORE-65): an edit under an unchanged version fails, a schema without a {@code format_version} is listed
 * with its stated reason or fails, the population is derived from the module's schema files so a schema missing from
 * the pin fails, and the matched pair runs on a copied schema. A shape change in place under version 1 names the ADR
 * that decided it in the pin ({@code adr}).
 */
@DisplayName("pm-workflow configuration file kind pin")
class ConfigFileKindPinTest {

    private static final Map<String, Pin> PINS = pins();

    private static Map<String, Pin> pins() {
        var pins = new LinkedHashMap<String, Pin>();
        pins.put("de/planmarshall/workflow/model/job-result-v1.schema.json",
                n("a job result is a type plus codec, not a versioned file kind",
                        "644ab67e35583b7c8889b89ed204933d601b8fad3fe131791c4c479d920f9501"));
        pins.put("de/planmarshall/workflow/plan/composition-record.schema.json",
                p("c988248eb381dcd72a55c82a31e90f2b25c25056f5cb6407468c9e674513b22d"));
        pins.put("de/planmarshall/workflow/plan/plan-instance-header.schema.json",
                p("56cfc253136c9393612601e0521737e21ca6f5870806e83f993df97b5edd69a7"));
        pins.put("de/planmarshall/workflow/question/decision-envelope-v1.schema.json",
                n("a decision envelope is a type plus codec, not a versioned file kind",
                        "5e24f953ff8359039bfd388d6f833508653c6ed50ebc70cbd21e0834aa0e3e15"));
        pins.put("de/planmarshall/workflow/question/question-envelope-v1.schema.json",
                n("a question envelope is a type plus codec, not a versioned file kind",
                        "12cc451adb7b457324af0b0c14e978ec7f2d6677b9fd623c9c1de76bb0bffdc7"));
        pins.put("de/planmarshall/workflow/screening/batch-v1.schema.json",
                new Pin(null, "ea66a6a70d7e97c8f084d954b149b303ee95b5645550b1955266463498177ed0",
                        "a screening batch is a type plus codec, not a versioned file kind", "workflow-screening/003"));
        pins.put("de/planmarshall/workflow/screening/screen-verdict-v1.schema.json",
                n("a screen verdict is a type plus codec, not a versioned file kind",
                        "37a00ae8f8026d46245778784fe24912a8203b23b1845a38a0b5a8200d90c8a7"));
        return Map.copyOf(pins);
    }

    private static Pin p(String digest) {
        return new Pin(1, digest, null, null);
    }

    private static Pin n(String reason, String digest) {
        return new Pin(null, digest, reason, null);
    }

    private static final Pattern FORMAT_VERSION = Pattern.compile(
            "\"format_version\"\\s*:\\s*\\{[^}]*?\"const\"\\s*:\\s*(\\d+)", Pattern.DOTALL);

    @Test
    @DisplayName("Should pin every schema kind with its version and digest")
    void shouldPinEverySchemaKind() {
        var findings = verify(Path.of("src/main/resources"), PINS);

        assertTrue(findings.isEmpty(), "Every schema kind should match its pin");
        assertTrue(PINS.keySet().containsAll(requiredKindSchemas()),
                "The pin should cover every spec schema");
    }

    private static Set<String> requiredKindSchemas() {
        var required = new TreeSet<String>();
        var pattern = Pattern.compile(Pattern.quote("pm-workflow/src/main/resources/")
                + "([A-Za-z0-9_./-]+\\.schema\\.json)");
        try (var documents = Files.walk(Path.of("..", "doc", "specification"))) {
            documents.filter(path -> path.toString().endsWith(".adoc")).forEach(path -> {
                try {
                    var matcher = pattern.matcher(Files.readString(path, StandardCharsets.UTF_8));
                    while (matcher.find()) {
                        required.add(matcher.group(1));
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException("A specification document should be readable", e);
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException("The specification documents should be readable", e);
        }
        return required;
    }

    @Test
    @DisplayName("Should fail an edit under an unchanged version and pass the bumped pin")
    void shouldFailAnEditUnderAnUnchangedVersion(@TempDir Path temp) throws Exception {
        var source = Path.of("src/main/resources/de/planmarshall/workflow/plan/composition-record.schema.json");
        var content = Files.readString(source, StandardCharsets.UTF_8);
        var copy = temp.resolve("composition-record.schema.json");
        Files.writeString(copy, content, StandardCharsets.UTF_8);
        var originalDigest = digest(Files.readAllBytes(copy));
        var original = Map.of(copy.getFileName().toString(), new Pin(1, originalDigest, null, null));
        assertTrue(verify(temp, original).isEmpty(), "The copied schema should match its pin");

        Files.writeString(copy, content + "\n", StandardCharsets.UTF_8);
        var edited = Map.of(copy.getFileName().toString(), new Pin(1, originalDigest, null, null));
        assertFalse(verify(temp, edited).isEmpty(),
                "An edit under an unchanged version should fail the pin");

        var bumpedContent = content.replace("\"format_version\": { \"type\": \"integer\", \"const\": 1 }",
                "\"format_version\": { \"type\": \"integer\", \"const\": 2 }") + "\n";
        Files.writeString(copy, bumpedContent, StandardCharsets.UTF_8);
        var bumped = Map.of(copy.getFileName().toString(), new Pin(2, digest(Files.readAllBytes(copy)), null,
                "ADR test-decides-the-in-place-change"));
        assertTrue(verify(temp, bumped).isEmpty(), "The same edit with the bumped table should pass");
    }

    @Test
    @DisplayName("Should require a stated reason for a schema without format_version")
    void shouldRequireAStatedReasonForNoVersion(@TempDir Path temp) throws Exception {
        var copy = temp.resolve("fixture.schema.json");
        Files.writeString(copy, "{\"type\":\"object\"}", StandardCharsets.UTF_8);
        var digest = digest(Files.readAllBytes(copy));

        assertFalse(verify(temp, Map.of("fixture.schema.json", new Pin(null, digest, null, null))).isEmpty(),
                "A schema without format_version and reason should fail");
        assertTrue(verify(temp, Map.of("fixture.schema.json", new Pin(null, digest, "a type plus codec", null)))
                .isEmpty(), "A schema without a version and with a reason passes");
    }

    @Test
    @DisplayName("Should fail a schema missing from the pin and a pin missing its schema")
    void shouldFailAnIncompletePopulation(@TempDir Path temp) throws Exception {
        var copy = temp.resolve("fixture.schema.json");
        Files.writeString(copy, "{\"format_version\":{\"const\":1}}", StandardCharsets.UTF_8);
        var digest = digest(Files.readAllBytes(copy));

        assertFalse(verify(temp, Map.of()).isEmpty(), "A schema missing from the pin should fail");
        assertFalse(verify(temp, Map.of("fixture.schema.json", new Pin(1, digest, null, null),
                        "ghost.schema.json", new Pin(1, digest, null, null))).isEmpty(),
                "A pin without its schema should fail");
    }

    private record Pin(@Nullable Integer formatVersion, String digest, @Nullable String reason,
    @Nullable String adr) {
    }

    private static List<String> verify(Path root, Map<String, Pin> pins) {
        var findings = new ArrayList<String>();
        var present = new LinkedHashMap<String, byte[]>();
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(path -> path.toString().endsWith(".schema.json")).sorted().forEach(path -> {
                var relative = root.relativize(path).toString().replace('\\', '/');
                try {
                    present.put(relative, Files.readAllBytes(path));
                } catch (IOException e) {
                    throw new UncheckedIOException("The schema should be readable at " + path, e);
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException("The schema resources should be readable", e);
        }
        for (var path : present.keySet()) {
            if (!pins.containsKey(path)) {
                findings.add(path + ": missing from the pin");
            }
        }
        for (var entry : pins.entrySet()) {
            var path = entry.getKey();
            var pin = entry.getValue();
            var bytes = present.get(path);
            if (bytes == null) {
                findings.add(path + ": pinned schema is missing");
                continue;
            }
            var content = new String(bytes, StandardCharsets.UTF_8);
            var matcher = FORMAT_VERSION.matcher(content);
            if (matcher.find()) {
                int version = Integer.parseInt(matcher.group(1));
                if (pin.formatVersion() == null || pin.formatVersion() != version) {
                    findings.add(path + ": the schema declares version " + version + ", the pin "
                            + pin.formatVersion());
                }
            } else if (pin.formatVersion() != null) {
                findings.add(path + ": the schema declares no format_version, the pin names version "
                        + pin.formatVersion());
            } else if (pin.reason() == null || pin.reason().isBlank()) {
                findings.add(path + ": a schema without format_version needs a stated reason");
            }
            if (pin.adr() != null && pin.adr().isBlank()) {
                findings.add(path + ": the in-place change names a blank ADR");
            }
            if (!digest(bytes).equals(pin.digest())) {
                findings.add(path + ": the schema digest differs from its pin");
            }
        }
        return findings;
    }

    private static String digest(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("The JDK provides no SHA-256", exception);
        }
    }
}
