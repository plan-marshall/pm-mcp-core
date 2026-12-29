/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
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
import de.planmarshall.core.service.LockTransaction;

/**
 * The provider catalogue read through the catalogue mechanism of {@code core.catalogue} (Domain Extensions § Providers,
 * PM-EXT-9): the shipped records {@code classpath:/catalogues/providers.json} of {@code pm-runtime} and the machine and
 * project level files.
 * <p>
 * The closed compiled set of provider implementations is {@code git}, {@code github}, {@code gitlab},
 * {@code forgejo} and {@code sonar}; a record names one of them. A level record that names no implementation, or an
 * implementation outside the set, is refused by the mechanism.
 *
 * @since 0.1
 */
@UtilityClass
@SuppressWarnings({"java:S1192", "java:S6213", "java:S3776", "java:S5998"})
// the closed schema's member vocabulary is restated in its validator's closed lists; the validation order is the
// specification's, read top to bottom
public final class ProviderCatalogue {

    /** The catalogue's name, the file stem of its level files. */
    public static final String CATALOGUE = "providers";

    /** The key member of a provider record. */
    public static final String KEY_MEMBER = "provider_id";

    /** The implementation member of a provider record. */
    public static final String IMPLEMENTATION_MEMBER = "implementation";

    /** The resource that carries the shipped records. */
    public static final String RESOURCE = "/catalogues/providers.json";

    /** The closed compiled set of provider implementation ids. */
    public static final Set<String> IMPLEMENTATIONS = Set.of("git", "github", "gitlab", "forgejo", "sonar");

    private static final Set<String> MEMBERS = Set.of(KEY_MEMBER, IMPLEMENTATION_MEMBER, "cli_variant", "origins",
            "display_name", "enabled");
    private static final List<String> REQUIRED = List.of(KEY_MEMBER, IMPLEMENTATION_MEMBER, "cli_variant", "origins",
            "display_name");
    private static final Set<String> CLI_VARIANTS = Set.of("git", "gh", "glab");
    private static final Pattern PROVIDER_ID = Pattern
            .compile("^[a-z][a-z0-9-]{0,31}$");
    private static final Pattern ORIGIN = Pattern
            .compile("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$");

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

    /** @return the descriptor of the provider catalogue */
    public static CatalogueDescriptor descriptor() {
        return CatalogueDescriptor.builder().catalogue(CATALOGUE).keyMember(KEY_MEMBER).teamSettableMembers(Set.of())
                .sealedMembers(Set.of("implementation", "cli_variant", "origins"))
                .mergeMode(CatalogueDescriptor.MergeMode.PATCH)
                .levels(Set.of(CatalogueLevel.RELEASE, CatalogueLevel.MACHINE, CatalogueLevel.PROJECT))
                .implementationMember(IMPLEMENTATION_MEMBER).implementations(IMPLEMENTATIONS)
                .validator(ProviderCatalogue::validate).build();
    }

