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
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeSet;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.catalogue.CatalogueDescriptor.MergeMode;
import de.planmarshall.core.catalogue.CatalogueLoader.Candidate;
import de.planmarshall.core.profile.CanonicalJson;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.EnrolmentSidecar;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.StagedPair;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.core.store.TransactionId;

/**
 * The operator's act on a catalogue level file (Domain Extensions § Operator Acts, Store Schemas § Catalogue Level
 * Files): it sets members of one record and unsets them, at the machine or the project level. Switching a record on
 * or off is the member {@code enabled}.
 * <p>
 * The act runs under {@code locks/catalogues.lock} and writes nothing unless all of this holds:
 * <ul>
 * <li>The change names the revision of the level file it is based on, or none for a file that does not exist. An
 * older revision is refused {@link Refusal#CONFLICT}, and so is a change against a file that appeared or went away
 * since.</li>
 * <li>The level is one the catalogue has, the key is not retired, and no member is one a team file sets or the key
 * member. Each is refused {@link Refusal#INVALID_ARGUMENTS} by name.</li>
 * <li>Every member the change sets or unsets that decides what runs on the host or where data goes
 * ({@link CatalogueDescriptor#sealedMembers()}) is named as confirmed, and nothing else is. A change that does not
 * is refused {@link Refusal#INVALID_ARGUMENTS} and names the members.</li>
 * <li>A project-level change that unsets a host-deciding member carries {@code expectedOverrides}: per such member
 * the value of the level below the operator saw, or none ({@code null}). It is compared under the lock, after the
 * lower level is read there; a difference is refused {@link Refusal#CONFLICT} naming the members, and nothing is
 * written. A missing entry and an entry for a member the change does not unset are refused
 * {@link Refusal#INVALID_ARGUMENTS}. No refusal, log line or audit record shows a value.</li>
 * <li>The file the change would write is read by the loader in the place of the file ({@link CatalogueLoader}), and
 * the loader refuses nothing it did not refuse before. So the change adds nothing the next read would refuse; another
 * entry that was refused before, one without a key included, stays as it is. An entry of the key itself that was
 * refused goes, and {@link Applied#dropped()} names the members that went with it.</li>
 * <li>A change that unsets a member, or only switches a record on or off, names a record a level holds; else it is
 * refused {@link Refusal#TARGET_NOT_FOUND}.</li>
 * <li>The paths of the level file and of its sidecar hold a regular file or nothing. A directory or a symbolic link
 * there is not replaced: the change is refused {@link Refusal#FILE_REFUSED} with {@code rewritable} false, also when
 * it names the refused file. The refusal always carries the findings of the file; a refused file with free paths is
 * {@code rewritable} true.</li>
 * <li>The records the change starts from are the ones the load before it verified and parsed. The file is not read a
 * second time: one put in its place meanwhile, by a hand that holds no lock, would otherwise be written back under a
 * sidecar that verifies.</li>
 * <li>A level file the loader refuses as a whole, as one that reads as tampered, is written again only by a change
 * that names it ({@link Request#rewritesRefusedFile()}). That change is the re-baseline of the file: the records of
 * the refused file are not trusted and not kept, and the new file holds the record of the change alone.</li>
 * </ul>
 * The record of the change goes to {@link CatalogueAudit#operator} first. Then the file and, where it holds a
 * host-deciding member, its HMAC sidecar are written as one staged pair ({@link StagedPair}) with the revision raised
 * by one; a file without such a member is written without a sidecar, and one in place is removed. A write that
 * stops on the way is settled by the next act and by the next read that holds the lock, to the state before the write
 * or the one after it.
 *
 * @since 0.1
 */
@UtilityClass
public class CatalogueChange {

    /** Why a change was refused. */
    public enum Refusal {

        /** The level file is not at the revision the change names: {@code conflict} of the specification. */
        CONFLICT,

        /** The change itself is not allowed or not valid: {@code invalid_arguments} of the specification. */
        INVALID_ARGUMENTS,

