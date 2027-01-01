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
import static de.planmarshall.runtime.kit.KitItemFixtures.tool;
import static de.planmarshall.runtime.kit.KitItemFixtures.word;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.isNull;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.kit.ItemLabels;
import de.planmarshall.core.kit.UpstreamToolName;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.runtime.credentials.CredentialAccount;
import de.planmarshall.runtime.credentials.SecretStoreException;
import de.planmarshall.runtime.kit.KitIntakePorts.Fetch;

/**
 * The intake of an MCP server (Kits § Intake, _Server intake_): the tool list is fetched through the connector with the
 * credential the operator stated, level 1 reads every tool, and the credential is stored only with the confirmed entry.
 */
@EnableGeneratorController
@DisplayName("Kit intake: an MCP server, its tool list and its credential")
class KitIntakeServerTest {

    private static final ItemLabels LABELS = new ItemLabels("general", Set.of(), Set.of("ui"), Set.of());

    private KitIntakeFixture fixture;
    private final String serverId = id("s");
    private final String location = KitItemFixtures.httpsUrl().toString();
    private final String secret = word() + word();
    private final String provides = "browser:" + word();

    @TempDir
    Path base;

    @BeforeEach
    void createFixture() {
        fixture = new KitIntakeFixture(base).screenerClean().labellerSilent();
    }

    private KitIntakeRequest request() {
        return KitIntakeRequest.builder().itemId(serverId).kind(KitItemKind.SERVER).origin(KitOrigin.MACHINE)
                .sourceKind(KitSourceKind.REMOTE).location(location).credential(secret).build();
    }

    private void offers(KitTool... tools) {
        expect(fixture.connector.tools(eq(KitSourceKind.REMOTE), eq(location), eq(secret)))
                .andReturn(new Fetch.Done<>(List.of(tools)));
    }

    private KitIntakeStep.Proposed proposed(KitIntakeStep step) {
        return assertInstanceOf(KitIntakeStep.Proposed.class, step, "the server should wait for confirmation");
    }

    private KitLevelOneReport refusedByLevelOne(KitIntakeStep step) {
        var refused = assertInstanceOf(KitIntakeStep.Refused.class, step, "the intake should end as refused");
        assertEquals(KitIntake.LEVEL_ONE_REFUSED, refused.reason(), "level 1 refuses the server");
        return refused.report();
    }

    @Test
    @DisplayName("a server's tools are fetched with the credential, which is stored only with the confirmation")
    void recordedWithCredential() {
        var navigate = tool("navigate");
        offers(navigate);
        // The account 'mcp-<server id>' is the contract of the upstream proxy's credential.
        fixture.secrets.put(CredentialAccount.global("mcp-" + serverId), secret);
        expectLastCall();
        var intake = fixture.start();

        var waiting = proposed(intake.add(request()));
        var listDigest = waiting.intake().digests().get(KitDigests.TOOL_LIST);
        var step = intake.confirm(waiting, fixture.confirmation(LABELS, provides));

        var item = assertInstanceOf(KitIntakeStep.Recorded.class, step, "the server is recorded").item();
        assertAll(
                () -> assertEquals(Set.of("navigate"), waiting.intake().parts().keySet(),
                        "every tool is screened"),
                () -> assertEquals(listDigest, item.source().pin(), "the tool list's digest is the pin"),
                () -> assertEquals(listDigest, item.sendsConfirmed(),
                        "the record holds the digest of the confirmed list"),
                () -> assertNull(item.licence(), "an item without a stated licence records none"),
                () -> assertEquals(List.of(navigate), item.server().tools(), "the fetched tools are recorded"),
                () -> assertTrue(item.server().authenticated(), "the server is recorded as authenticated"),
                () -> assertFalse(waiting.toString().contains(secret), "the wait never shows the credential"),
                () -> assertFalse(Files.exists(fixture.skillDirectory(serverId)), "a server has no files"));
        fixture.verifyPorts();
    }

