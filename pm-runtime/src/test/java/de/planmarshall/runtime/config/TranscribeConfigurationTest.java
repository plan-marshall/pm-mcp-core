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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.config.Consent;
import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.config.TranscribeMethods;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The machine's {@code transcribe} value (Model Work § Speech Transcription (`transcribe`)): the methods allowed only
 * after their consent, out of use once withdrawn, a provider consent bound to its provider's id and base URL, and a
 * project's narrowing through {@link TranscribeMethods}.
 */
@EnableGeneratorController
@DisplayName("Machine transcription configuration")
class TranscribeConfigurationTest {

    @TempDir
    Path base;

    private String providerId;
    private String baseUrl;
    private String modelId;
    private String credentialKey;
    private String digest;
    private Instant granted;
    private Path file;

    @BeforeEach
    void values() {
        providerId = CoreGenerators.lowerCaseWords(4, 10).next();
        baseUrl = "https://" + CoreGenerators.lowerCaseWords(4, 10).next() + ".example";
        modelId = CoreGenerators.lowerCaseWords(4, 12).next();
        credentialKey = CoreGenerators.lowerCaseWords(4, 10).next();
        digest = "%064x".formatted(Generators.longs().next());
        granted = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        file = base.resolve(MachineConfigurationStore.FILE_NAME);
    }

    private TranscribeConfiguration machine() {
        return new TranscribeConfiguration(List.of("browser", "local", "provider"),
                new TranscribeConfiguration.LocalModel("/usr/bin/" + providerId, digest, "/models/" + modelId,
                        RuntimeGenerators.sha256Digests().next(), Generators.booleans().next(), 0.5),
                new TranscribeConfiguration.SpeechProvider(providerId, baseUrl, modelId, credentialKey));
    }

    @Test
    @DisplayName("off is the default and allows no method")
    void offIsTheDefault() {
        var off = TranscribeConfiguration.off();

        assertAll(
                () -> assertTrue(off.methods().isEmpty(), "the off value names no method"),
                () -> assertEquals(List.of(), off.allowedMethods(List.of()), "off allows no method"));
    }

    @Test
    @DisplayName("a method is allowed only with its consent; a checked local model stays in use after withdrawal")
    void consentAllowsAndWithdrawalDisallows() {
        var machine = machine();
        var local = Consent.machine(ConsentKind.SCAN_SPEECH_MODEL, granted, Consent.Channel.CLI, null);
        var browser = Consent.machine(ConsentKind.TRANSCRIBE_BROWSER, granted, Consent.Channel.CLI, null);
        var withoutModel = new TranscribeConfiguration(List.of("browser", "local"), null, null);

        assertAll(
                () -> assertEquals(List.of("local"), machine.allowedMethods(List.of()),
                        "only the checked local model needs no extra consent"),
                () -> assertEquals(List.of("browser", "local"), machine.allowedMethods(List.of(local, browser)),
                        "each consent allows its method and local stays"),
                () -> assertEquals(List.of("browser", "local"), machine.allowedMethods(List.of(browser)),
                        "withdrawn scan consent leaves checked local model"),
                () -> assertEquals(List.of("browser"), withoutModel.allowedMethods(List.of(browser)),
                        "local requires a recorded local model"));
    }

    @Test
    @DisplayName("a provider consent allows only the provider it was given for")
    void providerConsentBindsProvider() {
        var machine = machine();
        var consent = Consent.transcribeProvider(new Consent.ProviderBinding(providerId, baseUrl), granted,
                Consent.Channel.CLI, null);
        var otherId = new Consent.ProviderBinding(
                CoreGenerators.lowerCaseWords(4, 10).next(), baseUrl);
        var otherUrl = new Consent.ProviderBinding(
                providerId, "https://" + CoreGenerators.lowerCaseWords(4, 10).next() + ".example");

        assertAll(
                () -> assertEquals(List.of("local", "provider"), machine.allowedMethods(List.of(consent)),
                        "the bound provider is allowed"),
                () -> assertEquals(List.of("local"), machine.allowedMethods(List.of(
                                Consent.transcribeProvider(otherId, granted, Consent.Channel.CLI, null))),
                        "another provider id asks again"),
                () -> assertEquals(List.of("local"), machine.allowedMethods(List.of(
                                Consent.transcribeProvider(otherUrl, granted, Consent.Channel.CLI, null))),
                        "another provider base URL asks again"));
    }

    @Test
    @DisplayName("a project narrows the machine's methods and a widening is refused")
    void projectNarrowsAndWideningIsRefused() {
        var machine = new TranscribeConfiguration(List.of("local", "provider"), null, null);

        assertAll(
                () -> assertEquals(List.of("local"), machine.narrow(List.of("local")).methods(),
                        "the project keeps its narrowed subset"),
                () -> {
                    var browser = List.of("browser");
                    var refusal = assertThrows(IllegalArgumentException.class,
                            () -> machine.narrow(browser),
                            "a method the machine does not allow is refused");
                    assertTrue(refusal.getMessage().contains(TranscribeMethods.INVALID_ARGUMENTS),
                            "the refusal carries invalid_arguments");
                });
    }

