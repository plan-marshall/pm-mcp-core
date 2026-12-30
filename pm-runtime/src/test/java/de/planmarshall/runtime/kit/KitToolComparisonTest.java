/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import static de.planmarshall.runtime.kit.KitItemFixtures.id;
import static de.planmarshall.runtime.kit.KitItemFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.runtime.test.AuditSinkDoubles;

/**
 * The comparison of a registered server's tools (Kits § The Machine Registry; MCP Tools Specification, Only the
 * Checked Tools): a missing recorded tool or another description, schema or annotation refuses the server with
 * {@code tools_changed} and writes one audit record naming the tools; an added tool and a schema whose members stand in
 * another order write nothing.
 */
@EnableGeneratorController
@DisplayName("Kit server tool comparison")
class KitToolComparisonTest {

    @TempDir
    Path base;

    private KitIntakeFixture fixture;
    private final List<AuditEvent> events = new CopyOnWriteArrayList<>();
    private KitToolComparison comparison;
    private final String serverId = id("s");

    @BeforeEach
    void createFixture() {
        fixture = new KitIntakeFixture(base);
        comparison = new KitToolComparison(fixture.registry, AuditSinkDoubles.recording(events));
    }

    private KitItemRecord record(KitTool... tools) {
        var baseServer = KitItemFixtures.server(serverId, KitSourceKind.REMOTE);
        var server = baseServer.toBuilder().server(new KitServer(true, 5, null, List.of(tools))).build();
        return fixture.registry.add(server, 0L).registered().get(serverId);
    }

