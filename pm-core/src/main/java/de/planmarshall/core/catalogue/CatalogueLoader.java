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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.catalogue.CatalogueDescriptor.MergeMode;
import de.planmarshall.core.catalogue.CatalogueFinding.Code;
import de.planmarshall.core.profile.CanonicalJson;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.EnrolmentSidecar;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.StagedPair;
import de.planmarshall.core.store.StoreRefusal;

/**
 * The one catalogue loader of the engine (Domain Extensions § One Mechanism): reads the release records and the machine
 * and project level files, verifies the HMAC sidecar of a sealed level file, merges level by level, validates every
 * effective record, and returns the effective {@link Catalogue} with its digest, its refused entries, the records a
 * level switched off, and what it found of each level's file.
 * <p>
 * A level record that is invalid, names an unknown implementation or is an incomplete entry of an unknown key is refused
 * with its finding and the record of the level below stays in force. A retired key is ignored with its finding. A file
 * whose HMAC sidecar does not verify is refused whole as {@code catalogue_tampered} and reported to the audit sink.
 * <p>
 * The release is read in place and is never copied into a level; a level holds only its deltas.
 *
 * @since 0.1
 */
@UtilityClass
@SuppressWarnings({"java:S6213", "java:S1192", "java:S3776", "java:S3358", "java:S1066", "java:S7467"})
// the specification calls every catalogue entry a record; the merge and validation order is the contract, read top to
// bottom
public final class CatalogueLoader {

    /** The format version of a level file (R13: it stays 1 before 1.0). */
    public static final int FORMAT_VERSION = 1;

    /** The directory of the catalogue level files below the base and below a project store. */
    public static final String CATALOGUE_DIRECTORY = "catalogues";

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    static final String HMAC_SUFFIX = ".hmac";
    private static final Pattern PROJECT_ID = Pattern
            .compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");
    static final String FORMAT_VERSION_FIELD = "format_version";
    static final String REVISION_FIELD = "revision";
    static final String RECORDS_FIELD = "records";
    static final String ENABLED_MEMBER = "enabled";
    private static final Set<String> LEVEL_FILE_MEMBERS = Set.of(FORMAT_VERSION_FIELD, REVISION_FIELD, RECORDS_FIELD);

    @Builder
    private record Working(Map<String, JsonNode> members, Map<String, CatalogueLevel> memberLevels,
    Set<CatalogueLevel> changedLevels, Map<String, JsonNode> overridden, boolean enabled) {
    }

    private record Site(CatalogueLevel level, String fileName, String pointer) {
    }

    /**
     * The content a level file is about to get, read in the place of the file: what {@link CatalogueChange} checks by
     * the rules of the loader before it writes anything.
     *
     * @param level   the level whose file the content replaces
     * @param content the document
     */
    record Candidate(CatalogueLevel level, String content) {
    }

    /**
     * Loads one effective catalogue.
     *
     * @param request the load request
     * @return the effective catalogue
     */
    public static Catalogue load(CatalogueRequest request) {
        Objects.requireNonNull(request, "request");
        if (request.locks() != null) {
            try (var transaction = request.locks().openTransaction()) {
                transaction.acquire(LockKey.catalogues(request.base()));
                settle(transaction, request);
                return loadLocked(request, null);
            }
        }
        return loadLocked(request, null);
    }

