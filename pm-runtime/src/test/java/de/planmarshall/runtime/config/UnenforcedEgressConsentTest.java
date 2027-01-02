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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.config.Consent;
import de.planmarshall.core.config.ConsentKind;
import de.planmarshall.core.config.ConsentStore;
import de.planmarshall.core.config.UnenforcedEgressAcceptance;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord.Egress;
import de.planmarshall.runtime.job.SelfCheckResult;
import de.planmarshall.runtime.job.SelfCheckResult.Need;
import de.planmarshall.runtime.job.SelfCheckResult.Refusal;
import de.planmarshall.runtime.test.AuditSinkDoubles;

/**
 * The consent {@code accept_unenforced_egress} at the start of a worker and of a {@code build} or
 * {@code project_script} job (Job Runtime § Worker Egress and § Build Egress): on a machine whose egress check refused
 * nothing the start is refused {@code egress_unenforced} without the consent, admitted with it and recorded
 * {@code unenforced}, and refused again at the next start after its withdrawal; a store that cannot be read refuses; on
 * a machine with enforced egress the consent is neither read nor needed.
 * <p>
 * The self-check lines are the launcher's wire format and stay literals.
 */
@EnableGeneratorController
@DisplayName("Unenforced egress and its consent at a start")
class UnenforcedEgressConsentTest {

    // the launcher's line on a machine whose egress proxy is not the only route out
    private static final String UNENFORCED = selfCheckLine(SelfCheckResult.Outcome.NOT_REFUSING);
    // the launcher's line on a machine that enforces egress
    private static final String ENFORCED = selfCheckLine(SelfCheckResult.Outcome.ENFORCED);

    private static String selfCheckLine(SelfCheckResult.Outcome egressOutcome) {
        var checks = new StringBuilder();
        for (var check : SelfCheckResult.Check.values()) {
            if (!checks.isEmpty()) {
                checks.append(',');
            }
            var outcome = switch (check) {
                case EGRESS -> egressOutcome;
                case SIGNAL -> SelfCheckResult.Outcome.NOT_APPLICABLE;
                default -> SelfCheckResult.Outcome.ENFORCED;
            };
            checks.append('"').append(check.wireName()).append("\":\"").append(outcome.wireName()).append('"');
        }
        return "{\"pm_exec\":\"self_check\",\"checks\":{" + checks + "}}";
    }
    // static: the grant instant is only stored, never compared
    private static final Instant GRANTED = Instant.ofEpochSecond(
            Generators.longs(1_600_000_000L, 1_900_000_000L).next());

    @TempDir
    Path base;

    private ConsentStore store;
    private UnenforcedEgressAcceptance acceptance;
    private SelfCheckResult unenforced;
    private SelfCheckResult enforced;

    @BeforeEach
    void createStore() throws IOException {
        store = new ConsentStore(ConsentStore.file(base), new TestLocks(), AuditSinkDoubles.capturing());
        acceptance = new UnenforcedEgressAcceptance(store);
        unenforced = SelfCheckResult.parse(UNENFORCED);
        enforced = SelfCheckResult.parse(ENFORCED);
    }

    private void accept() {
        store.grant(Consent.machine(ConsentKind.ACCEPT_UNENFORCED_EGRESS, GRANTED, Consent.Channel.CLI, null),
                store.read().revision());
    }

    private void withdraw() {
        store.withdraw(ConsentKind.ACCEPT_UNENFORCED_EGRESS, null, store.read().revision());
    }

    private Optional<Refusal> workerStart() {
        return unenforced.refusal(Set.of(Need.FILESYSTEM, Need.EGRESS), acceptance);
    }

    @Test
    @DisplayName("a worker is refused, admitted with the consent, and refused again after its withdrawal")
    void workerFollowsTheConsentAtEveryStart() {
        var without = workerStart();
        accept();
        var with = workerStart();
        withdraw();
        var after = workerStart();

        assertAll(
                () -> assertEquals(Optional.of(Refusal.EGRESS_UNENFORCED), without,
                        "no consent refuses egress_unenforced"),
                () -> assertTrue(with.isEmpty(), "the consent admits the worker"),
                () -> assertEquals(Egress.UNENFORCED, unenforced.egress(Egress.ENFORCED),
                        "the admitted worker records unenforced"),
                () -> assertEquals(Optional.of(Refusal.EGRESS_UNENFORCED), after,
                        "the next start after a withdrawal is refused"));
    }

