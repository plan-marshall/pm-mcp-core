/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Finding.CiFailure;
import de.planmarshall.core.findings.Finding.ProviderRef;
import de.planmarshall.core.findings.Finding.Reading;
import de.planmarshall.core.findings.Finding.Screen;
import de.planmarshall.core.findings.Finding.Security;

/**
 * Writes and reads the canonical JSON document of a {@link Finding} (PM-IMPL-2, Store Schemas § Findings Ledger
 * Record).
 * <p>
 * The writer produces one JSON object, UTF-8 encoded, with every member of the schema {@code FindingRecord} present and
 * in schema order, except {@code finding_type}, which is written only when the finding carries one (a mutation finding
 * and a security guard removal); an absent value of the other members is written as a JSON {@code null}. The reader
 * accepts one JSON object and nothing
 * else: only the declared members, each at most once, the members the schema requires, each with its one JSON type,
 * every enumeration's declared wire names, an RFC 3339 instant with an offset (normalized to an {@link Instant}) and
 * the schema's constraints enforced by hand (the codec is stricter than the JSON-schema validation on the date-time
 * format and integer ranges); the optional schema defaults {@code transmit_outcome}, {@code resolve_state} and
 * {@code evidence.claim_refuted} apply when absent. Whatever does not parse is refused as an
 * {@link IllegalArgumentException} naming what is wrong.
 * <p>
 * No schema validator is consulted at run time: this class is the strict codec, and the test-scope schema check pins it
 * to {@code finding-record.schema.json}.
 *
 * @since 0.1
 */
@UtilityClass
public class FindingCodec {

    private static final JsonFactory JSON = new JsonFactory();

    private static final Pattern DATE_TIME = Pattern.compile(
            "^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?(Z|[+-]\\d{2}:\\d{2})$");

    private static final String FIELD_FORMAT_VERSION = "format_version";
    private static final String FIELD_FINDING_ID = "finding_id";
    private static final String FIELD_SOURCE = "source";
    private static final String FIELD_FINDING_TYPE = "finding_type";
    private static final String FIELD_PROVIDER = "provider";
    private static final String FIELD_CI_FAILURE = "ci_failure";
    private static final String FIELD_PHASE = "phase";
    private static final String FIELD_QUEUE_TASK_ID = "queue_task_id";
    private static final String FIELD_BATCH_ID = "batch_id";
    private static final String FIELD_SCREEN = "screen";
    private static final String FIELD_REQUIREMENT_REFS = "requirement_refs";
    private static final String FIELD_SEVERITY = "severity";
    private static final String FIELD_SUBMITTED_SEVERITY = "submitted_severity";
    private static final String FIELD_SECURITY = "security";
    private static final String FIELD_BLOCKING = "blocking";
    private static final String FIELD_STATUS = "status";
    private static final String FIELD_RULE_ID = "rule_id";
    private static final String FIELD_DOMAIN = "domain";
    private static final String FIELD_DISPOSITION = "disposition";
    private static final String FIELD_SUPPRESS_REASON = "suppress_reason";
    static final String FIELD_INTRODUCED_BY = "introduced_by";
    private static final String FIELD_RESOLUTION = "resolution";
    private static final String FIELD_SCOPE_CLASS = "scope_class";
    static final String FIELD_CARRIED_TO = "carried_to";
    private static final String FIELD_FILE_PATH = "file_path";
    private static final String FIELD_LINE = "line";
    private static final String FIELD_SUMMARY = "summary";
    private static final String FIELD_BODY = "body";
    private static final String FIELD_AUTHOR = "author";
    private static final String FIELD_BOT_KIND = "bot_kind";
    private static final String FIELD_RAISED_AT_HEAD = "raised_at_head";
    private static final String FIELD_READING = "reading";
    private static final String FIELD_REVIEWED_COMMIT_SHA = "reviewed_commit_sha";
    private static final String FIELD_EDIT_MARKER = "edit_marker";
    static final String FIELD_EVIDENCE = "evidence";
    private static final String FIELD_PROVIDER_REF = "provider_ref";
    private static final String FIELD_DISPOSITION_RATIONALE = "disposition_rationale";
    private static final String FIELD_TRANSMIT_OUTCOME = "transmit_outcome";
    private static final String FIELD_TRANSMIT_REASON = "transmit_reason";
    private static final String FIELD_TRANSMIT_DISPOSITION = "transmit_disposition";
    private static final String FIELD_RESPONDED_AT = "responded_at";
    private static final String FIELD_RESOLVE_STATE = "resolve_state";
    private static final String FIELD_CREATED_AT = "created_at";
    private static final String FIELD_UPDATED_AT = "updated_at";

