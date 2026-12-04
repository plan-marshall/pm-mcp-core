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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.spi.BoundViolation.Reason;

/**
 * The check that every awaiting primitive of a registry has a group, that the group has a row, and that the row is
 * bounded (PM-WF-8).
 * <p>
 * The primitive ids, the events and the bound sources are contracts: the fixture ids are named after the contract they
 * stand for, and the source names and violation reasons appear in the display names. The group names, the counter and
 * deadline names and the text of what happens at the bound are generated.
 */
@EnableGeneratorController
@DisplayName("Bounds of the awaiting primitives")
class AwaitingBoundsCheckTest {

    private static String name() {
        return Generators.letterStrings(3, 12).next();
    }

    private static String atBound() {
        return Generators.letterStrings(20, 40).next();
    }

    private static AwaitingBounds row(String group, Set<AwaitedEvent> awaitedEvents, List<AwaitingBound> bounds) {
        return AwaitingBounds.builder().group(group).awaitedEvents(awaitedEvents).bounds(bounds).atBound(atBound())
                .build();
    }

    /**
     * A well-formed primitive whose awaited event is scripted, so no hand-written double is added (ADR 026).
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Primitive<?, ?> awaiting(AwaitedEvent event, String id) {
        Primitive primitive = EasyMock.createMock(Primitive.class);
        EasyMock.expect(primitive.id()).andReturn(id).anyTimes();
        EasyMock.expect(primitive.parameterType()).andReturn(TestPrimitives.FailParams.class).anyTimes();
        EasyMock.expect(primitive.outcomeType()).andReturn(TestPrimitives.FailOutcome.class).anyTimes();
        EasyMock.expect(primitive.cycleMeasure()).andReturn(CycleMeasure.NONE).anyTimes();
        EasyMock.expect(primitive.exhaustionOutcome()).andReturn(Optional.empty()).anyTimes();
        EasyMock.expect(primitive.enqueuesJob()).andReturn(false).anyTimes();
        EasyMock.expect(primitive.awaitedEvent()).andReturn(event).anyTimes();
        EasyMock.replay(primitive);
        return primitive;
    }

    @Nested
    @DisplayName("A bounded registry")
    class BoundedRegistry {

        @Test
        @DisplayName("a registry whose awaiting primitives have a bounded row yields no violation")
        void boundedRegistryHasNoViolation() {
            var group = name();
            var primitives = new ArrayList<>(TestPrimitives.wellFormed());
            primitives.add(new TestPrimitives.StartJob());
            var registry = new PrimitiveRegistry(primitives);
            var table = new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.JOB_SETTLED),
                    List.of(new AwaitingBound(BoundSource.JOB_BUDGET)))));

            var violations = AwaitingBoundsCheck.check(registry, table, Map.of("test.start-job", group));

            assertTrue(violations.isEmpty(), "a bounded registry yields no violation");
        }

        @Test
        @DisplayName("matched control: primitives that await NONE need no group and no row")
        void nonePrimitivesNeedNoRow() {
            var registry = new PrimitiveRegistry(TestPrimitives.wellFormed());

            var violations = AwaitingBoundsCheck.check(registry, new AwaitingBoundsTable(List.of()), Map.of());

            assertTrue(violations.isEmpty(), "a NONE primitive needs no group and no row");
        }
    }

    @Nested
    @DisplayName("Matched controls")
    class MatchedControls {

        @Test
        @DisplayName("a primitive awaiting EXTERNAL_STATE without a group is named")
        void awaitingPrimitiveWithoutGroupIsNamed() {
            var registry = new PrimitiveRegistry(List.of(awaiting(AwaitedEvent.EXTERNAL_STATE, "test.external-state")));

            var violations = AwaitingBoundsCheck.check(registry, new AwaitingBoundsTable(List.of()), Map.of());

            assertEquals(List.of(new BoundViolation("test.external-state", Reason.AWAITING_PRIMITIVE_WITHOUT_GROUP)),
                    violations, "an awaiting primitive without a group is named");
        }

        @Test
        @DisplayName("a group without a row names the primitive")
        void groupWithoutRowNamesThePrimitive() {
            var group = name();
            var registry = new PrimitiveRegistry(List.of(awaiting(AwaitedEvent.EXTERNAL_STATE, "test.external-state")));

            var violations = AwaitingBoundsCheck.check(registry, new AwaitingBoundsTable(List.of()),
                    Map.of("test.external-state", group));

            assertEquals(List.of(new BoundViolation("test.external-state", Reason.GROUP_WITHOUT_ROW)), violations,
                    "a group without a row names the primitive");
        }

        @Test
        @DisplayName("a primitive whose event is outside its row is named")
        void eventOutsideTheRowIsNamed() {
            var group = name();
            var registry = new PrimitiveRegistry(List.of(awaiting(AwaitedEvent.JOB_SETTLED, "test.start-job")));
            var table = new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.TASK_SETTLED),
                    List.of(new AwaitingBound(BoundSource.JOB_BUDGET)))));

            var violations = AwaitingBoundsCheck.check(registry, table, Map.of("test.start-job", group));

            assertEquals(List.of(new BoundViolation("test.start-job", Reason.EVENT_OUTSIDE_ROW)), violations,
                    "an event outside the row names the primitive");
        }
    }

    @Nested
    @DisplayName("The shape of a row")
    class RowShape {

        @Test
        @DisplayName("a row without a source is a violation")
        void rowWithoutSourceIsAViolation() {
            var group = name();
            var registry = new PrimitiveRegistry(List.of(awaiting(AwaitedEvent.TIME, "test.time")));
            var table = new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.TIME), List.of())));

            var violations = AwaitingBoundsCheck.check(registry, table, Map.of("test.time", group));

            assertEquals(List.of(new BoundViolation(group, Reason.ROW_WITHOUT_SOURCE)), violations,
                    "a row without a source is a violation");
        }

        @Test
        @DisplayName("operator and resident rows are rows with a source and no bound")
        void unboundedSourcesAreAccepted() {
            var group = name();
            var residentGroup = name();
            var registry = new PrimitiveRegistry(List.of(awaiting(AwaitedEvent.OPERATOR_ACT, "test.operator-act")));
            var groupByPrimitiveId = Map.of("test.operator-act", group);

            var operatorRow = AwaitingBoundsCheck.check(registry,
                    new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.OPERATOR_ACT),
                            List.of(new AwaitingBound(BoundSource.OPERATOR))))),
                    groupByPrimitiveId);
            var residentGroupByPrimitiveId = Map.of("test.operator-act", residentGroup);
            var residentRow = AwaitingBoundsCheck.check(registry,
                    new AwaitingBoundsTable(List.of(row(residentGroup, Set.of(AwaitedEvent.OPERATOR_ACT),
                            List.of(new AwaitingBound(BoundSource.RESIDENT))))),
                    residentGroupByPrimitiveId);

            assertAll("rows without a bound",
                    () -> assertTrue(operatorRow.isEmpty(), "an operator row is a row with a source"),
                    () -> assertTrue(residentRow.isEmpty(), "a resident row is a row with a source"));
        }

        @Test
        @DisplayName("a stall-watched row without a hold is reported")
        void stallWatchedWithoutHoldIsReported() {
            var group = name();
            var blankGroup = name();
            var registry = new PrimitiveRegistry(List.of(awaiting(AwaitedEvent.JOB_SETTLED, "test.ci-wait")));
            var table = new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.JOB_SETTLED),
                    List.of(new AwaitingBound(BoundSource.STALL_WATCHED)))));
            var blankHoldTable = new AwaitingBoundsTable(List.of(AwaitingBounds.builder().group(blankGroup)
                    .awaitedEvents(Set.of(AwaitedEvent.JOB_SETTLED))
                    .bounds(List.of(new AwaitingBound(BoundSource.STALL_WATCHED))).hold(" ").atBound(atBound()).build()));

            var violations = AwaitingBoundsCheck.check(registry, table, Map.of("test.ci-wait", group));
            var blankHoldViolations = AwaitingBoundsCheck.check(registry, blankHoldTable,
                    Map.of("test.ci-wait", blankGroup));

            assertAll("stall-watched holds",
                    () -> assertEquals(List.of(new BoundViolation(group, Reason.STALL_WATCHED_WITHOUT_HOLD)), violations,
                            "a stall-watched row without a hold is reported"),
                    () -> assertEquals(List.of(new BoundViolation(blankGroup, Reason.STALL_WATCHED_WITHOUT_HOLD)),
                            blankHoldViolations, "a blank stall-watched hold is reported"));
        }

        @Test
        @DisplayName("a non-stall-watched row may name a hold")
        void nonStallWatchedRowMayNameAHold() {
            var group = name();
            var registry = new PrimitiveRegistry(List.of(awaiting(AwaitedEvent.TIME, "test.retry-wait")));
            var table = new AwaitingBoundsTable(List.of(AwaitingBounds.builder().group(group)
                    .awaitedEvents(Set.of(AwaitedEvent.TIME)).bounds(List.of(new AwaitingBound(BoundSource.DEADLINE,
                    name())))
                    .hold(name()).atBound(atBound()).build()));

            var violations = AwaitingBoundsCheck.check(registry, table, Map.of("test.retry-wait", group));

            assertTrue(violations.isEmpty(), "a non-stall-watched row may name a hold");
        }

        @Test
        @DisplayName("a counter or deadline reference without a name is reported")
        void namedSourceWithoutNameIsReported() {
            var group = name();
            var registry = new PrimitiveRegistry(List.of(awaiting(AwaitedEvent.TIME, "test.retry-wait")));
            var groupByPrimitiveId = Map.of("test.retry-wait", group);
            var counterRow = AwaitingBoundsCheck.check(registry,
                    new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.TIME),
                            List.of(new AwaitingBound(BoundSource.COUNTER))))),
                    groupByPrimitiveId);
            var deadlineRow = AwaitingBoundsCheck.check(registry,
                    new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.TIME),
                            List.of(new AwaitingBound(BoundSource.DEADLINE))))),
                    groupByPrimitiveId);
            var blankNameRow = AwaitingBoundsCheck.check(registry,
                    new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.TIME),
                            List.of(new AwaitingBound(BoundSource.COUNTER, " "))))),
                    groupByPrimitiveId);

            assertAll("named sources",
                    () -> assertEquals(List.of(new BoundViolation(group, Reason.NAMED_SOURCE_WITHOUT_NAME)), counterRow,
                            "a counter reference without a name is reported"),
                    () -> assertEquals(List.of(new BoundViolation(group, Reason.NAMED_SOURCE_WITHOUT_NAME)),
                            deadlineRow, "a deadline reference without a name is reported"),
                    () -> assertEquals(List.of(new BoundViolation(group, Reason.NAMED_SOURCE_WITHOUT_NAME)),
                            blankNameRow, "a blank counter name is reported as no name"));
        }
    }

    @Nested
    @DisplayName("Rows the registry does not use")
    class SpareRows {

        private final PrimitiveRegistry registry = new PrimitiveRegistry(TestPrimitives.wellFormed());

        @Test
        @DisplayName("a spare row without a source is reported")
        void spareRowWithoutSourceIsReported() {
            var group = name();
            var table = new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.TIME), List.of())));

            var violations = AwaitingBoundsCheck.check(registry, table, Map.of());

            assertEquals(List.of(new BoundViolation(group, Reason.ROW_WITHOUT_SOURCE)), violations,
                    "a spare row without a source is reported");
        }

        @Test
        @DisplayName("a spare stall-watched row without a hold is reported")
        void spareStallWatchedRowWithoutHoldIsReported() {
            var group = name();
            var blankGroup = name();
            var nullHoldTable = new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.JOB_SETTLED),
                    List.of(new AwaitingBound(BoundSource.STALL_WATCHED)))));
            var blankHoldTable = new AwaitingBoundsTable(List.of(AwaitingBounds.builder().group(blankGroup)
                    .awaitedEvents(Set.of(AwaitedEvent.JOB_SETTLED))
                    .bounds(List.of(new AwaitingBound(BoundSource.STALL_WATCHED))).hold(" ").atBound(atBound()).build()));

            var nullHoldViolations = AwaitingBoundsCheck.check(registry, nullHoldTable, Map.of());
            var blankHoldViolations = AwaitingBoundsCheck.check(registry, blankHoldTable, Map.of());

            assertAll("spare stall-watched rows",
                    () -> assertEquals(List.of(new BoundViolation(group, Reason.STALL_WATCHED_WITHOUT_HOLD)),
                            nullHoldViolations, "a spare stall-watched row without a hold is reported"),
                    () -> assertEquals(List.of(new BoundViolation(blankGroup, Reason.STALL_WATCHED_WITHOUT_HOLD)),
                            blankHoldViolations, "a spare stall-watched row with a blank hold is reported"));
        }

        @Test
        @DisplayName("a spare row with a named source without a name is reported")
        void spareNamedSourceWithoutNameIsReported() {
            var counterGroup = name();
            var deadlineGroup = name();
            var counterTable = new AwaitingBoundsTable(List.of(row(counterGroup, Set.of(AwaitedEvent.TIME),
                    List.of(new AwaitingBound(BoundSource.COUNTER)))));
            var deadlineTable = new AwaitingBoundsTable(List.of(row(deadlineGroup, Set.of(AwaitedEvent.TIME),
                    List.of(new AwaitingBound(BoundSource.DEADLINE)))));

            var counterViolations = AwaitingBoundsCheck.check(registry, counterTable, Map.of());
            var deadlineViolations = AwaitingBoundsCheck.check(registry, deadlineTable, Map.of());

            assertAll("spare named sources",
                    () -> assertEquals(List.of(new BoundViolation(counterGroup, Reason.NAMED_SOURCE_WITHOUT_NAME)),
                            counterViolations, "a spare counter reference without a name is reported"),
                    () -> assertEquals(List.of(new BoundViolation(deadlineGroup, Reason.NAMED_SOURCE_WITHOUT_NAME)),
                            deadlineViolations, "a spare deadline reference without a name is reported"));
        }

        @Test
        @DisplayName("matched control: a well-formed spare row is no violation")
        void wellFormedSpareRowIsNoViolation() {
            var group = name();
            var table = new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.TIME),
                    List.of(new AwaitingBound(BoundSource.JOB_BUDGET)))));

            var violations = AwaitingBoundsCheck.check(registry, table, Map.of());

            assertTrue(violations.isEmpty(), "a well-formed spare row is no violation");
        }

        @Test
        @DisplayName("the spare rows follow the registry violations in the order the rows were passed")
        void spareRowsFollowTheRegistryInRowOrder() {
            var usedGroup = name();
            var firstSpare = name();
            var secondSpare = name();
            var awaitingRegistry = new PrimitiveRegistry(
                    List.of(awaiting(AwaitedEvent.JOB_SETTLED, "test.start-job")));
            var table = new AwaitingBoundsTable(List.of(
                    row(usedGroup, Set.of(AwaitedEvent.TASK_SETTLED), List.of(new AwaitingBound(BoundSource.JOB_BUDGET))),
                    row(firstSpare, Set.of(AwaitedEvent.TIME), List.of()),
                    row(secondSpare, Set.of(AwaitedEvent.TIME), List.of())));

            var violations = AwaitingBoundsCheck.check(awaitingRegistry, table, Map.of("test.start-job", usedGroup));

            assertEquals(List.of(new BoundViolation("test.start-job", Reason.EVENT_OUTSIDE_ROW),
                            new BoundViolation(firstSpare, Reason.ROW_WITHOUT_SOURCE),
                            new BoundViolation(secondSpare, Reason.ROW_WITHOUT_SOURCE)), violations,
                    "the registry violation precedes the spare rows");
        }

        @Test
        @DisplayName("two primitives sharing one defective row yield exactly one row violation")
        void twoPrimitivesSharingOneDefectiveRowYieldOneViolation() {
            var group = name();
            var sharedRegistry = new PrimitiveRegistry(List.of(awaiting(AwaitedEvent.JOB_SETTLED, "test.start-job"),
                    awaiting(AwaitedEvent.JOB_SETTLED, "test.ci-wait")));
            var table = new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.JOB_SETTLED), List.of())));

            var violations = AwaitingBoundsCheck.check(sharedRegistry, table,
                    Map.of("test.start-job", group, "test.ci-wait", group));

            assertEquals(List.of(new BoundViolation(group, Reason.ROW_WITHOUT_SOURCE)), violations,
                    "one defective row shared twice is one violation");
        }
    }

    @Nested
    @DisplayName("Mixed, adjacent and unnamed bound references")
    class MixedAdjacentAndUnnamedReferences {

        @Test
        @DisplayName("a row mixing a named reference without its name and a source that takes no name is reported once")
        void rowMixingANamedAndAnUnnamedReferenceIsReported() {
            var group = name();
            var registry = new PrimitiveRegistry(List.of(awaiting(AwaitedEvent.TIME, "test.retry-wait")));
            var withoutName = new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.TIME),
                    List.of(new AwaitingBound(BoundSource.COUNTER), new AwaitingBound(BoundSource.OPERATOR)))));
            var withName = new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.TIME),
                    List.of(new AwaitingBound(BoundSource.COUNTER, name()),
                            new AwaitingBound(BoundSource.OPERATOR)))));

            var withoutNameViolations = AwaitingBoundsCheck.check(registry, withoutName,
                    Map.of("test.retry-wait", group));
            var withNameViolations = AwaitingBoundsCheck.check(registry, withName, Map.of("test.retry-wait", group));

            assertAll("a row of the shape of the specification's rows 7 and 10",
                    () -> assertEquals(List.of(new BoundViolation(group, Reason.NAMED_SOURCE_WITHOUT_NAME)),
                            withoutNameViolations, "the named source without its name is reported"),
                    () -> assertTrue(withNameViolations.isEmpty(), "the same row with its name is no violation"));
        }

        @Test
        @DisplayName("a stall-watched row beside another source still needs its hold")
        void stallWatchedRowBesideAnotherSourceNeedsItsHold() {
            var group = name();
            var registry = new PrimitiveRegistry(List.of(awaiting(AwaitedEvent.JOB_SETTLED, "test.ci-wait")));
            var withoutHold = new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.JOB_SETTLED),
                    List.of(new AwaitingBound(BoundSource.JOB_BUDGET), new AwaitingBound(BoundSource.STALL_WATCHED)))));
            var withHold = new AwaitingBoundsTable(List.of(AwaitingBounds.builder().group(group)
                    .awaitedEvents(Set.of(AwaitedEvent.JOB_SETTLED))
                    .bounds(List.of(new AwaitingBound(BoundSource.JOB_BUDGET),
                            new AwaitingBound(BoundSource.STALL_WATCHED)))
                    .hold(name()).atBound(atBound()).build()));

            var withoutHoldViolations = AwaitingBoundsCheck.check(registry, withoutHold,
                    Map.of("test.ci-wait", group));
            var withHoldViolations = AwaitingBoundsCheck.check(registry, withHold, Map.of("test.ci-wait", group));

            assertAll("a stall-watched source beside another",
                    () -> assertEquals(List.of(new BoundViolation(group, Reason.STALL_WATCHED_WITHOUT_HOLD)),
                            withoutHoldViolations, "the stall-watched source still needs its hold"),
                    () -> assertTrue(withHoldViolations.isEmpty(), "the same row with its hold is no violation"));
        }

        @Test
        @DisplayName("a holder-lease reference takes no name")
        void holderLeaseReferenceTakesNoName() {
            var group = name();
            var registry = new PrimitiveRegistry(List.of(awaiting(AwaitedEvent.JOB_SETTLED, "test.ci-wait")));
            var table = new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.JOB_SETTLED),
                    List.of(new AwaitingBound(BoundSource.HOLDER_LEASE)))));

            var violations = AwaitingBoundsCheck.check(registry, table, Map.of("test.ci-wait", group));

            assertTrue(violations.isEmpty(), "a holder lease reference takes no name");
        }
    }

    @Nested
    @DisplayName("The order of the violations")
    class ViolationOrder {

        @Test
        @DisplayName("a defective row outside the event set reports the row's violation first")
        void defectiveRowOutsideTheEventSetReportsTheRowViolationFirst() {
            var group = name();
            var registry = new PrimitiveRegistry(List.of(awaiting(AwaitedEvent.JOB_SETTLED, "test.start-job")));
            var table = new AwaitingBoundsTable(List.of(row(group, Set.of(AwaitedEvent.TASK_SETTLED), List.of())));

            var violations = AwaitingBoundsCheck.check(registry, table, Map.of("test.start-job", group));

            assertEquals(List.of(new BoundViolation(group, Reason.ROW_WITHOUT_SOURCE),
                            new BoundViolation("test.start-job", Reason.EVENT_OUTSIDE_ROW)), violations,
                    "the row's violation precedes the event one");
        }

        @Test
        @DisplayName("the row's violation kinds keep their order before the event violation")
        void rowViolationKindsKeepTheirOrderBeforeTheEventViolation() {
            var group = name();
            var registry = new PrimitiveRegistry(List.of(awaiting(AwaitedEvent.JOB_SETTLED, "test.ci-wait")));
            var table = new AwaitingBoundsTable(List.of(AwaitingBounds.builder().group(group)
                    .awaitedEvents(Set.of(AwaitedEvent.TASK_SETTLED))
                    .bounds(List.of(new AwaitingBound(BoundSource.STALL_WATCHED),
                            new AwaitingBound(BoundSource.COUNTER)))
                    .atBound(atBound()).build()));

            var violations = AwaitingBoundsCheck.check(registry, table, Map.of("test.ci-wait", group));

            assertEquals(List.of(new BoundViolation(group, Reason.STALL_WATCHED_WITHOUT_HOLD),
                            new BoundViolation(group, Reason.NAMED_SOURCE_WITHOUT_NAME),
                            new BoundViolation("test.ci-wait", Reason.EVENT_OUTSIDE_ROW)), violations,
                    "the row's kinds precede the event violation");
        }
    }

    @Nested
    @DisplayName("The arguments of the check")
    class CheckArguments {

        @Test
        @DisplayName("the check refuses an absent registry, table or group map")
        void checkRefusesAbsentArguments() {
            var registry = new PrimitiveRegistry(TestPrimitives.wellFormed());
            var table = new AwaitingBoundsTable(List.of());
            var groups = Map.<String, String>of();

            assertAll("the arguments of the check",
                    () -> assertEquals("registry", assertThrows(NullPointerException.class,
                                    () -> AwaitingBoundsCheck.check(null, table, groups),
                                    "the check refuses an absent registry").getMessage(),
                            "the refusal names the registry"),
                    () -> assertEquals("table", assertThrows(NullPointerException.class,
                                    () -> AwaitingBoundsCheck.check(registry, null, groups),
                                    "the check refuses an absent table").getMessage(),
                            "the refusal names the table"),
                    () -> assertEquals("groupByPrimitiveId", assertThrows(NullPointerException.class,
                                    () -> AwaitingBoundsCheck.check(registry, table, null),
                                    "the check refuses an absent group map").getMessage(),
                            "the refusal names the group map"));
        }
    }

    @Nested
    @DisplayName("The table")
    class Table {

        @Test
        @DisplayName("the table finds the row of its group and lists the groups")
        void tableFindsTheRowOfItsGroup() {
            var group = name();
            var onlyRow = row(group, Set.of(AwaitedEvent.TIME), List.of(new AwaitingBound(BoundSource.JOB_BUDGET)));
            var table = new AwaitingBoundsTable(List.of(onlyRow));

            assertAll("table lookup",
                    () -> assertEquals(Optional.of(onlyRow), table.find(group), "the table finds the row of a group"),
                    () -> assertTrue(table.find(group + "-absent").isEmpty(), "an unknown group has no row"),
                    () -> assertEquals(Set.of(group), table.groups(), "the table lists the groups it holds"));
        }

        @Test
        @DisplayName("two rows for one group are refused")
        void twoRowsForOneGroupAreRefused() {
            var group = name();
            var first = row(group, Set.of(AwaitedEvent.TIME), List.of(new AwaitingBound(BoundSource.JOB_BUDGET)));
            var second = row(group, Set.of(AwaitedEvent.JOB_SETTLED),
                    List.of(new AwaitingBound(BoundSource.HOLDER_LEASE)));
            var rows = List.of(first, second);

            assertThrows(IllegalArgumentException.class, () -> new AwaitingBoundsTable(rows),
                    "two rows for one group are refused");
        }
    }
}