    private static JsonValue.JsonObject schema(String json) {
        return (JsonValue.JsonObject) JsonValue.parse(json.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("an unchanged list writes nothing")
    void unchanged() {
        var tool = KitItemFixtures.tool("navigate");
        var server = record(tool);
        var revision = fixture.registry.read().revision();

        var result = comparison.compare(server, List.of(tool));

        assertAll(
                () -> assertTrue(result.changedTools().isEmpty(), "no recorded tool is changed"),
                () -> assertFalse(result.refused(), "no refusal is written"),
                () -> assertEquals(revision, fixture.registry.read().revision(),
                        "the revision stays unchanged"),
                () -> assertTrue(events.isEmpty(), "no audit record is written"));
    }

    @Test
    @DisplayName("an added tool, a reordered schema and a numeric scale write nothing")
    void addedToolAndReorderedSchema() {
        var tool = KitItemFixtures.tool("navigate");
        var reordered = KitTool.builder().name(tool.name()).description(tool.description()).inputSchema(schema(
                "{\"properties\": {\"depth\": {\"maximum\": 3.0, \"type\": \"integer\"}}, \"type\": \"object\"}"))
                .build();
        var added = KitItemFixtures.tool("back");
        var server = record(tool);
        var revision = fixture.registry.read().revision();

        var result = comparison.compare(server, List.of(reordered, added));

        assertAll(
                () -> assertTrue(result.changedTools().isEmpty(), "the schema order is no change"),
                () -> assertFalse(result.refused(), "the added tool is no change"),
                () -> assertEquals(revision, fixture.registry.read().revision(),
                        "the revision stays unchanged"),
                () -> assertTrue(events.isEmpty(), "no audit record is written"));
    }

    @Test
    @DisplayName("a changed description refuses the server and names the tool in one audit record")
    void changedDescription() {
        var recorded = KitItemFixtures.tool("navigate");
        var offered = KitTool.builder().name("navigate").description(word()).inputSchema(recorded.inputSchema())
                .build();
        var server = record(recorded);

        var result = comparison.compare(server, List.of(offered));

        assertAll(
                () -> assertEquals(List.of("navigate"), result.changedTools(), "the changed tool is named"),
                () -> assertTrue(result.refused(), "the refusal is written"),
                () -> assertEquals(KitStatus.refused(KitToolComparison.TOOLS_CHANGED),
                        fixture.registry.read().registered().get(serverId).status(), "the server is refused"),
                () -> assertEquals(1, events.size(), "one audit record is written"),
                () -> assertEquals(List.of("navigate"), events.getFirst().details().get("tools"),
                        "the record names the tool"),
                () -> assertEquals(serverId, events.getFirst().details().get("item_id"),
                        "the record names the item"));
    }

    @Test
    @DisplayName("a changed input schema refuses the server")
    void changedInputSchema() {
        var recorded = KitItemFixtures.tool("navigate");
        var offered = KitTool.builder().name("navigate").description(recorded.description())
                .inputSchema(schema("{\"type\": \"object\", \"required\": [\"url\"]}")).build();
        var server = record(recorded);

        var result = comparison.compare(server, List.of(offered));

        assertAll(
                () -> assertEquals(List.of("navigate"), result.changedTools(), "the input schema is a change"),
                () -> assertTrue(result.refused(), "the refusal is written"),
                () -> assertEquals(KitStatus.refused(KitToolComparison.TOOLS_CHANGED),
                        fixture.registry.read().registered().get(serverId).status(), "the server is refused"),
                () -> assertEquals(1, events.size(), "one audit record is written"),
                () -> assertEquals(List.of("navigate"), events.getFirst().details().get("tools"),
                        "the record names the tool"));
    }

    @Test
    @DisplayName("a changed output schema refuses the server")
    void changedOutputSchema() {
        var base = KitItemFixtures.tool("navigate");
        var recorded = KitTool.builder().name("navigate").description(base.description()).inputSchema(base.inputSchema())
                .outputSchema(schema("{\"type\": \"string\"}")).build();
        var offered = KitTool.builder().name("navigate").description(base.description()).inputSchema(base.inputSchema())
                .outputSchema(schema("{\"type\": \"integer\"}")).build();
        var server = record(recorded);

        var result = comparison.compare(server, List.of(offered));

        assertAll(
                () -> assertEquals(List.of("navigate"), result.changedTools(), "the output schema is a change"),
                () -> assertTrue(result.refused(), "the refusal is written"),
                () -> assertEquals(KitStatus.refused(KitToolComparison.TOOLS_CHANGED),
                        fixture.registry.read().registered().get(serverId).status(), "the server is refused"),
                () -> assertEquals(1, events.size(), "one audit record is written"),
                () -> assertEquals(List.of("navigate"), events.getFirst().details().get("tools"),
                        "the record names the tool"));
    }

    @Test
    @DisplayName("a changed annotation refuses the server")
    void changedAnnotation() {
        var base = KitItemFixtures.tool("navigate");
        var recorded = KitTool.builder().name("navigate").description(base.description()).inputSchema(base.inputSchema())
                .annotations(schema("{\"readOnlyHint\": true}")).build();
        var offered = KitTool.builder().name("navigate").description(base.description()).inputSchema(base.inputSchema())
                .annotations(schema("{\"readOnlyHint\": false}")).build();
        var server = record(recorded);

        var result = comparison.compare(server, List.of(offered));

        assertAll(
                () -> assertEquals(List.of("navigate"), result.changedTools(), "the annotation is a change"),
                () -> assertTrue(result.refused(), "the refusal is written"),
                () -> assertEquals(KitStatus.refused(KitToolComparison.TOOLS_CHANGED),
                        fixture.registry.read().registered().get(serverId).status(), "the server is refused"),
                () -> assertEquals(1, events.size(), "one audit record is written"),
                () -> assertEquals(List.of("navigate"), events.getFirst().details().get("tools"),
                        "the record names the tool"));
    }

    @Test
    @DisplayName("a removed tool refuses the server")
    void removedTool() {
        var recorded = KitItemFixtures.tool("navigate");
        var server = record(recorded);

        var result = comparison.compare(server, List.of());

        assertAll(
                () -> assertEquals(List.of("navigate"), result.changedTools(), "the missing tool is a change"),
                () -> assertTrue(result.refused(), "the refusal is written"),
                () -> assertEquals(1, events.size(), "one audit record is written"));
    }

    @Test
    @DisplayName("a stale comparison does not refuse a readmitted server with another tool record")
    void staleComparisonDoesNotRefuseReadmittedEntry() {
        var base = KitItemFixtures.tool("navigate");
        var recorded = KitTool.builder().name("navigate").description(null).inputSchema(base.inputSchema()).build();
        var offered = KitTool.builder().name("navigate").description("").inputSchema(base.inputSchema()).build();
        var server = record(recorded);
        var readmitted = server.toBuilder().server(new KitServer(true, 5, null, List.of(offered))).build();
        var revision = fixture.registry.update(readmitted, fixture.registry.read().revision()).revision();

        var result = comparison.compare(server, List.of(offered));

        assertAll("The stale comparison",
                () -> assertEquals(List.of("navigate"), result.changedTools(), "the value difference is seen"),
                () -> assertFalse(result.refused(), "the readmitted entry is not refused"),
                () -> assertEquals(revision, fixture.registry.read().revision(), "the revision stays unchanged"),
                () -> assertEquals(KitStatus.active(), fixture.registry.read().registered().get(serverId).status(),
                        "the readmitted server stays active"));
    }

    @Test
    @DisplayName("a second comparison of a refused server writes nothing more")
    void secondComparisonWritesNothing() {
        var recorded = KitItemFixtures.tool("navigate");
        var changed = KitTool.builder().name("navigate").description(word()).inputSchema(recorded.inputSchema())
                .build();
        var server = record(recorded);
        comparison.compare(server, List.of(changed));
        var revision = fixture.registry.read().revision();

        var result = comparison.compare(server, List.of());

        assertAll(
                () -> assertFalse(result.refused(), "the already refused server is not written again"),
                () -> assertEquals(revision, fixture.registry.read().revision(),
                        "the revision stays unchanged"),
                () -> assertEquals(1, events.size(), "no second audit record is written"));
    }
}
