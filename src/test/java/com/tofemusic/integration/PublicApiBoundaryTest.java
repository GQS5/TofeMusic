package com.tofemusic.integration;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Dependency boundaries of the public API, the example plugin and the API
 * documentation. Source checks read the sibling projects; signature checks
 * use reflection on the compiled API classes.
 */
class PublicApiBoundaryTest {

    private static final String API_PACKAGE = "com.tofemusic.api.v1";
    private static final Pattern IMPORT = Pattern.compile("^import\\s+(static\\s+)?([\\w.]+)", Pattern.MULTILINE);
    private static final List<String> INTERNAL_NAMES = List.of("PlaybackEngine", "PlaybackDispatcher",
            "DispatchGate", "IndividualSession", "SyncRegionSession", "OnEntryPlayerSession",
            "ServiceRegistry", "ModuleContext", "StorageManager", "PlatformScheduler", "TofeMusicPlugin",
            "GuiManager", "MusicAPI", "TofeMusicApi");

    static Path root() {
        String configured = System.getProperty("tofemusic.rootDir");
        Path start = configured != null ? Path.of(configured) : Path.of("").toAbsolutePath();
        Path current = start;
        while (current != null && !Files.exists(current.resolve("settings.gradle"))) {
            current = current.getParent();
        }
        return current == null ? start : current;
    }

    static List<Path> javaFiles(Path directory) throws IOException {
        try (Stream<Path> files = Files.walk(directory)) {
            return files.filter(path -> path.toString().endsWith(".java")).sorted().toList();
        }
    }

    private static List<Path> apiSources() throws IOException {
        return javaFiles(root().resolve("api/src/main/java"));
    }

    static List<Class<?>> apiClasses() throws IOException, ClassNotFoundException {
        Path base = root().resolve("api/src/main/java");
        List<Class<?>> classes = new ArrayList<>();
        for (Path file : apiSources()) {
            String name = base.relativize(file).toString().replace('\\', '/').replace('/', '.');
            name = name.substring(0, name.length() - ".java".length());
            if (name.endsWith("package-info")) {
                continue;
            }
            Class<?> type = Class.forName(name);
            classes.add(type);
            classes.addAll(List.of(type.getDeclaredClasses()));
        }
        return classes;
    }

    // ------------------------------------------------------------------
    // API package
    // ------------------------------------------------------------------

