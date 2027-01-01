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
import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.log.CoreLogMessages.WARN;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.runtime.test.AuditSinkDoubles;

/**
 * The comparison of a registered server's tools (Kits § The Machine Registry; MCP Tools Specification, Only the
 * Checked Tools): a missing recorded tool or another description, schema or annotation refuses the server with
 * {@code tools_changed} and writes one audit record naming the tools; an added tool and a schema whose members stand in
 * another order write nothing.
 */
@EnableTestLogger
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
        comparison = new KitToolComparison(fixture.registry, AuditSinkDoubles.recording(events), fixture.clock);
    }

    private KitItemRecord registeredServer(KitTool... tools) {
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
        var server = registeredServer(tool);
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
        var server = registeredServer(tool);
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
        var server = registeredServer(recorded);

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
        var server = registeredServer(recorded);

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
        var template = KitItemFixtures.tool("navigate");
        var recorded = KitTool.builder().name("navigate").description(template.description())
                .inputSchema(template.inputSchema()).outputSchema(schema("{\"type\": \"string\"}")).build();
        var offered = KitTool.builder().name("navigate").description(template.description())
                .inputSchema(template.inputSchema()).outputSchema(schema("{\"type\": \"integer\"}")).build();
        var server = registeredServer(recorded);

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
        var template = KitItemFixtures.tool("navigate");
        var recorded = KitTool.builder().name("navigate").description(template.description())
                .inputSchema(template.inputSchema()).annotations(schema("{\"readOnlyHint\": true}")).build();
        var offered = KitTool.builder().name("navigate").description(template.description())
                .inputSchema(template.inputSchema()).annotations(schema("{\"readOnlyHint\": false}")).build();
        var server = registeredServer(recorded);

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
        var server = registeredServer(recorded);

        var result = comparison.compare(server, List.of());

        assertAll(
                () -> assertEquals(List.of("navigate"), result.changedTools(), "the missing tool is a change"),
                () -> assertTrue(result.refused(), "the refusal is written"),
                () -> assertEquals(1, events.size(), "one audit record is written"));
    }

    @Test
    @DisplayName("a stale comparison does not refuse a readmitted server with another tool record")
    void staleComparisonDoesNotRefuseReadmittedEntry() {
        var template = KitItemFixtures.tool("navigate");
        var recorded = KitTool.builder().name("navigate").description(null)
                .inputSchema(template.inputSchema()).build();
        var offered = KitTool.builder().name("navigate").description("")
                .inputSchema(template.inputSchema()).build();
        var server = registeredServer(recorded);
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
    @DisplayName("a recorded tool offered twice after a changed one refuses the server")
    void duplicateOfferedToolChangedFirstIsChanged() {
        var recorded = KitItemFixtures.tool("navigate");
        var changed = KitTool.builder().name("navigate").description(word()).inputSchema(recorded.inputSchema())
                .build();
        var server = registeredServer(recorded);

        var result = comparison.compare(server, List.of(changed, recorded));

        assertAll("The duplicate offered tool",
                () -> assertEquals(List.of("navigate"), result.changedTools(), "the duplicate changed tool is named"),
                () -> assertTrue(result.refused(), "the duplicate refuses the server"),
                () -> assertEquals(1, events.size(), "one audit record is written"));
    }

    @Test
    @DisplayName("a recorded tool offered twice before a changed one refuses the server")
    void duplicateOfferedToolRecordedFirstIsChanged() {
        var recorded = KitItemFixtures.tool("navigate");
        var changed = KitTool.builder().name("navigate").description(word()).inputSchema(recorded.inputSchema())
                .build();
        var server = registeredServer(recorded);

        var result = comparison.compare(server, List.of(recorded, changed));

        assertAll("The duplicate offered tool in recorded order",
                () -> assertEquals(List.of("navigate"), result.changedTools(), "the duplicate changed tool is named"),
                () -> assertTrue(result.refused(), "the duplicate refuses the server"),
                () -> assertEquals(1, events.size(), "one audit record is written"));
    }

    @Test
    @DisplayName("a stale comparison does not refuse a readmitted server with another source")
    void staleComparisonDoesNotRefuseReadmittedSource() {
        var recorded = KitItemFixtures.tool("navigate");
        var changed = KitTool.builder().name("navigate").description(word()).inputSchema(recorded.inputSchema())
                .build();
        var server = registeredServer(recorded);
        var otherSource = KitItemFixtures.source(KitSourceKind.REMOTE, server.digests());
        var readmitted = server.toBuilder().source(otherSource).build();
        fixture.registry.update(readmitted, fixture.registry.read().revision());

        var result = comparison.compare(server, List.of(changed));

        assertAll("The stale source comparison",
                () -> assertEquals(List.of("navigate"), result.changedTools(), "the value difference is seen"),
                () -> assertFalse(result.refused(), "the readmitted source is not refused"),
                () -> assertEquals(KitStatus.active(), fixture.registry.read().registered().get(serverId).status(),
                        "the readmitted server stays active"),
                () -> assertTrue(events.isEmpty(), "no audit record is written for the stale source"));
    }

    @Test
    @DisplayName("a refusal committed behind an uncommitted intent delivers only its own record")
    void committedRefusalBehindStaleIntentDeliversOneRecord() throws Exception {
        var recorded = KitItemFixtures.tool("navigate");
        registeredServer(recorded);
        var staleId = "018f0000-0000-7000-8000-000000000001";
        var freshId = "018f0000-0000-7000-8000-000000000002";
        var intent = fixture.registry.auditIntentFile();
        var prepared = intent.resolveSibling(intent.getFileName() + ".prepared");
        Files.writeString(prepared, "{\"format_version\":1,\"owed_events\":[{\"event\":\"kit_tools_changed\","
                + "\"category\":\"security\",\"outcome\":\"refused\",\"details\":{\"item_id\":\"" + serverId
                + "\",\"tools\":[\"navigate\"],\"transaction_id\":\"" + staleId + "\"}}]}");
        var fresh = AuditEvent.kitToolsChanged(serverId, List.of("navigate"), freshId);

        var written = fixture.registry.refuse(serverId, KitToolComparison.TOOLS_CHANGED, entry -> true, fresh);
        var delivered = fixture.registry.deliverOwedAudit(AuditSinkDoubles.recording(events));

        assertAll("The committed refusal behind a stale intent",
                () -> assertTrue(written, "the refusal is written"),
                () -> assertEquals(1, delivered.size(), "one record is handed over"),
                () -> assertEquals(freshId, delivered.getFirst().details().get(AuditEvent.DETAIL_TRANSACTION_ID),
                        "the uncommitted intent was dropped before the refusal"),
                () -> assertEquals(1, events.size(), "the sink receives only the committed record"),
                () -> assertFalse(Files.exists(intent), "the intent is closed"),
                () -> assertFalse(Files.exists(prepared), "the prepared intent is closed"));
    }

    @Test
    @DisplayName("an owed record of an unwritten refusal is dropped before the next comparison delivers")
    void staleOwedRecordIsReconciled() throws Exception {
        var recorded = KitItemFixtures.tool("navigate");
        var changed = KitTool.builder().name("navigate").description(word()).inputSchema(recorded.inputSchema())
                .build();
        var server = registeredServer(recorded);
        var staleId = "018f0000-0000-7000-8000-000000000001";
        var intent = fixture.registry.auditIntentFile();
        var prepared = intent.resolveSibling(intent.getFileName() + ".prepared");
        Files.writeString(prepared, "{\"format_version\":1,\"owed_events\":[{\"event\":\"kit_tools_changed\","
                + "\"category\":\"security\",\"outcome\":\"refused\",\"details\":{\"item_id\":\"" + serverId
                + "\",\"tools\":[\"navigate\"],\"transaction_id\":\"" + staleId + "\"}}]}");

        var result = comparison.compare(server, List.of(changed));

        assertAll("The reconciled intent",
                () -> assertTrue(result.refused(), "the refusal is written"),
                () -> assertEquals(1, events.size(), "one record is delivered"),
                () -> assertNotEquals(staleId, events.getFirst().details().get(AuditEvent.DETAIL_TRANSACTION_ID),
                        "the stale record is dropped before delivery"),
                () -> assertFalse(Files.exists(intent), "the intent is closed"),
                () -> assertFalse(Files.exists(prepared), "the prepared intent is closed"));
    }

    @Test
    @DisplayName("a committed refusal intent is delivered after the item is readmitted")
    void committedIntentSurvivesReadmission() {
        var recorded = KitItemFixtures.tool("navigate");
        var changed = KitTool.builder().name("navigate").description(word()).inputSchema(recorded.inputSchema())
                .build();
        var server = registeredServer(recorded);
        var refusing = AuditSinkDoubles.refusing(newCapture());
        new KitToolComparison(fixture.registry, refusing, fixture.clock).compare(server, List.of(changed));
        var refused = fixture.registry.read().registered().get(serverId);
        var active = refused.toBuilder().status(KitStatus.active()).build();
        fixture.registry.update(active, fixture.registry.read().revision());

        var delivered = fixture.registry.deliverOwedAudit(AuditSinkDoubles.recording(events));

        assertAll("The committed intent after readmission",
                () -> assertEquals(1, delivered.size(), "one record is handed over after readmission"),
                () -> assertEquals(1, events.size(), "the sink receives the committed record"),
                () -> assertEquals("kit_tools_changed", events.getFirst().event(), "the record is kit_tools_changed"),
                () -> assertEquals(KitStatus.active(), fixture.registry.read().registered().get(serverId).status(),
                        "the readmitted server stays active"),
                () -> assertFalse(Files.exists(fixture.registry.auditIntentFile()), "the intent is closed"));
    }

    @Test
    @DisplayName("a prepared intent of a committed refusal is promoted before a readmission changes the entry")
    void preparedIntentIsPromotedBeforeReadmission() throws Exception {
        var recorded = KitItemFixtures.tool("navigate");
        registeredServer(recorded);
        fixture.registry.refuse(serverId, KitToolComparison.TOOLS_CHANGED, entry -> true);
        var refused = fixture.registry.read().registered().get(serverId);
        var staleId = "018f0000-0000-7000-8000-000000000001";
        var intent = fixture.registry.auditIntentFile();
        var prepared = intent.resolveSibling(intent.getFileName() + ".prepared");
        Files.writeString(prepared, "{\"format_version\":1,\"owed_events\":[{\"event\":\"kit_tools_changed\","
                + "\"category\":\"security\",\"outcome\":\"refused\",\"details\":{\"item_id\":\"" + serverId
                + "\",\"tools\":[\"navigate\"],\"transaction_id\":\"" + staleId + "\"}}]}");
        var active = refused.toBuilder().status(KitStatus.active()).build();

        fixture.registry.update(active, fixture.registry.read().revision());
        var delivered = fixture.registry.deliverOwedAudit(AuditSinkDoubles.recording(events));

        assertAll("The prepared intent before readmission",
                () -> assertFalse(Files.exists(prepared), "the prepared intent is promoted"),
                () -> assertEquals(1, delivered.size(), "one committed record is handed over"),
                () -> assertEquals(staleId, delivered.getFirst().details().get(AuditEvent.DETAIL_TRANSACTION_ID),
                        "the prepared record was preserved"),
                () -> assertEquals(KitStatus.active(), fixture.registry.read().registered().get(serverId).status(),
                        "the readmitted server is active"),
                () -> assertFalse(Files.exists(intent), "the intent is closed"));
    }

    @Test
    @DisplayName("a prepared record survives a failed promotion before a second refusal writes its record")
    void preparedRecordSurvivesFailedPromotionForTwoRefusals() throws Exception {
        var firstId = id("s");
        var secondId = id("t");
        fixture.registry.add(KitItemFixtures.server(firstId, KitSourceKind.REMOTE), fixture.registry.read().revision());
        fixture.registry.add(KitItemFixtures.server(secondId, KitSourceKind.REMOTE),
                fixture.registry.read().revision());
        fixture.registry.refuse(firstId, KitToolComparison.TOOLS_CHANGED, entry -> true);
        var firstEventId = "018f0000-0000-7000-8000-000000000011";
        var secondEventId = "018f0000-0000-7000-8000-000000000012";
        var intent = fixture.registry.auditIntentFile();
        var prepared = intent.resolveSibling(intent.getFileName() + ".prepared");
        Files.writeString(prepared, "{\"format_version\":1,\"owed_events\":[{\"event\":\"kit_tools_changed\","
                + "\"category\":\"security\",\"outcome\":\"refused\",\"details\":{\"item_id\":\"" + firstId
                + "\",\"tools\":[\"navigate\"],\"transaction_id\":\"" + firstEventId + "\"}}]}");
        Files.createDirectories(intent);
        Files.writeString(intent.resolve("blocker"), "blocks the promotion");
        var secondEvent = AuditEvent.kitToolsChanged(secondId, List.of("navigate"), secondEventId);

        var failure = assertThrows(UncheckedIOException.class,
                () -> fixture.registry.refuse(secondId, KitToolComparison.TOOLS_CHANGED, entry -> true, secondEvent),
                "the failed promotion is reported");
        assertAll("The failed promotion",
                () -> assertTrue(Files.exists(prepared), "the prepared record survives the failed promotion"),
                () -> assertEquals(KitStatus.active(), fixture.registry.read().registered().get(secondId).status(),
                        "the second server stays active before the retry"),
                () -> assertNotNull(failure.getMessage(), "the failure carries its message"));

        KitIntakeRecorder.delete(intent);
        var written = fixture.registry.refuse(secondId, KitToolComparison.TOOLS_CHANGED, entry -> true, secondEvent);
        var delivered = fixture.registry.deliverOwedAudit(AuditSinkDoubles.recording(events));

        assertAll("The retried refusal",
                () -> assertTrue(written, "the second refusal is written on the retry"),
                () -> assertEquals(2, delivered.size(), "both committed records are handed over"),
                () -> assertEquals(2, events.size(), "both committed records are delivered"),
                () -> assertTrue(events.stream().map(event -> event.details().get(AuditEvent.DETAIL_ITEM_ID))
                        .toList().containsAll(List.of(firstId, secondId)), "both servers are named in the records"),
                () -> assertTrue(events.stream().map(event -> event.details().get(AuditEvent.DETAIL_TRANSACTION_ID))
                        .toList().containsAll(List.of(firstEventId, secondEventId)), "both records are preserved"),
                () -> assertFalse(Files.exists(prepared), "the prepared intent is closed"),
                () -> assertFalse(Files.exists(intent), "the committed intent is closed"));
    }

    @Test
    @DisplayName("a refused audit append keeps the record owed and the next comparison delivers it once")
    void failedAppendIsDeliveredOnNextComparison() {
        var recorded = KitItemFixtures.tool("navigate");
        var changed = KitTool.builder().name("navigate").description(word()).inputSchema(recorded.inputSchema())
                .build();
        var server = registeredServer(recorded);
        var refusing = AuditSinkDoubles.refusing(newCapture());
        var first = new KitToolComparison(fixture.registry, refusing, fixture.clock).compare(server, List.of(changed));

        assertAll("The refused append",
                () -> assertTrue(first.refused(), "the server is refused"),
                () -> assertTrue(Files.exists(fixture.registry.auditIntentFile()), "the record stays owed"),
                () -> assertTrue(events.isEmpty(), "nothing was appended"),
                () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                        WARN.AUDIT_RECORD_DEFERRED.resolveIdentifierString()));

        var delivered = comparison.compare(server, List.of());

        assertAll("The next comparison",
                () -> assertTrue(delivered.changed(), "the missing tool is still seen"),
                () -> assertFalse(delivered.refused(), "the refused entry is not written again"),
                () -> assertFalse(Files.exists(fixture.registry.auditIntentFile()), "the intent is closed"),
                () -> assertEquals(1, events.size(), "the record is delivered once"),
                () -> assertEquals("kit_tools_changed", events.getFirst().event(),
                        "the delivered record is kit_tools_changed"),
                () -> assertTrue(events.getFirst().details().containsKey(AuditEvent.DETAIL_TRANSACTION_ID),
                        "the record carries its transaction id"));

        comparison.compare(server, List.of());

        assertEquals(1, events.size(), "a further comparison delivers no second record");
    }

    @Test
    @DisplayName("a second comparison of a refused server writes nothing more")
    void secondComparisonWritesNothing() {
        var recorded = KitItemFixtures.tool("navigate");
        var changed = KitTool.builder().name("navigate").description(word()).inputSchema(recorded.inputSchema())
                .build();
        var server = registeredServer(recorded);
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
