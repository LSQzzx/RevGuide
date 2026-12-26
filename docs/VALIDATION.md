# RevGuide v1.0.0 validation

The release was built and run on the same Apple Silicon Mac. No second physical machine, Developer ID, notarization or remote paid API was used.

| Check | Observed result |
|---|---|
| JUnit | Four tests passed. A deterministic model took 1,201 steps. SQLite reopened 1,010 persisted records and recalled earlier evidence after context compaction. |
| Local model | llama-server on loopback with a local Qwen GGUF returned structured decompile and finish actions. It retried two missing addresses and identified the DEMO bytes, checks at offsets 4 and 6, and the return value at offset 8. No model or credentials are bundled. |
| Program controller | Separate deterministic decisions invoked the real decompiler and wrote a function comment. Verified an evidence graph edge and Markdown citation. |
| Program edits | Applied DemoHeader, validated its size and offsets 0, 4, 6, 8, updated the signature, renamed the function, re-decompiled it and tested rejection of a conflicting comment. |
| History | Opened an earlier immutable version, forked a writable alternative, returned to the original and checked its data. Renamed and deleted the test branch. A second JVM re-opened the project, checked both old and current types and closed through the normal shutdown handler. |
| Distribution | SHA-256 and hdiutil verify passed. Launched from the mounted image with JAVA_HOME absent and a system-only PATH. All four fixture formats and controller, edit, branch and GUI smoke checks passed. Normal app launch displayed the Chinese home screen with file selection and model settings. |

Coverage is limited to small self-compiled fixtures and the listed workflows. Long model sessions still depend on provider availability, storage, and the quality of model output. Structure and branch tests use deterministic actions to isolate database behavior. Native plug-ins, large programs, Keychain write prompts and arbitrary model providers have not been exhaustively tested. Recovery stores journals and stable checkpoints. It cannot guarantee recovery of an unsaved native edit during a power loss.

## v1.1.0 desktop

The full scripts/check run passed, including cold restart, four sample formats, edit checks and branch isolation. A packaged run from the read-only 1.1.0 image passed the keyboard, pipeline, layout, edit, branch and smoke checks. The image digest was verified. A macOS diagnostic process held the temporary read-only mount after the app exited, so it was detached separately. The verification script now retries ejection.

Reviewed the home screen, workspace, settings, an English 1000 × 690 dark workspace, and a collapsed dark home. Tested draft preservation and pane toggles. A JVM integration test verified that the focused Compose field receives G, I and a digit through the keyboard dispatcher. Native desktop automation could select a suggested prompt but did not confirm editing by keystroke. Physical keyboard and IME coverage remain manual.

## v1.1.1

Nine runtime tests passed. The loopback provider test returned an ordinary message, then a data call without an address, then a valid structured call. Exactly one action ran and usage from all three responses was attributed to the step. Repeated missing calls stopped with a localized diagnostic. Parser tests cover truncation, null/empty calls, legacy structured replies, malformed arguments, refusals and multiple calls. The Ghidra smoke test compared bytes against initialized memory without a defined type, checked a partial read at the end of a block and rejected oversized reads. Full layout, branch, mutation and cold restart checks passed. The original provider response was not retained by 1.1.0. No request to the user's configured service was made for this fix.

Startup and restart tests confirmed that the embedded SHOW_TIPS flag is false and the Help action is present. The packaged keyboard focus check was intermittent on the first image launch. The subsequent complete read-only image run passed including keyboard, untyped data, controller, edits, branches, layout and tips.

## v1.2.0

14 runtime tests passed, including real loopback HTTP requests to a deterministic test server. Checked migration and metadata isolation, GLM-5.4 limits, manual overrides, temperature omission, exponential retry intervals, cached pricing, unknown pricing, Unicode paging and a complete reconstruction of a 900-line function. The desktop test also read the configured local model catalog without inference, resolved the 500,000 / 32,768 limits and verified the price conversion. Initial GUI runs intermittently focused the sidebar. The home card now activates before the first AWT focus decision. The complete re-run passed keys, data, pipeline, edits, fork, layout and cold restart checks. The macOS test reads back the Dock image and verifies two brand colors both before and after loading a program.

