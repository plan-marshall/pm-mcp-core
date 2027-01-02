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

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.NavigableSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Supplier;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.ChangedLineSet;
import de.planmarshall.core.build.MutationFormat;
import de.planmarshall.core.build.MutationReport;
import de.planmarshall.core.build.MutationStatus;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.FindingStatus;
import de.planmarshall.core.findings.FindingType;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ResolveState;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.TransmitOutcome;
import de.planmarshall.core.spi.JobStarter;

/**
 * The opt-in mutation step of the end-of-phase verification sweep (Phase Workflows § Mutation Step): a pure step
 * decision over recorded values.
 * <p>
 * The step runs only where the project lists {@code default:mutation} in {@code final_verification} and only after the
 * other steps of the sweep passed; its prune for a change without production source is the composition rule
 * {@code no-production-delta} (deliverable 1 of the plan). A domain without a {@code mutation} verb records
 * {@code not_run}. Otherwise the step starts the verb {@code mutation} as a build job through the existing
 * {@link JobStarter} ({@code build.mutation}, the build kind): the changed lines per production file are the arguments
 * of the widened {@link JobStarter.StartRequest} (the job arguments are {@code verb=mutation} and {@code changes}, the
 * sorted files with their changed line numbers compressed into contiguous inclusive ranges as
 * {@code <path>:<start>-<end>} entries joined by commas; the server selects no tests), and the parsed result is taken
 * as a value. A path must be printable ASCII without a comma or a colon, and the joined value is bounded by the
 * request's argument value bound; a change set that breaks that grammar or the bound is answered as
 * {@code not_derived} with its reason and never reaches the request. The Java class-name grammar is not asked here; it
 * is asked where classes are rendered.
 * <p>
 * The step is non-blocking: no result of it fails the sweep or calls a remediation policy. That property is carried by
 * every filed finding's {@code blocking: false} and by a failed or indeterminate run filing nothing. Each surviving
 * mutant is
 * filed as a non-blocking finding of type {@code surviving_mutant} through the findings write seam
 * ({@link FindingFiler}, bound to the assembly's {@code FindingLedger.append}) with its file path, line, mutator, the
 * class where the report names one and its reason ({@code survived} or {@code no_coverage}); the step's result offers
 * the mutants as a value for the {@code review-code} facts. Beside the survivors the result names the changed code no
 * mutant judged by the unit the report locates: a changed line range where the report gives ranges ({@code no_mutant},
 * {@code no_viable_mutant}; no language server asked and no member derived) or a changed method where it gives class
 * and line ({@code no_mutant}, {@code no_viable_mutant}), each timed-out mutant ({@code timed_out}, never counted as
 * killed) and each excluded changed class, method, range or mutant ({@code excluded}, naming the setting or the
 * comment), each a non-blocking finding of type {@code not_mutated} carrying its {@code file_path} where known. Where
 * the changed members cannot be derived the result carries {@code not_mutated: not_derived} with its reason and never
 * an empty list.
 *
 * @since 0.1
 */
@UtilityClass
public final class MutationStep {

    /** The step id of the opt-in mutation step. */
    public static final String STEP_ID = "default:mutation";

    /** The build verb the step starts. */
    public static final String VERB = "mutation";

    /** The primitive id the job state uses for the mutation verb. */
    public static final String PRIMITIVE_ID = "build.mutation";

    /** The state id the start request names. */
    public static final String STATE_ID = "finalize.mutation";

    /** The argument name of the build verb. */
    public static final String ARGUMENT_VERB = "verb";

    /** The argument name of the changed production files and their line ranges. */
    public static final String ARGUMENT_CHANGES = "changes";

    /** The marker of a run whose changed members could not be derived. */
    public static final String NOT_DERIVED = "not_derived";

    private static boolean isPrintableAsciiPath(String path) {
        if (path.isEmpty()) {
            return false;
        }
        for (var index = 0; index < path.length(); index++) {
            var c = path.charAt(index);
            if (c < 0x20 || c > 0x7E || c == ',' || c == ':') {
                return false;
            }
        }
        return true;
    }

    private static final String CLASS_NAME = "className";
    private static final String METHOD_NAME = "methodName";

    /**
     * The decision of the step over the project's finalize configuration, the earlier sweep steps and the domain's
     * verbs.
     *
     * @since 0.1
     */
    public enum Decision {
        /** The project does not list {@code default:mutation} in {@code final_verification}. */
        NOT_CONFIGURED("not_configured"),
        /** An earlier step of the sweep failed, so the mutation step does not run. */
        EARLIER_STEP_FAILED("earlier_step_failed"),
        /** The domain has no {@code mutation} verb; the step records {@code not_run}. */
        NOT_RUN("not_run"),
        /** The step starts the mutation verb. */
        RUN("run");

        private final String wireName;

        Decision(String wireName) {
            this.wireName = wireName;
        }

        /**
         * @return the recorded name of the decision
         */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The recorded values the decision and the start read.
     *
     * @param finalVerification    the project's {@code final_verification} step list
     * @param earlierStepsPassed   whether the other steps of the sweep passed
     * @param mutationVerbSupported whether the domain's build system has a {@code mutation} verb
     * @since 0.1
     */
    public record DecisionInput(List<String> finalVerification, boolean earlierStepsPassed,
    boolean mutationVerbSupported) {

        /**
         * @throws NullPointerException if the final-verification list is {@code null}
         */
        public DecisionInput {
            finalVerification = List.copyOf(Objects.requireNonNull(finalVerification, "finalVerification"));
        }
    }

    /**
     * @param input the recorded values of the decision
     * @return the decision of the step
     * @throws NullPointerException if the input is {@code null}
     */
    public static Decision decide(DecisionInput input) {
        Objects.requireNonNull(input, "input");
        if (!input.finalVerification().contains(STEP_ID)) {
            return Decision.NOT_CONFIGURED;
        }
        if (!input.earlierStepsPassed()) {
            return Decision.EARLIER_STEP_FAILED;
        }
        if (!input.mutationVerbSupported()) {
            return Decision.NOT_RUN;
        }
        return Decision.RUN;
    }

    /**
     * The result of preparing the start request of the mutation build job.
     *
     * @since 0.1
     */
    public sealed interface RequestOutcome permits PreparedRequest, NotDerivedRequest {
    }

    /**
     * The start request was built.
     *
     * @param request the request of the mutation build job
     * @since 0.1
     */
    public record PreparedRequest(JobStarter.StartRequest request) implements RequestOutcome {

        /**
         * @throws NullPointerException if the request is {@code null}
         */
        public PreparedRequest {
            Objects.requireNonNull(request, "request");
        }
    }

    /**
     * The change list could not be turned into a start request; the reason names the rule it broke.
     *
     * @param reason why the change list is not derived, non-blank and starting with {@value #NOT_DERIVED}
     * @since 0.1
     */
    public record NotDerivedRequest(String reason) implements RequestOutcome {

        /**
         * @throws NullPointerException     if the reason is {@code null}
         * @throws IllegalArgumentException if the reason is blank or does not start with {@value #NOT_DERIVED}
         */
        public NotDerivedRequest {
            Objects.requireNonNull(reason, "reason");
            if (reason.isBlank() || !reason.startsWith(NOT_DERIVED)) {
                throw new IllegalArgumentException("the reason must name " + NOT_DERIVED);
            }
        }
    }