        /**
         * The change unsets a member of a record no level holds, or only switches such a record on or off:
         * {@code target_not_found} of the specification.
         */
        TARGET_NOT_FOUND,

        /**
         * The loader refuses the level file as a whole and the change does not name it, or the path of the file or of
         * its sidecar holds something other than a regular file, which no change replaces.
         */
        FILE_REFUSED
    }

    /**
     * One change of one record at one level.
     *
     * @param catalogue           the catalogue as the loader reads it; it carries the lock manager, the integrity key
     *                            and the audit port, and for the project level the project
     * @param level               the level whose file is written
     * @param key                 the key of the record
     * @param revision            the revision of the level file the change is based on, or {@code null} for a file
     *                            that does not exist or that the loader refuses as a whole
     * @param set                 the members to set, with their values
     * @param unset               the members to unset
     * @param confirmed           the names of the host-deciding members the operator confirmed, those the change
     *                            sets and those it unsets
     * @param expectedOverrides   for a project-level unset of a host-deciding member, the value of the level below
     *                            the operator saw, or {@code null} when there is none; empty otherwise
     * @param rewritesRefusedFile whether the change names a level file the loader refuses as a whole, to write it
     *                            again
     * @param clock               the clock of the transaction id
     * @since 0.1
     */
    @Builder
    public record Request(CatalogueRequest catalogue, CatalogueLevel level, String key, @Nullable Long revision,
    @Nullable Map<String, JsonNode> set, @Nullable Set<String> unset, @Nullable Set<String> confirmed,
    @Nullable Map<String, @Nullable JsonNode> expectedOverrides, boolean rewritesRefusedFile, Clock clock) {

        /** @throws NullPointerException if a required component is {@code null} */
        public Request {
            Objects.requireNonNull(catalogue, "catalogue");
            Objects.requireNonNull(level, "level");
            Objects.requireNonNull(key, "key");
            set = set == null ? Map.of() : Map.copyOf(set);
            unset = unset == null ? Set.of() : Set.copyOf(unset);
            confirmed = confirmed == null ? Set.of() : Set.copyOf(confirmed);
            if (expectedOverrides == null || expectedOverrides.isEmpty()) {
                expectedOverrides = Map.of();
            } else {
                var normalized = new LinkedHashMap<String, JsonNode>();
                expectedOverrides.forEach((member, value) -> normalized.put(Objects.requireNonNull(member, "member"),
                        value == null ? JsonNode.nullValue() : value));
                expectedOverrides = Collections.unmodifiableMap(normalized);
            }
            Objects.requireNonNull(clock, "clock");
        }
    }

    /** What became of a change. */
    public sealed interface Result permits Applied, Refused {
    }

    /**
     * A change that is written, and the record of it the audit port receives. It holds no value of a member.
     *
     * @param catalogue          the catalogue's name
     * @param level              the level whose file was written
     * @param file               the level file, relative to the base
     * @param key                the key of the record
     * @param set                the members the change set, sorted
     * @param unset              the members the change unset, sorted
     * @param dropped            the members of an entry of the key the loader had refused that went with that entry:
     *                           those the record as written does not hold and the change does not unset, sorted
     * @param confirmed          the host-deciding members the operator confirmed, sorted
     * @param revisionBefore     the revision the change was based on, or {@code null} for a file that did not exist
     *                           or was refused as a whole
     * @param revision           the revision of the file as written
     * @param rewroteRefusedFile whether the change wrote a refused level file again
     * @since 0.1
     */
    @Builder
    public record Applied(String catalogue, CatalogueLevel level, String file, String key, List<String> set,
    List<String> unset, List<String> dropped, List<String> confirmed, @Nullable Long revisionBefore, long revision,
    boolean rewroteRefusedFile) implements Result {

        /** @throws NullPointerException if a required component is {@code null} */
        public Applied {
            Objects.requireNonNull(catalogue, "catalogue");
            Objects.requireNonNull(level, "level");
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(key, "key");
            set = List.copyOf(Objects.requireNonNull(set, "set"));
            unset = List.copyOf(Objects.requireNonNull(unset, "unset"));
            dropped = List.copyOf(Objects.requireNonNull(dropped, "dropped"));
            confirmed = List.copyOf(Objects.requireNonNull(confirmed, "confirmed"));
        }
    }

