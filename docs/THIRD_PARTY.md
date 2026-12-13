# RevGuide dependency inventory

- Ghidra 12.1.2, revision c0f584b, is bundled under engine. Its LICENSE, licenses, module declarations, GPL directory and component sources are retained. RevGuide uses a separate launcher and adjusts the CodeBrowser template in memory. It does not modify the Ghidra engine source. Release archive and build sources are available at https://github.com/NationalSecurityAgency/ghidra/releases/tag/Ghidra_12.1.2_build
- The two GNU demangler processes are separate executables. Their license and corresponding source are included in engine/GPL/DemanglerGnu. See native for the build commands. The ARM64 decompiler is compiled from engine/Ghidra/Features/Decompiler/src/decompile/cpp using clang and macOS zlib.
- OpenJDK 21 runtime notices are in Contents/runtime/Contents/Home/legal. Release builds use Eclipse Temurin 21 from https://adoptium.net/temurin/releases/?version=21 . Local builds may use Homebrew openjdk@21. The GPL and Classpath Exception apply as specified by OpenJDK.
- Kotlin, Compose Multiplatform, Kotlinx coroutines, serialization, atomicfu, Ktor and AndroidX are distributed under Apache-2.0. Skiko packages Skia. See the respective JAR notices and https://github.com/JetBrains/skiko and https://skia.googlesource.com/skia/+/main/LICENSE .
- SQLite JDBC is provided by Xerial. See https://github.com/xerial/sqlite-jdbc . SQLite is public domain. SLF4J uses the MIT license.
- JGraphT 1.5.2, JHeaps and Apfloat are distributed as unmodified, replaceable jars in lib. Refer to their upstream terms and source at https://github.com/jgrapht/jgrapht , https://github.com/d-michail/jheaps and https://github.com/mtommila/apfloat .
- The exact runtime jar versions accompany the installation in lib. The model and model server are not included.
- JTokkit 1.1.0 (MIT), https://github.com/knuddelsgmbh/jtokkit , bundles the offline o200k_base vocabulary used for budget estimates.

### JTokkit

MIT License

Copyright (c) 2023 Knuddels, Philip Müller

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