    /**
     * Settles the stopped writes of the level files the request reads ({@link StagedPair#settle}), so that the read
     * finds each file with the sidecar of the same write. A stopped write to a path that holds something other than a
     * regular file waits until the path is free and fails no load; a file such a write replaced already is verified
     * with the sidecar that waits. {@link #load} does it for a request that carries the lock manager; a caller that
     * holds the lock itself calls this first.
     *
     * @param transaction a transaction that holds {@link LockKey#catalogues(Path)}
     * @param request     the load request
     */
    public static void settle(LockTransaction transaction, CatalogueRequest request) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(request, "request");
        pair(request.base(), machineFile(request)).settle(transaction);
        if (request.projectId() != null) {
            pair(request.base(), projectFile(request, request.projectId())).settle(transaction);
        }
    }

    static StagedPair pair(Path base, Path file) {
        return new StagedPair(file, sidecar(file), LockKey.catalogues(base), JsonDocument.MAX_BYTES);
    }

    static Path machineFile(CatalogueRequest request) {
        return request.base().resolve(CATALOGUE_DIRECTORY).resolve(request.descriptor().catalogue() + ".json");
    }

    static Path projectFile(CatalogueRequest request, String projectId) {
        if (!PROJECT_ID.matcher(projectId).matches()) {
            throw new IllegalArgumentException("Not a project id: " + projectId);
        }
        return request.base().resolve("projects").resolve(projectId).resolve(CATALOGUE_DIRECTORY)
                .resolve(request.descriptor().catalogue() + ".json");
    }

    static String fileName(CatalogueRequest request, CatalogueLevel level) {
        var name = "catalogues/" + request.descriptor().catalogue() + ".json";
        return level == CatalogueLevel.PROJECT ? "projects/" + request.projectId() + "/" + name : name;
    }

    static Catalogue loadLocked(CatalogueRequest request, @Nullable Candidate candidate) {
        return loadLocked(request, candidate, null);
    }

    /**
     * The load of {@link #loadLocked(CatalogueRequest, Candidate)} that also hands out what it read of each level file.
     *
     * @param request   the catalogue to load
     * @param candidate the content that stands in for one level's file, or {@code null}
     * @param readInto  receives the records of every level file that was read, as the load verified and parsed them,
     *                  so that a writer starts from them and never reads the file a second time; or {@code null}
     * @return the effective catalogue
     */
    static Catalogue loadLocked(CatalogueRequest request, @Nullable Candidate candidate,
            @Nullable Map<CatalogueLevel, List<JsonNode>> readInto) {
        var descriptor = request.descriptor();
        var effective = new TreeMap<String, Working>();
        var refused = new ArrayList<CatalogueFinding>();
        var releaseFile = "classpath:/catalogues/" + descriptor.catalogue() + ".json";
        readRelease(request, releaseFile, effective, refused);
        var levelFiles = new ArrayList<CatalogueLevelFile>();
        var levels = new ArrayList<>(List.of(CatalogueLevel.MACHINE));
        if (request.projectId() != null) {
            levels.add(CatalogueLevel.PROJECT);
        }
        for (var level : levels) {
            var file = level == CatalogueLevel.MACHINE ? machineFile(request)
                    : projectFile(request, Objects.requireNonNull(request.projectId()));
            var content = candidate != null && candidate.level() == level ? candidate.content() : null;
            levelFiles.add(readLevel(request, new Site(level, fileName(request, level), ""),
                    new Source(file, content, readInto), effective, refused));
        }
        var records = new ArrayList<EffectiveRecord>();
        var switchedOff = new ArrayList<EffectiveRecord>();
        for (var entry : effective.entrySet()) {
            var working = entry.getValue();
            var record = EffectiveRecord.builder().key(entry.getKey()).enabled(working.enabled())
                    .members(working.members()).memberLevels(working.memberLevels())
                    .changedLevels(working.changedLevels()).overridden(working.overridden()).build();
            if (working.enabled()) {
                records.add(record);
            } else {
                switchedOff.add(record);
            }
        }
        return Catalogue.builder().name(descriptor.catalogue()).digest(digest(records)).records(records)
                .switchedOff(switchedOff).levelFiles(levelFiles).refused(refused).build();
    }

    private static void readRelease(CatalogueRequest request, String file, Map<String, Working> effective,
            List<CatalogueFinding> refused) {
        if (!request.releaseRecords().isEmpty() && !request.descriptor().levels().contains(CatalogueLevel.RELEASE)) {
            refused.add(finding(Code.CATALOGUE_RECORD_INVALID, request.descriptor(), CatalogueLevel.RELEASE, file, null,
                    "the catalogue has no release level"));
            return;
        }
        var index = 0;
        var seenKeys = new HashSet<String>();
        for (var record : request.releaseRecords()) {
            var pointer = "/" + RECORDS_FIELD + "/" + index++;
            applyRecord(request, new Site(CatalogueLevel.RELEASE, file, pointer), record, seenKeys, effective,
                    refused);
        }
    }

    /** Reads one level's file and answers what it found of it: read with its revision, absent, or refused whole. */
    private static CatalogueLevelFile readLevel(CatalogueRequest request, Site site, Source source,
            Map<String, Working> effective, List<CatalogueFinding> refused) {
        var level = site.level();
        var fileName = site.fileName();
        if (source.candidate() == null) {
            var fileExists = Files.exists(source.file(), LinkOption.NOFOLLOW_LINKS);
            var sidecarBlocked = blockedBySidecar(request, source.file());
            if (!fileExists && !sidecarBlocked) {
                return CatalogueLevelFile.absent(level);
            }
            if (sidecarBlocked) {
                refused.add(finding(Code.CATALOGUE_RECORD_INVALID, request.descriptor(), level, fileName, null,
                        "the path of the sidecar holds something other than a regular file"));
                return CatalogueLevelFile.refused(level);
            }
        }
        var before = refused.size();
        var revision = readLevelFile(request, site, source, effective, refused);
        if (revision.isPresent()) {
            return CatalogueLevelFile.read(level, revision.getAsLong());
        }
        if (refused.size() == before) {
            throw new IllegalStateException("A level file that is not read is refused with a finding: " + fileName);
        }
        return CatalogueLevelFile.refused(level);
    }

    /**
     * Where the content of a level file comes from, the file or the candidate that stands in for it, and where the
     * records that were read of it go.
     */
    private record Source(Path file, @Nullable String candidate,
    @Nullable Map<CatalogueLevel, List<JsonNode>> readInto) {
    }

    /** @return the revision of the file whose records were applied, or empty for a file refused whole */
    private static OptionalLong readLevelFile(CatalogueRequest request, Site site, Source source,
            Map<String, Working> effective, List<CatalogueFinding> refused) {
        var file = source.file();
        var text = source.candidate();
        var candidate = text == null ? null : text.getBytes(StandardCharsets.UTF_8);
        var level = site.level();
        var fileName = site.fileName();
        var descriptor = request.descriptor();
        if (!descriptor.levels().contains(level)) {
            refused.add(finding(Code.CATALOGUE_RECORD_INVALID, descriptor, level, fileName, null,
                    "the catalogue has no " + level.wireName() + " level"));
            return OptionalLong.empty();
        }
        if (candidate == null && !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            refused.add(finding(Code.CATALOGUE_RECORD_INVALID, descriptor, level, fileName, null,
                    "the path of the level file holds something other than a regular file"));
            return OptionalLong.empty();
        }
        byte[] bytes;
        try {
            var size = candidate != null ? candidate.length : Files.size(file);
            if (size > JsonDocument.MAX_BYTES) {
                refused.add(finding(Code.CATALOGUE_RECORD_INVALID, descriptor, level, fileName, null,
                        "the level file is larger than the reader bound"));
                return OptionalLong.empty();
            }
            bytes = candidate != null ? candidate : Files.readAllBytes(file);
        } catch (IOException e) {
            refused.add(finding(Code.CATALOGUE_RECORD_INVALID, descriptor, level, fileName, null,
                    "the level file cannot be read: " + e.getMessage()));
            return OptionalLong.empty();
        }
        // a candidate is written with the sidecar its content needs, so it reads as a file whose sidecar verifies
        var sidecar = candidate != null ? Optional.<Path>empty() : sidecarInForce(request.base(), file);
        var sidecarPresent = candidate != null || sidecar.isPresent();
        var verified = candidate != null
                || sidecar.isPresent() && validSidecar(sidecar.get(), bytes, request.integrityKey());
        if (sidecarPresent && !verified) {
            var tampered = finding(Code.CATALOGUE_TAMPERED, descriptor, level, fileName, null,
                    "the HMAC sidecar does not verify");
            refused.add(tampered);
            request.audit().security(tampered);
            return OptionalLong.empty();
        }
        JsonNode root;
        try {
            root = JsonDocument.parse(bytes, fileName);
        } catch (ProfileRefusal refusal) {
            refused.add(finding(Code.CATALOGUE_RECORD_INVALID, descriptor, level, fileName, refusal.pointer(),
                    refusal.detail()));
            return OptionalLong.empty();
        }
        if (containsSealed(root, descriptor.sealedMembers()) && !verified) {
            var tampered = finding(Code.CATALOGUE_TAMPERED, descriptor, level, fileName, null,
                    "the HMAC sidecar is absent");
            refused.add(tampered);
            request.audit().security(tampered);
            return OptionalLong.empty();
        }
        if (!validLevelShape(root, descriptor, level, fileName, refused)) {
            return OptionalLong.empty();
        }
        var records = root.member(RECORDS_FIELD).orElseThrow().elements();
        var readInto = source.readInto();
        if (readInto != null) {
            readInto.put(level, records);
        }
        var seenKeys = new HashSet<String>();
        for (var index = 0; index < records.size(); index++) {
            applyRecord(request, new Site(level, fileName, "/" + RECORDS_FIELD + "/" + index), records.get(index),
                    seenKeys, effective, refused);
        }
        return root.member(REVISION_FIELD).orElseThrow().integerValue();
    }

    private static boolean validLevelShape(JsonNode root, CatalogueDescriptor descriptor, CatalogueLevel level,
            String fileName, List<CatalogueFinding> refused) {
        if (!root.isObject() || !LEVEL_FILE_MEMBERS.containsAll(root.members().keySet())) {
            refused.add(finding(Code.CATALOGUE_RECORD_INVALID, descriptor, level, fileName, "",
                    "the level file is not an object of format_version, revision and records"));
            return false;
        }
        var version = root.member(FORMAT_VERSION_FIELD).map(JsonNode::integerValue)
                .filter(OptionalLong::isPresent).map(OptionalLong::getAsLong);
        if (version.isEmpty() || version.get() != FORMAT_VERSION) {
            refused.add(finding(Code.CATALOGUE_RECORD_INVALID, descriptor, level, fileName, "/" + FORMAT_VERSION_FIELD,
                    "the level file must carry format_version " + FORMAT_VERSION));
            return false;
        }
        var revision = root.member(REVISION_FIELD).map(JsonNode::integerValue)
                .filter(OptionalLong::isPresent).map(OptionalLong::getAsLong);
        if (revision.isEmpty() || revision.get() < 0) {
            refused.add(finding(Code.CATALOGUE_RECORD_INVALID, descriptor, level, fileName, "/" + REVISION_FIELD,
                    "the level file needs a non-negative revision"));
            return false;
        }
        var records = root.member(RECORDS_FIELD);
        if (records.isEmpty() || !records.get().isArray()) {
            refused.add(finding(Code.CATALOGUE_RECORD_INVALID, descriptor, level, fileName, "/" + RECORDS_FIELD,
                    "the level file needs a records array"));
            return false;
        }
        return true;
    }

    private static void applyRecord(CatalogueRequest request, Site site, JsonNode record, Set<String> seenKeys,
            Map<String, Working> effective, List<CatalogueFinding> refused) {
        var level = site.level();
        var fileName = site.fileName();
        var pointer = site.pointer();
        var descriptor = request.descriptor();
        if (!record.isObject()) {
            refused.add(finding(Code.CATALOGUE_RECORD_INVALID, descriptor, level, fileName, pointer,
                    "a record must be an object"));
            return;
        }
        var key = record.member(descriptor.keyMember()).flatMap(JsonNode::text);
        if (key.isEmpty() || key.get().isBlank()) {
            refused.add(finding(Code.CATALOGUE_RECORD_INVALID, descriptor, level, fileName,
                    pointer + "/" + descriptor.keyMember(), "a record needs the key member " + descriptor.keyMember()));
            return;
        }
        if (request.retired().contains(key.get())) {
            refused.add(recordFinding(Code.RETIRED_CATALOGUE_RECORD, descriptor, site, key.get(), "",
                    "the key " + key.get() + " is retired"));
            return;
        }
        if (descriptor.refuseDuplicateKeys() && !seenKeys.add(key.get())) {
            refused.add(recordFinding(Code.CATALOGUE_RECORD_INVALID, descriptor, site, key.get(),
                    "/" + descriptor.keyMember(), "the member " + descriptor.keyMember()
                    + " repeats the key " + key.get() + " at level " + level.wireName()));
            return;
        }
        var lower = effective.get(key.get());
        var candidate = new LinkedHashMap<String, JsonNode>();
        var levels = new LinkedHashMap<String, CatalogueLevel>();
        var changed = new LinkedHashSet<CatalogueLevel>();
        var overridden = new LinkedHashMap<String, JsonNode>();
        var replace = descriptor.mergeMode() == MergeMode.REPLACE || lower == null;
        if (replace) {
            record.members().forEach((name, value) -> {
                candidate.put(name, value);
                levels.put(name, level);
            });
            if (lower != null) {
                changed.addAll(lower.changedLevels());
                // a second entry of the key at the same level replaces the first; that is no record of a level below
                overridden.putAll(lower.changedLevels().contains(level) ? lower.overridden() : lower.members());
            }
            changed.add(level);
        } else {
            candidate.putAll(lower.members());
            levels.putAll(lower.memberLevels());
            changed.addAll(lower.changedLevels());
            overridden.putAll(lower.overridden());
            record.members().forEach((name, value) -> {
                var below = lower.members().get(name);
                // a second entry of the key at the same level patches the first; that is no value of a level below
                if (below != null && lower.memberLevels().get(name) != level) {
                    overridden.put(name, below);
                }
                candidate.put(name, value);
                levels.put(name, level);
            });
            changed.add(level);
        }
        if (descriptor.implementationMember() != null) {
            var implementation = candidate.get(descriptor.implementationMember());
            if (implementation != null && (implementation.text().isEmpty()
                    || !descriptor.implementations().contains(implementation.text().get()))) {
                refused.add(recordFinding(Code.UNKNOWN_IMPLEMENTATION, descriptor, site, key.get(),
                        "/" + descriptor.implementationMember(),
                        "the implementation names no registered id"));
                return;
            }
        }
        var violation = descriptor.validator().validate(JsonNode.object(candidate));
        if (violation.isPresent()) {
            var code = level == CatalogueLevel.RELEASE ? Code.CATALOGUE_RECORD_INVALID
                    : lower == null ? Code.UNKNOWN_CATALOGUE_RECORD : Code.CATALOGUE_RECORD_INVALID;
            refused.add(recordFinding(code, descriptor, site, key.get(), violation.get().pointer(),
                    violation.get().detail()));
            return;
        }
        var enabled = lower != null && lower.enabled();
        var enabledMember = candidate.get(ENABLED_MEMBER);
        if (enabledMember != null) {
            if (!enabledMember.isBoolean()) {
                var code = level == CatalogueLevel.RELEASE ? Code.CATALOGUE_RECORD_INVALID
                        : lower == null ? Code.UNKNOWN_CATALOGUE_RECORD : Code.CATALOGUE_RECORD_INVALID;
                refused.add(recordFinding(code, descriptor, site, key.get(), "/" + ENABLED_MEMBER,
                        "enabled must be a boolean"));
                return;
            }
            enabled = enabledMember.booleanValue().orElse(true);
        } else if (lower == null) {
            enabled = true;
        }
        effective.put(key.get(), new Working(candidate, levels, changed, overridden, enabled));
    }

    static boolean containsSealed(JsonNode root, Set<String> sealedMembers) {
        if (sealedMembers.isEmpty() || !root.isObject()) {
            return false;
        }
        var records = root.member(RECORDS_FIELD);
        if (records.isEmpty() || !records.get().isArray()) {
            return false;
        }
        for (var record : records.get().elements()) {
            if (record.isObject() && record.members().keySet().stream().anyMatch(sealedMembers::contains)) {
                return true;
            }
        }
        return false;
    }

    static Path sidecar(Path file) {
        return file.resolveSibling(file.getFileName() + HMAC_SUFFIX);
    }

    private static boolean occupied(Path path) {
        return Files.exists(path, LinkOption.NOFOLLOW_LINKS)
                && !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS);
    }

    /**
     * Whether an occupied sidecar path blocks the read of a level: a stopped write whose waiting companion belongs to
     * the file in place is read with that companion, not refused.
     */
    private static boolean blockedBySidecar(CatalogueRequest request, Path file) {
        return occupied(sidecar(file)) && pair(request.base(), file).waitingCompanion().isEmpty();
    }

    /**
     * The sidecar the content of a level file belongs to: the one a stopped write staged, when it replaced the file and
     * waits for the sidecar's path, and otherwise what that path holds. A check against the older one would report a
     * tampering that never happened.
     */
    private static Optional<Path> sidecarInForce(Path base, Path file) {
        var waiting = pair(base, file).waitingCompanion();
        if (waiting.isPresent()) {
            return waiting.filter(companion -> !companion.noSidecar()).map(StagedPair.Companion::path);
        }
        return Optional.of(sidecar(file)).filter(Files::isRegularFile);
    }

    private static boolean validSidecar(Path sidecarFile, byte[] document, @Nullable SecretKey key) {
        if (key == null) {
            return false;
        }
        try {
            if (Files.size(sidecarFile) > JsonDocument.MAX_BYTES) {
                return false;
            }
            var sidecar = EnrolmentSidecar.read(sidecarFile, Files.readAllBytes(sidecarFile));
            if (!sidecar.matches(document)) {
                return false;
            }
            var computed = hmac(key, document);
            return MessageDigest.isEqual(computed.getBytes(StandardCharsets.US_ASCII),
                    sidecar.hmac().getBytes(StandardCharsets.US_ASCII));
        } catch (StoreRefusal | IOException e) {
            return false;
        }
    }

    /** The HMAC-SHA-256 of a level file under the integrity key, in lowercase hexadecimal digits. */
    static String hmac(SecretKey key, byte[] document) {
        try {
            var mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(document));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("The JDK provides no " + HMAC_ALGORITHM, e);
        }
    }

    private static CatalogueFinding finding(Code code, CatalogueDescriptor descriptor, CatalogueLevel level, String file,
            @Nullable String pointer, String detail) {
        return CatalogueFinding.builder().code(code).catalogue(descriptor.catalogue()).level(level).file(file)
                .pointer(pointer).reason(detail).build();
    }

    /** A finding about one entry that names its key; {@code member} is the pointer below the entry. */
    private static CatalogueFinding recordFinding(Code code, CatalogueDescriptor descriptor, Site site, String key,
            String member, String detail) {
        return CatalogueFinding.builder().code(code).catalogue(descriptor.catalogue()).level(site.level())
                .file(site.fileName()).pointer(site.pointer() + member).key(key).reason(detail).build();
    }

    /**
     * Computes the canonical digest of the effective records: the SHA-256 over the canonical JSON of the records keyed
     * by their key.
     *
     * @param records the effective records
     * @return the digest, 64 lowercase hexadecimal digits
     */
    public static String digest(List<EffectiveRecord> records) {
        var keyed = new TreeMap<String, JsonNode>();
        for (var record : records) {
            if (record.enabled()) {
                keyed.put(record.key(), JsonNode.object(record.members()));
            }
        }
        var hash = CanonicalJson.digest(JsonNode.object(keyed));
        return hash.substring(hash.indexOf(':') + 1);
    }
}
