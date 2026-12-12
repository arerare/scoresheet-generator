plugins {
    kotlin("jvm") version "2.5.0"
    kotlin("plugin.serialization") version "2.5.0"
    id("io.ktor.plugin") version "3.6.2"
}

group = "scoresheet"
version = "0.1.0"

application {
    mainClass.set("scoresheet.ApplicationKt")
}

kotlin {
    jvmToolchain(21)
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("io.ktor:ktor-server-core")
    implementation("io.ktor:ktor-server-netty")
    implementation("io.ktor:ktor-server-content-negotiation")
    implementation("io.ktor:ktor-serialization-kotlinx-json")
    implementation("io.ktor:ktor-server-status-pages")
    implementation("io.ktor:ktor-server-call-logging")
    implementation("org.apache.poi:poi-ooxml:6.0.0")
    implementation("ch.qos.logback:logback-classic:1.6.8")
    runtimeOnly("org.apache.logging.log4j:log4j-to-slf4j:2.26.1") // POI logs via Log4j API

    testImplementation(kotlin("test"))
    testImplementation("io.ktor:ktor-server-test-host")
    testImplementation("io.ktor:ktor-client-content-negotiation")
}

tasks.test {
    useJUnitPlatform()
}

ktor {
    fatJar {
        archiveFileName.set("scoresheet-generator.jar")
    }
}

// --- Frontend bundling ---------------------------------------------------------
// Builds the React app and puts it on the classpath under /static.
// Pass -PskipFrontend to skip (e.g. in Docker, where the frontend is built separately).
val frontendDir = rootProject.layout.projectDirectory.dir("frontend")
val skipFrontend = providers.gradleProperty("skipFrontend").isPresent

val npmCi by tasks.registering(Exec::class) {
    workingDir = frontendDir.asFile
    commandLine("npm", "ci")
    inputs.file(frontendDir.file("package-lock.json"))
    outputs.dir(frontendDir.dir("node_modules"))
}

val buildFrontend by tasks.registering(Exec::class) {
    dependsOn(npmCi)
    workingDir = frontendDir.asFile
    commandLine("npm", "run", "build")
    inputs.dir(frontendDir.dir("src"))
    inputs.files(frontendDir.file("index.html"), frontendDir.file("package.json"), frontendDir.file("vite.config.ts"))
    outputs.dir(frontendDir.dir("dist"))
}

tasks.processResources {
    if (!skipFrontend) {
        dependsOn(buildFrontend)
        from(frontendDir.dir("dist")) { into("static") }
    }
}