    /**
     * A change that wrote nothing.
     *
     * @param reason          why
     * @param detail          what is wrong, for the operator
     * @param members         the members the refusal names, sorted; empty where it names none
     * @param findings        the findings of the loader the refusal rests on; empty where it rests on none; a
     *                        {@link Refusal#FILE_REFUSED} always carries the findings of the file
     * @param rewritable      whether the refused file can be written again by a change that names it; false for
     *                        every refusal but a refused file with free paths
     * @param currentRevision the revision the level file is at, of a {@link Refusal#CONFLICT} with a file that was
     *                        read; {@code null} for a file that is absent or refused as a whole, which has none, and
     *                        for every other refusal
     * @since 0.1
     */
    @Builder
    public record Refused(Refusal reason, String detail, List<String> members, List<CatalogueFinding> findings,
    boolean rewritable, @Nullable Long currentRevision) implements Result {

        /** @throws NullPointerException if a required component is {@code null} */
        public Refused {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(detail, "detail");
            members = List.copyOf(Objects.requireNonNull(members, "members"));
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
        }
    }

    private sealed interface Start permits Base, Stopped {
    }

    private record Base(List<JsonNode> records, @Nullable Long revisionBefore, long revision) implements Start {
    }

    private record Stopped(Refused refusal) implements Start {
    }

    /** What became of the entry of the key: the members it could not unset, or the ones a refused entry took along. */
    private record Changed(Set<String> notSet, Set<String> dropped) {
    }

    /** What the load before the change found: the catalogue, and the records of the level's file when it was read. */
    private record Read(Catalogue catalogue, @Nullable List<JsonNode> records) {
    }

    /**
     * Applies one change.
     *
     * @param request the change
     * @return the written change, or why nothing was written
     * @throws IllegalArgumentException if the catalogue carries no lock manager, or the project level is named
     *                                  without a project or with a project id that is none
     * @throws IllegalStateException    if the file needs a sidecar and the catalogue carries no integrity key, or the
     *                                  directory of the level files is a symbolic link or no directory
     * @throws UncheckedIOException     if the level file cannot be read or written
     */
    public static Result apply(Request request) {
        return apply(request, StagedPair.StepHook.NONE);
    }

