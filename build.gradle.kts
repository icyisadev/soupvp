plugins {
    java
    id("com.gradleup.shadow") version "8.3.6"
}

group = "com.icy"
version = "1.0.0" // keep in sync with plugin.yml

repositories {
    mavenCentral()
    maven("https://hub.spigotmc.org/nexus/content/repositories/snapshots/")
    maven("https://us-central1-maven.pkg.dev/mw-lunarclient-maven-repo/public")
}

dependencies {
    compileOnly("org.spigotmc:spigot-api:1.8.8-R0.1-SNAPSHOT") {
        exclude(group = "net.md-5", module = "bungeecord-chat") // no longer hosted, not used
    }
    compileOnly("io.netty:netty-all:4.0.23.Final") // part of every 1.8 server
    // Lunar Client (Apollo-Bukkit provides these at runtime; optional)
    compileOnly("com.lunarclient:apollo-api:1.3.0")
    compileOnly("net.kyori:adventure-api:4.24.0")
    compileOnly("net.kyori:adventure-text-serializer-legacy:4.24.0")

    // SQLite's driver is already in every 1.7 / 1.8 server jar; MySQL's there is too old for MySQL 8.
    implementation("com.mysql:mysql-connector-j:8.4.0") {
        exclude(group = "com.google.protobuf")
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

tasks {
    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.release.set(21)
    }
    shadowJar {
        archiveFileName.set("Soup-${project.version}.jar")
        relocate("com.mysql", "com.icy.soup.libs.mysql")
        exclude("META-INF/services/java.sql.Driver")
    }
    jar {
        archiveClassifier.set("plain")
    }
    build {
        dependsOn(shadowJar)
    }
}
