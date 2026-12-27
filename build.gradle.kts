import org.jetbrains.intellij.platform.gradle.tasks.PrepareSandboxTask
import org.jetbrains.intellij.platform.gradle.tasks.VerifyPluginTask.FailureLevel

plugins {
    java
    id("org.jetbrains.intellij.platform") version "2.20.1"
}

group = "org.sqlcj"
version = "0.1.0"

/** An installed IntelliJ IDEA to build with, instead of downloading the oldest supported one. */
val idePath = providers.gradleProperty("idePath")

/** An installed IntelliJ IDEA to test and verify with, instead of the one the build uses. */
val testIdePath = providers.gradleProperty("testIdePath")
    .orElse(provider { intellijPlatform.platformPath.toString() })

val serverJar = layout.projectDirectory.file("server/sqlcj-language-server.jar")

repositories {
    mavenCentral()

    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    intellijPlatform {
        if (idePath.isPresent) {
            local(idePath)
        } else {
            intellijIdea("2026.1.4")
        }

        pluginVerifier()
    }
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release = 21
    options.encoding = "UTF-8"
    options.compilerArgs.add("-Xlint:all,-processing,-classfile,-serial")
}

intellijPlatform {
    sandboxContainer = layout.buildDirectory.dir("idea-sandbox")
    buildSearchableOptions = false
    instrumentCode = false

    pluginConfiguration {
        ideaVersion {
            sinceBuild = "261.26222"
            untilBuild = provider { null }
        }
    }

    pluginVerification {
        // Without it, the verifier downloads every plugin the IDE could need, about 2 GB.
        freeArgs = listOf("-offline")
        failureLevel = FailureLevel.ALL

        ides {
            local(testIdePath)
        }
    }
}

tasks.withType<PrepareSandboxTask>().configureEach {
    val jar = serverJar.asFile

    // Not in lib, where the IDE would load its classes.
    from(jar) {
        into(pluginName.map { "$it/server" })
    }

    from(files("LICENSE", "NOTICE")) {
        into(pluginName)
    }

    doFirst {
        if (!jar.isFile) {
            throw GradleException(
                "The sqlcj language server is missing. Build it in the sqlcj repository and copy it:\n" +
                    "mkdir -p ${jar.parent}\n" +
                    "cp ../sqlcj/sqlcj-language-server/target/sqlcj-language-server-*.jar $jar"
            )
        }
    }
}

tasks.verifyPlugin {
    // Instead of a directory in the user's home.
    systemProperty("plugin.verifier.home.dir", layout.buildDirectory.dir("pluginVerifier").get().asFile)
}

// The trial: a copy of the sample with its generated code, in an IDE with directories of its own.

val trial = layout.buildDirectory.dir("trial")

val prepareTrial = tasks.register<Sync>("prepareTrial") {
    from("sample")
    into(trial.map { it.dir("sample") })
}

val generateTrial = tasks.register<JavaExec>("generateTrial") {
    dependsOn(prepareTrial)
    classpath(serverJar)
    mainClass = "org.sqlcj.Main"
    args("generate", "--config", trial.get().file("sample/sqlcj.yaml").asFile)
}

tasks.runIde {
    dependsOn(generateTrial)

    val home = trial.get().dir("home").asFile

    environment("HOME", home)
    environment("XDG_CONFIG_HOME", home.resolve(".config"))
    environment("XDG_CACHE_HOME", home.resolve(".cache"))
    environment("XDG_DATA_HOME", home.resolve(".local/share"))
    systemProperty("user.home", home)
    systemProperty("java.util.prefs.userRoot", home)
    args(trial.get().dir("sample").asFile)

    doFirst {
        home.mkdirs()
    }
}

// The tests: a plain JVM starts the real IDE with the packaged plugin and a second one that drives it.

val ideDriver = sourceSets.create("ideDriver") {
    compileClasspath += sourceSets.main.get().compileClasspath + sourceSets.main.get().output
}

val ideDriverJar = tasks.register<Jar>("ideDriverJar") {
    archiveBaseName = "sqlcj-ide-driver"
    // Without the resources, where the IntelliJ Platform's Gradle plugin has put sqlcj's descriptor.
    from(ideDriver.output.classesDirs)
    from("src/ideDriver/plugin.xml") {
        into("META-INF")
    }
}

val ideTestPlugins = tasks.register<Sync>("ideTestPlugins") {
    from(zipTree(tasks.buildPlugin.flatMap { it.archiveFile }))
    from(ideDriverJar) {
        into("sqlcj-ide-driver/lib")
    }
    into(layout.buildDirectory.dir("ide-test/plugins"))
}

testing {
    suites {
        register<JvmTestSuite>("ideTest") {
            useJUnitJupiter("6.1.3")

            dependencies {
                implementation("com.google.code.gson:gson:2.13.2")
            }

            targets.configureEach {
                testTask {
                    inputs.files(ideTestPlugins)
                    inputs.dir("sample")
                    // Three at once are too many for a small machine.
                    systemProperty(
                        "junit.jupiter.execution.parallel.config.fixed.parallelism",
                        if (Runtime.getRuntime().availableProcessors() < 8) 1 else 3
                    )
                    systemProperty("sqlcj.test.ide", testIdePath.get())
                    systemProperty("sqlcj.test.plugins", ideTestPlugins.get().destinationDir)
                    systemProperty("sqlcj.test.sample", file("sample"))
                    systemProperty("sqlcj.test.logs", layout.buildDirectory.dir("ide-test/logs").get().asFile)
                    testLogging {
                        events("passed", "failed")
                        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                        showStandardStreams = true
                    }
                }
            }
        }
    }
}

tasks.check {
    dependsOn(testing.suites.named("ideTest"))
}
