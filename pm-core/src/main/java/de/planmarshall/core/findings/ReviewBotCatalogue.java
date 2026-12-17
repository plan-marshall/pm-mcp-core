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

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.crypto.SecretKey;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.catalogue.Catalogue;
import de.planmarshall.core.catalogue.CatalogueAudit;
import de.planmarshall.core.catalogue.CatalogueDescriptor;
import de.planmarshall.core.catalogue.CatalogueFinding;
import de.planmarshall.core.catalogue.CatalogueLevel;
import de.planmarshall.core.catalogue.CatalogueLoader;
import de.planmarshall.core.catalogue.CatalogueRequest;
import de.planmarshall.core.catalogue.CatalogueValidator;
import de.planmarshall.core.catalogue.EffectiveRecord;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.ReviewBotWindows;

/**
 * The one shared reader of the effective review-bot catalogue (Store Schemas § Review-Bot Registry Record, Phase
 * Workflows § Review-Bot Registry): the review-bot records read through the catalogue mechanism of
 * {@link CatalogueLoader}, with the closed schema of {@code review-bot-registry.schema.json} as the validator.
 * <p>
 * The release ships its records in {@code classpath:/catalogues/review-bots.json}; the operator adds, changes or
 * switches off records at the machine and project levels. A token naming no effective record fails loud with
 * {@link UnregisteredKindException} ({@code unregistered_kind}).
 *
 * @since 0.1
 */
@UtilityClass
@SuppressWarnings({"java:S1192", "java:S6213", "java:S3776"})
// the closed schema's member vocabulary is restated in its validator's closed lists; the validation order is the
// specification's, read top to bottom
public final class ReviewBotCatalogue {

    /** The catalogue's name, the file stem of its level files. */
    public static final String CATALOGUE = "review-bots";

    /** The key member of a review-bot record. */
    public static final String KEY_MEMBER = "bot_kind";

    /** The implementation member of a review-bot record. */
    public static final String IMPLEMENTATION_MEMBER = "implementation";

    /** The one compiled recogniser every record names. */
    public static final String PR_COMMENT_BOT = "pr-comment-bot";

    /** The resource that carries the shipped records. */
    public static final String RESOURCE = "/catalogues/review-bots.json";

    private static final Pattern BOT_KIND = Pattern.compile("^[a-z0-9][a-z0-9-]{0,31}$");
    private static final Pattern MENTION = Pattern.compile("^@[A-Za-z0-9][A-Za-z0-9-]{0,38} [a-z][a-z -]{0,22}$");
    private static final int MAX_MENTION_LENGTH = 64;
    private static final Pattern IMPLEMENTATION_ID = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");

    private static final Set<String> MEMBERS = Set.of("bot_kind", "implementation", "enabled", "author_login",
            "trigger_token", "trigger_verbs", "trigger_events", "trigger_semantics", "publish_shapes",
            "participation_evidence", "participation_markers", "participation_requires_update",
            "reviewed_sha_carrier", "reviewed_sha_pattern", "completion_check_name", "refusal_patterns",
            "refusal_size_patterns", "refusal_size_cap_patterns", "refusal_wrapper_markers",
            "rate_limit_eta_patterns", "no_new_commits_patterns", "rate_limit_class", "rate_interval_seconds",
            "attempt_ceiling", "actionable_content_markers", "contentless_review_markers", "ignore_patterns",
            "footer_patterns", "severity_map", "config_verdicts");

    private static final Set<String> REQUIRED = Set.of("bot_kind", "implementation", "author_login", "trigger_token",
            "publish_shapes", "participation_evidence", "participation_requires_update", "reviewed_sha_carrier",
            "rate_limit_class");

    private static final Set<String> STRING_ARRAYS = Set.of("trigger_events", "refusal_patterns",
            "refusal_size_patterns", "refusal_size_cap_patterns", "refusal_wrapper_markers", "rate_limit_eta_patterns",
            "no_new_commits_patterns", "actionable_content_markers", "contentless_review_markers", "ignore_patterns",
            "footer_patterns");

