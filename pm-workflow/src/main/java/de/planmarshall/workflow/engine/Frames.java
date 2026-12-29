/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;


import de.planmarshall.workflow.ast.CallFrame;

/**
 * The call stack of one advance and, per frame, the result record the primitives of its sub-workflow returned in this
 * advance. A frame the advance found on the stack starts with an empty record: the facts of an earlier advance are not
 * kept.
 *
 * @since 0.1
 */
final class Frames {

    private CallStack stack;
    private final Deque<Map<String, Object>> results = new ArrayDeque<>();

    /** @param stack the call stack the advance starts from */
    Frames(CallStack stack) {
        this.stack = Objects.requireNonNull(stack, "stack");
        for (var index = 0; index < stack.depth(); index++) {
            results.push(new LinkedHashMap<>());
        }
    }

    /** @return the call stack as the advance has changed it so far */
    CallStack stack() {
        return stack;
    }

    /** @param frame the frame of a call, pushed with an empty result record */
    void push(CallFrame frame) {
        stack = stack.push(frame);
        results.push(new LinkedHashMap<>());
    }

    /**
     * Pops exactly one frame.
     *
     * @return the popped frame and the result record of its sub-workflow
     * @throws IllegalStateException if the stack is empty
     */
    Returned pop() {
        var popped = stack.pop();
        var result = results.pop();
        stack = popped.remaining();
        return new Returned(popped.frame(), result);
    }

    /** Unwinds every frame at once and drops every result record. */
    void unwind() {
        stack = CallStack.empty();
        results.clear();
    }

    /** @param facts the facts a primitive returned, kept in the result record of the top frame, if there is one */
    void merge(Map<String, Object> facts) {
        if (!results.isEmpty()) {
            results.peek().putAll(facts);
        }
    }

    /** @return the result records, top frame first */
    Iterator<Map<String, Object>> results() {
        return results.iterator();
    }

    /**
     * One frame popped with its result record.
     *
     * @param frame  the popped frame
     * @param result the facts the primitives of its sub-workflow returned in this advance
     */
    record Returned(CallFrame frame, Map<String, Object> result) {
    }
}
