/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import static org.easymock.EasyMock.createNiceMock;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PendingEntryRecord;
import de.planmarshall.core.store.PendingEntryRecord.Bootstrap;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.SourceManifest.Kind;
import de.planmarshall.core.store.SourceManifest.Source;
import de.planmarshall.core.store.SourceManifest.SourceFile;
import de.planmarshall.core.store.SourceManifest.Trust;
import de.planmarshall.core.store.SourceManifest.Verdict;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.chat.StartChat.Offer;
import de.planmarshall.workflow.primitive.StartSources;
import de.planmarshall.workflow.primitive.StartSources.StoreOutcome;
import de.planmarshall.workflow.task.TestLocks;

/**
 * The chat about a start's pending entry (PM-WF-24): when {@code start.sources} and {@code start-epic.sources} offer
 * it, and its one change, a description stored as a new source with the chat as its origin.
 */
@EnableGeneratorController
@DisplayName("The chat while starting")
class StartChatTest {

    private static final Instant NOW = Instant.ofEpochSecond(Generators.longs(1_900_000_000L, 2_000_000_000L).next());
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    // The role names are the contract: the planning roles of the two starts.
    private static final String REFINE = "refine";
    private static final String DECOMPOSE = "decompose";

    @TempDir
    Path base;

    private static ChatRouting.Route enabled(String role) {
        return new ChatRouting.Route.Enabled(role, ChatFixtures.effectiveRole(role), RoleForm.WARM);
    }

