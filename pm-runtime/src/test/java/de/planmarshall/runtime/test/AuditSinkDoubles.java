/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.test;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import org.easymock.Capture;
import org.easymock.CaptureType;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;

/**
 * The EasyMock audit sinks of the runtime tests: one that accepts and captures every append, and the names of the
 * records a capture holds.
 */
@UtilityClass
public class AuditSinkDoubles {

    /**
     * @param captured the capture of every append
     * @return an EasyMock sink that accepts and captures every append
     */
    public static AuditSink capturing(Capture<AuditEvent> captured) {
        AuditSink sink = createNiceMock(AuditSink.class);
        sink.append(capture(captured));
        expectLastCall().anyTimes();
        replay(sink);
        return sink;
    }

    /** @return an EasyMock sink that accepts and discards every append */
    public static AuditSink capturing() {
        return capturing(newCapture(CaptureType.ALL));
    }

    /**
     * @param captured the capture of the appends the sink accepts after the refusal
     * @return an EasyMock sink that refuses its first append and captures every later one
     */
    public static AuditSink refusing(Capture<AuditEvent> captured) {
        AuditSink sink = createMock(AuditSink.class);
        sink.append(anyObject(AuditEvent.class));
        expectLastCall().andThrow(new UncheckedIOException(new IOException("the audit log cannot be written")));
        sink.append(capture(captured));
        expectLastCall().anyTimes();
        replay(sink);
        return sink;
    }

    /**
     * A sink for a fixture whose appends may arrive from more than one thread: the events are added to the caller's
     * thread-safe collection, which an EasyMock {@link Capture} is not.
     *
     * @param events the thread-safe collection every append is added to
     * @return an EasyMock sink that accepts and records every append in the collection
     */
    public static AuditSink recording(Collection<AuditEvent> events) {
        Objects.requireNonNull(events, "events");
        AuditSink sink = createNiceMock(AuditSink.class);
        sink.append(anyObject(AuditEvent.class));
        expectLastCall().andAnswer(() -> {
            events.add((AuditEvent) getCurrentArguments()[0]);
            return null;
        }).anyTimes();
        replay(sink);
        return sink;
    }

    /**
     * @param captured the capture of the appends the sink accepted
     * @return the names of the captured records, in their order
     */
    public static List<String> eventNames(Capture<AuditEvent> captured) {
        return captured.getValues().stream().map(AuditEvent::event).toList();
    }
}