The read-only DMG passed the same Dock, frame, data, action, layout, branch and keyboard checks. After migration, the live desktop showed a 500,000-token context budget and 32,768 response limit with provider temperature, 600-second timeout and three retries. The gateway was queried for metadata only. No paid inference or full-window GLM request was run.

## v1.2.1

Tested the Flat Light and Flat Dark native themes on the Swing EDT. Rendered the actual CodeBrowser component in both modes and checked native background and evidence colors, Program identity, navigation location, split positions, and dark startup in a second JVM. The full regression and read-only DMG smoke tests passed. On the running application, toggling day and night preserved the read-only timeline position.

## v1.3.0

16 runtime tests passed, including evidence quote verification, causal order, failed reads, session-isolated memory and recall. The desktop fixture located an actual decompiler condition and its native branch instruction, switched workspace pages, rendered evidence and navigation previews, restored the step from an immutable snapshot and reopened the test project after a JVM restart. Local llama-server inference on the self-compiled demo produced a question, rationale, observation target and result assessment identifying the DEMO constant. No inference requests were sent to the user's model gateway. The previews use the fixture and isolated test sessions. Interactive drag gestures and long production sessions are not covered exhaustively.

The read-only macOS image passed the full guided desktop checks. On the existing completed 19-step project, a report citation opened step 7 in an immutable Program with the resolved function, native address and linked explanation. Previous and next navigation restored step 19 and the 23-node evidence graph switched between list and canvas.

## v1.3.1

Reproduced the off-by-one seek with the previous slider logic in an isolated Compose scene, with no sample or Ghidra database loaded. A click at the pixel immediately below the 18th tick in a 743-pixel, 19-step track committed step 17. Regression tests drive the actual composable with mouse press, move and release events, then advance the snap animation. They cover seven widths, forward and reverse selection, 1× and 2× density, single-commit drag, sparse visible IDs, and 1-, 2- and 81-step tracks.

The read-only image and restart tests passed. In the original completed session, clicking the timeline from 7 to 18, then 19, then 18 again showed 18/19 on the timeline and #18 in both the guide and the assistant. Session, branch and step records were unchanged.

## v1.3.2

All 26 JUnit tests passed. A synthetic 19-event recording reopened as 14 steps. SQLite retained the source rows, converted new references back to storage IDs, and restored the same links after restart. The prefix for playback step 13 included storage row 18. Additional cases cover different targets, program changes, sessions, failed persistence, empty call lists and measured partial reads in both languages.

The native fixture exercised a failed memory read, a search with no matches, and two identical function enumerations. Only the first successful enumeration added a row. The following decision received transient feedback, which cleared after a successful operation. A conflicting comment paused execution without replacing the existing comment, adding a step or leaving a pending write. Checked Markdown, live guidance, native offline replay, branch isolation, layout, keyboard input, themes and process restart. A separate smoke run also passed. No requests were made to the user's model.

The read-only DMG passed the same fixture checks, including no-result attempts and a rejected write. Verified its SHA-256 digest. The updated app opened the existing project at 14/14 with 11 evidence links in the final report. A link to step 7 restored the last successful decompilation before the old empty page. The card matched the native function and address and counted 19 nonblank pseudocode lines. Session, branch and step row digests matched before and after the upgrade. Old free-text references retain their original wording.

## v1.3.3

All 32 JUnit tests passed. The new cases cover a legacy pending report, single-action mode, blocked and incomplete proposals, unresolved work across restart, rejected links to hidden or invalid steps, and a second proposal that only cites old evidence. A deterministic desktop session paused for missing input, reloaded the same session, declined a premature finish, collected more evidence through native Ghidra and accepted the supported report. The rejected proposals added no steps. The branch, replay, annotation protection, restart and standalone smoke checks passed.

An initial preview run exposed a layout failure during concurrent rendering of a second Compose scene. Isolated previews now render on the Swing EDT. The full preview and restart checks then passed. Read-only evaluation on two existing recordings left the completed report complete and identified the pending report in the second recording. No user sample was submitted to a model during verification.

