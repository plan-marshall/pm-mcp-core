/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.generators;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import java.time.Instant;

import de.planmarshall.core.store.GrantRecord;
import de.planmarshall.core.store.GrantRecord.Access;
import de.planmarshall.core.store.GrantRecord.OrgTarget;
import de.planmarshall.core.store.GrantRecord.ProjectTarget;
import de.planmarshall.core.store.GrantRecord.RepoTarget;
import de.planmarshall.core.store.GrantRecord.Target;
import de.planmarshall.core.store.WaiverRecord.Channel;
import de.planmarshall.core.store.WaiverRecord.Operator;

/**
 * Generates a valid {@link GrantRecord} of a generated target shape: another project with a generated access, or an
 * organisation or a repository, with or without a host, granted for reading. The shape methods give one target of a
 * named shape, and {@link #grant(Target, Access)} a record for a target the test chose.
 *
 * @since 0.1
 */
public final class GrantRecordGenerator implements TypedGenerator<GrantRecord> {

    @Override
    public GrantRecord next() {
        return switch (Generators.integers(0, 3).next()) {
            case 0 -> grant(project(), Generators.enumValues(Access.class).next());
            case 1 -> grant(org(), Access.READ);
            case 2 -> grant(repo(), Access.READ);
            default -> grant(repoOnAnotherForge(), Access.READ);
        };
    }

    /**
     * @param target the target of the grant
     * @param access the access of the grant
     * @return a grant of that target and access with a generated reason, operator and instant
     */
    public static GrantRecord grant(Target target, Access access) {
        var web = Generators.booleans().next();
        var device = web ? "dev-%012x".formatted(Generators.longs(0, 0xffff_ffff_ffffL).next()) : null;
        return GrantRecord.builder().target(target).access(access)
                .reason(new PunctuatedTextGenerator(1, 80).next())
                .operator(new Operator(web ? Channel.WEB : Channel.CLI, device, word()))
                .at(Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next(),
                        Generators.integers(0, 999_999_999).next()))
                .build();
    }

    /** @return a project target with a generated project id */
    public static ProjectTarget project() {
        return new ProjectTarget("project-" + word());
    }

    /** @return an organisation target with a generated name */
    public static OrgTarget org() {
        return new OrgTarget("org-" + word());
    }

    /** @return a repository target at the project's provider, with a generated owner and name */
    public static RepoTarget repo() {
        return new RepoTarget(word() + "/" + word(), null);
    }

    /** @return a repository target on a forge named by a generated host */
    public static RepoTarget repoOnAnotherForge() {
        return new RepoTarget(word() + "/" + word(), word() + ".forge.example");
    }

    private static String word() {
        return new WordGenerator(3, 12).next();
    }

    @Override
    public Class<GrantRecord> getType() {
        return GrantRecord.class;
    }
}
