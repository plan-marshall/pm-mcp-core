/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.enrolment;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.List;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.EnrolmentStore;
import de.planmarshall.runtime.credentials.FileSecretStore;
import de.planmarshall.runtime.lock.FileLockManager;

/**
 * The one home of the enrolment composition of the runtime tests (ADR 025 F8, ADR 034): the enrolment store over a base
 * directory, its integrity key file beside it, the lock manager over the caller's audit sink, the enrolment check and
 * the operator writes. The fixtures that used to compose it separately — {@code JobEnrolmentFixture} of the job
 * pipeline and {@code EnrolmentFixture} of the recovery tests — both hold one, and keep their own size: the job fixture
 * adds the project tree, the recovery fixture its switching audit sink.
 * <p>
 * The key material comes from a {@link SecureRandom}, as in production; it is no test data. The directory names below
 * the base are the ones the runtime prescribes and stay contract literals.
 */
public final class EnrolmentWiring {

    /** The user name the key file is bound to. */
    public static final String USER = System.getProperty("user.name");

    /** The store over the base directory. */
    public final EnrolmentStore store;

    /** The integrity key over the key file below the base. */
    public final EnrolmentKey key;

    /** The lock manager over the caller's audit sink. */
    public final FileLockManager locks;

    /** The enrolment check over the store and the key. */
    public final EnrolmentCheck check;

    /** The operator writes over the store and the key. */
    public final Enrolments enrolments;

    /**
     * Composes the wiring over a base directory.
     *
     * @param base the base directory of the runtime; its {@code enrolments/} and {@code state/} are created
     * @param sink the audit sink the lock manager and the check append to
     * @throws IOException if the base's directories cannot be created
     */
    public EnrolmentWiring(Path base, AuditSink sink) throws IOException {
        Files.createDirectories(base.resolve(EnrolmentStore.DIRECTORY_NAME));
        // Contract literals: the directory names the runtime prescribes below the base
        var state = Files.createDirectories(base.resolve("state"));
        store = new EnrolmentStore(base);
        key = new EnrolmentKey(new FileSecretStore(base.resolve("credentials")), state, USER, new SecureRandom());
        locks = new FileLockManager(sink);
        check = new EnrolmentCheck(store, key, new EnrolmentFileCheck(USER), sink, cause -> {
        });
        enrolments = new Enrolments(store, key, new EnrolmentFileCheck(USER), locks, projectId -> List.of(), sink);
    }
}