The packaged read-only disk image passed native completion review and smoke checks. A local llama-server model processed only the compiled fixture, decompiled the test function and finished with a cited answer identifying the expected DEMO check. The running desktop reopened the existing nine-step recording with a partial report, the pending hypothesis, a suggested next check and an enabled continuation button. The session, branch, step and usage rows matched the pre-upgrade digests. The user’s model was not invoked.

## v1.4.0

JDK 21 and Ghidra 12.1.2 on Apple Silicon. All 37 JUnit tests passed, including the original 19-tick selection tests, sparse hover at both densities, Markdown blocks, legacy headings, and an HTTP test that rejects a tool-bearing side reply while counting returned usage. The SQLite tests reopened a thread on the original sequence after filtering and checked other branches, sessions and steps remained separate.

The isolated desktop suite dispatched pointer wheel events over a 340 px report viewport and checked that the first visible row advanced. It moved to a different timeline step, waited for the title, clicked its question action and checked that the question was pinned to the hovered index. After receiving a loopback answer, the main cursor, native location, analysis steps, goal, session and generated model context were unchanged. The answer was absent from the exported report and reappeared in the database after restarting. The compact rail reached 78 px and expanded back to the workspace width.

The standalone smoke run, four-format desktop checks, annotation and branch checks and read-only DMG smoke passed. The disk image passed SHA-256 verification. Pictures and model checks use the compiled teaching sample. No production model credentials are needed for this testing.

A second test used the bundled JVM and a real local llama-server model with the compiled demo. The model answered the question using the AARCH64 little-endian architecture and decoded the four bytes as DEMO. The first live launch revealed that the folder remembered its inactive startup state before the project had loaded. The default now follows activation unless the user explicitly stored a different choice. With a completed project, scrolling the report advanced from the first evidence entry to the later decompilations.

After the navigation change, Gradle, the complete desktop pipeline, restart and standalone smoke passed again. The rebuilt DMG reported SMOKE OK, including the scroll and side question tests. The verification wrapper returned nonzero during cleanup because macOS spindump retained the read-only test volume. The mount and backing image were verified before unmounting that test volume and ejecting it separately. The packaged app JAR matched the staged JAR. The original desktop restored the existing session, opened the previous historical step and returned from the side panel without a request. Session, step, branch and usage digests were unchanged.

## v1.4.1

All 41 JUnit tests passed. Ran Gradle test and staging, scripts/check with the compiled fixture, restart in a second JVM and scripts/smoke. The EDT test dispatches MouseWheelEvent to live Ghidra code panels and measures the displacement of a common visible layout. The test temporarily shortens the viewport so even the short fixture function scrolls, then restores its bounds and anchor. Both themes and both panels measured 48 px in native mode, 16 px by default, 8 px at half and 4 px at quarter. Alternating 32 fractional events between text and viewport accumulated 16 px. Reverse movement, no vertical travel on Shift and restoring half speed after restart passed. These are injected event tests. Physical mouse acceleration and device-specific trackpad feel remain user-dependent.

The packaged application passed the same code panel checks from the read-only disk image, which ejected normally. The installed build exposed all four settings and restored the previously open read-only step and selected address.

## v1.4.2

Reproduced the stalled report in a running 1.4.1 window at the final historical step. Both wheel input over the body and dragging the scrollbar left the same leading entries visible. The main event thread was responsive. The assistant and settings area could scroll. Opening Settings and returning to the report restored scrolling to the last evidence and back, without a process restart. This does not identify a unique cause of the original intermittent stall.

A mounted reader test after restart found a repeatable dead strip at the margins on 1.4.1. The old center-only offscreen test did not check those pixels. The new test passes positive and negative fractional and integral wheel input through the actual Swing card, reopens the report from other workspaces, changes the history range, and verifies both the expected displacement and preserved cursor. An initial range-switch regression restored an old offset of 40 px. Keeping the mounted list state across range changes fixed it. An earlier keyboard test also failed to obtain focus once on startup.

The first candidate allowed wheel scrolling in the original report but did not reliably respond to a simulated thumb drag. The final candidate replaces the on-screen thumb with a separate Swing scrollbar. The cold-start test now dispatches mouse press, drag and release to that scrollbar, verifies real movement in the mounted report list, and exercises the page and home key handler. The test also verifies that returning via the native code page keeps the reading offset. The previous report wheel and drag failures were not caused by a short history.

