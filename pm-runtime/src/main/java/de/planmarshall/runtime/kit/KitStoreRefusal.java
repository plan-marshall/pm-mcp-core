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
import java.util.List;
import java.util.stream.Collectors;

/**
 * A change of a kit store that its content does not allow (PM-SKILL-6). Nothing was written.
 *
 * @since 0.1
 */
public final class KitStoreRefusal extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** The closed reason of a refusal. */
    public enum Reason {

        /** A project or an epic has the item switched on. */
        ITEM_IN_USE("item_in_use"),

        /** A shipped or a registered item holds the name. */
        NAME_TAKEN("name_taken"),

        /** The store has no such item. */
        ITEM_UNKNOWN("item_unknown"),

        /** The item cannot take the place of the shipped one: it is hidden, it is refused, or it does another job. */
        REPLACEMENT_INVALID("replacement_invalid"),

        /** The operator added no such technology or alias. */
        LABEL_UNKNOWN("label_unknown"),

        /** A registered item carries the technology, which is unchangeable meanwhile. */
        TECHNOLOGY_IN_USE("technology_in_use");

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

    /** The users of the item; not serializable, so they are not kept across serialization. */
    private final transient List<KitItemUser> users;

    private KitStoreRefusal(Reason reason, String detail, List<KitItemUser> users) {
        super(reason.wire() + ": " + detail);
        this.reason = reason;
        this.users = List.copyOf(users);
    }

    static KitStoreRefusal of(Reason reason, String detail) {
        return new KitStoreRefusal(reason, detail, List.of());
    }

    static KitStoreRefusal inUse(String itemId, List<KitItemUser> users) {
        return new KitStoreRefusal(Reason.ITEM_IN_USE, "'%s' is switched on by %s".formatted(itemId,
                users.stream().map(KitItemUser::text).collect(Collectors.joining(", "))), users);
    }

    /** @return the closed reason */
    public Reason reason() {
        return reason;
    }

    /** @return the projects and epics that use the item; empty for another reason */
    public List<KitItemUser> users() {
        return users == null ? List.of() : users;
    }
}
