/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.config;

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
 * Pins every schema of {@code pm-runtime} as a per-kind table of path, format version and SHA-256
 * (PM-WATCH-STORE-65): an edit under an unchanged version fails, a schema without a {@code format_version} is listed
 * with its stated reason or fails, the population is derived from the module's schema files so a schema missing from
 * the pin fails, and the matched pair runs on a copied schema. A shape change in place under version 1 names the ADR
 * that decided it in the pin ({@code adr}).
 */
@DisplayName("pm-runtime configuration file kind pin")
class ConfigFileKindPinTest {

    private static final Map<String, Pin> PINS = pins();

    private static Map<String, Pin> pins() {
        var pins = new LinkedHashMap<String, Pin>();
        pins.put("de/planmarshall/runtime/config/machine-config.schema.json",
                a("pm-runtime/doc/adr/runtime-kit/009-the-operators-proxy-is-the-default-proxy-selector-of-the-jvm.adoc",
                        "065183a472cf1617a8942cfbe46e1f35f44f534923c59d88abfb0fd8301048a8"));
        pins.put("de/planmarshall/runtime/config/provider-v1.schema.json",
                n("a provider record is a type plus codec, not a versioned file kind",
                        "a79c2969760db4a1822231c93643a9923eb2ca3a1f912a2a0ec695b5a6a6d573"));
        pins.put("de/planmarshall/runtime/credentials/credential-file.schema.json",
                p("e19334e86403d32e1c087a8153f889516c5df1ce829995361e721c8d7d888349"));
        pins.put("de/planmarshall/runtime/credentials/credential-store-move.schema.json",
                p("052fc6db6d0f342d5c7c44c3760d05a3af25275cbce4f49040d687ab83717587"));
        pins.put("de/planmarshall/runtime/job/launch-report.schema.json",
                n("a launch report is a type plus codec, not a versioned file kind",
                        "bceddcc334e761a5d6355fe32130a19af093d5b1ff5478a8fc9c001c31359283"));
        pins.put("de/planmarshall/runtime/job/log-parser-facts-v1.schema.json",
                n("log parser facts are a type plus codec, not a versioned file kind",
                        "495b67156ee6fae9cd2d2c45975be3018ef294093d025307c0520b3338a34300"));
        pins.put("de/planmarshall/runtime/job/project-script-input-v1.schema.json",
                p("df59103fe1192a353a18e7bc3f39149421dabd71b12299ad81137f7a4baab1ef"));
        pins.put("de/planmarshall/runtime/job/project-script-output-v1.schema.json",
                p("79c7f289ab25f13d1cfc0cf1922993d15885da633cfd9c751d7a9f3acb289760"));
        pins.put("de/planmarshall/runtime/kit/kit-epic-selection.schema.json",
                p("9adf86db2b3c2f5e7a167ffbbade058af947c885225d711a3aaecf06b0e7babc"));
        pins.put("de/planmarshall/runtime/kit/kit-registry.schema.json",
                a("pm-runtime/doc/adr/runtime-kit/001-the-registry-is-one-closed-file-under-a-shipped-overlay.adoc",
                        "e97fb1596c9b13c19954b1bd24481f6932631d1361c1cadcd8609d3380333eaa"));
        pins.put("de/planmarshall/runtime/kit/kit-vocabulary.schema.json",
                a("pm-runtime/doc/adr/runtime-kit/003-a-compiled-label-stands-over-the-operators-vocabulary.adoc",
                        "ff6008ebac96ffff056a43df379ce842b17e37bbc1e497d3ddb4d2270840b5cb"));
        pins.put("de/planmarshall/runtime/launch/harnesses.schema.json",
                p("f43edc36de1c3d807b466302a48646d878bcd8cdfc7617b1a1a766ec95426ed0"));
        pins.put("de/planmarshall/runtime/launch/host-tools.schema.json",
                p("40e82fab2a09630e5b34c43ca1241872b2c00cc3f7e05cc64ae97e1445224b2d"));
        pins.put("de/planmarshall/runtime/launch/install-records.schema.json",
                p("fe8937a27a9a083b3eb7269db7f016455980d713e4e050bb77f83c17c3d97b54"));
        pins.put("de/planmarshall/runtime/lsp/language-server-v1.schema.json",
                n("a language-server record is a type plus codec, not a versioned file kind",
                        "65ea5affe105223a7b2a5a4e386e27d286274eb833402a6dc5d2b1cd5db9d419"));
        pins.put("de/planmarshall/runtime/security/web-devices.schema.json",
                p("8e948e54a42b0679eb33f272986390141a7318ad0d492b168b0d5a90bbc1d63e"));
        pins.put("de/planmarshall/runtime/start/login-environment.schema.json",
                p("7b98279fe49eb82db0b11c017fb148397f7cba371edfe784a76a56823540a117"));
        pins.put("de/planmarshall/runtime/start/runtime.schema.json",
                p("9f8588fd297598cdd7af2e2d578c5c52d8a8b11ec9e730e9a33b204b6839280e"));
        pins.put("de/planmarshall/runtime/start/upgrade.schema.json",
                p("0ca6d98cb22c7c187f073f7441c56a97c77680e701ec4246e327d8c14dbe1218"));
        return Map.copyOf(pins);
    }

    private static Pin p(String digest) {
        return new Pin(1, digest, null, null);
    }

    private static Pin a(String adr, String digest) {
        return new Pin(1, digest, null, adr);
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
        var pattern = Pattern.compile(Pattern.quote("pm-runtime/src/main/resources/")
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
        var source = Path.of("src/main/resources/de/planmarshall/runtime/config/machine-config.schema.json");
        var content = Files.readString(source, StandardCharsets.UTF_8);
        var copy = temp.resolve("machine-config.schema.json");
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
