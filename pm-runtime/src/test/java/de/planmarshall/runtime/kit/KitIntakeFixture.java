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
import static de.planmarshall.runtime.kit.KitItemFixtures.word;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArgument;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.kit.ItemLabels;
import de.planmarshall.core.kit.KitVocabulary;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.runtime.credentials.CredentialAccount;
import de.planmarshall.runtime.credentials.SecretStore;
import de.planmarshall.runtime.credentials.SecretStoreException;
import de.planmarshall.runtime.kit.KitIntakePorts.Labeller;
import de.planmarshall.runtime.kit.KitIntakePorts.Screener;
import de.planmarshall.runtime.kit.KitIntakePorts.SkillRules;
import de.planmarshall.runtime.kit.KitIntakePorts.Subject;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * The stores and the mocked ports of an intake scenario: a registry and a vocabulary below a temporary base, a machine
 * with the ecosystem {@code java}, and every port of {@link KitIntakePorts} as an EasyMock mock that refuses a call no
 * scenario primed.
 */
final class KitIntakeFixture {

    /** A name of the compiled vocabulary, the one ecosystem the fixture's machine has. */
    static final String MACHINE_ECOSYSTEM = "java";

    final Path base;
    final List<ShippedItem> shipped = new ArrayList<>();
    /** The projects the registry store is told use an item; a removal is refused while it names one. */
    final List<KitItemUser> inUse = new ArrayList<>();
    /** What the credential store holds before the intake. */
    final Map<CredentialAccount, String> storedCredentials = new HashMap<>();
    /** Whether the next write of a store fails before it writes, once: the store's lock cannot be opened. */
    boolean nextStoreWriteFails;
    /** The writes that still succeed before the one that fails. */
    int storeWritesBeforeTheFailure;
    /** Another writer's change run once just before the next store write takes its lock; {@code null} for none. */
    @Nullable
    Runnable beforeStoreWrite;
    /** What another writer does right after a credential was deleted, once. */
    @Nullable
    Runnable afterCredentialDelete;
    /** What happens to the stores between the start of the failing write and its failure. */
    Runnable beforeStoreWriteFails = () -> {
    };
    /** Whether reading the credential store fails as locked. */
    boolean credentialStoreLocked;
    /** The accounts whose credential the driver deleted. */
    final List<CredentialAccount> deletedCredentials = new ArrayList<>();
    final KitRegistryStore registry;
    final KitVocabularyStore vocabulary;
    final KitItemUsers users = createMock(KitItemUsers.class);
    final KitIntakePorts.GitFetch git = createMock(KitIntakePorts.GitFetch.class);
    final KitIntakePorts.ArchiveUnpacker unpacker = createMock(KitIntakePorts.ArchiveUnpacker.class);
    final SkillRules rules = createMock(SkillRules.class);
    final KitIntakePorts.ServerConnector connector = createMock(KitIntakePorts.ServerConnector.class);
    final Screener screener = createMock(Screener.class);
    final Labeller labeller = createMock(Labeller.class);
    final SecretStore secrets = createMock(SecretStore.class);
    final KitVerdictCache verdicts = new KitVerdictCache();
    final Clock clock = Clock.fixed(KitItemFixtures.instant(), ZoneOffset.UTC);
    final String intakeId = id("in");
    final List<Subject> screened = new ArrayList<>();
    final List<KitLabelSchema> schemas = new ArrayList<>();
    final String description = word();
    final List<String> authorLabels = List.of(word(), word());
    SourceCredential credentials = SourceCredential.none();
    ArchiveFetcher archives = new ArchiveFetcher(SourceCredential.none());
    ReleaseLookup releases = new ReleaseLookup(SourceCredential.none());

    KitIntakeFixture(Path base) {
        this.base = base;
        var fileLocks = new FileLockManager(_ -> {
        });
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andAnswer(() -> {
            if (nextStoreWriteFails && storeWritesBeforeTheFailure-- <= 0) {
                nextStoreWriteFails = false;
                beforeStoreWriteFails.run();
                throw new UncheckedIOException(new IOException(word()));
            }
            var otherWriter = beforeStoreWrite;
            if (otherWriter != null) {
                beforeStoreWrite = null;
                otherWriter.run();
            }
            return fileLocks.openTransaction();
        }).anyTimes();
        replay(locks);
        KitItemUsers noUsers = createMock(KitItemUsers.class);
        expect(noUsers.usersOf(anyString())).andAnswer(() -> List.copyOf(inUse)).anyTimes();
        replay(noUsers);
        registry = new KitRegistryStore(KitRegistryStore.file(base), locks, () -> List.copyOf(shipped), noUsers);
        expect(secrets.get(anyObject())).andAnswer(() -> {
            if (credentialStoreLocked) {
                throw new SecretStoreException(SecretStoreException.Reason.LOCKED, word());
            }
            return Optional.ofNullable(storedCredentials.get(getCurrentArgument(0)));
        }).anyTimes();
        expect(secrets.delete(anyObject())).andAnswer(() -> {
            deletedCredentials.add(getCurrentArgument(0));
            var held = storedCredentials.remove(getCurrentArgument(0)) != null;
            var otherWriter = afterCredentialDelete;
            afterCredentialDelete = null;
            if (otherWriter != null) {
                otherWriter.run();
            }
            return held;
        }).anyTimes();
        vocabulary = new KitVocabularyStore(KitVocabularyStore.file(base), locks, KitVocabulary.seed(), registry);
    }

    /** The rule checker finds nothing and reads the fixture's description and author labels. */
    KitIntakeFixture rulesAccept() {
        expect(rules.check(anyString(), anyObject()))
                .andReturn(new SkillRules.Reading(List.of(), description, authorLabels)).anyTimes();
        return this;
    }

