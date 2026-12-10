/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.testing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Array;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;

/**
 * The one builder check of {@code pm-workflow}: it finds every record of four or more components whose builder is
 * Lombok-generated (a setter per component) in the compiled main classes and proves, per record, that the builder builds
 * the value the canonical constructor builds and refuses what the constructor refuses, so a record with such a builder
 * and no check cannot exist and a new record needs no hand-written builder test. A record without a builder, or with a
 * hand-written builder that has no per-component setter, is outside this check and keeps its own test.
 * <p>
 * The check is one class per module instead of one class per record (ADR 025 F1, ADR 034). The values it passes are
 * placeholders, distinct per component for numbers, characters, strings, time values, UUIDs, BigDecimal and enum
 * constants, so a dropped setter is visible for every kind and a crossed one for those kinds; booleans, empty containers
 * and one-element arrays are not distinct. A nested record deeper than four levels yields null and falls into the refusal
 * case.
 * When the constructor accepts the placeholders the check asserts equality; when it refuses them the check asserts that
 * the builder refuses the same value with the same message, which is the null-refusal parity the hand-written classes
 * asserted. A record whose constructor refuses the placeholders is therefore covered for the refusal, not for the
 * equality of a valid value; such a record keeps its hand-written class, and its retention row names the assertion the
 * check does not carry.
 */
@EnableGeneratorController
@DisplayName("Every record with a builder builds what its constructor builds")
class GeneratedBuilderContractTest {

    @TestFactory
    @DisplayName("the records of four or more components of the main classes")
    Stream<DynamicTest> recordsOfFourOrMoreComponents() {
        return mainRecords().stream()
                .filter(GeneratedBuilderContractTest::isLombokBuiltRecord)
                .sorted(Comparator.comparing(Class::getName))
                .map(type -> DynamicTest.dynamicTest(type.getName() + coverage(type),
                        () -> assertBuilderContract(type)));
    }

    private static void assertBuilderContract(Class<?> candidate) {
        var components = candidate.getRecordComponents();
        var builderFactory = staticBuilder(candidate);
        assertTrue(builderFactory.isPresent(), "the enumerated record carries a builder");
        var builderType = builderFactory.get().getReturnType();
        var build = buildMethod(builderType, candidate);
        assertNotNull(build, "the builder must build the record type");
        for (var component : components) {
            assertNotNull(setter(builderType, component.getName(), component.getType()),
                    "the builder must declare a setter per component");
        }

        var arguments = new Object[components.length];
        for (var index = 0; index < components.length; index++) {
            arguments[index] = placeholder(components[index].getType(), index, 0);
        }
        var constructor = canonicalConstructor(candidate);
        var fromConstructor = new Invocation();
        try {
            fromConstructor.value = constructor.newInstance(arguments);
        } catch (InvocationTargetException failure) {
            fromConstructor.failure = failure.getCause();
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("%s is not constructible".formatted(candidate.getName()), failure);
        }

        var fromBuilder = new Invocation();
        try {
            var builder = builderFactory.get().invoke(null);
            for (var index = 0; index < components.length; index++) {
                setter(builderType, components[index].getName(), components[index].getType())
                        .invoke(builder, arguments[index]);
            }
            fromBuilder.value = build.invoke(builder);
        } catch (InvocationTargetException failure) {
            fromBuilder.failure = failure.getCause();
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("%s is not buildable".formatted(candidate.getName()), failure);
        }

        if (fromConstructor.failure != null) {
            assertNotNull(fromBuilder.failure, "the builder refuses what the constructor refuses");
            assertEquals(fromConstructor.failure.getClass(), fromBuilder.failure.getClass(),
                    "both refuse with the same exception type");
            assertEquals(fromConstructor.failure.getMessage(), fromBuilder.failure.getMessage(),
                    "both refuse with the same message");
        } else {
            assertNull(fromBuilder.failure, "the builder accepts what the constructor accepts");
            assertEquals(fromConstructor.value, fromBuilder.value, "the builder builds the constructor's value");
        }
    }