    /**
     * Prepares the start request of the mutation build job. It never throws for a malformed, non-ASCII or long change
     * list: a null or empty change set, a path that is not printable ASCII or holds a comma or a colon, or a joined
     * list of changed ranges longer than the argument value bound is answered as {@value #NOT_DERIVED} with its reason
     * and never reaches the argument.
     *
     * @param scopeId      the scope of the plan
     * @param changedLines the changed production lines per file; {@code null} or empty is answered not_derived
     * @return the prepared request or the not-derived refusal with its reason
     */
    public static RequestOutcome startRequest(@Nullable String scopeId, @Nullable ChangedLineSet changedLines) {
        if (changedLines == null) {
            return new NotDerivedRequest(NOT_DERIVED + ": the mutation step needs a set of changed lines");
        }
        var byFile = changedLines.changedLinesByFile();
        if (byFile.isEmpty()) {
            return new NotDerivedRequest(NOT_DERIVED + ": the mutation step needs at least one changed line");
        }
        var sorted = new TreeMap<String, NavigableSet<Integer>>();
        for (var file : byFile.entrySet()) {
            var path = file.getKey();
            if (path == null || !isPrintableAsciiPath(path)) {
                return new NotDerivedRequest(NOT_DERIVED + ": the path '" + (path == null ? "null" : path)
                        + "' is not printable ASCII without a comma or a colon");
            }
            sorted.put(path, file.getValue());
        }
        var entries = new ArrayList<String>();
        for (var file : sorted.entrySet()) {
            appendRanges(entries, file.getKey(), file.getValue());
        }
        if (entries.isEmpty()) {
            return new NotDerivedRequest(NOT_DERIVED + ": the mutation step needs at least one changed line");
        }
        var joined = String.join(",", entries);
        if (joined.length() > JobStarter.StartRequest.ARGUMENT_VALUE_MAX) {
            return new NotDerivedRequest(NOT_DERIVED + ": " + entries.size()
                    + " changed ranges exceed the argument value bound of "
                    + JobStarter.StartRequest.ARGUMENT_VALUE_MAX + " characters");
        }
        return new PreparedRequest(JobStarter.StartRequest.builder()
                .scopeId(scopeId)
                .stateId(STATE_ID)
                .primitiveId(PRIMITIVE_ID)
                .argument(ARGUMENT_VERB, VERB)
                .argument(ARGUMENT_CHANGES, joined)
                .build());
    }

    private static void appendRanges(List<String> entries, String path, @Nullable NavigableSet<Integer> lines) {
        if (lines == null || lines.isEmpty()) {
            return;
        }
        var rangeStart = -1;
        var previous = -1;
        for (var line : new TreeSet<>(lines)) {
            if (rangeStart < 0) {
                rangeStart = line;
                previous = line;
            } else if (line == previous + 1) {
                previous = line;
            } else {
                entries.add(path + ":" + rangeStart + "-" + previous);
                rangeStart = line;
                previous = line;
            }
        }
        entries.add(path + ":" + rangeStart + "-" + previous);
    }

    /**
     * @param starter      the engine port that starts the job
     * @param scopeId      the scope of the plan
     * @param changedLines the changed production lines per file
     * @return the port's answer to the start, or a refusal carrying the {@code not_derived} reason; the port is called
     *         only when the request was prepared
     * @throws NullPointerException if the starter is {@code null}
     */
    public static JobStarter.StartResult start(JobStarter starter, @Nullable String scopeId,
            @Nullable ChangedLineSet changedLines) {
        Objects.requireNonNull(starter, "starter");
        return switch (startRequest(scopeId, changedLines)) {
            case PreparedRequest(var request) -> starter.start(request);
            case NotDerivedRequest(var reason) -> new JobStarter.StartResult.Refused(reason);
        };
    }

    /**
     * The status of a parsed mutation run.
     *
     * @since 0.1
     */
    public enum RunStatus {
        /** The run completed and its result is a measurement. */
        COMPLETED("completed"),
        /** The run failed; it never fails the sweep. */
        FAILED("failed"),
        /** The run ended without a verdict; it never fails the sweep. */
        INDETERMINATE("indeterminate");

        private final String wireName;

        RunStatus(String wireName) {
            this.wireName = wireName;
        }

        /**
         * @return the recorded name of the status
         */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One changed method of a changed class, with the line range the changed lines lie in.
     *
     * @param filePath   the repository-relative path of the changed file, non-blank
     * @param className  the class of the method
     * @param methodName the name of the method
     * @param startLine  the first line of the method's range, at least 1
     * @param endLine    the last line of the method's range, at least {@code startLine}
     * @param signature  the declaration signature or JVM descriptor when known, so overloads sharing a name stay
     *                   distinct; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record ChangedMember(String filePath, String className, String methodName, int startLine, int endLine,
    @Nullable String signature) {

        /**
         * @throws NullPointerException     if the file, class or method name is {@code null}
         * @throws IllegalArgumentException if a name is blank or the range is invalid
         */
        public ChangedMember {
            Objects.requireNonNull(filePath, "filePath");
            Objects.requireNonNull(className, CLASS_NAME);
            Objects.requireNonNull(methodName, METHOD_NAME);
            if (filePath.isBlank() || className.isBlank() || methodName.isBlank()) {
                throw new IllegalArgumentException("the file, class and method names must not be blank");
            }
            if (startLine < 1 || endLine < startLine) {
                throw new IllegalArgumentException("the range must be a valid line range");
            }
        }
    }

    /**
     * The changed members derived from the document symbols of {@code pm_lsp}, the changed line ranges a report that
     * locates mutants by range is judged in, or the reason they could not be derived.
     *
     * @since 0.1
     */
    public sealed interface ChangedMembers permits DerivedMembers, RangeMembers, NotDerivedMembers {
    }

    /**
     * The changed members were derived.
     *
     * @param members the changed members, in the order of the document symbols
     * @since 0.1
     */
    public record DerivedMembers(List<ChangedMember> members) implements ChangedMembers {

        /**
         * @throws NullPointerException if the list or an element is {@code null}
         */
        public DerivedMembers {
            members = List.copyOf(Objects.requireNonNull(members, "members"));
        }
    }

    /**
     * The changed lines are known as line ranges, so no language server is asked and no member is derived.
     *
     * @param ranges the changed line ranges of the production files
     * @since 0.1
     */
    public record RangeMembers(List<ChangedRange> ranges) implements ChangedMembers {

        /**
         * @throws NullPointerException if the list or an element is {@code null}
         */
        public RangeMembers {
            ranges = List.copyOf(Objects.requireNonNull(ranges, "ranges"));
        }
    }

    /**
     * The changed members could not be derived.
     *
     * @param reason why the members could not be derived, non-blank
     * @since 0.1
     */
    public record NotDerivedMembers(String reason) implements ChangedMembers {

        /**
         * @throws NullPointerException     if the reason is {@code null}
         * @throws IllegalArgumentException if the reason is blank
         */
        public NotDerivedMembers {
            Objects.requireNonNull(reason, "reason");
            if (reason.isBlank()) {
                throw new IllegalArgumentException("the reason must not be blank");
            }
        }
    }

