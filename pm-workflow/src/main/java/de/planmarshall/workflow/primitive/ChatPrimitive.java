/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import java.util.Locale;
import java.util.Objects;

import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.spi.PrimitiveOutcome;

/**
 * The shared shape of the chat primitives: a fixed id, parameter record and outcome enum, and no awaited event. The
 * chat states read and write only state present in their call, so every chat primitive awaits nothing.
 *
 * @param <P> the parameter record
 * @param <R> the closed outcome enum
 * @since 0.1
 */
public abstract class ChatPrimitive<P extends Record, R extends Enum<R> & PrimitiveOutcome>
        implements Primitive<P, R> {

    private final String id;
    private final Class<P> parameterType;
    private final Class<R> outcomeType;

    /**
     * @param id            the primitive id
     * @param parameterType the parameter record class
     * @param outcomeType   the outcome enum class
     */
    protected ChatPrimitive(String id, Class<P> parameterType, Class<R> outcomeType) {
        this.id = Objects.requireNonNull(id, "id");
        this.parameterType = Objects.requireNonNull(parameterType, "parameterType");
        this.outcomeType = Objects.requireNonNull(outcomeType, "outcomeType");
    }

    @Override
    public final String id() {
        return id;
    }

    @Override
    public final Class<P> parameterType() {
        return parameterType;
    }

    @Override
    public final Class<R> outcomeType() {
        return outcomeType;
    }

    @Override
    public final AwaitedEvent awaitedEvent() {
        return AwaitedEvent.NONE;
    }

    /**
     * A chat outcome whose wire name is its constant name in lower case.
     *
     * @since 0.1
     */
    public interface Outcome extends PrimitiveOutcome {

        /** @return the constant name, implemented by every enum */
        String name();

        @Override
        default String wireName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
