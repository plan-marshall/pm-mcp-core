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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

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
 * {@link JobStarter} ({@code build.mutation}, the build kind): the changed production classes are the arguments of the
 * widened {@link JobStarter.StartRequest} (the job arguments are {@code verb=mutation} and {@code classes} in natural
 * order, comma-separated; the server selects no tests), and the parsed result is taken as a value. The class names are
 * an ASCII Java binary name each, and the joined value is bounded by the request's argument value bound; a class list
 * that breaks the grammar or the bound is answered as {@code not_derived} with its reason and never reaches the
 * request.
 * <p>
 * The step is non-blocking: no result of it fails the sweep or calls a remediation policy. That property is carried by
 * every filed finding's {@code blocking: false} and by a failed or indeterminate run filing nothing. Each surviving
 * mutant is
 * filed as a non-blocking finding of type {@code surviving_mutant} through the findings write seam
 * ({@link FindingFiler}, bound to the assembly's {@code FindingLedger.append}); the step's result offers the mutants as
 * a value for the {@code review-code} facts. Beside the survivors the result names the changed code no mutant judged: a
 * changed method with no mutant ({@code no_mutant}), one with no viable mutant ({@code no_viable_mutant}), each
 * timed-out mutant ({@code timed_out}, never counted as killed) and each changed class or method the project's
 * mutation configuration excluded ({@code excluded}, naming the setting), each a non-blocking finding of type
 * {@code not_mutated}. Where the changed members cannot be derived the result carries {@code not_mutated: not_derived}
 * with its reason and never an empty list.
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

    /** The argument name of the changed production classes. */
    public static final String ARGUMENT_CLASSES = "classes";

    /** The marker of a run whose changed members could not be derived. */
    public static final String NOT_DERIVED = "not_derived";

    /** The ASCII Java binary name grammar of one changed production class. */
    private static boolean isAsciiJavaBinaryName(String value) {
        if (value.isEmpty() || value.startsWith(".") || value.endsWith(".") || value.contains("..")) {
            return false;
        }
        var segmentStart = true;
        for (var index = 0; index < value.length(); index++) {
            var c = value.charAt(index);
            if (c == '.') {
                segmentStart = true;
            } else if (segmentStart) {
                if (!isAsciiJavaNameStart(c)) {
                    return false;
                }
                segmentStart = false;
            } else if (!isAsciiJavaNamePart(c)) {
                return false;
            }
        }
        return !segmentStart;
    }

    private static boolean isAsciiJavaNameStart(char c) {
        return c == '_' || c == '$' || c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z';
    }

    private static boolean isAsciiJavaNamePart(char c) {
        return isAsciiJavaNameStart(c) || c >= '0' && c <= '9';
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
     * The class list could not be turned into a start request; the reason names the rule it broke.
     *
     * @param reason why the class list is not derived, non-blank and starting with {@value #NOT_DERIVED}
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
     * Prepares the start request of the mutation build job. It never throws for a malformed, non-ASCII or long class
     * list: an empty list, a class name outside the ASCII Java binary name grammar {@code
     * ^[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)*$}, or a joined class list longer than the argument
     * value bound is answered as {@value #NOT_DERIVED} with its reason and never reaches the argument.
     *
     * @param scopeId           the scope of the plan
     * @param productionClasses the production classes the plan changed; {@code null} is answered not_derived
     * @return the prepared request or the not-derived refusal with its reason
     */
    public static RequestOutcome startRequest(@Nullable String scopeId, @Nullable List<String> productionClasses) {
        if (productionClasses == null) {
            return new NotDerivedRequest(NOT_DERIVED + ": the mutation step needs a list of changed production classes");
        }
        if (productionClasses.isEmpty()) {
            return new NotDerivedRequest(NOT_DERIVED + ": the mutation step needs at least one changed production class");
        }
        for (var className : productionClasses) {
            if (className == null || !isAsciiJavaBinaryName(className)) {
                return new NotDerivedRequest(NOT_DERIVED + ": a class name '"
                        + (className == null ? "null" : className) + "' is not an ASCII Java binary name");
            }
        }
        var classes = productionClasses.stream().distinct().sorted().toList();
        var joined = String.join(",", classes);
        if (joined.length() > JobStarter.StartRequest.ARGUMENT_VALUE_MAX) {
            return new NotDerivedRequest(NOT_DERIVED + ": " + classes.size()
                    + " changed classes exceed the argument value bound of "
                    + JobStarter.StartRequest.ARGUMENT_VALUE_MAX + " characters");
        }
        return new PreparedRequest(JobStarter.StartRequest.builder()
                .scopeId(scopeId)
                .stateId(STATE_ID)
                .primitiveId(PRIMITIVE_ID)
                .argument(ARGUMENT_VERB, VERB)
                .argument(ARGUMENT_CLASSES, joined)
                .build());
    }

    /**
     * @param starter           the engine port that starts the job
     * @param scopeId           the scope of the plan
     * @param productionClasses the production classes the plan changed
     * @return the port's answer to the start, or a refusal carrying the {@code not_derived} reason; the port is called
     *         only when the request was prepared
     * @throws NullPointerException if the starter is {@code null}
     */
    public static JobStarter.StartResult start(JobStarter starter, @Nullable String scopeId,
            @Nullable List<String> productionClasses) {
        Objects.requireNonNull(starter, "starter");
        return switch (startRequest(scopeId, productionClasses)) {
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
     * @param className  the class of the method
     * @param methodName the name of the method
     * @param startLine  the first line of the method's range, at least 1
     * @param endLine    the last line of the method's range, at least {@code startLine}
     * @param signature  the declaration signature when known, so overloads sharing a name stay distinct; {@code null}
     *                   otherwise
     * @since 0.1
     */
    @Builder
    public record ChangedMember(String className, String methodName, int startLine, int endLine,
    @Nullable String signature) {

        /**
         * @throws NullPointerException     if the class or method name is {@code null}
         * @throws IllegalArgumentException if a name is blank or the range is invalid
         */
        public ChangedMember {
            Objects.requireNonNull(className, CLASS_NAME);
            Objects.requireNonNull(methodName, METHOD_NAME);
            if (className.isBlank() || methodName.isBlank()) {
                throw new IllegalArgumentException("the class and method names must not be blank");
            }
            if (startLine < 1 || endLine < startLine) {
                throw new IllegalArgumentException("the range must be a valid line range");
            }
        }
    }

    /**
     * The changed members derived from the document symbols of {@code pm_lsp}, or the reason they could not be
     * derived.
     *
     * @since 0.1
     */
    public sealed interface ChangedMembers permits DerivedMembers, NotDerivedMembers {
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
     * A changed class or method the project's own mutation configuration excluded from the run.
     *
     * @param target  the class or {@code class#method} that was excluded, non-blank
     * @param setting the configuration setting that excluded it, non-blank
     * @since 0.1
     */
    public record Exclusion(String target, String setting) {

        /**
         * @throws NullPointerException     if the target or setting is {@code null}
         * @throws IllegalArgumentException if either is blank
         */
        public Exclusion {
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(setting, "setting");
            if (target.isBlank() || setting.isBlank()) {
                throw new IllegalArgumentException("the target and setting must not be blank");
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
     * @param survivingMutants the surviving mutants of the run, each with its class, line and mutator
     * @param timedOutMutants  the mutants that timed out; they are never counted as killed
     * @param methodRuns       the per-method mutant counts of the tool
     * @param exclusions       the changed classes or methods the project's mutation configuration excluded
     * @param changedMembers   the changed members derived from the document symbols or the reason they are not
     * @since 0.1
     */
    @Builder
    public record MutationRun(RunStatus status, int killedMutants, List<SurvivingMutant> survivingMutants,
    List<SurvivingMutant> timedOutMutants, List<MethodRun> methodRuns, List<Exclusion> exclusions,
    ChangedMembers changedMembers) {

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
        /** The run generated no mutant for the changed method. */
        NO_MUTANT("no_mutant"),
        /** The run generated mutants, but none compiled and ran to an outcome. */
        NO_VIABLE_MUTANT("no_viable_mutant"),
        /** A mutant timed out; it is never counted as killed. */
        TIMED_OUT("timed_out"),
        /** The project's mutation configuration excluded the changed class or method. */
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
     * One changed class, method or mutant no mutation run judged, or the marker that the changed members could not be
     * derived.
     *
     * @param kind       the kind of the entry
     * @param className  the class of the target; {@code null} for the {@code not_derived} marker
     * @param methodName the method of the target; {@code null} for a class-level entry
     * @param line       the line of a timed-out mutant, or the start line of a changed method for {@code no_mutant} and
     *                   {@code no_viable_mutant}; {@code null} otherwise
     * @param mutator    the mutator of a timed-out mutant; {@code null} otherwise
     * @param setting    the configuration setting of an exclusion; {@code null} otherwise
     * @param reason     the reason the changed members could not be derived; {@code null} unless the kind is
     *                   {@link NotMutatedKind#NOT_DERIVED}
     * @param signature  the declaration signature of a changed method when known; {@code null} otherwise
     * @since 0.1
     */
    @Builder
    public record NotMutated(NotMutatedKind kind, @Nullable String className, @Nullable String methodName,
    @Nullable Integer line, @Nullable String mutator, @Nullable String setting, @Nullable String reason,
    @Nullable String signature) {

        /**
         * @throws NullPointerException if the kind is {@code null}, or a class name is {@code null} for a kind other
         *                              than {@link NotMutatedKind#NOT_DERIVED}
         */
        public NotMutated {
            Objects.requireNonNull(kind, "kind");
            if (kind != NotMutatedKind.NOT_DERIVED) {
                Objects.requireNonNull(className, CLASS_NAME);
            }
        }

        /**
         * @return the method target: {@code className#signature} when a signature is known, else
         *         {@code className#methodName}
         */
        public String methodTarget() {
            var name = methodName == null ? "" : methodName;
            if (signature != null && !signature.isBlank()) {
                var shown = signature.startsWith(name) ? signature : name + signature;
                return className + "#" + shown;
            }
            return className + "#" + name;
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
            notMutated.add(excluded(member.className(), member.methodName(), exclusion.get().setting()));
        } else {
            classifyMethod(run.methodRuns(), member, notMutated);
        }
    }

    private static NotMutated unmatchedExclusion(Exclusion exclusion) {
        var hash = exclusion.target().indexOf('#');
        var className = hash < 0 ? exclusion.target() : exclusion.target().substring(0, hash);
        var methodName = hash < 0 ? null : exclusion.target().substring(hash + 1);
        return excluded(className, methodName, exclusion.setting());
    }

    private static NotMutated notDerivedEntry(String reason) {
        return NotMutated.builder()
                .kind(NotMutatedKind.NOT_DERIVED)
                .reason(reason)
                .build();
    }

    private static NotMutated timedOutEntry(SurvivingMutant mutant) {
        return NotMutated.builder()
                .kind(NotMutatedKind.TIMED_OUT)
                .className(mutant.className())
                .line(mutant.line())
                .mutator(mutant.mutator())
                .build();
    }

    private static void classifyMethod(List<MethodRun> runs, ChangedMember member, List<NotMutated> notMutated) {
        var methodRun = methodRunFor(runs, member);
        var generated = methodRun.map(MethodRun::generatedMutants).orElse(0);
        var viable = methodRun.map(MethodRun::viableMutants).orElse(0);
        if (generated == 0) {
            notMutated.add(methodEntry(NotMutatedKind.NO_MUTANT, member));
        } else if (viable == 0) {
            notMutated.add(methodEntry(NotMutatedKind.NO_VIABLE_MUTANT, member));
        }
    }

    private static NotMutated methodEntry(NotMutatedKind kind, ChangedMember member) {
        return NotMutated.builder()
                .kind(kind)
                .className(member.className())
                .methodName(member.methodName())
                .line(member.startLine())
                .signature(member.signature())
                .build();
    }

    private static NotMutated excluded(String className, @Nullable String methodName, String setting) {
        return NotMutated.builder()
                .kind(NotMutatedKind.EXCLUDED)
                .className(className)
                .methodName(methodName)
                .setting(setting)
                .build();
    }

    private static List<Finding> fileFindings(MutationRun run, List<NotMutated> notMutated,
            Supplier<String> findingIds, FindingFiler filer, Instant createdAt) {
        var findings = new ArrayList<Finding>();
        for (var mutant : run.survivingMutants()) {
            var finding = building(findingIds.get(), createdAt, FindingType.SURVIVING_MUTANT,
                    "Surviving mutant in " + mutant.className() + ":" + mutant.line() + " (" + mutant.mutator() + ")",
                    mutant.line())
                    .build();
            filer.file(finding);
            findings.add(finding);
        }
        for (var entry : notMutated) {
            if (entry.kind() == NotMutatedKind.NOT_DERIVED) {
                continue;
            }
            var finding = building(findingIds.get(), createdAt, FindingType.NOT_MUTATED, summaryOf(entry), entry.line())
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
        for (var index = 0; index < exclusions.size(); index++) {
            var exclusion = exclusions.get(index);
            if (exclusion.target().equals(classTarget) || exclusion.target().equals(methodTarget)) {
                consumed.add(index);
                return Optional.of(exclusion);
            }
        }
        return Optional.empty();
    }

    private static Optional<MethodRun> methodRunFor(List<MethodRun> runs, ChangedMember member) {
        return runs.stream().filter(run -> run.className().equals(member.className())
                && run.methodName().equals(member.methodName())
                && signatureMatches(member.signature(), run.signature())).findFirst();
    }

    private static boolean signatureMatches(@Nullable String memberSignature, @Nullable String runSignature) {
        return memberSignature == null || runSignature == null || memberSignature.equals(runSignature);
    }

    private static String summaryOf(NotMutated entry) {
        return switch (entry.kind()) {
            case NO_MUTANT, NO_VIABLE_MUTANT -> "not_mutated (" + entry.kind().wireName() + "): "
                    + entry.methodTarget() + (entry.line() == null ? "" : ":" + entry.line());
            case TIMED_OUT -> "not_mutated (timed_out): " + entry.className() + ":" + entry.line()
                    + " (" + entry.mutator() + ")";
            case EXCLUDED -> "not_mutated (excluded): " + entry.className()
                    + (entry.methodName() == null ? "" : "#" + entry.methodName())
                    + " (setting " + entry.setting() + ")";
            case NOT_DERIVED -> "not_mutated (not_derived): " + entry.reason();
        };
    }

    private static Finding.FindingBuilder building(String findingId, Instant createdAt, FindingType findingType,
            String summary, @Nullable Integer line) {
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
                .transmitOutcome(TransmitOutcome.PENDING)
                .resolveState(ResolveState.NOT_APPLICABLE)
                .createdAt(createdAt);
    }
}