    /**
     * The parsed outcome of the mutation tool for one changed method.
     *
     * @param className       the class of the method
     * @param methodName      the name of the method
     * @param generatedMutants how many mutants the run generated for the method, at least 0
     * @param viableMutants   how many of them compiled and ran to an outcome, at least 0 and at most
     *                        {@code generatedMutants}
     * @param signature       the declaration signature when known, so overloads sharing a name stay distinct; {@code
     *                        null} otherwise
     * @since 0.1
     */
    @Builder
    public record MethodRun(String className, String methodName, int generatedMutants, int viableMutants,
    @Nullable String signature) {

        /**
         * @throws NullPointerException     if a name is {@code null}
         * @throws IllegalArgumentException if a name is blank or a count is invalid
         */
        public MethodRun {
            Objects.requireNonNull(className, CLASS_NAME);
            Objects.requireNonNull(methodName, METHOD_NAME);
            if (className.isBlank() || methodName.isBlank()) {
                throw new IllegalArgumentException("the class and method names must not be blank");
            }
            if (generatedMutants < 0 || viableMutants < 0 || viableMutants > generatedMutants) {
                throw new IllegalArgumentException("the mutant counts must be 0 <= viable <= generated");
            }
        }
    }

    /**
     * A changed class, method, range or mutant the project's own mutation configuration or a comment excluded from the
     * run. The setting, the comment or both may be absent (the status alone when both are absent); the file path is
     * known where the report names one.
     *
     * @param target   the class, {@code class#method}, {@code class#method} with a signature or descriptor, file path
     *                 or {@code path:start-end} entry that was excluded, non-blank; a per-mutant exclusion keeps its
     *                 method descriptor or location, while a broad class or method target names a configuration
     *                 exclusion
     * @param filePath the repository-relative path of the excluded file where known; {@code null} otherwise
     * @param setting  the configuration setting that excluded it, non-blank when present; {@code null} otherwise
     * @param comment  the comment that excluded it, non-blank when present; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record Exclusion(String target, @Nullable String filePath, @Nullable String setting,
    @Nullable String comment) {

        /**
         * @throws NullPointerException     if the target is {@code null}
         * @throws IllegalArgumentException if the target or a present file path, setting or comment is blank
         */
        public Exclusion {
            Objects.requireNonNull(target, "target");
            if (target.isBlank()) {
                throw new IllegalArgumentException("the target must not be blank");
            }
            if (filePath != null && filePath.isBlank()) {
                throw new IllegalArgumentException("the file path must not be blank");
            }
            if (setting != null && setting.isBlank()) {
                throw new IllegalArgumentException("the setting must not be blank");
            }
            if (comment != null && comment.isBlank()) {
                throw new IllegalArgumentException("the comment must not be blank");
            }
        }
    }

    /**
     * The parsed mutant counts of one changed line range.
     *
     * @param filePath        the repository-relative path of the changed file, non-blank
     * @param startLine       the first line of the range, at least 1
     * @param endLine         the last line of the range, at least {@code startLine}
     * @param generatedMutants how many mutants the run generated for the range, at least 0
     * @param viableMutants   how many of them compiled and ran to an outcome, at least 0 and at most
     *                        {@code generatedMutants}
     * @since 0.1
     */
    @Builder
    public record RangeRun(String filePath, int startLine, int endLine, int generatedMutants, int viableMutants) {

        /**
         * @throws NullPointerException     if the file path is {@code null}
         * @throws IllegalArgumentException if the file path is blank, the range is invalid or a count is invalid
         */
        public RangeRun {
            Objects.requireNonNull(filePath, "filePath");
            if (filePath.isBlank()) {
                throw new IllegalArgumentException("the file path must not be blank");
            }
            if (startLine < 1 || endLine < startLine) {
                throw new IllegalArgumentException("the range must be a valid line range");
            }
            if (generatedMutants < 0 || viableMutants < 0 || viableMutants > generatedMutants) {
                throw new IllegalArgumentException("the mutant counts must be 0 <= viable <= generated");
            }
        }
    }

    /**
     * The parsed result of one mutation run, taken as a value.
     *
     * @param status           the status of the run
     * @param killedMutants    the killed count the build tool reported, including any timed-out mutant it counted as
     *                         killed (the PIT killed count includes them); {@link #complete} subtracts every timed-out
     *                         mutant from this figure
     * @param survivingMutants the surviving mutants of the run, each with its file, line, mutator, optional class and
     *                         reason
     * @param timedOutMutants  the mutants that timed out; they are never counted as killed
     * @param methodRuns       the per-method mutant counts of the tool
     * @param rangeRuns        the per-range mutant counts of the tool
     * @param exclusions       the changed classes, methods, ranges or mutants the project's mutation configuration
     *                         excluded
     * @param changedMembers   the changed members or changed ranges, or the reason they are not derived
     * @since 0.1
     */
    @Builder
    public record MutationRun(RunStatus status, int killedMutants, List<SurvivingMutant> survivingMutants,
    List<TimedOutMutant> timedOutMutants, List<MethodRun> methodRuns, List<RangeRun> rangeRuns,
    List<Exclusion> exclusions, ChangedMembers changedMembers) {

        /**
         * @throws NullPointerException     if a component or an element is {@code null}
         * @throws IllegalArgumentException if the killed count is negative
         */
        public MutationRun {
            Objects.requireNonNull(status, "status");
            if (killedMutants < 0) {
                throw new IllegalArgumentException("killedMutants must not be negative");
            }
            survivingMutants = List.copyOf(Objects.requireNonNull(survivingMutants, "survivingMutants"));
            timedOutMutants = List.copyOf(Objects.requireNonNull(timedOutMutants, "timedOutMutants"));
            methodRuns = List.copyOf(Objects.requireNonNull(methodRuns, "methodRuns"));
            rangeRuns = List.copyOf(Objects.requireNonNull(rangeRuns, "rangeRuns"));
            exclusions = List.copyOf(Objects.requireNonNull(exclusions, "exclusions"));
            Objects.requireNonNull(changedMembers, "changedMembers");
        }
    }

    /**
     * The kinds of changed code no mutation run judged, each a non-blocking finding of type {@code not_mutated}.
     *
     * @since 0.1
     */
    public enum NotMutatedKind {
        /** The run generated no mutant for the changed unit (method or range). */
        NO_MUTANT("no_mutant"),
        /** The run generated mutants, but none compiled and ran to an outcome. */
        NO_VIABLE_MUTANT("no_viable_mutant"),
        /** A mutant timed out; it is never counted as killed. */
        TIMED_OUT("timed_out"),
        /** The project's mutation configuration or a comment excluded the changed unit or mutant. */
        EXCLUDED("excluded"),
        /** The changed members could not be derived; the entry carries the reason and no class or method. */
        NOT_DERIVED(MutationStep.NOT_DERIVED);

        private final String wireName;

        NotMutatedKind(String wireName) {
            this.wireName = wireName;
        }