    @Test
    void apiSourcesImportOnlyTheJdkAndTheApiItself() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path file : apiSources()) {
            String text = Files.readString(file);
            Matcher matcher = IMPORT.matcher(text);
            while (matcher.find()) {
                String imported = matcher.group(2);
                if (!imported.startsWith("java.") && !imported.startsWith(API_PACKAGE + ".")) {
                    violations.add(file.getFileName() + " imports " + imported);
                }
            }
            if (!text.contains("package " + API_PACKAGE)) {
                violations.add(file.getFileName() + " is outside " + API_PACKAGE);
            }
            for (String internal : INTERNAL_NAMES) {
                if (Pattern.compile("\\b" + internal + "\\b").matcher(text).find()) {
                    violations.add(file.getFileName() + " mentions internal type " + internal);
                }
            }
        }
        assertEquals(List.of(), violations);
        assertTrue(apiSources().size() >= 30, "the API sources were found: " + apiSources().size());
    }

    @Test
    void everyPublicSignatureUsesOnlyJdkAndApiTypes() throws Exception {
        List<String> violations = new ArrayList<>();
        for (Class<?> type : apiClasses()) {
            if (!Modifier.isPublic(type.getModifiers())) {
                violations.add(type.getName() + " is not public");
                continue;
            }
            for (Method method : type.getDeclaredMethods()) {
                if (!Modifier.isPublic(method.getModifiers()) || method.isSynthetic()) {
                    continue;
                }
                check(violations, type, method.getName(), method.getGenericReturnType());
                for (Type parameter : method.getGenericParameterTypes()) {
                    check(violations, type, method.getName(), parameter);
                }
            }
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                if (Modifier.isPublic(constructor.getModifiers())) {
                    for (Type parameter : constructor.getGenericParameterTypes()) {
                        check(violations, type, "<init>", parameter);
                    }
                }
            }
        }
        assertEquals(List.of(), violations);
    }

    private static void check(List<String> violations, Class<?> owner, String member, Type type) {
        if (type instanceof Class<?> clazz) {
            Class<?> component = clazz;
            while (component.isArray()) {
                component = component.getComponentType();
            }
            String name = component.getName();
            if (!component.isPrimitive() && !name.startsWith("java.") && !name.startsWith(API_PACKAGE + ".")) {
                violations.add(owner.getName() + "#" + member + " exposes " + name);
            }
        } else if (type instanceof ParameterizedType parameterized) {
            check(violations, owner, member, parameterized.getRawType());
            for (Type argument : parameterized.getActualTypeArguments()) {
                check(violations, owner, member, argument);
            }
        } else if (type instanceof WildcardType wildcard) {
            for (Type bound : wildcard.getUpperBounds()) {
                check(violations, owner, member, bound);
            }
            for (Type bound : wildcard.getLowerBounds()) {
                check(violations, owner, member, bound);
            }
        } else if (type instanceof GenericArrayType array) {
            check(violations, owner, member, array.getGenericComponentType());
        } else if (!(type instanceof TypeVariable<?>)) {
            violations.add(owner.getName() + "#" + member + " has unknown type " + type);
        }
    }

    @Test
    void apiDataTypesAreRecordsEnumsOrInterfacesWithoutMutableState() throws Exception {
        List<String> violations = new ArrayList<>();
        for (Class<?> type : apiClasses()) {
            boolean exception = Throwable.class.isAssignableFrom(type);
            if (!type.isRecord() && !type.isEnum() && !type.isInterface() && !exception) {
                violations.add(type.getName() + " is a plain class");
            }
            if (type.isRecord()) {
                for (RecordComponent component : type.getRecordComponents()) {
                    Class<?> componentType = component.getType();
                    if (componentType.isArray() || componentType.getName().startsWith("java.util.concurrent")
                            || componentType == java.util.Date.class) {
                        violations.add(type.getName() + "." + component.getName() + " is mutable");
                    }
                }
            }
        }
        assertEquals(List.of(), violations);
    }

    @Test
    void theApiProjectDeclaresNoImplementationDependencies() throws IOException {
        String build = Files.readString(root().resolve("api/build.gradle"));
        assertFalse(build.contains("folia-api") || build.contains("paper-api") || build.contains("spigot"),
                "the API artifact must not need the server API");
        assertFalse(Pattern.compile("^\\s*(implementation|api|compileOnly)\\s", Pattern.MULTILINE)
                .matcher(build).find(), "no compile dependencies in the API project");
        assertTrue(build.contains("verifyApiBoundary"), "the build-time boundary check is wired");
    }

    @Test
    void theRootBuildBundlesOnlyTheApiPackage() throws IOException {
        String build = Files.readString(root().resolve("build.gradle"));
        assertTrue(build.contains("implementation project(':api')"));
        assertTrue(build.contains("include 'com/tofemusic/api/v1/**'"));
    }

    // ------------------------------------------------------------------
    // Implementation side
    // ------------------------------------------------------------------

    @Test
    void onlyThePluginBootstrapReachesIntoTheBridge() throws IOException {
        Path main = root().resolve("src/main/java");
        List<String> violations = new ArrayList<>();
        for (Path file : javaFiles(main)) {
            String path = file.toString().replace('\\', '/');
            if (path.contains("/integration/") || path.endsWith("/TofeMusicPlugin.java")) {
                continue;
            }
            String text = Files.readString(file);
            if (text.contains("import com.tofemusic.integration.") || text.contains("import com.tofemusic.api.v1.")) {
                violations.add(main.relativize(file).toString());
            }
        }
        assertEquals(List.of(), violations,
                "modules, GUI and engine stay independent of the public API and the bridge");
    }

    // ------------------------------------------------------------------
    // Example plugin
    // ------------------------------------------------------------------

    @Test
    void theExamplePluginUsesThePublicApiOnly() throws IOException {
        Path sources = root().resolve("examples/example-plugin/src/main/java");
        List<Path> files = javaFiles(sources);
        assertFalse(files.isEmpty());
        List<String> violations = new ArrayList<>();
        for (Path file : files) {
            String text = Files.readString(file);
            Matcher matcher = IMPORT.matcher(text);
            while (matcher.find()) {
                String imported = matcher.group(2);
                if (imported.startsWith("com.tofemusic.") && !imported.startsWith(API_PACKAGE + ".")) {
                    violations.add(file.getFileName() + " imports " + imported);
                }
            }
            Matcher qualified = Pattern.compile("com\\.tofemusic\\.(?!api\\.v1\\b)[\\w.]+").matcher(text);
            while (qualified.find()) {
                violations.add(file.getFileName() + " references " + qualified.group());
            }
            for (String internal : INTERNAL_NAMES) {
                if (Pattern.compile("\\b" + internal + "\\b").matcher(text).find()) {
                    violations.add(file.getFileName() + " mentions " + internal);
                }
            }
        }
        assertEquals(List.of(), violations, "no direct engine or implementation access from the example");
    }

    @Test
    void theExampleBuildDependsOnTheApiNotThePlugin() throws IOException {
        Path project = root().resolve("examples/example-plugin");
        String build = Files.readString(project.resolve("build.gradle"));
        assertTrue(build.contains("compileOnly project(':api')"));
        assertFalse(build.contains("project(':')"), "the example must not see TofeMusic internals");
        assertFalse(Pattern.compile("^\\s*implementation\\s", Pattern.MULTILINE).matcher(build).find(),
                "the API is provided by TofeMusic at runtime, never shaded");
        String pluginYml = Files.readString(project.resolve("src/main/resources/plugin.yml"));
        assertTrue(pluginYml.contains("depend: [TofeMusic]"));
        assertTrue(pluginYml.contains("folia-supported: true"));
    }
}
