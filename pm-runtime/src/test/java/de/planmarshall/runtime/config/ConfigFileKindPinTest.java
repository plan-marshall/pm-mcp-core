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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.testing.assertions.SchemaPins;
import de.planmarshall.core.testing.assertions.SchemaPins.Pin;

/**
 * Pins every schema of {@code pm-runtime} as a per-kind table of path, format version and SHA-256 (PM-WATCH-STORE-65),
 * checked by {@link SchemaPins}: an edit under an unchanged version fails, also when its new digest is pasted over the
 * pin, because the first digest of every version is kept in {@code schema-first-digests.txt}; it passes only with the
 * ADR that decided it, a file that names the new digest. A schema without a {@code format_version} is listed with its
 * stated reason or fails, and a schema file missing from the pin fails.
 */
@DisplayName("pm-runtime configuration file kind pin")
class ConfigFileKindPinTest {

    private static final String MODULE = "pm-runtime";
    /** The schema the matched pair copies and changes. */
    private static final String FIXTURE = "de/planmarshall/runtime/config/machine-config.schema.json";
    private static final Map<String, Pin> PINS = pins();

    private static Map<String, Pin> pins() {
        var pins = new LinkedHashMap<String, Pin>();
        pins.put("de/planmarshall/runtime/config/machine-config.schema.json",
                Pin.changed("pm-runtime/doc/adr/runtime-kit/009-the-operators-proxy-is-the-default-proxy-selector-of-the-jvm.adoc",
                        "065183a472cf1617a8942cfbe46e1f35f44f534923c59d88abfb0fd8301048a8"));
        pins.put("de/planmarshall/runtime/config/provider-v1.schema.json",
                Pin.unversioned("a provider record is a type plus codec, not a versioned file kind",
                        "a79c2969760db4a1822231c93643a9923eb2ca3a1f912a2a0ec695b5a6a6d573"));
        pins.put("de/planmarshall/runtime/credentials/credential-file.schema.json",
                Pin.of("e19334e86403d32e1c087a8153f889516c5df1ce829995361e721c8d7d888349"));
        pins.put("de/planmarshall/runtime/credentials/credential-store-move.schema.json",
                Pin.of("052fc6db6d0f342d5c7c44c3760d05a3af25275cbce4f49040d687ab83717587"));
        pins.put("de/planmarshall/runtime/job/launch-report.schema.json",
                Pin.unversioned("a launch report is a type plus codec, not a versioned file kind",
                        "bceddcc334e761a5d6355fe32130a19af093d5b1ff5478a8fc9c001c31359283"));
        pins.put("de/planmarshall/runtime/job/log-parser-facts-v1.schema.json",
                Pin.unversioned("log parser facts are a type plus codec, not a versioned file kind",
                        "495b67156ee6fae9cd2d2c45975be3018ef294093d025307c0520b3338a34300"));
        pins.put("de/planmarshall/runtime/job/project-script-input-v1.schema.json",
                Pin.changed("pm-runtime/doc/adr/runtime-job/046-a-project-script-sets-a-new-tree-up.adoc",
                        "3efa45d2ef8bb4587d5b9155f3d8a22ceaff4b0d5e33f5aa7e207dc51b712c22"));
        pins.put("de/planmarshall/runtime/job/project-script-output-v1.schema.json",
                Pin.of("79c7f289ab25f13d1cfc0cf1922993d15885da633cfd9c751d7a9f3acb289760"));
        pins.put("de/planmarshall/runtime/kit/kit-epic-selection.schema.json",
                Pin.of("85b25dacf0958a8a3dee062b514d2f3a9cb5b5f8c501c27708be8e4d58ecb386"));
        pins.put("de/planmarshall/runtime/kit/kit-registry.schema.json",
                Pin.changed("pm-runtime/doc/adr/runtime-kit/001-the-registry-is-one-closed-file-under-a-shipped-overlay.adoc",
                        "e97fb1596c9b13c19954b1bd24481f6932631d1361c1cadcd8609d3380333eaa"));
        pins.put("de/planmarshall/runtime/kit/kit-vocabulary.schema.json",
                Pin.changed("pm-runtime/doc/adr/runtime-kit/003-a-compiled-label-stands-over-the-operators-vocabulary.adoc",
                        "ff6008ebac96ffff056a43df379ce842b17e37bbc1e497d3ddb4d2270840b5cb"));
        pins.put("de/planmarshall/runtime/launch/harnesses.schema.json",
                Pin.of("f43edc36de1c3d807b466302a48646d878bcd8cdfc7617b1a1a766ec95426ed0"));
        pins.put("de/planmarshall/runtime/launch/host-tools.schema.json",
                Pin.of("40e82fab2a09630e5b34c43ca1241872b2c00cc3f7e05cc64ae97e1445224b2d"));
        pins.put("de/planmarshall/runtime/launch/install-records.schema.json",
                Pin.of("fe8937a27a9a083b3eb7269db7f016455980d713e4e050bb77f83c17c3d97b54"));
        pins.put("de/planmarshall/runtime/lsp/language-server-v1.schema.json",
                Pin.unversioned("a language-server record is a type plus codec, not a versioned file kind",
                        "65ea5affe105223a7b2a5a4e386e27d286274eb833402a6dc5d2b1cd5db9d419"));
        pins.put("de/planmarshall/runtime/security/web-devices.schema.json",
                Pin.changed("pm-runtime/doc/adr/runtime-security/001-the-terminal-clients-entry-pairs-as-open-on-the-desktop-and-as-pair-over-ssh.adoc",
                        "e39b16884c77a89368173dd38fd5a87508c50d27e4b8f24560d51e3d92cc7238"));
        pins.put("de/planmarshall/runtime/start/login-environment.schema.json",
                Pin.of("7b98279fe49eb82db0b11c017fb148397f7cba371edfe784a76a56823540a117"));
        pins.put("de/planmarshall/runtime/start/runtime.schema.json",
                Pin.of("9f8588fd297598cdd7af2e2d578c5c52d8a8b11ec9e730e9a33b204b6839280e"));
        pins.put("de/planmarshall/runtime/start/upgrade.schema.json",
                Pin.of("0ca6d98cb22c7c187f073f7441c56a97c77680e701ec4246e327d8c14dbe1218"));
        return Map.copyOf(pins);
    }