        /**
         * @return the marker of the kind in the result and the section
         */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One changed class, method, range or mutant no mutation run judged, or the marker that the changed members could
     * not be derived.
     *
     * @param kind       the kind of the entry
     * @param filePath   the repository-relative path of the target where known; {@code null} for a class-level
     *                   exclusion without a file path and for the {@code not_derived} marker
     * @param className  the class of the target; {@code null} for a range-based entry and for the {@code not_derived}
     *                   marker
     * @param methodName the method of the target; {@code null} for a class-level or range-based entry
     * @param line       the line of a timed-out mutant, the start line of a changed or excluded method, or the first
     *                   line of a changed or excluded range; {@code null} otherwise
     * @param endLine    the last line of a changed range for a range-based entry; {@code null} otherwise
     * @param mutator    the mutator of a timed-out mutant; {@code null} otherwise
     * @param setting    the configuration setting of an exclusion; {@code null} otherwise
     * @param comment    the comment of an exclusion; {@code null} otherwise
     * @param reason     the reason the changed members could not be derived; {@code null} unless the kind is
     *                   {@link NotMutatedKind#NOT_DERIVED}
     * @param signature  the declaration signature of a changed method when known; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record NotMutated(NotMutatedKind kind, @Nullable String filePath, @Nullable String className,
    @Nullable String methodName, @Nullable Integer line, @Nullable Integer endLine, @Nullable String mutator,
    @Nullable String setting, @Nullable String comment, @Nullable String reason, @Nullable String signature) {

        /**
         * @throws NullPointerException if the kind is {@code null}, or neither the class nor the file path is present
         *                              for a kind other than {@link NotMutatedKind#NOT_DERIVED}
         */
        public NotMutated {
            Objects.requireNonNull(kind, "kind");
            if (kind != NotMutatedKind.NOT_DERIVED && className == null && filePath == null) {
                throw new NullPointerException("className or filePath");
            }
        }

        /**
         * @return the method target: {@code className#signature} when a signature is known, else
         *         {@code className#methodName}; for an entry without a class, the {@link #target()}
         */
        public String methodTarget() {
            if (className == null) {
                return target();
            }
            var name = methodName == null ? "" : methodName;
            if (signature != null && !signature.isBlank()) {
                var shown = signature.startsWith(name) ? signature : name + signature;
                return className + "#" + shown;
            }
            return className + "#" + name;
        }

        /**
         * @return the rendered target: a class or method target prefixed by the file path when known, or a range
         *         unit as {@code file:start-end}
         */
        public String target() {
            if (className != null) {
                var base = methodName == null ? className : methodTarget();
                var located = line == null ? base : base + ":" + line;
                return filePath == null ? located : filePath + " " + located;
            }
            if (filePath != null) {
                if (line == null) {
                    return filePath;
                }
                return filePath + ":" + line + (endLine == null ? "" : "-" + endLine);
            }
            return "";
        }
    }

    /**
     * The findings write seam of the step: the assembly binds it to {@code FindingLedger.append} of
     * {@code core.store}. The filer runs inside the caller's transaction: a fault it throws propagates to the caller so
     * the transaction fails rather than losing a finding, while the step's result never blocks and never fails the
     * sweep.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface FindingFiler {

        /**
         * @param finding the finding to file; non-blocking and of source {@code mutation}
         * @throws RuntimeException if the seam refuses the record; the caller's transaction owns the failure
         */
        void file(Finding finding);
    }

    /**
     * The mutants offered as a value for the {@code review-code} facts of the self-review.
     *
     * @param survivingMutants the surviving mutants
     * @param notMutated       the changed code no mutant judged
     * @param notDerivedReason the reason the changed members could not be derived; {@code null} otherwise
     * @since 0.1
     */
    public record ReviewCodeFacts(List<SurvivingMutant> survivingMutants, List<NotMutated> notMutated,
    @Nullable String notDerivedReason) {
    }

    /**
     * The result of the step: its status, the surviving mutants, the changed code no mutant judged, the killed count
     * (timed-out mutants excluded) and the findings filed. The step is non-blocking: every filed finding carries
     * {@code blocking: false}, and a failed or indeterminate run files nothing.
     *
     * @param status           the status of the run
     * @param survivingMutants the surviving mutants of the run
     * @param notMutated       the changed code no mutant judged
     * @param killedMutants    the killed count with timed-out mutants never counted as killed
     * @param notDerivedReason the reason the changed members could not be derived; {@code null} otherwise
     * @param findings         the non-blocking findings filed through the seam
     * @since 0.1
     */
    @Builder
    public record Result(RunStatus status, List<SurvivingMutant> survivingMutants, List<NotMutated> notMutated,
    int killedMutants, @Nullable String notDerivedReason, List<Finding> findings) {

        /**
         * @throws NullPointerException if the status or a list is {@code null}
         */
        public Result {
            Objects.requireNonNull(status, "status");
            survivingMutants = List.copyOf(Objects.requireNonNull(survivingMutants, "survivingMutants"));
            notMutated = List.copyOf(Objects.requireNonNull(notMutated, "notMutated"));
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
        }

        /**
         * @return the mutants offered as a value for the {@code review-code} facts
         */
        public ReviewCodeFacts reviewCodeFacts() {
            return new ReviewCodeFacts(survivingMutants, notMutated, notDerivedReason);
        }
    }

    /**
     * Converts one parsed mutation report into the parsed run of deliverable 1: the one conversion between
     * {@link MutationReport} and {@link MutationRun}.
     * <p>
     * Every surviving mutant becomes a {@link SurvivingMutant} with its file, line, mutator, the class where the report
     * names one and its reason ({@code survived} or {@code no_coverage}); every timed-out mutant a
     * {@link TimedOutMutant}, its count left in the tool's killed figure because {@link #complete} subtracts the
     * timed-out list from that figure. Every ignored mutant becomes an {@link Exclusion} naming the report's reason as
     * the comment (or the status alone when the report gives none). The file path of a survivor, timed-out mutant or
     * exclusion is the matching {@link ChangedMember#filePath()} when the report locates a mutant by class, method and
     * signature, falling back to the report's {@code sourceFile} when no member matches or when several distinct
     * member paths match ambiguously, so a PIT basename such as {@code Calculator.java} resolves through the changed
     * member and an unresolvable basename stays as the report names it. Signatures match by their normalized parameter
     * types whether they are JVM descriptors such as {@code (II)I} or source declarations such as {@code add(int,int)},
     * so a changed-member derivation may supply either and a PIT mutant is never called {@code no_mutant} because the
     * two notations differ. Mutants that compiled and ran to an outcome —
     * killed, survived, no coverage and timed out — count as viable; non-viable and ignored mutants count as generated
     * but not viable for the unit the report locates a mutant by: a {@link MethodRun} per class, method and signature
     * for a class-and-line report, or a {@link RangeRun} per changed range of {@link RangeMembers} for a line-range
     * report, joining each mutant to the changed range its line span intersects after normalizing an equivalent
     * relative path on both sides. A changed range without a mutant has a {@code 0/0} range run, so {@link #complete}
     * reports it as {@code no_mutant}; a range with generated mutants but none viable is {@code no_viable_mutant}. The
     * run is {@link RunStatus#COMPLETED}; the parsing refusal is a {@code failed_unparsed} job fate outside this
     * conversion, never an all-killed run.
     *
     * @param report         the parsed mutation report
     * @param changedMembers the changed members or changed ranges of the plan, as the step derived them
     * @return the completed mutation run
     * @throws NullPointerException if an argument is {@code null}
     */
    public static MutationRun fromReport(MutationReport report, ChangedMembers changedMembers) {
        Objects.requireNonNull(report, "report");
        Objects.requireNonNull(changedMembers, "changedMembers");
        var survivors = new ArrayList<SurvivingMutant>();
        var timedOut = new ArrayList<TimedOutMutant>();
        var exclusions = new ArrayList<Exclusion>();
        for (var mutant : report.mutants()) {
            var filePath = resolveFilePath(mutant, changedMembers);
            switch (mutant.status()) {
                case SURVIVED, NO_COVERAGE -> survivors.add(new SurvivingMutant(filePath, mutant.line(),
                        mutant.mutator(), mutant.className(),
                        mutant.status() == MutationStatus.SURVIVED
                                ? SurvivingMutant.Reason.SURVIVED : SurvivingMutant.Reason.NO_COVERAGE));
                case TIMED_OUT -> timedOut.add(new TimedOutMutant(filePath, mutant.line(), mutant.mutator(),
                        mutant.className()));
                case IGNORED -> exclusions.add(exclusionFor(mutant, report.format(), filePath));
                case KILLED, NON_VIABLE -> {
                    // Counted in the tool's killed figure or in the unit counts, not listed individually here.
                }
            }
        }
        var methodRuns = report.format().locatesBy() == MutationFormat.LocatesBy.CLASS_AND_LINE
                ? methodRuns(report.mutants(), changedMembers) : List.<MethodRun>of();
        var rangeRuns = List.<RangeRun>of();
        if (report.format().locatesBy() == MutationFormat.LocatesBy.LINE_RANGE
                && changedMembers instanceof RangeMembers(var ranges)) {
            rangeRuns = rangeRuns(report.mutants(), ranges);
        }
        return MutationRun.builder()
                .status(RunStatus.COMPLETED)
                .killedMutants(report.killedMutants())
                .survivingMutants(survivors)
                .timedOutMutants(timedOut)
                .methodRuns(methodRuns)
                .rangeRuns(rangeRuns)
                .exclusions(exclusions)
                .changedMembers(changedMembers)
                .build();
    }

