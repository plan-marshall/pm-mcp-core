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

import de.planmarshall.core.findings.Finding.CarriedTo;
import de.planmarshall.core.findings.Finding.CiFailure;
import de.planmarshall.core.findings.Finding.Evidence;
import de.planmarshall.core.findings.Finding.IntroducedBy;
import de.planmarshall.core.findings.Finding.ProviderRef;
import de.planmarshall.core.findings.Finding.Reading;
import de.planmarshall.core.findings.Finding.Screen;
import de.planmarshall.core.findings.Finding.Security;

/**
 * Writes and reads the canonical JSON document of a {@link Finding} (PM-IMPL-2, Store Schemas § Findings Ledger
 * Record).
 * <p>
 * The writer produces one JSON object, UTF-8 encoded, with every member of the schema {@code FindingRecord} present and
 * in schema order; an absent value is written as a JSON {@code null}. The reader accepts one JSON object and nothing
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
            "^[0-9]{4}-(0[1-9]|1[0-2])-(0[1-9]|[12][0-9]|3[01])T([01][0-9]|2[0-3]):[0-5][0-9]:[0-5][0-9]"
                    + "(\\.[0-9]+)?(Z|[+-]((0[0-9]|1[0-7]):[0-5][0-9]|18:00))$");

    private static final String FIELD_FORMAT_VERSION = "format_version";
    private static final String FIELD_FINDING_ID = "finding_id";
    private static final String FIELD_SOURCE = "source";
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
    private static final String FIELD_INTRODUCED_BY = "introduced_by";
    private static final String FIELD_RESOLUTION = "resolution";
    private static final String FIELD_SCOPE_CLASS = "scope_class";
    private static final String FIELD_CARRIED_TO = "carried_to";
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
    private static final String FIELD_EVIDENCE = "evidence";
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
    private static final String FIELD_CAP_RULE = "cap_rule";
    private static final String FIELD_REMEDIATION_CLASS = "remediation_class";
    private static final String FIELD_ROUND = "round";
    private static final String FIELD_COMMIT_SHA = "commit_sha";
    private static final String FIELD_TARGET = "target";
    private static final String FIELD_REF = "ref";
    private static final String FIELD_CARRIED_AT = "carried_at";
    private static final String FIELD_CLASS = "class";
    private static final String FIELD_CLAIM_REFUTED = "claim_refuted";
    private static final String FIELD_PR_NUMBER = "pr_number";
    private static final String FIELD_THREAD_ID = "thread_id";
    private static final String FIELD_COMMENT_ID = "comment_id";
    private static final String FIELD_COMMENT_KIND = "comment_kind";
    private static final String FIELD_ISSUE_KEY = "issue_key";

    /** The members of the ledger record, in the order of the schema. */
    public static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_FINDING_ID, FIELD_SOURCE,
            FIELD_PROVIDER, FIELD_CI_FAILURE, FIELD_PHASE, FIELD_QUEUE_TASK_ID, FIELD_BATCH_ID, FIELD_SCREEN,
            FIELD_REQUIREMENT_REFS, FIELD_SEVERITY, FIELD_SUBMITTED_SEVERITY, FIELD_SECURITY, FIELD_BLOCKING,
            FIELD_STATUS, FIELD_RULE_ID, FIELD_DOMAIN, FIELD_DISPOSITION, FIELD_SUPPRESS_REASON, FIELD_INTRODUCED_BY,
            FIELD_RESOLUTION, FIELD_SCOPE_CLASS, FIELD_CARRIED_TO, FIELD_FILE_PATH, FIELD_LINE, FIELD_SUMMARY,
            FIELD_BODY, FIELD_AUTHOR, FIELD_BOT_KIND, FIELD_RAISED_AT_HEAD, FIELD_READING, FIELD_REVIEWED_COMMIT_SHA,
            FIELD_EDIT_MARKER, FIELD_EVIDENCE, FIELD_PROVIDER_REF, FIELD_DISPOSITION_RATIONALE, FIELD_TRANSMIT_OUTCOME,
            FIELD_TRANSMIT_REASON, FIELD_TRANSMIT_DISPOSITION, FIELD_RESPONDED_AT, FIELD_RESOLVE_STATE,
            FIELD_CREATED_AT, FIELD_UPDATED_AT);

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
            writeIntroducedBy(generator, finding.introducedBy());
            generator.writeStringField(FIELD_RESOLUTION, finding.resolution().wireName());
            writeNullableWire(generator, FIELD_SCOPE_CLASS, finding.scopeClass(), ScopeClass::wireName);
            writeCarriedTo(generator, finding.carriedTo());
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
            writeEvidence(generator, finding.evidence());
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
        @Nullable String findingId = null;
        @Nullable FindingSourceKind source = null;
        @Nullable String provider = null;
        @Nullable CiFailure ciFailure = null;
        @Nullable FindingPhase phase = null;
        @Nullable String queueTaskId = null;
        @Nullable String batchId = null;
        @Nullable Screen screen = null;
        @Nullable List<String> requirementRefs = null;
        @Nullable Severity severity = null;
        @Nullable Severity submittedSeverity = null;
        @Nullable Security security = null;
        @Nullable Boolean blocking = null;
        @Nullable FindingStatus status = null;
        @Nullable String ruleId = null;
        @Nullable String domain = null;
        @Nullable Disposition disposition = null;
        @Nullable SuppressReason suppressReason = null;
        @Nullable IntroducedBy introducedBy = null;
        @Nullable Resolution resolution = null;
        @Nullable ScopeClass scopeClass = null;
        @Nullable CarriedTo carriedTo = null;
        @Nullable String filePath = null;
        @Nullable Integer line = null;
        @Nullable String summary = null;
        @Nullable String body = null;
        @Nullable String author = null;
        @Nullable String botKind = null;
        @Nullable String raisedAtHead = null;
        @Nullable Reading reading = null;
        @Nullable String reviewedCommitSha = null;
        @Nullable Instant editMarker = null;
        @Nullable Evidence evidence = null;
        @Nullable ProviderRef providerRef = null;
        @Nullable String dispositionRationale = null;
        @Nullable TransmitOutcome transmitOutcome = null;
        @Nullable TransmitReason transmitReason = null;
        @Nullable String transmitDisposition = null;
        @Nullable Instant respondedAt = null;
        @Nullable ResolveState resolveState = null;
        @Nullable Instant createdAt = null;
        @Nullable Instant updatedAt = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> formatVersion = integer(parser, field);
                case FIELD_FINDING_ID -> findingId = string(parser, field);
                case FIELD_SOURCE -> source = wireValue(parser, field, FindingSourceKind::fromWireName);
                case FIELD_PROVIDER -> provider = nullableString(parser, field).orElse(null);
                case FIELD_CI_FAILURE -> ciFailure = nullable(parser, field, FindingCodec::readCiFailure);
                case FIELD_PHASE -> phase = nullableWireValue(parser, field, FindingPhase::fromWireName);
                case FIELD_QUEUE_TASK_ID -> queueTaskId = nullableString(parser, field).orElse(null);
                case FIELD_BATCH_ID -> batchId = nullableString(parser, field).orElse(null);
                case FIELD_SCREEN -> screen = nullable(parser, field, FindingCodec::readScreen);
                case FIELD_REQUIREMENT_REFS -> requirementRefs = readRequirementRefs(parser, field);
                case FIELD_SEVERITY -> severity = wireValue(parser, field, Severity::fromWireName);
                case FIELD_SUBMITTED_SEVERITY -> submittedSeverity = nullableWireValue(parser, field,
                        Severity::fromWireName);
                case FIELD_SECURITY -> security = nullable(parser, field, FindingCodec::readSecurity);
                case FIELD_BLOCKING -> blocking = bool(parser, field);
                case FIELD_STATUS -> status = wireValue(parser, field, FindingStatus::fromWireName);
                case FIELD_RULE_ID -> ruleId = nullableString(parser, field).orElse(null);
                case FIELD_DOMAIN -> domain = nullableString(parser, field).orElse(null);
                case FIELD_DISPOSITION -> disposition = nullableDisposition(parser, field);
                case FIELD_SUPPRESS_REASON -> suppressReason = nullableWireValue(parser, field,
                        SuppressReason::fromWireName);
                case FIELD_INTRODUCED_BY -> introducedBy = nullable(parser, field, FindingCodec::readIntroducedBy);
                case FIELD_RESOLUTION -> resolution = wireValue(parser, field, Resolution::fromWireName);
                case FIELD_SCOPE_CLASS -> scopeClass = nullableWireValue(parser, field, ScopeClass::fromWireName);
                case FIELD_CARRIED_TO -> carriedTo = nullable(parser, field, FindingCodec::readCarriedTo);
                case FIELD_FILE_PATH -> filePath = nullableString(parser, field).orElse(null);
                case FIELD_LINE -> line = nullableInteger(parser, field).orElse(null);
                case FIELD_SUMMARY -> summary = string(parser, field);
                case FIELD_BODY -> body = nullableString(parser, field).orElse(null);
                case FIELD_AUTHOR -> author = nullableString(parser, field).orElse(null);
                case FIELD_BOT_KIND -> botKind = nullableString(parser, field).orElse(null);
                case FIELD_RAISED_AT_HEAD -> raisedAtHead = nullableString(parser, field).orElse(null);
                case FIELD_READING -> reading = nullableReading(parser, field);
                case FIELD_REVIEWED_COMMIT_SHA -> reviewedCommitSha = nullableString(parser, field).orElse(null);
                case FIELD_EDIT_MARKER -> editMarker = nullableInstant(parser, field).orElse(null);
                case FIELD_EVIDENCE -> evidence = nullable(parser, field, FindingCodec::readEvidence);
                case FIELD_PROVIDER_REF -> providerRef = nullable(parser, field, FindingCodec::readProviderRef);
                case FIELD_DISPOSITION_RATIONALE -> dispositionRationale = nullableString(parser, field).orElse(null);
                case FIELD_TRANSMIT_OUTCOME -> transmitOutcome = wireValue(parser, field, TransmitOutcome::fromWireName);
                case FIELD_TRANSMIT_REASON -> transmitReason = nullableWireValue(parser, field,
                        TransmitReason::fromWireName);
                case FIELD_TRANSMIT_DISPOSITION -> transmitDisposition = nullableString(parser, field).orElse(null);
                case FIELD_RESPONDED_AT -> respondedAt = nullableInstant(parser, field).orElse(null);
                case FIELD_RESOLVE_STATE -> resolveState = wireValue(parser, field, ResolveState::fromWireName);
                case FIELD_CREATED_AT -> createdAt = instant(parser, field);
                case FIELD_UPDATED_AT -> updatedAt = nullableInstant(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "finding record", REQUIRED.toArray(String[]::new));
        if (formatVersion != Finding.FORMAT_VERSION) {
            throw refused("'format_version' must be %d, not %s".formatted(Finding.FORMAT_VERSION, formatVersion));
        }
        if (transmitOutcome == null) {
            transmitOutcome = TransmitOutcome.PENDING;
        }
        if (resolveState == null) {
            resolveState = ResolveState.NOT_APPLICABLE;
        }
        try {
            return new Finding(formatVersion, findingId, source, provider, ciFailure, phase, queueTaskId, batchId,
                    screen, requirementRefs, severity, submittedSeverity, security, blocking, status, ruleId, domain,
                    disposition, suppressReason, introducedBy, resolution, scopeClass, carriedTo, filePath, line, summary,
                    body, author, botKind, raisedAtHead, reading, reviewedCommitSha, editMarker, evidence, providerRef,
                    dispositionRationale, transmitOutcome, transmitReason, transmitDisposition, respondedAt,
                    resolveState, createdAt, updatedAt);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw refused("the finding record breaks a rule: " + e.getMessage(), e);
        }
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
            spans.add(readSpan(parser, name));
        }
        return spans;
    }

    private static Screen.Span readSpan(JsonParser parser, String name) throws IOException {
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

    private static List<String> readRequirementRefs(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return null;
        }
        requireArray(parser, field);
        var refs = new ArrayList<String>();
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            refs.add(string(parser, field));
        }
        return refs;
    }

    private static Security readSecurity(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        Security.Ingress ingress = null;
        Security.AttackerPosition attackerPosition = null;
        Security.PrivilegesRequired privilegesRequired = null;
        Security.EvidenceLevel evidenceLevel = null;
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
                case FIELD_CAP_RULE -> capRule = nullableString(parser, field).orElse(null);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_INGRESS, FIELD_ATTACKER_POSITION, FIELD_PRIVILEGES_REQUIRED,
                FIELD_EVIDENCE_LEVEL);
        return new Security(ingress, attackerPosition, privilegesRequired, evidenceLevel, capRule);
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

    @Nullable
    private static Disposition nullableDisposition(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return null;
        }
        var name = string(parser, field);
        try {
            return Disposition.valueOf(name);
        } catch (IllegalArgumentException e) {
            throw refused("'%s' has the undeclared value '%s'".formatted(field, name));
        }
    }

    @Nullable
    private static Reading nullableReading(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return null;
        }
        var value = integer(parser, field);
        return Reading.fromValue(value).orElseThrow(
                () -> refused("'%s' has the undeclared value %d".formatted(field, value)));
    }

    private static IntroducedBy readIntroducedBy(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable RemediationClass remediationClass = null;
        @Nullable Integer round = null;
        @Nullable String commitSha = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_REMEDIATION_CLASS -> remediationClass = wireValue(parser, field,
                        RemediationClass::fromWireName);
                case FIELD_ROUND -> round = integer(parser, field);
                case FIELD_COMMIT_SHA -> commitSha = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_REMEDIATION_CLASS, FIELD_ROUND, FIELD_COMMIT_SHA);
        return new IntroducedBy(remediationClass, round, commitSha);
    }

    private static CarriedTo readCarriedTo(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        CarriedTo.Target target = null;
        @Nullable String ref = null;
        @Nullable Instant carriedAt = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_TARGET -> target = wireValue(parser, field, CarriedTo.Target::fromWireName);
                case FIELD_REF -> ref = string(parser, field);
                case FIELD_CARRIED_AT -> carriedAt = instant(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_TARGET, FIELD_REF, FIELD_CARRIED_AT);
        return new CarriedTo(target, ref, carriedAt);
    }

    private static Evidence readEvidence(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        Evidence.EvidenceClass evidenceClass = null;
        @Nullable String ref = null;
        var claimRefuted = false;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_CLASS -> evidenceClass = wireValue(parser, field, Evidence.EvidenceClass::fromWireName);
                case FIELD_REF -> ref = nullableString(parser, field).orElse(null);
                case FIELD_CLAIM_REFUTED -> claimRefuted = bool(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FIELD_CLASS);
        return new Evidence(evidenceClass, ref, claimRefuted);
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
                        ProviderRef.CommentKind::fromWireName);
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

    private static void writeIntroducedBy(JsonGenerator generator, @Nullable IntroducedBy introducedBy)
            throws IOException {
        if (introducedBy == null) {
            generator.writeNullField(FIELD_INTRODUCED_BY);
            return;
        }
        generator.writeObjectFieldStart(FIELD_INTRODUCED_BY);
        generator.writeStringField(FIELD_REMEDIATION_CLASS, introducedBy.remediationClass().wireName());
        generator.writeNumberField(FIELD_ROUND, introducedBy.round());
        generator.writeStringField(FIELD_COMMIT_SHA, introducedBy.commitSha());
        generator.writeEndObject();
    }

    private static void writeCarriedTo(JsonGenerator generator, @Nullable CarriedTo carriedTo) throws IOException {
        if (carriedTo == null) {
            generator.writeNullField(FIELD_CARRIED_TO);
            return;
        }
        generator.writeObjectFieldStart(FIELD_CARRIED_TO);
        generator.writeStringField(FIELD_TARGET, carriedTo.target().wireName());
        generator.writeStringField(FIELD_REF, carriedTo.ref());
        writeInstant(generator, FIELD_CARRIED_AT, carriedTo.carriedAt());
        generator.writeEndObject();
    }

    private static void writeReading(JsonGenerator generator, @Nullable Reading reading) throws IOException {
        if (reading == null) {
            generator.writeNullField(FIELD_READING);
        } else {
            generator.writeNumberField(FIELD_READING, reading.value());
        }
    }

    private static void writeEvidence(JsonGenerator generator, @Nullable Evidence evidence) throws IOException {
        if (evidence == null) {
            generator.writeNullField(FIELD_EVIDENCE);
            return;
        }
        generator.writeObjectFieldStart(FIELD_EVIDENCE);
        generator.writeStringField(FIELD_CLASS, evidence.evidenceClass().wireName());
        writeNullableString(generator, FIELD_REF, evidence.ref());
        generator.writeBooleanField(FIELD_CLAIM_REFUTED, evidence.claimRefuted());
        generator.writeEndObject();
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

    private static void writeNullableString(JsonGenerator generator, String field, @Nullable String value)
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

    private static void writeInstant(JsonGenerator generator, String field, Instant value) throws IOException {
        generator.writeStringField(field, writtenInstant(field, value));
    }

    private static String writtenInstant(String field, Instant value) {
        var text = value.toString();
        if (!DATE_TIME.matcher(text).matches()) {
            throw refused("'%s' is outside the schema's date-time range: %s".formatted(field, text));
        }
        return text;
    }

    private static void requireObject(JsonParser parser, String name) {
        if (parser.currentToken() != JsonToken.START_OBJECT) {
            throw refused("'%s' must be an object".formatted(name));
        }
    }

    private static void requireArray(JsonParser parser, String name) {
        if (parser.currentToken() != JsonToken.START_ARRAY) {
            throw refused("'%s' must be an array".formatted(name));
        }
    }

    private static void requireFields(Set<String> seen, String object, String... required) {
        for (var field : required) {
            if (!seen.contains(field)) {
                throw refused("member '%s' of the %s is missing".formatted(field, object));
            }
        }
    }

    private static String nextField(JsonParser parser, Set<String> seen) throws IOException {
        var field = parser.currentName();
        if (!seen.add(field)) {
            throw refused("member '%s' twice".formatted(field));
        }
        parser.nextToken();
        return field;
    }

    private static String string(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() != JsonToken.VALUE_STRING) {
            throw refused("'%s' must be a string".formatted(field));
        }
        return parser.getText();
    }

    private static Optional<String> nullableString(JsonParser parser, String field) throws IOException {
        return parser.currentToken() == JsonToken.VALUE_NULL ? Optional.empty() : Optional.of(string(parser, field));
    }

    private static Integer integer(JsonParser parser, String field) throws IOException {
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

    private static Boolean bool(JsonParser parser, String field) {
        var token = parser.currentToken();
        if (token != JsonToken.VALUE_TRUE && token != JsonToken.VALUE_FALSE) {
            throw refused("'%s' must be a boolean".formatted(field));
        }
        return token == JsonToken.VALUE_TRUE;
    }

    private static <E> E wireValue(JsonParser parser, String field, Function<String, Optional<E>> lookup)
            throws IOException {
        var wireName = string(parser, field);
        return lookup.apply(wireName)
                .orElseThrow(() -> refused("'%s' has the undeclared value '%s'".formatted(field, wireName)));
    }

    @Nullable
    private static <E> E nullableWireValue(JsonParser parser, String field, Function<String, Optional<E>> lookup)
            throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return null;
        }
        return wireValue(parser, field, lookup);
    }

    @Nullable
    private static <T> T nullable(JsonParser parser, String name, Reader<T> reader) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return null;
        }
        return reader.read(parser, name);
    }

    private static Instant instant(JsonParser parser, String field) throws IOException {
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

    private static IllegalArgumentException undeclared(String field) {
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