    @Test
    @DisplayName("an unknown or repeated method is refused")
    void invalidMethodsRefused() {
        var unknown = List.of("telepathy");
        var repeated = List.of("local", "local");

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new TranscribeConfiguration(unknown, null, null),
                        "an unknown method is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new TranscribeConfiguration(repeated, null, null),
                        "a repeated method is refused"));
    }

    @Test
    @DisplayName("the transcribe member round-trips through the machine configuration codec")
    void transcribeRoundTripsThroughCodec() {
        var transcribe = machine();
        var created = MachineConfigurationCodec.createTranscribe(transcribe);

        var read = MachineConfigurationCodec.read(file, created);
        var rewritten = MachineConfigurationCodec.writeTranscribe(file, created, transcribe, 2);
        var rewrittenRead = MachineConfigurationCodec.read(file, rewritten);

        assertAll(
                () -> assertEquals(transcribe, read.transcribe(), "the transcribe member reads back"),
                () -> assertEquals(transcribe, rewrittenRead.transcribe(), "a write keeps the member"),
                () -> assertEquals(2L, rewrittenRead.revision(), "a write sets its revision"),
                () -> assertTrue(new String(created, UTF_8).contains("\"transcribe\""),
                        "the created document carries transcribe"));
    }

    @Test
    @DisplayName("the machine store reads and writes transcribe and narrows a project's methods")
    void machineStoreReadsWritesTranscribe() {
        var store = new MachineConfigurationStore(MachineConfigurationStore.file(base), new TestLocks());
        var initial = store.read();
        var machine = machine();
        store.writeTranscribe(machine, initial.revision());
        var after = store.read();
        var narrowed = store.projectMethods(after, List.of("browser", "provider"));

        assertAll("the machine store carries the transcribe member",
                () -> assertEquals(TranscribeConfiguration.off(), initial.transcribe(),
                        "a missing document reads transcribe off"),
                () -> assertEquals(machine, after.transcribe(), "the written transcribe member reads back"),
                () -> assertEquals(initial.revision() + 1, after.revision(), "the write increments the revision"),
                () -> assertEquals(List.of("browser", "provider"), narrowed.methods(),
                        "the project narrows the machine's methods through the store"));
    }

    @Test
    @DisplayName("a stale transcribe write on a document without transcribe answers SettingsConflict")
    void staleWriteWithoutTranscribeIsConflict() {
        var store = new MachineConfigurationStore(MachineConfigurationStore.file(base), new TestLocks());
        var initial = store.read();
        store.writeDocumentsMode(DocumentsMode.COPY, initial.revision());
        var staleRevision = initial.revision();
        var transcribe = machine();

        assertThrows(SettingsConflict.class, () -> store.writeTranscribe(transcribe, staleRevision),
                "the stale transcribe write answers SettingsConflict");
    }

    @Test
    @DisplayName("the schema's members of the local model are the codec's, each required")
    void localModelMembersMatchSchema() {
        var schema = SchemaResource.load("de/planmarshall/runtime/config/machine-config.schema.json");
        var transcribe = SchemaResource.object(SchemaResource.object(schema.get("properties")).get("transcribe"));
        var localModel = SchemaResource.object(
                SchemaResource.object(transcribe.get("properties")).get("local_model"));
        var members = SchemaResource.object(localModel.get("properties")).keySet();
        var written = new String(MachineConfigurationCodec.createTranscribe(machine()), UTF_8);
        var member = written.substring(written.indexOf("\"local_model\""));
        var names = Pattern.compile("\"([a-z0-9_]+)\"\\s*:").matcher(member.substring(member.indexOf('{'),
                member.indexOf('}'))).results().map(match -> match.group(1)).toList();

        assertAll("the schema and the codec hold the same members",
                () -> assertEquals(List.of("path", "sha256", "model_path", "model_sha256", "english_only",
                        "real_time_factor"), names, "the codec writes the members in order"),
                () -> assertEquals(names, List.copyOf(members), "the schema describes the codec's members"),
                () -> assertEquals(names, SchemaResource.array(localModel.get("required")).stream()
                        .map(String::valueOf).toList(), "the schema requires every member"),
                () -> names.forEach(name -> {
                    var without = written.replaceFirst("\"" + name + "\"\\s*:\\s*[^,}\\s]+\\s*,?", "")
                            .replaceFirst(",(\\s*})", "$1").getBytes(UTF_8);
                    assertThrows(StoreRefusal.class,
                            () -> MachineConfigurationCodec.read(file, without),
                            "a document without a member is unreadable");
                }));
    }

    @Test
    @DisplayName("a local model with a blank path, another digest or no factor is refused")
    void invalidLocalModelRefused() {
        var path = "/usr/bin/" + providerId;

        assertAll("each member of the local model is checked",
                () -> assertThrows(IllegalArgumentException.class, () -> localModel(" ", digest, path, digest, 0.5),
                        "a blank path of the program is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> localModel(path, path, path, digest, 0.5),
                        "another digest of the program is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> localModel(path, digest, " ", digest, 0.5),
                        "a blank path of the model file is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> localModel(path, digest, path, path, 0.5),
                        "another digest of the model is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> localModel(path, digest, path, digest, 0.0),
                        "a factor of zero is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> localModel(path, digest, path, digest, Double.NaN), "a factor not measured is refused"));
    }

    private static TranscribeConfiguration.LocalModel localModel(String path, String sha256, String modelPath,
            String modelSha256, double factor) {
        return new TranscribeConfiguration.LocalModel(path, sha256, modelPath, modelSha256, false, factor);
    }

    @Test
    @DisplayName("the schema's method list is the codec's list")
    void methodListMatchesSchema() {
        var schema = SchemaResource.load("de/planmarshall/runtime/config/machine-config.schema.json");
        var transcribe = SchemaResource.object(
                SchemaResource.object(schema.get("properties")).get("transcribe"));
        var methods = SchemaResource.object(
                SchemaResource.object(transcribe.get("properties")).get("methods"));
        var items = SchemaResource.object(methods.get("items"));

        assertEquals(TranscribeConfiguration.VARIANTS,
                SchemaResource.array(items.get("enum")).stream().map(String::valueOf).toList(),
                "the schema lists the codec's transcription methods");
    }
}
