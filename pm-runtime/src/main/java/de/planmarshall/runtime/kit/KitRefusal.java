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

import java.io.Serial;

/**
 * The typed refusal of a value of the machine's kit stores (PM-SKILL-6): a source without its pin or its release URL
 * statement, an item whose members contradict each other, a vocabulary entry outside its grammar, or an import that
 * cannot be read. The message never repeats a source's address, because an address may carry a credential.
 *
 * @since 0.1
 */
public final class KitRefusal extends IllegalArgumentException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** The closed reason of a refusal. */
    public enum Reason {

        /** The source names no pin. */
        PIN_MISSING("pin_missing"),

        /** The source's pin has not the form of its kind. */
        PIN_INVALID("pin_invalid"),

        /** The archive or release asset states neither a release URL nor an explicit none. */
        RELEASE_URL_MISSING("release_url_missing"),

        /** The source's location, subpath or release URL has not the form of its kind. */
        SOURCE_INVALID("source_invalid"),

        /** A member of the item breaks its grammar or contradicts another member. */
        ITEM_INVALID("item_invalid"),

        /** A name or a glob of the operator's vocabulary breaks its grammar. */
        VOCABULARY_INVALID("vocabulary_invalid"),

        /** The imported document is malformed, or of a version the import does not read. */
        IMPORT_INVALID("import_invalid"),

        /** The entry of an imported document is of a type the import does not read. */
        TYPE_UNSUPPORTED("type_unsupported");

        private final String wire;

        Reason(String wire) {
            this.wire = wire;
        }

        /** @return the reason's wire name */
        public String wire() {
            return wire;
        }
    }

    private final Reason reason;

    private KitRefusal(Reason reason, String detail) {
        super(reason.wire() + ": " + detail);
        this.reason = reason;
    }

    /**
     * @param reason the closed reason
     * @param detail what is refused, never an address
     * @return the refusal
     */
    static KitRefusal of(Reason reason, String detail) {
        return new KitRefusal(reason, detail);
    }

    /**
     * @param detail which member of the item is refused
     * @return the refusal of an item
     */
    static KitRefusal item(String detail) {
        return new KitRefusal(Reason.ITEM_INVALID, detail);
    }

    /** @return the closed reason */
    public Reason reason() {
        return reason;
    }
}