    /** The screener answers with the given function; every subject it was asked about is kept. */
    KitIntakeFixture screenerAnswers(Function<Subject, Screener.Answer> answer) {
        expect(screener.screen(anyObject())).andAnswer(() -> {
            Subject subject = getCurrentArgument(0);
            screened.add(subject);
            return answer.apply(subject);
        }).anyTimes();
        return this;
    }

    /** The screener stub of the PM-WATCH-TOOL-31 guard: {@code clean} for everything it is asked about. */
    KitIntakeFixture screenerClean() {
        return screenerAnswers(KitIntakeFixture::allClean);
    }

    static Screener.Answer allClean(Subject subject) {
        var parts = new LinkedHashMap<String, Screener.Verdict>();
        subject.parts().keySet()
                .forEach(part -> parts.put(part, new Screener.Verdict(IntakeVerdict.CLEAN, List.of())));
        return new Screener.Answer.Verdicts(parts);
    }

    /** The labeller proposes the given labels; every schema it was given is kept. */
    KitIntakeFixture labellerProposes(KitLabelProposal proposal) {
        expect(labeller.propose(anyObject(), anyObject())).andAnswer(() -> {
            schemas.add(getCurrentArgument(1));
            return Optional.of(proposal);
        }).anyTimes();
        return this;
    }

    /** The labeller proposes nothing, so the operator labels the item alone; every schema it was given is kept. */
    KitIntakeFixture labellerSilent() {
        expect(labeller.propose(anyObject(), anyObject())).andAnswer(() -> {
            schemas.add(getCurrentArgument(1));
            return Optional.empty();
        }).anyTimes();
        return this;
    }

    /** Ends the priming and builds the driver. */
    KitIntake start() {
        replay(users, git, unpacker, rules, connector, screener, labeller, secrets);
        return new KitIntake(ports());
    }

    /** Checks that every primed call of a port with a fixed count was made. */
    void verifyPorts() {
        verify(users, git, unpacker, connector, secrets);
    }

    KitIntakePorts ports() {
        return KitIntakePorts.builder().base(base).registry(registry).vocabulary(vocabulary).users(users)
                .ecosystems(() -> Set.of(MACHINE_ECOSYSTEM)).archives(archives)
                .limits(new ArchiveFetcher.Source.Limits(1 << 20, Duration.ofSeconds(20)))
                .credentials(credentials).releases(releases).git(git).unpacker(unpacker).rules(rules)
                .toolBounds(new KitIntakePorts.ToolBounds(256, 2048)).connector(connector).screener(screener)
                .labeller(labeller).verdicts(verdicts).secrets(secrets).clock(clock).intakeIds(() -> intakeId)
                .build();
    }

    /** @return a valid proposal of the labeller: labels of the compiled vocabulary on the machine's ecosystem */
    static KitLabelProposal proposal() {
        return KitLabelProposal.builder().labels(KitItemFixtures.QUARKUS_LABELS).provides("standards:" + word())
                .refines(null).contradictions(List.of()).reference(false).technology(null).overlaps(Set.of())
                .build();
    }

    /** @return the confirmation of the labels as given, at the revisions the stores hold now */
    KitConfirmation confirmation(ItemLabels labels, String provides) {
        return KitConfirmation.builder().labels(labels).provides(provides).refines(null).reference(false)
                .technology(null).replaces(null).registryRevision(registry.read().revision())
                .vocabularyRevision(vocabulary.read().revision()).build();
    }

    /** @return a request to add a skill from a directory, pinned by its content */
    static KitIntakeRequest directoryRequest(String itemId, Path directory) {
        return KitIntakeRequest.builder().itemId(itemId).kind(KitItemKind.SKILL).origin(KitOrigin.MACHINE)
                .sourceKind(KitSourceKind.DIRECTORY).location(directory.toString()).build();
    }

    /** @return the files of a skill with prose that level 1 accepts: a {@code SKILL.md} and one supporting file */
    static Map<String, String> skillFiles() {
        var files = new LinkedHashMap<String, String>();
        files.put(KitDigests.SKILL_FILE, "# " + word() + "\n\n" + word() + " " + word() + "\n");
        files.put(word() + ".md", "# " + word() + "\n\n" + word() + "\n");
        return files;
    }

    /** Writes the files of a skill into a directory and returns it. */
    static Path write(Path directory, Map<String, String> files) {
        try {
            Files.createDirectories(directory);
            for (var file : files.entrySet()) {
                Files.writeString(directory.resolve(file.getKey()), file.getValue(), UTF_8);
            }
            return directory;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    Path area() {
        return base.resolve("kit").resolve("intake").resolve(intakeId);
    }

    Path skillDirectory(String itemId) {
        return base.resolve("skills").resolve(itemId);
    }

    /** A refused or rejected intake wrote nothing: no item, no skill directory, no intake area. */
    void assertNothingWritten(String itemId) {
        assertAll(
                () -> assertFalse(registry.read().registered().containsKey(itemId),
                        "the registry must not hold the item"),
                () -> assertFalse(Files.exists(skillDirectory(itemId)), "no skill directory may be written"),
                () -> assertFalse(Files.exists(area()), "the intake area must be deleted"));
    }

    /** An intake that waits for the operator wrote into its area only. */
    void assertOnlyTheAreaWritten(String itemId) {
        assertAll(
                () -> assertFalse(registry.read().registered().containsKey(itemId),
                        "the registry must not hold the item"),
                () -> assertFalse(Files.exists(skillDirectory(itemId)), "no skill directory may be written"),
                () -> assertTrue(Files.isDirectory(area().resolve("unscreened")),
                        "the files lie unscreened in the area"));
    }
}