    private static String resolveFilePath(MutationReport.Mutant mutant, ChangedMembers changedMembers) {
        if (!(changedMembers instanceof DerivedMembers(var members)) || mutant.className() == null) {
            return mutant.filePath();
        }
        var paths = new LinkedHashSet<String>();
        for (var member : members) {
            if (matchesMutantMember(member, mutant)) {
                paths.add(member.filePath());
            }
        }
        if (paths.size() == 1) {
            return paths.iterator().next();
        }
        if (!paths.isEmpty()) {
            return mutant.filePath();
        }
        var classPaths = new LinkedHashSet<String>();
        for (var member : members) {
            if (member.className().equals(mutant.className())) {
                classPaths.add(member.filePath());
            }
        }
        return classPaths.size() == 1 ? classPaths.iterator().next() : mutant.filePath();
    }

    private static boolean matchesMutantMember(ChangedMember member, MutationReport.Mutant mutant) {
        if (!member.className().equals(mutant.className())) {
            return false;
        }
        if (mutant.methodName() != null && !member.methodName().equals(mutant.methodName())) {
            return false;
        }
        return signatureMatches(member.signature(), mutant.signature());
    }

    private static List<MethodRun> methodRuns(List<MutationReport.Mutant> mutants, ChangedMembers changedMembers) {
        var members = changedMembers instanceof DerivedMembers(var derived) ? derived : List.<ChangedMember>of();
        var counts = new LinkedHashMap<MethodKey, int[]>();
        for (var mutant : mutants) {
            var className = mutant.className();
            var methodName = mutant.methodName();
            if (className == null || methodName == null) {
                continue;
            }
            var key = methodKey(className, methodName, mutant, members);
            var tally = counts.computeIfAbsent(key, _ -> new int[2]);
            tally[0]++;
            if (viable(mutant.status())) {
                tally[1]++;
            }
        }
        var runs = new ArrayList<MethodRun>();
        for (var entry : counts.entrySet()) {
            var key = entry.getKey();
            var tally = entry.getValue();
            runs.add(MethodRun.builder()
                    .className(key.className())
                    .methodName(key.methodName())
                    .signature(key.signature())
                    .generatedMutants(tally[0])
                    .viableMutants(tally[1])
                    .build());
        }
        return runs;
    }

    private static MethodKey methodKey(String className, String methodName, MutationReport.Mutant mutant,
            List<ChangedMember> members) {
        var owner = lambdaOwner(methodName);
        if (owner != null) {
            for (var member : members) {
                if (member.className().equals(className)
                        && member.methodName().equals(owner)
                        && mutant.line() >= member.startLine()
                        && mutant.line() <= member.endLine()) {
                    return new MethodKey(member.className(), member.methodName(), member.signature());
                }
            }
        }
        return new MethodKey(className, methodName, mutant.signature());
    }

    private static @Nullable String lambdaOwner(String methodName) {
        if (!methodName.startsWith(LAMBDA_PREFIX)) {
            return null;
        }
        var end = methodName.indexOf('$', LAMBDA_PREFIX.length());
        return end <= LAMBDA_PREFIX.length() ? null : methodName.substring(LAMBDA_PREFIX.length(), end);
    }

    private static List<RangeRun> rangeRuns(List<MutationReport.Mutant> mutants, List<ChangedRange> ranges) {
        var runs = new ArrayList<RangeRun>();
        for (var range : ranges) {
            var rangePath = normalizePath(range.filePath());
            int generated = 0;
            int viable = 0;
            for (var mutant : mutants) {
                if (mutantIntersects(mutant, range, rangePath)) {
                    generated++;
                    if (viable(mutant.status())) {
                        viable++;
                    }
                }
            }
            runs.add(new RangeRun(range.filePath(), range.startLine(), range.endLine(), generated, viable));
        }
        return runs;
    }

    private static boolean mutantIntersects(MutationReport.Mutant mutant, ChangedRange range, String rangePath) {
        if (!normalizePath(mutant.filePath()).equals(rangePath)) {
            return false;
        }
        int mutantEnd = mutant.endLine() == null ? mutant.line() : mutant.endLine();
        return mutant.line() <= range.endLine() && mutantEnd >= range.startLine();
    }

    private static boolean viable(MutationStatus status) {
        return switch (status) {
            case KILLED, SURVIVED, NO_COVERAGE, TIMED_OUT -> true;
            case NON_VIABLE, IGNORED -> false;
        };
    }

    private static String normalizePath(String path) {
        var normalized = path.replace('\\', '/');
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        return normalized;
    }

    private static Exclusion exclusionFor(MutationReport.Mutant mutant, MutationFormat format, String filePath) {
        String target;
        if (format.locatesBy() == MutationFormat.LocatesBy.CLASS_AND_LINE) {
            if (mutant.className() != null && mutant.methodName() != null) {
                target = preciseMethodTarget(mutant.className(), mutant.methodName(), mutant.signature(),
                        mutant.line());
            } else if (mutant.className() != null) {
                target = mutant.className();
            } else {
                target = filePath;
            }
        } else {
            int end = mutant.endLine() == null ? mutant.line() : mutant.endLine();
            target = filePath + ":" + mutant.line() + "-" + end;
        }
        return Exclusion.builder()
                .target(target)
                .filePath(filePath)
                .comment(mutant.exclusionReason())
                .build();
    }