    @Test
    @DisplayName("Should pin every schema of the module with its version and digest")
    void shouldPinEverySchemaKind() throws Exception {
        assertEquals(List.of(), SchemaPins.findings(Path.of("src/main/resources"), PINS, firstDigests(),
                SchemaPins.REPOSITORY), "Every schema of the module should match its pin");
    }

    @Test
    @DisplayName("Should pin every kind the specification names")
    void shouldPinTheKindsOfTheSpecification() {
        var specified = SchemaPins.kindsOfTheSpecification(MODULE, SchemaPins.REPOSITORY);
        var table = SchemaPins.kindsOfTheTable(MODULE, SchemaPins.REPOSITORY);

        assertFalse(table.isEmpty(), "The table should name schemas of the module");
        assertEquals(Set.of(), without(table), "Every kind of the table should be pinned");
        assertFalse(specified.isEmpty(), "The specification should name schemas");
        assertEquals(Set.of(), without(specified), "Every specified schema should be pinned");
    }

    @Test
    @DisplayName("Should refuse a digest pasted over the pin of an unchanged version until an ADR names it")
    void shouldRefuseAPastedDigest(@TempDir Path temp) throws Exception {
        var resources = Files.createDirectories(temp.resolve("resources"));
        var schema = resources.resolve(FIXTURE.substring(FIXTURE.lastIndexOf('/') + 1));
        var name = schema.getFileName().toString();
        var content = Files.readString(Path.of("src/main/resources", FIXTURE), StandardCharsets.UTF_8);
        var first = List.of(name + " 1 " + SchemaPins.digest(content.getBytes(StandardCharsets.UTF_8)));
        Files.writeString(schema, content + "\n", StandardCharsets.UTF_8);
        var changed = SchemaPins.digest(Files.readAllBytes(schema));
        Files.writeString(temp.resolve("001-decides.adoc"), "The digest is " + changed + ".");
        Files.writeString(temp.resolve("002-other.adoc"), "Another decision.");
        var old = Pin.of(SchemaPins.digest(content.getBytes(StandardCharsets.UTF_8)));

        assertFalse(findings(resources, name, old, first, temp).isEmpty(), "An edited schema should fail its pin");
        assertEquals(List.of(name + ": changed under version 1 and the pin names no ADR"),
                findings(resources, name, Pin.of(changed), first, temp), "A pasted digest should fail without an ADR");
        assertEquals(1, findings(resources, name, Pin.changed("003-missing.adoc", changed), first, temp).size(),
                "An ADR that is no file should fail");
        assertEquals(1, findings(resources, name, Pin.changed("002-other.adoc", changed), first, temp).size(),
                "An ADR that does not name the digest should fail");
        assertEquals(List.of(), findings(resources, name, Pin.changed("001-decides.adoc", changed), first, temp),
                "The ADR that names the digest should pass");
    }

    private static List<String> findings(Path resources, String name, Pin pin, List<String> first, Path repository) {
        return SchemaPins.findings(resources, Map.of(name, pin), first, repository);
    }

    private static List<String> firstDigests() throws IOException {
        return Files.readAllLines(Path.of("src/test/resources/schema-first-digests.txt"), StandardCharsets.UTF_8);
    }

    private static Set<String> without(Set<String> kinds) {
        var missing = new TreeSet<>(kinds);
        missing.removeAll(PINS.keySet());
        return missing;
    }
}
