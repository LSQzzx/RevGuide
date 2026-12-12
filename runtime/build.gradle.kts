plugins { kotlin("jvm") }
dependencies {
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation("org.xerial:sqlite-jdbc:3.49.1.0")
    implementation("io.ktor:ktor-client-cio:3.1.3")
    implementation("com.knuddels:jtokkit:1.1.0")
}
