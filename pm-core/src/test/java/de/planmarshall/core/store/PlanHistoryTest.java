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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.PlanHistoryLine.Event;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The plan's history (Store Schemas § The Plan's History): an append-only log of the states entered and left, the
 * sub-workflows called and returned and the instance versions taking force, written in the transaction of the
 * transition it records, covered by the plan's digest sidecar, never rewritten. The phase name and the event wire
 * names are contracts; plan ids, nodes, outcomes and instants are generated.
 */
@EnableGeneratorController
@DisplayName("PlanHistory")
class PlanHistoryTest {

    private static final String PROJECT = "pm-mcp-core";

    // Phase wire name of the workflow DSL.
    private static final String PHASE = "phase-5-execute";

    @TempDir
    Path base;

    private Instant t0;

    private String node;

    private String outcome;

    private JournalScope scope;

    private PlanHistory history;

    /** A lock transaction that holds every key: the test is the only writer of its scope. */
    private static final class HoldingEverything implements LockTransaction {

        @Override
        public void acquire(LockKey key) {
            // every key is held already
        }

        @Override
        public boolean holds(LockKey key) {
            return true;
        }

        @Override
        public void close() {
            // nothing to release
        }
    }

    @BeforeEach
    void createScope() throws IOException {
        t0 = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        node = CoreGenerators.lowerCaseWords(3, 12).next() + "." + CoreGenerators.lowerCaseWords(3, 12).next();
        outcome = CoreGenerators.lowerCaseWords(3, 12).next();
        scope = JournalScope.plan(base, PROJECT, "plan-" + CoreGenerators.lowerCaseWords(3, 12).next());
        Files.createDirectories(scope.journalFile().getParent());
        history = new PlanHistory(scope);
    }

    /** Runs in one transaction of the plan and commits it. */
    private void committed(Consumer<ScopeTransaction> writing) {
        try (var lock = new HoldingEverything()) {
            var transaction = ScopeTransaction.open(lock, scope, event -> {
                // no audit record is owed
            }, Clock.fixed(t0, ZoneOffset.UTC));
            writing.accept(transaction);
            transaction.commit();
        }
    }

    private PlanHistoryLine entered(long seq, String stateNode, String phase, String lineOutcome) {
        return PlanHistoryLine.of(seq, Event.ENTERED, stateNode, List.of(), phase, lineOutcome, 1, t0.plusSeconds(seq));
    }

    private PlanHistoryLine left(long seq, String stateNode, String lineOutcome) {
        return PlanHistoryLine.of(seq, Event.LEFT, stateNode, List.of(PHASE), PHASE, lineOutcome, 1,
                t0.plusSeconds(seq));
    }

    @Test
    @DisplayName("the lines of one transition are one append target, covered by the digest sidecar")
    void writtenInOneTransaction() {
        committed(transaction -> history.append(transaction, List.of(entered(1, node, PHASE, null),
                left(2, node, outcome))));

        var lines = history.read().records();
        var sidecar = DigestSidecar.load(scope.sidecarFile());
        assertAll(
                () -> assertEquals(2, lines.size(), "both lines of the transition should be read"),
                () -> assertEquals(List.of(1L, 2L), lines.stream().map(PlanHistoryLine::seq).toList(),
                        "the lines should keep their sequence"),
                () -> assertEquals(Event.LEFT, lines.getLast().event(), "the last line should be the left event"),
                () -> assertEquals(outcome, lines.getLast().outcome(), "the outcome of the line should be read"),
                () -> assertTrue(sidecar.digest(PlanHistory.FILE_NAME).isPresent(),
                        "the sidecar should cover the history"));
    }

    @Test
    @DisplayName("a line without a phase or an outcome round-trips as that line")
    void roundTrip() {
        var line = PlanHistoryLine.of(1, Event.CALLED, node, List.of(CoreGenerators.lowerCaseWords(3, 12).next(), PHASE),
                null, null, Generators.integers(1, 99).next(), t0);
        committed(transaction -> history.append(transaction, line));

        assertEquals(line, history.read().records().getFirst(), "the line should round-trip unchanged");
    }

    @Test
    @DisplayName("a left line with a hyphenated outcome is written and reads back equal")
    void hyphenatedOutcomeRoundTrip() {
        var hyphenated = CoreGenerators.lowerCaseWords(3, 12).next() + "-"
                + CoreGenerators.lowerCaseWords(3, 12).next();
        var line = left(1, node, hyphenated);
        committed(transaction -> history.append(transaction, line));

        var read = history.read().records();
        assertAll(
                () -> assertEquals(List.of(line), read, "the hyphenated line should round-trip"),
                () -> assertEquals(hyphenated, read.getFirst().outcome(), "the hyphenated outcome should be read"));
    }