    @Test
    @DisplayName("the confirmation shows the host and each parameter with its required mark")
    void confirmationShowsHostAndParameters() {
        var schema = "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{"
                + "\"depth\":{\"type\":\"integer\"},\"url\":{\"type\":\"string\"}},\"required\":[\"url\"]}";
        var navigate = KitTool.builder().name("navigate").description(word())
                .inputSchema((JsonValue.JsonObject) JsonValue.parse(schema.getBytes(UTF_8))).build();
        offers(navigate);
        var intake = fixture.start();

        var waiting = proposed(intake.add(request()));

        var sends = waiting.intake().callSends().orElseThrow();
        var tool = sends.tools().getFirst();
        assertAll(
                () -> assertEquals(URI.create(location).getHost(), sends.host(),
                        "the confirmation names the host of the URL"),
                () -> assertEquals("navigate", tool.tool(), "the tool is named by its fetched name"),
                () -> assertEquals(List.of(new KitCallSends.Parameter("depth", false),
                                new KitCallSends.Parameter("url", true)), tool.parameters(),
                        "each parameter is named with its required mark"));
        fixture.verifyPorts();
    }

    @Test
    @DisplayName("adding the server again with another list shows it anew and records the new digest")
    void anotherListShownAnewAndRecorded() {
        var first = tool("navigate");
        var second = KitTool.builder().name("search").description(word())
                .inputSchema((JsonValue.JsonObject) JsonValue.parse(
                        "{\"type\":\"object\",\"properties\":{\"query\":{\"type\":\"string\"}}}".getBytes(UTF_8)))
                .build();
        fixture.secrets.put(account(), secret);
        expectLastCall().times(2);
        expect(fixture.users.usersOf(serverId)).andReturn(List.of());
        expect(fixture.connector.tools(eq(KitSourceKind.REMOTE), eq(location), eq(secret)))
                .andReturn(new Fetch.Done<>(List.of(first)))
                .andReturn(new Fetch.Done<>(List.of(second)));
        var intake = fixture.start();

        var firstWaiting = proposed(intake.add(request()));
        var firstItem = assertInstanceOf(KitIntakeStep.Recorded.class,
                intake.confirm(firstWaiting, fixture.confirmation(LABELS, provides)), "the first server is recorded")
                .item();
        var againWaiting = proposed(intake.add(request()));
        var secondItem = assertInstanceOf(KitIntakeStep.Recorded.class,
                intake.confirm(againWaiting, fixture.confirmation(LABELS, provides)),
                "the added again server is recorded").item();

        assertAll(
                () -> assertEquals(List.of(second), againWaiting.intake().tools(),
                        "the confirmation shows the new list anew"),
                () -> assertEquals(firstWaiting.intake().digests().get(KitDigests.TOOL_LIST),
                        firstItem.sendsConfirmed(), "the first digest is recorded"),
                () -> assertEquals(againWaiting.intake().digests().get(KitDigests.TOOL_LIST),
                        secondItem.sendsConfirmed(), "the new digest is recorded"),
                () -> assertNotEquals(firstItem.sendsConfirmed(), secondItem.sendsConfirmed(), "the two lists have different digests"));
        fixture.verifyPorts();
    }

    @Test
    @DisplayName("a server with an id of one character is refused at the intake")
    void oneCharacterServerIdRefused() {
        var intake = fixture.start();

        var refused = assertInstanceOf(KitIntakeStep.Refused.class,
                intake.add(request().toBuilder().itemId("a").build()), "the one-character id is refused");

        assertEquals("item_invalid", refused.reason(), "the refusal names the id grammar");
    }

    @Test
    @DisplayName("a rejected server leaves no credential, no entry and no area behind")
    void rejectedStoresNoCredential() {
        offers(tool("navigate"));
        var intake = fixture.start();

        var step = intake.reject(proposed(intake.add(request())).intake());

        assertInstanceOf(KitIntakeStep.Rejected.class, step, "the intake ends as rejected");
        fixture.assertNothingWritten(serverId);
        fixture.verifyPorts();
    }

