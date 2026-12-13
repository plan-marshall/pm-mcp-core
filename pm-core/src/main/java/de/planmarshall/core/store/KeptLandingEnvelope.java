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
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.undeclared;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;

/**
 * The kept landing envelope {@code plans/<plan_id>/landing-envelope.json} (Store Schemas § Kept Landing Envelope): the
 * envelope of a plan whose landing could not be delivered, held in the plan directory as
 * {@code {format_version, envelope}}.
 * <p>
 * The file is written and replaced only by the server under the plan lock, through the plan scope's transaction so that
 * the plan's digest sidecar covers it. A late finding carried out while the envelope is kept appends one entry to the
 * envelope's {@code late_findings} by a replace. No writer deletes the file: it stays in the plan directory and travels
 * with it into the archive, and the epic's landing reconciliation delivers it unchanged, skipping one whose
 * {@code plan_id} {@code landings.jsonl} already records ({@link LandingDelivery#reconcile}).
 *
 * @since 0.1
 */
public final class KeptLandingEnvelope {

    /** The name of the kept envelope below the plan directory. */
    public static final String FILE_NAME = "landing-envelope.json";

    /** The one format version of the kept envelope document. */
    public static final int FORMAT_VERSION = 1;

    private static final String FIELD_ENVELOPE = "envelope";