All 41 JUnit tests, scripts/check with the mounted reader test, the standalone smoke run and the read-only DMG passed on the final build. In the original 16-step historical report, scrolling over the body reached intermediate evidence, clicking the native track advanced the report and scrolling in the margin reached the last evidence entries. Thumb dragging and paging passed in the isolated harness. Live desktop automation did not independently confirm the drag or keyboard path. The historical report was returned to the top at step 16. Session, step, branch, question and usage rows matched the pre-upgrade digest.

## v1.4.3

All 42 JUnit tests passed. The staged build, scripts/check, standalone smoke and read-only image runs passed. The image digest and the app signature verified. The source-built demo exercised a narrow walkthrough with wheel input in both directions. The side question test used a loopback response with heading, emphasis, inline code and a fenced block. The stored exchange survived restart and stayed out of the main session report. The mounted report also passed its wheel, paging and drag checks.

Inspected the 265 dp and 360–366 dp sidebar previews. In the first narrow preview the end of a long reply was visible while the question was offscreen. Positioning the list at the latest turn restored the question and beginning of the reply. After restarting the local app, switched between the two right tabs without sending a question and restored the original completed report at its final evidence entries. User session, step, branch, question and usage rows matched the pre-upgrade digest. No external model was called for this layout change.

## v1.4.4

Validated the workflow with actionlint and checked stable and invalid version inputs. The local JDK 21 build, smoke test, signed app packaging, DMG digest, bundled notices and isolated read-only image run passed on Apple Silicon. Documentation screenshots use the compiled teaching fixture and deterministic responses. The release job repeats the packaging and mounted image checks on GitHub.

The initial GitHub build on macOS 15 passed packaging and digest checks. Xcode 16.4 then interpreted the input path after -verify_arch as an additional architecture. Putting the executable before the command passed the local mounted image test again. The full smoke checks remain enabled on the hosted runner.

## v1.5.0

On macOS arm64 with Ghidra 12.1.2 and JDK 21, all 46 JUnit tests passed. The compiled demo and deterministic review fixture exercised three notes in the native decompiler and two Listing rows. The mounted test checked distinct origins, a clipped viewport, separated offscreen tips, revealing a line, native hit testing, palette changes, toggling the overlay and preservation of the step cursor. The replay and second-process checks verified persisted notes. An early cold launch had no keyboard focus. The full scripts/check rerun, including the keyboard check, and the signed read-only DMG smoke test passed.

This verifies the display using deterministic responses. A live provider may return fewer points or omit them. Legacy matches use local evidence only. Detached native windows, ambiguous text and unsupported views do not receive cross-window arrows.

## v1.5.1

All 53 JUnit tests, the desktop smoke test, scripts/check with restart, and the read-only DMG verification passed on Apple Silicon. The fixture used deterministic responses. Screenshots show three inline phrases in light and dark themes, a named history link and a clipped target. The input checks click a phrase to reveal code and a named step link after restart to open its immutable snapshot. Tests cover table cells, wrapped text, styled offsets, filtered citations, older records and fenced code.

An early test lost the arrows after reloading the same session. Structural frame matching fixed the stale identity check. The export assertion now checks the named link inside the sentence. Some early runs did not acquire keyboard focus. The final desktop suite and packaged app both passed with keyboard checks enabled. External model phrasing has not been tested with a live provider.

## v1.5.2

The affected 1.5.1 window still processed native Swing actions. The AWT dispatch thread was waiting normally and the JVM had no reported deadlock. A mouse click on the assistant tab did not switch it, although an accessibility invocation could switch pages. The previous hit-test assertion tested only the area above Ghidra.

A temporary JDK 21 diagnostic in the isolated source-built demo compared the effective AWT clipping regions while arrows were drawn. With the full-frame layer, all five heavyweight canvases had empty regions. With the browser-local layer, all five used their normal shapes. The diagnostic and its module access flag are absent from the distribution. The regression checks verify containment inside the browser card, no overlap with all five visible Compose panels, an invisible glass pane, no intercepted events, and a native code field at the arrow target. The checks run on both themes, with arrows hidden and on the Listing view.

