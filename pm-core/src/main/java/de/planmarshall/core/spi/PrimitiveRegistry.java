/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.lang.reflect.RecordComponent;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.PrimitiveRegistrationException.Reason;

/**
 * The primitives of one assembly, by id (PM-IMPL-5).
 * <p>
 * The registry is filled through its constructor and by nothing else: whoever assembles the server passes the
 * primitives, and a test passes the ones it needs. It looks nothing up on the classpath.
 * <p>
 * The constructor checks every primitive before the registry exists, so a registry never holds a primitive it
 * would have refused, and one malformed primitive leaves no registry at all. What it checks is what the
 * declarations of a primitive decide on their own:
 * <ul>
 * <li>its name, which no other primitive of the registry has;</li>
 * <li>its parameter type, a record class whose free parameters are texts with bounds that can hold;</li>
 * <li>its outcome type, a closed enum whose outcomes each have a class and a wire name of their own that is not
 * reserved for the engine;</li>
 * <li>the reasons an outcome declares, a closed enum of the classes that admit one, with wire names of their own that
 * the history line can store (no hyphen, unlike an outcome's) and a condition kind a primitive can originate;</li>
 * <li>its job: it enqueues one exactly when one of its outcomes starts one;</li>
 * <li>its cycle measure, which it declares, and its exhaustion outcome: a primitive with an attempt cap names one
 * of its outcomes of class {@link OutcomeClass#FAILURE}, and every other primitive names none;</li>
 * <li>its awaited event, which it declares.</li>
 * </ul>
 *
 * @since 0.1
 */
public final class PrimitiveRegistry {

    /** The wire name of the control outcome with which the engine leaves a sub-workflow. */
    private static final String RESERVED_WIRE_NAME = "stepped_out";

    private static final Pattern IDENTIFIER = PrimitiveOutcome.WIRE_NAME_GRAMMAR;

    private static final Pattern WIRE_NAME = IDENTIFIER;

    private static final Pattern PRIMITIVE_ID = Pattern.compile(IDENTIFIER.pattern() + "\\." + IDENTIFIER.pattern());

    /**
     * The grammar of a reason's wire name: the one the history line can store (its member {@code reason}), so a
     * registered reason never fails when the engine writes it. It differs from {@link #WIRE_NAME} by the hyphen.
     */
    private static final Pattern REASON_WIRE_NAME = OutcomeReason.WIRE_NAME_GRAMMAR;

    /** The outcome classes that explain "why not"; only these admit a reason. */
    private static final Set<OutcomeClass> ADMITTING_REASON_CLASSES = EnumSet.of(OutcomeClass.FAILURE,
            OutcomeClass.INDETERMINATE, OutcomeClass.SKIP);

    private final Map<String, Primitive<?, ?>> primitivesById;

    /**
     * @param primitives the primitives of the assembly
     * @throws PrimitiveRegistrationException if a primitive is malformed or two primitives have the same id; the
     *         exception names the first primitive refused, in the order of the argument
     * @throws NullPointerException if the collection or one of its elements is {@code null}
     */
    public PrimitiveRegistry(Collection<? extends Primitive<?, ?>> primitives) {
        Objects.requireNonNull(primitives, "primitives");
        var accepted = new LinkedHashMap<String, Primitive<?, ?>>();
        for (Primitive<?, ?> primitive : primitives) {
            Objects.requireNonNull(primitive, "primitive");
            var id = checkedId(primitive);
            if (accepted.putIfAbsent(id, primitive) != null) {
                throw new PrimitiveRegistrationException(id, Reason.DUPLICATE_ID, "is registered twice");
            }
            checkParameterType(id, primitive);
            var outcomes = checkedOutcomes(id, primitive);
            checkJobSideEffect(id, primitive, outcomes);
            checkCycle(id, primitive, outcomes);
            requirePresent(id, primitive.awaitedEvent(), Reason.MISSING_AWAITED_EVENT,
                    "declares no awaited event");
        }
        primitivesById = Collections.unmodifiableMap(accepted);
    }

    /**
     * @param id the id of a primitive
     * @return the primitive with the id; empty when the registry holds none
     */
    public Optional<Primitive<?, ?>> find(String id) {
        return Optional.ofNullable(primitivesById.get(id));
    }

