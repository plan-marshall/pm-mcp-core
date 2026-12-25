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

import de.planmarshall.core.queue.QueueTaskRecord.Scope;
import de.planmarshall.core.queue.QueueTaskRecord.ScopeType;

/**
 * Generates a valid {@link Scope} of a generated type: a plan or an epic with a generated id, the workspace or the
 * machine scope with none. {@link #scope(ScopeType)} gives a scope of a type the test chose.
 *
 * @since 0.1
 */
public final class QueueTaskScopeGenerator implements TypedGenerator<Scope> {

    @Override
    public Scope next() {
        return scope(Generators.enumValues(ScopeType.class).next());
    }

    /**
     * @param type the type of the scope
     * @return a valid scope of that type, with a generated id where the type is named
     */
    public static Scope scope(ScopeType type) {
        return new Scope(type, type.isNamed() ? type.wireName() + "-" + new WordGenerator(3, 12).next() : null);
    }

    @Override
    public Class<Scope> getType() {
        return Scope.class;
    }
}
