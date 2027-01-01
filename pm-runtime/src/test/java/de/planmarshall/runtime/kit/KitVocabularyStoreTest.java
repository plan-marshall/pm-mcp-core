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

import static de.planmarshall.runtime.kit.KitItemFixtures.id;
import static de.planmarshall.runtime.kit.KitItemFixtures.skill;
import static de.planmarshall.runtime.kit.KitItemFixtures.technology;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.domain.WhenPredicate;
import de.planmarshall.core.kit.ItemLabels;
import de.planmarshall.core.kit.KitAxis;
import de.planmarshall.core.kit.KitVocabulary;
import de.planmarshall.core.kit.KitVocabularyRefusal;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * The operator's part of the label vocabulary (PM-SKILL-6): merged after the compiled one in a fixed order, never in the
 * place of a compiled label, and unchanged while an item carries it. The compiled names and the refusal codes are
 * contracts; the operator's names are generated.
 */
@EnableGeneratorController
@DisplayName("Kit vocabulary store")
class KitVocabularyStoreTest {

    @TempDir
    Path base;

    private final KitVocabulary compiled = KitVocabulary.seed();
    private final FileLockManager locks = new FileLockManager(_ -> {
    });
    private KitRegistryStore registry;
    private KitVocabularyStore store;

    @BeforeEach
    void createStores() {
        KitItemUsers users = createNiceMock(KitItemUsers.class);
        replay(users);
        registry = new KitRegistryStore(KitRegistryStore.file(base), locks, List::of, users);
        store = store(compiled);
    }

    private KitVocabularyStore store(KitVocabulary release) {
        return new KitVocabularyStore(KitVocabularyStore.file(base), locks, release, registry);
    }

    private static KitVocabularyRefusal.Reason refused(Executable change) {
        return assertThrows(KitVocabularyRefusal.class, change, "the change should be refused").reason();
    }

    private byte[] document() throws Exception {
        return Files.readAllBytes(base.resolve("kit/vocabulary.json"));
    }

    @Test
    @DisplayName("a machine without a document has the compiled vocabulary at revision 0")
    void absent() {
        var view = store.read();

        assertAll(
                () -> assertEquals(0L, view.revision(), "no document reads as revision 0"),
                () -> assertEquals(compiled.technologies(), view.vocabulary().technologies(),
                        "the compiled technologies are all there is"),
                () -> assertEquals(base.resolve("locks/kit.lock"),
                        KitVocabularyStore.file(base).lockKey().lockFile(), "the store has the kit's lock"));
    }

    @Test
    @DisplayName("a technology and an alias are read back merged with the compiled vocabulary")
    void roundTrip() {
        var technology = technology(id("t"));
        store.putTechnology(technology, 0L);
        store.putAlias("adoc", "asciidoc", 1L);

        var view = store(compiled).read();

        var merged = view.vocabulary().technology(technology.name()).orElseThrow();
        assertAll(
                () -> assertEquals(2L, view.revision(), "each write bumps the revision by one"),
                () -> assertEquals(Map.of(technology.name(), technology), view.document().technologies(),
                        "the technology is read back"),
                () -> assertEquals("java", merged.ecosystem(), "the merged technology has its ecosystem"),
                () -> assertEquals(technology.concerns(), merged.concerns(), "the implied concerns are merged"),
                () -> assertEquals(technology.detectionRule(), merged.detectionRuleValue().orElseThrow().when(),
                        "the detection rule is merged"),
                () -> assertEquals(technology.fileGlobs(), merged.fileGlobs(), "the globs are merged"),
                () -> assertEquals(Optional.of("asciidoc"), view.vocabulary().canonical("adoc"),
                        "the alias resolves to its label"));
    }

    @Test
    @DisplayName("the merge order is the compiled technologies, then the operator's by name")
    void mergeOrder() {
        var names = List.of(id("c"), id("a"), id("b"));
        for (var index = 0; index < names.size(); index++) {
            store.putTechnology(technology(names.get(index)), index);
        }

        var expected = new ArrayList<>(compiled.technologies());
        expected.addAll(names.stream().sorted().toList());

        assertEquals(expected, List.copyOf(store.read().vocabulary().technologies()),
                "the order never depends on the order of adding");
    }

    @Test
    @DisplayName("a technology or an alias in the place of a compiled label is refused and nothing is written")
    void shadowing() {
        var shadowing = technology("quarkus");
        var onOtherAxis = technology("ui");

        assertAll(
                () -> assertEquals(KitVocabularyRefusal.Reason.OPERATOR_TECHNOLOGY_SHADOWS_COMPILED,
                        refused(() -> store.putTechnology(shadowing, 0L)), "a compiled technology stands"),
                () -> assertEquals(KitVocabularyRefusal.Reason.LABEL_ON_TWO_AXES,
                        refused(() -> store.putTechnology(onOtherAxis, 0L)), "a compiled concern stands"),
                () -> assertEquals(KitVocabularyRefusal.Reason.ALIAS_IS_A_LABEL,
                        refused(() -> store.putAlias("quarkus", "junit", 0L)), "a label never becomes an alias"),
                () -> assertEquals(KitVocabularyRefusal.Reason.ALIAS_TARGET_UNKNOWN,
                        refused(() -> store.putAlias("adoc", "no-such-label", 0L)), "an alias names a known label"),
                () -> assertTrue(Files.notExists(base.resolve("kit/vocabulary.json")), "no vocabulary file is written"));
    }

