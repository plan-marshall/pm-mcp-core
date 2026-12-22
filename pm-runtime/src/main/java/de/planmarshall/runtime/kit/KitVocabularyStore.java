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

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.kit.KitAxis;
import de.planmarshall.core.kit.KitVocabulary;
import de.planmarshall.core.kit.KitVocabularyRefusal;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.AtomicStoreFile;
import de.planmarshall.core.store.StoreRefusal;

/**
 * The operator's part of the label vocabulary, {@code kit/vocabulary.json} under {@code locks/kit.lock} (PM-SKILL-6).
 * A read merges it after the compiled vocabulary; a change is refused unless the merged vocabulary still keeps every
 * rule, so a label the release compiled is never shadowed. Every change names the revision the operator saw.
 *
 * @since 0.1
 */
public final class KitVocabularyStore {

    /** The name of the file in the kit directory. */
    public static final String FILE_NAME = "vocabulary.json";

    private final KitDocumentFile<KitVocabularyCodec.Document> file;
    private final KitVocabulary compiled;
    private final KitRegistryStore registry;

    /**
     * @param storeFile   the vocabulary's file with the key of the kit's lock
     * @param lockManager the lock manager of the runtime
     * @param compiled    the release's vocabulary
     * @param registry    the registry whose items carry the labels
     * @throws IllegalArgumentException if another lock guards the file
     */
    public KitVocabularyStore(AtomicStoreFile storeFile, LockManager lockManager, KitVocabulary compiled,
            KitRegistryStore registry) {
        this.file = new KitDocumentFile<>(storeFile, lockManager,
                new KitDocumentFile.Format<>(KitVocabularyCodec::read, KitVocabularyCodec::write,
                        KitVocabularyCodec.Document::revision), KitVocabularyCodec.Document.empty());
        this.compiled = Objects.requireNonNull(compiled, "compiled");
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    /**
     * @param base the base directory of the runtime
     * @return the vocabulary's file with the key of the kit's lock
     */
    public static AtomicStoreFile file(Path base) {
        return KitDocumentFile.file(base, FILE_NAME);
    }

    /**
     * Reads the operator's entries without a lock and merges them after the compiled vocabulary.
     *
     * @return the vocabulary; the compiled one at revision 0 if there is no document
     * @throws StoreRefusal         if the document is unreadable, in another format version or holds a broken entry
     * @throws KitVocabularyRefusal if the operator's technologies form a parent cycle
     * @throws UncheckedIOException if the document exists and cannot be read
     */
    public KitVocabularyView read() {
        return KitVocabularyView.merge(compiled, file.read());
    }

    /**
     * Adds a technology, or changes one of the operator's that is hidden or that no item carries.
     *
     * @param technology the technology
     * @param revision   the revision the operator saw
     * @return the vocabulary as it was written
     * @throws KitVocabularyRefusal if a compiled label has the name, or the technology breaks a vocabulary rule
     * @throws KitStoreRefusal      {@code technology_in_use} if it would change under an item that carries it
     * @throws SettingsConflict     if the document holds another revision
     */
    public KitVocabularyView putTechnology(OperatorTechnology technology, long revision) {
        Objects.requireNonNull(technology, "technology");
        return change(revision, technology.name(), document -> {
            requireNotCompiled(technology.name());
            var present = document.technologies().get(technology.name());
            if (present != null && !present.equals(technology) && takesEffect(document, technology.name())) {
                requireUnused(technology.name());
            }
            var technologies = new HashMap<>(document.technologies());
            technologies.put(technology.name(), technology);
            return next(document, technologies, document.aliases());
        });
    }

    /**
     * Removes a technology of the operator.
     *
     * @param name     the technology
     * @param revision the revision the operator saw
     * @return the vocabulary as it was written
     * @throws KitStoreRefusal      {@code label_unknown} if the operator added no such technology,
     *                              {@code technology_in_use} if it takes effect and an item carries it
     * @throws KitVocabularyRefusal if another technology or an alias still names it
     * @throws SettingsConflict     if the document holds another revision
     */
    public KitVocabularyView removeTechnology(String name, long revision) {
        Objects.requireNonNull(name, "name");
        return change(revision, name, document -> {
            var technologies = new HashMap<>(document.technologies());
            if (technologies.remove(name) == null) {
                throw unknown(name);
            }
            if (takesEffect(document, name)) {
                requireUnused(name);
            }
            return next(document, technologies, document.aliases());
        });
    }

    /**
     * Adds an alias of a label, or points one of the operator's at another label.
     *
     * @param alias    the alias
     * @param label    the label it stands for
     * @param revision the revision the operator saw
     * @return the vocabulary as it was written
     * @throws KitRefusal           if a name is outside the label grammar
     * @throws KitVocabularyRefusal if the alias is a label or an alias of the release, or its label is unknown
     * @throws SettingsConflict     if the document holds another revision
     */
    public KitVocabularyView putAlias(String alias, String label, long revision) {
        OperatorTechnology.requireLabel(Objects.requireNonNull(alias, "alias"));
        OperatorTechnology.requireLabel(Objects.requireNonNull(label, "label"));
        return change(revision, alias, document -> {
            if (compiled.isLabel(alias)) {
                throw KitVocabularyRefusal.of(KitVocabularyRefusal.Reason.ALIAS_IS_A_LABEL,
                        "the release compiles '%s'".formatted(alias));
            }
            var aliases = new HashMap<>(document.aliases());
            aliases.put(alias, label);
            return next(document, document.technologies(), aliases);
        });
    }

    /**
     * Removes an alias of the operator.
     *
     * @param alias    the alias
     * @param revision the revision the operator saw
     * @return the vocabulary as it was written
     * @throws KitStoreRefusal  {@code label_unknown} if the operator added no such alias
     * @throws SettingsConflict if the document holds another revision
     */
    public KitVocabularyView removeAlias(String alias, long revision) {
        Objects.requireNonNull(alias, "alias");
        return change(revision, alias, document -> {
            var aliases = new HashMap<>(document.aliases());
            if (aliases.remove(alias) == null) {
                throw unknown(alias);
            }
            return next(document, document.technologies(), aliases);
        });
    }

    /**
     * Writes the changed document only after it merged with the compiled vocabulary. An entry a release already hid does
     * not stand in the way of another change; the changed entry itself must merge.
     */
    private KitVocabularyView change(long revision, String name, UnaryOperator<KitVocabularyCodec.Document> change) {
        return KitVocabularyView.merge(compiled, file.change(revision, document -> {
            var others = new HashSet<>(KitVocabularyView.merge(compiled, document).hidden());
            others.remove(name);
            var changed = change.apply(document);
            KitVocabularyView.mergeWithout(compiled, changed, others);
            return changed;
        }));
    }

    private boolean takesEffect(KitVocabularyCodec.Document document, String name) {
        return !KitVocabularyView.merge(compiled, document).hidden().contains(name);
    }

    private static KitVocabularyCodec.Document next(KitVocabularyCodec.Document document,
            Map<String, OperatorTechnology> technologies, Map<String, String> aliases) {
        return new KitVocabularyCodec.Document(technologies, aliases, document.revision() + 1);
    }

    private void requireNotCompiled(String name) {
        if (compiled.aliases().containsKey(name)) {
            throw KitVocabularyRefusal.of(KitVocabularyRefusal.Reason.ALIAS_IS_A_LABEL,
                    "the release compiles '%s' as an alias".formatted(name));
        }
        compiled.axisOf(name).ifPresent(axis -> {
            throw KitVocabularyRefusal.of(axis == KitAxis.TECHNOLOGY
                            ? KitVocabularyRefusal.Reason.OPERATOR_TECHNOLOGY_SHADOWS_COMPILED
                            : KitVocabularyRefusal.Reason.LABEL_ON_TWO_AXES,
                    "the release compiles '%s' on the axis '%s'".formatted(name, axis.wire()));
        });
    }

    private void requireUnused(String technology) {
        var items = registry.read().registered().values().stream()
                .filter(item -> item.labels().technologies().contains(technology)).map(KitItemRecord::id).toList();
        if (!items.isEmpty()) {
            throw KitStoreRefusal.of(KitStoreRefusal.Reason.TECHNOLOGY_IN_USE,
                    "'%s' is a label of %s".formatted(technology, String.join(", ", items)));
        }
    }

    private static KitStoreRefusal unknown(String name) {
        return KitStoreRefusal.of(KitStoreRefusal.Reason.LABEL_UNKNOWN,
                "the operator added no '%s'".formatted(name));
    }
}
