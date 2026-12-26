# RevGuide milestones

- M0 · v0.1.0 — feat(ghidra): launch embedded CodeBrowser with isolated program storage. Mach-O import, C decompilation, GoToService, menu, Listing and snapshot reopen passed.

- M1 · v0.2.0 — feat(ui): mount localized Compose panes around native Docking pages. Smoke tested page switching and panel sizes. Reviewed macOS screenshot.

- M2 · v0.3.0 — feat(bridge): persist sample catalog and navigate native evidence. Compiled and switched between Mach-O, Android SO, ELF and PE fixtures, returned to original program and verified listing event.

- M3 · v0.4.0 — feat(agent): run structured model actions continuously with pause and step. 1201 actions, pause, single step, local llama-server decompile and finish. Model conclusions remain hypotheses.

- M4 · v0.5.0 — feat(bridge): validate annotated signatures and structures in program transactions. Verified DemoHeader offsets, typed parameter, rename, comment conflict rollback and real re-decompilation.

- M5 · v0.6.0 — feat(memory): persist task state and compact searchable evidence. Reopened 1010 SQLite steps, exact evidence recall and pause recovery passed. Local model re-test identified DEMO.

- M6 · v0.7.0 — feat(history): snapshot database edits and fork immutable playback. Restored pre-edit immutable Program, forked writable branch without DemoHeader and re-opened edited original.

- M7 · v0.8.0 — feat(insights): explore call and evidence graphs and export linked reports. Exercised graph construction on imported Program, opened live pages and checked report anchors.

- M8 · v0.9.0 — feat(desktop): harden long sessions, review changes and test full workflow. Full check passed with local ARM64 decompiler build, all four formats, model adapter tests, controller, graph, edits and branch lifecycle.

- M9 · v1.0.0 — Packaged an ad-hoc signed arm64 application, verified normal startup and tested the mounted read-only DMG. Both the clean Java environment and restart checks passed. See VALIDATION.md.

- v1.1.0 · Desktop UI refresh. Layout checks cover the empty state, draft retention, collapsible panes, a 1000 × 690 window, two themes and both languages. The storage format is unchanged.

- v1.1.1 · Model reply recovery and untyped data reads. Local HTTP fixtures reproduce missing tool calls, missing addresses, and a corrected response without duplicate actions. Added independent app staging for live updates.

- v1.2.0 · Verified live local gateway discovery without inference, mock HTTP request parameters, retry accounting, multilingual evidence paging, native Dock artwork and restart. The original sample history remains intact.

- v1.2.1 · Verified day → night → day rendering and a second JVM restoring the dark preference. Program identity, address, panel geometry and Dock artwork are checked by the desktop smoke test.

- v1.3.0 · Local model walkthrough and desktop fixture checks. Validate that the cited line maps to a branch instruction and the same step reopens in a historical Program. Check session selection, evidence links, graph layout and both themes.

- v1.3.1 · Reproduced the 19-step timeline regression without a sample, and verified step 18 and the other ticks across track widths and display densities.

- v1.3.2 · Check the 19-event legacy projection, continued recording, branch boundaries, bilingual tool descriptions and native tool attempts against the compiled fixture.

- v1.3.3 · Exercise early completion, unsupported citations, a missing input, single-step behavior, persistence and continued native analysis in one session.

- v1.4.0 · Review workspace. Verify separate conversations, native replay, cross-session isolation, report wheel scrolling, hovered step questions, compact layout and local model compatibility. Keep the original sidebar width when expanding it again.

- v1.4.1 · Measure actual code panel movement at all four wheel settings, including blank margins, small deltas, reverse motion, Shift handling, theme changes and preference persistence.

- v1.4.2 · Check the mounted report in history after a restart, including page switches, margins, fractional input, scope changes, scroll restoration and cursor isolation.

- v1.4.3 · Share report rendering with both assistant tabs. Check rich replies, navigation, narrow widths and independent scrolling with the source-built demo.

- v1.4.4 · Publish the source and user guide, then verify the first GitHub Actions release with Apple Silicon DMG and SHA-256 assets.

- v1.5.0 · Verify simultaneous native evidence boxes, visible and clipped arrows, view switching, dark and light palettes, replay and stored review notes.

- v1.5.1 · Verify inline evidence positioning and history navigation from text links, including restored sessions, Markdown tables, narrow sidebars and both color modes.

- v1.5.2 · Isolate evidence painting from the five Compose surfaces. Verify Swing hit testing, non-overlap and routing after replay, theme switches and toggling arrows.

- v1.6.0 · Resolve verified sources across steps, compare at most two native views, preview inline references and switch secondary tabs without advancing history.

- v1.6.1 · Verify that timeline titles disappear when crossing gaps or entering the title area. Keep the entire track usable for clicks and scrubbing.

- v1.7.0 · Measure sidebar motion and native layout events on a compiled fixture. Exercise rapid reversals, evidence paths, two-view focus, report ranges and switching between live and historical programs.

- v1.7.1 · Check mounted guide and header hints, multi-display placement, fractional panel input and the report, assistant and native Listing render paths.

- v1.7.2 · Reproduce the release runner's narrow workspace, exercise automatic comparison and verify that an explicit divider drag still takes precedence.

- v1.7.3 · Check address-backed decompiler citations, translated fragment bounds and rejection of changed expressions. Verify replay without rewriting recorded evidence.

- v1.7.4 · Keep the analysis running in a minimized window, defer native follow and paired views, and let macOS render minimized previews.
