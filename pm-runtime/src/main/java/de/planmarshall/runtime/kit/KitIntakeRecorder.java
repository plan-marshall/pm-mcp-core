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
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.Objects;
import java.util.Optional;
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
 * it, and the credential is stored after it, so no credential exists without its entry. A step that fails after the
 * commit takes the commit back.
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

    /** The operator confirmed an item whose suspicious verdict was neither accepted nor rejected. */
    static final String SCREENING_UNRESOLVED = "screening_unresolved";

    /** The confirmation failed after the registry was written, and the entry could not be taken back. */
    static final String TAKE_BACK_FAILED = "take_back_failed";

    /** The directory of the intake area that holds the item's files, by its name marked as not yet screened. */
    static final String UNSCREENED = "unscreened";

    private static final String SKILLS = "skills";
    private static final String STAGED = ".intake-";
    private static final String REPLACED = ".replaced-";
    private static final Pattern INTAKE_ID = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$");

    private final KitIntakePorts ports;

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
        if (intake.update() == null && (registry.isShipped(id) || registry.registered().containsKey(id))) {
            return Optional.of(KitLabelling.refusal(KitStoreRefusal.Reason.NAME_TAKEN.wire(),
                    "another item has the name '%s'".formatted(id)));
        }
        var replaces = confirmation.replaces();
        if (replaces != null && registry.shipped().stream().noneMatch(shipped -> shipped.id().equals(replaces)
                && Objects.equals(shipped.item().provides(), confirmation.provides()))) {
            return Optional.of(KitLabelling.refusal(KitStoreRefusal.Reason.REPLACEMENT_INVALID.wire(),
                    "'%s' is no shipped item that provides the same".formatted(replaces)));
        }
        return KitLabelling.providesConflict(item(intake, confirmation).item(), replaces, registry);
    }

    /** The registry is the commit; what fails after it takes the entry back and never throws. */
    private KitIntakeStep commit(KitIntakeCase intake, KitConfirmation confirmation, Staged staged) {
        var item = item(intake, confirmation);
        var previous = intake.update() == null ? null : intake.update().recorded();
        var written = previous == null ? ports.registry().add(item, confirmation.registryRevision())
                : ports.registry().update(item, confirmation.registryRevision());
        KitRegistry registry;
        try {
            staged.moveIntoPlace();
            registry = confirmation.replaces() == null ? written
                    : ports.registry().replace(confirmation.replaces(), item.id(), written.revision());
            var secret = intake.request().credential();
            if (secret != null && item.ownedCredentialKey().isPresent()) {
                ports.secrets().put(CredentialAccount.global(item.ownedCredentialKey().get()), secret);
            }
            // Whatever fails after the commit takes it back. cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException | RuntimeException failure) {
            return takenBack(intake, item, previous, staged, failure);
        }
        staged.finish();
        tidy(area(ports.base(), intake.intakeId()));
        return new KitIntakeStep.Recorded(item, registry);
    }

    private KitIntakeStep takenBack(KitIntakeCase intake, KitItemRecord item, @Nullable KitItemRecord previous,
            Staged staged, Exception failure) {
        try {
            var revision = ports.registry().read().revision();
            if (previous == null) {
                ports.registry().remove(item.id(), revision);
            } else {
                ports.registry().update(previous, revision);
            }
            staged.restore();
            // A take-back that fails for any reason is reported. cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException _) {
            return refused(intake, TAKE_BACK_FAILED,
                    "the confirmation failed and the entry could not be taken back; remove the item");
        }
        return switch (failure) {
            case SecretStoreException e ->
                refused(intake, e.reason().code(), "the server's credential could not be stored");
            case SettingsConflict _ ->
                refused(intake, REVISION_CONFLICT, "the registry was changed meanwhile");
            case KitStoreRefusal e -> refused(intake, e.reason().wire(), e.getMessage());
            default -> refused(intake, SKILL_DIRECTORY_UNWRITABLE, failure.getClass().getSimpleName());
        };
    }

    private KitItemRecord item(KitIntakeCase intake, KitConfirmation confirmation) {
        var request = intake.request();
        return KitItemRecord.builder().id(request.itemId()).kind(request.kind()).origin(request.origin())
                .source(intake.source()).recordedAt(ports.clock().instant()).licence(request.licence())
                .digests(intake.digests()).verdicts(intake.verdicts()).labels(confirmation.labels())
                .provides(confirmation.provides()).refines(confirmation.refines())
                .reference(confirmation.reference()).status(KitStatus.active()).server(server(intake)).build();
    }

    /**
     * A server that is added again keeps its timeouts, and stays authenticated where the request states no new
     * credential: the stored one is still its own.
     */
    private static @Nullable KitServer server(KitIntakeCase intake) {
        if (intake.request().kind() != KitItemKind.SERVER) {
            return null;
        }
        var recorded = intake.updateValue().map(update -> update.recorded().server()).orElse(null);
        var stated = intake.request().credential() != null;
        return recorded == null ? new KitServer(stated, null, null, intake.tools())
                : new KitServer(stated || recorded.authenticated(), recorded.connectTimeoutSeconds(),
                recorded.readTimeoutSeconds(), intake.tools());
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