    @Test
    @DisplayName("a credential the store refuses takes the entry back (reason credential_store_locked)")
    void credentialStoreFails() {
        offers(tool("navigate"));
        fixture.secrets.put(CredentialAccount.global("mcp-" + serverId), secret);
        expectLastCall().andThrow(new SecretStoreException(SecretStoreException.Reason.LOCKED, word()));
        var intake = fixture.start();

        var step = proposed(intake.confirm(proposed(intake.add(request())),
                fixture.confirmation(LABELS, provides)));

        assertAll(
                () -> assertEquals(Optional.of("credential_store_locked"), step.refusalValue()
                        .map(KitIntakeStep.ConfirmationRefusal::reason), "the store's reason is passed on"),
                () -> assertTrue(fixture.registry.read().registered().isEmpty(),
                        "no entry stays without its credential"),
                () -> assertEquals(List.of(account()), fixture.deletedCredentials,
                        "no credential stays without its entry"));
    }

    private CredentialAccount account() {
        return CredentialAccount.global("mcp-" + serverId);
    }

    private KitItemRecord recordedAt(String destination, KitTool... tools) {
        var item = KitItemFixtures.server(serverId, KitSourceKind.REMOTE);
        var recorded = item.toBuilder().source(new KitSource(KitSourceKind.REMOTE, destination, null,
                item.source().pin(), null)).server(new KitServer(true, 7, 9, List.of(tools)))
                .build();
        fixture.registry.add(recorded, fixture.registry.read().revision());
        return recorded;
    }

    @Test
    @DisplayName("a failed credential of a server added again puts the stored one and the recorded entry back")
    void credentialRestored() {
        var recorded = recordedAt(location, tool(id("k")));
        expect(fixture.users.usersOf(serverId)).andReturn(List.of());
        var old = word();
        fixture.storedCredentials.put(account(), old);
        offers(tool(id("n")));
        fixture.secrets.put(account(), secret);
        expectLastCall().andThrow(new SecretStoreException(SecretStoreException.Reason.FAILED, word()));
        fixture.secrets.put(account(), old);
        expectLastCall();
        var intake = fixture.start();

        var step = proposed(intake.confirm(proposed(intake.add(request())),
                fixture.confirmation(recorded.labels(), recorded.provides())));

        assertAll(
                () -> assertEquals(Optional.of("credential_store_failed"), step.refusalValue()
                        .map(KitIntakeStep.ConfirmationRefusal::reason), "the store's reason is passed on"),
                () -> assertEquals(recorded, fixture.registry.read().registered().get(serverId),
                        "the recorded entry is back in place"));
        fixture.verifyPorts();
    }

    @Test
    @DisplayName("a take-back leaves an entry alone that another writer wrote after the commit, also an equal one")
    void anotherWritersEntryStays() {
        offers(tool(id("t")));
        fixture.secrets.put(account(), secret);
        expectLastCall().andAnswer(() -> {
            var registry = fixture.registry.read();
            // The other writer's entry is equal to this confirmation's: only the revision tells them apart.
            fixture.registry.update(registry.registered().get(serverId), registry.revision());
            throw new SecretStoreException(SecretStoreException.Reason.LOCKED, word());
        });
        var intake = fixture.start();

        var step = proposed(intake.confirm(proposed(intake.add(request())),
                fixture.confirmation(LABELS, provides)));

        assertAll(
                () -> assertEquals(Optional.of(KitIntakeRecorder.TAKE_BACK_FAILED), step.refusalValue()
                        .map(KitIntakeStep.ConfirmationRefusal::reason), "nothing was taken back"),
                () -> assertTrue(fixture.registry.read().registered().containsKey(serverId),
                        "the other writer's entry is untouched"),
                () -> assertTrue(fixture.deletedCredentials.isEmpty(), "the credential is left alone as well"));
    }

    @Test
    @DisplayName("a second, equal confirmation at a stale revision is refused and leaves the first one's entry")
    void equalConfirmationAtAStaleRevision() {
        var recorded = recordedAt(location, tool(id("k")));
        expect(fixture.users.usersOf(serverId)).andReturn(List.of());
        expect(fixture.connector.tools(eq(KitSourceKind.REMOTE), eq(location), isNull()))
                .andReturn(new Fetch.Done<>(List.of(tool(id("n")))));
        var intake = fixture.start();
        var waiting = proposed(intake.add(request().toBuilder().credential(null).build()));
        var confirmation = fixture.confirmation(recorded.labels(), recorded.provides());

        var first = assertInstanceOf(KitIntakeStep.Recorded.class, intake.confirm(waiting, confirmation),
                "the first confirmation is recorded");
        var second = proposed(intake.confirm(waiting, confirmation));

        assertAll(
                () -> assertEquals(Optional.of(KitIntakeRecorder.REVISION_CONFLICT), second.refusalValue()
                        .map(KitIntakeStep.ConfirmationRefusal::reason), "the stale revision is refused"),
                () -> assertEquals(first.item(), fixture.registry.read().registered().get(serverId),
                        "the first confirmation's entry stays"));
    }

