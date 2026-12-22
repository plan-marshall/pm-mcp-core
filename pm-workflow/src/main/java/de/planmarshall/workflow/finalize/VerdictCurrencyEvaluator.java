/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.regex.Pattern;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.CommitIdFormat;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor.InputScope;

/**
 * The deterministic verdict currency algorithm (Phase Workflows § Deterministic Verdict Currency Algorithm): decides
 * whether a recorded finalize step verdict is still current at the worktree head or must re-fire, and records one
 * {@link SkipBasis} for every decision.
 * <p>
 * The algorithm is pure. It reads no git, no clock and no store: the recorded and current heads, the changed paths, the
 * realized footprint and the build-neutrality port all enter as values. The port is how the {@code open_ended}
 * exception reads the build-neutral derivation of the freshness gate ({@code PLAN-AR-09} D1, implemented by
 * {@code core.build.FreshnessGate.isBuildNeutral}); the realized footprint is the value a caller resolves through the
 * footprint resolver, or {@link RealizedFootprint#unresolvable()}.
 * <p>
 * The anchor obligation (Phase Workflows § Fail-Closed {@code head_at_completion} Anchor Obligation) is enforced by
 * {@link #requireCompletionAnchor}: a {@code done} of a head-dependent step is refused
 * {@value #MISSING_HEAD_AT_COMPLETION} when the server-derived head is absent or malformed. The recorded head is never
 * a parameter; it is derived by the server through the supplied supplier.
 *
 * @since 0.1
 */
public final class VerdictCurrencyEvaluator {

    /** The refusal code of a {@code done} of a head-dependent step without a valid {@code head_at_completion}. */
    public static final String MISSING_HEAD_AT_COMPLETION = "missing_head_at_completion";

    private static final Pattern HEAD = CommitIdFormat.FULL_COMMIT_ID;

    private final BuildNeutralPort buildNeutral;

    /**
     * @param buildNeutral the build-neutral derivation behind the {@code open_ended} exception
     */
    public VerdictCurrencyEvaluator(BuildNeutralPort buildNeutral) {
        this.buildNeutral = Objects.requireNonNull(buildNeutral, "buildNeutral");
    }