Early keyboard runs had no macOS focus owner, so the isolated keyboard test now requests foreground activation once. A concurrent rebuild invalidated an intermediate smoke JVM's open JAR. Tests were repeated on a stable build.

All 53 JUnit tests passed, as did standalone smoke, scripts/check with keyboard and restart checks, and the read-only DMG run. After a normal restart of the affected desktop app, a mouse click on Previous restored the original historical step. With evidence visible, mouse clicks switched assistant tabs and navigation pages, hid and restored arrows, and collapsed and expanded the timeline. An additional attempt to click Next had no available window in desktop automation. The subsequent state check still showed the original step with evidence enabled. The session, step, branch, question, usage and pending rows matched their pre-restart digest.

## v1.6.0

The source-built demo contains the literal DEMO. A deterministic review cites native decompiler output, a Defined Strings row and a Listing instruction. The mounted regression waits for exactly two selected views, two visible targets and a third link to a tab. It exercises inline tab switching in both directions, a non-navigating preview, restoring and re-enabling automatic comparison, Functions with Strings, and reversed priority order. Ghidra initially restored focus to Listing after the new tab appeared. Saving the primary provider as the focus target fixed this race. The test checks a stable interval and preserves session and step.

All 56 JUnit tests passed with the staged build. Desktop checks included all fixture formats, keyboard input, cross-view arrows, branch isolation and a cold restart. The previews use deterministic responses. No remote model was used to rate the importance of the steps. A provider that omits cross-step sources cannot show evidence it did not cite.

The standalone smoke and read-only packaged image checks passed. The release build reopened the original project. After reconnecting desktop automation, the previous history step, code location and decompiler line matched. Session, step, branch, question, pending and usage rows matched their pre-upgrade digest.

## v1.6.1

All 57 JUnit tests passed. At both 1x and 2x scale, a move outside a dot cleared hover even inside the track. Moving through gaps did not change the selection, and clicking between dots still committed the nearest step. In the desktop test the pointer moved from a visible title's dot directly to the title area. The first frame after that event no longer contained the title background and no question was pinned. The separate step question button still opened the correct thread. The standalone smoke run and full desktop suite with restart passed.

The packaged application passed the same hover and side question tests from the read-only DMG. The development app was restarted normally and returned to the original workspace, historical step and program location. The session, step, branch, question, usage and pending rows matched the pre-upgrade digest.

## v1.7.0

The Apple Silicon desktop run passed all 60 JUnit tests and the full fixture suite including restart. It exercised the real writable and historical Ghidra programs, draft preservation, paused and completed report ranges, wheel and keyboard scrolling, inline links, side questions, both drawer reversals and native two-view selection. During development Ghidra sometimes selected Listing late after a dock rebuild. The final check waits for the requested providers to remain visible after reconciliation. Movement captures were also inspected for gaps between the native area and the header.

| Six measured left drawer toggles after two warmups | v1.6.1 | v1.7.0 |
|---|---:|---:|
| Native resize events | 25 | 6 |
| Observed divider positions | 25 | 91 |
| Median change interval | 56.56 ms | 16.74 ms |
| P95 change interval | 79.58 ms | 41.42 ms |
| Total EDT CPU time | 477.83 ms | 479.78 ms |

The baseline observed actual split changes. The new renderer observes painted boundary changes because the underlying split now changes once per toggle. These observations describe animation cadence on one Mac. They do not measure display FPS. First movement took 17–73 ms in this run. The extra frames used approximately the same total EDT time and additional image memory. Evidence paths disappear during drawer motion and resume on the settled layout.

For 1,000 history range lookups over 10,000 filtered step indices, the median of five warmed runs was 23.477 ms with the former linear prefix copy and 0.112 ms with binary search and a sublist. This approximately 209× speedup applies only to locating the report range. No equivalent gain was measured for the overall application.

The separate smoke test and the read-only DMG run passed with the packaged JDK. SHA-256, ad-hoc signature, arm64 architecture and staged library comparisons passed. After a normal development app restart, the original session, page, historical step and native address were restored. The combined digest over sessions, steps, branches, questions, usage and pending rows was unchanged.

## v1.7.1

