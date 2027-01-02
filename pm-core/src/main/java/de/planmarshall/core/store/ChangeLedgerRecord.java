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
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.RemediationRound;

/**
 * One line of a {@code change-ledger.jsonl} (Store Schemas § Change Ledger Record): a {@code worktree_sha}-stamped build
 * execution, file footprint change, or asynchronous job outcome.
 * <p>
 * The digest keys every freshness gate, so the row is bound to the tree it was observed on: a row of another hash
 * version never matches the live digest, and a row whose digest is {@code unavailable} never satisfies a freshness gate
 * and never equals another {@code unavailable} row. {@code worktree_sha_failure} is non-null exactly then.
 * <p>
 * The kind decides the members that are meaningful: a {@code build} row names the gate it proves and its outcome, a
 * {@code change} row names the commit and the changed paths, a {@code commit} row names the commit that was made and
 * the paths it carried, a {@code task_diff} row names its task, and a {@code baseline_red} row carries the proof that
 * a red gate is red through failures on the base only.
 * <p>
 * The four build-only members — {@code head}, {@code dirty_paths}, {@code test_files} and {@code failed_tests} — are
 * refused on every kind but {@code build}: a non-build row that carries one is refused. On a build row a malformed
 * {@code head} (anything but a 40-hex commit id) and a malformed {@code test_files.diff_digest} (anything but a 64-hex
 * SHA-256) are refused, as are a blank or duplicate path in {@code dirty_paths}, {@code test_files} or
 * {@code failed_tests}; two {@code test_files} rows naming one path are refused whatever their digests. The same bounds
 * are declared in {@code change-ledger-record.schema.json}.
 * <p>
 * The commit of a remediation fix carries the origin {@code remediation_fix} and names its class and round in
 * {@code remediation}: the member is required with that origin and refused with every other, and the origin is refused
 * on every kind but {@code commit}, because a fix is read from the row that names its commit.
 *
 * @param kind               the kind of the row
 * @param worktreeSha        the working-tree digest, or {@code unavailable} when a git invocation failed
 * @param worktreeShaVersion the hash version of the digest
 * @param worktreeShaFailure why the digest is unavailable; non-null exactly then
 * @param gateKind           the gate the row proves, or {@code null}
 * @param buildSystem        the build system of a row whose gate is a canonical verb; {@code null} for a
 *                           {@code ci_check} row and every other kind
 * @param outcome            the outcome of the run, or {@code null}
 * @param durationMs         the measured duration, or {@code null}
 * @param jobId              the job that produced the row, or {@code null}
 * @param commitSha          the commit of a change row, or {@code null}
 * @param changedPaths       the paths a change row records
 * @param changeOrigin       where a change came from, or {@code null}
 * @param remediation        the class and round of a remediation fix's commit; {@code null} for every other row
 * @param expect             the {@code pm_build expect} parameter, or {@code null}
 * @param expectResult       how the expectation was met, or {@code null}
 * @param head               the commit a build row ran at, or {@code null}
 * @param dirtyPaths         the paths dirty when a build row ran
 * @param testFiles          the test files a build row's plan changed, with their diff digests
 * @param failedTests        the identities of the failed tests of a build row
 * @param modules            the module scope of a build row; empty for a whole-tree run and every other kind
 * @param baseline           the baseline proof of a {@code baseline_red} row; {@code null} for every other kind
 * @param deliverableId      the deliverable a row belongs to, or {@code null}
 * @param taskId             the task of a {@code task_diff} row, or {@code null}
 * @param recordedAt         the instant the row was recorded
 * @since 0.1
 */