    private static String preciseMethodTarget(String className, String methodName, @Nullable String signature,
            int line) {
        var base = className + "#" + methodWithSignature(methodName, signature);
        return signature == null || signature.isBlank() ? base + ":" + line : base;
    }

    private static String methodWithSignature(String methodName, @Nullable String signature) {
        if (signature == null || signature.isBlank()) {
            return methodName;
        }
        return signature.startsWith(methodName) ? signature : methodName + signature;
    }

    private static final String LAMBDA_PREFIX = "lambda$";

    private record MethodKey(String className, String methodName, @Nullable String signature) {
    }

    /**
     * Completes the step over the parsed run: computes the not-mutated entries and files every surviving mutant and
     * every not-mutated entry as a non-blocking finding through the seam. A run that failed or is indeterminate files
     * nothing and never fails the sweep.
     *
     * @param run        the parsed run
     * @param findingIds the supplier of finding ids
     * @param filer      the findings write seam
     * @param createdAt  the instant the findings were created
     * @return the step's result
     * @throws NullPointerException if an argument is {@code null}
     * @throws RuntimeException     if the findings write seam throws; the caller's transaction fails rather than
     *                              losing a finding, while the step's result is never blocking
     */
    public static Result complete(MutationRun run, Supplier<String> findingIds, FindingFiler filer, Instant createdAt) {
        Objects.requireNonNull(run, "run");
        Objects.requireNonNull(findingIds, "findingIds");
        Objects.requireNonNull(filer, "filer");
        Objects.requireNonNull(createdAt, "createdAt");
        var killed = killedCount(run);
        if (run.status() != RunStatus.COMPLETED) {
            var notDerived = notDerivedReason(run.changedMembers());
            var markers = notDerived == null ? List.<NotMutated>of()
                    : List.of(NotMutated.builder().kind(NotMutatedKind.NOT_DERIVED).reason(notDerived).build());
            return Result.builder()
                    .status(run.status())
                    .survivingMutants(List.of())
                    .notMutated(markers)
                    .killedMutants(killed)
                    .notDerivedReason(notDerived)
                    .findings(List.of())
                    .build();
        }
        var notMutated = classify(run);
        var findings = fileFindings(run, notMutated, findingIds, filer, createdAt);
        return Result.builder()
                .status(run.status())
                .survivingMutants(run.survivingMutants())
                .notMutated(notMutated)
                .killedMutants(killed)
                .notDerivedReason(notDerivedReason(run.changedMembers()))
                .findings(findings)
                .build();
    }

    private static int killedCount(MutationRun run) {
        return Math.max(0, run.killedMutants() - run.timedOutMutants().size());
    }

    private static @Nullable String notDerivedReason(ChangedMembers members) {
        return members instanceof NotDerivedMembers(var reason) ? reason : null;
    }

    private static List<NotMutated> classify(MutationRun run) {
        var notMutated = new ArrayList<NotMutated>();
        var consumed = new LinkedHashSet<Integer>();
        switch (run.changedMembers()) {
            case NotDerivedMembers(var reason) -> notMutated.add(notDerivedEntry(reason));
            case DerivedMembers(var members) -> collectDerived(run, members, consumed, notMutated);
            case RangeMembers(var ranges) -> collectRanges(run, ranges, consumed, notMutated);
        }
        collectUnmatchedExclusions(run.exclusions(), consumed, notMutated);
        for (var mutant : run.timedOutMutants()) {
            notMutated.add(timedOutEntry(mutant));
        }
        return notMutated;
    }

    private static void collectDerived(MutationRun run, List<ChangedMember> members, Set<Integer> consumed,
            List<NotMutated> notMutated) {
        for (var member : members) {
            addMemberExclusionOrClassification(run, member, consumed, notMutated);
        }
    }

    private static void collectRanges(MutationRun run, List<ChangedRange> ranges, Set<Integer> consumed,
            List<NotMutated> notMutated) {
        for (var range : ranges) {
            addRangeExclusionOrClassification(run, range, consumed, notMutated);
        }
    }

    private static void collectUnmatchedExclusions(List<Exclusion> exclusions, Set<Integer> consumed,
            List<NotMutated> notMutated) {
        for (var index = 0; index < exclusions.size(); index++) {
            if (!consumed.contains(index)) {
                notMutated.add(unmatchedExclusion(exclusions.get(index)));
            }
        }
    }

    private static void addMemberExclusionOrClassification(MutationRun run, ChangedMember member,
            Set<Integer> consumed, List<NotMutated> notMutated) {
        var exclusion = exclusionFor(run.exclusions(), member, consumed);
        if (exclusion.isPresent()) {
            notMutated.add(excluded(member, exclusion.get()));
        } else {
            classifyMethod(run.methodRuns(), member, notMutated);
        }
    }

    private static void addRangeExclusionOrClassification(MutationRun run, ChangedRange range,
            Set<Integer> consumed, List<NotMutated> notMutated) {
        var exclusion = exclusionForRange(run.exclusions(), range, consumed);
        if (exclusion.isPresent()) {
            notMutated.add(excludedRange(range, exclusion.get()));
        } else {
            classifyRange(run.rangeRuns(), range, notMutated);
        }
    }

    private static NotMutated unmatchedExclusion(Exclusion exclusion) {
        var target = exclusion.target();
        var hash = target.indexOf('#');
        if (hash >= 0) {
            return methodExclusion(exclusion, target, hash);
        }
        return otherExclusion(exclusion, target);
    }

    private static NotMutated methodExclusion(Exclusion exclusion, String target, int hash) {
        var builder = NotMutated.builder()
                .kind(NotMutatedKind.EXCLUDED)
                .filePath(exclusion.filePath())
                .setting(exclusion.setting())
                .comment(exclusion.comment())
                .className(target.substring(0, hash));
        var methodPart = target.substring(hash + 1);
        @Nullable Integer lineSuffix = null;
        var colon = methodPart.indexOf(':');
        if (colon > 0) {
            var parsed = positiveIntOrNull(methodPart.substring(colon + 1));
            if (parsed.isPresent()) {
                lineSuffix = parsed.get();
                methodPart = methodPart.substring(0, colon);
            }
        }
        var paren = methodPart.indexOf('(');
        if (paren > 0) {
            builder.methodName(methodPart.substring(0, paren));
            builder.signature(methodPart.substring(paren));
        } else {
            builder.methodName(methodPart);
        }
        if (lineSuffix != null) {
            builder.line(lineSuffix);
        }
        return builder.build();
    }

    private static NotMutated otherExclusion(Exclusion exclusion, String target) {
        var builder = NotMutated.builder()
                .kind(NotMutatedKind.EXCLUDED)
                .filePath(exclusion.filePath())
                .setting(exclusion.setting())
                .comment(exclusion.comment());
        var filePath = exclusion.filePath();
        var range = parseRangeTarget(target);
        if (range.isPresent()) {
            var parsedRange = range.get();
            builder.filePath(filePath == null ? parsedRange.path() : filePath);
            builder.line(parsedRange.startLine());
            builder.endLine(parsedRange.endLine());
        } else if (filePath == null || !normalizePath(filePath).equals(normalizePath(target))) {
            builder.className(target);
        }
        return builder.build();
    }

