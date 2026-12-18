package com.tofemusic.integration;

import com.tofemusic.api.v1.ApiVersion;
import com.tofemusic.modules.group.GroupListener;
import com.tofemusic.modules.group.GroupPlaybackService;
import com.tofemusic.modules.individual.IndividualPlaybackService;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Compatibility of the API contract.
 *
 * <ul>
 *   <li>The public v1 surface is pinned in {@code api-v1-signatures.txt}. A
 *       signature may be added in a minor version, never removed or changed
 *       within major version 1. When a signature is added on purpose, append
 *       it to the file (the current surface is written to
 *       {@code build/api-v1-signatures.current.txt}).</li>
 *   <li>The internal service contracts that the GUI and commands already use
 *       keep working: Phase 8 only added default methods.</li>
 * </ul>
 */
class PublicApiCompatibilityTest {

    static Set<String> currentSurface() throws Exception {
        Set<String> lines = new TreeSet<>();
        for (Class<?> type : PublicApiBoundaryTest.apiClasses()) {
            String kind = type.isRecord() ? "record" : type.isEnum() ? "enum"
                    : type.isInterface() ? "interface" : "class";
            lines.add(type.getName() + " " + kind);
            if (type.isEnum()) {
                for (Object constant : type.getEnumConstants()) {
                    lines.add(type.getName() + " constant " + ((Enum<?>) constant).name());
                }
            }
            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                int modifiers = field.getModifiers();
                if (Modifier.isPublic(modifiers) && Modifier.isStatic(modifiers) && !field.isEnumConstant()) {
                    lines.add(type.getName() + " field " + field.getGenericType().getTypeName() + " "
                            + field.getName());
                }
            }
            for (Method method : type.getDeclaredMethods()) {
                if (!Modifier.isPublic(method.getModifiers()) || method.isSynthetic()) {
                    continue;
                }
                if (type.isEnum() && (method.getName().equals("values") || method.getName().equals("valueOf"))) {
                    continue;
                }
                String parameters = Arrays.stream(method.getGenericParameterTypes())
                        .map(java.lang.reflect.Type::getTypeName).collect(Collectors.joining(","));
                lines.add(type.getName() + (Modifier.isStatic(method.getModifiers()) ? " static " : " ")
                        + method.getGenericReturnType().getTypeName() + " " + method.getName() + "(" + parameters + ")");
            }
        }
        return lines;
    }

    @Test
    void noPinnedSignatureWasRemovedOrChanged() throws Exception {
        Set<String> current = currentSurface();
        Path report = PublicApiBoundaryTest.root().resolve("build/api-v1-signatures.current.txt");
        Files.createDirectories(report.getParent());
        Files.write(report, current, StandardCharsets.UTF_8);

        List<String> pinned = pinned();
        List<String> missing = new ArrayList<>();
        for (String line : pinned) {
            if (!current.contains(line)) {
                missing.add(line);
            }
        }
        assertEquals(List.of(), missing, "breaking change to API v1 (see docs/API_VERSIONING.md)");
        assertTrue(pinned.size() > 100, "the pinned surface is loaded: " + pinned.size());
    }

    @Test
    void unpinnedAdditionsRequireAMinorVersionBump() throws Exception {
        Set<String> added = new TreeSet<>(currentSurface());
        pinned().forEach(added::remove);
        // Version 1.0 pins everything. Once a signature is added it must be
        // pinned and ApiVersion.CURRENT.minor raised in the same change.
        assertEquals(Set.of(), added, "new API surface: pin it and raise the minor version");
        assertEquals(1, ApiVersion.CURRENT.major());
    }

    private static List<String> pinned() throws IOException {
        try (InputStream input = PublicApiCompatibilityTest.class.getResourceAsStream("/api-v1-signatures.txt")) {
            if (input == null) {
                return List.of();
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .map(String::trim).filter(line -> !line.isEmpty() && !line.startsWith("#")).toList();
        }
    }

    // ------------------------------------------------------------------
    // Internal contracts used by the GUI and commands
    // ------------------------------------------------------------------

    @Test
    void favoriteAddAndRemoveDefaultToTheOldToggleContract() {
        ApiFakes.FakeIndividual legacy = new ApiFakes.FakeIndividual(); // does not override them
        UUID player = UUID.randomUUID();

        assertTrue(legacy.addFavorite(player, "intro"));
        assertEquals(false, legacy.addFavorite(player, "intro"));
        assertTrue(legacy.removeFavorite(player, "intro"));
        assertEquals(false, legacy.removeFavorite(player, "intro"));
        assertTrue(legacy.toggleFavorite(player, "intro"), "the old toggle contract is unchanged");
    }

    @Test
    void groupMembershipQueriesDefaultToEmptyForOlderImplementations() throws Exception {
        GroupPlaybackService legacy = defaultsOnly(GroupPlaybackService.class);

        assertEquals(Optional.empty(), legacy.regionOf(UUID.randomUUID()));
        assertEquals(Set.of(), legacy.membersOf("arena"));
        GroupListener listener = defaultsOnly(GroupListener.class);
        assertDoesNotThrow(() -> listener.onMembershipChanged(UUID.randomUUID(), null, "arena", false));
    }

    @Test
    void theOldServiceRegistryContractIsUnchanged() {
        com.tofemusic.core.service.ServiceRegistry registry = new com.tofemusic.core.service.ServiceRegistry();
        ApiFakes.FakeIndividual service = new ApiFakes.FakeIndividual();

        registry.register(ApiFakes.INDIVIDUAL_MODULE, IndividualPlaybackService.class, service);

        assertEquals(Optional.of(service), registry.find(IndividualPlaybackService.class));
        assertEquals(Set.of(IndividualPlaybackService.class), registry.typesOf(ApiFakes.INDIVIDUAL_MODULE));
        registry.removeAll(ApiFakes.INDIVIDUAL_MODULE);
        assertEquals(0, registry.size());
    }

    @SuppressWarnings("unchecked")
    private static <T> T defaultsOnly(Class<T> type) {
        InvocationHandler handler = (proxy, method, args) -> {
            if (method.isDefault()) {
                return InvocationHandler.invokeDefault(proxy, method, args);
            }
            throw new UnsupportedOperationException(method.getName());
        };
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
    }
}