@Builder(toBuilder = true)
public record ChangeLedgerRecord(Kind kind, String worktreeSha, int worktreeShaVersion,
@Nullable WorktreeShaFailure worktreeShaFailure, @Nullable String gateKind, @Nullable String buildSystem,
@Nullable Outcome outcome,
@Nullable Long durationMs, @Nullable String jobId, @Nullable String commitSha, List<String> changedPaths,
@Nullable ChangeOrigin changeOrigin, @Nullable RemediationRound remediation, @Nullable Expect expect,
@Nullable ExpectResult expectResult, @Nullable String head, List<String> dirtyPaths, List<TestFile> testFiles, List<String> failedTests,
List<String> modules, @Nullable Baseline baseline, @Nullable String deliverableId, @Nullable String taskId,
Instant recordedAt) {

    /** The format version of a change-ledger record that is read and written. */
    public static final int FORMAT_VERSION = 1;

    /** The hash version of {@code worktree_sha}. */
    public static final int WORKTREE_SHA_VERSION = 1;

    static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");
    static final Pattern SHA1 = Pattern.compile("[0-9a-f]{40}");
    private static final Pattern JOB_ID = Pattern.compile("[bcgp]-[0-9a-f]{16}");
    private static final Pattern GATE_KIND = Pattern.compile(
            "(compile|test-compile|module-tests|integration-tests|e2e|coverage|quality-gate|arch-gate|verify|ci_check:[\\x20-\\x7E]{1,128})");
    private static final Pattern BUILD_SYSTEM = Pattern.compile("[a-z][a-z0-9_-]{0,31}");
    private static final String CI_CHECK_PREFIX = "ci_check:";
    private static final String UNAVAILABLE = "unavailable";

    /**
     * @param digest a {@code worktree_sha} value
     * @return whether the value is a measured digest; {@code unavailable} is the record that git failed, not a digest,
     *         so it never equals another
     */
    public static boolean isMeasuredDigest(String digest) {
        return !UNAVAILABLE.equals(digest);
    }

    /** The kind of a change-ledger row. */
    public enum Kind {
        /** A build execution. */
        BUILD("build"),
        /** A file footprint change. */
        CHANGE("change"),
        /** The commit of a staged change set: the commit and the paths it carried. */
        COMMIT("commit"),
        /** An asynchronous job outcome. */
        JOB("job"),
        /** The diff of one plan task. */
        TASK_DIFF("task_diff"),
        /** The proof that a red gate is red through base failures only. */
        BASELINE_RED("baseline_red");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Kind> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The outcome of a build run. */
    public enum Outcome {
        /** The run succeeded. */
        SUCCEEDED("succeeded"),
        /** The run failed. */
        FAILED("failed"),
        /** The run failed and its log could not be parsed. */
        FAILED_UNPARSED("failed_unparsed"),
        /** The run was refused before it started. */
        REFUSED("refused"),
        /** The run was cancelled. */
        CANCELLED("cancelled"),
        /** The run exceeded its budget. */
        TIMED_OUT("timed_out"),
        /** The run was killed. */
        KILLED("killed"),
        /** The evidence decides no other outcome. */
        INDETERMINATE("indeterminate");

        private final String wireName;

        Outcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Outcome> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** Where a change came from. */
    public enum ChangeOrigin {
        /** A deliverable's own change. */
        PLAN_CHANGE("plan_change"),
        /** A commit of a quality gate's auto-fix. */
        QUALITY_GATE_AUTOFIX("quality_gate_autofix"),
        /** The commit of a remediation fix; its row names the class and round. */
        REMEDIATION_FIX("remediation_fix");

        private final String wireName;

        ChangeOrigin(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<ChangeOrigin> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The {@code pm_build expect} parameter of a build row. */
    public enum Expect {
        /** A green run is expected. */
        GREEN("green"),
        /** A red run is expected. */
        RED("red");

        private final String wireName;

        Expect(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Expect> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** How the expectation of a red build was met. */
    public enum ExpectResult {
        /** The run failed, as expected. */
        EXPECTED_RED("expected_red"),
        /** The run succeeded although red was expected. */
        EXPECTED_RED_WENT_GREEN("expected_red_went_green");

        private final String wireName;

        ExpectResult(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<ExpectResult> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * How a git invocation that should produce the digest failed.
     *
     * @param command   the failing argument vector
     * @param failure   how it failed
     * @param exitCode  the exit code, or {@code null}
     * @param signal    the terminating signal, or {@code null}
     * @since 0.1
     */
    @Builder
    public record WorktreeShaFailure(List<String> command, FailureKind failure, @Nullable Integer exitCode,
    @Nullable Integer signal) {

        /** How the git invocation failed. */
        public enum FailureKind {
            /** The command exited with a code. */
            EXIT_CODE("exit_code"),
            /** The command was killed by a signal. */
            SIGNAL("signal"),
            /** The command exceeded its budget. */
            TIMED_OUT("timed_out");

            private final String wireName;

            FailureKind(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in a store */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a value in a store
             * @return the value of that name; empty if no value has it
             */
            public static Optional<FailureKind> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }

        /**
         * @throws NullPointerException     if the command or the failure is {@code null}
         * @throws IllegalArgumentException if the command is empty
         */
        public WorktreeShaFailure {
            command = List.copyOf(Objects.requireNonNull(command, "command"));
            Objects.requireNonNull(failure, "failure");
            if (command.isEmpty()) {
                throw new IllegalArgumentException("'worktree_sha_failure.command' must not be empty");
            }
        }
    }

    /**
     * The server's proof that a red gate is red through failures already present on the base.
     *
     * @param gateKind          the red gate
     * @param mergeBase         the merge base the proof was taken on
     * @param baseCommit        the base commit the proof rests on: the commit whose result proved the failures, or
     *                          for a {@link ProofSource#BASELINE_DEBT_ONLY} row the commit the coverage comparison was
     *                          taken against
     * @param proofSource       where the proof came from
     * @param diagnosticsDigest the SHA-256 over the sorted fingerprints
     * @param fingerprints      the accepted fingerprints
     * @since 0.1
     */
    @Builder
    public record Baseline(String gateKind, String mergeBase, String baseCommit, ProofSource proofSource,
    String diagnosticsDigest, List<String> fingerprints) {

        /** Where the proof came from. */
        public enum ProofSource {
            /** The provider's CI result of the same check on the base commit. */
            CI_BASE_RESULT("ci_base_result"),
            /** A build of the merge base in the baseline scratch worktree. */
            LOCAL_MERGE_BASE_BUILD("local_merge_base_build"),
            /**
             * A usable base result showed no error-severity baseline diagnostic, and the row rests solely on the
             * coverage comparison: the gate's only failure, a fact the row's writer was handed, is the coverage debt
             * of modules the plan did not change. A warning that is also on the base does not stand against this
             * source, and the row accepts no fingerprint of one. A fail-closed verdict (no base result or build was
             * obtained) reports no debt and never writes this row.
             */
            BASELINE_DEBT_ONLY("baseline_debt_only");

            private final String wireName;

            ProofSource(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in a store */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a value in a store
             * @return the value of that name; empty if no value has it
             */
            public static Optional<ProofSource> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the gate kind does not match, a commit or digest breaks its grammar, or
         *                                  the fingerprints are empty
         */
        public Baseline {
            Objects.requireNonNull(gateKind, "gateKind");
            if (!GATE_KIND.matcher(gateKind).matches()) {
                throw new IllegalArgumentException("'baseline.gate_kind' is not a gate: " + gateKind);
            }
            requirePattern(mergeBase, SHA1, "baseline.merge_base");
            requirePattern(baseCommit, SHA1, "baseline.base_commit");
            Objects.requireNonNull(proofSource, "proofSource");
            requirePattern(diagnosticsDigest, SHA256, "baseline.diagnostics_digest");
            fingerprints = List.copyOf(Objects.requireNonNull(fingerprints, "fingerprints"));
            if (fingerprints.isEmpty()) {
                throw new IllegalArgumentException("'baseline.fingerprints' must not be empty");
            }
            for (var fingerprint : fingerprints) {
                requirePattern(fingerprint, SHA256, "baseline.fingerprints");
            }
        }
    }

    /**
     * One test file a plan changed against its base, with the digest of the plan's own diff of it.
     *
     * @param path       the path of the test file
     * @param diffDigest the SHA-256 digest of the plan's diff of the file
     * @since 0.1
     */
    public record TestFile(String path, String diffDigest) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the path is blank or the digest is no SHA-256
         */
        public TestFile {
            Objects.requireNonNull(path, "test_files.path");
            if (path.isBlank()) {
                throw new IllegalArgumentException("'test_files.path' must not be blank");
            }
            requirePattern(diffDigest, SHA256, "test_files.diff_digest");
        }
    }

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if a value breaks its grammar or the combination breaks a rule of the schema
     */
    // one rule per schema constraint, in declaration order, by design
    @SuppressWarnings("java:S3776")
    public ChangeLedgerRecord {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(worktreeSha, "worktree_sha");
        Objects.requireNonNull(recordedAt, "recorded_at");
        changedPaths = changedPaths == null ? List.of() : List.copyOf(changedPaths);
        if (worktreeShaVersion != WORKTREE_SHA_VERSION) {
            throw new IllegalArgumentException("'worktree_sha_version' is " + WORKTREE_SHA_VERSION);
        }
        if (UNAVAILABLE.equals(worktreeSha) != (worktreeShaFailure != null)) {
            throw new IllegalArgumentException(
                    "'worktree_sha_failure' is set exactly when 'worktree_sha' is unavailable");
        }
        if (!UNAVAILABLE.equals(worktreeSha)) {
            requirePattern(worktreeSha, SHA256, "worktree_sha");
        }
        if (gateKind != null && !GATE_KIND.matcher(gateKind).matches()) {
            throw new IllegalArgumentException("'gate_kind' is not a gate: " + gateKind);
        }
        if (buildSystem != null && !BUILD_SYSTEM.matcher(buildSystem).matches()) {
            throw new IllegalArgumentException("'build_system' is not a build system id: " + buildSystem);
        }
        boolean gateRow = kind == Kind.BUILD || kind == Kind.BASELINE_RED;
        boolean canonicalGate = gateRow && gateKind != null && !gateKind.startsWith(CI_CHECK_PREFIX);
        if (canonicalGate && buildSystem == null) {
            throw new IllegalArgumentException("A row whose gate is a canonical verb carries 'build_system'");
        }
        if (!canonicalGate && buildSystem != null) {
            throw new IllegalArgumentException(
                    "Only a row whose gate is a canonical verb carries 'build_system'");
        }
        if (jobId != null) {
            requirePattern(jobId, JOB_ID, "job_id");
        }
        if (commitSha != null) {
            requirePattern(commitSha, SHA1, "commit_sha");
        }
        if (head != null) {
            requirePattern(head, SHA1, "head");
        }
        dirtyPaths = dirtyPaths == null ? List.of() : List.copyOf(dirtyPaths);
        testFiles = testFiles == null ? List.of() : List.copyOf(testFiles);
        failedTests = failedTests == null ? List.of() : List.copyOf(failedTests);
        modules = modules == null ? List.of() : List.copyOf(modules);
        if (kind != Kind.BUILD) {
            if (head != null) {
                throw new IllegalArgumentException("Only a 'build' row carries 'head'");
            }
            if (!dirtyPaths.isEmpty()) {
                throw new IllegalArgumentException("Only a 'build' row carries 'dirty_paths'");
            }
            if (!testFiles.isEmpty()) {
                throw new IllegalArgumentException("Only a 'build' row carries 'test_files'");
            }
            if (!failedTests.isEmpty()) {
                throw new IllegalArgumentException("Only a 'build' row carries 'failed_tests'");
            }
        }
        if (kind != Kind.BUILD && kind != Kind.BASELINE_RED && !modules.isEmpty()) {
            throw new IllegalArgumentException("Only a 'build' or 'baseline_red' row carries 'modules'");
        }
        requireDistinctNonBlank(dirtyPaths, "dirty_paths");
        requireDistinctNonBlank(failedTests, "failed_tests");
        requireDistinctNonBlank(modules, "modules");
        var testPaths = new HashSet<String>();
        for (var testFile : testFiles) {
            if (!testPaths.add(testFile.path())) {
                throw new IllegalArgumentException("'test_files' names the path twice: " + testFile.path());
            }
        }
        if (durationMs != null && durationMs < 0) {
            throw new IllegalArgumentException("'duration_ms' must not be negative: " + durationMs);
        }
        if ((kind == Kind.BASELINE_RED) != (baseline != null)) {
            throw new IllegalArgumentException("'baseline' is set exactly for the kind 'baseline_red'");
        }
        if (kind == Kind.BASELINE_RED && !Objects.equals(gateKind, baseline.gateKind())) {
            throw new IllegalArgumentException(
                    "A 'baseline_red' row's 'gate_kind' must match 'baseline.gate_kind': " + gateKind + " != "
                            + baseline.gateKind());
        }
        if (kind == Kind.TASK_DIFF && taskId == null) {
            throw new IllegalArgumentException("A 'task_diff' row carries its 'task_id'");
        }
        if (kind != Kind.TASK_DIFF && taskId != null) {
            throw new IllegalArgumentException("Only a 'task_diff' row carries a 'task_id'");
        }
        if (kind == Kind.COMMIT && commitSha == null) {
            throw new IllegalArgumentException("A 'commit' row carries its 'commit_sha'");
        }
        if ((changeOrigin == ChangeOrigin.REMEDIATION_FIX) != (remediation != null)) {
            throw new IllegalArgumentException(
                    "'remediation' is set exactly for the 'change_origin' 'remediation_fix'");
        }
        if (changeOrigin == ChangeOrigin.REMEDIATION_FIX && kind != Kind.COMMIT) {
            throw new IllegalArgumentException(
                    "Only a 'commit' row carries the 'change_origin' 'remediation_fix'");
        }
    }

    /**
     * The Task Diff Record of an accepted {@code submit:TASK-NNN} (PM-IMPL-7): the row that attributes the paths a
     * task changed to the task and its deliverable. {@code commit_sha} is {@code null}, because a task never commits.
     *
     * @param taskId             the task
     * @param deliverableId      the task's deliverable
     * @param changedPaths       the paths the task changed ({@link TaskChangeSet}), present and possibly empty
     * @param worktreeSha        the working-tree digest at submit, or {@code unavailable}
     * @param worktreeShaFailure why the digest is unavailable; non-null exactly then
     * @param recordedAt         the instant the row is recorded
     * @return the {@code task_diff} row
     * @throws NullPointerException     if a required argument is {@code null}
     * @throws IllegalArgumentException if a value breaks its grammar
     */
    public static ChangeLedgerRecord taskDiff(String taskId, String deliverableId, List<String> changedPaths,
            String worktreeSha, @Nullable WorktreeShaFailure worktreeShaFailure, Instant recordedAt) {
        Objects.requireNonNull(taskId, "taskId");
        Objects.requireNonNull(deliverableId, "deliverableId");
        Objects.requireNonNull(changedPaths, "changedPaths");
        requireDistinctNonBlank(changedPaths, "changed_paths");
        return ChangeLedgerRecord.builder().kind(Kind.TASK_DIFF).worktreeSha(worktreeSha)
                .worktreeShaVersion(WORKTREE_SHA_VERSION).worktreeShaFailure(worktreeShaFailure).taskId(taskId)
                .deliverableId(deliverableId).changedPaths(changedPaths).recordedAt(recordedAt).build();
    }

    private static void requireDistinctNonBlank(List<String> paths, String name) {
        var seen = new HashSet<String>();
        for (String path : paths) {
            if (path == null || path.isBlank()) {
                throw new IllegalArgumentException("'%s' carries a blank path".formatted(name));
            }
            if (!seen.add(path)) {
                throw new IllegalArgumentException("'%s' names the path twice: %s".formatted(name, path));
            }
        }
    }

    private static void requirePattern(String value, Pattern pattern, String name) {
        Objects.requireNonNull(value, name);
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("'%s' is not a digest: %s".formatted(name, value));
        }
    }
}