    /** @return a {@code left} line of the state whose outcome carries the reason given */
    private PlanHistoryLine leftWithReason(long seq, String reason) {
        return PlanHistoryLine.builder().formatVersion(PlanHistoryLine.FORMAT_VERSION).seq(seq).event(Event.LEFT)
                .node(node).callPath(List.of(PHASE)).phase(PHASE).outcome(outcome).reason(reason).instanceVersion(1)
                .at(t0.plusSeconds(seq)).build();
    }

    @Test
    @DisplayName("a left line with a reason and one without round-trip as those lines")
    void reasonRoundTrip() {
        var reason = CoreGenerators.lowerCaseWords(3, 12).next();
        var withReason = leftWithReason(1, reason);
        var withoutReason = left(2, node, outcome);
        committed(transaction -> history.append(transaction, List.of(withReason, withoutReason)));

        var lines = history.read().records();
        assertAll(
                () -> assertEquals(List.of(withReason, withoutReason), lines, "both lines should round-trip"),
                () -> assertEquals(Optional.of(reason), lines.getFirst().reasonValue(),
                        "the reason of the left line should be read"),
                () -> assertEquals(Optional.empty(), lines.getLast().reasonValue(),
                        "a line without a reason should read none"));
    }

    @Test
    @DisplayName("a line without a reason is written without the reason member")
    void reasonlessLineOmitsTheMember() {
        var written = new String(PlanHistoryCodec.write(left(1, node, outcome)), StandardCharsets.UTF_8);
        var reasoned = new String(PlanHistoryCodec.write(leftWithReason(1,
                CoreGenerators.lowerCaseWords(3, 12).next())), StandardCharsets.UTF_8);

        assertAll(
                () -> assertFalse(written.contains("\"reason\""), "a reasonless line should omit the member"),
                () -> assertTrue(reasoned.contains("\"reason\""), "a reason should be written as a member"));
    }

    @Test
    @DisplayName("a reason on a line that is no left line, or without an outcome, is refused at construction")
    void reasonOnlyOnALeftLineWithAnOutcome() {
        var reason = CoreGenerators.lowerCaseWords(3, 12).next();
        var entered = PlanHistoryLine.builder().formatVersion(PlanHistoryLine.FORMAT_VERSION).seq(1)
                .event(Event.ENTERED).node(node).callPath(List.of()).outcome(outcome).reason(reason)
                .instanceVersion(1).at(t0);
        var withoutOutcome = PlanHistoryLine.builder().formatVersion(PlanHistoryLine.FORMAT_VERSION).seq(1)
                .event(Event.LEFT).node(node).callPath(List.of()).reason(reason).instanceVersion(1).at(t0);
        assertAll(
                () -> assertThrows(IllegalArgumentException.class, entered::build,
                        "a reason on an entered line should be refused"),
                () -> assertThrows(IllegalArgumentException.class, withoutOutcome::build,
                        "a reason without an outcome should be refused"));
    }

    /** @return an {@code entered} line written in a unit that the calling state given called */
    private PlanHistoryLine calledFrom(long seq, String unit, String caller) {
        return PlanHistoryLine.builder().formatVersion(PlanHistoryLine.FORMAT_VERSION).seq(seq).event(Event.ENTERED)
                .node(node).callPath(List.of(unit)).callerPath(List.of(caller)).phase(PHASE).instanceVersion(1)
                .at(t0).build();
    }

    @Test
    @DisplayName("a line inside a call names its calling state, round-trips, and a line outside one omits the member")
    void callerPathRoundTrip() {
        var unit = CoreGenerators.lowerCaseWords(3, 12).next();
        var caller = CoreGenerators.lowerCaseWords(3, 12).next();
        var inside = calledFrom(1, unit, caller);
        var outside = left(2, node, outcome);
        committed(transaction -> history.append(transaction, List.of(inside, outside)));

        var lines = history.read().records();
        var written = new String(PlanHistoryCodec.write(outside), StandardCharsets.UTF_8);
        assertAll(
                () -> assertEquals(List.of(inside, outside), lines, "both lines should round-trip unchanged"),
                () -> assertEquals(List.of(caller), lines.getFirst().callerPath(),
                        "the calling state of the line should be read"),
                () -> assertTrue(lines.getFirst().writtenIn(List.of(unit), List.of(caller)),
                        "the line belongs to the call of its caller"),
                () -> assertFalse(lines.getFirst().writtenIn(List.of(unit), List.of(caller + "-other")),
                        "the line belongs to no other call site"),
                () -> assertFalse(written.contains("\"caller_path\""),
                        "a line outside a call omits the member"));
    }

