package com.tofemusic.integration;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The developer documentation exists and its Java examples use public
 * contracts only: every TofeMusic import is a type that exists in the API
 * module. (The complete examples are compiled as the example plugin.)
 */
class ApiDocumentationTest {

    private static final List<String> DOCUMENTS = List.of("API.md", "API_INDIVIDUAL.md", "API_GROUP.md",
            "API_DEFAULT_MUSIC.md", "API_THREAD_SAFETY.md", "API_VERSIONING.md", "EXTERNAL_PLUGIN_SETUP.md");
    private static final Pattern JAVA_BLOCK = Pattern.compile("```java\\n(.*?)```", Pattern.DOTALL);
    private static final Pattern IMPORT = Pattern.compile("import\\s+(com\\.tofemusic\\.[\\w.]+);");

    @Test
    void everyApiDocumentExistsAndHasJavaExamples() throws IOException {
        Path docs = PublicApiBoundaryTest.root().resolve("docs");
        int blocks = 0;
        for (String name : DOCUMENTS) {
            Path file = docs.resolve(name);
            assertTrue(Files.isRegularFile(file), "missing " + file);
            Matcher matcher = JAVA_BLOCK.matcher(Files.readString(file).replace("\r\n", "\n"));
            while (matcher.find()) {
                blocks++;
            }
        }
        assertTrue(blocks >= 10, "the API docs carry Java examples: " + blocks);
    }

    @Test
    void documentedImportsArePublicApiTypesThatExist() throws IOException {
        Path root = PublicApiBoundaryTest.root();
        Path apiSources = root.resolve("api/src/main/java");
        List<String> violations = new ArrayList<>();
        for (String name : DOCUMENTS) {
            String text = Files.readString(root.resolve("docs").resolve(name)).replace("\r\n", "\n");
            Matcher block = JAVA_BLOCK.matcher(text);
            while (block.find()) {
                Matcher imports = IMPORT.matcher(block.group(1));
                while (imports.find()) {
                    String imported = imports.group(1);
                    if (!imported.startsWith("com.tofemusic.api.v1.")) {
                        violations.add(name + " imports internal " + imported);
                        continue;
                    }
                    Path source = apiSources.resolve(imported.replace('.', '/') + ".java");
                    if (!Files.isRegularFile(source)) {
                        violations.add(name + " imports unknown " + imported);
                    }
                }
            }
        }
        assertEquals(List.of(), violations);
    }
}
