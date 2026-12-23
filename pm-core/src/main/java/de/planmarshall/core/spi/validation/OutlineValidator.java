/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi.validation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.VerificationDerivation;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.IntentRecord.Criterion;
import de.planmarshall.core.store.IntentRecord.CriterionKind;
import de.planmarshall.core.store.IntentRecord.VerifiedBy;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.OutlineRecord.Deliverable;

/**
 * Validates a solution outline a model submits (PM-WF-6), with the rules the text decides on its own.
 * <p>
 * The outline is Markdown. One of its lists is read line by line: every affected files list, from its marker line
 * {@code **Affected files:**} to the next line that starts with {@code **} or {@code #}. Every line of it is a bullet
 * whose first token is a back-quoted path, followed by one of the intents {@code read}, {@code write-new},
 * {@code write-replace}, {@code write-conditional} and {@code delete} in parentheses. A line of the list that is not
 * a bullet of that form is a violation; it is never skipped, so the list cannot lose an entry to a typing error.
 * <p>
 * When the validator carries the plan's bound method variant, the skill resolution and the verification derivation
 * port, it also runs the Phase 4 derivation dry-run ({@link TaskDerivation#derive}) over the outline record and reports
 * a derivation failure, including the {@link de.planmarshall.core.store.TaskGraphValidator} refusal of the derived
 * graph, as a violation with {@value #RULE_TASK_DERIVATION}. It writes nothing. The profile requirement of a
 * deliverable's files is checked by the domain build extensions, not here.
 * <p>
 * The record-based overload additionally refuses a read-only deliverable ({@code verification} or {@code analysis})
 * that declares a mutating intent on one of its affected files, with the detail
 * {@value #RULE_CHANGE_TYPE_SCOPE_DISAGREEMENT} (Phase Workflows Specification, Server-Derived {@code change_type}).
 *
 * @since 0.1
 */
public final class OutlineValidator implements ContentValidator {

    /** The derivation dry-run refused the outline. */
    public static final String RULE_TASK_DERIVATION = "outline.task-derivation";

    /** The outline is empty or consists of white space only. */
    public static final String RULE_BLANK = "outline.blank";

    /** A line of an affected files list is not a bullet that starts with a back-quoted path. */
    public static final String RULE_AFFECTED_FILE_UNPARSED = "outline.affected-file-unparsed";

    /** An affected file does not end with one of the five intents in parentheses. */
    public static final String RULE_AFFECTED_FILE_INTENT = "outline.affected-file-intent";

    /** A deliverable's {@code satisfies} names an identifier the intent record does not hold. */
    public static final String RULE_SATISFIES_UNKNOWN = "outline.satisfies-unknown";

    /** A criterion of the intent record is named by no deliverable. */
    public static final String RULE_SATISFIES_UNCOVERED = "outline.satisfies-uncovered";

    /** A deliverable names no criterion or decision in its {@code satisfies}. */
    public static final String RULE_SATISFIES_EMPTY = "outline.satisfies-empty";

    /** The guard of behaviour that must not change runs after the change it guards. */
    public static final String RULE_UNCHANGED_GUARD_DOWNSTREAM = "outline.unchanged-guard-downstream";

    /**
     * A read-only deliverable ({@code verification} or {@code analysis}) declares a mutating intent on one of its
     * affected files (Phase Workflows Specification, Server-Derived {@code change_type}; the refusal detail the
     * specification names).
     */
    public static final String RULE_CHANGE_TYPE_SCOPE_DISAGREEMENT = "change_type_scope_disagreement";

    private static final String AFFECTED_FILES = "**Affected files:**";

    private static final Pattern PATH_BULLET = Pattern.compile("\\s*- `[^`]+`.*");

    private static final Pattern AFFECTED_FILE = Pattern.compile(
            "\\s*- `[^`]+`\\s+\\((?:read|write-new|write-replace|write-conditional|delete)\\)\\s*");

    private final TaskDerivation.@Nullable MethodVariant methodVariant;
    private final TaskDerivation.@Nullable SkillResolution skillResolution;
    private final @Nullable VerificationDerivation verificationDerivation;

    /**
     * The text validator without the derivation dry-run.
     */
    public OutlineValidator() {
        this(null, null, null);
    }

    /**
     * The validator that also runs the Phase 4 derivation dry-run; all three inputs are supplied or none is.
     *
     * @param methodVariant          the plan's bound method variant
     * @param skillResolution        the skill resolution of the plan
     * @param verificationDerivation the verification-command derivation port
     * @throws IllegalArgumentException if only some of the three inputs are supplied
     */
    public OutlineValidator(TaskDerivation.@Nullable MethodVariant methodVariant,
            TaskDerivation.@Nullable SkillResolution skillResolution,
            @Nullable VerificationDerivation verificationDerivation) {
        var supplied = (methodVariant == null ? 0 : 1) + (skillResolution == null ? 0 : 1)
                + (verificationDerivation == null ? 0 : 1);
        if (supplied != 0 && supplied != 3) {
            throw new IllegalArgumentException(
                    "The derivation dry-run takes the method variant, the skill resolution and the port together");
        }
        this.methodVariant = methodVariant;
        this.skillResolution = skillResolution;
        this.verificationDerivation = verificationDerivation;
    }

