/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.web;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.jspecify.annotations.Nullable;

/**
 * The event stream of one scope (Runtime &amp; Interaction Model § Events per Scope): it publishes events of the
 * closed catalogue the assembly injects, keeps the last {@value #BUFFER_CAPACITY} events for a reconnect and answers
 * a resume from {@code Last-Event-ID}.
 * <p>
 * Event names are opaque here: the stream checks each against the set the assembly injects, the union its producers
 * compose, and refuses a name outside it. An event is never stored beyond the bounded buffer, and an id is held only
 * while its event is in the buffer and the same runtime produced it. A resume whose id is no longer held, or that
 * names a previous runtime, answers one {@code reset} event; a closed stream carries its reason.
 *
 * @since 0.1
 */
public final class ScopeEventStream {

    /** The greatest number of events the buffer holds per stream. */
    public static final int BUFFER_CAPACITY = 1000;

    /** The event name that tells a client to read the scope's resources again. */
    public static final String RESET = "reset";

    /** The event name of a closed stream. */
    public static final String STREAM_CLOSED = "stream.closed";

    private final String runtimeId;
    private final Set<String> catalogue;
    private final ArrayDeque<ScopeEvent> buffer = new ArrayDeque<>(BUFFER_CAPACITY);
    private long lastSeq;
    private long lastResetSeq;
    private @Nullable String closedReason;

    /**
     * @param runtimeId the id of the runtime that started this stream; a resume from another runtime answers
     *                  {@code reset}
     * @param catalogue the injected closed set of event names the stream accepts
     * @throws NullPointerException     if a value is {@code null}
     * @throws IllegalArgumentException if the runtime id is blank
     */
    public ScopeEventStream(String runtimeId, Set<String> catalogue) {
        this.runtimeId = Objects.requireNonNull(runtimeId, "runtimeId");
        this.catalogue = Set.copyOf(Objects.requireNonNull(catalogue, "catalogue"));
        if (runtimeId.isBlank()) {
            throw new IllegalArgumentException("The runtime id is not blank");
        }
    }

    /**
     * Publishes one event of the injected catalogue.
     *
     * @param name  the catalogue name
     * @param scope the scope the event belongs to
     * @param data  the payload data
     * @param at    when the event happened
     * @return the published event with its sequence id
     * @throws NullPointerException     if a required value is {@code null}
     * @throws IllegalArgumentException if the name is not in the injected catalogue or the stream is closed
     */
    public ScopeEvent publish(String name, ScopeEvent.Scope scope, Map<String, Object> data, Instant at) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(data, "data");
        Objects.requireNonNull(at, "at");
        if (!catalogue.contains(name)) {
            throw new IllegalArgumentException("The event name is not in the injected catalogue: " + name);
        }
        if (closedReason != null) {
            throw new IllegalArgumentException("The stream is closed: " + closedReason);
        }
        var event = new ScopeEvent(name, scope, ++lastSeq, at, data);
        buffer.addLast(event);
        while (buffer.size() > BUFFER_CAPACITY) {
            buffer.removeFirst();
        }
        return event;
    }

    /**
     * Answers the events a client missed after the given id, or one {@code reset} event when the id is no longer held
     * by this runtime.
     *
     * @param lastEventId the id the client last saw; {@code null} when it sends none
     * @return the missed events in sequence order, or a single {@code reset} event
     */
    public List<ScopeEvent> resume(@Nullable String lastEventId) {
        if (lastEventId == null) {
            return List.of(resetEvent());
        }
        var parsed = parse(lastEventId);
        if (parsed.isEmpty() || !runtimeId.equals(parsed.get().runtimeId())) {
            return List.of(resetEvent());
        }
        var seq = parsed.get().seq();
        if (seq == lastResetSeq) {
            if (!buffer.isEmpty() && buffer.getFirst().seq() > seq + 1) {
                return List.of(resetEvent());
            }
            return buffer.stream().filter(event -> event.seq() > seq).toList();
        }
        if (buffer.isEmpty() || seq < buffer.getFirst().seq() || seq > lastSeq) {
            return List.of(resetEvent());
        }
        var missed = new ArrayList<ScopeEvent>();
        for (var event : buffer) {
            if (event.seq() > seq) {
                missed.add(event);
            }
        }
        return List.copyOf(missed);
    }

    /**
     * @param event the event
     * @return the opaque id of the event in this stream
     */
    public String idOf(ScopeEvent event) {
        Objects.requireNonNull(event, "event");
        return runtimeId + ":" + event.seq();
    }

    /**
     * Closes the stream with its reason (`device_revoked`, `device_expired` and the others of the catalogue). A
     * further publish is refused.
     *
     * @param reason the reason the stream closed
     * @throws NullPointerException     if the reason is {@code null}
     * @throws IllegalArgumentException if the reason is blank
     */
    public void close(String reason) {
        Objects.requireNonNull(reason, "reason");
        if (reason.isBlank()) {
            throw new IllegalArgumentException("A closed stream carries a reason");
        }
        if (closedReason == null) {
            closedReason = reason;
        }
    }

    /** @return the reason the stream closed; empty while it is open */
    public Optional<String> closedReason() {
        return Optional.ofNullable(closedReason);
    }

    /** @return whether the stream is closed */
    public boolean isClosed() {
        return closedReason != null;
    }

    /** @return the number of events currently held in the buffer */
    public int bufferedCount() {
        return buffer.size();
    }

    private ScopeEvent resetEvent() {
        lastResetSeq = ++lastSeq;
        return new ScopeEvent(RESET, new ScopeEvent.Scope("stream", runtimeId, null), lastResetSeq, Instant.EPOCH,
                Map.of());
    }

    private static Optional<Parsed> parse(String id) {
        var separator = id.lastIndexOf(':');
        if (separator <= 0 || separator == id.length() - 1) {
            return Optional.empty();
        }
        try {
            var seq = Long.parseLong(id.substring(separator + 1));
            return seq < 1 ? Optional.empty() : Optional.of(new Parsed(id.substring(0, separator), seq));
        } catch (NumberFormatException _) {
            return Optional.empty();
        }
    }

    private record Parsed(String runtimeId, long seq) {
    }
}
