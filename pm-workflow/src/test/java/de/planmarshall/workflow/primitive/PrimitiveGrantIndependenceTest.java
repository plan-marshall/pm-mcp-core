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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.constantpool.Utf8Entry;
import java.lang.reflect.AccessFlag;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.store.GrantAct;
import de.planmarshall.core.store.GrantLog;

/**
 * Guards that the access grant is the operator channel's alone (PM-SEC-2, PM-SEC-6; Store Schemas § Access Grant
 * Record, "no link or primitive writes it"): no compiled main class of {@code pm-workflow} names the grant store
 * ({@link GrantLog}) or the operator's act ({@link GrantAct}) in its class file, so no implementation of
 * {@link Primitive} reaches either, neither itself nor through a helper or a superclass of the module. The module
 * has no ArchUnit, so the test reads the constant pool of every compiled main class with the class-file API of the
 * JDK, descriptors and signatures included. The population control proves that the implementations of {@code Primitive} are among the classes read, the
 * abstract base and the classes that extend it included, and the detection control that a class naming the store is
 * seen.
 */
@DisplayName("No primitive of the module depends on the access grant store or act")
class PrimitiveGrantIndependenceTest {

    // Build layout contract: the compiled main classes of the module the test runs in.
    private static final Path MAIN_CLASSES = Path.of("target", "classes");

    private static final String PRIMITIVE = internalName(Primitive.class);

    private static final List<String> GRANT_WRITERS = List.of(internalName(GrantLog.class),
            internalName(GrantAct.class));

    /** The control of the detection: a class that names the grant store. */
    @UtilityClass
    private static class GrantStoreCaller {

        Class<?> storeType() {
            return GrantLog.class;
        }
    }

    /** The control of a reference by type alone: a class that names the grant store in a descriptor only. */
    @UtilityClass
    private static class GrantStoreTaker {

        boolean isNone(@Nullable GrantLog log) {
            return log == null;
        }
    }

    private static String internalName(Class<?> type) {
        return type.getName().replace('.', '/');
    }

    private static ClassModel model(Path classFile) {
        try {
            return ClassFile.of().parse(Files.readAllBytes(classFile));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<ClassModel> mainClasses() throws IOException {
        try (var walk = Files.walk(MAIN_CLASSES)) {
            return walk.filter(file -> file.toString().endsWith(".class")).map(PrimitiveGrantIndependenceTest::model)
                    .toList();
        }
    }

    /** Whether the class implements {@code Primitive} itself or extends a class of the module that does. */
    private static boolean implementsPrimitive(ClassModel model, Map<String, ClassModel> byName) {
        for (ClassModel current = model; current != null; current = current.superclass()
                .map(parent -> byName.get(parent.asInternalName())).orElse(null)) {
            if (current.interfaces().stream().anyMatch(type -> PRIMITIVE.equals(type.asInternalName()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the class file names the grant store, the act, or a type nested in one of them: as a class it uses, or
     * in the descriptor or signature of a field or a method, which the constant pool holds as text alone.
     */
    private static boolean namesAGrantWriter(ClassModel model) {
        return StreamSupport.stream(model.constantPool().spliterator(), false)
                .filter(Utf8Entry.class::isInstance).map(Utf8Entry.class::cast)
                .map(Utf8Entry::stringValue)
                .anyMatch(text -> GRANT_WRITERS.stream().anyMatch(writer -> names(text, writer)));
    }

    private static boolean names(String text, String writer) {
        return text.equals(writer) || text.startsWith(writer + "$") || text.contains("L" + writer + ";")
                || text.contains("L" + writer + "$");
    }

    @Test
    @DisplayName("no main class of the module, so no primitive and no helper of one, names the grant store or act")
    void noMainClassNamesTheGrant() throws Exception {
        var classes = mainClasses();
        var byName = classes.stream().collect(Collectors.toMap(model -> model.thisClass().asInternalName(),
                Function.identity()));
        var primitives = classes.stream().filter(model -> implementsPrimitive(model, byName)).toList();
        var concrete = primitives.stream().filter(model -> !model.flags().has(AccessFlag.ABSTRACT)).toList();

        var reaching = classes.stream().filter(PrimitiveGrantIndependenceTest::namesAGrantWriter)
                .map(model -> model.thisClass().asInternalName()).toList();

        assertAll(
                () -> assertFalse(concrete.isEmpty(), "the classes read should hold concrete primitives"),
                () -> assertEquals(List.of(), reaching, "no main class should name the grant store"));
    }

    @Test
    @DisplayName("a class that names the grant store is seen, and the control is no primitive (detection control)")
    void theDetectionSeesAGrantWriter() {
        var caller = model(Path.of("target", "test-classes",
                internalName(GrantStoreCaller.class) + ".class"));
        var taker = model(Path.of("target", "test-classes",
                internalName(GrantStoreTaker.class) + ".class"));
        var guard = model(Path.of("target", "test-classes",
                internalName(PrimitiveGrantIndependenceTest.class) + ".class"));

        assertAll(
                () -> assertTrue(namesAGrantWriter(caller), "a class naming the store should be seen"),
                () -> assertTrue(namesAGrantWriter(taker), "a parameter type alone should be seen"),
                () -> assertTrue(namesAGrantWriter(guard), "the guard itself names both writers"),
                () -> assertFalse(implementsPrimitive(caller, Map.of()), "the control is no primitive"));
    }
}
