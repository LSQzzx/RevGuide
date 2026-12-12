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

// The bundle and Ghidra's runtime icon provider consume the same generated artwork.
val iconSet = layout.buildDirectory.dir("icons/RevGuide.iconset")
val renderIcons by tasks.registering(Exec::class) {
    val renderer = rootProject.file("scripts/icon.swift")
    inputs.file(renderer)
    outputs.dir(iconSet)
    doFirst { iconSet.get().asFile.mkdirs() }
    commandLine("xcrun","swift",renderer,iconSet.get().asFile)
}
tasks.processResources {
    from(renderIcons) { into("rev/icons") }
}