    /** The records of four or more components this module knows to carry no Lombok builder. */
    private static final Set<String> WITHOUT_LOMBOK_BUILDER = Set.of(
            "de.planmarshall.workflow.plan.PlanFacts",
            "de.planmarshall.workflow.verify.UnitGraph$CycleScope");

    @Test
    @DisplayName("every record of four or more components outside the check is a named exception")
    void exclusionsAreNamed() {
        var unexpected = mainRecords().stream()
                .filter(type -> type.getRecordComponents().length >= 4)
                .filter(type -> !isLombokBuiltRecord(type))
                .map(Class::getName)
                .filter(name -> !WITHOUT_LOMBOK_BUILDER.contains(name))
                .sorted()
                .toList();
        assertTrue(unexpected.isEmpty(), "an unnamed record without a builder was found");
    }

    private static boolean isLombokBuiltRecord(Class<?> type) {
        if (type.getRecordComponents().length < 4) {
            return false;
        }
        var builder = staticBuilder(type);
        if (builder.isEmpty()) {
            return false;
        }
        var builderType = builder.get().getReturnType();
        for (var component : type.getRecordComponents()) {
            if (setter(builderType, component.getName(), component.getType()) == null) {
                return false;
            }
        }
        return true;
    }

    private static String coverage(Class<?> candidate) {
        var components = candidate.getRecordComponents();
        var arguments = new Object[components.length];
        for (var index = 0; index < components.length; index++) {
            arguments[index] = placeholder(components[index].getType(), index, 0);
        }
        try {
            canonicalConstructor(candidate).newInstance(arguments);
            return " (equal)";
        } catch (ReflectiveOperationException _) {
            return " (refused)";
        }
    }

    private static Optional<Method> staticBuilder(Class<?> candidate) {
        try {
            var builder = candidate.getDeclaredMethod("builder");
            builder.setAccessible(true);
            if (!Modifier.isStatic(builder.getModifiers()) || builder.getParameterCount() != 0) {
                return Optional.empty();
            }
            return buildMethod(builder.getReturnType(), candidate) == null ? Optional.empty() : Optional.of(builder);
        } catch (NoSuchMethodException _) {
            return Optional.empty();
        }
    }

    private static Method buildMethod(Class<?> builderType, Class<?> candidate) {
        try {
            var build = builderType.getDeclaredMethod("build");
            build.setAccessible(true);
            return build.getReturnType() == candidate ? build : null;
        } catch (NoSuchMethodException _) {
            return null;
        }
    }

    private static Method setter(Class<?> builderType, String name, Class<?> type) {
        try {
            var setter = builderType.getDeclaredMethod(name, type);
            setter.setAccessible(true);
            return setter;
        } catch (NoSuchMethodException _) {
            return null;
        }
    }

    private static java.lang.reflect.Constructor<?> canonicalConstructor(Class<?> candidate) {
        try {
            var types = new Class<?>[candidate.getRecordComponents().length];
            for (var index = 0; index < types.length; index++) {
                types[index] = candidate.getRecordComponents()[index].getType();
            }
            var constructor = candidate.getDeclaredConstructor(types);
            constructor.setAccessible(true);
            return constructor;
        } catch (NoSuchMethodException absent) {
            throw new IllegalStateException("%s has no canonical constructor".formatted(candidate.getName()), absent);
        }
    }

