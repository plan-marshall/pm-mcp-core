/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.catalogue;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.crypto.SecretKey;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.kit.LicenceReadFrom;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.RuntimeVariables;
import de.planmarshall.core.text.CredentialShapes;

/**
 * The local MCP server template catalogue read through the catalogue mechanism of {@code core.catalogue} (Domain
 * Extensions § Local MCP Server Templates, PM-EXT-9): the shipped records
 * {@code classpath:/catalogues/server-templates.json} of {@code pm-core} and the machine level file.
 * <p>
 * The catalogue has the release and machine levels only; every member is operator-only and a machine file that holds a
 * record carries the HMAC sidecar. The release ships no invented record, so an empty list unless the specification names
 * one. The validator needs no type of {@code pm-runtime}, which is why the record family lives in {@code pm-core} beside
 * the catalogue mechanism (ADR {@code core-catalogue/004}).
 *
 * @since 0.1
 */
@UtilityClass
@SuppressWarnings({"java:S1192", "java:S6213", "java:S3776"})
// the closed schema's member vocabulary is restated in its validator's closed lists; the validation order is the
// specification's, read top to bottom
public final class ServerTemplateCatalogue {

    /** The catalogue's name, the file stem of its level files. */
    public static final String CATALOGUE = "server-templates";

    /** The key member of a server-template record. */
    public static final String KEY_MEMBER = "template_id";

    /** The resource that carries the shipped records. */
    public static final String RESOURCE = "/catalogues/server-templates.json";