    @ParameterizedTest(name = "with {0} later write(s) of another")
    @ValueSource(ints = {0, 1, 2})
    @DisplayName("a registry write that fails beside an equal entry of an earlier confirmation undoes nothing")
    void failedWriteBesideAnEqualEntry(int laterWrites) {
        var recorded = recordedAt(location, tool(id("k")));
        expect(fixture.users.usersOf(serverId)).andReturn(List.of());
        expect(fixture.connector.tools(eq(KitSourceKind.REMOTE), eq(location), isNull()))
                .andReturn(new Fetch.Done<>(List.of(tool(id("n")))));
        var intake = fixture.start();
        var waiting = proposed(intake.add(request().toBuilder().credential(null).build()));
        var confirmation = fixture.confirmation(recorded.labels(), recorded.provides());
        var first = assertInstanceOf(KitIntakeStep.Recorded.class, intake.confirm(waiting, confirmation),
                "the first confirmation is recorded");
        // Another writer moves the registry on, so its revision is no longer the one after the equal entry's write.
        for (var written = 0; written < laterWrites; written++) {
            fixture.registry.update(first.item(), fixture.registry.read().revision());
        }
        // The second write fails before it writes; the store raises the same exception after a replacement.
        fixture.nextStoreWriteFails = true;

        var second = proposed(intake.confirm(waiting, confirmation));

        assertAll(
                () -> assertEquals(Optional.of(KitIntakeRecorder.TAKE_BACK_FAILED), second.refusalValue()
                        .map(KitIntakeStep.ConfirmationRefusal::reason), "the unknown outcome is reported"),
                () -> assertEquals(first.item(), fixture.registry.read().registered().get(serverId),
                        "the first confirmation's entry stays"));
    }

    @Test
    @DisplayName("a write that replaced the registry and then failed is not undone after another writer's write")
    void replacedThenFailedThenAdvanced() {
        var recorded = recordedAt(location, tool(id("k")));
        expect(fixture.users.usersOf(serverId)).andReturn(List.of());
        expect(fixture.connector.tools(eq(KitSourceKind.REMOTE), eq(location), isNull()))
                .andReturn(new Fetch.Done<>(List.of(tool(id("n")))));
        var intake = fixture.start();
        var waiting = proposed(intake.add(request().toBuilder().credential(null).build()));
        // Under the fixed clock a confirmation of this case always writes this entry; the registry is then put back.
        var entry = assertInstanceOf(KitIntakeStep.Recorded.class, intake.confirm(waiting,
                fixture.confirmation(recorded.labels(), recorded.provides())), "the entry is recorded once").item();
        fixture.registry.update(recorded, fixture.registry.read().revision());
        // The store cannot be made to fail after its replacement, so the write is done for it: the entry is written,
        // another writer moves the registry on, and only then the confirmation's own write fails.
        fixture.nextStoreWriteFails = true;
        fixture.beforeStoreWriteFails = () -> {
            fixture.registry.update(entry, fixture.registry.read().revision());
            fixture.registry.update(entry, fixture.registry.read().revision());
        };

        var step = proposed(intake.confirm(waiting, fixture.confirmation(recorded.labels(), recorded.provides())));

        assertAll(
                () -> assertEquals(Optional.of(KitIntakeRecorder.TAKE_BACK_FAILED), step.refusalValue()
                        .map(KitIntakeStep.ConfirmationRefusal::reason), "the unknown outcome is reported"),
                () -> assertEquals(entry, fixture.registry.read().registered().get(serverId),
                        "the written entry is not undone"));
    }

