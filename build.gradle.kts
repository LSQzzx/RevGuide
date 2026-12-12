plugins {
    kotlin("jvm") version "2.1.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20" apply false
}
subprojects {
    repositories { mavenCentral(); google() }
    apply(plugin = "java-library")
    dependencies {
        if (name != "runtime") add("compileOnly", fileTree(rootProject.file(".deps/ghidra_12.1.2_PUBLIC/Ghidra")) { include("**/lib/*.jar") })
        add("testImplementation","org.junit.jupiter:junit-jupiter:5.11.4")
        add("testRuntimeOnly","org.junit.platform:junit-platform-launcher:1.11.4")
    }
    tasks.withType<Test>().configureEach { useJUnitPlatform() }
}