    static final Pattern TEMPLATE_ID = Pattern.compile("^[a-z][a-z0-9-]{0,31}$");
    static final Pattern VERSION = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$");
    static final Pattern SHA256 = Pattern.compile("^[0-9a-f]{64}$");
    @SuppressWarnings("java:S6353") // the schema file's pattern character for character; the parity test pins it
    static final Pattern ENV_NAME = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]{0,127}$");
    /**
     * A value without a control character (neither one of ASCII nor U+0080 to U+009F) and without an unpaired surrogate,
     * which no environment can hold and every digest reads as the same character.
     */
    static final Pattern ENV_VALUE = Pattern.compile("^[^\\u0000-\\u001F\\u007F-\\u009F\\uD800-\\uDFFF]*$");
    @SuppressWarnings({"java:S5843", "java:S5998", "java:S6353"})
    // the schema file's host:port pattern character for character; the parity test pins it
    static final Pattern HOST = Pattern.compile("^[a-z0-9]([a-z0-9-]*[a-z0-9])?"
            + "(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+:(?:[1-9][0-9]{0,3}|[1-5][0-9]{4}|6[0-4][0-9]{3}"
            + "|65[0-4][0-9]{2}|655[0-2][0-9]|6553[0-5])$");

    static final Set<String> MEMBERS = Set.of(KEY_MEMBER, "version", "package", "argv", "env", "env_values",
            "egress_hosts", "state", "tools_by_role_class", "licence", "enabled");
    static final List<String> REQUIRED = List.of(KEY_MEMBER, "version", "package", "argv", "env", "env_values",
            "egress_hosts", "state", "tools_by_role_class", "licence");
    static final Set<String> PACKAGE_MEMBERS = Set.of("kind", "name", "version", "sha256");
    static final List<String> PACKAGE_REQUIRED = List.of("kind", "name", "sha256");
    static final Set<String> PACKAGE_KINDS = Set.of("package", "executable");
    static final Set<String> ENV_VALUE_MEMBERS = Set.of("name", "value");
    static final List<String> LICENCE_REQUIRED = List.of("name", "notice", "reserved_name", "read_from");
    static final Set<String> READ_FROM = Arrays.stream(LicenceReadFrom.values()).map(LicenceReadFrom::wireName)
            .collect(Collectors.toUnmodifiableSet());
    static final Set<String> STATES = Arrays.stream(ServerTemplate.State.values())
            .map(ServerTemplate.State::wireName).collect(Collectors.toUnmodifiableSet());

    static final int MAX_ARGV = 128;
    static final int MAX_ARGV_LENGTH = 1024;
    static final int MAX_ENV = 128;
    static final int MAX_ENV_VALUES = 128;
    static final int MAX_ENV_VALUE_LENGTH = 1024;
    static final int MAX_NOTICE_LENGTH = 32_768;
    static final int MAX_HOSTS = 128;
    static final int MAX_HOST_LENGTH = 259;
    static final int MAX_NAME_LENGTH = 256;
    static final int MAX_TOOLS = 256;
    static final int MAX_TOOL_LENGTH = 256;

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
     * The descriptor carries the values of the redaction registry into its validator, so that the load and an operator's
     * change, which validates with the same descriptor, refuse a record that holds one of them.
     *
     * @param redactionValues the exact values the redaction registry holds now, read anew for each act of an operator; an
     *                        empty value refuses nothing
     * @return the descriptor of the server-template catalogue
     */
    public static CatalogueDescriptor descriptor(Collection<String> redactionValues) {
        var registered = Objects.requireNonNull(redactionValues, "redactionValues").stream()
                .filter(value -> !value.isEmpty()).collect(Collectors.toUnmodifiableSet());
        return CatalogueDescriptor.builder().catalogue(CATALOGUE).keyMember(KEY_MEMBER)
                .teamSettableMembers(Set.of()).sealedMembers(MEMBERS)
                .mergeMode(CatalogueDescriptor.MergeMode.PATCH)
                .levels(Set.of(CatalogueLevel.RELEASE, CatalogueLevel.MACHINE)).refuseDuplicateKeys(true)
                .implementationMember(null).implementations(Set.of())
                .validator(record -> validate(record, registered)).build();
    }

    /** @return the bytes of the shipped server-template resource */
    public static byte[] shippedResource() {
        try (InputStream stream = ServerTemplateCatalogue.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) {
                throw new IllegalStateException("The shipped server-template resource is absent: " + RESOURCE);
            }
            return stream.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("The shipped server-template resource cannot be read", e);
        }
    }

    /**
     * @param bytes the shipped release document
     * @return the release records and the retired keys
     * @throws IllegalArgumentException if the document is no format_version 1 release
     */
    public static Release parseRelease(byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        var root = JsonDocument.parse(bytes, RESOURCE);
        if (!root.isObject()) {
            throw new IllegalArgumentException("The server-template release is not an object");
        }
        var formatVersion = root.member("format_version").map(JsonNode::integerValue)
                .filter(OptionalLong::isPresent).map(OptionalLong::getAsLong);
        if (formatVersion.isEmpty() || formatVersion.get() != CatalogueLoader.FORMAT_VERSION) {
            throw new IllegalArgumentException("The server-template release needs format_version "
                    + CatalogueLoader.FORMAT_VERSION);
        }
        var records = root.member("records").filter(JsonNode::isArray)
                .orElseThrow(() -> new IllegalArgumentException("The server-template release has no records array"));
        var retired = root.member("retired").filter(JsonNode::isArray).map(JsonNode::elements).orElse(List.of())
                .stream().map(node -> node.text().orElseThrow(
                () -> new IllegalArgumentException("A retired key is not a string")))
                .collect(Collectors.toUnmodifiableSet());
        return new Release(records.elements(), retired);
    }

    /**
     * Loads the effective server-template catalogue from the shipped resource and the machine level file.
     *
     * @param base      the base directory of the runtime
     * @param projectId the project whose level would be read, or {@code null}
     * @param key       the integrity key, or {@code null}
     * @param locks     the lock manager, or {@code null} when the caller holds the lock
     * @param redactionValues the exact values of the redaction registry: a fixed value that holds one is refused
     * @return the effective server-template catalogue
     */
    public static Catalogue load(Path base, @Nullable String projectId, @Nullable SecretKey key,
            @Nullable LockManager locks, Collection<String> redactionValues) {
        return load(base, projectId, key, locks, CatalogueAudit.NONE, redactionValues);
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project whose level would be read, or {@code null}
     * @param key       the integrity key, or {@code null}
     * @param locks     the lock manager, or {@code null} when the caller holds the lock
     * @param audit     the sink of a tampered-file security record
     * @param redactionValues the exact values of the redaction registry: a fixed value that holds one is refused
     * @return the effective server-template catalogue
     */
    public static Catalogue load(Path base, @Nullable String projectId, @Nullable SecretKey key,
            @Nullable LockManager locks, CatalogueAudit audit, Collection<String> redactionValues) {
        return loadFrom(base, projectId, parseRelease(shippedResource()), key, locks, audit, redactionValues);
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project whose level would be read, or {@code null}
     * @param release   the release records and retired keys
     * @param key       the integrity key, or {@code null}
     * @param locks     the lock manager, or {@code null} when the caller holds the lock
     * @param audit     the audit sink
     * @param redactionValues the exact values of the redaction registry: a fixed value that holds one is refused
     * @return the effective server-template catalogue
     */
    public static Catalogue loadFrom(Path base, @Nullable String projectId, Release release,
            @Nullable SecretKey key, @Nullable LockManager locks, CatalogueAudit audit,
            Collection<String> redactionValues) {
        Objects.requireNonNull(release, "release");
        return CatalogueLoader.load(CatalogueRequest.builder().base(base).projectId(projectId)
                .descriptor(descriptor(redactionValues))
                .releaseRecords(release.records()).retired(release.retired()).integrityKey(key).locks(locks)
                .audit(Objects.requireNonNull(audit, "audit")).build());
    }

    /**
     * @param catalogue  the effective server-template catalogue
     * @param templateId a template_id
     * @return the typed server template, or empty when the id names no effective record
     */
    public static Optional<ServerTemplate> find(Catalogue catalogue, String templateId) {
        return Objects.requireNonNull(catalogue, "catalogue").record(templateId).map(ServerTemplate::from);
    }

    /**
     * The pin of an effective record: the canonical digest over its keyed members, the digest a kit item records for a
     * local server template.
     *
     * @param record an effective record
     * @return the 64 lowercase hexadecimal digits of the record digest
     */
    public static String pin(EffectiveRecord record) {
        return CatalogueLoader.digest(List.of(Objects.requireNonNull(record, "record")));
    }

    /**
     * The hand-written validator of one effective server-template record, pinned to
     * {@code server-template-v1.schema.json}.
     *
     * @param record          the effective record
     * @param redactionValues the exact values of the redaction registry, none of them empty
     * @return empty when valid, otherwise the first violation
     */
    static Optional<CatalogueValidator.Violation> validate(JsonNode record, Set<String> redactionValues) {
        if (!record.isObject()) {
            return Optional.of(CatalogueValidator.Violation.of("a record is an object"));
        }
        for (var name : record.members().keySet()) {
            if (!MEMBERS.contains(name)) {
                return Optional.of(CatalogueValidator.Violation.at("/" + pointerToken(name),
                        "unknown member " + name));
            }
        }
        for (var name : REQUIRED) {
            if (record.member(name).isEmpty()) {
                return Optional.of(CatalogueValidator.Violation.at("/" + name, "required member is absent"));
            }
        }
        var id = record.member(KEY_MEMBER).flatMap(JsonNode::text);
        if (id.isEmpty() || !TEMPLATE_ID.matcher(id.get()).matches()) {
            return Optional.of(CatalogueValidator.Violation.at("/" + KEY_MEMBER,
                    "template_id is not a valid template id"));
        }
        var version = record.member("version").flatMap(JsonNode::text);
        if (version.isEmpty() || !VERSION.matcher(version.get()).matches()) {
            return Optional.of(CatalogueValidator.Violation.at("/version", "version is not a valid version"));
        }
        var failure = validatePackage(record.member("package").orElseThrow());
        if (failure.isPresent()) {
            return failure;
        }
        failure = validateArrays(record);
        if (failure.isPresent()) {
            return failure;
        }
        failure = validateEnvironmentValues(record, redactionValues);
        if (failure.isPresent()) {
            return failure;
        }
        failure = validateStateAndTools(record);
        if (failure.isPresent()) {
            return failure;
        }
        failure = validateLicence(record.member("licence").orElseThrow());
        if (failure.isPresent()) {
            return failure;
        }
        var enabled = record.member("enabled");
        if (enabled.isPresent() && !enabled.get().isBoolean()) {
            return Optional.of(CatalogueValidator.Violation.at("/enabled", "enabled is a boolean"));
        }
        return Optional.empty();
    }

    private static Optional<CatalogueValidator.Violation> validatePackage(JsonNode node) {
        if (!node.isObject()) {
            return Optional.of(CatalogueValidator.Violation.at("/package", "package is an object"));
        }
        for (var name : node.members().keySet()) {
            if (!PACKAGE_MEMBERS.contains(name)) {
                return Optional.of(CatalogueValidator.Violation.at("/package/" + pointerToken(name),
                        "unknown member " + name));
            }
        }
        for (var name : PACKAGE_REQUIRED) {
            if (node.member(name).isEmpty()) {
                return Optional.of(CatalogueValidator.Violation.at("/package/" + name, name + " is required"));
            }
        }
        var kind = node.member("kind").flatMap(JsonNode::text);
        if (kind.isEmpty() || !PACKAGE_KINDS.contains(kind.get())) {
            return Optional.of(CatalogueValidator.Violation.at("/package/kind",
                    "package kind is neither package nor executable"));
        }
        var name = node.member("name").flatMap(JsonNode::text);
        if (name.isEmpty() || codePoints(name.get()) > MAX_NAME_LENGTH || !nonBlank(name.get())) {
            return Optional.of(CatalogueValidator.Violation.at("/package/name",
                    "package name must be a non-blank string of 1 to 256 characters"));
        }
        var sha256 = node.member("sha256").flatMap(JsonNode::text);
        if (sha256.isEmpty() || !SHA256.matcher(sha256.get()).matches()) {
            return Optional.of(CatalogueValidator.Violation.at("/package/sha256",
                    "sha256 is not a 64-digit lowercase hex digest"));
        }
        var version = node.member("version");
        if ("package".equals(kind.get())) {
            if (version.isEmpty() || version.get().text().filter(value -> VERSION.matcher(value).matches()).isEmpty()) {
                return Optional.of(CatalogueValidator.Violation.at("/package/version",
                        "a package needs its version"));
            }
        } else if (version.isPresent()) {
            return Optional.of(CatalogueValidator.Violation.at("/package/version",
                    "an executable package carries no version"));
        }
        return Optional.empty();
    }

    private static Optional<CatalogueValidator.Violation> validateArrays(JsonNode record) {
        var argv = record.member("argv").orElseThrow();
        if (!argv.isArray() || argv.elements().size() > MAX_ARGV) {
            return Optional.of(CatalogueValidator.Violation.at("/argv", "argv is a bounded array of strings"));
        }
        for (var entry : argv.elements()) {
            if (entry.text().isEmpty() || codePoints(entry.text().get()) > MAX_ARGV_LENGTH) {
                return Optional.of(CatalogueValidator.Violation.at("/argv",
                        "an argv entry must be a string of at most 1024 characters"));
            }
        }
        var env = record.member("env").orElseThrow();
        if (!env.isArray() || env.elements().size() > MAX_ENV) {
            return Optional.of(CatalogueValidator.Violation.at("/env", "env is a bounded array of names"));
        }
        var seenEnv = new HashSet<String>();
        for (var entry : env.elements()) {
            var name = entry.text();
            if (name.isEmpty() || !ENV_NAME.matcher(name.get()).matches()) {
                return Optional.of(CatalogueValidator.Violation.at("/env", "env entry is not a variable name"));
            }
            if (!seenEnv.add(name.get())) {
                return Optional.of(CatalogueValidator.Violation.at("/env", "env entry is repeated"));
            }
        }
        var hosts = record.member("egress_hosts").orElseThrow();
        if (!hosts.isArray() || hosts.elements().size() > MAX_HOSTS) {
            return Optional.of(CatalogueValidator.Violation.at("/egress_hosts", "egress_hosts is a bounded array"));
        }
        var seenHosts = new HashSet<String>();
        for (var entry : hosts.elements()) {
            var host = entry.text();
            if (host.isEmpty() || host.get().length() > MAX_HOST_LENGTH || !HOST.matcher(host.get()).matches()) {
                return Optional.of(CatalogueValidator.Violation.at("/egress_hosts",
                        "egress_hosts entry is not a host:port"));
            }
            if (!seenHosts.add(host.get())) {
                return Optional.of(CatalogueValidator.Violation.at("/egress_hosts", "egress_hosts entry is repeated"));
            }
        }
        return Optional.empty();
    }

    /** Every refusal names the entry by its index and the rule, and repeats neither the name nor the value. */
    private static Optional<CatalogueValidator.Violation> validateEnvironmentValues(JsonNode record,
            Set<String> redactionValues) {
        var values = record.member("env_values").orElseThrow();
        if (!values.isArray() || values.elements().size() > MAX_ENV_VALUES) {
            return Optional.of(CatalogueValidator.Violation.at("/env_values",
                    "env_values is a bounded array of entries with a name and a value"));
        }
        var allowlist = record.member("env").orElseThrow().elements().stream().flatMap(entry -> entry.text().stream())
                .collect(Collectors.toSet());
        var seen = new HashSet<String>();
        var entries = values.elements();
        for (var index = 0; index < entries.size(); index++) {
            var refusal = environmentValueRefusal(entries.get(index), allowlist, seen, redactionValues);
            if (refusal.isPresent()) {
                return Optional.of(CatalogueValidator.Violation.at("/env_values/" + index,
                        "entry " + index + " of env_values: " + refusal.get()));
            }
        }
        return Optional.empty();
    }

    private static Optional<String> environmentValueRefusal(JsonNode entry, Set<String> allowlist, Set<String> seen,
            Set<String> redactionValues) {
        if (!entry.isObject() || !entry.members().keySet().equals(ENV_VALUE_MEMBERS)) {
            return Optional.of("an entry is an object with the members name and value alone");
        }
        var name = entry.member("name").flatMap(JsonNode::text);
        if (name.isEmpty() || !ENV_NAME.matcher(name.get()).matches()) {
            return Optional.of("the name is not a variable name");
        }
        var refusal = RuntimeVariables.fixedValueRefusal(name.get());
        if (refusal.isPresent()) {
            return refusal;
        }
        if (allowlist.contains(name.get())) {
            return Optional.of("the name stands in env as well");
        }
        if (!seen.add(name.get())) {
            return Optional.of("the name is repeated");
        }
        return environmentValueTextRefusal(entry.member("value").flatMap(JsonNode::text).orElse(null), redactionValues);
    }

    private static Optional<String> environmentValueTextRefusal(@Nullable String value, Set<String> redactionValues) {
        if (value == null || codePoints(value) > MAX_ENV_VALUE_LENGTH) {
            return Optional.of("the value must be a string of at most " + MAX_ENV_VALUE_LENGTH + " characters");
        }
        if (!ENV_VALUE.matcher(value).matches()) {
            return Optional.of("the value holds a control character or an unpaired surrogate");
        }
        if (!CredentialShapes.find(value).isEmpty()) {
            return Optional.of("the value holds a token of the credential pattern table");
        }
        if (redactionValues.stream().anyMatch(value::contains)) {
            return Optional.of("the value holds a value of the redaction registry");
        }
        return Optional.empty();
    }

    private static Optional<CatalogueValidator.Violation> validateLicence(JsonNode licence) {
        if (licence.isNull()) {
            return Optional.empty();
        }
        if (!licence.isObject()) {
            return Optional.of(CatalogueValidator.Violation.at("/licence", "licence is an object or null"));
        }
        for (var name : licence.members().keySet()) {
            if (!LICENCE_REQUIRED.contains(name)) {
                return Optional.of(CatalogueValidator.Violation.at("/licence/" + pointerToken(name),
                        "unknown member " + name));
            }
        }
        for (var name : LICENCE_REQUIRED) {
            if (licence.member(name).isEmpty()) {
                return Optional.of(CatalogueValidator.Violation.at("/licence/" + name, name + " is required"));
            }
        }
        if (!isBoundedText(licence.member("name").orElseThrow(), MAX_NAME_LENGTH)) {
            return Optional.of(CatalogueValidator.Violation.at("/licence/name",
                    "the licence name must be a non-blank string of 1 to 256 characters"));
        }
        if (!isNullOrBoundedText(licence.member("notice").orElseThrow(), MAX_NOTICE_LENGTH)) {
            return Optional.of(CatalogueValidator.Violation.at("/licence/notice",
                    "the notice must be null or a non-blank string of at most 32768 characters"));
        }
        if (!isNullOrBoundedText(licence.member("reserved_name").orElseThrow(), MAX_NAME_LENGTH)) {
            return Optional.of(CatalogueValidator.Violation.at("/licence/reserved_name",
                    "the reserved name must be null or a non-blank string of 1 to 256 characters"));
        }
        if (licence.member("read_from").flatMap(JsonNode::text).filter(READ_FROM::contains).isEmpty()) {
            return Optional.of(CatalogueValidator.Violation.at("/licence/read_from",
                    "read_from is neither artefact nor source_repository"));
        }
        return Optional.empty();
    }

    private static boolean isNullOrBoundedText(JsonNode node, int bound) {
        return node.isNull() || isBoundedText(node, bound);
    }

    private static boolean isBoundedText(JsonNode node, int bound) {
        return node.text().filter(text -> codePoints(text) <= bound && nonBlank(text)).isPresent();
    }

    private static Optional<CatalogueValidator.Violation> validateStateAndTools(JsonNode record) {
        var state = record.member("state").flatMap(JsonNode::text);
        if (state.isEmpty() || !STATES.contains(state.get())) {
            return Optional.of(CatalogueValidator.Violation.at("/state", "state is neither per_worker nor shared"));
        }
        var tools = record.member("tools_by_role_class").orElseThrow();
        if (!tools.isObject()) {
            return Optional.of(CatalogueValidator.Violation.at("/tools_by_role_class",
                    "tools_by_role_class is an object"));
        }
        for (var entry : tools.members().entrySet()) {
            var pointer = "/tools_by_role_class/" + pointerToken(entry.getKey());
            if (RoleClass.fromWireName(entry.getKey()).isEmpty()) {
                return Optional.of(CatalogueValidator.Violation.at(pointer,
                        "tools_by_role_class key is not a role class"));
            }
            if (!entry.getValue().isArray() || entry.getValue().elements().size() > MAX_TOOLS) {
                return Optional.of(CatalogueValidator.Violation.at(pointer,
                        "tools_by_role_class value is a bounded array"));
            }
            var seen = new HashSet<String>();
            for (var tool : entry.getValue().elements()) {
                var name = tool.text();
                if (name.isEmpty() || codePoints(name.get()) > MAX_TOOL_LENGTH || !nonBlank(name.get())) {
                    return Optional.of(CatalogueValidator.Violation.at(pointer,
                            "an allowed tool must be a non-blank bounded string"));
                }
                if (!seen.add(name.get())) {
                    return Optional.of(CatalogueValidator.Violation.at(pointer, "an allowed tool is repeated"));
                }
            }
        }
        return Optional.empty();
    }

    private static String pointerToken(String name) {
        return name.replace("~", "~0").replace("/", "~1");
    }

    private static boolean nonBlank(String value) {
        return value.codePoints().anyMatch(codePoint -> !isEcmScriptWhitespace(codePoint));
    }

    private static boolean isEcmScriptWhitespace(int codePoint) {
        return codePoint == '\t' || codePoint == '\n' || codePoint == 0x0B || codePoint == '\f'
                || codePoint == '\r' || codePoint == 0xFEFF || Character.isSpaceChar(codePoint);
    }

    private static int codePoints(String value) {
        return value.codePointCount(0, value.length());
    }
}