    private static PendingEntryRecord entry(PendingEntryRecord.Kind kind, PendingEntryRecord.@Nullable Recipe recipe) {
        // The bootstrap state is a state id of the start process and its facts and options are empty JSON objects.
        return PendingEntryRecord.builder()
                .entryId(new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()))).kind(kind)
                .createdAt(NOW).updatedAt(NOW)
                .bootstrap(Bootstrap.builder().state("start.sources").callStack(List.of()).facts("{}").options("{}")
                        .recipe(recipe).build())
                .build();
    }

    private static Source source(Kind kind, Trust trust, @Nullable Verdict verdict) {
        var id = "source_" + CoreGenerators.lowerCaseWords(3, 12).next();
        return Source.builder().sourceId(id).kind(kind).reference(Generators.letterStrings(5, 20).next())
                .origin("from-" + CoreGenerators.lowerCaseWords(3, 12).next()).trust(trust)
                // The digest is a fixture in the manifest's form: 64 hexadecimal digits.
                .files(List.of(new SourceFile(id + ".md", 1, "0".repeat(64)))).addedAt(NOW).verdict(verdict)
                .verdictReason(verdict == Verdict.ACCEPTED ? Generators.letterStrings(5, 20).next() : null).build();
    }

    private static SourceManifest manifest(Source... sources) {
        var manifest = SourceManifest.empty();
        for (var source : sources) {
            manifest = manifest.withSource(source);
        }
        return manifest;
    }

    static Stream<Arguments> kinds() {
        return Stream.of(PendingEntryRecord.Kind.values()).map(kind -> switch (kind) {
            case PLAN -> Arguments.of("start.sources", kind, REFINE);
            case EPIC -> Arguments.of("start-epic.sources", kind, DECOMPOSE);
        });
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("kinds")
    @DisplayName("offers the chat once a source is stored and every outside source is screened")
    void offeredOnceStoredAndScreened(String state, PendingEntryRecord.Kind kind, String role) {
        var entry = entry(kind, null);
        var sources = manifest(source(Kind.DESCRIPTION, Trust.TRUSTED, null),
                source(Kind.ISSUE, Trust.UNTRUSTED, Verdict.CLEAN));

        var offer = StartChat.offer(entry, sources, enabled(role));

        assertAll(
                () -> assertEquals(new Offer.Enabled(role, true), offer,
                        "the chat should be offered and marked untrusted"),
                () -> assertEquals(kind == PendingEntryRecord.Kind.EPIC ? "start_epic" : "start_plan",
                        StartChat.subject(entry).kind().wireName(), "the subject should be the entry's start"),
                () -> assertEquals(entry.entryId().value(), StartChat.subject(entry).id(),
                        "the subject should name the entry"));
    }

    @Test
    @DisplayName("is disabled with the state's guard while no source is stored or an outside source is unscreened")
    void disabledWhileNotStoredAndScreened() {
        var entry = entry(PendingEntryRecord.Kind.PLAN, null);
        var unscreened = manifest(source(Kind.DESCRIPTION, Trust.TRUSTED, null),
                source(Kind.PR, Trust.UNTRUSTED, Verdict.UNSCREENED));

        assertAll(
                () -> assertEquals(new Offer.Disabled(StartChat.SOURCES_NOT_STORED, StartChat.NOT_STORED_DETAIL),
                        StartChat.offer(entry, SourceManifest.empty(), enabled(REFINE)),
                        "an entry without a source should offer the chat disabled"),
                () -> assertEquals(new Offer.Disabled(StartChat.SOURCES_NOT_SCREENED, StartChat.NOT_SCREENED_DETAIL),
                        StartChat.offer(entry, unscreened, enabled(REFINE)),
                        "an unscreened outside source should disable the chat"));
    }

    @ParameterizedTest
    @EnumSource(Verdict.class)
    @DisplayName("an outside source and a derived lesson are readable once clean or accepted, never flagged or unscreened")
    void onlyACleanOrAcceptedSourceIsReadable(Verdict verdict) {
        var readable = verdict == Verdict.CLEAN || verdict == Verdict.ACCEPTED;
        var expected = readable ? new Offer.Enabled(REFINE, true)
                : new Offer.Disabled(StartChat.SOURCES_NOT_SCREENED, StartChat.NOT_SCREENED_DETAIL);
        var entry = entry(PendingEntryRecord.Kind.PLAN, null);

        assertAll(
                () -> assertEquals(expected, StartChat.offer(entry,
                                manifest(source(Kind.ISSUE, Trust.UNTRUSTED, verdict)), enabled(REFINE)),
                        "the issue's verdict should decide the offer"),
                () -> assertEquals(expected, StartChat.offer(entry,
                                manifest(source(Kind.LESSON, Trust.UNTRUSTED, verdict)), enabled(REFINE)),
                        "the derived lesson's verdict should decide it"));
    }

    @Test
    @DisplayName("a screened derived lesson and third-party documents stay marked untrusted")
    void screenedLessonStaysMarked() {
        var derived = manifest(source(Kind.LESSON, Trust.UNTRUSTED, Verdict.CLEAN));
        var thirdParty = manifest(source(Kind.DOCUMENTS, Trust.THIRD_PARTY, null));
        var trusted = manifest(source(Kind.DOCUMENTS, Trust.TRUSTED, null));
        var entry = entry(PendingEntryRecord.Kind.PLAN, null);

        assertAll(
                () -> assertEquals(new Offer.Enabled(REFINE, true), StartChat.offer(entry, derived, enabled(REFINE)),
                        "a derived lesson should offer the chat, untrusted"),
                () -> assertEquals(new Offer.Enabled(REFINE, true),
                        StartChat.offer(entry, thirdParty, enabled(REFINE)),
                        "documents written by others should mark the chat"),
                () -> assertEquals(new Offer.Enabled(REFINE, false), StartChat.offer(entry, trusted, enabled(REFINE)),
                        "the operator's own sources should not mark the chat"));
    }

    @ParameterizedTest
    @EnumSource(ChatRouting.DisabledReason.class)
    @DisplayName("is disabled with the routing's reason and detail while the planning role does not qualify")
    void disabledWithTheRoutingsReason(ChatRouting.DisabledReason reason) {
        var detail = Generators.letterStrings(5, 30).next();
        var route = new ChatRouting.Route.Disabled(reason, detail);
        var sources = manifest(source(Kind.DESCRIPTION, Trust.TRUSTED, null));

        var offer = StartChat.offer(entry(PendingEntryRecord.Kind.PLAN, null), sources, route);

        assertEquals(new Offer.Disabled(reason.wireName(), detail), offer,
                "the offer should carry the reason and its detail");
    }

    @Test
    @DisplayName("is never offered for an entry a recipe is bound to")
    void neverForARecipe() {
        // The recipe key and its parameters are fixture values of the recipe binding's form.
        var entry = entry(PendingEntryRecord.Kind.PLAN, new PendingEntryRecord.Recipe("fix-lint", "{}"));
        var sources = manifest(source(Kind.DESCRIPTION, Trust.TRUSTED, null));

        var offer = StartChat.offer(entry, sources, enabled(REFINE));

        assertInstanceOf(Offer.None.class, offer, "a recipe's entry should offer no chat");
    }

    @Test
    @DisplayName("the one change is a description, stored as a new source description-<n>.md with the chat's origin")
    void descriptionIsStoredAsANewSource() throws Exception {
        var workspace = JournalScope.workspace(base, "project-" + Generators.integers(1_000, 999_999).next());
        Files.createDirectories(workspace.journalFile().getParent());
        Files.createDirectories(workspace.resolve(PendingEntryStore.DIRECTORY));
        var entries = new PendingEntryStore(workspace);
        var locks = new TestLocks();
        AuditSink audit = createNiceMock(AuditSink.class);
        var entry = entry(PendingEntryRecord.Kind.PLAN, null);
        var first = Generators.letterStrings(10, 60).next();
        var rewrite = Generators.letterStrings(10, 60).next();
        var origin = CoreGenerators.chatOrigins().next();
        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var create = ScopeTransaction.open(lock, workspace, audit, CLOCK);
            entries.create(create, entry);
            create.commit();
            var own = ScopeTransaction.open(lock, workspace, audit, CLOCK);
            StartSources.storeDescription(own, entries, entry.entryId(), first, null, NOW);
            own.commit();
        }
        var carried = StartChat.carried(rewrite, origin);

        StoreOutcome outcome;
        try (var lock = locks.openTransaction()) {
            lock.acquire(workspace.lockKey());
            var store = ScopeTransaction.open(lock, workspace, audit, CLOCK);
            outcome = StartSources.storeDescription(store, entries, entry.entryId(), carried.text(),
                    carried.origin(), NOW);
            store.commit();
        }

        var stored = assertInstanceOf(StoreOutcome.Stored.class, outcome, "the description should be stored");
        var sourcesDirectory = entries.sourcesDirectory(entry.entryId());
        assertAll(
                // The file names are the contract of start.store-description.
                () -> assertEquals("description-2.md", stored.source().reference(),
                        "the rewrite should be a new source"),
                () -> assertEquals(rewrite, Files.readString(sourcesDirectory.resolve("description-2.md"),
                        StandardCharsets.UTF_8), "the new source should hold the accepted text"),
                () -> assertEquals(first, Files.readString(sourcesDirectory.resolve("description-1.md"),
                        StandardCharsets.UTF_8), "the stored description should not change"),
                () -> assertEquals(origin, stored.source().chatOrigin(), "the source should record the chat"),
                () -> assertEquals(2, entries.readSources(entry.entryId()).orElseThrow().sources().size(),
                        "the manifest should hold both descriptions"));
    }

    @Test
    @DisplayName("a blank or too long description is no change")
    void invalidDescriptionIsRefused() {
        var origin = CoreGenerators.chatOrigins().next();
        var tooLong = "x".repeat(StartChat.DESCRIPTION_MAX_LENGTH + 1);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> StartChat.carried(" ", origin),
                        "a blank description should be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> StartChat.carried(tooLong, origin),
                        "a too long description should be refused"),
                () -> assertEquals(StartChat.DESCRIPTION_MAX_LENGTH,
                        StartChat.carried("x".repeat(StartChat.DESCRIPTION_MAX_LENGTH), origin).text().length(),
                        "a description at the bound should be kept"));
    }
}
