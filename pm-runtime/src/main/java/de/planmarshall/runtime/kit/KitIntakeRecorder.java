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
import lombok.Builder;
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

    /** The directory of the intake area that holds the item's files, by its name marked as not yet screened. */
    static final String UNSCREENED = "unscreened";

    private static final String SKILLS = "skills";

    private final KitIntakePorts ports;

    KitIntakeRecorder(KitIntakePorts ports) {
        this.ports = Objects.requireNonNull(ports, "ports");
    }

    /** @return the intake area of an intake */
    static Path area(Path base, String intakeId) {
        return base.resolve("kit").resolve("intake").resolve(intakeId);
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
    KitIntakeStep record(KitIntakeCase intake, KitConfirmation confirmation) {
        try {
            return checked(intake, confirmation).map(refusal -> refused(intake, refusal))
                    .orElseGet(() -> write(intake, confirmation));
        } catch (SettingsConflict _) {
            return refused(intake, REVISION_CONFLICT, "the registry or the vocabulary was changed meanwhile");
        } catch (KitStoreRefusal refusal) {
            return refused(intake, refusal.reason().wire(), refusal.getMessage());
        } catch (KitVocabularyRefusal refusal) {
            return refused(intake, refusal.reason().wire(), refusal.getMessage());
        } catch (KitRefusal refusal) {
            return refused(intake, refusal.reason().wire(), refusal.getMessage());
        }
    }

    /** The checks before anything is written, and the accepted technology, which the labels may name. */
    private Optional<ConfirmationRefusal> checked(KitIntakeCase intake, KitConfirmation confirmation) {
        var technology = confirmation.technology();
        var before = ground();
        var refusal = KitLabelling.labels(confirmation.labels(), before, technology)
                .or(() -> conflicts(intake, confirmation, before.registry()));
        if (refusal.isPresent() || technology == null) {
            return refusal;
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

    private KitIntakeStep write(KitIntakeCase intake, KitConfirmation confirmation) {
        var item = item(intake, confirmation);
        var staged = stage(intake);
        if (staged.refusal() != null) {
            return refused(intake, staged.refusal());
        }
        var previous = intake.update() == null ? null : intake.update().recorded();
        KitRegistry registry;
        try {
            registry = previous == null ? ports.registry().add(item, confirmation.registryRevision())
                    : ports.registry().update(item, confirmation.registryRevision());
        } catch (SettingsConflict | KitStoreRefusal | KitRefusal refusal) {
            staged.discard();
            throw refusal;
        }
        try {
            staged.moveIntoPlace();
            if (confirmation.replaces() != null) {
                registry = ports.registry().replace(confirmation.replaces(), item.id(), registry.revision());
            }
            var secret = intake.request().credential();
            if (secret != null && item.ownedCredentialKey().isPresent()) {
                ports.secrets().put(CredentialAccount.global(item.ownedCredentialKey().get()), secret);
            }
        } catch (IOException e) {
            takeBack(item, previous, registry, staged);
            return refused(intake, SKILL_DIRECTORY_UNWRITABLE, e.getClass().getSimpleName());
        } catch (SecretStoreException e) {
            takeBack(item, previous, registry, staged);
            return refused(intake, e.reason().code(), "the server's credential could not be stored");
        } catch (SettingsConflict | KitStoreRefusal refusal) {
            takeBack(item, previous, registry, staged);
            throw refusal;
        }
        staged.finish();
        delete(area(ports.base(), intake.intakeId()));
        return new KitIntakeStep.Recorded(item, registry);
    }

    private void takeBack(KitItemRecord item, @Nullable KitItemRecord previous, KitRegistry registry, Staged staged) {
        if (previous == null) {
            ports.registry().remove(item.id(), registry.revision());
        } else {
            ports.registry().update(previous, registry.revision());
        }
        staged.restore();
    }

    private KitItemRecord item(KitIntakeCase intake, KitConfirmation confirmation) {
        var request = intake.request();
        var server = request.kind() == KitItemKind.SERVER
                ? new KitServer(request.credential() != null, null, null, intake.tools()) : null;
        return KitItemRecord.builder().id(request.itemId()).kind(request.kind()).origin(request.origin())
                .source(intake.source()).recordedAt(ports.clock().instant()).licence(request.licence())
                .digests(intake.digests()).verdicts(intake.verdicts()).labels(confirmation.labels())
                .provides(confirmation.provides()).refines(confirmation.refines())
                .reference(confirmation.reference()).status(KitStatus.active()).server(server).build();
    }

    /** Copies the screened files of a skill beside the skill directory; a server has no file. */
    private Staged stage(KitIntakeCase intake) {
        var target = skillDirectory(ports.base(), intake.request().itemId());
        if (intake.request().kind() != KitItemKind.SKILL) {
            return new Staged(null, target, null, null);
        }
        var source = area(ports.base(), intake.intakeId()).resolve(UNSCREENED);
        var staging = target.resolveSibling(".intake-" + intake.intakeId());
        try {
            delete(staging);
            Files.createDirectories(staging);
            for (var file : intake.digests().entrySet()) {
                var bytes = Files.readAllBytes(source.resolve(file.getKey()));
                if (!KitVerdictCache.digest(bytes).equals(file.getValue())) {
                    delete(staging);
                    return new Staged(null, target, null, KitLabelling.refusal(CONTENT_CHANGED,
                            "'%s' is not the file that was screened".formatted(file.getKey())));
                }
                Files.write(staging.resolve(file.getKey()), bytes);
            }
            return new Staged(staging, target, target.resolveSibling(".replaced-" + intake.intakeId()), null);
        } catch (IOException | UncheckedIOException e) {
            return new Staged(null, target, null,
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
     * The files of a skill on their way into the machine skill directory.
     *
     * @param staging  the staged copy, or {@code null} for a server
     * @param target   the skill's directory
     * @param replaced where the files of the recorded pin are kept until the write is through
     * @param refusal  why nothing was staged, or {@code null}
     */
    @Builder
    private record Staged(@Nullable Path staging, Path target, @Nullable Path replaced,
    @Nullable ConfirmationRefusal refusal) {

        void discard() {
            if (staging != null) {
                delete(staging);
            }
        }

        void moveIntoPlace() throws IOException {
            if (staging == null || replaced == null) {
                return;
            }
            if (Files.exists(target)) {
                Files.move(target, replaced, StandardCopyOption.ATOMIC_MOVE);
            }
            Files.move(staging, target, StandardCopyOption.ATOMIC_MOVE);
        }

        void restore() {
            discard();
            if (replaced != null && Files.exists(replaced)) {
                delete(target);
                try {
                    Files.move(replaced, target, StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException e) {
                    throw new UncheckedIOException("The recorded files could not be restored", e);
                }
            } else if (staging != null) {
                delete(target);
            }
        }

        void finish() {
            if (replaced != null) {
                delete(replaced);
            }
        }
    }
}