    private static Optional<RangeTarget> parseRangeTarget(String target) {
        var colon = target.lastIndexOf(':');
        if (colon <= 0 || colon == target.length() - 1) {
            return Optional.empty();
        }
        var range = target.substring(colon + 1);
        var dash = range.indexOf('-');
        if (dash <= 0 || range.indexOf('-', dash + 1) >= 0) {
            return Optional.empty();
        }
        var start = positiveIntOrNull(range.substring(0, dash));
        var end = positiveIntOrNull(range.substring(dash + 1));
        if (start.isEmpty() || end.isEmpty() || end.get() < start.get()) {
            return Optional.empty();
        }
        return Optional.of(new RangeTarget(target.substring(0, colon), start.get(), end.get()));
    }

    private static Optional<Integer> positiveIntOrNull(String value) {
        try {
            int parsed = Integer.parseInt(value);
            return parsed >= 1 ? Optional.of(parsed) : Optional.empty();
        } catch (NumberFormatException _) {
            return Optional.empty();
        }
    }

    private record RangeTarget(String path, int startLine, int endLine) {
    }

    private static NotMutated notDerivedEntry(String reason) {
        return NotMutated.builder()
                .kind(NotMutatedKind.NOT_DERIVED)
                .reason(reason)
                .build();
    }

    private static NotMutated timedOutEntry(TimedOutMutant mutant) {
        return NotMutated.builder()
                .kind(NotMutatedKind.TIMED_OUT)
                .filePath(mutant.filePath())
                .className(mutant.className())
                .line(mutant.line())
                .mutator(mutant.mutator())
                .build();
    }

    private static void classifyMethod(List<MethodRun> runs, ChangedMember member, List<NotMutated> notMutated) {
        var compatible = runs.stream().filter(run -> run.className().equals(member.className())
                && run.methodName().equals(member.methodName())
                && signatureMatches(member.signature(), run.signature())).toList();
        var generated = compatible.stream().mapToInt(MethodRun::generatedMutants).sum();
        var viable = compatible.stream().mapToInt(MethodRun::viableMutants).sum();
        if (generated == 0) {
            notMutated.add(methodEntry(NotMutatedKind.NO_MUTANT, member));
        } else if (viable == 0) {
            notMutated.add(methodEntry(NotMutatedKind.NO_VIABLE_MUTANT, member));
        }
    }

    private static void classifyRange(List<RangeRun> runs, ChangedRange range, List<NotMutated> notMutated) {
        var rangeRun = rangeRunFor(runs, range);
        var generated = rangeRun.map(RangeRun::generatedMutants).orElse(0);
        var viable = rangeRun.map(RangeRun::viableMutants).orElse(0);
        if (generated == 0) {
            notMutated.add(rangeEntry(NotMutatedKind.NO_MUTANT, range));
        } else if (viable == 0) {
            notMutated.add(rangeEntry(NotMutatedKind.NO_VIABLE_MUTANT, range));
        }
    }

    private static NotMutated methodEntry(NotMutatedKind kind, ChangedMember member) {
        return NotMutated.builder()
                .kind(kind)
                .filePath(member.filePath())
                .className(member.className())
                .methodName(member.methodName())
                .line(member.startLine())
                .signature(member.signature())
                .build();
    }

    private static NotMutated rangeEntry(NotMutatedKind kind, ChangedRange range) {
        return NotMutated.builder()
                .kind(kind)
                .filePath(range.filePath())
                .line(range.startLine())
                .endLine(range.endLine())
                .build();
    }

    private static NotMutated excluded(ChangedMember member, Exclusion exclusion) {
        return NotMutated.builder()
                .kind(NotMutatedKind.EXCLUDED)
                .filePath(exclusion.filePath() == null ? member.filePath() : exclusion.filePath())
                .className(member.className())
                .methodName(member.methodName())
                .line(member.startLine())
                .signature(member.signature())
                .setting(exclusion.setting())
                .comment(exclusion.comment())
                .build();
    }

    private static NotMutated excludedRange(ChangedRange range, Exclusion exclusion) {
        return NotMutated.builder()
                .kind(NotMutatedKind.EXCLUDED)
                .filePath(exclusion.filePath() == null ? range.filePath() : exclusion.filePath())
                .line(range.startLine())
                .endLine(range.endLine())
                .setting(exclusion.setting())
                .comment(exclusion.comment())
                .build();
    }

    private static List<Finding> fileFindings(MutationRun run, List<NotMutated> notMutated,
            Supplier<String> findingIds, FindingFiler filer, Instant createdAt) {
        var findings = new ArrayList<Finding>();
        for (var mutant : run.survivingMutants()) {
            var finding = building(findingIds.get(), createdAt, FindingType.SURVIVING_MUTANT,
                    survivorSummary(mutant), mutant.line(), mutant.filePath())
                    .build();
            filer.file(finding);
            findings.add(finding);
        }
        for (var entry : notMutated) {
            if (entry.kind() == NotMutatedKind.NOT_DERIVED) {
                continue;
            }
            var finding = building(findingIds.get(), createdAt, FindingType.NOT_MUTATED, summaryOf(entry),
                    entry.line(), entry.filePath())
                    .build();
            filer.file(finding);
            findings.add(finding);
        }
        return findings;
    }

    private static Optional<Exclusion> exclusionFor(List<Exclusion> exclusions, ChangedMember member,
            Set<Integer> consumed) {
        var classTarget = member.className();
        var methodTarget = member.className() + "#" + member.methodName();
        var preciseMethodTarget = member.className() + "#"
                + methodWithSignature(member.methodName(), member.signature());
        for (var index = 0; index < exclusions.size(); index++) {
            var exclusion = exclusions.get(index);
            if (matchesMemberTarget(exclusion.target(), member, classTarget, methodTarget, preciseMethodTarget)) {
                consumed.add(index);
                return Optional.of(exclusion);
            }
        }
        return Optional.empty();
    }

    private static boolean matchesMemberTarget(String target, ChangedMember member, String classTarget,
            String methodTarget, String preciseMethodTarget) {
        if (target.equals(classTarget) || target.equals(methodTarget)) {
            return true;
        }
        if (target.startsWith(methodTarget + ":")) {
            var line = positiveIntOrNull(target.substring(methodTarget.length() + 1));
            if (line.isPresent() && line.get() >= member.startLine() && line.get() <= member.endLine()) {
                return true;
            }
        }
        if (member.signature() != null) {
            return target.equals(preciseMethodTarget);
        }
        return target.startsWith(methodTarget + "(");
    }

    private static Optional<Exclusion> exclusionForRange(List<Exclusion> exclusions, ChangedRange range,
            Set<Integer> consumed) {
        var path = normalizePath(range.filePath());
        var entry = normalizePath(range.entry());
        for (var index = 0; index < exclusions.size(); index++) {
            var exclusion = exclusions.get(index);
            var target = normalizePath(exclusion.target());
            if (target.equals(path) || target.equals(entry)) {
                consumed.add(index);
                return Optional.of(exclusion);
            }
        }
        return Optional.empty();
    }

