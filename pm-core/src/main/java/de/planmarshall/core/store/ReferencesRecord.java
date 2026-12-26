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

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.RemediationRound;

/**
 * A plan's {@code references.json}, the record of its declared, derived and realized file footprint and of its
 * unplanned changes (Store Schemas § Three-Way File Footprint Reconciliation; the schema file
 * {@code references.schema.json} beside this type).
 * <p>
 * The three footprint sets are the declared files, the derived files partitioned by intent into three disjoint keys
 * and the realized files. {@code realized_state} names the state of the realized capture: {@code measured},
 * {@code unresolved} with the cause {@code pending}, or {@code not_captured}; its head and its four size members are
 * whole or absent and its head is null unless the state is measured. The initial record carries no capture
 * ({@link RealizedState#notCaptured()}); the factory {@link #initial(CapturedChanges, List)} derives the declared
 * files of a plan from {@code local_changes} out of its captured changes and leaves {@code captured_changes} null for
 * every other plan. {@link #deriveFootprint(OutlineRecord)} derives the declared files and the three disjoint keys
 * from an outline record's affected files. Both withhold a protected path from the declared files and name it in the
 * value they return ({@link OutlineFootprint#protectedPaths()}, {@link DeclaredPaths#protectedPaths()}); neither
 * refuses it and neither throws for it.
 *
 * @param declaredFiles     the plan's declared footprint
 * @param derivedFiles      the footprint derived from the outline, partitioned by intent
 * @param unplannedChanges  the paths of {@code realized_files \ declared_files}, recorded with provenance
 * @param realizedFiles     the realized footprint, or empty while no capture has persisted
 * @param realizedRenames   the rename pairs of the realized capture
 * @param realizedState     the state, base reference and size of the realized capture
 * @param capturedChanges   the captured changes of a plan from {@code local_changes}; null for every other plan
 * @since 0.1
 */
