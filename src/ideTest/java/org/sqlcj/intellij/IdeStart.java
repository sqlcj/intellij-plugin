package org.sqlcj.intellij;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * One headless start of the IDE with a copy of the sample project. It gets an
 * empty environment and directories of its own, so it neither sees nor changes
 * what the user's IDE has.
 */
final class IdeStart implements AutoCloseable {

    private static final Path IDE = directory("ide");
    private static final int TIME_LIMIT_SECONDS = 300;
    private static final String OS = System.getProperty("os.name");
    private static final boolean WINDOWS = OS.startsWith("Windows");
    private static final boolean MAC = OS.startsWith("Mac");

    private final String scenario;
    private final List<String> options;
    private final Path directory = createDirectory();
    private final Path home = Files.createDirectory(directory.resolve("home"));
    private final Path plugins = directory.resolve("plugins");

    IdeStart(String scenario, String... options) throws IOException {
        this.scenario = scenario;
        this.options = List.of(options);

        copy(directory("sample"), project());
        copy(directory("plugins"), plugins);
        Files.createDirectory(config());
    }

    /**
     * Short, because the IDE creates sockets in it, and the path of a socket is
     * limited. The directory that macOS gives is too long. The real path, because
     * the IDE compares paths.
     */
    private static Path createDirectory() throws IOException {
        return Files.createTempDirectory(Path.of(MAC ? "/tmp" : System.getProperty("java.io.tmpdir")), "sqlcj-")
            .toRealPath();
    }

    private static Path directory(String name) {
        return Path.of(System.getProperty("sqlcj.test." + name));
    }

    Path project() {
        return directory.resolve("project");
    }

    Path config() {
        return directory.resolve("config");
    }

    /** Leaves the project as it is before the first import of its build. */
    void removeModule() throws IOException {
        Files.delete(project().resolve("sample.iml"));
        delete(project().resolve(".idea"));
    }

    /** Generates the project's code with the compiler in the plugin's JAR. */
    void generate() throws Exception {
        Process process = new ProcessBuilder(
            Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-cp",
            plugins.resolve("sqlcj/server/sqlcj-language-server.jar").toString(),
            "org.sqlcj.Main",
            "generate",
            "--config",
            project().resolve("sqlcj.yaml").toString()
        ).inheritIO().start();

        assertEquals(0, process.waitFor());
    }

    /** The home directory of a Java that only leaves a trace of its run. */
    Path fakeJava() throws Exception {
        Path home = directory.resolve("fake");
        Path bin = Files.createDirectories(home.resolve("bin"));

        if (WINDOWS) {
            compileFakeJava(bin.resolve("java.exe"));
        } else {
            Path java = Files.writeString(bin.resolve("java"), "#!/bin/sh\ntouch '%s'\n".formatted(trace()));

            Files.setPosixFilePermissions(java, PosixFilePermissions.fromString("rwx------"));
        }

        return home;
    }

    /** Windows runs no script under the name java.exe, but every Windows has this compiler. */
    private void compileFakeJava(Path java) throws Exception {
        Path source = Files.writeString(directory.resolve("java.cs"), """
            class Java {
                static void Main() {
                    System.IO.File.WriteAllText(@"%s", "");
                }
            }
            """.formatted(trace()));
        Process compiler = new ProcessBuilder(
            System.getenv("SystemRoot") + "\\Microsoft.NET\\Framework64\\v4.0.30319\\csc.exe",
            "/nologo",
            "/out:" + java,
            source.toString()
        ).inheritIO().start();

        assertEquals(0, compiler.waitFor());
    }

    boolean fakeJavaRan() {
        return Files.exists(trace());
    }

    private Path trace() {
        return directory.resolve("trace");
    }

    Path corruptJar() throws IOException {
        return Files.writeString(directory.resolve("corrupt.jar"), "not a JAR");
    }

    void writeApplicationSettings(Path javaHome, Path serverJar) throws IOException {
        writeSettings(config().resolve("options"), "application", javaHome, serverJar);
    }

    /** What the settings would be if a project had them. */
    void writeProjectSettings(Path javaHome, Path serverJar) throws IOException {
        writeSettings(project().resolve(".idea"), "project", javaHome, serverJar);
    }

    private static void writeSettings(Path directory, String owner, Path javaHome, Path serverJar)
        throws IOException {
        String settings = """
            <%1$s version="4">
              <component name="Sqlcj">
                <option name="javaHome" value="%2$s" />
                <option name="serverJar" value="%3$s" />
              </component>
            </%1$s>
            """;

        Files.createDirectories(directory);
        Files.writeString(directory.resolve("sqlcj.xml"), settings.formatted(owner, javaHome, serverJar));
    }

    /** Runs the scenario, and fails when it does or takes too long. */
    void run() throws Exception {
        Path result = directory.resolve("result");
        Path output = directory.resolve("output");
        ProcessBuilder builder = new ProcessBuilder(
            command(List.of("sqlcjTest", scenario, project().toString(), result.toString()))
        ).directory(directory.toFile()).redirectErrorStream(true).redirectOutput(output.toFile());

        builder.environment().clear();
        builder.environment().putAll(environment());

        Process process = builder.start();

        try {
            boolean ended = process.waitFor(TIME_LIMIT_SECONDS, TimeUnit.SECONDS);

            assertEquals(
                "passed",
                Files.exists(result)
                    ? Files.readString(result)
                    : "The IDE %s and printed:%n%s".formatted(
                        ended ? "ended with " + process.exitValue() : "took too long",
                        end(output)
                    )
            );
        } finally {
            kill(process);
            keepLogs(output);
        }
    }