    @Test
    @DisplayName("a registry that cannot be written ends the confirmation with nothing written (registry_unwritable)")
    void registryUnwritable() {
        offers(tool(id("t")));
        var intake = fixture.start();
        var waiting = proposed(intake.add(request()));
        fixture.nextStoreWriteFails = true;

        var step = proposed(intake.confirm(waiting, fixture.confirmation(LABELS, provides)));

        assertAll(
                () -> assertEquals(Optional.of(KitIntakeRecorder.REGISTRY_UNWRITABLE), step.refusalValue()
                        .map(KitIntakeStep.ConfirmationRefusal::reason), "the failed write is reported"),
                () -> assertTrue(fixture.registry.read().registered().isEmpty(), "no entry was written"));
        fixture.verifyPorts();
    }

    @Test
    @DisplayName("a take-back gives a shipped item the state it had before it was replaced: switched off")
    void shippedOverrideRestored() {
        var shippedId = id("sh");
        fixture.shipped.add(KitItemFixtures.shipped(shippedId, provides));
        fixture.registry.switchOff(shippedId, fixture.registry.read().revision());
        offers(tool(id("t")));
        fixture.secrets.put(account(), secret);
        expectLastCall().andThrow(new SecretStoreException(SecretStoreException.Reason.LOCKED, word()));
        var intake = fixture.start();

        var step = proposed(intake.confirm(proposed(intake.add(request())),
                fixture.confirmation(LABELS, provides).toBuilder().replaces(shippedId).build()));

        assertAll(
                () -> assertTrue(step.refusalValue().isPresent(), "the confirmation is refused by the store"),
                () -> assertTrue(fixture.registry.read().registered().isEmpty(), "the server is taken back"),
                () -> assertEquals(new ShippedOverride(shippedId, null),
                        fixture.registry.read().document().shipped().get(shippedId),
                        "the shipped item is switched off again"));
    }

    @Test
    @DisplayName("a server added again at another destination loses the credential of the old one")
    void anotherDestinationDropsTheCredential() {
        var kept = tool(id("k"));
        var recorded = recordedAt("https://" + word() + ".example/mcp", kept);
        fixture.storedCredentials.put(account(), word());
        expect(fixture.connector.tools(eq(KitSourceKind.REMOTE), eq(location), isNull()))
                .andReturn(new Fetch.Done<>(List.of(kept, tool(id("n")))));
        var intake = fixture.start();

        var step = intake.confirm(proposed(intake.add(request().toBuilder().credential(null).build())),
                fixture.confirmation(recorded.labels(), recorded.provides()));

        var item = assertInstanceOf(KitIntakeStep.Recorded.class, step, "the server is recorded again").item();
        assertAll(
                () -> assertFalse(item.server().authenticated(), "the new destination has no credential"),
                () -> assertEquals(List.of(account()), fixture.deletedCredentials,
                        "the old destination's credential is deleted"));
        fixture.verifyPorts();
    }

    @Test
    @DisplayName("a template server at its recorded pin that offers fewer tools is not 'pin_unchanged'")
    void templateOffersFewerTools() {
        var kept = tool(id("k"));
        var gone = tool(id("g"));
        var recorded = KitItemFixtures.server(serverId, KitSourceKind.TEMPLATE).toBuilder()
                .server(new KitServer(false, null, null, List.of(kept, gone))).build();
        fixture.registry.add(recorded, fixture.registry.read().revision());
        expect(fixture.users.usersOf(serverId)).andReturn(List.of());
        expect(fixture.connector.tools(eq(KitSourceKind.TEMPLATE), eq(recorded.source().location()), isNull()))
                .andReturn(new Fetch.Done<>(List.of(kept)));
        var intake = fixture.start();

        var waiting = proposed(intake.add(request().toBuilder().sourceKind(KitSourceKind.TEMPLATE)
                .location(recorded.source().location()).pin(recorded.source().pin()).credential(null).build()));

        assertEquals(List.of(gone.name()), waiting.intake().droppedTools(), "the dropped tool reaches the wait");
    }