    @Test
    @DisplayName("an alias of the release is never pointed at another label")
    void compiledAlias() {
        var release = compiled.withOperatorTechnologies(List.of(), Map.of("adoc", "asciidoc"));

        assertEquals(KitVocabularyRefusal.Reason.ALIAS_IS_A_LABEL,
                refused(() -> store(release).putAlias("adoc", "markdown", 0L)), "the release's alias stands");
    }

    @Test
    @DisplayName("a label a later release compiles hides the operator's one, which is reported and can be removed")
    void laterRelease() {
        var name = id("t");
        var other = technology(id("u"));
        store.putTechnology(technology(name), 0L);
        store.putAlias("adoc", "asciidoc", 1L);
        var shipped = technology(name).technology();
        var release = compiled.withOperatorTechnologies(List.of(shipped), Map.of("adoc", "markdown"));
        // The release's own technologies count as compiled for the store, whichever way the fixture builds them.
        var upgraded = store(release);

        var view = upgraded.read();
        var changed = upgraded.putTechnology(other, 2L);

        assertAll(
                () -> assertEquals(Set.of(name, "adoc"), view.hidden(), "the hidden names are reported"),
                () -> assertEquals(shipped, view.vocabulary().technology(name).orElseThrow(),
                        "the release's technology stands"),
                () -> assertEquals(Optional.of("markdown"), view.vocabulary().canonical("adoc"),
                        "the release's alias stands"),
                () -> assertTrue(changed.vocabulary().isLabelOnAxis(other.name(), KitAxis.TECHNOLOGY),
                        "a hidden entry blocks no other change"),
                () -> assertEquals(Set.of("adoc"), upgraded.removeTechnology(name, 3L).hidden(),
                        "the hidden entry can be removed"));
    }

    @Test
    @DisplayName("an entry whose parent or label a later release compiles as something else is hidden and repairable")
    void laterReleaseBreaksReferences() {
        var parent = technology(id("p"));
        var child = technology(id("c")).toBuilder().parent(parent.name()).build();
        var grandchild = technology(id("g")).toBuilder().parent(child.name()).build();
        var label = technology(id("l"));
        store.putTechnology(parent, 0L);
        store.putTechnology(child, 1L);
        store.putTechnology(grandchild, 2L);
        store.putTechnology(label, 3L);
        store.putAlias("short-name", label.name(), 4L);
        var item = skill(id("i")).toBuilder()
                .labels(new ItemLabels("java", Set.of(child.name()), Set.of(), Set.of())).build();
        registry.add(item, 0L);
        var elsewhere = parent.toBuilder().ecosystem("python").parent("python").build().technology();
        var upgraded = store(compiled.withOperatorTechnologies(List.of(elsewhere), Map.of(label.name(), "junit")));

        var view = upgraded.read();
        var other = technology(id("o"));
        var unrelated = upgraded.putTechnology(other, 5L);
        var repaired = upgraded.putTechnology(child.toBuilder().parent("java").build(), 6L);

        assertAll(
                () -> assertEquals(Set.of(parent.name(), child.name(), grandchild.name(), label.name(), "short-name"),
                        view.hidden(), "every entry that lost its label is named"),
                () -> assertTrue(unrelated.vocabulary().isLabel(other.name()), "a hidden entry blocks no change"),
                () -> assertEquals(Set.of(parent.name(), label.name(), "short-name"), repaired.hidden(),
                        "a repaired parent brings its children back"),
                () -> assertEquals(KitVocabularyRefusal.Reason.PARENT_OUTSIDE_ECOSYSTEM,
                        refused(() -> upgraded.putTechnology(other.toBuilder().parent(parent.name()).build(), 7L)),
                        "a change never adds an entry to hide"),
                () -> assertEquals(Set.of(parent.name(), label.name()),
                        upgraded.removeAlias("short-name", 7L).hidden(), "a hidden alias can be removed"));
    }

    @Test
    @DisplayName("a hidden technology is removed although an item carries it")
    void hiddenTechnologyRemoved() {
        var technology = technology(id("t"));
        store.putTechnology(technology, 0L);
        registry.add(skill(id("i")).toBuilder()
                .labels(new ItemLabels("java", Set.of(technology.name()), Set.of(), Set.of())).build(), 0L);
        var upgraded = store(compiled.withOperatorTechnologies(List.of(technology.technology()), Map.of()));

        var left = upgraded.removeTechnology(technology.name(), 1L);

        assertAll(
                () -> assertEquals(Set.of(), left.hidden(), "the hidden entry is gone"),
                () -> assertTrue(left.vocabulary().isLabel(technology.name()), "the item's label is the release's"));
    }