    private static Object placeholder(Class<?> type, int index, int depth) {
        if (type == boolean.class || type == Boolean.class) {
            return true;
        }
        if (type == byte.class || type == Byte.class) {
            return (byte) (index + 1);
        }
        if (type == short.class || type == Short.class) {
            return (short) (index + 1);
        }
        if (type == int.class || type == Integer.class) {
            return index + 1;
        }
        if (type == long.class || type == Long.class) {
            return (long) (index + 1);
        }
        if (type == float.class || type == Float.class) {
            return (float) (index + 1);
        }
        if (type == double.class || type == Double.class) {
            return (double) (index + 1);
        }
        if (type == char.class || type == Character.class) {
            return (char) ('a' + index);
        }
        if (type.isEnum()) {
            var constants = type.getEnumConstants();
            return constants.length == 0 ? null : constants[index % constants.length];
        }
        if (type == String.class) {
            return Generators.letterStrings(3, 8).next() + index;
        }
        if (type == Instant.class) {
            return Instant.EPOCH.plusSeconds(index);
        }
        if (type == Duration.class) {
            return Duration.ofSeconds(index);
        }
        if (type == LocalDate.class) {
            return LocalDate.EPOCH.plusDays(index);
        }
        if (type == Path.class) {
            return Path.of("p" + index);
        }
        if (type == URI.class) {
            return URI.create("u" + index);
        }
        if (type == UUID.class) {
            return new UUID(0L, index);
        }
        if (type == BigDecimal.class) {
            return BigDecimal.valueOf(index);
        }
        if (type == Optional.class) {
            return Optional.empty();
        }
        if (type == List.class) {
            return List.of();
        }
        if (type == Set.class) {
            return Set.of();
        }
        if (type == Map.class) {
            return Map.of();
        }
        if (type.isArray()) {
            return Array.newInstance(type.getComponentType(), 1);
        }
        if (type.isRecord() && depth < 4) {
            return nestedRecord(type, index, depth + 1);
        }
        if (type.isInterface()) {
            if (type.isSealed()) {
                var permitted = type.getPermittedSubclasses();
                return permitted.length == 0 ? null : placeholder(permitted[0], index, depth + 1);
            }
            return proxy(type, index, depth);
        }
        return null;
    }

    private static Object nestedRecord(Class<?> type, int index, int depth) {
        var components = type.getRecordComponents();
        var arguments = new Object[components.length];
        for (var position = 0; position < components.length; position++) {
            arguments[position] = placeholder(components[position].getType(), index, depth);
        }
        try {
            return canonicalConstructor(type).newInstance(arguments);
        } catch (ReflectiveOperationException _) {
            return null;
        }
    }

    private static Object proxy(Class<?> type, int index, int depth) {
        return Proxy.newProxyInstance(GeneratedBuilderContractTest.class.getClassLoader(), new Class<?>[]{type},
                (instance, method, arguments) -> switch (method.getName()) {
                    case "equals" -> instance == arguments[0];
                    case "hashCode" -> System.identityHashCode(instance);
                    case "toString" -> type.getSimpleName() + " placeholder";
                    default -> placeholder(method.getReturnType(), index, depth);
                });
    }

    private static List<Class<?>> mainRecords() {
        var classes = Path.of("target", "classes");
        if (!Files.isDirectory(classes)) {
            throw new IllegalStateException("the compiled main classes are missing: " + classes.toAbsolutePath());
        }
        var records = new ArrayList<Class<?>>();
        try (var paths = Files.walk(classes)) {
            for (var path : paths.filter(Files::isRegularFile)
                    .filter(candidate -> candidate.toString().endsWith(".class"))
                    .toList()) {
                var name = classes.relativize(path).toString().replace('\\', '.').replace('/', '.')
                        .replaceAll("\\.class$", "");
                if (name.endsWith("module-info") || name.endsWith("package-info")) {
                    continue;
                }
                var type = load(name);
                if (type.isRecord() && type.getRecordComponents() != null) {
                    records.add(type);
                }
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("cannot enumerate the main classes", failure);
        }
        return records;
    }

    private static Class<?> load(String name) {
        try {
            return Class.forName(name, false, GeneratedBuilderContractTest.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError failure) {
            throw new IllegalStateException("cannot load the compiled class " + name, failure);
        }
    }

    private static final class Invocation {

        private Object value;

        private Throwable failure;
    }
}