    /** @return the bytes of the shipped provider resource */
    public static byte[] shippedResource() {
        try (InputStream stream = ProviderCatalogue.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) {
                throw new IllegalStateException("The shipped provider resource is absent: " + RESOURCE);
            }
            return stream.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("The shipped provider resource cannot be read", e);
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
            throw new IllegalArgumentException("The provider release is not an object");
        }
        var records = root.member("records").filter(JsonNode::isArray)
                .orElseThrow(() -> new IllegalArgumentException("The provider release has no records array"));
        var retired = root.member("retired").filter(JsonNode::isArray).map(JsonNode::elements).orElse(List.of())
                .stream().map(node -> node.text().orElseThrow(
                () -> new IllegalArgumentException("A retired key is not a string")))
                .collect(Collectors.toUnmodifiableSet());
        return new Release(records.elements(), retired);
    }

    /**
     * @return the shipped provider catalogue (the release level in place)
     */
    public static Catalogue shipped() {
        var release = parseRelease(shippedResource());
        var records = new ArrayList<EffectiveRecord>();
        var switchedOff = new ArrayList<EffectiveRecord>();
        for (var node : release.records()) {
            if (!node.isObject()) {
                continue;
            }
            var id = node.member(KEY_MEMBER).flatMap(JsonNode::text).orElseThrow();
            var members = new LinkedHashMap<String, JsonNode>(node.members());
            var levels = new LinkedHashMap<String, CatalogueLevel>();
            members.keySet().forEach(name -> levels.put(name, CatalogueLevel.RELEASE));
            boolean enabled = node.member("enabled").flatMap(JsonNode::booleanValue).orElse(true);
            (enabled ? records : switchedOff).add(EffectiveRecord.builder().key(id).enabled(enabled)
                    .members(members).memberLevels(levels).changedLevels(Set.of(CatalogueLevel.RELEASE)).build());
        }
        return Catalogue.builder().name(CATALOGUE).digest(CatalogueLoader.digest(records)).records(records)
                .switchedOff(switchedOff).refused(List.of()).build();
    }

    /**
     * Loads the effective provider catalogue from the shipped resource and the base's level files.
     *
     * @param base      the base directory of the runtime
     * @param projectId the project whose level is read, or {@code null}
     * @param key       the integrity key, or {@code null}
     * @param locks     the lock manager, or {@code null} when the caller holds the lock
     * @return the effective provider catalogue
     */
    public static Catalogue load(Path base, @Nullable String projectId, @Nullable SecretKey key,
            @Nullable LockManager locks) {
        return load(base, projectId, key, locks, CatalogueAudit.NONE);
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project whose level is read, or {@code null}
     * @param key       the integrity key, or {@code null}
     * @param locks     the lock manager, or {@code null} when the caller holds the lock
     * @param audit     the sink of a tampered-file security record
     * @return the effective provider catalogue
     */
    public static Catalogue load(Path base, @Nullable String projectId, @Nullable SecretKey key,
            @Nullable LockManager locks, CatalogueAudit audit) {
        return loadFrom(base, projectId, parseRelease(shippedResource()), key, locks, audit);
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project whose level is read, or {@code null}
     * @param release   the release records and retired keys
     * @param key       the integrity key, or {@code null}
     * @param locks     the lock manager, or {@code null} when the caller holds the lock
     * @param audit     the audit sink
     * @return the effective provider catalogue
     */
    public static Catalogue loadFrom(Path base, @Nullable String projectId, Release release,
            @Nullable SecretKey key, @Nullable LockManager locks, CatalogueAudit audit) {
        Objects.requireNonNull(release, "release");
        return CatalogueLoader.load(CatalogueRequest.builder().base(base).projectId(projectId).descriptor(descriptor())
                .releaseRecords(release.records()).retired(release.retired()).integrityKey(key).locks(locks)
                .audit(audit).build());
    }

    /**
     * Settles the stopped writes of the machine's level file, for a caller that holds the lock of the catalogues itself
     * and then loads without a lock manager ({@link CatalogueLoader#settle}).
     *
     * @param transaction a transaction that holds {@link de.planmarshall.core.store.LockKey#catalogues(Path)}
     * @param base        the base directory of the runtime
     */
    public static void settle(LockTransaction transaction, Path base) {
        CatalogueLoader.settle(transaction, CatalogueRequest.builder().base(base).descriptor(descriptor())
                .releaseRecords(List.of()).retired(Set.of()).build());
    }

    /**
     * @param catalogue the effective provider catalogue
     * @param providerId a provider_id
     * @return the provider record, or empty when the id names none
     */
    public static Optional<Provider> find(Catalogue catalogue, String providerId) {
        return Objects.requireNonNull(catalogue, "catalogue").record(providerId).map(Provider::from);
    }

    /**
     * @param catalogue  the effective provider catalogue
     * @param providerId a provider_id
     * @return the provider record of the id
     * @throws IllegalArgumentException if the id names no effective record, carrying {@code unknown_catalogue_record}
     */
    public static Provider require(Catalogue catalogue, String providerId) {
        return find(catalogue, providerId).orElseThrow(() -> new IllegalArgumentException(
                "unknown_catalogue_record: provider_id '" + providerId + "' names no provider record"));
    }

    /**
     * Checks the keys of a project's {@code local-config.json} {@code integrations} object against the effective
     * provider catalogue: every member except {@code provenance} must name a record.
     *
     * @param catalogue    the effective provider catalogue
     * @param integrations the {@code integrations} object
     * @return one finding per key naming no record
     */
    public static List<CatalogueFinding> checkIntegrations(Catalogue catalogue,
            JsonNode integrations) {
        Objects.requireNonNull(catalogue, "catalogue");
        Objects.requireNonNull(integrations, "integrations");
        var findings = new ArrayList<CatalogueFinding>();
        for (var key : integrations.members().keySet()) {
            if ("provenance".equals(key) || catalogue.record(key).isPresent()) {
                continue;
            }
            findings.add(CatalogueFinding.builder()
                    .code(CatalogueFinding.Code.UNKNOWN_CATALOGUE_RECORD)
                    .catalogue(CATALOGUE).level(CatalogueLevel.PROJECT)
                    .file("projects/<project>/local-config.json").pointer("/integrations/" + key).key(key)
                    .reason("the key " + key + " names no provider record").build());
        }
        return findings;
    }

    /**
     * The hand-written validator of one effective provider record, pinned to {@code provider-v1.schema.json}.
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
        var id = record.member(KEY_MEMBER).flatMap(JsonNode::text);
        if (id.isEmpty() || !PROVIDER_ID.matcher(id.get()).matches()) {
            return Optional.of(CatalogueValidator.Violation.at("/" + KEY_MEMBER, "not a provider_id"));
        }
        var implementation = record.member(IMPLEMENTATION_MEMBER).flatMap(JsonNode::text);
        if (implementation.isEmpty() || !IMPLEMENTATIONS.contains(implementation.get())) {
            return Optional.of(CatalogueValidator.Violation.at("/" + IMPLEMENTATION_MEMBER,
                    "not a compiled provider implementation"));
        }
        var cliVariant = record.member("cli_variant");
        if (cliVariant.isPresent() && !cliVariant.get().isNull()
                && cliVariant.get().text().filter(CLI_VARIANTS::contains).isEmpty()) {
            return Optional.of(CatalogueValidator.Violation.at("/cli_variant", "not a CLI variant"));
        }
        var origins = record.member("origins");
        if (origins.isEmpty() || !origins.get().isArray()) {
            return Optional.of(CatalogueValidator.Violation.at("/origins", "an array is required"));
        }
        var seenOrigins = new HashSet<String>();
        for (var origin : origins.get().elements()) {
            if (origin.text().filter(value -> ORIGIN.matcher(value).matches()).isEmpty()) {
                return Optional.of(CatalogueValidator.Violation.at("/origins", "not an origin host"));
            }
            if (!seenOrigins.add(origin.text().orElseThrow())) {
                return Optional.of(CatalogueValidator.Violation.at("/origins", "an origin host is repeated"));
            }
        }
        var displayName = record.member("display_name").flatMap(JsonNode::text);
        if (displayName.isEmpty() || displayName.get().isBlank() || displayName.get().length() > 128) {
            return Optional.of(CatalogueValidator.Violation.at("/display_name", "a bounded non-blank name is required"));
        }
        var enabled = record.member("enabled");
        if (enabled.isPresent() && !enabled.get().isBoolean()) {
            return Optional.of(CatalogueValidator.Violation.at("/enabled", "enabled is a boolean"));
        }
        return Optional.empty();
    }
}
