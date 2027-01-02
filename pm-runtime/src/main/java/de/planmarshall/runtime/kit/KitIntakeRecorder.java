/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.kit.KitVocabularyRefusal;
import de.planmarshall.runtime.credentials.CredentialAccount;
import de.planmarshall.runtime.credentials.SecretStoreException;
import de.planmarshall.runtime.kit.KitIntakeStep.ConfirmationRefusal;

/**
 * The one writer of a confirmed intake (PM-SKILL-6): it checks the confirmation against the vocabulary and the registry
 * as they stand at that moment, then writes the item with the status {@code active}, a skill's files into the machine
 * skill directory and a server's credential into the credential store, and deletes the intake area.
 * <p>
 * The registry is the commit: a skill's files are staged beside the skill directory before it and moved into place after
 * it, and the credential is stored after it, so no credential exists without its entry. A credential that was stated for
 * another destination is deleted before the commit, so no entry names a destination the stored credential is not for. A
 * step that fails takes back what this confirmation wrote, and nothing another writer wrote since; each step of the
 * take-back runs although another one failed, and the refusal names what was not taken back. One recorder confirms one
 * intake at a time, so the composition holds one driver per base.
 *
 * @since 0.1
 */
final class KitIntakeRecorder {

    /** The registry or the vocabulary holds another revision than the operator saw. */
    static final String REVISION_CONFLICT = "revision_conflict";

    /** A file of the intake area is no longer the one that was screened. */
    static final String CONTENT_CHANGED = "content_changed";

    /** The machine skill directory could not be written. */
    static final String SKILL_DIRECTORY_UNWRITABLE = "skill_directory_unwritable";

    /** The registry could not be written, and nothing of the confirmation was. */
    static final String REGISTRY_UNWRITABLE = "registry_unwritable";

    /** The operator confirmed an item whose suspicious verdict was neither accepted nor rejected. */
    static final String SCREENING_UNRESOLVED = "screening_unresolved";

    /** The confirmation failed, and a part of what it wrote could not be taken back; the detail names the parts. */
    static final String TAKE_BACK_FAILED = "take_back_failed";

    /** The directory of the intake area that holds the item's files, by its name marked as not yet screened. */
    static final String UNSCREENED = "unscreened";

    private static final String SKILLS = "skills";
    private static final String STAGED = ".intake-";
    private static final String REPLACED = ".replaced-";
    private static final Pattern INTAKE_ID = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$");
    private static final Set<Path> CONFIRMING = ConcurrentHashMap.newKeySet();
    private static final Object MARKER_GUARD = new Object();

    private final KitIntakePorts ports;
    private final ReentrantLock confirming = new ReentrantLock();

    KitIntakeRecorder(KitIntakePorts ports) {
        this.ports = Objects.requireNonNull(ports, "ports");
    }

    /**
     * @return the intake area of an intake
     * @throws IllegalArgumentException if the id is no single path segment of letters, digits, {@code _} and {@code -}
     */
    static Path area(Path base, String intakeId) {
        return base.resolve("kit").resolve("intake").resolve(requireIntakeId(intakeId));
    }

    /**
     * @param intakeId the id of an intake, which names its area and the staged copy of its files
     * @return the id
     * @throws IllegalArgumentException if the id is no single path segment of letters, digits, {@code _} and {@code -}
     */
    static String requireIntakeId(String intakeId) {
        if (!INTAKE_ID.matcher(Objects.requireNonNull(intakeId, "intakeId")).matches()) {
            throw new IllegalArgumentException("An intake id is one path segment of at most 64 characters");
        }
        return intakeId;
    }

    /** Deletes a directory where it can: a leftover of an ended intake is served by nothing. */
    static void tidy(Path directory) {
        try {
            delete(directory);
        } catch (UncheckedIOException _) {
            // The leftover lies in the intake area or beside the skill directory, where nothing reads it.
        }
    }

    /** @return the directory of a registered skill's files */
    static Path skillDirectory(Path base, String itemId) {
        return base.resolve(SKILLS).resolve(itemId);
    }

