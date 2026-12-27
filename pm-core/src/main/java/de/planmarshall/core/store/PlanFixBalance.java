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

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FixBalance;
import de.planmarshall.core.findings.FixDiffReader;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;

/**
 * Reads the balance of a plan's remediation fixes from the stores of its directory, live or archived (Store Schemas
 * § Fix Attribution and § Fix Size, PM-WF-7): the fix commits from {@code change-ledger.jsonl}, the findings from
 * {@code findings.jsonl}, the findings each round carried from the policy counters of {@code mcp/status.json}, and the
 * merge base with the measured head from {@code references.json}. {@link FixBalance#derive} turns them into the figures.
 * <p>
 * The directory is read without a lock. A store that cannot be read makes the figures it holds unknown and fails no
 * read of the others; a ledger that does not exist holds no record.
 *
 * @since 0.1
 */
public final class PlanFixBalance {

    private static final String STATUS = "mcp/status.json";

    private final ProjectStore store;
    private final FixDiffReader git;
    private final CommitOwnership ownership;

    /**
     * Answers whether the head of a plan can hold commits the plan did not make. The stores this reader reads do not
     * say it: it is the lane of the plan, {@code adopt} and {@code land}, which the instance header of the workflow
     * engine holds.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface CommitOwnership {

        /**
         * @param planDirectory the plan's directory, live or archived
         * @return whether the plan took over commits of another's, so that its change ledger does not name every
         *         commit of its head
         */
        boolean holdsForeignCommits(Path planDirectory);
    }

    /**
     * @param store     the project store that holds the plan
     * @param git       the port the plan's repository is read through
     * @param ownership answers whether a plan's head can hold commits the plan did not make
     * @throws NullPointerException if an argument is {@code null}
     */
    public PlanFixBalance(ProjectStore store, FixDiffReader git, CommitOwnership ownership) {
        this.store = Objects.requireNonNull(store, "store");
        this.git = Objects.requireNonNull(git, "git");
        this.ownership = Objects.requireNonNull(ownership, "ownership");
    }

    /**
     * Reads the balance against the merge base and the head of the plan's last capture, which is the one of the landing
     * for a plan that landed.
     *
     * @param planDirectory the plan's directory, live or archived
     * @return the balance; its sizes are unknown when the plan holds no measured capture
     */
    public FixBalance read(Path planDirectory) {
        Objects.requireNonNull(planDirectory, "planDirectory");
        var file = planDirectory.resolve(ReferencesStore.STORE_PATH);
        var capture = document(file, bytes -> ReferencesCodec.read(file, bytes))
                .map(ReferencesRecord::realizedState).orElse(null);
        return capture == null ? read(planDirectory, null, null)
                : read(planDirectory, capture.baseRef(), capture.head());
    }

    /**
     * Reads the balance against the given revisions, as the facts of a decision during the plan need it.
     *
     * @param planDirectory the plan's directory, live or archived
     * @param base          the base revision or the merge base of the plan; {@code null} when it is not known
     * @param head          the plan's head; {@code null} when it is not known
     * @return the balance
     */
    public FixBalance read(Path planDirectory, @Nullable String base, @Nullable String head) {
        Objects.requireNonNull(planDirectory, "planDirectory");
        var ledger = planDirectory.resolve(ChangeLedger.FILE_NAME);
        var rows = lines(planDirectory, ledger, ChangeLedgerRecord.FORMAT_VERSION,
                line -> ChangeLedgerCodec.read(ledger, line));
        var uncommitted = rows.stream().allMatch(row -> row instanceof JsonlStoreFile.Accepted<ChangeLedgerRecord>(
                _, var accepted) && accepted.kind() != ChangeLedgerRecord.Kind.COMMIT);
        return FixBalance.derive(FixBalance.Records.builder().fixes(FixCommits.of(rows, git))
                .findings(findings(planDirectory).orElse(null)).carried(carried(planDirectory)).base(base)
                .uncommitted(uncommitted).foreignCommits(ownership.holdsForeignCommits(planDirectory)).head(head)
                .build(), git);
    }

    /** @return the current record of every finding; empty when a line of the ledger could not be read */
    private Optional<List<Finding>> findings(Path planDirectory) {
        var ledger = planDirectory.resolve(FindingLedger.FILE_NAME);
        var current = new LinkedHashMap<String, Finding>();
        for (var entry : lines(planDirectory, ledger, Finding.FORMAT_VERSION,
                line -> ArchivedFindingsStoreReader.decode(ledger, line))) {
            switch (entry) {
                case JsonlStoreFile.Accepted<Finding>(_, var finding) -> current.put(finding.findingId(), finding);
                case JsonlStoreFile.Refused<Finding> _ -> {
                    return Optional.empty();
                }
            }
        }
        return Optional.of(List.copyOf(current.values()));
    }

    /** @return the findings each round of the plan's policy counters names; empty when the status could not be read */
    private static Map<RemediationRound, List<String>> carried(Path planDirectory) {
        var file = planDirectory.resolve(STATUS);
        var counters = document(file, bytes -> WorkflowStatusCodec.read(file, bytes))
                .map(WorkflowStatus::policyCounters).orElse(Map.of());
        var carried = new HashMap<RemediationRound, List<String>>();
        counters.forEach((policyClass, counter) -> RemediationClass.fromWireName(policyClass)
                .ifPresent(remediationClass -> counter.rounds().stream()
                        .filter(round -> round.round() <= Integer.MAX_VALUE).forEach(round -> carried.put(
                        new RemediationRound(remediationClass, Math.toIntExact(round.round())), round.findings()))));
        return carried;
    }

    private static <T> Optional<T> document(Path file, Function<byte[], T> codec) {
        try {
            return StoreSnapshot.read(file).content().map(codec);
        } catch (StoreRefusal | UncheckedIOException _) {
            // the figures this store holds are unknown
            return Optional.empty();
        }
    }

    /** Reads a ledger; a torn tail and a ledger that cannot be read stand as one refused line. */
    private <T> List<JsonlStoreFile.Entry<T>> lines(Path planDirectory, Path ledger, int formatVersion,
            Function<byte[], T> decoder) {
        var lockKey = LockKey.plan(store.base(), store.projectId(), planDirectory.getFileName().toString());
        var entries = new ArrayList<JsonlStoreFile.Entry<T>>();
        try {
            var content = new JsonlStoreFile(ledger, lockKey).snapshot();
            entries.addAll(content.decode(formatVersion, decoder));
            if (content.tornTailOffset() != null) {
                entries.add(refused(entries.size() + 1L, ledger, formatVersion, "The last line is torn"));
            }
        } catch (UncheckedIOException e) {
            entries.add(refused(1L, ledger, formatVersion, e.getMessage()));
        }
        return entries;
    }

    private static <T> JsonlStoreFile.Entry<T> refused(long line, Path ledger, int formatVersion, String detail) {
        return new JsonlStoreFile.Refused<>(line, StoreRefusal.unreadable(ledger, formatVersion, detail, null));
    }
}