    private static final String FIELD_CHECK_NAME = "check_name";
    private static final String FIELD_FAILURE_CLASS = "failure_class";
    private static final String FIELD_FAILURE_KIND = "failure_kind";
    private static final String FIELD_REQUIRED_CHECK = "required_check";
    private static final String FIELD_VERDICT = "verdict";
    private static final String FIELD_WITHHELD = "withheld";
    private static final String FIELD_SPANS = "spans";
    private static final String FIELD_START = "start";
    private static final String FIELD_END = "end";
    private static final String FIELD_REASON = "reason";
    private static final String FIELD_INGRESS = "ingress";
    private static final String FIELD_ATTACKER_POSITION = "attacker_position";
    private static final String FIELD_PRIVILEGES_REQUIRED = "privileges_required";
    private static final String FIELD_EVIDENCE_LEVEL = "evidence_level";
    private static final String FIELD_REPRODUCED_TEST = "reproduced_test";
    private static final String FIELD_CAP_RULE = "cap_rule";
    static final String FIELD_REMEDIATION_CLASS = "remediation_class";
    static final String FIELD_ROUND = "round";
    static final String FIELD_COMMIT_SHA = "commit_sha";
    static final String FIELD_TARGET = "target";
    static final String FIELD_REF = "ref";
    static final String FIELD_CARRIED_AT = "carried_at";
    static final String FIELD_CLASS = "class";
    static final String FIELD_CLAIM_REFUTED = "claim_refuted";
    private static final String FIELD_PR_NUMBER = "pr_number";
    private static final String FIELD_THREAD_ID = "thread_id";
    private static final String FIELD_COMMENT_ID = "comment_id";
    private static final String FIELD_COMMENT_KIND = "comment_kind";
    private static final String FIELD_ISSUE_KEY = "issue_key";

