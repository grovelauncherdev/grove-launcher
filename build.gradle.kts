plugins {
    java
    application
    alias(libs.plugins.shadow)
}

group = "gg.grove"
version = "0.2.0"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(libs.jackson.databind)
    implementation(libs.jackson.jsr310)
    implementation(libs.slf4j.api)
    runtimeOnly(libs.logback.classic)

    implementation(libs.java.keyring)
    implementation(libs.jcef.maven)
    implementation(libs.commons.compress)
    implementation(libs.commons.io)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.assertj.core)
    testImplementation(libs.mockwebserver)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    mainClass = "gg.grove.launcher.Bootstrap"
    applicationDefaultJvmArgs = listOf("-Dfile.encoding=UTF-8")
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.release = 21
    options.compilerArgs.add("-parameters")
}

tasks.test {
    useJUnitPlatform()
    systemProperty("file.encoding", "UTF-8")
}

tasks.shadowJar {
    archiveClassifier = "all"
    mergeServiceFiles()
    manifest {
        attributes("Main-Class" to application.mainClass.get())
    }
}

tasks.register<JavaExec>("authDemo") {
    group = "application"
    description = "Runs the account and sign-in subsystem from the terminal."
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass = "gg.grove.launcher.tools.AuthDemo"
    standardInput = System.`in`
    jvmArgs("-Dfile.encoding=UTF-8")
}
