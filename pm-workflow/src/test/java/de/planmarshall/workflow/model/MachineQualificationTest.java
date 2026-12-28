/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.model;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.config.SharedSettings;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.qualification.GradedConfiguration;
import de.planmarshall.core.role.qualification.QualificationRecord;
import de.planmarshall.core.role.qualification.QualificationRecordStore;
import de.planmarshall.core.role.qualification.QualificationRecords;
import de.planmarshall.core.role.qualification.RoleTopics;
import de.planmarshall.core.role.qualification.TokenTotal;
import de.planmarshall.core.role.qualification.Topic;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.generators.QueueTaskScopeGenerator;

/**
 * The qualification lookup in the machine scope (Model Work § Qualification Records, *In the machine scope*): the
 * record is looked up in the set of the role's artifact alone and the levels come from {@code machine-config.json}
 * {@code project_defaults.qualification} and otherwise the compiled defaults, per key; an absent file falls back to the
 * compiled defaults and an unreadable one is a refusal.
 */
@EnableGeneratorController
@DisplayName("Machine qualification")
class MachineQualificationTest {

    @TempDir
    Path base;

    @Test
    @DisplayName("a record in the set of the artifact alone qualifies the role")
    void artifactRecordIsSeen() {
        var artifacts = GraderFixtures.store(artifactDirectory());
        artifacts.write(freshOnly(90));

        var lookup = lookup(artifacts, base.resolve("machine-config.json"));

        assertEquals(Optional.of(RoleForm.FRESH),
                lookup.qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.FRESH),
                "the artifact's record qualifies the role");
    }

    @Test
    @DisplayName("a machine task reads the artifact set alone and never asks the project lookup")
    void machineTaskReadsTheArtifactSetAlone() {
        var caller = callerWithFailingProjectLookup(artifactsWith(freshOnly(90)));
        var machineTask = task(QueueTaskScopeGenerator.scope(QueueTaskRecord.ScopeType.MACHINE));
        var projectTask = task(QueueTaskScopeGenerator.scope(QueueTaskRecord.ScopeType.WORKSPACE));

        var result = assertDoesNotThrow(() -> caller.call(machineTask), "the project lookup must not be consulted");

        assertAll(
                () -> assertEquals(RoleForm.FRESH, assertInstanceOf(ModelCallResult.Queued.class, result,
                                "the machine task is queued on the artifact's record").form(),
                        "the artifact's record decides the form"),
                () -> assertThrows(AssertionError.class, () -> caller.call(projectTask),
                        "the control: the project lookup fails when asked"));
    }

    @Test
    @DisplayName("the artifact set's empty answer is final: the class asks it once, for the role, and nothing else")
    void emptyArtifactSetIsFinal() {
        QualificationRecords artifacts = createStrictMock(QualificationRecords.class);
        expect(artifacts.lookup(GraderFixtures.ROLE)).andReturn(Optional.empty());
        replay(artifacts);
        var lookup = lookup(artifacts, base.resolve("machine-config.json"));

        var form = lookup.qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.FRESH);

        assertAll(
                () -> assertEquals(Optional.empty(), form, "a role the artifact set lacks is unqualified"),
                () -> assertDoesNotThrow(() -> verify(artifacts), "the artifact set is asked once for the role"));
    }

    @Test
    @DisplayName("an unknown top-level member is tolerated, also an integer beyond long")
    void unknownBigIntegerMemberIsIgnored() {
        var artifacts = artifactsWith(freshOnly(90));
        var config = writeConfig("big-member.json", "{\"format_version\":1,\"revision\":1,\"max_build_slots\":2,"
                + "\"lsp_idle_timeout_seconds\":900,\"extra\":9999999999999999999999999999999999999999}");
        var lookup = lookup(artifacts, config);

        assertEquals(Optional.of(RoleForm.FRESH),
                lookup.qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.FRESH),
                "an out-of-long unknown member is ignored");
    }

    @Test
    @DisplayName("the machine levels are read at every call")
    void levelsAreReadAtEveryCall() {
        var artifacts = artifactsWith(freshOnly(85));
        var config = config("{\"agreement_level\":90}");
        var lookup = lookup(artifacts, config);
        var atNinety = lookup.qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.FRESH);
        writeConfig(validConfig("{\"agreement_level\":80}"));
        var atEighty = lookup.qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.FRESH);

        assertAll(
                () -> assertEquals(Optional.empty(), atNinety,
                        "the raised machine level refuses the record"),
                () -> assertEquals(Optional.of(RoleForm.FRESH), atEighty,
                        "the lowered machine level applies at the next call"));
    }

    @Test
    @DisplayName("an absent record qualifies nothing")
    void absentRecord() {
        var artifacts = GraderFixtures.store(artifactDirectory());

        var lookup = lookup(artifacts, base.resolve("machine-config.json"));

        assertEquals(Optional.empty(),
                lookup.qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.FRESH),
                "a role without a record qualifies nothing");
    }

    @Test
    @DisplayName("both levels of the machine configuration are read")
    void bothLevelsRead() {
        var config = config("{\"agreement_level\":90,\"allowed_gap\":5}");

        var atLevel = lookup(artifactsWith(bothForms(95, 90, 5)), config)
                .qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.WARM);
        var belowLevel = lookup(artifactsWith(bothForms(85, 85, 0)), config)
                .qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.WARM);

        assertAll(
                () -> assertEquals(Optional.of(RoleForm.WARM), atLevel,
                        "the machine level and gap qualify the warm form"),
                () -> assertEquals(Optional.empty(), belowLevel,
                        "an agreement below the machine level fails"));
    }

    @Test
    @DisplayName("an agreement level alone leaves the allowed gap at the compiled default")
    void agreementLevelOnly() {
        var config = config("{\"agreement_level\":90}");

        var gapAboveDefault = lookup(artifactsWith(bothForms(100, 95, 10)), config)
                .qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.WARM);
        var belowLevel = lookup(artifactsWith(bothForms(85, 85, 0)), config)
                .qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.WARM);

        assertAll(
                () -> assertEquals(Optional.of(RoleForm.FRESH), gapAboveDefault,
                        "a gap over the default five downgrades to fresh"),
                () -> assertEquals(Optional.empty(), belowLevel,
                        "the configured agreement level applies"));
    }

    @Test
    @DisplayName("an allowed gap alone leaves the agreement level at the compiled default")
    void allowedGapOnly() {
        var config = config("{\"allowed_gap\":10}");

        var wideGap = lookup(artifactsWith(bothForms(90, 80, 10)), config)
                .qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.WARM);
        var belowDefaultLevel = lookup(artifactsWith(bothForms(75, 75, 0)), config)
                .qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.WARM);

        assertAll(
                () -> assertEquals(Optional.of(RoleForm.WARM), wideGap,
                        "a gap of ten is allowed and eighty qualifies"),
                () -> assertEquals(Optional.empty(), belowDefaultLevel,
                        "an agreement below the default eighty fails"));
    }

    @Test
    @DisplayName("an absent machine configuration falls back to both compiled defaults")
    void absentConfiguration() {
        var lookup = lookup(artifactsWith(bothForms(85, 80, 5)), base.resolve("absent/machine-config.json"));

        assertEquals(Optional.of(RoleForm.WARM),
                lookup.qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.WARM),
                "the compiled defaults of eighty and five apply");
    }

    @Test
    @DisplayName("an empty qualification block falls back to both compiled defaults")
    void emptyQualificationBlock() {
        var config = writeConfig(validConfig("{}"));

        var lookup = lookup(artifactsWith(bothForms(85, 80, 5)), config);

        assertEquals(Optional.of(RoleForm.WARM),
                lookup.qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.WARM),
                "the compiled defaults of eighty and five apply");
    }

    @Test
    @DisplayName("an unreadable machine configuration is a refusal, never a silent default")
    void unreadableConfiguration() {
        var artifacts = artifactsWith(freshOnly(90));
        var digest = digest();
        var notJson = writeConfig("malformed.json", "not json");
        var malformedLookup = lookup(artifacts, notJson);
        var anotherVersionLookup = lookup(artifacts, writeConfig("version-2.json",
                "{\"format_version\":2,\"revision\":1,\"max_build_slots\":2,\"lsp_idle_timeout_seconds\":900}"));
        var invalidValueLookup = lookup(artifacts, writeConfig("invalid-value.json",
                "{\"format_version\":1,\"revision\":1,\"max_build_slots\":2,\"lsp_idle_timeout_seconds\":900,"
                        + "\"project_defaults\":{\"qualification\":{\"agreement_level\":101}}}"));
        var invalidGapLookup = lookup(artifacts,
                writeConfig("invalid-gap.json", validConfig("{\"allowed_gap\":-1}")));
        var unknownKeyLookup = lookup(artifacts,
                writeConfig("unknown-key.json", validConfig("{\"allowedGap\":5}")));
        var missingVersionLookup = lookup(artifacts, writeConfig("missing-version.json",
                "{\"revision\":1,\"max_build_slots\":2,\"lsp_idle_timeout_seconds\":900}"));
        var missingRequiredLookup = lookup(artifacts,
                writeConfig("missing-required.json", "{\"format_version\":1,\"revision\":1}"));
        var maxSlotsLookup = lookup(artifacts, writeConfig("max-slots.json",
                "{\"format_version\":1,\"revision\":1,\"max_build_slots\":17,\"lsp_idle_timeout_seconds\":900}"));
        var idleTimeoutLookup = lookup(artifacts, writeConfig("idle-timeout.json",
                "{\"format_version\":1,\"revision\":1,\"max_build_slots\":2,\"lsp_idle_timeout_seconds\":59}"));

        var malformed = assertThrows(StoreRefusal.class,
                () -> malformedLookup.qualifiedForm(GraderFixtures.ROLE, digest, RoleForm.FRESH),
                "malformed machine configuration is refused");
        var anotherVersion = assertThrows(StoreRefusal.class,
                () -> anotherVersionLookup.qualifiedForm(GraderFixtures.ROLE, digest, RoleForm.FRESH),
                "another format version is refused");
        var invalidValue = assertThrows(StoreRefusal.class,
                () -> invalidValueLookup.qualifiedForm(GraderFixtures.ROLE, digest, RoleForm.FRESH),
                "an out-of-range agreement level is refused");
        var invalidGap = assertThrows(StoreRefusal.class,
                () -> invalidGapLookup.qualifiedForm(GraderFixtures.ROLE, digest, RoleForm.FRESH),
                "an out-of-range allowed gap is refused");
        var unknownKey = assertThrows(StoreRefusal.class,
                () -> unknownKeyLookup.qualifiedForm(GraderFixtures.ROLE, digest, RoleForm.FRESH),
                "an undeclared qualification member is refused");
        var missingVersion = assertThrows(StoreRefusal.class,
                () -> missingVersionLookup.qualifiedForm(GraderFixtures.ROLE, digest, RoleForm.FRESH),
                "a missing format version is refused");
        var missingRequired = assertThrows(StoreRefusal.class,
                () -> missingRequiredLookup.qualifiedForm(GraderFixtures.ROLE, digest, RoleForm.FRESH),
                "a missing required top-level member is refused");
        var maxSlots = assertThrows(StoreRefusal.class,
                () -> maxSlotsLookup.qualifiedForm(GraderFixtures.ROLE, digest, RoleForm.FRESH),
                "too many build slots is refused");
        var idleTimeout = assertThrows(StoreRefusal.class,
                () -> idleTimeoutLookup.qualifiedForm(GraderFixtures.ROLE, digest, RoleForm.FRESH),
                "a too short idle timeout is refused");

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, malformed.outcome(),
                        "malformed JSON is an unreadable refusal"),
                () -> assertEquals(notJson, malformed.file(), "the refusal names the machine configuration"),
                () -> assertEquals(StoreRefusal.Outcome.FORMAT_NEWER, anotherVersion.outcome(),
                        "another format version is refused as newer"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, invalidValue.outcome(),
                        "an out-of-range value is an unreadable refusal"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, invalidGap.outcome(),
                        "an out-of-range allowed gap is unreadable"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, unknownKey.outcome(),
                        "an undeclared qualification member is unreadable"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, missingVersion.outcome(),
                        "a missing format version is unreadable"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, missingRequired.outcome(),
                        "a missing required member is unreadable"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, maxSlots.outcome(),
                        "too many build slots is unreadable"),
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, idleTimeout.outcome(),
                        "a too short idle timeout is unreadable"));
    }

    // The members and their wrong-typed values are the contract of the qualification block of local-config.schema.json.
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "skip_roles     | `\"screener\"`",
            "skip_roles     | `{}`",
            "skip_roles     | null",
            "skip_roles     | true",
            "skip_roles     | `[1]`",
            "skip_roles     | `[\"screener\",null]`",
            "skip_roles     | `[\"No Role\"]`",
            "skip_roles     | `[\"screener\",\"screener\"]`",
            "skip_decisions | `\"true\"`",
            "skip_decisions | 1",
            "skip_decisions | null",
            "skip_decisions | `[]`"})
    @DisplayName("a skip member of another type or outside its grammar is a refusal that names it")
    void wrongTypedSkipMemberIsRefused(String member, String value) {
        var config = config("{\"%s\":%s}".formatted(member, value));
        var lookup = lookup(artifactsWith(freshOnly(90)), config);
        var digest = digest();

        var refused = assertThrows(StoreRefusal.class,
                () -> lookup.qualifiedForm(GraderFixtures.ROLE, digest, RoleForm.FRESH),
                "a wrong-typed skip member is refused");

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, refused.outcome(),
                        "the refusal is an unreadable configuration"),
                () -> assertEquals(config, refused.file(), "the refusal names the machine configuration"),
                () -> assertTrue(refused.getMessage().contains("'" + member + "'"),
                        "the refusal names the wrong-typed member"));
    }

    @Test
    @DisplayName("a skipped role with a valid record still qualifies")
    void skippedRoleWithRecordQualifies() {
        var config = config("{\"skip_roles\":[\"%s\"],\"skip_decisions\":true}".formatted(GraderFixtures.ROLE));
        var lookup = lookup(artifactsWith(freshOnly(90)), config);

        assertEquals(Optional.of(RoleForm.FRESH),
                lookup.qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.FRESH),
                "a skipped role with a valid record qualifies");
    }

    @Test
    @DisplayName("project defaults that are no object are a refusal that names them")
    void projectDefaultsOfAnotherTypeAreRefused() {
        var lookup = lookup(artifactsWith(freshOnly(90)), writeConfig(withProjectDefaults("[]")));
        var digest = digest();

        var refused = assertThrows(StoreRefusal.class,
                () -> lookup.qualifiedForm(GraderFixtures.ROLE, digest, RoleForm.FRESH),
                "project defaults of another type are refused");

        assertTrue(refused.getMessage().contains("'project_defaults' is not an object"),
                "the refusal names the project defaults");
    }

    // qualificaton is the misspelled member of the finding: without the refusal the levels stay at 80 and 5 silently
    @Test
    @DisplayName("a member of project_defaults the shared settings do not declare is a refusal that names it")
    void undeclaredProjectDefaultIsRefused() {
        var lookup = lookup(artifactsWith(freshOnly(90)),
                writeConfig(withProjectDefaults("{\"qualificaton\":{\"agreement_level\":95}}")));
        var digest = digest();

        var refused = assertThrows(StoreRefusal.class,
                () -> lookup.qualifiedForm(GraderFixtures.ROLE, digest, RoleForm.FRESH),
                "an undeclared member of the project defaults is refused");

        assertTrue(refused.getMessage().contains(SharedSettings.refusalOf("qualificaton").orElseThrow()),
                "the refusal names the member as the codec does");
    }

    @Test
    @DisplayName("project defaults with every declared member are read (a control)")
    void declaredProjectDefaultsAreRead() {
        var defaults = "{\"commit_identity\":{\"name\":\"a\",\"email\":\"a@example.org\"},"
                + "\"epic\":{\"auto_start\":false},\"qualification\":{\"agreement_level\":90},"
                + "\"commit_trailer\":{\"name\":\"b\",\"email\":\"b@example.org\"},"
                + "\"envelope_budget_tokens\":300000,\"derivation_resolvers\":{\"x\":{\"enabled\":true}},"
                + "\"retention\":{\"task_records_days\":30}}";
        var lookup = lookup(artifactsWith(freshOnly(90)), writeConfig(withProjectDefaults(defaults)));

        assertAll("The declared members",
                () -> assertEquals(Optional.of(RoleForm.FRESH),
                        lookup.qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.FRESH),
                        "the declared members do not hold the levels up"),
                () -> assertTrue(SharedSettings.members().stream()
                                .allMatch(member -> defaults.contains("\"" + member + "\":")),
                        "the control holds every declared member"));
    }

    // 80 is the compiled agreement level of the specification.
    @ParameterizedTest
    @CsvSource({"80, true", "79, false"})
    @DisplayName("project defaults without a qualification block leave the compiled level in force")
    void projectDefaultsWithoutQualification(int agreement, boolean qualifies) {
        var lookup = lookup(artifactsWith(freshOnly(agreement)), writeConfig(withProjectDefaults("{}")));

        var form = lookup.qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.FRESH);

        assertEquals(qualifies, form.isPresent(), "the compiled agreement level decides");
    }

    @Test
    @DisplayName("an unreadable machine configuration is refused even without a record")
    void unreadableConfigurationWithoutRecord() {
        var artifacts = GraderFixtures.store(artifactDirectory());
        var digest = digest();
        var lookup = lookup(artifacts, writeConfig("bad-config.json", "not json"));

        var refused = assertThrows(StoreRefusal.class,
                () -> lookup.qualifiedForm(GraderFixtures.ROLE, digest, RoleForm.FRESH),
                "configuration is validated before a missing record");

        assertEquals(StoreRefusal.Outcome.UNREADABLE, refused.outcome(), "the refusal is unreadable");
    }

    @Test
    @DisplayName("a valid machine configuration larger than a profile document is read")
    void largeConfigurationIsAccepted() {
        var artifacts = artifactsWith(freshOnly(90));
        var hosts = new LinkedHashSet<String>();
        while (hosts.size() < 5_000) {
            hosts.add(CoreGenerators.lowerCaseWords(8, 16).next());
        }
        var document = "{\"format_version\":1,\"revision\":1,\"max_build_slots\":2,"
                + "\"lsp_idle_timeout_seconds\":900,\"proxy\":{\"no_proxy\":["
                + hosts.stream().map(host -> "\"" + host + "\"").collect(Collectors.joining(","))
                + "]}}";
        assertTrue(document.length() > 64 * 1024, "the fixture exceeds the profile size bound");
        var lookup = lookup(artifacts, writeConfig("large.json", document));

        assertEquals(Optional.of(RoleForm.FRESH),
                lookup.qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.FRESH),
                "a large valid configuration is read");
    }

    @Test
    @DisplayName("an unreadable machine configuration file is refused, never defaulted")
    void unreadableFileIsRefused() {
        var artifacts = artifactsWith(freshOnly(90));
        var directory = base.resolve("machine-config-dir");
        try {
            Files.createDirectories(directory);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        var digest = digest();
        var directoryLookup = lookup(artifacts, directory);
        var refused = assertThrows(StoreRefusal.class,
                () -> directoryLookup.qualifiedForm(GraderFixtures.ROLE, digest, RoleForm.FRESH),
                "an unreadable file is refused");

        assertEquals(StoreRefusal.Outcome.UNREADABLE, refused.outcome(),
                "the refusal is unreadable, not a default");
    }

    @Test
    @DisplayName("a record the codec refuses counts as no valid record")
    void refusedRecordCountsAsNoRecord() {
        var artifacts = GraderFixtures.store(artifactDirectory());
        try {
            Files.createDirectories(artifactDirectory());
            Files.writeString(artifacts.file(GraderFixtures.ROLE), "{}", UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        var lookup = lookup(artifacts, base.resolve("machine-config.json"));

        assertEquals(Optional.empty(),
                lookup.qualifiedForm(GraderFixtures.ROLE, digest(), RoleForm.FRESH),
                "a refused record leaves the role unqualified");
    }

    /** A model caller whose machine lookup reads the given set and whose project lookup fails when consulted. */
    private ModelCaller callerWithFailingProjectLookup(QualificationRecords artifacts) {
        QualificationLookup project = createMock(QualificationLookup.class);
        AvailabilityGuard guard = createMock(AvailabilityGuard.class);
        expect(guard.holds(anyString(), anyString())).andReturn(false).anyTimes();
        ModelQueue queue = createMock(ModelQueue.class);
        expect(queue.enqueue(anyObject())).andReturn(new ModelQueue.Queued(ModelFixtures.QUEUE_TASK)).anyTimes();
        replay(project, guard, queue);
        return new ModelCaller(ModelFixtures.resolver(Map.of(GraderFixtures.ROLE, GraderFixtures.role())),
                ModelFixtures.resolver(Map.of()), project,
                lookup(artifacts, base.resolve("machine-config.json")), guard, queue);
    }

    // The entity kind is the one a read_only role serves; the state is a fixture name.
    private static ModelJob task(QueueTaskRecord.Scope scope) {
        return ModelJob.forModelJob(scope, "review.active", CoreGenerators.lowerCaseWords(3, 12).next(), "decision",
                GraderFixtures.ROLE);
    }

    private MachineQualification lookup(QualificationRecords artifacts, Path machineConfig) {
        return new MachineQualification(artifacts, machineConfig, List::of,
                role -> new RoleTopics(EnumSet.of(Topic.OWN)), GraderFixtures.CORPUS_REVISION);
    }

    private QualificationRecordStore artifactsWith(QualificationRecord storedRecord) {
        var store = GraderFixtures.store(artifactDirectory());
        store.write(storedRecord);
        return store;
    }

    private Path artifactDirectory() {
        return directory("roles/review-code/qualification");
    }

    private Path directory(String relative) {
        return base.resolve(relative);
    }

    private Path config(String qualification) {
        return writeConfig(validConfig(qualification));
    }

    private static String validConfig(String qualification) {
        return withProjectDefaults("{\"qualification\":" + qualification + "}");
    }

    private static String withProjectDefaults(String projectDefaults) {
        return "{\"format_version\":1,\"revision\":1,\"max_build_slots\":2,\"lsp_idle_timeout_seconds\":900,"
                + "\"project_defaults\":" + projectDefaults + "}";
    }

    private Path writeConfig(String document) {
        return writeConfig("machine-config.json", document);
    }

    private Path writeConfig(String name, String document) {
        var file = base.resolve(name);
        try {
            Files.writeString(file, document, UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return file;
    }

    private static String digest() {
        return GraderFixtures.role().qualificationDigest();
    }

    private static QualificationRecord freshOnly(int agreement) {
        return qualificationRecord(Map.of(Topic.OWN, BigDecimal.valueOf(agreement)), Map.of(), null);
    }

    private static QualificationRecord bothForms(int freshAgreement, int warmAgreement, int gap) {
        return qualificationRecord(Map.of(Topic.OWN, BigDecimal.valueOf(freshAgreement)),
                Map.of(Topic.OWN, BigDecimal.valueOf(warmAgreement)), BigDecimal.valueOf(gap));
    }

    private static QualificationRecord qualificationRecord(Map<Topic, BigDecimal> freshAgreements,
            Map<Topic, BigDecimal> warmAgreements, @Nullable BigDecimal gap) {
        var forms = new LinkedHashMap<RoleForm, QualificationRecord.FormResult>();
        forms.put(RoleForm.FRESH, form(freshAgreements));
        if (!warmAgreements.isEmpty()) {
            forms.put(RoleForm.WARM, form(warmAgreements));
        }
        GradedConfiguration configuration = GradedConfiguration.of(GraderFixtures.role());
        return new QualificationRecord(GraderFixtures.ROLE, digest(), configuration,
                GraderFixtures.CORPUS_REVISION, forms, gap, 0, null, GraderFixtures.NOW, List.of());
    }

    private static QualificationRecord.FormResult form(Map<Topic, BigDecimal> agreements) {
        var items = Generators.integers(1, 100).next();
        var totalTokens = Generators.integers(1_000, 10_000).next();
        var durationMs = Generators.integers(1, 1_000).next();
        var topics = new LinkedHashMap<Topic, QualificationRecord.TopicResult>();
        agreements.forEach((topic, agreement) -> topics.put(topic,
                new QualificationRecord.TopicResult(agreement, BigDecimal.ZERO, items)));
        return new QualificationRecord.FormResult(topics, items, TokenTotal.measured(totalTokens), durationMs);
    }
}