    /** The members of the ledger record, in the order of the schema. */
    public static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_FINDING_ID, FIELD_SOURCE,
            FIELD_FINDING_TYPE, FIELD_PROVIDER, FIELD_CI_FAILURE, FIELD_PHASE, FIELD_QUEUE_TASK_ID, FIELD_BATCH_ID,
            FIELD_SCREEN, FIELD_REQUIREMENT_REFS, FIELD_SEVERITY, FIELD_SUBMITTED_SEVERITY, FIELD_SECURITY,
            FIELD_BLOCKING, FIELD_STATUS, FIELD_RULE_ID, FIELD_DOMAIN, FIELD_DISPOSITION, FIELD_SUPPRESS_REASON,
            FIELD_INTRODUCED_BY, FIELD_RESOLUTION, FIELD_SCOPE_CLASS, FIELD_CARRIED_TO, FIELD_FILE_PATH, FIELD_LINE,
            FIELD_SUMMARY, FIELD_BODY, FIELD_AUTHOR, FIELD_BOT_KIND, FIELD_RAISED_AT_HEAD, FIELD_READING,
            FIELD_REVIEWED_COMMIT_SHA, FIELD_EDIT_MARKER, FIELD_EVIDENCE, FIELD_PROVIDER_REF,
            FIELD_DISPOSITION_RATIONALE, FIELD_TRANSMIT_OUTCOME, FIELD_TRANSMIT_REASON, FIELD_TRANSMIT_DISPOSITION,
            FIELD_RESPONDED_AT, FIELD_RESOLVE_STATE, FIELD_CREATED_AT, FIELD_UPDATED_AT);

    /** The members the schema requires at the top level. */
    public static final List<String> REQUIRED = List.of(FIELD_FORMAT_VERSION, FIELD_FINDING_ID, FIELD_SOURCE,
            FIELD_SEVERITY, FIELD_BLOCKING, FIELD_STATUS, FIELD_RESOLUTION, FIELD_SUMMARY, FIELD_CREATED_AT);

    /**
     * @param finding the finding to write
     * @return its canonical JSON document, UTF-8 encoded, without a trailing line break
     */
    public static byte[] write(Finding finding) {
        Objects.requireNonNull(finding, "finding");
        var out = new ByteArrayOutputStream();
        try (var generator = JSON.createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, finding.formatVersion());
            generator.writeStringField(FIELD_FINDING_ID, finding.findingId());
            generator.writeStringField(FIELD_SOURCE, finding.source().wireName());
            if (finding.findingType() != null) {
                generator.writeStringField(FIELD_FINDING_TYPE, finding.findingType().wireName());
            }
            writeNullableString(generator, FIELD_PROVIDER, finding.provider());
            writeCiFailure(generator, finding.ciFailure());
            writeNullableWire(generator, FIELD_PHASE, finding.phase(), FindingPhase::wireName);
            writeNullableString(generator, FIELD_QUEUE_TASK_ID, finding.queueTaskId());
            writeNullableString(generator, FIELD_BATCH_ID, finding.batchId());
            writeScreen(generator, finding.screen());
            writeRequirementRefs(generator, finding.requirementRefs());
            generator.writeStringField(FIELD_SEVERITY, finding.severity().wireName());
            writeNullableWire(generator, FIELD_SUBMITTED_SEVERITY, finding.submittedSeverity(), Severity::wireName);
            writeSecurity(generator, finding.security());
            generator.writeBooleanField(FIELD_BLOCKING, finding.blocking());
            generator.writeStringField(FIELD_STATUS, finding.status().wireName());
            writeNullableString(generator, FIELD_RULE_ID, finding.ruleId());
            writeNullableString(generator, FIELD_DOMAIN, finding.domain());
            writeDisposition(generator, finding.disposition());
            writeNullableWire(generator, FIELD_SUPPRESS_REASON, finding.suppressReason(), SuppressReason::wireName);
            FindingNestedCodec.writeIntroducedBy(generator, finding.introducedBy());
            generator.writeStringField(FIELD_RESOLUTION, finding.resolution().wireName());
            writeNullableWire(generator, FIELD_SCOPE_CLASS, finding.scopeClass(), ScopeClass::wireName);
            FindingNestedCodec.writeCarriedTo(generator, finding.carriedTo());
            writeNullableString(generator, FIELD_FILE_PATH, finding.filePath());
            writeNullableInteger(generator, FIELD_LINE, finding.line());
            generator.writeStringField(FIELD_SUMMARY, finding.summary());
            writeNullableString(generator, FIELD_BODY, finding.body());
            writeNullableString(generator, FIELD_AUTHOR, finding.author());
            writeNullableString(generator, FIELD_BOT_KIND, finding.botKind());
            writeNullableString(generator, FIELD_RAISED_AT_HEAD, finding.raisedAtHead());
            writeReading(generator, finding.reading());
            writeNullableString(generator, FIELD_REVIEWED_COMMIT_SHA, finding.reviewedCommitSha());
            writeNullableInstant(generator, FIELD_EDIT_MARKER, finding.editMarker());
            FindingNestedCodec.writeEvidence(generator, finding.evidence());
            writeProviderRef(generator, finding.providerRef());
            writeNullableString(generator, FIELD_DISPOSITION_RATIONALE, finding.dispositionRationale());
            generator.writeStringField(FIELD_TRANSMIT_OUTCOME, finding.transmitOutcome().wireName());
            writeNullableWire(generator, FIELD_TRANSMIT_REASON, finding.transmitReason(), TransmitReason::wireName);
            writeNullableString(generator, FIELD_TRANSMIT_DISPOSITION, finding.transmitDisposition());
            writeNullableInstant(generator, FIELD_RESPONDED_AT, finding.respondedAt());
            generator.writeStringField(FIELD_RESOLVE_STATE, finding.resolveState().wireName());
            writeInstant(generator, FIELD_CREATED_AT, finding.createdAt());
            writeNullableInstant(generator, FIELD_UPDATED_AT, finding.updatedAt());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("Finding record cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param document a finding record, UTF-8 encoded
     * @return the finding of the document
     * @throws IllegalArgumentException if the document does not have the one shape of a finding record or breaks one
     *                                  of its rules; the message names what is wrong
     */
    public static Finding read(byte[] document) {
        Objects.requireNonNull(document, "document");
        try (var parser = JSON.createParser(document)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw refused("the document must be a JSON object");
            }
            var finding = readFinding(parser);
            if (parser.nextToken() != null) {
                throw refused("content after the finding record");
            }
            return finding;
        } catch (IOException e) {
            throw refused("the document is not JSON: " + describe(e), e);
        }
    }

    private static Finding readFinding(JsonParser parser) throws IOException {
        @Nullable Integer formatVersion = null;
        @Nullable TransmitOutcome transmitOutcome = null;
        @Nullable ResolveState resolveState = null;
        var builder = Finding.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            if (FIELD_FORMAT_VERSION.equals(field)) {
                formatVersion = integer(parser, field);
            } else if (FIELD_TRANSMIT_OUTCOME.equals(field)) {
                transmitOutcome = wireValue(parser, field, TransmitOutcome::fromWireName);
            } else if (FIELD_RESOLVE_STATE.equals(field)) {
                resolveState = wireValue(parser, field, ResolveState::fromWireName);
            } else if (!readScalarField(builder, parser, field) && !readOtherField(builder, parser, field)) {

                throw undeclared(field);
            }
        }
        requireFields(seen, "finding record", REQUIRED.toArray(String[]::new));
        if (formatVersion != Finding.FORMAT_VERSION) {
            throw refused("'format_version' must be %d, not %s".formatted(Finding.FORMAT_VERSION, formatVersion));
        }
        builder.formatVersion(formatVersion)
                .transmitOutcome(transmitOutcome == null ? TransmitOutcome.PENDING : transmitOutcome)
                .resolveState(resolveState == null ? ResolveState.NOT_APPLICABLE : resolveState);
        try {
            return builder.build();
        } catch (IllegalArgumentException | NullPointerException e) {
            throw refused("the finding record breaks a rule: " + e.getMessage(), e);
        }
    }

    private static boolean readScalarField(Object target, JsonParser parser, String field) throws IOException {
        var builder = (Finding.FindingBuilder) target;
        switch (field) {
            case FIELD_FINDING_ID -> builder.findingId(string(parser, field));
            case FIELD_SOURCE -> builder.source(wireValue(parser, field, FindingSourceKind::fromWireName));
            case FIELD_FINDING_TYPE -> builder.findingType(
                    nullableWireValue(parser, field, FindingType::fromWireName).orElse(null));
            case FIELD_PROVIDER -> builder.provider(nullableString(parser, field).orElse(null));
            case FIELD_PHASE -> builder.phase(
                    nullableWireValue(parser, field, FindingPhase::fromWireName).orElse(null));
            case FIELD_QUEUE_TASK_ID -> builder.queueTaskId(nullableString(parser, field).orElse(null));
            case FIELD_BATCH_ID -> builder.batchId(nullableString(parser, field).orElse(null));
            case FIELD_SEVERITY -> builder.severity(wireValue(parser, field, Severity::fromWireName));
            case FIELD_SUBMITTED_SEVERITY -> builder.submittedSeverity(
                    nullableWireValue(parser, field, Severity::fromWireName).orElse(null));
            case FIELD_BLOCKING -> builder.blocking(bool(parser, field));
            case FIELD_STATUS -> builder.status(wireValue(parser, field, FindingStatus::fromWireName));
            case FIELD_RULE_ID -> builder.ruleId(nullableString(parser, field).orElse(null));
            case FIELD_DOMAIN -> builder.domain(nullableString(parser, field).orElse(null));
            case FIELD_DISPOSITION -> builder.disposition(nullableDisposition(parser, field).orElse(null));
            case FIELD_SUPPRESS_REASON -> builder.suppressReason(
                    nullableWireValue(parser, field, SuppressReason::fromWireName).orElse(null));
            case FIELD_RESOLUTION -> builder.resolution(wireValue(parser, field, Resolution::fromWireName));
            case FIELD_SCOPE_CLASS -> builder.scopeClass(
                    nullableWireValue(parser, field, ScopeClass::fromWireName).orElse(null));
            case FIELD_FILE_PATH -> builder.filePath(nullableString(parser, field).orElse(null));
            case FIELD_LINE -> builder.line(nullableInteger(parser, field).orElse(null));
            case FIELD_SUMMARY -> builder.summary(string(parser, field));
            case FIELD_BODY -> builder.body(nullableString(parser, field).orElse(null));
            default -> {
                return false;
            }
        }
        return true;
    }

    private static boolean readOtherField(Object target, JsonParser parser, String field) throws IOException {
        var builder = (Finding.FindingBuilder) target;
        switch (field) {
            case FIELD_AUTHOR -> builder.author(nullableString(parser, field).orElse(null));
            case FIELD_BOT_KIND -> builder.botKind(nullableString(parser, field).orElse(null));
            case FIELD_RAISED_AT_HEAD -> builder.raisedAtHead(nullableString(parser, field).orElse(null));
            case FIELD_READING -> builder.reading(nullableReading(parser, field).orElse(null));
            case FIELD_REVIEWED_COMMIT_SHA -> builder.reviewedCommitSha(
                    nullableString(parser, field).orElse(null));
            case FIELD_EDIT_MARKER -> builder.editMarker(nullableInstant(parser, field).orElse(null));
            case FIELD_REQUIREMENT_REFS -> builder.requirementRefs(
                    readRequirementRefs(parser, field).orElse(null));
            case FIELD_CI_FAILURE -> builder.ciFailure(
                    nullable(parser, field, FindingCodec::readCiFailure).orElse(null));
            case FIELD_SCREEN -> builder.screen(
                    nullable(parser, field, FindingCodec::readScreen).orElse(null));
            case FIELD_SECURITY -> builder.security(
                    nullable(parser, field, FindingCodec::readSecurity).orElse(null));
            case FIELD_INTRODUCED_BY -> builder.introducedBy(
                    FindingNestedCodec.readIntroducedBy(parser, field).orElse(null));
            case FIELD_CARRIED_TO -> builder.carriedTo(
                    FindingNestedCodec.readCarriedTo(parser, field).orElse(null));
            case FIELD_EVIDENCE -> builder.evidence(
                    FindingNestedCodec.readEvidence(parser, field).orElse(null));
            case FIELD_PROVIDER_REF -> builder.providerRef(
                    nullable(parser, field, FindingCodec::readProviderRef).orElse(null));
            case FIELD_DISPOSITION_RATIONALE -> builder.dispositionRationale(
                    nullableString(parser, field).orElse(null));
            case FIELD_TRANSMIT_REASON -> builder.transmitReason(
                    nullableWireValue(parser, field, TransmitReason::fromWireName).orElse(null));
            case FIELD_TRANSMIT_DISPOSITION -> builder.transmitDisposition(
                    nullableString(parser, field).orElse(null));
            case FIELD_RESPONDED_AT -> builder.respondedAt(nullableInstant(parser, field).orElse(null));
            case FIELD_CREATED_AT -> builder.createdAt(instant(parser, field));
            case FIELD_UPDATED_AT -> builder.updatedAt(nullableInstant(parser, field).orElse(null));
            default -> {
                return false;
            }
        }
        return true;
    }

    private static CiFailure readCiFailure(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String checkName = null;
        CiFailure.FailureClass failureClass = null;
        CiFailure.FailureKind failureKind = null;
        @Nullable Boolean requiredCheck = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_CHECK_NAME -> checkName = string(parser, field);
                case FIELD_FAILURE_CLASS -> failureClass = wireValue(parser, field,
                        CiFailure.FailureClass::fromWireName);
                case FIELD_FAILURE_KIND -> failureKind = wireValue(parser, field, CiFailure.FailureKind::fromWireName);
                case FIELD_REQUIRED_CHECK -> requiredCheck = bool(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_CHECK_NAME, FIELD_FAILURE_CLASS, FIELD_FAILURE_KIND, FIELD_REQUIRED_CHECK);
        return new CiFailure(checkName, failureClass, failureKind, requiredCheck);
    }

    private static Screen readScreen(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        Screen.Verdict verdict = null;
        @Nullable Boolean withheld = null;
        var spans = new ArrayList<Screen.Span>();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_VERDICT -> verdict = wireValue(parser, field, Screen.Verdict::fromWireName);
                case FIELD_WITHHELD -> withheld = bool(parser, field);
                case FIELD_SPANS -> spans.addAll(readSpans(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_VERDICT, FIELD_WITHHELD);
        return new Screen(verdict, withheld, spans);
    }

    private static List<Screen.Span> readSpans(JsonParser parser, String name) throws IOException {
        requireArray(parser, name);
        var spans = new ArrayList<Screen.Span>();
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            spans.add(readSpan(parser));
        }
        return spans;
    }

    private static Screen.Span readSpan(JsonParser parser) throws IOException {
        requireObject(parser, "span");
        @Nullable Integer start = null;
        @Nullable Integer end = null;
        @Nullable String reason = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_START -> start = integer(parser, field);
                case FIELD_END -> end = integer(parser, field);
                case FIELD_REASON -> reason = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "screen span", FIELD_START, FIELD_END, FIELD_REASON);
        return new Screen.Span(start, end, reason);
    }

    private static Optional<List<String>> readRequirementRefs(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        requireArray(parser, field);
        var refs = new ArrayList<String>();
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            refs.add(string(parser, field));
        }
        return Optional.of(refs);
    }

    private static Security readSecurity(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        Security.Ingress ingress = null;
        Security.AttackerPosition attackerPosition = null;
        Security.PrivilegesRequired privilegesRequired = null;
        Security.EvidenceLevel evidenceLevel = null;
        @Nullable String reproducedTest = null;
        @Nullable String capRule = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_INGRESS -> ingress = readIngress(parser, field);
                case FIELD_ATTACKER_POSITION -> attackerPosition = wireValue(parser, field,
                        Security.AttackerPosition::fromWireName);
                case FIELD_PRIVILEGES_REQUIRED -> privilegesRequired = wireValue(parser, field,
                        Security.PrivilegesRequired::fromWireName);
                case FIELD_EVIDENCE_LEVEL -> evidenceLevel = wireValue(parser, field,
                        Security.EvidenceLevel::fromWireName);
                case FIELD_REPRODUCED_TEST -> reproducedTest = nullableString(parser, field).orElse(null);
                case FIELD_CAP_RULE -> capRule = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_INGRESS, FIELD_ATTACKER_POSITION, FIELD_PRIVILEGES_REQUIRED,
                FIELD_EVIDENCE_LEVEL);
        return new Security(ingress, attackerPosition, privilegesRequired, evidenceLevel, reproducedTest, capRule);
    }

    private static Security.Ingress readIngress(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String filePath = null;
        @Nullable Integer line = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FILE_PATH -> filePath = string(parser, field);
                case FIELD_LINE -> line = integer(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_FILE_PATH, FIELD_LINE);
        return new Security.Ingress(filePath, line);
    }

    private static Optional<Disposition> nullableDisposition(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        var name = string(parser, field);
        try {
            return Optional.of(Disposition.valueOf(name));
        } catch (IllegalArgumentException _) {
            throw refused("'%s' has the undeclared value '%s'".formatted(field, name));
        }
    }

    private static Optional<Reading> nullableReading(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        var value = integer(parser, field);
        return Optional.of(Reading.fromValue(value).orElseThrow(
                () -> refused("'%s' has the undeclared value %d".formatted(field, value))));
    }

    private static ProviderRef readProviderRef(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable Integer prNumber = null;
        @Nullable String threadId = null;
        @Nullable String commentId = null;
        ProviderRef.CommentKind commentKind = null;
        @Nullable String issueKey = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_PR_NUMBER -> prNumber = nullableInteger(parser, field).orElse(null);
                case FIELD_THREAD_ID -> threadId = nullableString(parser, field).orElse(null);
                case FIELD_COMMENT_ID -> commentId = nullableString(parser, field).orElse(null);
                case FIELD_COMMENT_KIND -> commentKind = nullableWireValue(parser, field,
                        ProviderRef.CommentKind::fromWireName).orElse(null);
                case FIELD_ISSUE_KEY -> issueKey = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        return new ProviderRef(prNumber, threadId, commentId, commentKind, issueKey);
    }

    private static void writeCiFailure(JsonGenerator generator, @Nullable CiFailure failure) throws IOException {
        if (failure == null) {
            generator.writeNullField(FIELD_CI_FAILURE);
            return;
        }
        generator.writeObjectFieldStart(FIELD_CI_FAILURE);
        generator.writeStringField(FIELD_CHECK_NAME, failure.checkName());
        generator.writeStringField(FIELD_FAILURE_CLASS, failure.failureClass().wireName());
        generator.writeStringField(FIELD_FAILURE_KIND, failure.failureKind().wireName());
        generator.writeBooleanField(FIELD_REQUIRED_CHECK, failure.requiredCheck());
        generator.writeEndObject();
    }

    private static void writeScreen(JsonGenerator generator, @Nullable Screen screen) throws IOException {
        if (screen == null) {
            generator.writeNullField(FIELD_SCREEN);
            return;
        }
        generator.writeObjectFieldStart(FIELD_SCREEN);
        generator.writeStringField(FIELD_VERDICT, screen.verdict().wireName());
        generator.writeBooleanField(FIELD_WITHHELD, screen.withheld());
        generator.writeArrayFieldStart(FIELD_SPANS);
        for (var span : screen.spans()) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_START, span.start());
            generator.writeNumberField(FIELD_END, span.end());
            generator.writeStringField(FIELD_REASON, span.reason());
            generator.writeEndObject();
        }
        generator.writeEndArray();
        generator.writeEndObject();
    }

    private static void writeRequirementRefs(JsonGenerator generator, @Nullable List<String> refs) throws IOException {
        if (refs == null) {
            generator.writeNullField(FIELD_REQUIREMENT_REFS);
            return;
        }
        generator.writeArrayFieldStart(FIELD_REQUIREMENT_REFS);
        for (var ref : refs) {
            generator.writeString(ref);
        }
        generator.writeEndArray();
    }

    private static void writeSecurity(JsonGenerator generator, @Nullable Security security) throws IOException {
        if (security == null) {
            generator.writeNullField(FIELD_SECURITY);
            return;
        }
        generator.writeObjectFieldStart(FIELD_SECURITY);
        generator.writeObjectFieldStart(FIELD_INGRESS);
        generator.writeStringField(FIELD_FILE_PATH, security.ingress().filePath());
        generator.writeNumberField(FIELD_LINE, security.ingress().line());
        generator.writeEndObject();
        generator.writeStringField(FIELD_ATTACKER_POSITION, security.attackerPosition().wireName());
        generator.writeStringField(FIELD_PRIVILEGES_REQUIRED, security.privilegesRequired().wireName());
        generator.writeStringField(FIELD_EVIDENCE_LEVEL, security.evidenceLevel().wireName());
        writeNullableString(generator, FIELD_REPRODUCED_TEST, security.reproducedTest());
        writeNullableString(generator, FIELD_CAP_RULE, security.capRule());
        generator.writeEndObject();
    }

    private static void writeDisposition(JsonGenerator generator, @Nullable Disposition disposition) throws IOException {
        if (disposition == null) {
            generator.writeNullField(FIELD_DISPOSITION);
        } else {
            generator.writeStringField(FIELD_DISPOSITION, disposition.name());
        }
    }

    private static void writeReading(JsonGenerator generator, @Nullable Reading reading) throws IOException {
        if (reading == null) {
            generator.writeNullField(FIELD_READING);
        } else {
            generator.writeNumberField(FIELD_READING, reading.value());
        }
    }

    private static void writeProviderRef(JsonGenerator generator, @Nullable ProviderRef ref) throws IOException {
        if (ref == null) {
            generator.writeNullField(FIELD_PROVIDER_REF);
            return;
        }
        generator.writeObjectFieldStart(FIELD_PROVIDER_REF);
        writeNullableInteger(generator, FIELD_PR_NUMBER, ref.prNumber());
        writeNullableString(generator, FIELD_THREAD_ID, ref.threadId());
        writeNullableString(generator, FIELD_COMMENT_ID, ref.commentId());
        writeNullableWire(generator, FIELD_COMMENT_KIND, ref.commentKind(), ProviderRef.CommentKind::wireName);
        writeNullableString(generator, FIELD_ISSUE_KEY, ref.issueKey());
        generator.writeEndObject();
    }

    static void writeNullableString(JsonGenerator generator, String field, @Nullable String value)
            throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, value);
        }
    }

    private static void writeNullableInteger(JsonGenerator generator, String field, @Nullable Integer value)
            throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeNumberField(field, value);
        }
    }

    private static <E> void writeNullableWire(JsonGenerator generator, String field, @Nullable E value,
            Function<E, String> wireName) throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, wireName.apply(value));
        }
    }

    private static void writeNullableInstant(JsonGenerator generator, String field, @Nullable Instant value)
            throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, writtenInstant(field, value));
        }
    }

    static void writeInstant(JsonGenerator generator, String field, Instant value) throws IOException {
        generator.writeStringField(field, writtenInstant(field, value));
    }

    private static String writtenInstant(String field, Instant value) {
        var text = value.toString();
        if (!DATE_TIME.matcher(text).matches()) {
            throw refused("'%s' is outside the schema's date-time range: %s".formatted(field, text));
        }
        return text;
    }

    static void requireObject(JsonParser parser, String name) {
        if (parser.currentToken() != JsonToken.START_OBJECT) {
            throw refused("'%s' must be an object".formatted(name));
        }
    }

    private static void requireArray(JsonParser parser, String name) {
        if (parser.currentToken() != JsonToken.START_ARRAY) {
            throw refused("'%s' must be an array".formatted(name));
        }
    }

    static void requireFields(Set<String> seen, String object, String... required) {
        for (var field : required) {
            if (!seen.contains(field)) {
                throw refused("member '%s' of the %s is missing".formatted(field, object));
            }
        }
    }

    static String nextField(JsonParser parser, Set<String> seen) throws IOException {
        var field = parser.currentName();
        if (!seen.add(field)) {
            throw refused("member '%s' twice".formatted(field));
        }
        parser.nextToken();
        return field;
    }

    static String string(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() != JsonToken.VALUE_STRING) {
            throw refused("'%s' must be a string".formatted(field));
        }
        return parser.getText();
    }

    static Optional<String> nullableString(JsonParser parser, String field) throws IOException {
        return parser.currentToken() == JsonToken.VALUE_NULL ? Optional.empty() : Optional.of(string(parser, field));
    }

    static Integer integer(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() != JsonToken.VALUE_NUMBER_INT) {
            throw refused("'%s' must be an integer".formatted(field));
        }
        var value = parser.getLongValue();
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw refused("'%s' is out of range: %s".formatted(field, value));
        }
        return (int) value;
    }

    private static Optional<Integer> nullableInteger(JsonParser parser, String field) throws IOException {
        return parser.currentToken() == JsonToken.VALUE_NULL ? Optional.empty() : Optional.of(integer(parser, field));
    }

    static Boolean bool(JsonParser parser, String field) {
        var token = parser.currentToken();
        if (token != JsonToken.VALUE_TRUE && token != JsonToken.VALUE_FALSE) {
            throw refused("'%s' must be a boolean".formatted(field));
        }
        return token == JsonToken.VALUE_TRUE;
    }

    static <E> E wireValue(JsonParser parser, String field, Function<String, Optional<E>> lookup)
            throws IOException {
        var wireName = string(parser, field);
        return lookup.apply(wireName)
                .orElseThrow(() -> refused("'%s' has the undeclared value '%s'".formatted(field, wireName)));
    }

    private static <E> Optional<E> nullableWireValue(JsonParser parser, String field,
            Function<String, Optional<E>> lookup) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        return Optional.of(wireValue(parser, field, lookup));
    }

    private static <T> Optional<T> nullable(JsonParser parser, String name, Reader<T> reader) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        return Optional.of(reader.read(parser, name));
    }

    static Instant instant(JsonParser parser, String field) throws IOException {
        var text = string(parser, field);
        if (!DATE_TIME.matcher(text).matches()) {
            throw refused("'%s' is not in the schema's date-time shape: %s".formatted(field, text));
        }
        try {
            return OffsetDateTime.parse(text).toInstant();
        } catch (DateTimeException e) {
            throw refused("'%s' is not an instant: %s".formatted(field, text), e);
        }
    }

    private static Optional<Instant> nullableInstant(JsonParser parser, String field) throws IOException {
        return parser.currentToken() == JsonToken.VALUE_NULL ? Optional.empty() : Optional.of(instant(parser, field));
    }

    static IllegalArgumentException undeclared(String field) {
        return refused("undeclared member '%s'".formatted(field));
    }

    private static IllegalArgumentException refused(String detail) {
        return new IllegalArgumentException("Finding record refused: " + detail);
    }

    private static IllegalArgumentException refused(String detail, Throwable cause) {
        return new IllegalArgumentException("Finding record refused: " + detail, cause);
    }

    private static String describe(IOException e) {
        if (e instanceof JsonProcessingException malformed && malformed.getLocation() != null) {
            return malformed.getOriginalMessage() + " (line " + malformed.getLocation().getLineNr() + ", column "
                    + malformed.getLocation().getColumnNr() + ")";
        }
        return String.valueOf(e.getMessage());
    }

    /** Reads one nested object of the record. */
    @FunctionalInterface
    private interface Reader<T> {

        /**
         * @param parser the parser, positioned on the value
         * @param name   the name of the member in a refusal
         * @return the value
         * @throws IOException if the document does not parse as JSON
         */
        T read(JsonParser parser, String name) throws IOException;
    }
}
