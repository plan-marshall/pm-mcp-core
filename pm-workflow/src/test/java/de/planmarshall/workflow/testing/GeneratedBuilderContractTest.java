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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Array;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Proxy;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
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
 * constants; a container carries one element built from its declared element type and the component's index, and a
 * boolean component alternates by its position. A record with a boolean component whose constructor accepts the
 * placeholders runs its equality twice, the second pass keeping the other placeholders and setting every boolean
 * component to {@code true}, so a dropped boolean setter differs from the default at every position; a dropped setter
 * of any kind is therefore
 * visible wherever its placeholder differs from the type's default, and a crossed one wherever the two values differ. A
 * crossed setter of two same-parity booleans — equal in both passes — and a crossed setter of a container whose element
 * type has no placeholder or of a one-element array stay indistinguishable and are named as such. A nested record
 * deeper than four levels yields null and falls into the refusal case.
 * When the constructor accepts the placeholders the check asserts equality; when it refuses them the check asserts that
 * the builder refuses the same value with the same message, which is the null-refusal parity the hand-written classes
 * asserted. A record whose constructor refuses the placeholders is covered for the refusal, not for the equality of a
 * valid value, so it is a named exception in {@link #REFUSAL_EXCEPTIONS}; an unnamed record that refuses the
 * placeholders fails the run instead of falling quietly into the refusal branch. A record with a component whose
 * placeholder is null is a named exception in {@link #NULL_PLACEHOLDER_EXCEPTIONS}, because a dropped setter would pass
 * for that component; an unnamed one fails the run.
 */
@EnableGeneratorController
@DisplayName("Every record with a builder builds what its constructor builds")
class GeneratedBuilderContractTest {

    @TestFactory
    @DisplayName("the records of four or more components of the main classes")
    Stream<DynamicTest> recordsOfFourOrMoreComponents() {
        var records = mainRecords();
        assertFalse(records.isEmpty(), "the check enumerates at least one main record");
        var candidates = records.stream()
                .filter(GeneratedBuilderContractTest::isLombokBuiltRecord)
                .sorted(Comparator.comparing(Class::getName))
                .toList();
        assertFalse(candidates.isEmpty(), "builder detection finds a record of four or more components");
        return candidates.stream()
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

        var constructor = canonicalConstructor(candidate);
        var arguments = arguments(candidate);
        var first = invoke(candidate, builderType, build, builderFactory.get(), constructor, arguments);
        if (first.fromConstructor().failure != null) {
            assertTrue(REFUSAL_EXCEPTIONS.containsKey(candidate.getName()),
                    () -> "%s refuses the placeholders (%s: %s) and is not a named exception"
                            .formatted(candidate.getName(), first.fromConstructor().failure.getClass().getSimpleName(),
                                    first.fromConstructor().failure.getMessage()));
            assertNotNull(first.fromBuilder().failure, "the builder refuses what the constructor refuses");
            assertEquals(first.fromConstructor().failure.getClass(), first.fromBuilder().failure.getClass(),
                    "both refuse with the same exception type");
            assertEquals(first.fromConstructor().failure.getMessage(), first.fromBuilder().failure.getMessage(),
                    "both refuse with the same message");
        } else {
            assertNull(first.fromBuilder().failure, "the builder accepts what the constructor accepts");
            assertEquals(first.fromConstructor().value, first.fromBuilder().value,
                    "the builder builds the constructor's value");
            assertNoNullPlaceholder(candidate, components, arguments);
            if (!hasBooleanComponent(candidate)) {
                return;
            }

            var second = invoke(candidate, builderType, build, builderFactory.get(), constructor,
                    withBooleansTrue(candidate, arguments));
            assertNull(second.fromConstructor().failure,
                    "the constructor accepts the all-true boolean placeholders");
            assertNull(second.fromBuilder().failure,
                    "the builder accepts the all-true boolean placeholders");
            assertEquals(second.fromConstructor().value, second.fromBuilder().value,
                    "the builder builds the constructor's all-true value");
            assertNoNullPlaceholder(candidate, components, second.arguments());
        }
    }

    private static Object[] arguments(Class<?> candidate) {
        var components = candidate.getRecordComponents();
        var arguments = new Object[components.length];
        for (var index = 0; index < components.length; index++) {
            arguments[index] = placeholder(components[index].getGenericType(), index, 0);
        }
        return arguments;
    }

    private static Object[] withBooleansTrue(Class<?> candidate, Object[] arguments) {
        var copy = arguments.clone();
        var components = candidate.getRecordComponents();
        for (var index = 0; index < components.length; index++) {
            var type = components[index].getType();
            if (type == boolean.class || type == Boolean.class) {
                copy[index] = true;
            }
        }
        return copy;
    }

    private static boolean hasBooleanComponent(Class<?> candidate) {
        for (var component : candidate.getRecordComponents()) {
            var type = component.getType();
            if (type == boolean.class || type == Boolean.class) {
                return true;
            }
        }
        return false;
    }

    private static void assertNoNullPlaceholder(Class<?> candidate, java.lang.reflect.RecordComponent[] components,
            Object[] arguments) {
        for (var index = 0; index < arguments.length; index++) {
            if (arguments[index] == null && !NULL_PLACEHOLDER_EXCEPTIONS.containsKey(candidate.getName())) {
                fail("%s accepts a null placeholder for %s and is not a named exception"
                        .formatted(candidate.getName(), components[index].getName()));
            }
        }
    }

    private static InvocationSet invoke(Class<?> candidate, Class<?> builderType, Method build, Method builderFactory,
            java.lang.reflect.Constructor<?> constructor, Object[] arguments) {
        var components = candidate.getRecordComponents();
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
            var builder = builderFactory.invoke(null);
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
        return new InvocationSet(arguments, fromConstructor, fromBuilder);
    }

    /** The records of four or more components this module knows to carry no Lombok builder. */
    private static final Set<String> WITHOUT_LOMBOK_BUILDER = Set.of(
            "de.planmarshall.workflow.plan.PlanFacts",
            "de.planmarshall.workflow.verify.UnitGraph$CycleScope");

    /**
     * The records whose canonical constructor refuses the generated placeholders, with the reason per record: either
     * {@code null} (a component has no placeholder, so its null is what the constructor refuses) or {@code validated}
     * (the constructor validates its components and the placeholders are no valid value). Only refusal parity is proved
     * for these records; a record that appears here silently would be a lost equality assertion.
     */
    private static final Map<String, String> REFUSAL_EXCEPTIONS =
            namedExceptions("generated-builder-refusal-exceptions.txt");

    /**
     * The records that carry a component whose placeholder is null and whose constructor accepts that null, with the
     * reason the placeholder cannot be filled; a dropped setter would pass for that component.
     */
    private static final Map<String, String> NULL_PLACEHOLDER_EXCEPTIONS =
            namedExceptions("generated-builder-null-placeholders.txt");

    /**
     * @param resource the resource naming one {@code record=reason} entry per line
     * @return the entries as an immutable map
     */
    private static Map<String, String> namedExceptions(String resource) {
        var exceptions = new LinkedHashMap<String, String>();
        try {
            for (var line : Files.readAllLines(Path.of("src", "test", "resources", resource))) {
                var entry = line.strip();
                if (entry.isEmpty() || entry.startsWith("#")) {
                    continue;
                }
                var separator = entry.indexOf('=');
                if (separator < 0) {
                    throw new IllegalStateException("an entry needs 'record=reason': " + entry);
                }
                exceptions.put(entry.substring(0, separator), entry.substring(separator + 1));
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("cannot read the named exceptions " + resource, failure);
        }
        return Map.copyOf(exceptions);
    }

    @Test
    @DisplayName("fails a dropped boolean setter at an odd position and passes a kept one")
    void aDroppedBooleanSetterAtAnOddPositionFails() {
        assertDoesNotThrow(() -> assertBuilderContract(KeptOddBoolean.class),
                "A builder with every setter kept passes the check");
        assertThrows(AssertionError.class, () -> assertBuilderContract(DroppedOddBoolean.class),
                "A dropped odd-position boolean setter fails the check");
    }

    record KeptOddBoolean(String name, boolean flag, int count, String tail) {

        static Builder builder() {
            return new Builder();
        }

        static final class Builder {

            private String name;
            private boolean flag;
            private int count;
            private String tail;

            Builder name(String value) {
                name = value;
                return this;
            }

            Builder flag(boolean value) {
                flag = value;
                return this;
            }

            Builder count(int value) {
                count = value;
                return this;
            }

            Builder tail(String value) {
                tail = value;
                return this;
            }

            KeptOddBoolean build() {
                return new KeptOddBoolean(name, flag, count, tail);
            }
        }
    }

    record DroppedOddBoolean(String name, boolean flag, int count, String tail) {

        static Builder builder() {
            return new Builder();
        }

        static final class Builder {

            private String name;
            private boolean flag;
            private int count;
            private String tail;

            Builder name(String value) {
                name = value;
                return this;
            }

            // The setter exists and drops its value, as a dropped boolean setter does.
            @SuppressWarnings("java:S1172") // the setter ignores its value by design
            Builder flag(boolean value) {
                return this;
            }

            Builder count(int value) {
                count = value;
                return this;
            }

            Builder tail(String value) {
                tail = value;
                return this;
            }

            DroppedOddBoolean build() {
                return new DroppedOddBoolean(name, flag, count, tail);
            }
        }
    }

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
        assertTrue(unexpected.isEmpty(), () -> "an unnamed record without a builder was found: " + unexpected);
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
            arguments[index] = placeholder(components[index].getGenericType(), index, 0);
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

    private static Object placeholder(Type type, int index, int depth) {
        if (type instanceof ParameterizedType parameterized) {
            return parameterizedPlaceholder(parameterized, index, depth);
        }
        if (type instanceof GenericArrayType array) {
            var element = placeholder(array.getGenericComponentType(), index, depth);
            var raw = element == null ? Object.class : element.getClass();
            var holder = Array.newInstance(raw.isArray() ? raw.getComponentType() : raw, 1);
            if (element != null) {
                Array.set(holder, 0, element);
            }
            return holder;
        }
        if (type instanceof WildcardType wildcard) {
            var upper = wildcard.getUpperBounds();
            return upper.length == 0 ? null : placeholder(upper[0], index, depth);
        }
        if (type instanceof TypeVariable<?> variable) {
            var bounds = variable.getBounds();
            return bounds.length == 0 ? null : placeholder(bounds[0], index, depth);
        }
        return type instanceof Class<?> raw ? placeholder(raw, index, depth) : null;
    }

    /**
     * A container is populated with one element built from its declared element type, so the value is type-correct and
     * carries the component's index; a container whose element type yields no placeholder stays empty.
     */
    private static Object parameterizedPlaceholder(ParameterizedType parameterized, int index, int depth) {
        var arguments = parameterized.getActualTypeArguments();
        var raw = parameterized.getRawType();
        if (List.class.isAssignableFrom(raw instanceof Class<?> type ? type : List.class)) {
            var element = elementPlaceholder(arguments, 0, index, depth);
            var list = new ArrayList<>();
            if (element != null) {
                list.add(element);
            }
            return list;
        }
        if (Set.class.isAssignableFrom(raw instanceof Class<?> type ? type : Set.class)) {
            var element = elementPlaceholder(arguments, 0, index, depth);
            Set<Object> set = raw instanceof Class<?> type && SortedSet.class.isAssignableFrom(type)
                    ? new TreeSet<>() : new LinkedHashSet<>();
            if (element != null) {
                set.add(element);
            }
            return set;
        }
        if (Map.class.isAssignableFrom(raw instanceof Class<?> type ? type : Map.class)) {
            var key = elementPlaceholder(arguments, 0, index, depth);
            var value = elementPlaceholder(arguments, 1, index, depth);
            Map<Object, Object> map = raw instanceof Class<?> type && SortedMap.class.isAssignableFrom(type)
                    ? new TreeMap<>() : new LinkedHashMap<>();
            if (key != null && value != null) {
                map.put(key, value);
            }
            return map;
        }
        if (raw == Optional.class) {
            return Optional.ofNullable(elementPlaceholder(arguments, 0, index, depth));
        }
        return raw instanceof Class<?> container ? placeholder(container, index, depth) : null;
    }

    private static Object elementPlaceholder(Type[] arguments, int position, int index, int depth) {
        return arguments.length <= position ? null : placeholder(arguments[position], index, depth);
    }

    /** @return the token a raw container carries, naming the component it was handed to */
    private static String componentToken(int index) {
        return "component-" + index;
    }

    private static Object placeholder(Class<?> type, int index, int depth) {
        if (type == boolean.class || type == Boolean.class) {
            return index % 2 == 0;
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
            return Optional.of(componentToken(index));
        }
        if (type == List.class) {
            return List.of(componentToken(index));
        }
        if (type == Set.class) {
            return Set.of(componentToken(index));
        }
        if (type == Map.class) {
            return Map.of(componentToken(index), componentToken(index));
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
            arguments[position] = placeholder(components[position].getGenericType(), index, depth);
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

    private record InvocationSet(Object[] arguments, Invocation fromConstructor, Invocation fromBuilder) {
    }
}
