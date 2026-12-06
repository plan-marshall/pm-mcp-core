/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.service.InternalFaultException.Reason;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The contract of the lock manager towards its callers (PM-IMPL-7): what a refused out-of-order acquisition hands to
 * the audit log and to the failing call.
 */
@EnableGeneratorController
@DisplayName("Lock contract")
class LockContractTest {

    private static final Path BASE = Path.of("/pm-base");
    // static: an arbitrary project id that only forms the lock paths the event echoes
    private static final String PROJECT =
            "p" + CoreGenerators.lowerCaseWords(3, 10).next();
    // static: an arbitrary plan id that only forms the lock path the event echoes
    private static final String PLAN_ID =
            "p" + CoreGenerators.lowerCaseWords(3, 10).next();
    private static final LockKey WORKSPACE = LockKey.workspace(BASE, PROJECT);
    private static final LockKey QUEUE = LockKey.queue(BASE, PROJECT);
    private static final LockKey PLAN = LockKey.plan(BASE, PROJECT, PLAN_ID);
    private static final String WORKSPACE_LOCK = "/pm-base/projects/" + PROJECT + "/locks/workspace.lock";
    private static final String QUEUE_LOCK = "/pm-base/projects/" + PROJECT + "/locks/queue.lock";
    private static final String PLAN_LOCK = "/pm-base/projects/" + PROJECT + "/locks/plan-" + PLAN_ID + ".lock";

    @Nested
    @DisplayName("audit event")
    class AuditEvents {

        @Test
        @DisplayName("a lock order violation is the event lock_order_violation of category store with outcome refused")
        void lockOrderViolation() {
            var event = AuditEvent.lockOrderViolation(List.of(WORKSPACE, QUEUE), PLAN);

            assertAll(
                    () -> assertEquals("lock_order_violation", event.event(), "lock order violation event name"),
                    () -> assertEquals("store", event.category(), "lock order violation category is store"),
                    () -> assertEquals("refused", event.outcome(), "lock order violation outcome is refused"));
        }

        @Test
        @DisplayName("its details are exactly held and requested, as lock paths")
        void details() {
            var event = AuditEvent.lockOrderViolation(List.of(WORKSPACE, QUEUE), PLAN);

            assertEquals(Map.of("held", List.of(WORKSPACE_LOCK, QUEUE_LOCK), "requested", PLAN_LOCK), event.details(),
                    "details name the held and requested lock paths");
        }

        @Test
        @DisplayName("an event keeps its details apart from the map it was built from")
        void detailsAreCopied() {
            var source = new HashMap<String, Object>(Map.of("requested", PLAN_LOCK));
            var event = new AuditEvent("lock_order_violation", "store", "refused", source);

            source.put("held", List.of());
            var details = event.details();
            var held = List.of();

            assertAll(
                    () -> assertEquals(Set.of("requested"), event.details().keySet(), "the details have one key"),
                    () -> assertThrows(UnsupportedOperationException.class,
                            () -> details.put("held", held), "the details map is unmodifiable"));
        }

        @Test
        @DisplayName("an event without a name, a category, an outcome or details is refused")
        void missingComponents() {
            Map<String, Object> details = Map.of();

            assertAll(
                    () -> assertThrows(NullPointerException.class,
                            () -> new AuditEvent(null, "store", "refused", details),
                            "an audit event needs its name"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new AuditEvent("lock_order_violation", null, "refused", details),
                            "an audit event needs its category"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new AuditEvent("lock_order_violation", "store", null, details),
                            "an audit event needs its outcome"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new AuditEvent("lock_order_violation", "store", "refused", null),
                            "an audit event needs its details"));
        }

        @Test
        @DisplayName("a sink receives the events in the order they are appended")
        void sink() {
            var appended = new ArrayList<AuditEvent>();
            AuditSink sink = appended::add;
            var first = AuditEvent.lockOrderViolation(List.of(QUEUE), PLAN);
            var second = AuditEvent.lockOrderViolation(List.of(QUEUE), WORKSPACE);

            sink.append(first);
            sink.append(second);

            assertEquals(List.of(first, second), appended, "the sink keeps the append order");
        }
    }

    @Nested
    @DisplayName("internal fault")
    class InternalFault {

        @Test
        @DisplayName("a lock order violation carries its reason and the details of its audit event")
        void reasonAndDetails() {
            var fault = InternalFaultException.lockOrderViolation(List.of(WORKSPACE, QUEUE), PLAN);

            assertAll(
                    () -> assertEquals(Reason.LOCK_ORDER_VIOLATION, fault.reason(), "the fault carries its reason"),
                    () -> assertEquals("lock_order_violation", fault.reason().code(),
                            "the reason code is the event name"),
                    () -> assertEquals(AuditEvent.lockOrderViolation(List.of(WORKSPACE, QUEUE), PLAN).details(),
                            fault.details(), "the fault carries the audit event details"));
        }

        @Test
        @DisplayName("its message names the requested and the held lock paths and no other path")
        void message() {
            var fault = InternalFaultException.lockOrderViolation(List.of(WORKSPACE, QUEUE), PLAN);

            var paths = Pattern.compile("/[^\\s',\\]]+").matcher(fault.getMessage()).results()
                    .map(MatchResult::group).toList();

            assertEquals(List.of(PLAN_LOCK, WORKSPACE_LOCK, QUEUE_LOCK), paths,
                    "the message names the three lock paths");
        }

        @Test
        @DisplayName("the reason of a fault is closed and starts with the lock order violation")
        void reasons() {
            assertEquals(Reason.LOCK_ORDER_VIOLATION, Reason.values()[0], "the violation opens the closed reasons");
        }

        @Test
        @DisplayName("a fault without a reason, a message or details is refused")
        void missingArguments() {
            Map<String, Object> details = Map.of();
            var message = Generators.letterStrings(5, 20).next();

            assertAll(
                    () -> assertThrows(NullPointerException.class,
                            () -> new InternalFaultException(null, message, details), "a fault needs its reason"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new InternalFaultException(Reason.LOCK_ORDER_VIOLATION, null, details),
                            "a fault needs its message"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new InternalFaultException(Reason.LOCK_ORDER_VIOLATION, message, null),
                            "a fault needs its details"));
        }

        @Test
        @DisplayName("a fault that was serialized keeps its reason and its message and has no details")
        void serialized() throws Exception {
            var fault = InternalFaultException.lockOrderViolation(List.of(QUEUE), PLAN);
            var bytes = new ByteArrayOutputStream();
            try (var out = new ObjectOutputStream(bytes)) {
                out.writeObject(fault);
            }

            InternalFaultException restored;
            try (var in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                restored = (InternalFaultException) in.readObject();
            }

            assertAll(
                    () -> assertEquals(Reason.LOCK_ORDER_VIOLATION, restored.reason(),
                            "the reason survives serialization"),
                    () -> assertEquals(fault.getMessage(), restored.getMessage(),
                            "the message survives serialization"),
                    () -> assertTrue(restored.details().isEmpty(), "the restored fault has no details"),
                    () -> assertFalse(fault.details().isEmpty(), "the original fault still has details"));
        }
    }
}
