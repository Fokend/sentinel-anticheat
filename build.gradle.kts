plugins {
    java
}

group = "dev.fokend"
version = "1.0.1"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.4-R0.1-SNAPSHOT")

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}


tasks.test {
    useJUnitPlatform()
    systemProperty("sim.seed0", System.getProperty("sim.seed0") ?: "0")
    testLogging {
        events("passed", "failed", "skipped")
        showStandardStreams = true
    }
}