    /**
     * @return the ids of the registered primitives, in the order they were passed; unmodifiable
     */
    public Set<String> ids() {
        return primitivesById.keySet();
    }

    private static String checkedId(Primitive<?, ?> primitive) {
        var id = primitive.id();
        if (Optional.ofNullable(id).filter(value -> PRIMITIVE_ID.matcher(value).matches()).isEmpty()) {
            throw new PrimitiveRegistrationException(id, Reason.MALFORMED_ID,
                    "has an id that is not two lower-case identifiers joined by a dot");
        }
        return id;
    }

    private static void checkParameterType(String id, Primitive<?, ?> primitive) {
        Class<?> type = primitive.parameterType();
        if (Optional.ofNullable(type).filter(Class::isRecord).isEmpty()) {
            throw new PrimitiveRegistrationException(id, Reason.PARAMETER_TYPE_NOT_A_RECORD,
                    "declares the parameter type %s, which is not a record class".formatted(nameOf(type)));
        }
        for (RecordComponent component : type.getRecordComponents()) {
            var freeParam = component.getAnnotation(FreeParam.class);
            if (freeParam != null) {
                checkFreeParameter(id, component, freeParam);
            }
        }
    }

    private static void checkFreeParameter(String id, RecordComponent component, FreeParam freeParam) {
        if (component.getType() != String.class) {
            throw malformedFreeParameter(id, component,
                    "is of the type %s and not a text".formatted(component.getType().getName()));
        }
        if (freeParam.minLength() < 0) {
            throw malformedFreeParameter(id, component,
                    "has the negative least length %d".formatted(freeParam.minLength()));
        }
        if (freeParam.maxLength() < 0) {
            throw malformedFreeParameter(id, component,
                    "has the negative greatest length %d".formatted(freeParam.maxLength()));
        }
        if (freeParam.minLength() > freeParam.maxLength()) {
            throw malformedFreeParameter(id, component, "has the least length %d above the greatest length %d"
                    .formatted(freeParam.minLength(), freeParam.maxLength()));
        }
    }

    private static PrimitiveRegistrationException malformedFreeParameter(String id, RecordComponent component,
            String detail) {
        return new PrimitiveRegistrationException(id, Reason.MALFORMED_FREE_PARAMETER,
                "declares the free parameter '%s', which %s".formatted(component.getName(), detail));
    }

    private static List<PrimitiveOutcome> checkedOutcomes(String id, Primitive<?, ?> primitive) {
        Class<?> type = primitive.outcomeType();
        if (Optional.ofNullable(type)
                .filter(value -> value.isEnum() && PrimitiveOutcome.class.isAssignableFrom(value)).isEmpty()) {
            throw new PrimitiveRegistrationException(id, Reason.OPEN_OUTCOME_SET,
                    "declares the outcome type %s, which is not an enum of outcomes".formatted(nameOf(type)));
        }
        var outcomes = Stream.of(type.getEnumConstants()).map(PrimitiveOutcome.class::cast).toList();
        if (outcomes.isEmpty()) {
            throw new PrimitiveRegistrationException(id, Reason.OPEN_OUTCOME_SET,
                    "declares the outcome type %s, which has no constant".formatted(type.getName()));
        }
        var seen = new LinkedHashMap<String, PrimitiveOutcome>();
        for (PrimitiveOutcome outcome : outcomes) {
            var wireName = outcome.wireName();
            if (Optional.ofNullable(wireName).filter(value -> WIRE_NAME.matcher(value).matches()).isEmpty()) {
                throw new PrimitiveRegistrationException(id, Reason.MALFORMED_WIRE_NAME,
                        "has the outcome %s with the wire name '%s', which is not a lower-case identifier"
                                .formatted(outcome, wireName));
            }
            if (RESERVED_WIRE_NAME.equals(wireName)) {
                throw new PrimitiveRegistrationException(id, Reason.RESERVED_WIRE_NAME,
                        "has the outcome %s with the wire name '%s', which only the engine returns"
                                .formatted(outcome, wireName));
            }
            var first = seen.putIfAbsent(wireName, outcome);
            if (first != null) {
                throw new PrimitiveRegistrationException(id, Reason.DUPLICATE_WIRE_NAME,
                        "has the outcomes %s and %s with the same wire name '%s'".formatted(first, outcome, wireName));
            }
            requirePresent(id, outcome.outcomeClass(), Reason.MISSING_OUTCOME_CLASS,
                    "has the outcome %s without an outcome class".formatted(outcome));
        }
        for (PrimitiveOutcome outcome : outcomes) {
            checkReason(id, outcome);
        }
        return outcomes;
    }

