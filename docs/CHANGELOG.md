# Changes

- v0.1.0 · feat(ghidra): launch embedded CodeBrowser with isolated program storage

- v0.2.0 · feat(ui): mount localized Compose panes around native Docking pages

- v0.3.0 · feat(bridge): persist sample catalog and navigate native evidence

- v0.4.0 · feat(agent): run structured model actions continuously with pause and step

- v0.5.0 · feat(bridge): validate annotated signatures and structures in program transactions

- v0.6.0 · feat(memory): persist task state and compact searchable evidence

- v0.7.0 · feat(history): snapshot database edits and fork immutable playback

- v0.8.0 · feat(insights): explore call and evidence graphs and export linked reports

- v0.9.0 · feat(desktop): harden long sessions, review changes and test full workflow

- v1.0.0 · Standalone macOS arm64 app, bundled engine and Java runtime, local helper builds, native icon, cold restart checks, DMG and SHA-256 digest.

- v1.1.0 · One sample sidebar, a drag-and-drop landing page with local drafts, compact agent composer, model selector, collapsible results and timeline, light and dark themes, and native file dialogs.

- v1.1.1 · Recover malformed or missing tool calls with bounded retries, accept legacy structured replies, report truncation explicitly, and return raw bytes for untyped data. Existing projects need no migration.
- Embedded Ghidra no longer opens Tip of the Day at startup. Manual access is available under Help.

- v1.2.0 · Smart provider limits, pricing, optional temperature, three exponential retries, offline token budgeting, paged evidence retrieval, and session usage including cache hits. RevGuide now supplies the Dock, window, home and status icons at runtime.

- v1.2.1 · Apply the saved day or night appearance before CodeBrowser opens, and switch native Ghidra colors and evidence highlights from either desktop theme control.

- v1.3.0 · Guided analysis, linked decompiler and listing highlights, session-specific navigation, historical explanations, evidence graph and function graph redesign.

- v1.3.1 · Timeline interactions retain the precise thumb offset, preview the nearest step, and commit its original branch index once on release.

- v1.3.2 · Keep failed, empty and unchanged reads out of playback. Reuse existing evidence links, separate conflicts from steps, and display the actual Ghidra operation, target and measured output in the assistant and reports. Clarify internal function pagination.

- v1.3.3 · Check completion proposals before ending analysis. Show open questions, preserve follow-up context and require fresh citations for unfinished work. Carry outstanding checks across restarts without creating empty timeline steps.

- v1.4.0 · Added animated project folders and a compact icon rail, a scrollable report with report-range controls, per-step side conversations, and hoverable timeline nodes. Removed the redundant recent-steps list. The side panel retains tool output and native evidence navigation.

- v1.4.1 · Reduced vertical scroll travel in Listing and Decompiler from three lines to one unit per standard notch. Added quarter-line, half-line and original-speed choices with fractional trackpad accumulation.

- v1.4.2 · Give the report its own reader and wheel handling, cover the side gutters, add keyboard navigation, and expose copy and export without a clipped menu.

- v1.4.3 · Matched the walkthrough and step questions to the report typography. Added wrapping step references, copyable excerpts and a scrollbar to both sidebar readers. Long replies open at the latest question.

- v1.4.4 · Added an illustrated quick start, Apache 2.0 license and tag-based macOS release workflow. Installers now include the user guide and license files. Checksum files work directly in the download directory.

- v1.5.0 · Link multiple explanations in one step to native Ghidra code ranges. Follow numbered arrows, hover to isolate a link, and click to reveal an offscreen target. Toggle the overlay independently of follow mode.

- v1.5.1 · Replaced separate point rows and step chips with clickable phrases in the answer. Arrows follow formatted text across line wraps. History links work in paragraphs and tables and remain inline in Markdown.

- v1.5.2 · Keep the sidebar, header, guide, timeline and assistant clickable while evidence arrows are visible. Arrow painting now stays inside the native browser.

- v1.6.0 · Added an automatic two-view comparison for native Decompiler, Listing, Defined Strings and Functions evidence. Other views stay accessible from the answer and native tabs. Hover previews show the original citation.

- v1.6.1 · Show a compact title over a timeline dot. Moving off the dot immediately removes it. Step questions remain available in the assistant and report.

- v1.7.0 · Both drawers now move together with the workspace using a damped spring. Evidence arrows use flowing dashes from the answer to the target. Reports follow session completion automatically. One timeline button switches between live and history, with a separate branch action.

- v1.7.1 · Button hints appear above their controls and dismiss on exit. Automatic two-view hints explain when the layout stays unchanged. Scrolling uses direct panel rendering and smaller browser repaints.

- v1.7.2 · Keep automatic two-view comparison enabled when a narrow window forces Ghidra to reposition a divider. Dragging the native divider still hands layout control to the user.

- v1.7.3 · Keep replay arrows and click targets aligned when the native decompiler renumbers temporary variables. Preserve the original quote and refuse ambiguous matches.

- v1.7.4 · Fixed unexpected window restoration during automatic view changes. The Dock can now show a window thumbnail while retaining the RevGuide application icon.
