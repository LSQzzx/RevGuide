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

Packaging creates an ad-hoc signed app for local use. The output contains the engine, JVM and app dependencies. The image and its digest live in dist. Verify with scripts/verify-image or run shasum -a 256 -c on the checksum file inside dist.

The desktop pipeline tests side questions with a loopback text-only HTTP fixture in the temporary workspace. It simulates a wheel event on the report, verifies that the timeline title disappears on the first frame after leaving a dot and clicks the standalone step question button without moving the main cursor. The restart pass verifies the stored response. To run just the side question with a real local model in the pipeline, start a compatible text server at 127.0.0.1:18851 with alias revtest and no key, then use REV_PIPELINE=1 REV_SIDE_MODEL=1 scripts/smoke. This sends the compiled teaching example, not a production workspace. REV_GUIDE_PREVIEW can point to an existing directory to render isolated component previews.

The second JVM of scripts/check dispatches wheel input to the actual mounted report card after opening an immutable history step. The smoke suite checks that a single wheel event produces one displacement at the center and in the margin. Keep this check alongside the offscreen Compose test, which cannot validate Swing event routing.

The report, walkthrough and side conversations share the blocks and inline formatting in Reading.kt. Keep the report as a lazy list of blocks and use one sidebar item per conversation turn. The sidebar smoke test sends wheel events over a narrow walkthrough. With REV_GUIDE_PREVIEW set, compare Walkthrough, GuideNarrow, SideStart, SideQuestion and SideNarrow with Reading.

## GitHub Releases

The macOS Release workflow runs for a newly created stable version tag such as `v1.4.4`. A regular branch push, a pull request or a prerelease tag does not publish an installer. Tag a tested commit already on the remote main branch. The job verifies the tag format and ancestry before downloading Ghidra. The first version component must be positive for macOS packaging.

```sh
git switch main
git push origin main
git tag -a v1.4.5 -m "RevGuide 1.4.5"
git push origin v1.4.5
```

Use the next unused version and push a single release tag. The workflow runs on a macOS 15 ARM64 runner, installs JDK 21, verifies the Ghidra archive, builds native helpers and fixtures, runs tests, builds the app and checks the mounted disk image. Only then does GitHub CLI publish the DMG and SHA-256 file using the job token. No developer token or model key is required. The installer uses an ad-hoc signature and has no Apple notarization.

For local packaging, scripts/version reads the latest reachable stable tag. Set `REV_TAG=v1.4.5` for a candidate or a source archive without Git metadata. Set `REV_APP_DIR` to a separate output directory if the standard app is running. Keep both variables consistent through package, dmg and verify-image. Run the checksum command in the same directory as the downloaded files. For a transient runner failure, rerun the failed job on the same commit. For a code fix, use a new patch tag. Inspect draft releases before retrying an interrupted upload.

## Motion checks

Run `REV_MOTION=1 scripts/check` on an idle Mac with a visible desktop. To capture intermediate and settled frames, create a directory under build and pass its absolute path in `REV_GUIDE_PREVIEW`. The run uses an isolated workspace and a compiled fixture. Leave the window size and display scale unchanged across measurements.

MotionCheck warms up two toggles, then times six more at 450 ms intervals. It records distinct painted divider positions, native resize events, intervals between changed positions including the first movement and total EDT CPU time. It interrupts both drawers and checks their settled widths. These are application measurements, not display refresh or GPU presentation times. The separate range benchmark compares prefix copying with binary search over identical sorted indices and cursors. It excludes report layout, export and model calls.

## Wheel profiling

Run `REV_SCROLL_PROFILE=1 scripts/check` on the same desktop and display scale for both builds. On the restart pass the compiled fixture receives 192 precise wheel events per panel, spaced 8.33 ms apart with a direction change every 24 events. The first 48 events warm up the view. The trace records median paint cost, intervals between paint completions covering the cursor, and time from scheduled input to EDT dispatch. Overlay-only frames are excluded. Keep other work off the test machine when comparing results. These timings include scheduler noise and do not measure display FPS.

## Narrow-window regression

Use `REV_NARROW=1 scripts/check` to start the fixture in a 1024 × 740 window. This setting applies only to smoke launches. Check for `PAIR top two OK`, `MANUAL DIVIDER OK`, `DUAL VIEW OK` and `RESTART OK`. When upgrading Ghidra, verify the native divider class against the bundled Docking source.

## Minimize and resume

On a logged-in macOS desktop run `REV_MINIMIZE=1 scripts/check`. The isolated fixture uses a non-zoomed window and counts native iconify and deiconify events. The analysis and paired-view cases must remain minimized until the test explicitly restores them. Both `MINIMIZE agent OK` and `MINIMIZE pair OK` are required. The same opt-in flag also works with `scripts/verify-image`.