    /**
     * The port behind the {@code open_ended} exception: whether a repository-relative path is build-neutral per the
     * build map ({@code PLAN-AR-09} D1). It is read per changed path and only when the step's scope is
     * {@link InputScope#OPEN_ENDED}.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface BuildNeutralPort {

        /**
         * @param repositoryRelativePath a changed repository-relative path
         * @return whether the path is build-neutral
         */
        boolean isBuildNeutral(String repositoryRelativePath);
    }

    /**
     * The realized footprint of a plan, as a value the caller resolved. {@link Unresolvable} is the fail-closed
     * {@code plan_footprint} answer of a footprint that cannot be resolved.
     *
     * @since 0.1
     */
    public sealed interface RealizedFootprint permits RealizedFootprint.Resolved, RealizedFootprint.Unresolvable {

        /**
         * @param paths the realized footprint paths
         * @return a resolved footprint
         */
        static RealizedFootprint resolved(List<String> paths) {
            return new Resolved(paths);
        }

        /** @return an unresolvable footprint */
        static RealizedFootprint unresolvable() {
            return new Unresolvable();
        }

        /**
         * @param paths the realized footprint paths
         * @since 0.1
         */
        record Resolved(List<String> paths) implements RealizedFootprint {

            /**
             * @throws NullPointerException if the list or an element is {@code null}
             */
            public Resolved {
                paths = List.copyOf(Objects.requireNonNull(paths, "paths"));
            }
        }

        /** The footprint could not be resolved; the evaluator fails closed. */
        record Unresolvable() implements RealizedFootprint {
        }
    }

    /**
     * The persisted skip basis of one currency decision (Phase Workflows § Skip Basis): the verdict, the recorded and
     * current heads, the count of changed paths and the changed paths that touched the step's inputs.
     *
     * @param verdict               the currency verdict
     * @param hRec                  the recorded head; {@code null} when the record carries no anchor
     * @param hCur                  the current head
     * @param changedPathsCount     the number of changed paths evaluated
     * @param inputsTouched         the changed paths that touched the step's inputs, sorted; empty when none
     * @since 0.1
     */
    @Builder
    public record SkipBasis(CurrencyVerdict verdict, @Nullable String hRec, String hCur, int changedPathsCount,
    List<String> inputsTouched) {

        /**
         * @throws NullPointerException     if the verdict or current head is {@code null}
         * @throws IllegalArgumentException if the count is negative or a head has another shape
         */
        public SkipBasis {
            Objects.requireNonNull(verdict, "verdict");
            Objects.requireNonNull(hCur, "hCur");
            requireHeadOrNull(hRec, "h_rec");
            requireHead(hCur, "h_cur");
            if (changedPathsCount < 0) {
                throw new IllegalArgumentException("changed_paths_count must be at least 0: " + changedPathsCount);
            }
            inputsTouched = List.copyOf(Objects.requireNonNull(inputsTouched, "inputsTouched"));
        }

        private static void requireHeadOrNull(@Nullable String value, String name) {
            if (value != null) {
                requireHead(value, name);
            }
        }

        /**
         * @return the persisted skip basis of the step record, the one converter between the evaluator's value and
         *         the status document's member
         */
        public StepRecord.SkipBasis toPersisted() {
            return new StepRecord.SkipBasis(verdict.name(), hRec, hCur, changedPathsCount,
                    inputsTouched);
        }
    }

    /**
     * The result of one currency decision: the verdict and the skip basis record written for every decision.
     *
     * @param verdict   the currency verdict
     * @param skipBasis the persisted skip basis
     * @since 0.1
     */
    public record Decision(CurrencyVerdict verdict, SkipBasis skipBasis) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Decision {
            Objects.requireNonNull(verdict, "verdict");
            Objects.requireNonNull(skipBasis, "skipBasis");
        }

        /** @return whether the prior verdict is preserved and the step is skipped */
        public boolean preserves() {
            return verdict.preserved();
        }

        /** @return whether the step must re-fire */
        public boolean reFire() {
            return verdict.stale();
        }
    }

    /**
     * The result of the anchor obligation.
     *
     * @since 0.1
     */
    public sealed interface AnchorResult permits Anchored, AnchorRefused {
    }

    /**
     * The completion is admitted; for a {@code done} of a head-dependent step the server-derived head is carried.
     *
     * @param headAtCompletion the derived head; {@code null} when the step is not head-dependent or the outcome is not
     *                         {@code done}
     * @since 0.1
     */
    public record Anchored(@Nullable String headAtCompletion) implements AnchorResult {
    }

    /**
     * The completion is refused.
     *
     * @param code   the refusal code, {@value #MISSING_HEAD_AT_COMPLETION}
     * @param detail what was missing or malformed
     * @since 0.1
     */
    public record AnchorRefused(String code, String detail) implements AnchorResult {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public AnchorRefused {
            Objects.requireNonNull(code, "code");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * Evaluates whether the recorded verdict of a head-dependent step is current.
     *
     * @param step                   the step descriptor; must be head-dependent and carry an input scope
     * @param recordedHeadSha        the recorded {@code head_at_completion}; {@code null} or blank for a missing anchor
     * @param currentHeadSha         the current worktree head
     * @param rebaseReplayedCommits  whether a rebase that replayed commits preceded this re-entry
     * @param changedRepoRelativePaths the paths of the tree diff {@code recordedHead..currentHead}
     * @param realizedFootprint      the resolved realized footprint, or {@link RealizedFootprint#unresolvable()}
     * @return the verdict and the skip basis record
     * @throws NullPointerException     if a required argument or an element is {@code null}, or {@code step} is not
     *                                  head-dependent or carries no input scope
     * @throws IllegalArgumentException if the current head or a declared glob is not valid
     */
    public Decision evaluate(FinalizeStepDescriptor step, @Nullable String recordedHeadSha, String currentHeadSha,
            boolean rebaseReplayedCommits, Set<String> changedRepoRelativePaths, RealizedFootprint realizedFootprint) {
        Objects.requireNonNull(step, "step");
        Objects.requireNonNull(currentHeadSha, "currentHeadSha");
        requireHead(currentHeadSha, "currentHeadSha");
        Objects.requireNonNull(changedRepoRelativePaths, "changedRepoRelativePaths");
        Objects.requireNonNull(realizedFootprint, "realizedFootprint");
        if (!step.headDependent()) {
            throw new IllegalArgumentException("step '%s' is not head-dependent".formatted(step.name()));
        }
        var scope = Objects.requireNonNull(step.inputScope(),
                () -> "head-dependent step '%s' declares no input scope".formatted(step.name()));
        var changed = List.copyOf(new TreeSet<>(changedRepoRelativePaths));

        if (recordedHeadSha == null || recordedHeadSha.isBlank() || !HEAD.matcher(recordedHeadSha).matches()) {
            return decision(CurrencyVerdict.STALE_MISSING_ANCHOR, null, currentHeadSha, changed, List.of());
        }
        if (recordedHeadSha.equals(currentHeadSha) && !rebaseReplayedCommits) {
            return decision(CurrencyVerdict.CURRENT_SAME_HEAD, recordedHeadSha, currentHeadSha, changed, List.of());
        }
        return switch (scope) {
            case REMOTE_STATE -> decision(
                    rebaseReplayedCommits ? CurrencyVerdict.STALE_REBASE_ADVANCED
                            : CurrencyVerdict.STALE_UNSCOPED_HEAD_CHANGE,
                    recordedHeadSha, currentHeadSha, changed, changed);
            case OPEN_ENDED -> openEnded(recordedHeadSha, currentHeadSha, rebaseReplayedCommits, changed);
            case PLAN_FOOTPRINT -> footprint(recordedHeadSha, currentHeadSha, changed, realizedFootprint);
            case DECLARED -> declared(step, recordedHeadSha, currentHeadSha, changed);
        };
    }

    private Decision openEnded(String recordedHeadSha, String currentHeadSha, boolean rebaseReplayedCommits,
            List<String> changed) {
        var nonNeutral = changed.stream().filter(path -> !buildNeutral.isBuildNeutral(path)).toList();
        if (nonNeutral.isEmpty()) {
            return decision(CurrencyVerdict.PRESERVED_INPUTS_UNAFFECTED, recordedHeadSha, currentHeadSha, changed,
                    List.of());
        }
        return decision(
                rebaseReplayedCommits ? CurrencyVerdict.STALE_REBASE_ADVANCED
                        : CurrencyVerdict.STALE_UNSCOPED_HEAD_CHANGE,
                recordedHeadSha, currentHeadSha, changed, nonNeutral);
    }

    private Decision footprint(String recordedHeadSha, String currentHeadSha, List<String> changed,
            RealizedFootprint realizedFootprint) {
        if (realizedFootprint instanceof RealizedFootprint.Unresolvable) {
            return decision(CurrencyVerdict.STALE_UNSCOPED_HEAD_CHANGE, recordedHeadSha, currentHeadSha, changed,
                    changed);
        }
        var footprint = ((RealizedFootprint.Resolved) realizedFootprint).paths();
        var touched = changed.stream().filter(footprint::contains).toList();
        if (touched.isEmpty()) {
            return decision(CurrencyVerdict.PRESERVED_INPUTS_UNAFFECTED, recordedHeadSha, currentHeadSha, changed,
                    List.of());
        }
        return decision(CurrencyVerdict.STALE_INPUTS_MODIFIED, recordedHeadSha, currentHeadSha, changed, touched);
    }

    private Decision declared(FinalizeStepDescriptor step, String recordedHeadSha, String currentHeadSha,
            List<String> changed) {
        var globs = step.verdictInputs();
        if (globs.isEmpty()) {
            throw new IllegalArgumentException(
                    "declared step '%s' declares no verdict inputs".formatted(step.name()));
        }
        return decisionForGlobs(recordedHeadSha, currentHeadSha, changed, globs);
    }

    private Decision decisionForGlobs(String recordedHeadSha, String currentHeadSha, List<String> changed,
            List<String> globs) {
        var touched = changed.stream().filter(path -> globs.stream().anyMatch(glob -> fnmatch(path, glob))).toList();
        if (touched.isEmpty()) {
            return decision(CurrencyVerdict.PRESERVED_INPUTS_UNAFFECTED, recordedHeadSha, currentHeadSha, changed,
                    List.of());
        }
        return decision(CurrencyVerdict.STALE_INPUTS_MODIFIED, recordedHeadSha, currentHeadSha, changed, touched);
    }

    private static Decision decision(CurrencyVerdict verdict, @Nullable String recordedHeadSha,
            String currentHeadSha, List<String> changed, List<String> inputsTouched) {
        return new Decision(verdict, new SkipBasis(verdict, recordedHeadSha, currentHeadSha, changed.size(),
                inputsTouched));
    }

    /**
     * Applies the fail-closed anchor obligation to a step completion (Phase Workflows § Fail-Closed
     * {@code head_at_completion} Anchor Obligation). A {@code done} of a head-dependent step derives the head from the
     * server supplier - never from a parameter - and is refused {@value #MISSING_HEAD_AT_COMPLETION} when the derived
     * value is absent or is no full commit id (40 or 64 lowercase hexadecimal digits, the status schema's object name). Every
     * other completion, and
     * every completion of a step that is not head-dependent, is admitted without a head.
     *
     * @param step       the step descriptor
     * @param outcome    the outcome being recorded, for example {@code done}, {@code failed}, {@code skipped}
     * @param serverHead the server's derivation of the worktree head ({@code git rev-parse HEAD} at the transition)
     * @return the anchored completion or the refusal
     * @throws NullPointerException if a required argument is {@code null}
     */
    public static AnchorResult requireCompletionAnchor(FinalizeStepDescriptor step, String outcome,
            Supplier<@Nullable String> serverHead) {
        Objects.requireNonNull(step, "step");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(serverHead, "serverHead");
        if (!"done".equals(outcome) || !step.headDependent()) {
            return new Anchored(null);
        }
        var derived = serverHead.get();
        if (derived == null || derived.isBlank() || !HEAD.matcher(derived).matches()) {
            return new AnchorRefused(MISSING_HEAD_AT_COMPLETION,
                    "head-dependent step '%s' records 'done' without a valid server-derived head_at_completion"
                            .formatted(step.name()));
        }
        return new Anchored(derived);
    }

    /**
     * Matches one repository-relative path against an {@code fnmatch} glob: {@code *} matches any sequence (including
     * {@code /}), {@code ?} any one character, and a bracket expression a character class. A glob without a slash
     * matches the basename at any depth, as a git pathspec glob does.
     *
     * @param path the repository-relative path
     * @param glob the glob
     * @return whether the path matches
     * @throws IllegalArgumentException if the glob is blank or has an unclosed bracket expression
     */
    static boolean fnmatch(String path, String glob) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(glob, "glob");
        if (glob.isBlank()) {
            throw new IllegalArgumentException("a verdict-input glob must not be blank");
        }
        validateGlob(glob);
        if (glob.indexOf('/') < 0) {
            return match(glob, path.substring(path.lastIndexOf('/') + 1));
        }
        return match(glob, path);
    }

    private static void validateGlob(String glob) {
        var index = 0;
        while (index < glob.length()) {
            index = switch (glob.charAt(index)) {
                case '\\' -> index + 2;
                case '[' -> bracketClose(glob, index) + 1;
                default -> index + 1;
            };
        }
    }

    private static boolean match(String glob, String text) {
        var globAt = 0;
        var textAt = 0;
        var star = -1;
        var starText = 0;
        while (textAt < text.length()) {
            if (globAt < glob.length() && glob.charAt(globAt) == '*') {
                star = globAt++;
                starText = textAt;
            } else if (globAt < glob.length() && literalMatches(glob, globAt, text.charAt(textAt))) {
                globAt += tokenLength(glob, globAt);
                textAt++;
            } else if (star >= 0) {
                globAt = star + 1;
                textAt = ++starText;
            } else {
                return false;
            }
        }
        while (globAt < glob.length() && glob.charAt(globAt) == '*') {
            globAt++;
        }
        return globAt == glob.length();
    }

    private static int tokenLength(String glob, int index) {
        if (glob.charAt(index) == '\\' && index + 1 < glob.length()) {
            return 2;
        }
        return glob.charAt(index) == '[' ? bracketClose(glob, index) - index + 1 : 1;
    }

    private static boolean literalMatches(String glob, int index, char value) {
        var current = glob.charAt(index);
        if (current == '?') {
            return true;
        }
        if (current == '[') {
            return bracketMatches(glob, index, value);
        }
        if (current == '\\' && index + 1 < glob.length()) {
            return glob.charAt(index + 1) == value;
        }
        return current == value;
    }

    private static int bracketClose(String glob, int index) {
        var at = index + 1;
        if (at < glob.length() && (glob.charAt(at) == '!' || glob.charAt(at) == '^')) {
            at++;
        }
        if (at < glob.length() && glob.charAt(at) == ']') {
            at++;
        }
        var close = glob.indexOf(']', at);
        if (close < 0) {
            throw new IllegalArgumentException("unclosed character class in glob: " + glob);
        }
        return close;
    }

    private static boolean bracketMatches(String glob, int index, char value) {
        var close = bracketClose(glob, index);
        var at = index + 1;
        var negate = at < close && (glob.charAt(at) == '!' || glob.charAt(at) == '^');
        if (negate) {
            at++;
        }
        var matched = false;
        while (at < close) {
            var start = glob.charAt(at);
            if (at + 2 < close && glob.charAt(at + 1) == '-') {
                var end = glob.charAt(at + 2);
                if (value >= start && value <= end) {
                    matched = true;
                }
                at += 3;
            } else {
                if (value == start) {
                    matched = true;
                }
                at++;
            }
        }
        return negate != matched;
    }

    private static void requireHead(String value, String name) {
        Objects.requireNonNull(value, name);
        if (!HEAD.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    "'%s' is no full lowercase commit id (40 or 64 hex digits): %s".formatted(name, value));
        }
    }
}
