/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import com.networknt.schema.Schema;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.findings.FindingSourceKey;
import de.planmarshall.core.id.HarnessId;
import de.planmarshall.core.id.IntegrationName;
import de.planmarshall.core.id.RoleName;
import de.planmarshall.core.store.PlanOverrides.Axis;
import de.planmarshall.core.store.PlanOverrides.Channel;
import de.planmarshall.core.store.PlanOverrides.Integration;
import de.planmarshall.core.store.PlanOverrides.Posture;
import de.planmarshall.core.store.PlanOverrides.Providers;
import de.planmarshall.core.store.PlanOverrides.Role;
import de.planmarshall.core.store.PlanOverrides.UpdatedBy;

/**
 * {@link PlanOverridesCodec} keeps parity with the schema of Store Schemas § Plan Overrides: the written document carries
 * the schema's members in its order, its format version is the schema's const, its axis keys, posture, integration and
 * channel values are the schema's closed lists, and its length bounds are the schema's. The schema is the file
 * {@code plan-overrides.schema.json} beside the model in {@code pm-core/src/main/resources/de/planmarshall/core/store/},
 * read from the class path through {@link SchemaResource}.
 */
@DisplayName("Plan overrides schema parity")
class PlanOverridesSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/plan-overrides.schema.json";

    @Test
    @DisplayName("a written document has the schema's members in the schema's order")
    void memberOrder() {
        var schema = SchemaResource.load(SCHEMA);
        var written = written();

        assertAll(
                () -> assertEquals(names(SchemaResource.object(schema.get("properties")).keySet()),
                        names(written.keySet()), "the written members are the schema's in its order"),
                () -> assertEquals(SchemaResource.object(SchemaResource.object(schema.get("properties"))
                                .get("format_version")).get("const"), written.get("format_version"),
                        "the format version is the schema const"));
    }

    @Test
    @DisplayName("the axis keys, posture, integration and channel values are the schema's")
    void closedValues() {
        var properties = SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));
        var axes = SchemaResource.object(properties.get("axes"));
        var posture = SchemaResource.object(properties.get("posture"));
        var integrations = SchemaResource.object(properties.get("integrations"));
        var channel = SchemaResource.object(SchemaResource.object(SchemaResource.object(
                properties.get("updated_by")).get("properties")).get("channel"));

        assertAll(
                () -> assertEquals(Arrays.stream(Axis.values()).map(Axis::key).toList(),
                        names(SchemaResource.object(axes.get("properties")).keySet()),
                        "the axis keys are the schema's"),
                () -> assertEquals(Arrays.stream(Posture.values()).map(Posture::wireName).toList(),
                        names(SchemaResource.array(posture.get("enum"))), "the postures are the schema's"),
                () -> assertEquals(Arrays.stream(Integration.values()).map(Integration::wireName).toList(),
                        names(SchemaResource.array(SchemaResource.object(integrations.get("additionalProperties"))
                                .get("enum"))), "the integration variants are the schema's"),
                () -> assertEquals(Arrays.stream(Channel.values()).map(Channel::wireName).toList(),
                        names(SchemaResource.array(channel.get("enum"))), "the channels are the schema's"));
    }

    @Test
    @DisplayName("the server's own write names the server channel the schema lists")
    void serverChannelIsDeclared() {
        var properties = SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));
        var channel = SchemaResource.object(SchemaResource.object(SchemaResource.object(
                properties.get("updated_by")).get("properties")).get("channel"));

        assertAll(
                () -> assertTrue(names(SchemaResource.array(channel.get("enum"))).contains("server"),
                        "the schema should list the server channel"),
                () -> assertEquals(Optional.of("server"), Channel.of("server").map(Channel::wireName),
                        "the type should accept the server channel"),
                () -> assertEquals(Optional.of("cli"), Channel.of("cli").map(Channel::wireName),
                        "the kept neighbour should stay accepted"));
    }

    @Test
    @DisplayName("the length bounds and grammars of the codec are the schema's")
    void bounds() {
        var properties = SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));
        var role = SchemaResource.object(SchemaResource.object(properties.get("roles"))
                .get("additionalProperties"));
        var roleProperties = SchemaResource.object(role.get("properties"));
        var providerProperties = SchemaResource.object(properties.get("providers")).get("properties");
        var codeAnalysis = SchemaResource.object(SchemaResource.object(SchemaResource.object(providerProperties)
                .get("code_analysis")).get("items"));
        var reviewBots = SchemaResource.object(SchemaResource.object(SchemaResource.object(providerProperties)
                .get("review_bots")).get("items"));
        var deviceId = SchemaResource.object(SchemaResource.object(properties.get("updated_by")).get("properties"))
                .get("device_id");

        assertAll(
                () -> assertEquals(PlanOverridesCodec.MODEL_MAX_LENGTH,
                        ((Number) SchemaResource.object(roleProperties.get("model")).get("maxLength")).intValue(),
                        "the model bound is the schema's"),
                () -> assertEquals(PlanOverridesCodec.EFFORT_MAX_LENGTH,
                        ((Number) SchemaResource.object(roleProperties.get("effort")).get("maxLength")).intValue(),
                        "the effort bound is the schema's"),
                () -> assertEquals(PlanOverridesCodec.BASE_BRANCH_MAX_LENGTH,
                        ((Number) SchemaResource.object(properties.get("base_branch")).get("maxLength")).intValue(),
                        "the base branch bound is the schema's"),
                () -> assertEquals(codeAnalysis.get("pattern"),
                        FindingSourceKey.PROVIDER_ID.pattern(),
                        "the code-analysis grammar is the schema's"),
                () -> assertEquals(reviewBots.get("pattern"),
                        "^" + PlanOverridesCodec.REVIEW_BOT.pattern() + "$",
                        "the review-bot grammar is the schema's"),
                () -> assertEquals(SchemaResource.object(deviceId).get("pattern"),
                        "^" + PlanOverridesCodec.DEVICE_ID.pattern() + "$",
                        "the device id grammar is the schema's"));
    }

    static Stream<Arguments> providerGrammarCases() {
        return Stream.of(
                Arguments.of("one character", "a", true),
                Arguments.of("two characters", "ab", true),
                Arguments.of("32 characters", "a".repeat(32), true),
                Arguments.of("leading digit", "1abc", false),
                Arguments.of("33 characters", "a".repeat(33), false));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("providerGrammarCases")
    @DisplayName("the plan-overrides schema admits a code_analysis provider exactly as provider_id does")
    void codeAnalysisProviderGrammar(String name, String provider, boolean accepted) {
        Schema schema = SchemaValidation.compile(SchemaResource.text(SCHEMA));
        var base = new String(PlanOverridesCodec.write(overridesWithProviders(
                new Providers(List.of("sonar"), List.of()))), UTF_8);
        var candidate = base.replace("\"sonar\"", "\"" + provider + "\"");

        assertEquals(accepted, SchemaValidation.validate(schema, candidate).isEmpty(),
                "the schema admits provider_id exactly for " + name);
    }

    @Test
    @DisplayName("the variant grammar and the role, harness and integration grammars are the schema's")
    void nameGrammars() {
        var properties = SchemaResource.object(SchemaResource.load(SCHEMA).get("properties"));
        var roles = SchemaResource.object(properties.get("roles"));
        var harness = SchemaResource.object(SchemaResource.object(SchemaResource.object(
                roles.get("additionalProperties")).get("properties")).get("harness"));
        var integrations = SchemaResource.object(properties.get("integrations"));
        var axisProperties = SchemaResource.object(SchemaResource.object(properties.get("axes")).get("properties"));

        var checks = new ArrayList<Executable>();
        for (var axis : Axis.values()) {
            checks.add(() -> assertEquals(
                    "^" + axis.prefix() + "\\." + PlanOverridesCodec.VARIANT_NAME.pattern() + "$",
                    SchemaResource.object(axisProperties.get(axis.key())).get("pattern"),
                    "the variant grammar of an axis is the schema's"));
        }
        checks.add(() -> assertEquals(RoleName.PATTERN.pattern(),
                SchemaResource.object(roles.get("propertyNames")).get("pattern"), "the role grammar is the schema's"));
        checks.add(() -> assertEquals(HarnessId.PATTERN.pattern(), harness.get("pattern"),
                "the harness grammar is the schema's"));
        checks.add(() -> assertEquals(IntegrationName.PATTERN.pattern(),
                SchemaResource.object(integrations.get("propertyNames")).get("pattern"),
                "the integration grammar is the schema's"));
        assertAll(checks.stream());
    }

    @Test
    @DisplayName("prose pin: the base_branch description names the adopt start, finalize.adopt-pr and the gate entry")
    void baseBranchDescriptionNamesItsWriters() {
        var description = String.valueOf(SchemaResource.object(SchemaResource.object(
                SchemaResource.load(SCHEMA).get("properties")).get("base_branch")).get("description"));

        assertAll(
                () -> assertTrue(description.contains("the start of a plan of the adopt lane"),
                        "the description should name the adopt start"),
                () -> assertTrue(description.contains("finalize.adopt-pr"),
                        "the description should name the adopt step"),
                () -> assertTrue(description.contains("gate entry"),
                        "the description should name the gate entry"));
    }

    private Map<?, ?> written() {
        var roles = new LinkedHashMap<String, Role>();
        roles.put("implementer", new Role("claude", "model", "high"));
        return SchemaResource.object(SchemaResource.parse(new String(PlanOverridesCodec.write(
                PlanOverrides.builder()
                        .revision(1)
                        .roles(roles)
                        .axes(Map.of(Axis.LANDING, "landing.pull-request"))
                        .posture(Posture.STANDARD)
                        .baseBranch("main")
                        .integrations(Map.of("github", Integration.CLI))
                        .providers(Providers.none())
                        .updatedAt(Instant.EPOCH)
                        .updatedBy(new UpdatedBy(Channel.CLI, null))
                        .build()), UTF_8)));
    }

    private static PlanOverrides overridesWithProviders(Providers providers) {
        return PlanOverrides.builder()
                .revision(1)
                .roles(Map.of())
                .axes(Map.of())
                .integrations(Map.of())
                .providers(providers)
                .updatedAt(Instant.EPOCH)
                .updatedBy(new UpdatedBy(Channel.CLI, null))
                .build();
    }

    private static List<String> names(Collection<?> values) {
        return values.stream().map(String::valueOf).toList();
    }
}