    @Test
    @DisplayName("an entry that cannot be taken back is reported as such and stays recorded (take_back_failed)")
    void takeBackFails() {
        offers(tool(id("t")));
        fixture.secrets.put(CredentialAccount.global("mcp-" + serverId), secret);
        expectLastCall().andAnswer(() -> {
            // A project switches the server on between the commit and the failure, so its removal is refused.
            fixture.inUse.add(new KitItemUser(word(), null));
            throw new SecretStoreException(SecretStoreException.Reason.LOCKED, word());
        });
        var intake = fixture.start();

        var step = proposed(intake.confirm(proposed(intake.add(request())),
                fixture.confirmation(LABELS, provides)));

        assertAll(
                () -> assertEquals(Optional.of(KitIntakeRecorder.TAKE_BACK_FAILED), step.refusalValue()
                        .map(KitIntakeStep.ConfirmationRefusal::reason), "the failed take-back is reported"),
                () -> assertTrue(fixture.registry.read().registered().containsKey(serverId),
                        "the entry stays, as the report says"));
    }

    @Test
    @DisplayName("a fetch answers what it fetched, and nothing when it failed")
    void fetchValue() {
        var tools = List.of(tool(id("t")));

        assertAll(
                () -> assertEquals(Optional.of(tools), new Fetch.Done<>(tools).fetched(),
                        "a fetch that succeeded has its value"),
                () -> assertEquals(Optional.empty(), new Fetch.Failed<List<KitTool>>(word()).fetched(),
                        "a failed fetch has no value at all"));
    }

    @Test
    @DisplayName("a server that cannot be connected ends as source_unreachable")
    void unreachable() {
        var detail = word();
        expect(fixture.connector.tools(eq(KitSourceKind.REMOTE), eq(location), eq(secret)))
                .andReturn(new Fetch.Failed<>(detail));

        var step = fixture.start().add(request());

        assertEquals(new KitIntakeStep.Refused(KitIntake.SOURCE_UNREACHABLE, detail,
                new KitLevelOneReport(List.of())), step, "a failed connection is unreachable");
        fixture.assertNothingWritten(serverId);
    }

    @Test
    @DisplayName("two tools that map to one pm_up_<server_id>_<tool> name are refused (tool_name_collision)")
    void upstreamNameCollision() {
        // 'read.page' and 'read-page' both map to 'read_page': the mapping replaces every character outside [a-z0-9_].
        offers(tool("read.page"), tool("read-page"));

        var report = refusedByLevelOne(fixture.start().add(request()));

        assertAll(
                () -> assertEquals("pm_up_" + serverId + "_read_page",
                        UpstreamToolName.of(serverId, "read.page"), "the name is mapped as specified"),
                () -> assertEquals(List.of("tool_name_collision"), report.findings().stream()
                        .map(KitLevelOneReport.Finding::reason).toList(), "the collision is the one finding"),
                () -> assertEquals(Set.of("read-page"), report.files(), "the second tool is named"),
                () -> fixture.assertNothingWritten(serverId));
    }

    @Test
    @DisplayName("level 1 reads each tool's name, description and schema against the bounds of a tool")
    void toolBounds() {
        var schema = tool("a").inputSchema();
        var longName = KitTool.builder().name("t" + "x".repeat(60)).description(word()).inputSchema(schema)
                .build();
        // The tool names below are fixed, so that each finding can be told by its tool.
        var longText = KitTool.builder().name("long").description("x".repeat(257)).inputSchema(schema).build();
        var html = KitTool.builder().name("html").description("<script>" + word() + "</script>")
                .inputSchema(schema).build();
        var lines = KitTool.builder().name("lines").description(word() + "\n" + word()).inputSchema(schema)
                .build();
        var bare = KitTool.builder().name("bare").description(null).inputSchema(schema).build();
        var spaced = KitTool.builder().name("two words").description(word()).inputSchema(schema).build();
        var narrow = new KitLevelOne(fixture.rules, new KitIntakePorts.ToolBounds(256, 8));

        var report = new KitLevelOne(fixture.rules, new KitIntakePorts.ToolBounds(256, 2048))
                .checkTools(serverId, List.of(longName, longText, html, lines, bare, spaced)).report();
        var schemaReport = narrow.checkTools(serverId, List.of(bare)).report();

        assertAll(
                () -> assertEquals(Set.of(longName.name(), "long", "html", "lines", "two words"), report.files(),
                        "each tool outside its bounds is named"),
                () -> assertEquals(Set.of("upstream_name_length", "tool_name", "description_length",
                        "description_single_line", "html_block"), Set.copyOf(report.findings().stream()
                        .map(KitLevelOneReport.Finding::rule).toList()), "each rule is named once"),
                () -> assertEquals(List.of("schema_length"), schemaReport.findings().stream()
                        .map(KitLevelOneReport.Finding::rule).toList(), "a schema above its bound is refused"));
    }