    private static Optional<RangeRun> rangeRunFor(List<RangeRun> runs, ChangedRange range) {
        return runs.stream().filter(run -> run.filePath().equals(range.filePath())
                && run.startLine() == range.startLine()
                && run.endLine() == range.endLine()).findFirst();
    }

    private static boolean signatureMatches(@Nullable String memberSignature, @Nullable String runSignature) {
        if (memberSignature == null || runSignature == null || memberSignature.equals(runSignature)) {
            return true;
        }
        var memberKey = parameterKey(memberSignature);
        var runKey = parameterKey(runSignature);
        return memberKey != null && memberKey.equals(runKey);
    }

    /**
     * The parameter type key of a method signature, whether it is a JVM descriptor such as {@code (II)I} or a source
     * declaration such as {@code add(int, int)}. The return type and method name are not part of the key, because an
     * overload is decided by its parameters. {@code null} when the text is not a readable signature.
     */
    private static @Nullable String parameterKey(String signature) {
        var trimmed = signature.strip();
        if (trimmed.startsWith("(")) {
            var close = trimmed.indexOf(')');
            return close < 0 ? null : descriptorKey(trimmed.substring(1, close));
        }
        var open = trimmed.indexOf('(');
        var close = trimmed.lastIndexOf(')');
        if (open < 0 || close <= open) {
            return null;
        }
        var parameters = trimmed.substring(open + 1, close).strip();
        if (parameters.isEmpty()) {
            return "";
        }
        var keys = new ArrayList<String>();
        for (var parameter : splitParameters(parameters)) {
            var key = sourceTypeDescriptor(parameter);
            if (key == null) {
                return null;
            }
            keys.add(key);
        }
        return String.join(",", keys);
    }

    private static @Nullable String descriptorKey(String descriptor) {
        var keys = new ArrayList<String>();
        var index = 0;
        while (index < descriptor.length()) {
            var start = index;
            while (index < descriptor.length() && descriptor.charAt(index) == '[') {
                index++;
            }
            if (index >= descriptor.length()) {
                return null;
            }
            var type = descriptor.charAt(index);
            if (type == 'L') {
                var end = descriptor.indexOf(';', index);
                if (end <= index + 1) {
                    return null;
                }
                index = end + 1;
            } else if ("ZBCSIJFD".indexOf(type) >= 0) {
                index++;
            } else {
                return null;
            }
            keys.add(descriptor.substring(start, index));
        }
        return String.join(",", keys);
    }

    private static List<String> splitParameters(String parameters) {
        var parts = new ArrayList<String>();
        var depth = 0;
        var start = 0;
        for (var index = 0; index < parameters.length(); index++) {
            var character = parameters.charAt(index);
            if (character == '<') {
                depth++;
            } else if (character == '>' && depth > 0) {
                depth--;
            } else if (character == ',' && depth == 0) {
                parts.add(parameters.substring(start, index));
                start = index + 1;
            }
        }
        parts.add(parameters.substring(start));
        return parts;
    }

    private static @Nullable String sourceTypeDescriptor(String rawType) {
        var type = rawType.strip();
        if (type.startsWith("final ")) {
            type = type.substring("final ".length()).strip();
        }
        var arrays = 0;
        while (type.endsWith("[]") || type.endsWith("...")) {
            arrays++;
            type = type.endsWith("[]") ? type.substring(0, type.length() - 2).strip()
                    : type.substring(0, type.length() - 3).strip();
        }
        type = stripGenerics(type).strip();
        if (type.isEmpty()) {
            return null;
        }
        String base;
        if (type.startsWith("[") || type.startsWith("L") && type.endsWith(";")) {
            base = type;
        } else {
            base = switch (type) {
                case "void" -> "V";
                case "boolean" -> "Z";
                case "byte" -> "B";
                case "char" -> "C";
                case "short" -> "S";
                case "int" -> "I";
                case "long" -> "J";
                case "float" -> "F";
                case "double" -> "D";
                case "String" -> "Ljava/lang/String;";
                case "Object" -> "Ljava/lang/Object;";
                case "Boolean" -> "Ljava/lang/Boolean;";
                case "Byte" -> "Ljava/lang/Byte;";
                case "Character" -> "Ljava/lang/Character;";
                case "Short" -> "Ljava/lang/Short;";
                case "Integer" -> "Ljava/lang/Integer;";
                case "Long" -> "Ljava/lang/Long;";
                case "Float" -> "Ljava/lang/Float;";
                case "Double" -> "Ljava/lang/Double;";
                case "Number" -> "Ljava/lang/Number;";
                case "CharSequence" -> "Ljava/lang/CharSequence;";
                case "Throwable" -> "Ljava/lang/Throwable;";
                case "Class" -> "Ljava/lang/Class;";
                default -> "L" + type.replace('.', '/') + ";";
            };
        }
        return "[".repeat(arrays) + base;
    }

    private static String stripGenerics(String type) {
        var stripped = new StringBuilder();
        var depth = 0;
        for (var index = 0; index < type.length(); index++) {
            var character = type.charAt(index);
            if (character == '<') {
                depth++;
            } else if (character == '>' && depth > 0) {
                depth--;
            } else if (depth == 0) {
                stripped.append(character);
            }
        }
        return stripped.toString();
    }

    private static String survivorSummary(SurvivingMutant mutant) {
        return "Surviving mutant in " + mutant.filePath() + ":" + mutant.line()
                + (mutant.className() == null ? "" : " (class " + mutant.className() + ")")
                + " (" + mutant.mutator() + "): " + mutant.reason().wireName();
    }

    private static String summaryOf(NotMutated entry) {
        return switch (entry.kind()) {
            case NO_MUTANT, NO_VIABLE_MUTANT -> "not_mutated (" + entry.kind().wireName() + "): "
                    + entry.target();
            case TIMED_OUT -> "not_mutated (timed_out): " + entry.filePath() + ":" + entry.line()
                    + (entry.className() == null ? "" : " (class " + entry.className() + ")")
                    + " (" + entry.mutator() + ")";
            case EXCLUDED -> "not_mutated (excluded): " + entry.target() + exclusionSummaryClause(entry);
            case NOT_DERIVED -> "not_mutated (not_derived): " + entry.reason();
        };
    }

    private static String exclusionSummaryClause(NotMutated entry) {
        if (entry.setting() != null) {
            return " (setting " + entry.setting() + ")";
        }
        if (entry.comment() != null) {
            return " (comment " + entry.comment() + ")";
        }
        return "";
    }

    private static Finding.FindingBuilder building(String findingId, Instant createdAt, FindingType findingType,
            String summary, @Nullable Integer line, @Nullable String filePath) {
        return Finding.builder()
                .formatVersion(Finding.FORMAT_VERSION)
                .findingId(findingId)
                .source(FindingSourceKind.MUTATION)
                .findingType(findingType)
                .severity(Severity.MINOR)
                .blocking(false)
                .status(FindingStatus.OPEN)
                .resolution(Resolution.PENDING)
                .summary(summary)
                .line(line)
                .filePath(filePath)
                .transmitOutcome(TransmitOutcome.PENDING)
                .resolveState(ResolveState.NOT_APPLICABLE)
                .createdAt(createdAt);
    }
}
