plugins {
    java
    id("xyz.jpenilla.run-paper") version "3.1.0"
}

group = "dev.bloomie"
version = property("pluginVersion") as String

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.helpch.at/releases/")
}

dependencies {
    // the oldest supported version, so nothing newer can be used by accident
    compileOnly("io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT")
    compileOnly("io.netty:netty-transport:4.1.118.Final") // the one of the server
    compileOnly("me.clip:placeholderapi:2.12.3") { isTransitive = false }

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.mockbukkit.mockbukkit:mockbukkit-v1.21:4.116.3")
    testImplementation("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testRuntimeOnly("io.netty:netty-transport:4.1.118.Final")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

tasks {
    withType<JavaCompile> {
        options.encoding = "UTF-8"
        options.release = 21
    }

    compileJava {
        options.compilerArgs.addAll(listOf("-Xlint:all,-processing,-classfile", "-Werror"))
    }

    processResources {
        val properties = mapOf("version" to project.version)
        inputs.properties(properties)
        filesMatching("plugin.yml") { expand(properties) }
    }

    test {
        useJUnitPlatform()
        // MockBukkit skips a test that needs something it does not have, which would go unnoticed
        afterTest(KotlinClosure2({ test: TestDescriptor, result: TestResult ->
            if (result.resultType == TestResult.ResultType.SKIPPED) throw GradleException("$test was skipped")
        }))
    }

    jar {
        from("LICENSE")
        // what it uses of the server has Mojang's names already, so Paper has nothing to remap when it starts
        manifest { attributes("paperweight-mappings-namespace" to "mojang") }
    }

    runServer {
        minecraftVersion("1.21.11")
    }
}