    /**
     * @param base   the base directory of the runtime
     * @param itemId the item
     * @return the marker a confirmation writes before its registry write and clears after moving the files
     */
    static Path inProgressMarker(Path base, String itemId) {
        return base.resolve("kit").resolve("intake-in-progress").resolve(itemId);
    }

    /**
     * @param base   the base directory of the runtime
     * @param itemId the item
     * @return whether a live confirmation is between its registry write and its file move for the item; the
     *         confirmation holds an exclusive lock on the marker, so a marker whose process ended (a crash) or whose
     *         lock was released is no live confirmation
     */
    static boolean intakeInProgress(Path base, String itemId) {
        synchronized (MARKER_GUARD) {
            var marker = inProgressMarker(base, itemId);
            if (!Files.exists(marker, LinkOption.NOFOLLOW_LINKS)) {
                return false;
            }
            var key = marker.toAbsolutePath().normalize();
            if (CONFIRMING.contains(key)) {
                return true;
            }
            FileChannel channel = null;
            try {
                var lines = Files.readAllLines(marker);
                if (lines.size() < 3) {
                    return false;
                }
                var pid = Long.parseLong(lines.getFirst().strip());
                var intakeId = lines.get(2).strip();
                if (!Files.isDirectory(area(base, intakeId))) {
                    return false;
                }
                if (pid == ProcessHandle.current().pid()) {
                    return CONFIRMING.contains(key);
                }
                channel = FileChannel.open(marker, StandardOpenOption.READ, StandardOpenOption.WRITE);
                try {
                    var shared = channel.tryLock(0L, Long.MAX_VALUE, true);
                    if (shared == null) {
                        return true;
                    }
                    shared.close();
                    return false;
                } catch (OverlappingFileLockException _) {
                    return true;
                }
            } catch (IOException | NoSuchElementException | IllegalArgumentException _) {
                return false;
            } finally {
                closeQuietly(null, channel);
            }
        }
    }

    /** Releases a marker lock and closes its channel; a failure leaves the confirmation's outcome as it is. */
    private static void closeQuietly(@Nullable FileLock lock, @Nullable FileChannel channel) {
        try {
            if (lock != null) {
                lock.release();
            }
            if (channel != null) {
                channel.close();
            }
        } catch (IOException _) {
            // The marker is left without a lock and is stale on the next read; the confirmation's outcome is unchanged.
        }
    }