    /** The last part of a file, which is enough to see why an IDE ended. */
    private static String end(Path file) throws IOException {
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);

        return text.substring(Math.max(0, text.length() - 3_000));
    }

    /**
     * The command that the IDE describes in its product-info.json. Its launcher
     * runs the same one, but on macOS it ends without a word in a test.
     */
    private List<String> command(List<String> arguments) throws IOException {
        Path description = IDE.resolve(MAC ? "Resources/product-info.json" : "product-info.json");
        JsonObject launch = JsonParser.parseString(Files.readString(description))
            .getAsJsonObject()
            .getAsJsonArray("launch")
            .get(0)
            .getAsJsonObject();
        List<String> command = new ArrayList<>();

        command.addAll(Files.readAllLines(description.resolveSibling(launch.get("vmOptionsFilePath").getAsString())));
        command.removeIf(String::isBlank);

        for (JsonElement argument : launch.getAsJsonArray("additionalJvmArguments")) {
            command.add(
                argument.getAsString()
                    .replace("$APP_PACKAGE/Contents", IDE.toString())
                    .replace("$IDE_HOME", IDE.toString())
                    .replace("%IDE_HOME%", IDE.toString())
            );
        }

        command.add("-Djava.awt.headless=true");
        // The IDE then keeps every message between it and the server.
        command.add("-Didea.log.trace.categories=#com.intellij.platform.lsp");
        command.add("-Duser.home=" + home);
        command.add("-Djava.util.prefs.userRoot=" + home);

        for (String name : List.of("config", "system", "plugins", "log")) {
            command.add("-Didea.%s.path=%s".formatted(name, directory.resolve(name)));
        }

        command.addAll(options);
        command.add("-cp");
        command.add(
            launch.getAsJsonArray("bootClassPathJarNames")
                .asList()
                .stream()
                .map(jar -> IDE.resolve("lib").resolve(jar.getAsString()).toString())
                .collect(Collectors.joining(File.pathSeparator))
        );
        command.add(launch.get("mainClass").getAsString());
        command.addAll(arguments);

        // In a file, because the command is too long for Windows.
        Path file = Files.write(
            directory.resolve("arguments"),
            command.stream().map(part -> '"' + part.replace("\\", "\\\\").replace("\"", "\\\"") + '"').toList()
        );

        return List.of(
            description.resolveSibling(launch.get("javaExecutablePath").getAsString()).toString(),
            "@" + file
        );
    }

    private Map<String, String> environment() throws IOException {
        Map<String, String> environment = new HashMap<>();

        environment.put("HOME", home.toString());

        if (WINDOWS) {
            // Without the first one, a program does not even start.
            environment.put("SystemRoot", System.getenv("SystemRoot"));
            environment.put("PATH", System.getenv("SystemRoot") + "\\System32");
            environment.put("TEMP", home.toString());
            environment.put("TMP", home.toString());
            environment.put("USERPROFILE", home.toString());
            environment.put("APPDATA", home.toString());
            environment.put("LOCALAPPDATA", home.toString());

            return environment;
        }

        environment.put("PATH", "/usr/bin:/bin");
        environment.put("LANG", MAC ? "en_US.UTF-8" : "C.UTF-8");

        if (!MAC) {
            environment.put("XDG_CONFIG_HOME", home.resolve(".config").toString());
            environment.put("XDG_CACHE_HOME", home.resolve(".cache").toString());
            environment.put("XDG_DATA_HOME", home.resolve(".local/share").toString());
            environment.put("XDG_STATE_HOME", home.resolve(".local/state").toString());
            environment.put("XDG_CONFIG_DIRS", home.resolve("etc").toString());
            environment.put("XDG_DATA_DIRS", home.resolve("share").toString());
            // Without a directory of its own for sockets, the IDE finds the desktop's.
            environment.put(
                "XDG_RUNTIME_DIR",
                Files.createDirectory(
                    directory.resolve("run"),
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
                ).toString()
            );
        }

        return environment;
    }

    private static void kill(Process process) {
        List<ProcessHandle> tree = Stream.concat(process.descendants(), Stream.of(process.toHandle())).toList();

        tree.forEach(ProcessHandle::destroyForcibly);
        // Windows deletes no file that a process still has open.
        tree.forEach(ended -> ended.onExit().join());
    }

    private void keepLogs(Path output) throws IOException {
        Path logs = Files.createDirectories(directory("logs").resolve(scenario));

        for (Path file : List.of(output, directory.resolve("log/idea.log"))) {
            if (Files.exists(file)) {
                Files.copy(file, logs.resolve(file.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            }
        }

        Path messages = directory.resolve("log/language-services");

        if (Files.exists(messages)) {
            Path target = logs.resolve("messages");

            if (Files.exists(target)) {
                delete(target);
            }

            copy(messages, target);
        }
    }

    @Override
    public void close() throws IOException {
        delete(directory);
    }

    private static void delete(Path tree) throws IOException {
        Files.walkFileTree(tree, new SimpleFileVisitor<>() {

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path visited, IOException e) throws IOException {
                Files.delete(visited);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void copy(Path source, Path target) throws IOException {
        try (Stream<Path> files = Files.walk(source)) {
            for (Path file : files.toList()) {
                Files.copy(file, target.resolve(source.relativize(file).toString()));
            }
        }
    }
}
