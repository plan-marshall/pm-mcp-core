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
import static de.planmarshall.runtime.kit.KitSchemaCheck.member;
import static de.planmarshall.runtime.kit.KitSchemaCheck.root;
import static de.planmarshall.runtime.kit.KitSchemaCheck.violations;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.config.ProjectKit;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.store.StoreRefusal;

/**
 * {@link EpicSelectionCodec} keeps parity with the schema {@code kit-epic-selection.schema.json} beside it, and that
 * schema with the grammars of {@link ProjectKit}: what the codec writes is valid, and what the schema refuses by shape
 * the codec refuses too.
 */
@EnableGeneratorController
@DisplayName("Schema parity of an epic's kit selection")
class EpicSelectionSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/runtime/kit/kit-epic-selection.schema.json";

    private static JsonValue written(ProjectKit kit) {
        return JsonValue.parse(EpicSelectionCodec.write(new EpicSelectionCodec.Document(kit, 3L)));
    }

    @Test
    @DisplayName("a selection with every member, and one without an item, are valid and complete")
    void writtenDocuments() {
        var server = "s" + word();
        var full = written(new ProjectKit(Set.of(server), Map.of(server, Set.of("read.page")), Set.of(id("off-")),
                Map.of(id("old-"), server)));
        var empty = written(ProjectKit.ofItems(List.of()));

        assertAll(
                () -> assertEquals(List.of(), violations(SCHEMA, full), "the full document should be valid"),
                () -> assertEquals(List.of(), violations(SCHEMA, empty), "the empty document should be valid"),
                () -> assertEquals(Set.copyOf(KitSchemaCheck.names(SCHEMA, "properties")),
                        ((JsonObject) empty).members().keySet(), "every member should be written"),
                () -> assertEquals(Set.copyOf(KitSchemaCheck.names(SCHEMA, "properties")),
                        Set.copyOf(KitSchemaCheck.strings(SCHEMA, "required")), "every member should be required"));
    }

    @Test
    @DisplayName("the grammars of the ids and tools are those of the project's kit")
    void grammars() {
        var root = root(SCHEMA);

        assertAll(
                () -> assertEquals("\"" + ProjectKit.ITEM_ID_PATTERN + "\"",
                        member(root, "$defs", "itemId", "pattern").toJson(), "the item id's grammar should agree"),
                () -> assertEquals("\"" + ProjectKit.ITEM_ID_PATTERN + "\"",
                        member(root, "properties", "tools", "propertyNames", "pattern").toJson(),
                        "the server id's grammar should agree"),
                () -> assertEquals("\"" + ProjectKit.TOOL_NAME_PATTERN + "\"",
                        member(root, "properties", "tools", "additionalProperties", "items", "pattern").toJson(),
                        "the tool name's grammar should agree"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "\"items\":[\"Not An Id\"],\"tools\":{},\"switched_off\":[],\"replacements\":{}",
            "\"items\":{},\"tools\":{},\"switched_off\":[],\"replacements\":{}",
            "\"items\":[\"s1\"],\"tools\":{\"s1\":[\"1st\"]},\"switched_off\":[],\"replacements\":{}",
            "\"items\":[],\"tools\":{},\"switched_off\":[\"x1\",\"x1\"],\"replacements\":{}",
            "\"items\":[],\"tools\":{},\"switched_off\":[],\"replacements\":{\"x1\":1}",
            "\"items\":[],\"tools\":{},\"switched_off\":[],\"replacements\":{},\"more\":1",
            "\"items\":[],\"tools\":{},\"switched_off\":[]"
    })
    @DisplayName("what the schema refuses by shape the codec refuses too")
    void refusedByBoth(String members) {
        var text = "{\"format_version\":1,\"revision\":1,%s}".formatted(members).getBytes(UTF_8);
        var file = Path.of("kit.json");

        assertFalse(violations(SCHEMA, JsonValue.parse(text)).isEmpty(), "the schema should refuse the document");
        assertThrows(StoreRefusal.class, () -> EpicSelectionCodec.read(file, text), "the codec should refuse it too");
    }
}