    @ParameterizedTest(name = "a {0} job")
    @EnumSource(value = JobId.Kind.class, names = {"BUILD", "PROJECT_SCRIPT"})
    @DisplayName("a build or project script job is refused, admitted with the consent, and refused again")
    void buildJobFollowsTheConsentAtEveryStart(JobId.Kind kind) {
        var without = unenforced.buildEgressRefusal(kind, false, acceptance);
        accept();
        var with = unenforced.buildEgressRefusal(kind, false, acceptance);
        withdraw();
        var after = unenforced.buildEgressRefusal(kind, false, acceptance);

        assertAll(
                () -> assertEquals(Optional.of(Refusal.EGRESS_UNENFORCED), without,
                        "no consent refuses egress_unenforced"),
                () -> assertTrue(with.isEmpty(), "the consent admits the job"),
                () -> assertEquals(Egress.UNENFORCED, unenforced.egress(Egress.ENFORCED),
                        "the admitted job records unenforced"),
                () -> assertEquals(Optional.of(Refusal.EGRESS_UNENFORCED), after,
                        "the next start after a withdrawal is refused"));
    }

    @Test
    @DisplayName("a consent store that cannot be read refuses the worker and both job kinds")
    void unreadableStoreRefuses() throws Exception {
        accept();
        // not JSON at all: the strict reader refuses the document
        Files.writeString(base.resolve("consents.json"), "{ no consents");

        assertAll(
                () -> assertEquals(Optional.of(Refusal.EGRESS_UNENFORCED), workerStart(),
                        "an unreadable store refuses the worker"),
                () -> assertEquals(Optional.of(Refusal.EGRESS_UNENFORCED),
                        unenforced.buildEgressRefusal(JobId.Kind.BUILD, false, acceptance),
                        "an unreadable store refuses the build"),
                () -> assertEquals(Optional.of(Refusal.EGRESS_UNENFORCED),
                        unenforced.buildEgressRefusal(JobId.Kind.PROJECT_SCRIPT, false, acceptance),
                        "an unreadable store refuses the script"));
    }

    @Test
    @DisplayName("control: with enforced egress the consent is neither read nor needed")
    void enforcedEgressNeverReadsTheConsent() {
        var asked = new AtomicInteger();
        BooleanSupplier counting = () -> asked.incrementAndGet() < 0;

        var worker = enforced.refusal(Set.of(Need.FILESYSTEM, Need.EGRESS), counting);
        var build = enforced.buildEgressRefusal(JobId.Kind.BUILD, false, counting);
        var script = enforced.buildEgressRefusal(JobId.Kind.PROJECT_SCRIPT, false, counting);

        assertAll(
                () -> assertTrue(worker.isEmpty(), "enforced egress admits the worker"),
                () -> assertTrue(build.isEmpty(), "enforced egress admits the build"),
                () -> assertTrue(script.isEmpty(), "enforced egress admits the script"),
                () -> assertEquals(Egress.ENFORCED, enforced.egress(Egress.ENFORCED),
                        "the record keeps the enforced egress"),
                () -> assertEquals(0, asked.get(), "the consent was never read"));
    }

    @Test
    @DisplayName("control: the open network and every other job kind are not refused and read no consent")
    void openNetworkAndOtherKindsNeedNoConsent() {
        var asked = new AtomicInteger();
        BooleanSupplier counting = () -> asked.incrementAndGet() < 0;

        var open = unenforced.buildEgressRefusal(JobId.Kind.BUILD, true, counting);
        var git = unenforced.buildEgressRefusal(JobId.Kind.GIT, false, counting);

        assertAll(
                () -> assertTrue(open.isEmpty(), "build_network open asks for no enforcement"),
                () -> assertTrue(git.isEmpty(), "a git job keeps the network it needs"),
                () -> assertEquals(0, asked.get(), "neither start read the consent"));
    }
}