@Builder
public record ReferencesRecord(List<String> declaredFiles, Derived derivedFiles,
List<UnplannedChange> unplannedChanges, List<String> realizedFiles, List<RealizedRename> realizedRenames,
RealizedState realizedState, @Nullable CapturedChanges capturedChanges) {

    /** The current format version of the record. */
    public static final int FORMAT_VERSION = 1;

    /**
     * @throws NullPointerException     if a required value is {@code null}
     * @throws IllegalArgumentException if a list is null or an element is null
     */
    public ReferencesRecord {
        declaredFiles = copy(declaredFiles, "declared_files");
        for (var path : declaredFiles) {
            if (ProtectedPaths.isProtected(path)) {
                throw new IllegalArgumentException("declared_files never admits a protected path: " + path);
            }
        }
        Objects.requireNonNull(derivedFiles, "derivedFiles");
        unplannedChanges = copy(unplannedChanges, "unplanned_changes");
        realizedFiles = copy(realizedFiles, "realized_files");
        realizedRenames = copy(realizedRenames, "realized_renames");
        Objects.requireNonNull(realizedState, "realizedState");
    }

    private static <T> List<T> copy(List<T> values, String name) {
        Objects.requireNonNull(values, name);
        return List.copyOf(values.stream().map(value -> Objects.requireNonNull(value, name)).toList());
    }

    /**
     * The derived footprint, partitioned by intent into three disjoint keys.
     *
     * @param expectedModifications     the files the plan creates, modifies or deletes
     * @param conditionalModifications  the files declared {@code (write-conditional)}
     * @param readOnlyReferences        the files read for context
     * @since 0.1
     */
    public record Derived(List<String> expectedModifications, List<String> conditionalModifications,
    List<String> readOnlyReferences) {

        private static final List<String> EMPTY = List.of();

        /**
         * @throws NullPointerException     if a list is null or an element is null
         * @throws IllegalArgumentException if a path appears in more than one key
         */
        public Derived {
            expectedModifications = copy(expectedModifications, "expected_modifications");
            conditionalModifications = copy(conditionalModifications, "conditional_modifications");
            readOnlyReferences = copy(readOnlyReferences, "read_only_references");
            var seen = new LinkedHashSet<String>();
            for (var key : List.of(expectedModifications, conditionalModifications, readOnlyReferences)) {
                for (var path : key) {
                    if (!seen.add(path)) {
                        throw new IllegalArgumentException(
                                "The derived keys are not disjoint: the path '%s' occurs twice".formatted(path));
                    }
                }
            }
        }

        /** @return the empty derived footprint */
        public static Derived empty() {
            return new Derived(EMPTY, EMPTY, EMPTY);
        }
    }

    /** The provenance of an unplanned change. */
    public enum Provenance {
        /** A task whose verified submit changed the path. */
        TASK("task"),
        /** A loop-back commit or the commit of a remediation fix changed the path. */
        LOOP_BACK("loop_back"),
        /** A finalize commit changed the path. */
        FINALIZE("finalize");

        private final String wireName;

        Provenance(String wireName) {
            this.wireName = wireName;
        }

        /** @return the value in the record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the value in the record
         * @return the provenance of that value; empty if none has it
         */
        public static Optional<Provenance> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The phase whose call stack recorded an unplanned change. */
    public enum Phase {
        /** The execute phase. */
        PHASE_5_EXECUTE("phase-5-execute"),
        /** The sanity-check phase. */
        PHASE_SANITY_CHECK("phase-sanity-check"),
        /** The finalize phase. */
        PHASE_6_FINALIZE("phase-6-finalize");

        private final String wireName;

        Phase(String wireName) {
            this.wireName = wireName;
        }

        /** @return the value in the record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the value in the record
         * @return the phase of that value; empty if none has it
         */
        public static Optional<Phase> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * One unplanned change: a realized path outside the declared footprint, with its provenance.
     *
     * @param path              the repository-relative path
     * @param provenance        where the change came from
     * @param taskId            the provenance task, or {@code null}
     * @param loopBackIteration the loop-back iteration, or {@code null}
     * @param remediation       the class and round of the remediation fix whose commit changed the path; {@code null}
     *                          unless the provenance is {@link Provenance#LOOP_BACK}, and for a loop-back whose fix no
     *                          remediation round names
     * @param phase             the phase of the recording transition
     * @param recordedAt        when the change was recorded
     * @since 0.1
     */
    @Builder
    public record UnplannedChange(String path, Provenance provenance, @Nullable String taskId,
    @Nullable Integer loopBackIteration, @Nullable RemediationRound remediation, Phase phase, Instant recordedAt) {

        private static final Pattern TASK_ID = Pattern.compile("^TASK-\\d{3,}$");

        /**
         * @throws NullPointerException     if a required value is {@code null}
         * @throws IllegalArgumentException if the path is blank, the task id or iteration is malformed, or a remediation round
         *                                  stands beside another provenance than a loop-back
         */
        public UnplannedChange {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(provenance, "provenance");
            Objects.requireNonNull(phase, "phase");
            Objects.requireNonNull(recordedAt, "recordedAt");
            if (path.isBlank()) {
                throw new IllegalArgumentException("The unplanned change path must not be blank");
            }
            if (taskId != null && !TASK_ID.matcher(taskId).matches()) {
                throw new IllegalArgumentException("Not a task id: " + taskId);
            }
            if (loopBackIteration != null && loopBackIteration < 1) {
                throw new IllegalArgumentException(
                        "The loop_back_iteration must be at least 1: " + loopBackIteration);
            }
            if (remediation != null && provenance != Provenance.LOOP_BACK) {
                throw new IllegalArgumentException("Only a loop_back change names its remediation round, not "
                        + provenance.wireName());
            }
        }
    }

    /**
     * One rename pair of the realized capture.
     *
     * @param from the old path
     * @param to   the new path
     * @since 0.1
     */
    public record RealizedRename(String from, String to) {

        /**
         * @throws NullPointerException if a path is {@code null}
         */
        public RealizedRename {
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(to, "to");
        }
    }

    /**
     * The state of a realized capture.
     *
     * @param state              the capture state
     * @param cause              {@code pending} when the state is unresolved; {@code null} otherwise
     * @param baseRef            the merge base the diff was taken against, or {@code null}
     * @param baseCommitsBehind  how many commits the local base trails origin, or {@code null}
     * @param capturedAt         when the capture was taken, or {@code null}
     * @param head               the commit the size measured; {@code null} unless measured
     * @param filesTotal         the files the diff names, or {@code null}
     * @param insertionsTotal    the inserted lines, or {@code null}
     * @param deletionsTotal     the deleted lines, or {@code null}
     * @since 0.1
     */
    @Builder
    public record RealizedState(State state, @Nullable Cause cause, @Nullable String baseRef,
    @Nullable Integer baseCommitsBehind, @Nullable Instant capturedAt, @Nullable String head,
    @Nullable Integer filesTotal, @Nullable Integer insertionsTotal, @Nullable Integer deletionsTotal) {

        private static final Pattern FULL_SHA = Pattern.compile("^[0-9a-f]{40}$");

        /**
         * @throws NullPointerException     if the state is {@code null}
         * @throws IllegalArgumentException if a value violates the schema or a state rule
         */
        public RealizedState {
            Objects.requireNonNull(state, "state");
            validateBaseAndHead(state, baseRef, baseCommitsBehind, head);
            var present = sizePresence(head, filesTotal, insertionsTotal, deletionsTotal);
            validateSize(state, present, filesTotal, insertionsTotal, deletionsTotal);
            validateCause(state, cause);
        }

        private static void validateBaseAndHead(State state, @Nullable String baseRef,
                @Nullable Integer baseCommitsBehind, @Nullable String head) {
            if (baseRef != null && !FULL_SHA.matcher(baseRef).matches()) {
                throw new IllegalArgumentException("The base_ref is no full commit name: " + baseRef);
            }
            if (baseCommitsBehind != null && baseCommitsBehind < 0) {
                throw new IllegalArgumentException(
                        "The base_commits_behind must not be negative: " + baseCommitsBehind);
            }
            if (head != null && !FULL_SHA.matcher(head).matches()) {
                throw new IllegalArgumentException("The head is no full commit name: " + head);
            }
            if (head != null && state != State.MEASURED) {
                throw new IllegalArgumentException("The head is null unless the state is measured");
            }
        }

        private static int sizePresence(@Nullable String head, @Nullable Integer filesTotal,
                @Nullable Integer insertionsTotal, @Nullable Integer deletionsTotal) {
            return (head == null ? 0 : 1) + (filesTotal == null ? 0 : 1)
                    + (insertionsTotal == null ? 0 : 1) + (deletionsTotal == null ? 0 : 1);
        }

        private static void validateSize(State state, int present, @Nullable Integer filesTotal,
                @Nullable Integer insertionsTotal, @Nullable Integer deletionsTotal) {
            if (present != 0 && present != 4) {
                throw new IllegalArgumentException("A size is whole or absent");
            }
            if (present == 4 && state != State.MEASURED) {
                throw new IllegalArgumentException("A size is measured only in the measured state");
            }
            if (negative(filesTotal) || negative(insertionsTotal) || negative(deletionsTotal)) {
                throw new IllegalArgumentException("A size total must not be negative");
            }
        }

        private static void validateCause(State state, @Nullable Cause cause) {
            if ((state == State.UNRESOLVED) != (cause != null)) {
                throw new IllegalArgumentException(
                        "The cause pending is set exactly in the unresolved state");
            }
            if (cause == Cause.PENDING && state != State.UNRESOLVED) {
                throw new IllegalArgumentException("The cause pending belongs to the unresolved state");
            }
        }

        private static boolean negative(@Nullable Integer value) {
            return value != null && value < 0;
        }

        /** @return the initial {@code not_captured} state */
        public static RealizedState notCaptured() {
            return new RealizedState(State.NOT_CAPTURED, null, null, null, null, null, null, null, null);
        }

        /** @return the {@code unresolved} state with the cause {@code pending} */
        public static RealizedState unresolvedPending() {
            return new RealizedState(State.UNRESOLVED, Cause.PENDING, null, null, null, null, null, null, null);
        }
    }

    /** The closed state of the realized capture. */
    public enum State {
        /** Realized files were captured from the plan's own worktree. */
        MEASURED("measured"),
        /** No worktree to measure. */
        UNRESOLVED("unresolved"),
        /** No capture has been persisted. */
        NOT_CAPTURED("not_captured");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the value in the record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the value in the record
         * @return the state of that value; empty if none has it
         */
        public static Optional<State> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The cause of an unresolved capture. */
    public enum Cause {
        /** The worktree is not yet materialised. */
        PENDING("pending");

        private final String wireName;

        Cause(String wireName) {
            this.wireName = wireName;
        }

        /** @return the value in the record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the value in the record
         * @return the cause of that value; empty if none has it
         */
        public static Optional<Cause> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The captured changes of a plan whose source is {@code local_changes}.
     *
     * @param capturedAt   when the main checkout was captured
     * @param snapshotSha  the capture's snapshot commit
     * @param baseRef      the base-branch commit the commits ahead were counted against
     * @param paths        the captured paths with their porcelain code and digest
     * @param commitsAhead the commits ahead of the base, oldest first
     * @since 0.1
     */
    @Builder
    public record CapturedChanges(Instant capturedAt, String snapshotSha, String baseRef,
    List<CapturedPath> paths, List<String> commitsAhead) {

        private static final Pattern FULL_SHA = Pattern.compile("^[0-9a-f]{40}$");

        /**
         * @throws NullPointerException     if a required value is {@code null}
         * @throws IllegalArgumentException if a commit is no full commit name
         */
        public CapturedChanges {
            Objects.requireNonNull(capturedAt, "capturedAt");
            Objects.requireNonNull(snapshotSha, "snapshotSha");
            Objects.requireNonNull(baseRef, "baseRef");
            paths = copy(paths, "paths");
            commitsAhead = copy(commitsAhead, "commitsAhead");
            if (!FULL_SHA.matcher(snapshotSha).matches()) {
                throw new IllegalArgumentException("The snapshot_sha is no full commit name: " + snapshotSha);
            }
            if (!FULL_SHA.matcher(baseRef).matches()) {
                throw new IllegalArgumentException("The base_ref is no full commit name: " + baseRef);
            }
            for (var commit : commitsAhead) {
                if (!FULL_SHA.matcher(commit).matches()) {
                    throw new IllegalArgumentException("The commit is no full commit name: " + commit);
                }
            }
        }
    }

    /**
     * One captured path of {@link CapturedChanges}.
     *
     * @param path     the repository-relative path
     * @param porcelain the two-character git status code
     * @param digest   the blob SHA of the working-tree content or {@code deleted}
     * @since 0.1
     */
    public record CapturedPath(String path, String porcelain, String digest) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public CapturedPath {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(porcelain, "porcelain");
            Objects.requireNonNull(digest, "digest");
        }
    }

    /**
     * The footprint derived from an outline record. A protected path the outline writes is a value of the footprint,
     * never a refusal: it is withheld from the declared files, which never admit one, and named in
     * {@code protectedPaths}, because a plan may change a protected path and the change then waits for the operator's
     * decision on its diff (PM-WF-11). {@link #initialDeclared(CapturedChanges, List)} answers the same way for the
     * captured changes of a {@code local_changes} plan.
     *
     * @param declaredFiles  the declared files: the expected and conditional modifications that are not protected
     * @param derivedFiles   the three disjoint derived keys, a protected path included in the key of its intent
     * @param protectedPaths the expected and conditional modifications withheld from the declared files as protected
     * @since 0.1
     */
    public record OutlineFootprint(List<String> declaredFiles, Derived derivedFiles, List<String> protectedPaths) {

        /**
         * @throws NullPointerException     if a value is {@code null}
         * @throws IllegalArgumentException if a declared file is a protected path
         */
        public OutlineFootprint {
            declaredFiles = copy(declaredFiles, "declaredFiles");
            for (var path : declaredFiles) {
                if (ProtectedPaths.isProtected(path)) {
                    throw new IllegalArgumentException("declared_files never admits a protected path: " + path);
                }
            }
            Objects.requireNonNull(derivedFiles, "derivedFiles");
            protectedPaths = copy(protectedPaths, "protectedPaths");
        }
    }

    /**
     * The declared files of a set of candidate paths and the protected paths withheld from them: the one answer both
     * entry points of the declared footprint give for a protected path ({@link #deriveFootprint(OutlineRecord)} and
     * {@link #initialDeclared(CapturedChanges, List)}).
     *
     * @param declaredFiles  the candidates that are not protected, in the order given
     * @param protectedPaths the candidates withheld as protected, in the order given
     * @since 0.1
     */
    public record DeclaredPaths(List<String> declaredFiles, List<String> protectedPaths) {

        /**
         * @throws NullPointerException if a list is null or an element is null
         */
        public DeclaredPaths {
            declaredFiles = copy(declaredFiles, "declaredFiles");
            protectedPaths = copy(protectedPaths, "protectedPaths");
        }

        private static DeclaredPaths of(Iterable<String> candidates) {
            var declared = new LinkedHashSet<String>();
            var withheld = new LinkedHashSet<String>();
            for (var path : candidates) {
                (ProtectedPaths.isProtected(path) ? withheld : declared).add(path);
            }
            return new DeclaredPaths(List.copyOf(declared), List.copyOf(withheld));
        }
    }

    /**
     * Derives the declared footprint and the three disjoint derived keys from an outline record's affected files. A
     * protected path among the expected or conditional modifications is withheld from the declared files and named in
     * the footprint's {@code protectedPaths}; the derivation never refuses it.
     *
     * @param outline the accepted outline record
     * @return the derived footprint
     * @throws NullPointerException if the outline is {@code null}
     */
    public static OutlineFootprint deriveFootprint(OutlineRecord outline) {
        Objects.requireNonNull(outline, "outline");
        var expected = new LinkedHashSet<String>();
        var conditional = new LinkedHashSet<String>();
        var readOnly = new LinkedHashSet<String>();
        for (var deliverable : outline.deliverables()) {
            for (var file : deliverable.affectedFiles()) {
                switch (file.intent()) {
                    case WRITE_NEW, WRITE_REPLACE, DELETE -> expected.add(file.path());
                    case WRITE_CONDITIONAL -> conditional.add(file.path());
                    case READ -> readOnly.add(file.path());
                }
            }
        }
        conditional.removeAll(expected);
        readOnly.removeAll(expected);
        readOnly.removeAll(conditional);
        var written = new LinkedHashSet<String>();
        for (var deliverable : outline.deliverables()) {
            for (var file : deliverable.affectedFiles()) {
                if (expected.contains(file.path()) || conditional.contains(file.path())) {
                    written.add(file.path());
                }
            }
        }
        var declared = DeclaredPaths.of(written);
        return new OutlineFootprint(declared.declaredFiles(), new Derived(List.copyOf(expected),
                List.copyOf(conditional), List.copyOf(readOnly)), declared.protectedPaths());
    }

    /**
     * The declared files of a plan at its creation and the protected paths withheld from them: the union of the
     * captured paths and the paths the commits ahead changed for a {@code local_changes} plan, empty for every other
     * plan. A protected path is withheld and named, as {@link #deriveFootprint(OutlineRecord)} does for an outline.
     *
     * @param capturedChanges          the plan's captured changes, or {@code null}
     * @param commitsAheadChangedPaths the paths changed by the commits ahead of the captured base
     * @return the declared files and the withheld protected paths
     * @throws NullPointerException if {@code commitsAheadChangedPaths} is {@code null}
     */
    public static DeclaredPaths initialDeclared(@Nullable CapturedChanges capturedChanges,
            List<String> commitsAheadChangedPaths) {
        Objects.requireNonNull(commitsAheadChangedPaths, "commitsAheadChangedPaths");
        if (capturedChanges == null) {
            return new DeclaredPaths(List.of(), List.of());
        }
        var candidates = new LinkedHashSet<String>();
        capturedChanges.paths().forEach(captured -> candidates.add(captured.path()));
        candidates.addAll(commitsAheadChangedPaths);
        return DeclaredPaths.of(candidates);
    }

    /**
     * The initial record the plan's creation writes: {@code not_captured}, with the declared files derived from the
     * captured changes of a {@code local_changes} plan, or empty for every other plan whose
     * {@code captured_changes} is null. Its declared files are those of
     * {@link #initialDeclared(CapturedChanges, List)}, which also names the protected paths withheld from them.
     *
     * @param capturedChanges          the plan's captured changes, or {@code null}
     * @param commitsAheadChangedPaths the paths changed by the commits ahead of the captured base
     * @return the initial record
     * @throws NullPointerException if {@code commitsAheadChangedPaths} is {@code null}
     */
    public static ReferencesRecord initial(@Nullable CapturedChanges capturedChanges,
            List<String> commitsAheadChangedPaths) {
        var declared = initialDeclared(capturedChanges, commitsAheadChangedPaths);
        return new ReferencesRecord(declared.declaredFiles(), Derived.empty(), List.of(), List.of(), List.of(),
                RealizedState.notCaptured(), capturedChanges);
    }

    /**
     * Replaces the declared and the derived files of the record, keeping every other member.
     *
     * @param newDeclaredFiles the declared files
     * @param newDerivedFiles  the derived files
     * @return the record with the new declared and derived footprint
     * @throws NullPointerException     if a value is {@code null}
     * @throws IllegalArgumentException if a declared file is a protected path
     */
    public ReferencesRecord withFootprint(List<String> newDeclaredFiles, Derived newDerivedFiles) {
        return new ReferencesRecord(newDeclaredFiles, newDerivedFiles, unplannedChanges, realizedFiles,
                realizedRenames, realizedState, capturedChanges);
    }

    /**
     * Replaces the realized fields of the record, keeping every other member.
     *
     * @param newRealizedFiles   the realized files
     * @param newRealizedRenames the realized rename pairs
     * @param newRealizedState   the realized state
     * @return the record with the new realized capture
     * @throws NullPointerException if a value is {@code null}
     */
    public ReferencesRecord withRealized(List<String> newRealizedFiles, List<RealizedRename> newRealizedRenames,
            RealizedState newRealizedState) {
        return new ReferencesRecord(declaredFiles, derivedFiles, unplannedChanges, newRealizedFiles,
                newRealizedRenames, newRealizedState, capturedChanges);
    }
}