    @Test
    @DisplayName("'kit update' of a server screens its changed tools; another kind of source is refused unfetched")
    void updateOfAServer() {
        var kept = tool(id("k"));
        var changed = tool(id("c"));
        var recorded = KitItemFixtures.server(serverId, KitSourceKind.REMOTE).toBuilder()
                .server(new KitServer(false, null, null, List.of(kept, changed))).build();
        fixture.registry.add(recorded, fixture.registry.read().revision());
        var offered = KitTool.builder().name(changed.name()).description(word()).inputSchema(changed.inputSchema())
                .build();
        expect(fixture.connector.tools(eq(KitSourceKind.REMOTE), eq(recorded.source().location()), isNull()))
                .andReturn(new Fetch.Done<>(List.of(kept, offered)));
        var intake = fixture.start();
        var request = request().toBuilder().location(recorded.source().location()).credential(null).build();

        var waiting = proposed(intake.update(request));
        var otherKind = intake.update(request.toBuilder().sourceKind(KitSourceKind.TEMPLATE).pin(
                KitItemFixtures.digest()).location(word() + "@1.2.3").build());

        assertAll(
                () -> assertEquals(Set.of(changed.name()), fixture.screened.getFirst().parts().keySet(),
                        "only the changed tool is screened"),
                () -> assertTrue(waiting.intake().droppedTools().isEmpty(), "no tool is dropped by it"),
                () -> assertEquals("source_invalid", assertInstanceOf(KitIntakeStep.Refused.class, otherKind,
                        "another kind of source is refused").reason(), "an update keeps the source's kind"));
        fixture.verifyPorts();
    }

    @Test
    @DisplayName("adding a registered server again drops the tools it no longer offers and names tools and scopes")
    void reAddDropsTools() {
        var kept = tool(id("k"));
        var added = tool(id("a"));
        var gone = tool(id("g"));
        var recorded = KitItemFixtures.server(serverId, KitSourceKind.REMOTE).toBuilder()
                .server(new KitServer(true, 7, 9, List.of(kept, gone))).build();
        fixture.registry.add(recorded, fixture.registry.read().revision());
        var stored = word();
        fixture.storedCredentials.put(account(), stored);
        var user = new KitItemUser(word(), null);
        expect(fixture.users.usersOf(serverId)).andReturn(List.of(user));
        // The tools are fetched with the stored credential, as the proxy will call them.
        expect(fixture.connector.tools(eq(KitSourceKind.REMOTE), eq(recorded.source().location()), eq(stored)))
                .andReturn(new Fetch.Done<>(List.of(kept, added)));
        var intake = fixture.start();

        var waiting = proposed(intake.add(request().toBuilder().location(recorded.source().location())
                .credential(null).build()));
        var step = intake.confirm(waiting, fixture.confirmation(recorded.labels(), recorded.provides()));

        var item = assertInstanceOf(KitIntakeStep.Recorded.class, step, "the server is recorded again").item();
        assertAll(
                () -> assertEquals(List.of(gone.name()), waiting.intake().droppedTools(),
                        "the dropped tool is named"),
                () -> assertEquals(new KitServer(true, 7, 9, List.of(kept, added)), item.server(),
                        "timeouts and the stored credential stay"),
                () -> assertEquals(List.of(user), waiting.intake().droppedFrom(), "the scope that loses it too"),
                () -> assertEquals(Set.of(added.name()), fixture.screened.getFirst().parts().keySet(),
                        "only the new tool is screened"),
                () -> assertEquals(List.of(kept, added), item.server().tools(), "the dropped tool is gone"),
                () -> assertEquals(item, fixture.registry.read().registered().get(serverId),
                        "the registry holds the new tool list"));
        fixture.verifyPorts();
    }
}