    /**
     * @return whether the validator carries the three inputs of the derivation dry-run, so that
     *         {@link #validate(OutlineRecord, IntentRecord)} runs it
     */
    public boolean derivationWired() {
        return methodVariant != null && skillResolution != null && verificationDerivation != null;
    }

    @Override
    public List<ContentViolation> validate(String text) {
        if (text.isBlank()) {
            return List.of(new ContentViolation(RULE_BLANK, 0, "the outline is blank"));
        }
        var lines = text.lines().toList();
        var violations = new ArrayList<ContentViolation>();
        var inAffectedFiles = false;
        for (var index = 0; index < lines.size(); index++) {
            var line = lines.get(index);
            var stripped = line.strip();
            if (stripped.startsWith("**") || stripped.startsWith("#")) {
                inAffectedFiles = AFFECTED_FILES.equals(stripped);
            } else if (!stripped.isEmpty() && inAffectedFiles) {
                checkAffectedFile(line, index + 1, violations);
            }
        }
        return List.copyOf(violations);
    }

    /**
     * Checks a submitted outline record against the plan's intent record (Phase Workflows § 6 {@code satisfies}
     * Coverage; the former implementation-watch item `PM-WATCH-PHASE-110`, retired by this change): every
     * {@code satisfies} entry names a criterion or decision the record holds, every
     * criterion is covered by a deliverable, no deliverable's {@code satisfies} is empty, and the guard of behaviour
     * that must not change comes before the change it guards.
     * <p>
     * The ordering check reads criterion kinds, never deliverable names: a deliverable that satisfies an
     * {@code unchanged} criterion verified by {@code test} may not depend, directly or through others, on a deliverable
     * that satisfies a {@code new} or {@code fix} criterion and no {@code unchanged} one. A deliverable that satisfies
     * both kinds is not refused, because the check does not look inside a deliverable. An {@code unchanged} criterion
     * verified by {@code demonstration} or {@code inspection} has no test to precede the change and is not checked.
     *
     * @param outline the accepted outline record
     * @param intent  the accepted intent record
     * @return the violations, in deliverable order; empty when the outline passes
     * @throws NullPointerException if a value is {@code null}
     */
    public List<ContentViolation> validate(OutlineRecord outline, IntentRecord intent) {
        Objects.requireNonNull(outline, "outline");
        Objects.requireNonNull(intent, "intent");
        var violations = new ArrayList<ContentViolation>();
        var covered = satisfiesViolations(outline, intent, violations);
        addCoverageViolations(intent, covered, violations);
        for (var deliverable : outline.deliverables()) {
            violations.addAll(downstreamGuards(outline, intent, deliverable));
            violations.addAll(readOnlyScope(deliverable));
        }
        validateDerivation(outline, violations);
        return List.copyOf(violations);
    }

    private static HashSet<String> satisfiesViolations(OutlineRecord outline, IntentRecord intent,
            List<ContentViolation> violations) {
        var covered = new HashSet<String>();
        for (var deliverable : outline.deliverables()) {
            if (deliverable.satisfies().isEmpty()) {
                violations.add(new ContentViolation(RULE_SATISFIES_EMPTY, 0,
                        "the deliverable %d names no criterion or decision in its satisfies"
                                .formatted(deliverable.number())));
            }
            for (var entry : deliverable.satisfies()) {
                if (!intent.holds(entry)) {
                    violations.add(new ContentViolation(RULE_SATISFIES_UNKNOWN, 0,
                            "the deliverable %d satisfies '%s', which the intent record does not hold"
                                    .formatted(deliverable.number(), entry)));
                }
                covered.add(entry);
            }
        }
        return covered;
    }

    private static void addCoverageViolations(IntentRecord intent, HashSet<String> covered,
            List<ContentViolation> violations) {
        for (var criterion : intent.criteria()) {
            if (!covered.contains(criterion.id())) {
                violations.add(new ContentViolation(RULE_SATISFIES_UNCOVERED, 0,
                        "the criterion '%s' is named by no deliverable".formatted(criterion.id())));
            }
        }
    }

    private void validateDerivation(OutlineRecord outline, List<ContentViolation> violations) {
        if (methodVariant == null || skillResolution == null || verificationDerivation == null) {
            return;
        }
        var derivation = TaskDerivation.derive(outline, methodVariant, skillResolution, verificationDerivation);
        switch (derivation) {
            case TaskDerivation.Applied _ -> {
                // the outline is derivable
            }
            case TaskDerivation.Failed(var reason) -> violations.add(new ContentViolation(RULE_TASK_DERIVATION, 0,
                    "the outline cannot be derived: " + reason));
            case TaskDerivation.PreconditionUnmet(var aspect, var reason) -> violations.add(new ContentViolation(
                    RULE_TASK_DERIVATION, 0, "the outline cannot be derived: precondition_unmet aspect=%s reason=%s"
                    .formatted(aspect, reason)));
            case TaskDerivation.Unchanged _ -> violations.add(new ContentViolation(RULE_TASK_DERIVATION, 0,
                    "the outline dry-run writes nothing and is never unchanged"));
        }
    }

