package org.sqlcj.intellij;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;

/** Runs each scenario of the driver in a start of the real IDE, with the packaged plugin. */
@Execution(ExecutionMode.CONCURRENT)
class PluginTest {

    @Test
    void project() throws Exception {
        try (IdeStart start = new IdeStart("project")) {
            start.generate();
            start.writeProjectSettings(start.fakeJava(), start.corruptJar());
            writeRepositoryByHand(start.project());

            start.run();

            assertFalse(start.fakeJavaRan());
        }
    }

    @Test
    void plainText() throws Exception {
        try (IdeStart start = new IdeStart("plainText")) {
            start.generate();
            writeRepositoryByHand(start.project());
            Files.writeString(
                start.config().resolve("disabled_plugins.txt"),
                "com.intellij.database\norg.jetbrains.plugins.textmate\n"
            );

            start.run();
        }
    }

    @Test
    void untrusted() throws Exception {
        try (IdeStart start = new IdeStart("untrusted", "-Didea.trust.headless.disabled=false")) {
            start.generate();
            start.writeApplicationSettings(start.fakeJava(), Path.of(""));

            start.run();

            assertFalse(start.fakeJavaRan());
        }
    }

    @Test
    void laterConfiguration() throws Exception {
        try (IdeStart start = new IdeStart("laterConfiguration")) {
            Files.move(start.project().resolve("sqlcj.yaml"), start.project().resolve("later.yaml"));

            start.run();
        }
    }

    @Test
    void laterModule() throws Exception {
        try (IdeStart start = new IdeStart("laterModule")) {
            start.removeModule();

            start.run();
        }
    }

    @Test
    void brokenServer() throws Exception {
        try (IdeStart start = new IdeStart("brokenServer")) {
            start.writeApplicationSettings(Path.of(""), start.corruptJar());

            start.run();
        }
    }

    private static void writeRepositoryByHand(Path project) throws Exception {
        Path directory = Files.createDirectories(project.resolve("src/main/java/com/example/app/repositories"));

        Files.writeString(directory.resolve("OrderRepository.java"), """
            package com.example.app.repositories;

            public class OrderRepository {

                public void findUserByEmail(String email) {
                }
            }
            """);
    }
}
