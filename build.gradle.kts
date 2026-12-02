val hikariVersion = "7.1.0"

plugins {
    id("java-library")
    id("com.gradleup.shadow") version "9.6.1"
    id("xyz.jpenilla.run-paper") version "3.1.0"
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.opencollab.dev/main/")
    maven("https://maven.enginehub.org/repo/")
}

val modern: SourceSet by sourceSets.creating {
    compileClasspath += sourceSets.main.get().output
}

configurations[modern.compileClasspathConfigurationName].attributes {
    attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 25)
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT")
    modern.compileOnlyConfigurationName("io.papermc.paper:paper-api:26.3.build.248-stable")
    compileOnly("org.geysermc.floodgate:api:2.2.5-SNAPSHOT")
    compileOnly("com.zaxxer:HikariCP:$hikariVersion")
    compileOnly("com.fastasyncworldedit:FastAsyncWorldEdit-Core:2.16.2") { isTransitive = false }
    compileOnly("com.sk89q.worldedit:worldedit-core:7.3.0") { isTransitive = false }
    compileOnly("org.enginehub.lin-bus:lin-bus-tree:0.2.0") { isTransitive = false }
    compileOnly("org.enginehub.lin-bus:lin-bus-common:0.2.0") { isTransitive = false }
    compileOnly("com.sk89q.worldedit:worldedit-bukkit:7.3.0") { isTransitive = false }
    implementation("org.bstats:bstats-bukkit:3.2.1")

    testImplementation("io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT")
    testImplementation("org.xerial:sqlite-jdbc:3.49.1.0")
    testImplementation("com.zaxxer:HikariCP:$hikariVersion")
    testImplementation("com.mysql:mysql-connector-j:9.2.0")
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testRuntimeOnly(modern.output)
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

tasks {
    named<JavaCompile>(modern.compileJavaTaskName) {
        javaCompiler = project.javaToolchains.compilerFor { languageVersion = JavaLanguageVersion.of(25) }
        options.release = 22
    }

    runServer {
        minecraftVersion("26.3")
        jvmArgs("-Xms2G", "-Xmx2G")
    }

    processResources {
        val props = mapOf("version" to version, "hikariVersion" to hikariVersion)
        inputs.properties(props)
        filesMatching("plugin.yml") {
            expand(props)
        }
    }

    test {
        useJUnitPlatform()
        javaLauncher = project.javaToolchains.launcherFor {
            languageVersion = JavaLanguageVersion.of(providers.gradleProperty("testJava").getOrElse("21").toInt())
        }
    }

    jar {
        archiveClassifier.set("plain")
    }

    shadowJar {
        archiveClassifier.set("")
        from(modern.output)
        relocate("org.bstats", "${project.group}.exProtect.bstats")
    }

    assemble {
        dependsOn(shadowJar)
    }
}