    /**
     * Validates the outline record with an explicit derivation dry-run input.
     *
     * @param outline                the accepted outline record
     * @param intent                 the accepted intent record
     * @param methodVariant          the plan's bound method variant
     * @param skillResolution        the skill resolution of the plan
     * @param verificationDerivation the verification-command derivation port
     * @return the violations, empty when the outline passes
     * @throws NullPointerException if a value is {@code null}
     */
    public List<ContentViolation> validate(OutlineRecord outline, IntentRecord intent,
            TaskDerivation.MethodVariant methodVariant, TaskDerivation.SkillResolution skillResolution,
            VerificationDerivation verificationDerivation) {
        return new OutlineValidator(methodVariant, skillResolution, verificationDerivation)
                .validate(outline, intent);
    }

    /**
     * A deliverable of type {@code verification} or {@code analysis} is read-only by definition, so none of its
     * affected files may carry a mutating intent ({@code write-new}, {@code write-replace} or {@code delete}); a
     * {@code write-conditional} file is admitted, because it writes only when a named gate fires.
     *
     * @param deliverable a deliverable of the outline
     * @return the refusal of every mutating intent an explicitly read-only deliverable declares
     */
    private static List<ContentViolation> readOnlyScope(Deliverable deliverable) {
        if (deliverable.changeType() != OutlineRecord.ChangeType.VERIFICATION
                && deliverable.changeType() != OutlineRecord.ChangeType.ANALYSIS) {
            return List.of();
        }
        return deliverable.affectedFiles().stream()
                .filter(file -> file.intent() == OutlineRecord.FileIntent.WRITE_NEW
                        || file.intent() == OutlineRecord.FileIntent.WRITE_REPLACE
                        || file.intent() == OutlineRecord.FileIntent.DELETE)
                .map(file -> new ContentViolation(RULE_CHANGE_TYPE_SCOPE_DISAGREEMENT, 0,
                        "the %s deliverable %d declares the mutating intent '%s' on '%s'".formatted(
                                deliverable.changeType().wireName(), deliverable.number(),
                                file.intent().wireName(), file.path())))
                .toList();
    }

    private static List<ContentViolation> downstreamGuards(OutlineRecord outline, IntentRecord intent,
            Deliverable guard) {
        var guarded = guardedCriteria(intent, guard);
        if (guarded.isEmpty() || satisfiesChange(intent, guard)) {
            return List.of();
        }
        var violations = new ArrayList<ContentViolation>();
        for (var dependencyNumber : outline.transitiveDependencies(guard.number())) {
            var dependency = outline.deliverable(dependencyNumber).orElseThrow();
            if (!satisfiesChange(intent, dependency) || !unchangedCriteria(intent, dependency).isEmpty()) {
                continue;
            }
            for (var criterion : guarded) {
                violations.add(new ContentViolation(RULE_UNCHANGED_GUARD_DOWNSTREAM, 0,
                        "the deliverable %d guards '%s' but depends on the deliverable %d, which changes it"
                                .formatted(guard.number(), criterion.id(), dependency.number())));
            }
        }
        return violations;
    }

    private static List<Criterion> guardedCriteria(IntentRecord intent, Deliverable deliverable) {
        return unchangedCriteria(intent, deliverable).stream()
                .filter(criterion -> criterion.verifiedBy() == VerifiedBy.TEST)
                .toList();
    }

    private static List<Criterion> unchangedCriteria(IntentRecord intent, Deliverable deliverable) {
        return intent.criteria().stream()
                .filter(criterion -> criterion.kind() == CriterionKind.UNCHANGED)
                .filter(criterion -> deliverable.satisfies(criterion.id()))
                .toList();
    }

    private static boolean satisfiesChange(IntentRecord intent, Deliverable deliverable) {
        return intent.criteria().stream()
                .filter(criterion -> criterion.kind() != CriterionKind.UNCHANGED)
                .anyMatch(criterion -> deliverable.satisfies(criterion.id()));
    }

    private static void checkAffectedFile(String line, int number, List<ContentViolation> violations) {
        if (AFFECTED_FILE.matcher(line).matches()) {
            return;
        }
        if (PATH_BULLET.matcher(line).matches()) {
            violations.add(new ContentViolation(RULE_AFFECTED_FILE_INTENT, number,
                    "the affected file '%s' does not end with one of the intents (read), (write-new), (write-replace), (write-conditional) and (delete)"
                            .formatted(line.strip())));
        } else {
            violations.add(new ContentViolation(RULE_AFFECTED_FILE_UNPARSED, number,
                    "the line '%s' of an affected files list is not a bullet with a back-quoted path"
                            .formatted(line.strip())));
        }
    }
}