    /** The members of the kept envelope document, in the order of the file. */
    public static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_ENVELOPE);

    /** The members the kept envelope document requires: every one of them. */
    public static final List<String> REQUIRED = MEMBERS;

    private final JournalScope scope;
    private final LockManager lockManager;
    private final AuditSink auditSink;
    private final Clock clock;

    /**
     * @param scope       the plan's journal scope
     * @param lockManager the lock manager of the runtime
     * @param auditSink   where the records the plan's transactions owe are handed over
     * @param clock       the clock of the plan's transactions
     * @throws IllegalArgumentException if the scope is not a plan scope
     */
    public KeptLandingEnvelope(JournalScope scope, LockManager lockManager, AuditSink auditSink, Clock clock) {
        this.scope = Objects.requireNonNull(scope, "scope");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
        if (scope.type() != JournalScopeType.PLAN) {
            throw new IllegalArgumentException("The kept landing envelope lies in the plan's scope: "
                    + scope.type().wireName());
        }
    }

    /** @return the file, absolute and normalized */
    public Path store() {
        return scope.resolve(FILE_NAME);
    }

    /** @return the plan the envelope belongs to */
    public String planId() {
        return Objects.requireNonNull(scope.scopeId(), "planId");
    }

    /**
     * Reads the kept envelope without a lock.
     *
     * @return the envelope; empty when the plan keeps none
     * @throws StoreRefusal         if the document exists but does not have the one shape of a kept envelope
     * @throws UncheckedIOException if the document exists and cannot be read
     */
    public Optional<LandingEnvelope> read() {
        var file = store();
        return StoreSnapshot.read(file).content().map(document -> decode(file, document));
    }

    /**
     * Writes or replaces the kept envelope, in one transaction on the plan lock that records the file's digest in the
     * plan's sidecar.
     *
     * @param envelope the envelope
     * @throws UncheckedIOException   if the document cannot be written
     * @throws InternalFaultException if the lock of the plan must not be acquired by the transaction
     */
    public void write(LandingEnvelope envelope) {
        Objects.requireNonNull(envelope, FIELD_ENVELOPE);
        LandingEnvelopeCodec.planId(envelope).filter(envelopePlanId -> !envelopePlanId.equals(planId()))
                .ifPresent(envelopePlanId -> {
                    throw new IllegalArgumentException(
                            "The envelope's plan_id is the plan's: %s, not %s".formatted(planId(), envelopePlanId));
                });
        replace(document(envelope));
    }

    /**
     * Appends one late finding to the kept envelope's {@code late_findings} by a replace, under the plan lock.
     *
     * @param finding the late finding
     * @return the envelope as it was written
     * @throws StoreRefusal           if the plan keeps no readable envelope
     * @throws UncheckedIOException   if the document cannot be read or written
     * @throws InternalFaultException if the lock of the plan must not be acquired by the transaction
     */
    public LandingEnvelope appendLateFinding(LateFinding finding) {
        Objects.requireNonNull(finding, "finding");
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var file = store();
            var envelope = StoreSnapshot.read(file).content()
                    .map(document -> decode(file, document))
                    .orElseThrow(() -> StoreRefusal.absent(file, FORMAT_VERSION));
            var members = new LinkedHashMap<>(envelope.members());
            members.put(LandingEnvelopeCodec.FIELD_LATE_FINDINGS,
                    appendTo(members.get(LandingEnvelopeCodec.FIELD_LATE_FINDINGS), finding.toJson()));
            var changed = new LandingEnvelope(members);
            var scopeTransaction = ScopeTransaction.open(transaction, scope, auditSink, clock);
            scopeTransaction.replace(FILE_NAME, document(changed));
            scopeTransaction.commit();
            return changed;
        }
    }

    /**
     * Appends the JSON text of one finding to the array's text; an empty array becomes the array of the one finding.
     */
    private static String appendTo(@Nullable String array, String element) {
        if (array == null || "[]".equals(array.strip())) {
            return "[" + element + "]";
        }
        var trimmed = array.strip();
        return trimmed.substring(0, trimmed.length() - 1) + "," + element + "]";
    }

    private void replace(byte[] document) {
        ensureDirectory();
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var scopeTransaction = ScopeTransaction.open(transaction, scope, auditSink, clock);
            scopeTransaction.replace(FILE_NAME, document);
            scopeTransaction.commit();
        }
    }

    private void ensureDirectory() {
        try {
            Files.createDirectories(scope.pathBase());
            Files.createDirectories(scope.journalFile().getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("Plan directory cannot be created: " + scope.pathBase(), e);
        }
    }

    private static byte[] document(LandingEnvelope envelope) {
        LandingEnvelopeCodec.write(envelope);
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, FORMAT_VERSION);
            generator.writeFieldName(FIELD_ENVELOPE);
            LandingEnvelopeCodec.write(generator, envelope);
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("The kept landing envelope cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the document was read from, named by a refusal
     * @param document a kept envelope document
     * @return the envelope
     * @throws StoreRefusal if the document does not have the one shape of a kept envelope
     */
    static LandingEnvelope decode(Path file, byte[] document) {
        return StrictJson.read(file, document, FORMAT_VERSION, parser -> {
            LandingEnvelope envelope = null;
            var seen = new HashSet<String>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = nextField(parser, seen);
                switch (field) {
                    case FIELD_FORMAT_VERSION -> {
                        // the version was checked before the document was read
                    }
                    case FIELD_ENVELOPE -> envelope = LandingEnvelopeCodec.read(parser);
                    default -> throw undeclared(field);
                }
            }
            requireFields(seen, "kept landing envelope", REQUIRED.toArray(String[]::new));
            return Objects.requireNonNull(envelope, FIELD_ENVELOPE);
        });
    }

    /**
     * One blocking finding carried out after the merge (Phase Workflows Specification, Landing Envelope,
     * {@code late_findings[]}).
     *
     * @param findingId the finding's identity
     * @param source    where the finding came from
     * @param severity  its severity
     * @param carriedTo where it was carried to
     * @since 0.1
     */
    @Builder
    public record LateFinding(String findingId, String source, String severity, String carriedTo) {

        /**
         * @throws IllegalArgumentException if a member is empty
         * @throws NullPointerException     if a member is {@code null}
         */
        public LateFinding {
            requireText(findingId, "finding_id");
            requireText(source, "source");
            requireText(severity, "severity");
            requireText(carriedTo, "carried_to");
        }

        private static void requireText(String value, String name) {
            Objects.requireNonNull(value, name);
            if (value.isEmpty()) {
                throw new IllegalArgumentException("'%s' is at least one character".formatted(name));
            }
        }

        /** @return the finding as the one JSON object the envelope carries */
        public String toJson() {
            var out = new ByteArrayOutputStream();
            try (JsonGenerator generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
                generator.writeStartObject();
                generator.writeStringField("finding_id", findingId);
                generator.writeStringField("source", source);
                generator.writeStringField("severity", severity);
                generator.writeStringField("carried_to", carriedTo);
                generator.writeEndObject();
            } catch (IOException e) {
                throw new UncheckedIOException("The late finding cannot be written", e);
            }
            return out.toString(StandardCharsets.UTF_8);
        }
    }
}