    @Test
    @DisplayName("a line whose caller path member is present and empty is refused: the schema asks for one state")
    void emptyCallerPathIsRefused() {
        var unit = CoreGenerators.lowerCaseWords(3, 12).next();
        var caller = CoreGenerators.lowerCaseWords(3, 12).next();
        var written = new String(PlanHistoryCodec.write(calledFrom(1, unit, caller)), StandardCharsets.UTF_8);
        // The member name is the contract of the history line schema.
        var empty = written.replace("\"caller_path\":[\"" + caller + "\"]", "\"caller_path\":[]")
                .getBytes(StandardCharsets.UTF_8);
        var file = history.store();

        var refusal = assertThrows(StoreRefusal.class, () -> PlanHistoryCodec.read(file, empty),
                "an empty caller path is no history line");

        assertTrue(refusal.getMessage().contains("caller_path"), "the refusal names the member");
    }

    @Test
    @DisplayName("a line written before the member existed is read, with no calling state, for every call site")
    void lineWithoutCallerPathIsRead() {
        var unit = CoreGenerators.lowerCaseWords(3, 12).next();
        var caller = CoreGenerators.lowerCaseWords(3, 12).next();
        var written = new String(PlanHistoryCodec.write(calledFrom(1, unit, caller)), StandardCharsets.UTF_8);
        // The member name is the contract of the history line schema.
        var old = written.replace(",\"caller_path\":[\"" + caller + "\"]", "");

        var line = PlanHistoryCodec.read(history.store(), old.getBytes(StandardCharsets.UTF_8));

        assertAll(
                () -> assertNotEquals(written, old, "the old line carries no caller path member"),
                () -> assertEquals(List.of(), line.callerPath(), "an old line names no calling state"),
                () -> assertEquals(List.of(unit), line.callPath(), "an old line keeps its call path"),
                () -> assertTrue(line.writtenIn(List.of(unit), List.of(caller)),
                        "an old line belongs to every call site"),
                () -> assertFalse(line.writtenIn(List.of(), List.of()),
                        "an old line belongs to no other call path"));
    }

