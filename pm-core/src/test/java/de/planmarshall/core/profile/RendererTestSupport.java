/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/**
 * The shared fixtures of the renderer tests (test helper): the template constants of the notation's contract, the shipped
 * profile loader, the outcome accessors and the vocabulary-only strip. It carries no test of its own.
 */
@UtilityClass
final class RendererTestSupport {

    // the template name a refusal and the log line carry; a fixture value, not a harness
    static final String TEMPLATE = "acme-skill";
    // a skill URI of the notation's contract, never resolved against a catalogue here
    static final String SKILL_URI = "skill://pm/domain/java/testing";
    static final String GUARDED = "Intro\n{{#technique:java-25}}\nUse Java 25.\n{{/technique}}\nOutro";

    /** @return the profile a shipped document validates to, bound as the release ships it */
    static LoadedProfile shipped(String harnessId) {
        var document = Optional.ofNullable(ShippedProfiles.read().shipped().get(harnessId))
                .orElseThrow(() -> new IllegalStateException("the release ships " + harnessId));
        return LoadedProfile.builder().harnessId(harnessId).kind(ProfileSetKind.SHIPPED)
                .document(JsonDocument.parse(document.document(), "profiles/" + harnessId + ".json"))
                .bytes(document.document()).state(LoadedProfile.State.VERIFIED).build();
    }

    static LoadedProfile loaded(ProfileFixtures.ProfileFixture fixture) {
        return LoadedProfile.builder().harnessId("acme-cli").kind(ProfileSetKind.SHIPPED).document(fixture.tree())
                .bytes(fixture.bytes()).state(LoadedProfile.State.VERIFIED).build();
    }

    static RenderOutcome.Rendered rendered(RenderOutcome outcome) {
        return assertInstanceOf(RenderOutcome.Rendered.class, outcome, "the template renders to bytes");
    }

    static RenderOutcome.RenderRefusal refusal(RenderOutcome outcome) {
        return assertInstanceOf(RenderOutcome.RenderRefusal.class, outcome, "the template does not render");
    }

    static String text(RenderOutcome outcome) {
        return new String(rendered(outcome).bytes(), UTF_8);
    }

    /** @return the template with every tool placeholder and the skill-load placeholder, between the literals */
    static String interleave(List<String> literals) {
        var template = new StringBuilder();
        var placeholders = placeholders();
        for (var index = 0; index < placeholders.size(); index++) {
            template.append(literals.get(index)).append(placeholders.get(index));
        }
        return template.append(literals.get(placeholders.size())).toString();
    }

    static List<String> placeholders() {
        var placeholders = new ArrayList<String>();
        for (var placeholder : ToolPlaceholder.values()) {
            placeholders.add("{{tool:" + placeholder.member() + "}}");
        }
        placeholders.add("{{skill_load:" + SKILL_URI + "}}");
        return placeholders;
    }

    static List<String> resolvedValues(LoadedProfile profile) {
        var tools = profile.document().member("tools").orElseThrow();
        var directive = profile.document().member("skill_loading")
                .flatMap(node -> node.member("load_directive_template"))
                .flatMap(JsonNode::text).orElseThrow();
        var values = new ArrayList<String>();
        for (var placeholder : ToolPlaceholder.values()) {
            values.add(tools.member(placeholder.member()).flatMap(JsonNode::text).orElseThrow());
        }
        values.add(directive.replace("{{uri}}", SKILL_URI));
        return values;
    }

    /** Removes every resolved span in place and returns the literals alone. */
    static String strip(String rendered, List<String> literals, List<String> values) {
        var result = new StringBuilder();
        var index = 0;
        for (var position = 0; position < literals.size(); position++) {
            var literal = literals.get(position);
            assertTrue(rendered.startsWith(literal, index), "the literal sits where the template put it");
            result.append(literal);
            index += literal.length();
            if (position < values.size()) {
                assertTrue(rendered.startsWith(values.get(position), index), "the resolved span follows its literal");
                index += values.get(position).length();
            }
        }
        assertEquals(rendered.length(), index, "the render ends after the last literal");
        return result.toString();
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("The JDK provides no SHA-256", e);
        }
    }
}