    /**
     * Checks the reasons an outcome declares, after every existing check of the outcome type has passed, so a
     * primitive refused for a reason of the older contract keeps that refusal.
     */
    private static void checkReason(String id, PrimitiveOutcome outcome) {
        var declared = declaredReasonType(id, outcome);
        if (declared.isEmpty()) {
            return;
        }
        var type = declared.get();
        checkReasonType(id, outcome, type);
        checkReasonClass(id, outcome);
        var reasons = Stream.of(type.getEnumConstants()).map(OutcomeReason.class::cast).toList();
        checkReasonWireNames(id, reasons);
        checkReasonConditions(id, reasons);
    }

    private static Optional<Class<? extends OutcomeReason>> declaredReasonType(String id, PrimitiveOutcome outcome) {
        // A primitive compiled against a raw PrimitiveOutcome can answer a null reason type or a payload that is no
        // Class; both are refused as a malformed reason type instead of escaping as a ClassCastException. The value
        // is read as an Object and matched, so the payload is inspected before it is read and no cast is needed.
        Object raw = outcome.reasonType();
        if (!(raw instanceof Optional<?> declared)) {
            throw new PrimitiveRegistrationException(id, Reason.MALFORMED_REASON_TYPE,
                    "has the outcome %s with a reason type that is no Optional".formatted(outcome));
        }
        if (declared.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(reasonTypeOf(id, outcome, declared.get()));
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends OutcomeReason> reasonTypeOf(String id, PrimitiveOutcome outcome, Object payload) {
        if (!(payload instanceof Class<?> type)) {
            throw new PrimitiveRegistrationException(id, Reason.MALFORMED_REASON_TYPE,
                    "has the outcome %s with a reason type that is no class".formatted(outcome));
        }
        return (Class<? extends OutcomeReason>) type;
    }

    private static void checkReasonType(String id, PrimitiveOutcome outcome, Class<? extends OutcomeReason> type) {
        if (!type.isEnum() || !OutcomeReason.class.isAssignableFrom(type) || type.getEnumConstants().length == 0) {
            throw new PrimitiveRegistrationException(id, Reason.MALFORMED_REASON_TYPE,
                    "has the outcome %s with the reason type %s, which is not an enum of reasons with a constant"
                            .formatted(outcome, nameOf(type)));
        }
    }

    private static void checkReasonClass(String id, PrimitiveOutcome outcome) {
        if (!ADMITTING_REASON_CLASSES.contains(outcome.outcomeClass())) {
            throw new PrimitiveRegistrationException(id, Reason.REASON_ON_UNADMITTING_CLASS,
                    "has the outcome %s of class %s, which admits no reason"
                            .formatted(outcome, outcome.outcomeClass()));
        }
    }

    private static void checkReasonWireNames(String id, List<OutcomeReason> reasons) {
        var seen = new LinkedHashMap<String, OutcomeReason>();
        for (OutcomeReason reason : reasons) {
            var wireName = reason.wireName();
            if (!isReasonWireName(wireName)) {
                throw new PrimitiveRegistrationException(id, Reason.MALFORMED_REASON_WIRE_NAME,
                        ("has the reason %s with the wire name '%s', which is not a lower-case identifier of letters,"
                                + " digits and underscores").formatted(reason, wireName));
            }
            var first = seen.putIfAbsent(wireName, reason);
            if (first != null) {
                throw new PrimitiveRegistrationException(id, Reason.DUPLICATE_REASON_WIRE_NAME,
                        "has the reasons %s and %s with the same wire name '%s'"
                                .formatted(first, reason, wireName));
            }
        }
    }

    private static boolean isReasonWireName(Object wireName) {
        // A primitive compiled against a raw PrimitiveOutcome can answer a null wire name, which is refused here.
        return wireName instanceof String name && REASON_WIRE_NAME.matcher(name).matches();
    }

    private static void checkReasonConditions(String id, List<OutcomeReason> reasons) {
        for (OutcomeReason reason : reasons) {
            var conditionKind = conditionKindOf(id, reason);
            if (conditionKind.isPresent() && !OutcomeReason.MAPPABLE_CONDITION_KINDS.contains(conditionKind.get())) {
                throw new PrimitiveRegistrationException(id, Reason.UNMAPPABLE_REASON_CONDITION,
                        "has the reason %s with the condition kind '%s', which no primitive can originate"
                                .formatted(reason, conditionKind.get()));
            }
        }
    }

    private static Optional<String> conditionKindOf(String id, OutcomeReason reason) {
        // A primitive compiled against a raw PrimitiveOutcome can answer a null condition kind, which is refused
        // here. The value is read as an Object and matched, so the payload is inspected before it is read.
        Object raw = reason.conditionKind();
        if (raw instanceof Optional<?> declared) {
            return declared.map(kind -> conditionKindName(id, reason, kind));
        }
        throw new PrimitiveRegistrationException(id, Reason.UNMAPPABLE_REASON_CONDITION,
                "has the reason %s with a condition kind that is no Optional".formatted(reason));
    }

    private static String conditionKindName(String id, OutcomeReason reason, Object kind) {
        if (kind instanceof String name) {
            return name;
        }
        throw new PrimitiveRegistrationException(id, Reason.UNMAPPABLE_REASON_CONDITION,
                "has the reason %s with a condition kind that is no string".formatted(reason));
    }

    private static void checkJobSideEffect(String id, Primitive<?, ?> primitive, List<PrimitiveOutcome> outcomes) {
        var jobStarting = outcomes.stream().filter(PrimitiveOutcome::startsJob).findFirst();
        if (primitive.enqueuesJob() && jobStarting.isEmpty()) {
            throw new PrimitiveRegistrationException(id, Reason.UNDECLARED_JOB_SIDE_EFFECT,
                    "enqueues a job but has no job-starting outcome");
        }
        if (!primitive.enqueuesJob() && jobStarting.isPresent()) {
            throw new PrimitiveRegistrationException(id, Reason.UNDECLARED_JOB_SIDE_EFFECT,
                    "has the job-starting outcome %s but does not declare that it enqueues a job"
                            .formatted(jobStarting.get()));
        }
    }

    private static void checkCycle(String id, Primitive<?, ?> primitive, List<PrimitiveOutcome> outcomes) {
        var measure = primitive.cycleMeasure();
        requirePresent(id, measure, Reason.MISSING_CYCLE_MEASURE, "declares no cycle measure");
        var exhaustions = declaredExhaustions(primitive);
        if (measure != CycleMeasure.ATTEMPT_CAP) {
            if (!exhaustions.isEmpty()) {
                throw new PrimitiveRegistrationException(id, Reason.EXHAUSTION_OUTCOME_WITHOUT_ATTEMPT_CAP,
                        "declares the exhaustion outcome '%s' but the cycle measure %s, which no cap exhausts"
                                .formatted(exhaustions.getFirst(), measure));
            }
            return;
        }
        var exhausts = outcomes.stream().anyMatch(outcome -> exhaustions.contains(outcome.wireName())
                && outcome.outcomeClass() == OutcomeClass.FAILURE);
        if (!exhausts) {
            throw new PrimitiveRegistrationException(id, Reason.ATTEMPT_CAP_WITHOUT_FAILURE_EXHAUSTION,
                    "declares an attempt cap but no exhaustion outcome among its outcomes of class FAILURE");
        }
    }

    /**
     * Reads the exhaustion outcome of a primitive as the wire names it declares, none or one. A primitive that
     * returns no {@link Optional} at all declares none, like one that returns an empty one, so the checks of the
     * cycle never hold an {@link Optional} that may be missing.
     */
    private static List<String> declaredExhaustions(Primitive<?, ?> primitive) {
        return Stream.ofNullable(primitive.exhaustionOutcome()).flatMap(Optional::stream).toList();
    }

    private static String nameOf(@Nullable Class<?> type) {
        return present(type).map(Class::getName).orElse("null");
    }

    private static <T> Optional<T> present(@Nullable T value) {
        return Optional.ofNullable(value);
    }

    private static void requirePresent(String id, @Nullable Object value, Reason reason, String detail) {
        if (value == null) {
            throw new PrimitiveRegistrationException(id, reason, detail);
        }
    }
}