    @Test
    @DisplayName("a caller path that names another number of frames than the call path, or no id, is refused")
    void callerPathFitsTheCallPath() {
        var unit = CoreGenerators.lowerCaseWords(3, 12).next();
        var caller = CoreGenerators.lowerCaseWords(3, 12).next();
        var tooMany = PlanHistoryLine.builder().formatVersion(PlanHistoryLine.FORMAT_VERSION).seq(1)
                .event(Event.ENTERED).node(node).callPath(List.of(unit)).callerPath(List.of(caller, caller))
                .instanceVersion(1).at(t0);
        var outsideACall = PlanHistoryLine.builder().formatVersion(PlanHistoryLine.FORMAT_VERSION).seq(1)
                .event(Event.ENTERED).node(node).callPath(List.of()).callerPath(List.of(caller))
                .instanceVersion(1).at(t0);
        var noId = PlanHistoryLine.builder().formatVersion(PlanHistoryLine.FORMAT_VERSION).seq(1)
                .event(Event.ENTERED).node(node).callPath(List.of(unit)).callerPath(List.of(""))
                .instanceVersion(1).at(t0);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, tooMany::build,
                        "two callers for one frame should be refused"),
                () -> assertThrows(IllegalArgumentException.class, outsideACall::build,
                        "a caller outside a call should be refused"),
                () -> assertThrows(IllegalArgumentException.class, noId::build,
                        "a caller without an id should be refused"));
    }

    @Test
    @DisplayName("a line with an unknown member is refused, naming the history file of the plan")
    void unknownMemberIsRefused() {
        var written = new String(PlanHistoryCodec.write(left(1, node, outcome)), StandardCharsets.UTF_8);
        var extended = written.substring(0, written.length() - 1) + ",\"unknown_"
                + CoreGenerators.lowerCaseWords(3, 12).next() + "\":1}";
        var file = history.store();
        var bytes = extended.getBytes(StandardCharsets.UTF_8);

        var refusal = assertThrows(StoreRefusal.class, () -> PlanHistoryCodec.read(file, bytes),
                "an unknown member should be refused");

        assertAll(
                () -> assertEquals(StoreRefusal.Outcome.UNREADABLE, refusal.outcome(),
                        "the unknown member should be unreadable"),
                () -> assertEquals(scope.resolve(PlanHistory.FILE_NAME), refusal.file(),
                        "the refusal should name the plan's history"));
    }

    @Test
    @DisplayName("the next sequence number is one above the last readable line")
    void nextSeq() {
        var count = Generators.integers(1, 5).next();
        var lines = LongStream.rangeClosed(1, count).mapToObj(seq -> entered(seq, node, null, null))
                .toList();
        committed(transaction -> history.append(transaction, lines));

        assertEquals(count + 1, history.nextSeq(), "the next sequence should follow the last");
    }

    @Test
    @DisplayName("an unreadable line is reported with its number and the other lines stay readable")
    void refusedLine() throws Exception {
        committed(transaction -> history.append(transaction, List.of(entered(1, node, null, null))));
        // A torn wire line: a JSON object without the members of a history line.
        Files.writeString(history.store(), "{\"format_version\":1}\n", StandardCharsets.UTF_8,
                StandardOpenOption.APPEND);

        var read = history.read();
        assertAll(
                () -> assertEquals(1, read.records().size(), "the good line should stay readable"),
                () -> assertEquals(1, read.refused().size(), "the torn line should be refused"),
                () -> assertEquals(2, read.refused().getFirst().line(), "the refusal should name line two"));
    }

    @Test
    @DisplayName("the history is append-only: a second commit adds its lines and keeps the earlier bytes")
    void appendedNotRewritten() throws Exception {
        committed(transaction -> history.append(transaction, entered(1, node, null, null)));
        var first = Files.readString(history.store(), StandardCharsets.UTF_8);
        committed(transaction -> history.append(transaction, left(2, node, outcome)));

        assertAll(
                () -> assertTrue(Files.readString(history.store(), StandardCharsets.UTF_8).startsWith(first),
                        "the earlier bytes should be kept"),
                () -> assertEquals(2, history.read().records().size(), "the second line should be appended"));
    }

    @Test
    @DisplayName("an empty append and a line of another scope are refused, nothing written")
    void refusals() throws Exception {
        var other = new PlanHistory(JournalScope.plan(base, PROJECT,
                "other-" + CoreGenerators.lowerCaseWords(3, 12).next()));
        Files.createDirectories(other.store().getParent());

        try (var lock = new HoldingEverything()) {
            var transaction = ScopeTransaction.open(lock, scope, event -> {
                // no audit record is owed
            }, Clock.fixed(t0, ZoneOffset.UTC));
            var otherLine = entered(1, node, null, null);
            var noLines = List.<PlanHistoryLine>of();
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> history.append(transaction, noLines), "an empty append should be refused"),
                    () -> assertFalse(Files.exists(history.store()), "nothing should have been written"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> other.append(transaction, otherLine), "another scope's line should be refused"),
                    () -> assertThrows(IllegalStateException.class, transaction::commit,
                            "the refused transaction should not commit"));
        }
    }

    @Test
    @DisplayName("lives only in a plan scope")
    void planScopeOnly() {
        var epic = JournalScope.epic(base, PROJECT, "epic-" + CoreGenerators.lowerCaseWords(3, 12).next());

        assertThrows(IllegalArgumentException.class, () -> new PlanHistory(epic),
                "an epic scope should have no history");
    }

    @Test
    @DisplayName("a line that does not fit the schema is refused at construction (schema boundaries)")
    void lineValidation() {
        var sixFrames = List.of(CoreGenerators.lowerCaseWords(3, 12).next(),
                CoreGenerators.lowerCaseWords(3, 12).next(), CoreGenerators.lowerCaseWords(3, 12).next(),
                CoreGenerators.lowerCaseWords(3, 12).next(), CoreGenerators.lowerCaseWords(3, 12).next(),
                CoreGenerators.lowerCaseWords(3, 12).next());
        var noFrames = List.<String>of();
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new PlanHistoryLine(2, 1, Event.ENTERED, node, noFrames, null, null, null, null, 1, t0),
                        "another format version should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> PlanHistoryLine.of(0, Event.ENTERED, node, noFrames, null, null, 1, t0),
                        "a sequence of zero should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> PlanHistoryLine.of(1, Event.ENTERED, node, sixFrames, null, null, 1, t0),
                        "a stack of six frames should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> PlanHistoryLine.of(1, Event.LEFT, node, noFrames, null, "Done", 1, t0),
                        "an outcome of another form should fail"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> PlanHistoryLine.of(1, Event.LEFT, node, noFrames, null, null, 0, t0),
                        "an instance version of zero should fail"),
                () -> assertThrows(IllegalArgumentException.class, () -> Event.ofWireName("skipped"),
                        "an unknown event wire name should fail"));
    }
}
