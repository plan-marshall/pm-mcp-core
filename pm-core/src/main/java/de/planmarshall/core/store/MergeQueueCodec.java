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

import static de.planmarshall.core.store.StrictJson.FIELD_FORMAT_VERSION;
import static de.planmarshall.core.store.StrictJson.instant;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.requireArray;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;
import static de.planmarshall.core.store.StrictJson.writeInstant;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.MergeMutex.Document;
import de.planmarshall.core.store.MergeMutex.Holder;
import de.planmarshall.core.store.MergeMutex.RepositoryQueue;
import de.planmarshall.core.store.MergeMutex.Waiting;

/**
 * Reads and writes {@code state/merge-queue.json}: {@code {"format_version": 1, "repositories": {"<repository key>":
 * {"holder": <lease> | null, "waiting": [{"owner": <owner>, "enqueued_at": <instant>, "released": true}]}}}} (Store
 * Schemas § Machine Lease Stores).
 * <p>
 * The member {@code released} of a waiting entry is optional: the writer emits it only as {@code true}, for a plan
 * that released the holder slot for an asynchronous wait and keeps its FIFO position without being eligible for
 * admission, and the reader takes an absent member as {@code false}. An ordinary waiter is therefore written without
 * it, and a document written before the member existed reads unchanged.
 * <p>
 * The reader accepts exactly that shape and nothing else: every required member, only the declared members, each at
 * most once, the current format version, canonical instants and valid owners; a refusal is a {@link StoreRefusal}
 * naming the store file. The writer emits the repositories in key order, so the same document is written byte for
 * byte.
 *
 * @since 0.1
 */
@UtilityClass
public class MergeQueueCodec {

    private static final String FIELD_REPOSITORIES = "repositories";
    private static final String FIELD_HOLDER = "holder";
    private static final String FIELD_WAITING = "waiting";
    private static final String FIELD_OWNER = "owner";
    private static final String FIELD_ACQUIRED_AT = "acquired_at";
    private static final String FIELD_HEARTBEAT_AT = "heartbeat_at";
    private static final String FIELD_LEASE_EXPIRES_AT = "lease_expires_at";
    private static final String FIELD_ENQUEUED_AT = "enqueued_at";
    private static final String FIELD_RELEASED = "released";
    private static final String FIELD_PROJECT_ID = "project_id";
    private static final String FIELD_SCOPE_TYPE = "scope_type";
    private static final String FIELD_SCOPE_ID = "scope_id";
    private static final String FIELD_HOLDER_INSTANCE = "holder_instance";
    private static final String FIELD_ORPHANED_AT = "orphaned_at";
    private static final String FIELD_RUNTIME_PID = "runtime_pid";
    private static final String FIELD_RUNTIME_STARTED_AT = "runtime_started_at";