    private static final Set<String> PUBLISH_SHAPES = Set.of("conversation", "inline_thread", "pr_review");
    private static final Set<String> PARTICIPATION_EVIDENCE = Set.of("conversation", "inline_thread", "pr_review",
            "check_run");
    private static final Set<String> REVIEWED_SHA_CARRIERS = Set.of("structured", "body_pattern", "none");
    private static final Set<String> TRIGGER_SEMANTICS = Set.of("comment_trigger", "auto_on_push");
    private static final Set<String> RATE_LIMIT_CLASSES = Set.of("awaitable_window", "hard_quota", "unknown");

    /** The shipped records as parsed from the resource. */
    public record Release(List<JsonNode> records, Set<String> retired) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Release {
            records = List.copyOf(Objects.requireNonNull(records, "records"));
            retired = Set.copyOf(Objects.requireNonNull(retired, "retired"));
        }
    }

    /**
     * @return the descriptor of the review-bot catalogue
     */
    public static CatalogueDescriptor descriptor() {
        return CatalogueDescriptor.builder().catalogue(CATALOGUE).keyMember(KEY_MEMBER).teamSettableMembers(Set.of())
                .sealedMembers(Set.of()).mergeMode(CatalogueDescriptor.MergeMode.PATCH)
                .levels(Set.of(CatalogueLevel.RELEASE, CatalogueLevel.MACHINE, CatalogueLevel.PROJECT))
                .implementationMember(IMPLEMENTATION_MEMBER).implementations(Set.of(PR_COMMENT_BOT))
                .validator(ReviewBotCatalogue::validate).build();
    }

    /**
     * @return the bytes of the shipped review-bot resource
     */
    public static byte[] shippedResource() {
        try (InputStream stream = ReviewBotCatalogue.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) {
                throw new IllegalStateException("The shipped review-bot resource is absent: " + RESOURCE);
            }
            return stream.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("The shipped review-bot resource cannot be read", e);
        }
    }

    /**
     * @param bytes the shipped release document
     * @return the release records and the retired keys
     */
    public static Release parseRelease(byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        var root = JsonDocument.parse(bytes, RESOURCE);
        if (!root.isObject()) {
            throw new IllegalArgumentException("The review-bot release is not an object");
        }
        var records = root.member("records").filter(JsonNode::isArray)
                .orElseThrow(() -> new IllegalArgumentException("The review-bot release has no records array"));
        var retired = root.member("retired").filter(JsonNode::isArray).map(JsonNode::elements).orElse(List.of())
                .stream().map(node -> node.text().orElseThrow(
                () -> new IllegalArgumentException("A retired key is not a string")))
                .collect(Collectors.toUnmodifiableSet());
        return new Release(records.elements(), retired);
    }

    /**
     * Loads the effective review-bot catalogue of the machine or of a project from the shipped resource.
     *
     * @param base      the base directory of the runtime
     * @param projectId the project whose level is read, or {@code null}
     * @param key       the integrity key, or {@code null}
     * @param locks     the lock manager, or {@code null} when the caller holds the lock
     * @return the effective review-bot catalogue
     */
    public static Catalogue load(Path base, @Nullable String projectId, @Nullable SecretKey key,
            @Nullable LockManager locks) {
        return loadFrom(base, projectId, parseRelease(shippedResource()), key, locks, CatalogueAudit.NONE);
    }

    /**
     * @param catalogue the effective catalogue
     * @param botKind   a bot kind token
     * @return the effective record, or empty when the token names none
     */
    public static Optional<EffectiveRecord> find(Catalogue catalogue, String botKind) {
        Objects.requireNonNull(catalogue, "catalogue");
        Objects.requireNonNull(botKind, "botKind");
        return catalogue.record(botKind);
    }

    /**
     * @param catalogue the effective catalogue
     * @param botKind   a bot kind token
     * @return the effective record of the token
     * @throws UnregisteredKindException if the token names no effective record
     */
    public static EffectiveRecord require(Catalogue catalogue, String botKind) {
        return find(catalogue, botKind).orElseThrow(() -> new UnregisteredKindException(botKind));
    }

    /**
     * Loads the effective review-bot catalogue from a given release document.
     *
     * @param base      the base directory of the runtime
     * @param projectId the project whose level is read, or {@code null}
     * @param release   the release records and retired keys
     * @param key       the integrity key, or {@code null}
     * @param locks     the lock manager, or {@code null} when the caller holds the lock
     * @param audit     the audit sink
     * @return the effective review-bot catalogue
     */
    public static Catalogue loadFrom(Path base, @Nullable String projectId, Release release,
            @Nullable SecretKey key, @Nullable LockManager locks, CatalogueAudit audit) {
        Objects.requireNonNull(release, "release");
        var sink = Objects.requireNonNull(audit, "audit");
        return CatalogueLoader.load(CatalogueRequest.builder().base(base).projectId(projectId).descriptor(descriptor())
                .releaseRecords(release.records()).retired(release.retired()).integrityKey(key).locks(locks)
                .audit(sink).build());
    }

    /**
     * The hand-written validator of one effective review-bot record, pinned to {@code review-bot-registry.schema.json}.
     *
     * @param record the effective record
     * @return empty when valid, otherwise the first violation
     */
    public static Optional<CatalogueValidator.Violation> validate(JsonNode record) {
        if (!record.isObject()) {
            return Optional.of(CatalogueValidator.Violation.of("a record is an object"));
        }
        for (var name : record.members().keySet()) {
            if (!MEMBERS.contains(name)) {
                return Optional.of(CatalogueValidator.Violation.at("/" + name, "unknown member " + name));
            }
        }
        for (var name : REQUIRED) {
            if (record.member(name).isEmpty()) {
                return Optional.of(CatalogueValidator.Violation.at("/" + name, "required member is absent"));
            }
        }
        var botKind = record.member("bot_kind").flatMap(JsonNode::text);
        if (botKind.isEmpty() || !BOT_KIND.matcher(botKind.get()).matches()) {
            return Optional.of(CatalogueValidator.Violation.at("/bot_kind", "not a bot_kind"));
        }
        var implementation = record.member("implementation").flatMap(JsonNode::text);
        if (implementation.isEmpty() || !IMPLEMENTATION_ID.matcher(implementation.get()).matches()) {
            return Optional.of(CatalogueValidator.Violation.at("/implementation", "not an implementation id"));
        }
        var failure = validateScalars(record);
        if (failure.isPresent()) {
            return failure;
        }
        failure = validateTrigger(record);
        if (failure.isPresent()) {
            return failure;
        }
        failure = validateEnums(record);
        if (failure.isPresent()) {
            return failure;
        }
        failure = validateSyntax(record);
        if (failure.isPresent()) {
            return failure;
        }
        return validateBounds(record);
    }

    private static Optional<CatalogueValidator.Violation> validateScalars(JsonNode record) {
        var authorLogin = record.member("author_login").flatMap(JsonNode::text);
        if (authorLogin.isEmpty() || authorLogin.get().isBlank()) {
            return Optional.of(CatalogueValidator.Violation.at("/author_login", "a non-blank login is required"));
        }
        var enabled = record.member("enabled");
        if (enabled.isPresent() && !enabled.get().isBoolean()) {
            return Optional.of(CatalogueValidator.Violation.at("/enabled", "enabled is a boolean"));
        }
        var requiresUpdate = record.member("participation_requires_update").flatMap(JsonNode::booleanValue);
        if (requiresUpdate.isEmpty()) {
            return Optional.of(CatalogueValidator.Violation.at("/participation_requires_update", "a boolean is required"));
        }
        var semantics = record.member("trigger_semantics");
        if (semantics.isPresent() && semantics.get().text().filter(TRIGGER_SEMANTICS::contains).isEmpty()) {
            return Optional.of(CatalogueValidator.Violation.at("/trigger_semantics", "not a trigger semantics"));
        }
        for (var optional : List.of("reviewed_sha_pattern", "completion_check_name")) {
            var member = record.member(optional);
            if (member.isPresent() && !member.get().isNull() && !member.get().isString()) {
                return Optional.of(CatalogueValidator.Violation.at("/" + optional, "a string or null is required"));
            }
        }
        return Optional.empty();
    }

    private static Optional<CatalogueValidator.Violation> validateTrigger(JsonNode record) {
        var trigger = record.member("trigger_token").flatMap(JsonNode::text);
        if (trigger.isEmpty() || !validMention(trigger.get())) {
            return Optional.of(CatalogueValidator.Violation.at("/trigger_token",
                    "the trigger mention must have the bounded mention form"));
        }
        var verbs = record.member("trigger_verbs");
        if (verbs.isPresent()) {
            if (!verbs.get().isObject()) {
                return Optional.of(CatalogueValidator.Violation.at("/trigger_verbs", "trigger_verbs is an object"));
            }
            for (var entry : verbs.get().members().entrySet()) {
                if (!Set.of("incremental", "full").contains(entry.getKey())) {
                    return Optional.of(CatalogueValidator.Violation.at("/trigger_verbs/" + entry.getKey(),
                            "unknown trigger verb"));
                }
                var value = entry.getValue().text();
                if (value.isEmpty() || !validMention(value.get())) {
                    return Optional.of(CatalogueValidator.Violation.at("/trigger_verbs/" + entry.getKey(),
                            "the trigger mention must have the bounded mention form"));
                }
            }
        }
        return Optional.empty();
    }

    private static boolean validMention(String value) {
        return value.length() <= MAX_MENTION_LENGTH && MENTION.matcher(value).matches();
    }

    private static Optional<CatalogueValidator.Violation> validateEnums(JsonNode record) {
        var failure = validateEnumArray(record, "publish_shapes", PUBLISH_SHAPES);
        if (failure.isPresent()) {
            return failure;
        }
        failure = validateEnumArray(record, "participation_evidence", PARTICIPATION_EVIDENCE);
        if (failure.isPresent()) {
            return failure;
        }
        var carrier = record.member("reviewed_sha_carrier").flatMap(JsonNode::text);
        if (carrier.isEmpty() || !REVIEWED_SHA_CARRIERS.contains(carrier.get())) {
            return Optional.of(CatalogueValidator.Violation.at("/reviewed_sha_carrier", "not a reviewed SHA carrier"));
        }
        var rateClass = record.member("rate_limit_class").flatMap(JsonNode::text);
        if (rateClass.isEmpty() || !RATE_LIMIT_CLASSES.contains(rateClass.get())) {
            return Optional.of(CatalogueValidator.Violation.at("/rate_limit_class", "not a rate-limit class"));
        }
        return Optional.empty();
    }

    private static Optional<CatalogueValidator.Violation> validateEnumArray(JsonNode record, String member,
            Set<String> allowed) {
        var node = record.member(member);
        if (node.isEmpty() || !node.get().isArray()) {
            return Optional.of(CatalogueValidator.Violation.at("/" + member, "an array is required"));
        }
        for (var element : node.get().elements()) {
            if (element.text().filter(allowed::contains).isEmpty()) {
                return Optional.of(CatalogueValidator.Violation.at("/" + member, "a value outside the closed list"));
            }
        }
        return Optional.empty();
    }

    private static Optional<CatalogueValidator.Violation> validateSyntax(JsonNode record) {
        for (var member : STRING_ARRAYS) {
            var node = record.member(member);
            if (node.isEmpty()) {
                continue;
            }
            if (!node.get().isArray() || node.get().elements().stream().anyMatch(element -> !element.isString())) {
                return Optional.of(CatalogueValidator.Violation.at("/" + member, "an array of strings is required"));
            }
        }
        var markers = record.member("participation_markers");
        if (markers.isPresent()) {
            if (!markers.get().isArray()) {
                return Optional.of(CatalogueValidator.Violation.at("/participation_markers", "an array is required"));
            }
            for (var marker : markers.get().elements()) {
                var validated = marker.member("validated_on_prs").map(JsonNode::integerValue)
                        .filter(OptionalLong::isPresent).map(OptionalLong::getAsLong);
                if (!marker.isObject() || marker.member("pattern").flatMap(JsonNode::text).isEmpty()
                        || validated.isEmpty() || validated.get() < 1) {
                    return Optional.of(CatalogueValidator.Violation.at("/participation_markers",
                            "each marker needs pattern and validated_on_prs"));
                }
                for (var name : marker.members().keySet()) {
                    if (!Set.of("pattern", "validated_on_prs").contains(name)) {
                        return Optional.of(CatalogueValidator.Violation.at("/participation_markers/" + name,
                                "unknown member " + name));
                    }
                }
            }
        }
        var severityMap = record.member("severity_map");
        if (severityMap.isPresent() && (!severityMap.get().isObject()
                || severityMap.get().members().values().stream().anyMatch(value -> !value.isString()))) {
            return Optional.of(CatalogueValidator.Violation.at("/severity_map", "a map of strings is required"));
        }
        var verdicts = record.member("config_verdicts");
        if (verdicts.isPresent()) {
            if (!verdicts.get().isArray()) {
                return Optional.of(CatalogueValidator.Violation.at("/config_verdicts", "an array is required"));
            }
            for (var verdict : verdicts.get().elements()) {
                if (!validVerdict(verdict)) {
                    return Optional.of(CatalogueValidator.Violation.at("/config_verdicts",
                            "each verdict needs key, verdict and decided_at"));
                }
            }
        }
        return Optional.empty();
    }

    private static boolean validVerdict(JsonNode verdict) {
        if (!verdict.isObject() || !verdict.members().keySet().equals(Set.of("key", "verdict", "decided_at"))) {
            return false;
        }
        for (var name : List.of("key", "verdict", "decided_at")) {
            if (verdict.member(name).flatMap(JsonNode::text).isEmpty()) {
                return false;
            }
        }
        var date = verdict.member("decided_at").flatMap(JsonNode::text).orElse("");
        try {
            LocalDate.parse(date);
            return true;
        } catch (DateTimeParseException _) {
            return false;
        }
    }

    private static Optional<CatalogueValidator.Violation> validateBounds(JsonNode record) {
        var interval = record.member("rate_interval_seconds");
        if (interval.isPresent() && !interval.get().isNull()) {
            var value = interval.get().integerValue();
            if (value.isEmpty() || value.getAsLong() < 1
                    || value.getAsLong() > ReviewBotWindows.MAX_RATE_INTERVAL_SECONDS) {
                return Optional.of(CatalogueValidator.Violation.at("/rate_interval_seconds",
                        "the rate interval lies outside 1 to " + ReviewBotWindows.MAX_RATE_INTERVAL_SECONDS));
            }
        }
        var ceiling = record.member("attempt_ceiling");
        if (ceiling.isPresent()) {
            var value = ceiling.get().integerValue();
            if (value.isEmpty() || value.getAsLong() < 1
                    || value.getAsLong() > ReviewBotWindows.MAX_ATTEMPT_CEILING) {
                return Optional.of(CatalogueValidator.Violation.at("/attempt_ceiling",
                        "the attempt ceiling lies outside 1 to " + ReviewBotWindows.MAX_ATTEMPT_CEILING));
            }
        }
        return Optional.empty();
    }

    /**
     * @param catalogue the effective catalogue
     * @return the findings of the effective catalogue
     */
    public static List<CatalogueFinding> refused(Catalogue catalogue) {
        return Objects.requireNonNull(catalogue, "catalogue").refused();
    }

    /**
     * @param catalogue the effective catalogue
     * @return the records by bot kind
     */
    public static Map<String, EffectiveRecord> byKind(Catalogue catalogue) {
        var result = new TreeMap<String, EffectiveRecord>();
        for (var record : Objects.requireNonNull(catalogue, "catalogue").records()) {
            result.put(record.key(), record);
        }
        return Collections.unmodifiableMap(result);
    }
}