    /**
     * Deletes a directory with everything in it.
     *
     * @param directory the directory; one that does not exist is left alone
     * @throws UncheckedIOException if a file cannot be deleted
     */
    static void delete(Path directory) {
        if (!Files.exists(directory)) {
            return;
        }
        try (var paths = Files.walk(directory)) {
            for (var path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The directory could not be deleted: " + directory.getFileName(), e);
        }
    }

    /**
     * @param intake       the intake the operator confirms
     * @param confirmation the labels as edited, and the revisions the operator saw
     * @return {@link KitIntakeStep.Recorded}, or the open wait with the refusal of this confirmation
     */
    KitIntakeStep confirmed(KitIntakeCase intake, KitConfirmation confirmation) {
        // One confirmation at a time: the revision orders the registry writes, not the moves of the files after them.
        confirming.lock();
        try {
            return decided(intake, confirmation);
        } finally {
            confirming.unlock();
        }
    }

    private KitIntakeStep decided(KitIntakeCase intake, KitConfirmation confirmation) {
        if (intake.screening().suspicious() && intake.acceptedReason() == null) {
            return refused(intake, SCREENING_UNRESOLVED, "a suspicious item is accepted with a reason, or rejected");
        }
        try {
            return checked(intake, confirmation).map(refusal -> refused(intake, refusal))
                    .orElseGet(() -> staged(intake, confirmation));
        } catch (SettingsConflict _) {
            return refused(intake, REVISION_CONFLICT, "the registry or the vocabulary was changed meanwhile");
        } catch (KitStoreRefusal | KitVocabularyRefusal | KitRefusal refusal) {
            return refused(intake, wire(refusal), refusal.getMessage());
        }
    }

    /** The checks that only read: the labels, with the technology they may name, the name and the job. */
    private Optional<ConfirmationRefusal> checked(KitIntakeCase intake, KitConfirmation confirmation) {
        var ground = ground();
        return KitLabelling.labels(confirmation.labels(), ground, confirmation.technology())
                .or(() -> conflicts(intake, confirmation, ground.registry()));
    }

    /** Stages the screened files, then writes the accepted technology and the item. */
    private KitIntakeStep staged(KitIntakeCase intake, KitConfirmation confirmation) {
        var staged = stage(intake);
        if (staged.refusal != null) {
            return refused(intake, staged.refusal);
        }
        try {
            var refusal = accepted(confirmation);
            if (refusal.isPresent()) {
                return refused(intake, refusal.get());
            }
            return commit(intake, confirmation, staged);
        } finally {
            // After a commit the staged copy is in place or was put back, so this removes only an unused one.
            staged.discard();
        }
    }

    /**
     * Writes the technology the operator accepted. It is the operator's own decision and stays if the item is refused
     * after it.
     */
    private Optional<ConfirmationRefusal> accepted(KitConfirmation confirmation) {
        var technology = confirmation.technology();
        if (technology == null) {
            return Optional.empty();
        }
        ports.vocabulary().putTechnology(technology, confirmation.vocabularyRevision());
        // The store checks its revision only, so the labels are held against the vocabulary as it stands now.
        return KitLabelling.labels(confirmation.labels(), ground(), null);
    }

    private KitLabelling.Ground ground() {
        return KitLabelling.Ground.of(ports.vocabulary().read().vocabulary(), ports.ecosystems().get(),
                ports.registry().read());
    }

    private Optional<ConfirmationRefusal> conflicts(KitIntakeCase intake, KitConfirmation confirmation,
            KitRegistry registry) {
        var id = intake.request().itemId();
        if (intake.recorded() == null && (registry.isShipped(id) || registry.registered().containsKey(id))) {
            return Optional.of(KitLabelling.refusal(KitStoreRefusal.Reason.NAME_TAKEN.wire(),
                    "another item has the name '%s'".formatted(id)));
        }
        var replaces = confirmation.replaces();
        if (replaces != null && registry.shipped().stream().noneMatch(shipped -> shipped.id().equals(replaces)
                && Objects.equals(shipped.item().provides(), confirmation.provides()))) {
            return Optional.of(KitLabelling.refusal(KitStoreRefusal.Reason.REPLACEMENT_INVALID.wire(),
                    "'%s' is no shipped item that provides the same".formatted(replaces)));
        }
        return KitLabelling.providesConflict(item(intake, confirmation, registry.registered().get(id)).item(), replaces,
                registry);
    }

    /**
     * The registry is the commit; what fails with it or after it takes this confirmation's writes back. The entry a
     * take-back restores is the one the registry holds now, not the one of the start of the intake: another writer may
     * have changed it since.
     */
    private KitIntakeStep commit(KitIntakeCase intake, KitConfirmation confirmation, Staged staged) {
        var marker = inProgressMarker(ports.base(), intake.request().itemId());
        var key = marker.toAbsolutePath().normalize();
        var stagedMarker = marker.resolveSibling(marker.getFileName() + STAGED + intake.intakeId());
        FileChannel markerChannel = null;
        FileLock markerLock = null;
        synchronized (MARKER_GUARD) {
            try {
                Files.createDirectories(marker.getParent());
                var started = ProcessHandle.current().info().startInstant().map(Object::toString).orElse("-");
                Files.writeString(stagedMarker, ProcessHandle.current().pid() + "\n" + started + "\n" + intake.intakeId());
                Files.move(stagedMarker, marker, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                CONFIRMING.add(key);
                markerChannel = FileChannel.open(marker, StandardOpenOption.READ, StandardOpenOption.WRITE);
                markerLock = markerChannel.lock();
            } catch (IOException e) {
                closeQuietly(markerLock, markerChannel);
                CONFIRMING.remove(key);
                tidy(stagedMarker);
                tidy(marker);
                return refused(intake, REGISTRY_UNWRITABLE, e.getClass().getSimpleName());
            }
        }
        try {
            return commitWithMarker(intake, confirmation, staged);
        } finally {
            synchronized (MARKER_GUARD) {
                closeQuietly(markerLock, markerChannel);
                CONFIRMING.remove(key);
            }
            tidy(marker);
        }
    }

    private KitIntakeStep commitWithMarker(KitIntakeCase intake, KitConfirmation confirmation, Staged staged) {
        var found = ports.registry().read();
        var previous = found.registered().get(intake.request().itemId());
        var item = item(intake, confirmation, previous);
        var replaces = confirmation.replaces();
        var undo = new Undo(item, previous, replaces,
                replaces == null ? null : found.document().shipped().get(replaces), confirmation.registryRevision());
        KitRegistry registry;
        try {
            foreignCredential(intake, undo, found.revision());
            undo.step = Step.REGISTRY;
            var written = intake.recorded() == null ? ports.registry().add(item, undo.seen)
                    : ports.registry().update(item, undo.seen);
            undo.written = written.revision();
            undo.step = Step.FILES;
            staged.moveIntoPlace();
            undo.step = Step.REGISTRY;
            registry = replaces == null ? written
                    : ports.registry().replace(replaces, item.id(), written.revision());
            undo.written = registry.revision();
            undo.step = Step.CREDENTIAL;
            statedCredential(intake, undo);
            // Whatever fails after the commit takes it back. cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException | RuntimeException failure) {
            return takenBack(intake, undo, staged, failure);
        }
        staged.finish();
        tidy(area(ports.base(), intake.intakeId()));
        return new KitIntakeStep.Recorded(item, registry);
    }

    /**
     * Reads what the credential store holds, for the take-back, and deletes the credential of a server that is recorded
     * at another destination. Both come before the registry write: a store that cannot be read refuses with nothing
     * written, and a crash after the write leaves no credential under an entry that names another destination. Where the
     * registry has moved on, the write is refused and nothing is deleted for it.
     *
     * @param found the revision of the registry as it was found
     */
    private void foreignCredential(KitIntakeCase intake, Undo undo, long found) {
        var foreign = undo.previous != null && authenticated(undo.previous)
                && !sameDestination(undo.previous, undo.item.source());
        var key = undo.item.ownedCredentialKey();
        if (key.isEmpty() || !foreign && intake.request().credential() == null) {
            return;
        }
        var account = CredentialAccount.global(key.get());
        undo.secretBefore = ports.secrets().get(account).orElse(null);
        undo.account = account;
        if (foreign && found == undo.seen) {
            undo.credentialTouched = true;
            ports.secrets().delete(account);
        }
    }

    /** Stores the credential the request states, after the entry it belongs to. */
    private void statedCredential(KitIntakeCase intake, Undo undo) {
        var secret = intake.request().credential();
        if (secret != null && undo.account != null) {
            undo.credentialTouched = true;
            ports.secrets().put(undo.account, secret);
        }
    }

    private static boolean authenticated(KitItemRecord item) {
        return item.server() != null && item.server().authenticated();
    }

    /** Runs every step of the take-back, and names in the refusal those that did not succeed. */
    private KitIntakeStep takenBack(KitIntakeCase intake, Undo undo, Staged staged, Exception failure) {
        var left = new ArrayList<String>();
        var standing = registryTakenBack(undo, failure, left);
        if (!filesTakenBack(undo, staged, standing)) {
            left.add("the files");
        }
        if (!credentialTakenBack(undo, standing)) {
            left.add("the credential");
        }
        if (!left.isEmpty()) {
            return refused(intake, TAKE_BACK_FAILED,
                    "the confirmation failed, and not taken back: " + String.join(", ", left));
        }
        return switch (failure) {
            case SecretStoreException e ->
                refused(intake, e.reason().code(), "the server's credential could not be stored");
            case SettingsConflict _ ->
                refused(intake, REVISION_CONFLICT, "the registry was changed meanwhile");
            case KitStoreRefusal _, KitVocabularyRefusal _, KitRefusal _ ->
                refused(intake, wire((RuntimeException) failure), failure.getMessage());
            default -> refused(intake, undo.step.reason, failure.getClass().getSimpleName());
        };
    }

    /**
     * Undoes the registry writes of this confirmation and of no other. The registry's revision is the token of
     * ownership: every step names the revision this confirmation wrote last, so the store refuses it once another
     * writer wrote, also an equal entry. The override of the replaced shipped item comes first, because the recorded
     * entry need not fit the shipped item the new one replaces.
     *
     * @param left receives the names of what was not taken back
     * @return the entry that stands now
     */
    private Standing registryTakenBack(Undo undo, Exception failure, List<String> left) {
        if (undo.written == Undo.NOT_WRITTEN) {
            if (undo.step != Step.REGISTRY || !outcomeUnknown(undo, failure)) {
                return attempted(ports.registry()::read).map(now -> standing(undo, now))
                        .orElseGet(() -> new Standing(undo.previous, true));
            }
            left.add("the entry (it is not known whether it was written)");
            return new Standing(standing(undo, attempted(ports.registry()::read).orElse(null)).entry(), false);
        }
        attempted(() -> restoreOverride(undo));
        attempted(() -> revertEntry(undo));
        var now = attempted(ports.registry()::read);
        if (undo.replaces != null && !now.map(registry -> Objects.equals(undo.overrideBefore,
                registry.document().shipped().get(undo.replaces))).orElse(false)) {
            left.add("the state of the shipped item '%s'".formatted(undo.replaces));
        }
        var standing = standing(undo, now.orElse(null));
        if (!standing.back()) {
            left.add("the entry");
        }
        return standing;
    }

    /**
     * @param now the registry as it stands, or {@code null} while it cannot be read: the confirmed entry then counts as
     *            the one that stands
     */
    private static Standing standing(Undo undo, @Nullable KitRegistry now) {
        var entry = now == null ? undo.item : now.registered().get(undo.item.id());
        return new Standing(entry, Objects.equals(entry, undo.previous));
    }

    /**
     * Whether a registry write that threw may have replaced the document all the same. A conflict of the revision and a
     * refusal are raised before anything is written. Any other failure comes before or after the replacement, and the
     * store does not say which: only a registry that is still at the revision the operator saw was certainly not
     * written. At any other revision this confirmation, an equal one or another writer after it may have written, and
     * nothing is undone on a guess.
     */
    private boolean outcomeUnknown(Undo undo, Exception failure) {
        return !(failure instanceof SettingsConflict) && !(failure instanceof KitStoreRefusal)
                && attempted(ports.registry()::read).filter(now -> now.revision() == undo.seen).isEmpty();
    }

    private KitRegistry revertEntry(Undo undo) {
        var reverted = undo.previous == null ? ports.registry().remove(undo.item.id(), undo.written).registry()
                : ports.registry().restoreEntry(undo.previous, undo.written);
        undo.written = reverted.revision();
        return reverted;
    }

    /** Gives a shipped item the state it had before this confirmation replaced it. */
    private KitRegistry restoreOverride(Undo undo) {
        var registry = ports.registry().read();
        var shippedId = undo.replaces;
        var before = undo.overrideBefore;
        if (shippedId == null || Objects.equals(registry.document().shipped().get(shippedId), before)) {
            return registry;
        }
        KitRegistry restored;
        if (before == null) {
            restored = ports.registry().restore(shippedId, undo.written);
        } else {
            restored = ports.registry().restoreOverride(before, undo.written);
        }
        undo.written = restored.revision();
        return restored;
    }

    /** Puts the recorded files back, unless the entry that stands is the one the new files belong to. */
    private static boolean filesTakenBack(Undo undo, Staged staged, Standing standing) {
        if (!standing.back() && staged.movedIn && standing.entry() != null
                && standing.entry().digests().equals(undo.item.digests())) {
            staged.finish();
            return false;
        }
        return attempted(() -> {
            staged.restore();
            return true;
        }).isPresent();
    }

    private static boolean isOfTheOldDestination(@Nullable KitItemRecord previous, KitItemRecord entry) {
        return previous != null && authenticated(entry) && sameDestination(previous, entry.source());
    }

    /**
     * Gives the credential store what it held before, unless the entry that stands names another destination than the
     * one that credential was stated for. Where another writer removed the entry, no credential is left without one.
     */
    private boolean credentialTakenBack(Undo undo, Standing standing) {
        var account = undo.account;
        if (account == null || !undo.credentialTouched) {
            return true;
        }
        var entry = standing.entry();
        if (!standing.back() && entry != null && !isOfTheOldDestination(undo.previous, entry)) {
            return false;
        }
        var before = standing.back() || entry != null ? undo.secretBefore : null;
        return attempted(() -> {
            if (before == null) {
                ports.secrets().delete(account);
            } else {
                ports.secrets().put(account, before);
            }
            return true;
        }).isPresent();
    }

    /** Runs one step of the take-back; a step that fails for any reason stops no other one and is reported. */
    private static <T> Optional<T> attempted(Supplier<T> step) {
        try {
            return Optional.of(step.get());
            // A fault of any kind is an answer here. cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException _) {
            return Optional.empty();
        }
    }

    /**
     * @param previous the entry the registry holds, or {@code null}; it gives what the request does not state: a
     *                 licence, and of a server at the same destination its timeouts and its stored credential
     */
    private KitItemRecord item(KitIntakeCase intake, KitConfirmation confirmation, @Nullable KitItemRecord previous) {
        var request = intake.request();
        var licence = request.licence() == null && previous != null ? previous.licence() : request.licence();
        var sendsConfirmed = request.kind() == KitItemKind.SERVER && intake.source().kind() == KitSourceKind.REMOTE
                ? intake.digests().get(KitDigests.TOOL_LIST)
                : null;
        return KitItemRecord.builder().id(request.itemId()).kind(request.kind()).origin(request.origin())
                .source(intake.source()).recordedAt(ports.clock().instant()).licence(licence)
                .sendsConfirmed(sendsConfirmed).digests(intake.digests()).verdicts(intake.verdicts())
                .labels(confirmation.labels())
                .provides(confirmation.provides()).refines(confirmation.refines())
                .reference(confirmation.reference()).status(KitStatus.active()).server(server(intake, previous))
                .build();
    }

    /**
     * A server that is added again keeps its timeouts, and stays authenticated where the request states no new
     * credential: the stored one is still its own.
     */
    private static @Nullable KitServer server(KitIntakeCase intake, @Nullable KitItemRecord previous) {
        if (intake.request().kind() != KitItemKind.SERVER) {
            return null;
        }
        var recorded = previous != null && sameDestination(previous, intake.source()) ? previous.server() : null;
        var stated = intake.request().credential() != null;
        return recorded == null ? new KitServer(stated, null, null, intake.tools())
                : new KitServer(stated || recorded.authenticated(), recorded.connectTimeoutSeconds(),
                recorded.readTimeoutSeconds(), intake.tools());
    }

    /**
     * A credential belongs to the destination it was stated for: a server at another address is no longer the one the
     * stored credential was granted to.
     */
    static boolean sameDestination(KitItemRecord recorded, KitSource source) {
        return recorded.source().kind() == source.kind() && recorded.source().location().equals(source.location());
    }

    /** Copies the screened files of a skill beside the skill directory; a server has no file. */
    private Staged stage(KitIntakeCase intake) {
        var target = skillDirectory(ports.base(), intake.request().itemId());
        if (intake.request().kind() != KitItemKind.SKILL) {
            return new Staged(null, target, null);
        }
        var source = area(ports.base(), intake.intakeId()).resolve(UNSCREENED);
        var staging = target.resolveSibling(STAGED + intake.intakeId());
        try {
            delete(staging);
            Files.createDirectories(staging);
            for (var file : intake.digests().entrySet()) {
                var bytes = Files.readAllBytes(source.resolve(file.getKey()));
                if (!KitVerdictCache.digest(bytes).equals(file.getValue())) {
                    tidy(staging);
                    return new Staged(null, target, KitLabelling.refusal(CONTENT_CHANGED,
                            "'%s' is not the file that was screened".formatted(file.getKey())));
                }
                Files.write(staging.resolve(file.getKey()), bytes);
            }
            return new Staged(staging, target, null);
        } catch (IOException | UncheckedIOException e) {
            tidy(staging);
            return new Staged(null, target,
                    KitLabelling.refusal(SKILL_DIRECTORY_UNWRITABLE, e.getClass().getSimpleName()));
        }
    }

    private static KitIntakeStep refused(KitIntakeCase intake, String reason, String detail) {
        return refused(intake, KitLabelling.refusal(reason, detail));
    }

    private static KitIntakeStep refused(KitIntakeCase intake, ConfirmationRefusal refusal) {
        return new KitIntakeStep.Proposed(intake, refusal);
    }

    /**
     * The entry that stands after the take-back.
     *
     * @param entry the entry, or {@code null} for none
     * @param back  whether it is the one the commit found
     */
    private record Standing(@Nullable KitItemRecord entry, boolean back) {
    }

    /** The store a confirmation is writing, with the reason that reports a failure of it. */
    private enum Step {
        CREDENTIAL(SecretStoreException.Reason.FAILED.code()),
        REGISTRY(REGISTRY_UNWRITABLE),
        FILES(SKILL_DIRECTORY_UNWRITABLE);

        private final String reason;

        Step(String reason) {
            this.reason = reason;
        }
    }

    /** What a confirmation wrote and what was there before, for the take-back. */
    private static final class Undo {

        /** No registry write of this confirmation has returned. */
        private static final long NOT_WRITTEN = -1;

        private final KitItemRecord item;
        private final @Nullable KitItemRecord previous;
        private final @Nullable String replaces;
        private final @Nullable ShippedOverride overrideBefore;
        private final long seen;
        private Step step = Step.CREDENTIAL;
        private long written = NOT_WRITTEN;
        private boolean credentialTouched;
        private @Nullable CredentialAccount account;
        private @Nullable String secretBefore;

        /**
         * @param seen the revision of the registry the operator saw, which the commit is written against
         */
        Undo(KitItemRecord item, @Nullable KitItemRecord previous, @Nullable String replaces,
                @Nullable ShippedOverride overrideBefore, long seen) {
            this.item = item;
            this.previous = previous;
            this.replaces = replaces;
            this.overrideBefore = overrideBefore;
            this.seen = seen;
        }
    }

    /** The files of a skill on their way into the machine skill directory, and how far they got. */
    private static final class Staged {

        private final @Nullable Path staging;
        private final Path target;
        private final Path replaced;
        private final @Nullable ConfirmationRefusal refusal;
        private boolean movedAway;
        private boolean movedIn;

        /**
         * @param staging the staged copy, or {@code null} for a server and for a refusal
         * @param target  the skill's directory
         * @param refusal why nothing was staged, or {@code null}
         */
        Staged(@Nullable Path staging, Path target, @Nullable ConfirmationRefusal refusal) {
            this.staging = staging;
            this.target = target;
            this.replaced = staging == null ? target
                    : staging.resolveSibling(staging.getFileName().toString().replace(STAGED, REPLACED));
            this.refusal = refusal;
        }

        void discard() {
            if (staging != null) {
                tidy(staging);
            }
        }

        void moveIntoPlace() throws IOException {
            if (staging == null) {
                return;
            }
            if (Files.exists(target)) {
                Files.move(target, replaced, StandardCopyOption.ATOMIC_MOVE);
                movedAway = true;
            }
            Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE);
            movedIn = true;
        }

        /** Puts back what {@link #moveIntoPlace()} moved, and nothing else. */
        void restore() {
            if (movedIn) {
                delete(target);
            }
            if (movedAway) {
                try {
                    Files.move(replaced, target, StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException e) {
                    throw new UncheckedIOException("The recorded files could not be restored", e);
                }
            }
            discard();
        }

        void finish() {
            if (movedAway) {
                tidy(replaced);
            }
        }
    }

    /** The reason code of a refusal of the registry, the vocabulary or an item; anything else is thrown on. */
    private static String wire(RuntimeException refusal) {
        return switch (refusal) {
            case KitStoreRefusal store -> store.reason().wire();
            case KitVocabularyRefusal vocabulary -> vocabulary.reason().wire();
            case KitRefusal item -> item.reason().wire();
            default -> throw refusal;
        };
    }
}