    /**
     * @param document the document to write
     * @return the document, UTF-8 encoded
     */
    public static byte[] write(Document document) {
        Objects.requireNonNull(document, "document");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, MergeMutex.FORMAT_VERSION);
            generator.writeObjectFieldStart(FIELD_REPOSITORIES);
            var repositories = document.repositories().entrySet().stream()
                    .sorted(Comparator.comparing(Map.Entry::getKey));
            for (var repository : (Iterable<Map.Entry<String, RepositoryQueue>>) repositories::iterator) {
                generator.writeFieldName(repository.getKey());
                writeQueue(generator, repository.getValue());
            }
            generator.writeEndObject();
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("Merge-queue document cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the store file the document was read from, named by a refusal
     * @param document a merge-queue document, UTF-8 encoded
     * @return the document
     * @throws StoreRefusal if the document declares another format version or is unreadable
     */
    public static Document read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, MergeMutex.FORMAT_VERSION, MergeQueueCodec::readDocument);
    }

    private static void writeQueue(JsonGenerator generator, RepositoryQueue queue) throws IOException {
        generator.writeStartObject();
        if (queue.holder() == null) {
            generator.writeNullField(FIELD_HOLDER);
        } else {
            generator.writeFieldName(FIELD_HOLDER);
            writeHolder(generator, queue.holder());
        }
        generator.writeArrayFieldStart(FIELD_WAITING);
        for (var entry : queue.waiting()) {
            generator.writeStartObject();
            generator.writeFieldName(FIELD_OWNER);
            writeOwner(generator, entry.owner());
            writeInstant(generator, FIELD_ENQUEUED_AT, entry.enqueuedAt());
            if (entry.released()) {
                generator.writeBooleanField(FIELD_RELEASED, true);
            }
            generator.writeEndObject();
        }
        generator.writeEndArray();
        generator.writeEndObject();
    }

    private static void writeHolder(JsonGenerator generator, Holder holder) throws IOException {
        generator.writeStartObject();
        generator.writeFieldName(FIELD_OWNER);
        writeOwner(generator, holder.owner());
        writeInstant(generator, FIELD_ACQUIRED_AT, holder.acquiredAt());
        writeInstant(generator, FIELD_HEARTBEAT_AT, holder.heartbeatAt());
        writeInstant(generator, FIELD_LEASE_EXPIRES_AT, holder.leaseExpiresAt());
        generator.writeEndObject();
    }

    private static void writeOwner(JsonGenerator generator, LeaseOwner owner) throws IOException {
        generator.writeStartObject();
        generator.writeStringField(FIELD_PROJECT_ID, owner.projectId());
        generator.writeStringField(FIELD_SCOPE_TYPE, owner.scopeType().wireName());
        if (owner.scopeId() == null) {
            generator.writeNullField(FIELD_SCOPE_ID);
        } else {
            generator.writeStringField(FIELD_SCOPE_ID, owner.scopeId());
        }
        generator.writeObjectFieldStart(FIELD_HOLDER_INSTANCE);
        generator.writeNumberField(FIELD_RUNTIME_PID, owner.holderInstance().runtimePid());
        writeInstant(generator, FIELD_RUNTIME_STARTED_AT, owner.holderInstance().runtimeStartedAt());
        generator.writeEndObject();
        writeInstant(generator, FIELD_ORPHANED_AT, owner.orphanedAt());
        generator.writeEndObject();
    }

    private static Document readDocument(JsonParser parser) throws IOException {
        requireObject(parser, "merge-queue document");
        Map<String, RepositoryQueue> repositories = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> StrictJson.integer(parser, field);
                case FIELD_REPOSITORIES -> repositories = readRepositories(parser);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "merge-queue document", FIELD_FORMAT_VERSION, FIELD_REPOSITORIES);
        return new Document(repositories);
    }

    private static Map<String, RepositoryQueue> readRepositories(JsonParser parser) throws IOException {
        requireObject(parser, FIELD_REPOSITORIES);
        var repositories = new LinkedHashMap<String, RepositoryQueue>();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            if (field.isBlank()) {
                throw unreadable("'%s' holds a blank repository key".formatted(FIELD_REPOSITORIES));
            }
            repositories.put(field, readQueue(parser, field));
        }
        return repositories;
    }

    private static RepositoryQueue readQueue(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable Holder holder = null;
        var holderSeen = false;
        List<Waiting> waiting = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_HOLDER -> {
                    holder = parser.currentToken() == JsonToken.VALUE_NULL ? null : readHolder(parser);
                    holderSeen = true;
                }
                case FIELD_WAITING -> waiting = readWaiting(parser, name);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_HOLDER, FIELD_WAITING);
        if (!holderSeen) {
            throw unreadable("'%s.holder' is required".formatted(name));
        }
        try {
            return new RepositoryQueue(holder, waiting == null ? List.of() : waiting);
        } catch (IllegalArgumentException e) {
            throw unreadable(e.getMessage(), e);
        }
    }

    private static Holder readHolder(JsonParser parser) throws IOException {
        requireObject(parser, FIELD_HOLDER);
        @Nullable LeaseOwner owner = null;
        @Nullable Instant acquiredAt = null;
        @Nullable Instant heartbeatAt = null;
        @Nullable Instant leaseExpiresAt = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_OWNER -> owner = LeaseCodec.readOwner(parser, false);
                case FIELD_ACQUIRED_AT -> acquiredAt = instant(parser, field);
                case FIELD_HEARTBEAT_AT -> heartbeatAt = instant(parser, field);
                case FIELD_LEASE_EXPIRES_AT -> leaseExpiresAt = instant(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, FIELD_HOLDER, FIELD_OWNER, FIELD_ACQUIRED_AT, FIELD_HEARTBEAT_AT,
                FIELD_LEASE_EXPIRES_AT);
        try {
            return Holder.builder().owner(owner).acquiredAt(acquiredAt).heartbeatAt(heartbeatAt)
                    .leaseExpiresAt(leaseExpiresAt).build();
        } catch (IllegalArgumentException e) {
            throw unreadable(e.getMessage(), e);
        }
    }

    private static List<Waiting> readWaiting(JsonParser parser, String repository) throws IOException {
        requireArray(parser, FIELD_WAITING);
        var waiting = new ArrayList<Waiting>();
        var seenOwners = new ArrayList<LeaseOwner>();
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            requireObject(parser, FIELD_WAITING);
            @Nullable LeaseOwner owner = null;
            @Nullable Instant enqueuedAt = null;
            var released = false;
            var seen = new HashSet<String>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = nextField(parser, seen);
                switch (field) {
                    case FIELD_OWNER -> owner = LeaseCodec.readOwner(parser, false);
                    case FIELD_ENQUEUED_AT -> enqueuedAt = instant(parser, field);
                    case FIELD_RELEASED -> released = StrictJson.bool(parser, field);
                    default -> throw undeclared(field);
                }
            }
            requireFields(seen, FIELD_WAITING, FIELD_OWNER, FIELD_ENQUEUED_AT);
            if (owner == null) {
                throw unreadable("'%s.owner' is required".formatted(FIELD_WAITING));
            }
            var entryOwner = owner;
            if (seenOwners.stream().anyMatch(existing -> sameScope(existing, entryOwner))) {
                throw unreadable("repository '%s' queues the same owning scope twice".formatted(repository));
            }
            seenOwners.add(entryOwner);
            try {
                waiting.add(new Waiting(entryOwner, enqueuedAt, released));
            } catch (IllegalArgumentException e) {
                throw unreadable(e.getMessage(), e);
            }
        }
        return waiting;
    }

    private static boolean sameScope(LeaseOwner left, LeaseOwner right) {
        return left.projectId().equals(right.projectId()) && left.scopeType() == right.scopeType()
                && Objects.equals(left.scopeId(), right.scopeId());
    }
}
