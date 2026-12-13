# Build and verification

Target macOS arm64 with Xcode Command Line Tools and an installed JDK 21. Gradle 8.14.3 is pinned. Run commands from the repository root.

```sh
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
scripts/prepare
scripts/run
```

Pass an existing official ghidra_12.1.2_PUBLIC_20260605.zip to scripts/prepare to skip downloading. The script verifies SHA-256, unpacks to .deps and compiles the ARM64 decompiler and both GNU demanglers. It leaves external installations untouched. Gradle resolves the application dependencies on first use.

```sh
./gradlew test
scripts/smoke
scripts/check
scripts/package
scripts/dmg
scripts/verify-image
```

scripts/smoke opens a real window using an isolated temporary home. scripts/check also builds three cross-format fixtures with rust-lld. Set LLD to an equivalent multi-flavor linker if the default Rust stable arm64 toolchain is unavailable. All fixtures come from fixtures/demo.c. The full test uses deterministic controller decisions, verifies code references, edits a function, applies and checks DemoHeader, reopens an immutable checkpoint and forks an independent program. The verify-image test mounts the built image read-only and runs the checks using only the packaged JVM and binaries.

To opt into real-model integration, start an OpenAI-compatible server on 127.0.0.1:18851 with model alias revtest and no key, then run REV_MODEL=1 scripts/smoke. This sends only the bundled fixture context to that endpoint. The integration test has a timeout. Production sessions have no step cap. REV_SHOT can point to a PNG for a local screenshot of the test window.

Packaging creates an ad-hoc signed app for local use. The output contains the engine, JVM and app dependencies. The image and its digest live in dist. Verify using shasum -a 256 -c dist/RevGuide-1.4.3-arm64.dmg.sha256.

The desktop pipeline tests side questions with a loopback text-only HTTP fixture in the temporary workspace. It simulates a wheel event on the report, hovers an earlier timeline node and clicks its question action while the main cursor stays put. The restart pass verifies the stored response. To run just the side question with a real local model in the pipeline, start a compatible text server at 127.0.0.1:18851 with alias revtest and no key, then use REV_PIPELINE=1 REV_SIDE_MODEL=1 scripts/smoke. This sends the compiled teaching example, not a production workspace. REV_GUIDE_PREVIEW can point to an existing directory to render isolated component previews.

The second JVM of scripts/check dispatches wheel input to the actual mounted report card after opening an immutable history step. The smoke suite checks that a single wheel event produces one displacement at the center and in the margin. Keep this check alongside the offscreen Compose test, which cannot validate Swing event routing.

The report, walkthrough and side conversations share the blocks and inline formatting in Reading.kt. Keep the report as a lazy list of blocks and use one sidebar item per conversation turn. The sidebar smoke test sends wheel events over a narrow walkthrough. With REV_GUIDE_PREVIEW set, compare Walkthrough, GuideNarrow, SideStart, SideQuestion and SideNarrow with Reading.