    @Test
    @DisplayName("a technology an item carries is neither changed nor removed, naming the items")
    void technologyInUse() throws Exception {
        var technology = technology(id("t"));
        store.putTechnology(technology, 0L);
        var item = skill(id("i")).toBuilder()
                .labels(new ItemLabels("java", Set.of(technology.name()), Set.of(), Set.of())).build();
        registry.add(item, 0L);
        var before = document();
        var changed = technology.toBuilder().concerns(Set.of("api")).build();

        var change = assertThrows(KitStoreRefusal.class, () -> store.putTechnology(changed, 1L),
                "a carried technology should not change");
        var carried = technology.name();
        var removal = assertThrows(KitStoreRefusal.class, () -> store.removeTechnology(carried, 1L),
                "a carried technology should not be removed");

        assertAll(
                () -> assertEquals(KitStoreRefusal.Reason.TECHNOLOGY_IN_USE, change.reason(),
                        "the change names the reason"),
                () -> assertTrue(removal.getMessage().contains(item.id()), "the removal names the item"),
                () -> assertArrayEquals(before, document(), "the document stays as it is"));
    }

    @Test
    @DisplayName("an unused technology is changed and removed, one that others name is not")
    void removal() {
        var parent = technology(id("p"));
        var child = technology(id("c")).toBuilder().parent(parent.name()).build();
        store.putTechnology(parent, 0L);
        store.putTechnology(child, 1L);

        assertAll(
                () -> assertEquals(KitVocabularyRefusal.Reason.PARENT_OUTSIDE_ECOSYSTEM,
                        refused(() -> store.removeTechnology(parent.name(), 2L)), "a parent is still named"),
                () -> assertEquals(KitStoreRefusal.Reason.LABEL_UNKNOWN,
                        assertThrows(KitStoreRefusal.class, () -> store.removeTechnology("quarkus", 2L),
                                "a compiled technology is not removed").reason(), "the store has no such entry"),
                () -> assertEquals(KitStoreRefusal.Reason.LABEL_UNKNOWN,
                        assertThrows(KitStoreRefusal.class, () -> store.removeAlias("adoc", 2L),
                                "an unknown alias is not removed").reason(), "the store has no such alias"));

        store.putTechnology(child.toBuilder().parent("java").build(), 2L);
        var left = store.removeTechnology(parent.name(), 3L);
        assertEquals(Set.of(child.name()), left.document().technologies().keySet(), "only the child is left");
    }

    @Test
    @DisplayName("an alias is taken back, and a change against an older revision is refused with the current value")
    void aliasAndConflict() throws Exception {
        store.putAlias("adoc", "asciidoc", 0L);
        var before = document();

        var conflict = assertThrows(SettingsConflict.class, () -> store.putAlias("md", "markdown", 0L),
                "a stale write should be refused");

        assertAll(
                () -> assertEquals(1L, conflict.currentRevision(), "the conflict names the current revision"),
                () -> assertEquals(new KitVocabularyCodec.Document(Map.of(), Map.of("adoc", "asciidoc"), 1L),
                        conflict.currentValue().orElseThrow(), "the conflict carries the current value"),
                () -> assertArrayEquals(before, document(), "a refused write leaves the document"),
                () -> assertEquals(Map.of(), store.removeAlias("adoc", 1L).document().aliases(),
                        "the alias is taken back"));
    }

    @Test
    @DisplayName("a technology names a detection rule with a predicate, and names inside the label grammar")
    void technologyRules() {
        var valid = technology(id("t"));
        var matchesAll = valid.toBuilder().detectionRule(WhenPredicate.builder().build());
        var badName = valid.toBuilder().name("Not A Label");
        var blankGlob = valid.toBuilder().fileGlobs(List.of(" "));
        var blankPredicate = valid.toBuilder().detectionRule(WhenPredicate.builder().fileExists(" ").build());

        assertAll(
                () -> assertEquals(KitVocabularyRefusal.Reason.TECHNOLOGY_WITHOUT_DETECTION_RULE,
                        refused(matchesAll::build), "a rule that matches everything is none"),
                () -> assertThrows(KitRefusal.class, badName::build, "a name outside the grammar is refused"),
                () -> assertThrows(KitRefusal.class, blankGlob::build, "a blank glob is refused"),
                () -> assertThrows(KitRefusal.class, blankPredicate::build, "a blank predicate is refused"),
                () -> assertThrows(KitRefusal.class, () -> store.putAlias("Not A Label", "junit", 0L),
                        "an alias outside the grammar is refused"));
    }
}