    static Result apply(Request request, StagedPair.StepHook hook) {
        Objects.requireNonNull(request, "request");
        var catalogue = request.catalogue();
        var locks = catalogue.locks();
        if (locks == null) {
            throw new IllegalArgumentException("A change of a level file needs the lock manager");
        }
        if (request.level() == CatalogueLevel.PROJECT && catalogue.projectId() == null) {
            throw new IllegalArgumentException("A change at the project level needs the project");
        }
        var refusal = refusedByName(request);
        if (refusal.isPresent()) {
            return refusal.get();
        }
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(LockKey.catalogues(catalogue.base()));
            CatalogueLoader.settle(transaction, catalogue);
            return applyLocked(request, transaction, hook);
        } catch (IOException e) {
            throw new UncheckedIOException(
                    "Level file cannot be changed: " + CatalogueLoader.fileName(catalogue, request.level()), e);
        }
    }

    private static Optional<Result> refusedByName(Request request) {
        var descriptor = request.catalogue().descriptor();
        var level = request.level();
        if (level == CatalogueLevel.RELEASE || !descriptor.levels().contains(level)) {
            return invalid("the catalogue %s has no %s level an operator writes".formatted(descriptor.catalogue(),
                    level.wireName()), Set.of());
        }
        if (request.key().isBlank()) {
            return invalid("the change names no key", Set.of());
        }
        if (request.catalogue().retired().contains(request.key())) {
            return invalid("the key %s is retired".formatted(request.key()), Set.of());
        }
        var named = new TreeSet<>(request.set().keySet());
        named.addAll(request.unset());
        if (named.isEmpty()) {
            return invalid("the change names no member", Set.of());
        }
        if (named.contains(descriptor.keyMember())) {
            return invalid("the key member is not changed", Set.of(descriptor.keyMember()));
        }
        var both = new TreeSet<>(request.set().keySet());
        both.retainAll(request.unset());
        if (!both.isEmpty()) {
            return invalid("a member is set and unset at once", both);
        }
        var teamSettable = new TreeSet<>(named);
        teamSettable.retainAll(descriptor.teamSettableMembers());
        if (!teamSettable.isEmpty()) {
            return invalid("a member the team file sets is not written to a level file", teamSettable);
        }
        // an unset of such a member decides as much as a set: it puts the value of the level below back in force
        var hostDeciding = new TreeSet<>(named);
        hostDeciding.retainAll(descriptor.sealedMembers());
        var unconfirmed = new TreeSet<>(hostDeciding);
        unconfirmed.removeAll(request.confirmed());
        if (!unconfirmed.isEmpty()) {
            return invalid("a member that decides what runs on the host or where data goes is not confirmed",
                    unconfirmed);
        }
        var overConfirmed = new TreeSet<>(request.confirmed());
        overConfirmed.removeAll(hostDeciding);
        if (!overConfirmed.isEmpty()) {
            return invalid("a confirmed member is no host-deciding member the change sets or unsets", overConfirmed);
        }
        var requiredOverrides = new TreeSet<String>();
        if (level == CatalogueLevel.PROJECT) {
            requiredOverrides.addAll(request.unset());
            requiredOverrides.retainAll(descriptor.sealedMembers());
        }
        var missingOverrides = new TreeSet<>(requiredOverrides);
        missingOverrides.removeAll(request.expectedOverrides().keySet());
        if (!missingOverrides.isEmpty()) {
            return invalid(
                    "an expected value of the level below is not named for a host-deciding member the change unsets",
                    missingOverrides);
        }
        var surplusOverrides = new TreeSet<>(request.expectedOverrides().keySet());
        surplusOverrides.removeAll(requiredOverrides);
        if (!surplusOverrides.isEmpty()) {
            return invalid(
                    "an expected value of the level below names a member the change does not unset at the project level",
                    surplusOverrides);
        }
        return Optional.empty();
    }

    private static Result applyLocked(Request request, LockTransaction transaction, StagedPair.StepHook hook)
            throws IOException {
        var catalogue = request.catalogue();
        var level = request.level();
        var file = level == CatalogueLevel.MACHINE ? CatalogueLoader.machineFile(catalogue)
                : CatalogueLoader.projectFile(catalogue, Objects.requireNonNull(catalogue.projectId()));
        var read = new EnumMap<CatalogueLevel, List<JsonNode>>(CatalogueLevel.class);
        var before = CatalogueLoader.loadLocked(catalogue, null, read);
        // the second read is of the same files: what it finds tampered the first one has reported already
        var unreported = catalogue.toBuilder().audit(CatalogueAudit.NONE).build();
        var state = before.levelFile(level).orElseThrow();
        var pair = CatalogueLoader.pair(catalogue.base(), file);
        var occupied = pair.occupied();
        if (occupied.isPresent()) {
            return occupiedRefusal(before, catalogue, level, file, occupied.get());
        }
        var start = base(request, state, file, new Read(before, read.get(level)));
        if (start instanceof Stopped(var refusal)) {
            return refusal;
        }
        var base = (Base) start;
        var records = new ArrayList<>(base.records());
        if (needsARecord(request) && !held(before, request.key())) {
            return Refused.builder().reason(Refusal.TARGET_NOT_FOUND)
                    .detail("no level holds a record %s".formatted(request.key())).members(List.of())
                    .findings(List.of()).rewritable(false).build();
        }
        var changed = changeRecord(request, records, refusedEntries(before.refused(), level));
        if (!changed.notSet().isEmpty()) {
            return invalid("a member to unset is not set at the %s level".formatted(level.wireName()),
                    changed.notSet()).orElseThrow();
        }
        var overrideConflict = expectedOverrideConflict(request, before);
        if (overrideConflict != null) {
            return overrideConflict;
        }
        var document = new LinkedHashMap<String, JsonNode>();
        document.put(CatalogueLoader.FORMAT_VERSION_FIELD, JsonNode.integer(CatalogueLoader.FORMAT_VERSION));
        document.put(CatalogueLoader.REVISION_FIELD, JsonNode.integer(base.revision()));
        document.put(CatalogueLoader.RECORDS_FIELD, JsonNode.array(records));
        var root = JsonNode.object(document);
        var text = CanonicalJson.write(root);
        var content = text.getBytes(StandardCharsets.UTF_8);
        var after = CatalogueLoader.loadLocked(unreported, new Candidate(level, text));
        var newFindings = newFindings(request, before, after);
        if (!newFindings.isEmpty()) {
            return Refused.builder().reason(Refusal.INVALID_ARGUMENTS)
                    .detail("the next read would refuse what the change writes").members(List.of())
                    .findings(newFindings).rewritable(false).build();
        }
        var sidecar = sidecar(catalogue, root, content);
        var directory = Objects.requireNonNull(file.getParent(), "directory");
        if (!Files.isDirectory(Objects.requireNonNull(directory.getParent()), LinkOption.NOFOLLOW_LINKS)) {
            return invalid("the store %s does not exist".formatted(
                    level == CatalogueLevel.PROJECT ? "of the project " + catalogue.projectId() : "of the machine"),
                    Set.of()).orElseThrow();
        }
        if (Files.exists(directory, LinkOption.NOFOLLOW_LINKS)
                && !Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalStateException(
                    "The directory of the level files is a symbolic link or no directory: " + directory);
        }
        var applied = Applied.builder().catalogue(catalogue.descriptor().catalogue()).level(level)
                .file(CatalogueLoader.fileName(catalogue, level)).key(request.key())
                .set(sorted(request.set().keySet())).unset(sorted(request.unset())).dropped(sorted(changed.dropped()))
                .confirmed(sorted(request.confirmed())).revisionBefore(base.revisionBefore())
                .revision(base.revision())
                .rewroteRefusedFile(state.state() == CatalogueLevelFile.State.REFUSED).build();
        catalogue.audit().operator(applied);
        Files.createDirectories(directory);
        pair.write(transaction, content, sidecar.orElse(null),
                TransactionId.generate(request.clock()), hook);
        return applied;
    }

    /** Whether the change makes sense for a record there is alone: it unsets a member, or only switches the record. */
    private static boolean needsARecord(Request request) {
        return !request.unset().isEmpty() || request.set().keySet().equals(Set.of(CatalogueLoader.ENABLED_MEMBER));
    }

    /**
     * Whether a level holds the key: in a record in force, in one switched off, or in an entry the load refused, which
     * the operator can still take out of its file.
     */
    private static boolean held(Catalogue before, String key) {
        return before.record(key).isPresent()
                || before.switchedOff().stream().anyMatch(switchedOff -> switchedOff.key().equals(key))
                || before.refused().stream().anyMatch(finding -> key.equals(finding.key()));
    }

    /** The records the change starts from and the revision it writes, or the refusal of its base. */
    private static Start base(Request request, CatalogueLevelFile state, Path file, Read read) throws IOException {
        var named = request.revision();
        if (state.state() != CatalogueLevelFile.State.REFUSED && request.rewritesRefusedFile()) {
            var revision = state.revisionRead();
            return conflict("the level file is not refused, so the change does not write it again",
                    revision.isPresent() ? revision.getAsLong() : null);
        }
        return switch (state.state()) {
            case ABSENT -> named == null ? new Base(List.of(), null, 1)
                    : conflict("the level file went away since revision " + named, null);
            case READ -> {
                var current = state.revisionRead().orElseThrow();
                if (named == null) {
                    yield conflict("the level file appeared, at revision " + current, current);
                }
                if (named != current) {
                    yield conflict("the level file is at revision %d, the change names %d".formatted(current, named),
                            current);
                }
                if (current == Long.MAX_VALUE) {
                    yield conflict("the level file is at the last revision there is", current);
                }
                // the records the load verified: the file is not read again, it can have changed since
                yield new Base(Objects.requireNonNull(read.records(), "records of a read file"), current,
                        current + 1);
            }
            case REFUSED -> refusedFile(request, file, read.catalogue());
        };
    }

    private static Start refusedFile(Request request, Path file, Catalogue before) throws IOException {
        if (!request.rewritesRefusedFile()) {
            return new Stopped(Refused.builder().reason(Refusal.FILE_REFUSED)
                    .detail("the level file is refused and is written again only by a change that names it")
                    .members(List.of()).findings(onTheFile(before, request.level())).rewritable(true).build());
        }
        if (request.revision() != null) {
            return conflict("a refused level file has no revision a change is based on", null);
        }
        return new Base(List.of(), null, readableRevision(file) + 1);
    }

    /**
     * The revision a refused file still shows, so that the file written in its place does not go back; 0 where it
     * shows none, and also where it shows the last one there is, so that the re-baseline can be written at all. A
     * file written at the last revision takes no further change ({@link Refusal#CONFLICT}).
     */
    private static long readableRevision(Path file) throws IOException {
        if (Files.size(file) > JsonDocument.MAX_BYTES) {
            return 0;
        }
        try {
            var root = JsonDocument.parse(Files.readAllBytes(file), file.getFileName().toString());
            var revision = root.isObject() ? root.member(CatalogueLoader.REVISION_FIELD) : Optional.<JsonNode>empty();
            return revision.map(JsonNode::integerValue).filter(value -> value.isPresent() && value.getAsLong() >= 0
                    && value.getAsLong() < Long.MAX_VALUE).map(OptionalLong::getAsLong).orElse(0L);
        } catch (ProfileRefusal _) {
            return 0;
        }
    }

    /**
     * Changes the entry of the key among the records of the level. The entries of one key are joined into one first,
     * as the loader reads them: the first one alone in a catalogue that refuses a repeated key, whose later entries
     * are not in force and are dropped; else member by member in a patch catalogue and the last one in a replace
     * catalogue.
     * An entry of the key that the load refused one by one ({@code refusedEntries} holds its index) was not in force:
     * it is removed, and nothing of it is joined.
     *
     * @return the members to unset that the level does not set, and the change was not made then; else the members that
     *         went with a refused entry of the key
     */
    private static Changed changeRecord(Request request, List<JsonNode> records, Set<Integer> refusedEntries) {
        var descriptor = request.catalogue().descriptor();
        var entry = new LinkedHashMap<String, JsonNode>();
        var position = -1;
        var joined = false;
        var refusedMembers = new TreeSet<String>();
        for (var index = records.size() - 1; index >= 0; index--) {
            var stored = records.get(index);
            if (stored.isObject() && stored.member(descriptor.keyMember()).flatMap(JsonNode::text)
                    .filter(request.key()::equals).isPresent()) {
                // an entry the loader refused was not in force: it goes, and nothing of it is joined
                if (refusedEntries.contains(index)) {
                    refusedMembers.addAll(stored.members().keySet());
                } else {
                    join(descriptor, entry, stored, joined);
                    joined = true;
                }
                position = index;
                records.remove(index);
            }
        }
        var notSet = new TreeSet<>(request.unset());
        notSet.removeAll(entry.keySet());
        // a member of a refused entry is in the file and goes with its entry: to unset it is no error
        notSet.removeAll(refusedMembers);
        if (!notSet.isEmpty()) {
            return new Changed(notSet, Set.of());
        }
        request.unset().forEach(entry::remove);
        entry.putAll(request.set());
        entry.put(descriptor.keyMember(), JsonNode.string(request.key()));
        if (entry.size() > 1) {
            records.add(position < 0 ? records.size() : Math.min(position, records.size()), JsonNode.object(entry));
        }
        refusedMembers.removeAll(entry.keySet());
        refusedMembers.removeAll(request.unset());
        return new Changed(Set.of(), refusedMembers);
    }

    private static void join(CatalogueDescriptor descriptor, Map<String, JsonNode> entry, JsonNode stored,
            boolean joined) {
        if (descriptor.refuseDuplicateKeys()) {
            entry.clear();
            entry.putAll(stored.members());
        } else if (descriptor.mergeMode() == MergeMode.PATCH || !joined) {
            stored.members().forEach(entry::putIfAbsent);
        }
    }

    /** The indexes of the entries of the level's file that the load refused one by one. */
    private static Set<Integer> refusedEntries(List<CatalogueFinding> refused, CatalogueLevel level) {
        var indexes = new TreeSet<Integer>();
        refused.stream().filter(finding -> finding.level() == level)
                .forEach(finding -> entryIndex(finding).ifPresent(indexes::add));
        return indexes;
    }

    /**
     * The index of the entry a finding points at; empty where it points at none. The pointer of a file that is refused
     * as a whole can lead into an entry too, so {@link #onTheFile(Catalogue, CatalogueFinding)} tells the two apart.
     */
    private static OptionalInt entryIndex(CatalogueFinding finding) {
        var prefix = "/" + CatalogueLoader.RECORDS_FIELD + "/";
        var pointer = finding.pointer();
        if (pointer == null || !pointer.startsWith(prefix)) {
            return OptionalInt.empty();
        }
        var end = pointer.indexOf('/', prefix.length());
        var index = pointer.substring(prefix.length(), end < 0 ? pointer.length() : end);
        return !index.isEmpty() && index.length() < 10 && index.chars().allMatch(Character::isDigit)
                ? OptionalInt.of(Integer.parseInt(index)) : OptionalInt.empty();
    }

    /** The findings on the level's file as a whole. */
    private static List<CatalogueFinding> onTheFile(Catalogue catalogue, CatalogueLevel level) {
        return catalogue.refused().stream()
                .filter(finding -> finding.level() == level && onTheFile(catalogue, finding)).toList();
    }

    /**
     * Whether a finding is on the file as a whole: it points at no entry, or the load refused the file, wherever in it
     * the JSON reader stopped.
     */
    private static boolean onTheFile(Catalogue catalogue, CatalogueFinding finding) {
        return entryIndex(finding).isEmpty() || catalogue.levelFile(finding.level())
                .filter(file -> file.state() == CatalogueLevelFile.State.REFUSED).isPresent();
    }

    /**
     * The findings of the candidate that the load before the change did not have. A finding on the entry the change
     * writes, or on the file as a whole, is always new: that it was refused before, for the same reason, admits
     * nothing that is refused again. A finding on another entry that was there before is not, also when that entry
     * names no key.
     */
    private static List<CatalogueFinding> newFindings(Request request, Catalogue before, Catalogue after) {
        var known = new ArrayList<>(before.refused().stream().map(CatalogueChange::identity).toList());
        var added = new ArrayList<CatalogueFinding>();
        for (var finding : after.refused()) {
            var written = finding.level() == request.level()
                    && (onTheFile(after, finding) || request.key().equals(finding.key()));
            if (!known.remove(identity(finding)) || written) {
                added.add(finding);
            }
        }
        return added;
    }

    /** What makes two findings the same one, whatever the index of their record in the file. */
    private static List<Object> identity(CatalogueFinding finding) {
        return Arrays.asList(finding.code(), finding.level(), finding.key(), finding.reason());
    }

    private static Optional<byte[]> sidecar(CatalogueRequest catalogue, JsonNode root, byte[] content) {
        if (!CatalogueLoader.containsSealed(root, catalogue.descriptor().sealedMembers())) {
            return Optional.empty();
        }
        var key = catalogue.integrityKey();
        if (key == null) {
            throw new IllegalStateException("A level file with a host-deciding member needs the integrity key");
        }
        return Optional.of(new EnrolmentSidecar(StoreDigest.of(content), CatalogueLoader.hmac(key, content)).write());
    }

    private static Optional<Result> invalid(String detail, Set<String> members) {
        return Optional.of(Refused.builder().reason(Refusal.INVALID_ARGUMENTS).detail(detail)
                .members(sorted(members)).findings(List.of()).rewritable(false).build());
    }

    private static List<String> sorted(Set<String> names) {
        return List.copyOf(new TreeSet<>(names));
    }

    private static Refused occupiedRefusal(Catalogue before, CatalogueRequest catalogue, CatalogueLevel level,
            Path file, Path occupied) {
        var findings = onTheFile(before, level);
        if (findings.isEmpty()) {
            var reason = CatalogueLoader.sidecar(file).equals(occupied)
                    ? "the path of the sidecar holds something other than a regular file"
                    : "the path of the level file holds something other than a regular file";
            findings = List.of(CatalogueFinding.builder()
                    .code(CatalogueFinding.Code.CATALOGUE_RECORD_INVALID)
                    .catalogue(before.name()).level(level).file(CatalogueLoader.fileName(catalogue, level))
                    .reason(reason).build());
        }
        return Refused.builder().reason(Refusal.FILE_REFUSED)
                .detail("%s in the directory of %s is no regular file, and no change replaces it".formatted(
                        occupied.getFileName(), CatalogueLoader.fileName(catalogue, level)))
                .members(List.of()).findings(findings).rewritable(false).build();
    }

    private static Stopped conflict(String detail, @Nullable Long currentRevision) {
        return new Stopped(Refused.builder().reason(Refusal.CONFLICT).detail(detail).members(List.of())
                .findings(List.of()).rewritable(false).currentRevision(currentRevision).build());
    }

    private static @Nullable Refused expectedOverrideConflict(Request request, Catalogue before) {
        if (request.expectedOverrides().isEmpty()) {
            return null;
        }
        var mismatched = new TreeSet<String>();
        for (var expected : request.expectedOverrides().entrySet()) {
            var value = expected.getValue() == null ? JsonNode.nullValue() : expected.getValue();
            if (!value.equals(lowerLevelValue(before, request.key(), expected.getKey()))) {
                mismatched.add(expected.getKey());
            }
        }
        if (mismatched.isEmpty()) {
            return null;
        }
        return Refused.builder().reason(Refusal.CONFLICT)
                .detail("the value of the level below changed since the operator saw it")
                .members(sorted(mismatched)).findings(List.of()).rewritable(false).build();
    }

    /** The effective value of the level below the project, or none ({@code null} value) when no level sets it. */
    private static JsonNode lowerLevelValue(Catalogue before, String key, String member) {
        var catalogueRecord = before.record(key).or(() -> before.switchedOff().stream()
                .filter(candidate -> candidate.key().equals(key)).findFirst());
        if (catalogueRecord.isEmpty()) {
            return JsonNode.nullValue();
        }
        var effective = catalogueRecord.get();
        if (effective.memberLevels().get(member) == CatalogueLevel.PROJECT) {
            return effective.overrides(member).orElse(JsonNode.nullValue());
        }
        if (!effective.members().containsKey(member)) {
            return effective.overrides(member).orElse(JsonNode.nullValue());
        }
        return effective.members().getOrDefault(member, JsonNode.nullValue());
    }
}