The 61 JUnit tests and the full desktop suite with restart passed. A mounted guide button showed its hint above the hit area. A move directly into the hint cleared it in the same event. Leaving before the delay prevented a late popup. The header hint also appeared and dismissed. A fractional assistant wheel event at 1× scale (0.35 units with amount 2) advanced the reader by seven pixels immediately. Fifteen further frames left that offset unchanged. The report drag, keyboard and mounted wheel checks, native scroll increments, step links, timeline titles, dual views and drawer reversals passed.

The same optional trace was run on the instrumented v1.7.0 renderer and the v1.7.1 candidate on this Mac using the compiled demo after restart. Lower values are better. Each column pair is one observed run with the protocol in DEVELOPMENT.md.

| Pane | Paint interval p95 before (ms) | After (ms) | Scheduled input to EDT p95 before (ms) | After (ms) |
|---|---:|---:|---:|---:|
| Report | 25.07 | 8.73 | 104.94 | 9.21 |
| Assistant | 31.31 | 9.11 | 105.53 | 14.63 |
| Listing | 22.02 | 11.69 | 16.52 | 1.92 |

These are in-process timings, including scheduling variability. Paint intervals measure completions intersecting the test point, not unique presented frames. A second run with the same rendering changes gave p95 paint intervals of 16.86, 9.15 and 12.24 ms respectively. An experimental whole-window volatile surface slowed native scrolling and was discarded. The final drawer run had six native resizes for six toggles, a 16.73 ms median and a 55.89 ms p95 interval. A long frame remains possible during native layout changes.

The separate smoke run and read-only arm64 DMG test passed, including the mounted button, two-view and precise input checks. The staged libraries and boot jar matched the packaged copies. The checksums and ad-hoc signature verified. After a normal restart the development app returned to the same session, page, live step and native program address. The Functions tab was reopened through the Window menu. Session, step, branch, question, usage and pending row digests matched before and after the restart.

## v1.7.2

The [v1.7.1 release run](https://github.com/LSQzzx/RevGuide/actions/runs/49346747748) stopped during read-only DMG verification. In a local 1024 × 740 smoke window the same first comparison showed Decompiler and Listing with automatic layout disabled. The only layout difference was a horizontal divider changing from 143 to 238 thousandths without a user drag. The fixed build passed the same narrow-window comparison including native table switches and layout restoration.

The final patch passed 61 unit tests, the narrow full suite with restart, the separate smoke run and normal-size read-only DMG verification. The native divider drag test disabled auto layout and the toggle re-enabled it on both sizes. The release checks continue to require two resolved target boxes and a hidden-tab citation.

## v1.7.3

All 65 unit tests passed. Coverage includes renumbered temporaries, partial quotes, repeated operands, changed casts and constants, missing anchors and ambiguous targets. The desktop fixture checked the primary instruction address, a mismatching operator, the original evidence boxes and navigation. The full restart suite, standalone smoke run and verification from the mounted read-only DMG passed.

After a normal restart the original history step showed the inline arrow and box on the corresponding native statement despite different temporary numbers. The digest over session, step, branch, side question, usage and pending rows stayed unchanged. Translation requires an address-backed current decompile result. If the expression changes or the address cannot identify a unique compatible statement, the UI avoids speculative remapping.

## v1.7.4

A real macOS minimize test reproduced one unsolicited deiconify event during automatic two-view docking. The frame ended up minimized again. Checking only its final state missed this failure. The old build also supplied seven frame icons.

The corrected fixture completed its analysis, annotation and persistence while minimized. A second minimize cycle deferred an intermediate target and a paired-view change. Both cycles recorded zero unsolicited deiconify events, an unchanged native cursor and an empty frame icon list. After restore the requested Decompiler and Defined Strings panes were visible with their evidence. A local test-only AppKit observer also reported no custom miniwindow image for either minimized window. The taskbar artwork check passed. The operating system owns the generated preview and may group minimized windows under the application icon.

All 65 unit tests, the opt-in desktop suite with restart, and the separate smoke run passed.

The packaged app passed both minimize cycles and paired-view restoration from the mounted read-only DMG. Signature, version and SHA-256 checks passed. The development app restarted into the previous workspace, history position and native address, with unchanged session, step, branch, question, usage and pending records. The custom thumbnail override was checked through AppKit. Direct visual inspection of the Dock tile was unavailable.
