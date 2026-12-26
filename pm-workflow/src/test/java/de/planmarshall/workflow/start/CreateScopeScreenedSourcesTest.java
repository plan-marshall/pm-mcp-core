/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.start;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.function.Consumer;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.EntryChatEndPort;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.SourceManifest.Verdict;
import de.planmarshall.core.store.SourceManifestCodec;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.workflow.primitive.StartGate;
import de.planmarshall.workflow.primitive.StartSources;
import de.planmarshall.workflow.start.CreateScopeSequence.Created;
import de.planmarshall.workflow.start.CreateScopeSequence.Refused;
import de.planmarshall.workflow.start.CreateScopeSequence.Request;

/**
 * What enters a plan is what was judged (Model Work § Screened Once Stored; PM-SEC-1): the sources the creation reads
 * under the lock of the entry pass the source rule of the start gate, whatever the re-check before it saw. The end of
 * the entry's chat runs between the two, so the entry changes there. The source ids, the verdicts and the reasons are
 * the contract's own words.
 */
@EnableGeneratorController
@DisplayName("Creation from sources that changed after the re-check")
class CreateScopeScreenedSourcesTest {

    private static final String LESSON_SOURCE = "lesson_1";

    @TempDir
    Path directory;

    private CreateScopeFixture fixture;
    private EntryId entryId;
    private String planId;
    private Request request;
    private ReportSink reports;

    @BeforeEach
    void createEntry() throws IOException {
        fixture = new CreateScopeFixture(directory);
        entryId = fixture.newEntry(null);
        planId = fixture.planId();
        request = fixture.request(entryId, fixture.status(planId, fixture.createdAt(),
                CreateScopeFixture.RUNNING_PHASE, null), null).build();
        reports = createMock(ReportSink.class);
    }

    private void store(ScopeTransaction write, Verdict verdict) {
        var content = Generators.letterStrings(20, 60).next().getBytes(UTF_8);
        var file = LESSON_SOURCE + "-" + Generators.integers(1, 999_999).next() + ".md";
        var manifest = fixture.entries.readSources(entryId).orElseThrow();
        fixture.entries.replaceSources(write, entryId, manifest.withSource(SourceManifest.Source.builder()
                .sourceId(LESSON_SOURCE).kind(SourceManifest.Kind.LESSON).reference("lesson").origin("lesson-store")
                .trust(SourceManifest.Trust.UNTRUSTED)
                .files(List.of(new SourceManifest.SourceFile(file, content.length, StoreDigest.of(content).sha256())))
                .addedAt(fixture.now).verdict(verdict)
                .verdictReason(verdict == Verdict.ACCEPTED ? "reviewed" : null).build()));
        write.create(PendingEntryStore.entryPath(entryId, PendingEntryStore.SOURCES + "/" + file), content);
    }

    private void inWorkspace(Consumer<ScopeTransaction> work) {
        try (var lock = fixture.locks.openTransaction()) {
            lock.acquire(fixture.workspace.lockKey());
            var write = ScopeTransaction.open(lock, fixture.workspace, fixture.audit, fixture.clock);
            work.accept(write);
            write.commit();
        }
    }

    /** Runs the creation while the entry changes after the re-check and before the first write. */
    private CreateScopeSequence.Outcome runWhile(Runnable change) {
        EntryChatEndPort between = createMock(EntryChatEndPort.class);
        expect(between.end(anyObject())).andAnswer(() -> {
            change.run();
            return new EntryChatEndPort.EndResult.Ended(0);
        }).once();
        replay(between);
        return new CreateScopeSequence(fixture.stores(CreateScopeFixture.refsIn(new HashMap<>()), reports, between))
                .run(request);
    }

    private void assertRefused(CreateScopeSequence.Outcome outcome, String reason) {
        assertAll("the refused creation",
                () -> assertEquals(new Refused(new StartGate.Refused(reason, null, LESSON_SOURCE)), outcome,
                        "the creation should be refused as at the gate"),
                () -> assertFalse(Files.exists(fixture.planDirectory(planId)), "no file of a plan should exist"),
                () -> assertTrue(fixture.entries.read(entryId).isPresent(), "the entry should stay"),
                () -> assertTrue(fixture.entries.readSources(entryId).orElseThrow().source(LESSON_SOURCE).isPresent(),
                        "the source should stay in the entry"));
        verify(reports);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"UNSCREENED, source_unscreened", "SUSPICIOUS, source_suspicious"})
    @DisplayName("a source stored in between refuses the creation, and nothing is written")
    void storedInBetween(Verdict verdict, String reason) {
        replay(reports);

        var outcome = runWhile(() -> inWorkspace(write -> store(write, verdict)));

        assertRefused(outcome, reason);
    }

    @Test
    @DisplayName("a judged source removed and added again in between refuses the creation")
    void replacedInBetween() {
        inWorkspace(write -> store(write, Verdict.CLEAN));
        replay(reports);

        var outcome = runWhile(() -> {
            inWorkspace(write -> StartSources.removeSource(write, fixture.entries, entryId, LESSON_SOURCE));
            inWorkspace(write -> store(write, Verdict.UNSCREENED));
        });

        assertRefused(outcome, "source_unscreened");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Verdict.class, names = {"CLEAN", "ACCEPTED"})
    @DisplayName("matched control: a source that is clean or accepted by then is carried into the plan")
    void judgedInBetween(Verdict verdict) {
        expect(reports.report(anyObject(), anyObject(), anyObject(), anyObject(), anyObject())).andReturn(null).once();
        replay(reports);

        var outcome = runWhile(() -> inWorkspace(write -> store(write, verdict)));

        var created = assertInstanceOf(Created.class, outcome, "the creation should be made");
        assertAll("the created plan",
                () -> assertEquals(2, created.moved().sources(), "both sources should be carried"),
                () -> assertTrue(Files.isRegularFile(fixture.planDirectory(planId).resolve("mcp/status.json")),
                        "the plan should be live"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"sources/sources.json", "grants.jsonl"})
    @DisplayName("a store of the entry edited outside the runtime while the plan takes it refuses the creation")
    void editedWhileThePlanTakesIt(String store) {
        inWorkspace(write -> store(write, Verdict.CLEAN));
        var edited = fixture.workspace.resolve(PendingEntryStore.entryPath(entryId, store));
        var content = store.endsWith(".json") ? SourceManifestCodec.write(fixture.entries.readSources(entryId)
                .orElseThrow().withVerdict(LESSON_SOURCE, Verdict.SUSPICIOUS, null)) : new byte[0];
        var writes = request.scopeWrites();
        // The caller's own writes are staged after the entry was verified and before its stores are taken
        request = fixture.request(entryId, fixture.status(planId, fixture.createdAt(),
                CreateScopeFixture.RUNNING_PHASE, null), null).scopeWrites(target -> {
                    writes.stage(target);
                    overwrite(edited, content);
                }).build();
        replay(reports);

        var refusal = assertThrows(IllegalStateException.class, () -> runWhile(() -> { }),
                "the creation should be refused");

        assertAll("the refused creation",
                () -> assertTrue(refusal.getMessage().contains("does not verify"), "the refusal should name the entry"),
                () -> assertFalse(Files.exists(fixture.planDirectory(planId).resolve("mcp/status.json")),
                        "no plan should be live"),
                () -> assertTrue(fixture.entries.read(entryId).isPresent(), "the entry should stay"),
                () -> assertArrayEquals(content, Files.readAllBytes(edited), "the edit should stay"));
        verify(reports);
    }

    private static void overwrite(Path file, byte[] content) {
        try {
            Files.write(file, content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
