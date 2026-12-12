plugins { kotlin("jvm"); id("org.jetbrains.kotlin.plugin.compose") }
dependencies {
    implementation(project(":ghidra-host"))
    implementation(project(":runtime"))
    implementation("org.jetbrains.compose.desktop:desktop-jvm-macos-arm64:1.8.2")
    implementation("org.jetbrains.compose.material:material-icons-core-desktop:1.7.3")
    implementation("org.jgrapht:jgrapht-core:1.5.2")
}
tasks.register<Sync>("stage") {
    from(configurations.runtimeClasspath, tasks.jar)
    into(rootProject.layout.buildDirectory.dir("lib"))
}
