# Runtime boundaries

Boot starts with Utility.jar, loads the verified Ghidra distribution via GhidraLauncher, then attaches RevGuide libraries to GhidraClassLoader. The project front end stays hidden. One visible DockingFrame hosts the original CodeBrowser content in a CardLayout with ComposePanel siblings. The CodeBrowser template is adapted in memory. No upstream checkout or patch is required. Swing UI calls go through Host.edt.

The ghidra-host module owns application/project and Program lifecycle. The runtime module owns provider transport, action protocol, bounded context, continuous execution and SQLite storage. The app module wires the analysis bridge, history, custom UI, reports and graph. Desk serializes operations on one coroutine dispatcher. Native manual edits are checked against the Program modification counter before AI writes. The Model interface receives a fresh prompt containing an indexed selection of evidence each turn. One structured action is allowed per turn. The tool vocabulary excludes shell commands, arbitrary scripts, execution of samples and binary patching.

Each branch has a separate Ghidra domain file. Store persists steps by branch and sequence. Snapshot hashes point to GZF files. A stable read shares the last hash. The app samples manual changes after transactions settle, so a series of quick edits can form one step. History opens an immutable copy. A fork copies the selected prefix of history and materializes a new writable program. Snapshot cleanup counts live SQLite references. No automatic merge or byte-level rewind is attempted.

Pending writes have a journal entry before mutation. Success is verified by re-decompilation inside the transaction. A crash between native save and event append leaves a review notification. This is recovery across two stores, not a distributed transaction. Normal restart never silently resumes outbound model calls.

The application-local name resolver answers the exact machine hostname with loopback to avoid mDNS blocking Ghidra file creation while offline. Other names and reverse lookups use the Java platform resolver.

## Smart profiles and context

Profile fields store overrides separately from the last capability snapshot. Snapshots are scoped to endpoint and model ID. Catalog uses a short-lived non-redirecting GET client. Only a keyless request to a saved loopback gateway runs at startup. Opening a historical step does not call a model. Selecting, saving, refreshing, testing or running a profile can fetch authenticated metadata. Credentials remain in Keychain.

OpenModel counts the serialized empty request with JTokkit, reserves room for tool protocol corrections, response tokens and tokenizer differences, then gives Memory the remaining token budget. Memory keeps recent responses, cited or matching earlier results and brief older assessments. Continuations address an immutable stored step using source and offset. The gateway's returned usage is tracked per response, including retries, in usage_total keyed by branch and session. No historical results are rewritten.

## Walkthrough projection

The model proposes one inspect action at a time. A question, rationale and expected cue describe that action. The next turn can cite the preceding step and supply a short finding and an exact substring from its output. The UI keeps the stored tool result separate and never displays the proposed interpretation as an observed result. A review is associated only with an adjacent step in the same session. Playback can display that recorded review without executing another tool. Old records without explicit review fields use the next cited observation when available. The local bridge derives symbols, evidence spans and code addresses from Ghidra. A representative line is selected locally if an exact quote cannot be matched.

The sidebar keeps a selected session per branch and a separate current page. Filtering preserves branch sequence numbers for addresses, evidence, reports, snapshots and pagination. Branch state and the imported sample remain shared. The graph uses Compose and JGraphT. Its visual reference was the local Synergia desktop graph and toolbar, adapted to program evidence and call relationships. No Synergia runtime is required.

## Recorded steps and tool attempts

StepLog projects the branch event stream before session filtering. A failed call, a blank page, an empty caller/callee list or an unsuccessful evidence search receives no new ID. A repeat with the same effective read arguments, output, session, snapshot and hypothesis state reuses its first ID. Checkpoints, successful mutations, navigation and completion remain distinct. A transient attempt informs the next decision and the no-progress guard. Single action mode still returns after one attempt. Usage accounting is independent of event insertion.

Storage sequence numbers remain stable. The projection translates evidence, reviewOf and source in both directions. An old duplicate aliases the original evidence. Invalid references are removed. An implicit review cannot cross a gap in old history. A fork maps the chosen replay index to the original sequence before copying the branch prefix. Legacy prose and raw results stay untouched. Old write failures remain available separately from evidence. Fresh write conflicts stay in memory for the loaded branch and pause analysis.

The action and output count in the assistant and report come from the bridge operation, its arguments and the returned text. Reading the cards or replaying history requires no model request.

## Completion checks

Control supplies a finish predicate to Agent.run before a proposed report reaches guidance, storage or the loop exit. Completion requires an explicit declaration and valid visible references to results other than reports. A pending hypothesis or a remaining question on the proposed report starts an open check. The next accepted report must cite evidence beyond that point. The guard counts failed finish proposals since the last recorded action. It pauses on a specific blocker or two unsuccessful proposals without progress. Single-action mode returns immediately. There is no total action budget.

The session_checks table holds the issue, lead and branch playback boundary independently of step history. It is updated in the same SQLite transaction as the session. Legacy finish records with a pending hypothesis stay intact and are interpreted when loaded. A follow-up to a finished session keeps its identity. A new session is still available explicitly. The check validates declarations and citation scope. It cannot establish the truth or relevance of arbitrary model statements.

## Step questions and navigation

Questions use an independent Chat Completions request with no tool schema or dispatch path. The immutable step, its architecture, the new question and a token-budgeted window of earlier turns for that step form the request. Tool calls and incomplete responses are rejected. No model request occurs on hover, draft selection, opening a thread or replay. The same provider profile, Keychain lookup, retry policy and usage ledger apply. An outstanding question does not acquire the main task busy lock. The workspace dispatcher serializes writes, and session switches cancel pending question jobs.

SQLite questions are keyed by branch, session and the original stored step sequence. Projection maps the selected playback index back to that sequence. Only completed pairs are stored, separately from program checkpoints, evidence and exports. Threads do not propagate into a fork. Branch deletion removes associated conversations.

The timeline uses the same pixel mapping for drawing, hover, drag and release. Hover does not set the history preview. Only the dot itself triggers a delayed, passive title. Leaving its hit radius immediately disposes the title, even when the pointer moves over the former title area. Clicks and drags still use the full track. Only release or explicit navigation requests a database restore. Dense timelines widen the track within the layout coordinate range.

The report uses one vertically scrolling lazy list, a fixed external header, an explicit scrollbar and an automatic range shared with copy and export. A finished session without a pending review always shows its full report. Otherwise a binary search in the sorted visible step indices limits the report and later reviews to the current cursor. The timeline switches between the writable program and the last valid historical cursor for that branch and session without reloading the conversation. The Markdown renderer accepts headings, code fences, simple pipe tables, bold and inline code. It renders text only and never executes embedded markup.

## Code view scrolling

CodeScroll binds to Listing and Decompiler on the EDT. In the pinned 12.1.2 release the FieldPanel wheel handler consumes events over content, while the IndexedScrollPane viewport receives events over unused width. The flow-arrow margin forwards to the Listing field. Both handlers share a per-field fractional pixel remainder. Changes in direction, a long pause, a different scale or a native gesture reset that remainder. Normal vertical input uses Ghidra's own scroll unit and scrollView so that layout and address gutters move together. The native setting, modified gestures and hover popups delegate to the original listener.

The hierarchy observer handles recreated native panes. It does not capture global wheel events. The bridge recognizes the original listener by its JDK 21 nest host and leaves unrelated listeners intact. When updating Ghidra, recheck both handlers and rerun the measured scroll test. No system preferences or upstream sources are modified.

## Report scroll ownership

The report owns a Swing card. It mounts an independent Compose reader on entry and removes it on exit, so it never waits for a hidden scene to process a page change. The existing branch/session scroll position is kept on disposal. Only this visible reader has a JLayer wheel handler. It forwards unmodified vertical wheel motion directly to the mounted LazyListState on the EDT using the macOS desktop scroll unit and preserves fractional deltas. The Compose pass handles synthetic or otherwise unhandled vertical input and ignores already-consumed deltas. Horizontal table gestures, the Ghidra wheel handlers, the timeline and the assistant remain separate. Page Up/Down and Home/End are scoped to the reader.

The horizontal gutters are list content padding. The report header exposes direct export and copy actions because the previous two-item popup was clipped by the 56 dp header panel.

The displayed vertical scrollbar is a Swing JScrollBar adjacent to the Compose reader. A read-only list adapter supplies its measured range. Scroll feedback is suppressed while the thumb is being dragged. The key dispatcher handles paging only for a focus owner in the report layer. Report scrolling is independent of the main analysis dispatcher.

### Workspace motion

Boot enables lightweight Compose painting before creating panels. Skiko defaults to SOFTWARE for the Swing panels to avoid a Metal flush and readback on each frame. The host Swing renderer and the embedded Ghidra settings are unchanged. WorkspaceMotion is a passive Swing paint delegate around the root split. Its glass pane remains hidden and it installs no event mask. A real layout change occurs once per toggle. During the 320 ms damped spring, the delegate clips and translates the two endpoint images in one pass. The header, guide, native surface and timeline share the same divider position. Reversing a drawer starts from the current position. Theme, page and size changes cancel the transition.

Ordinary Compose pages paint directly into Swing. Only drawer transitions and the browser with its evidence overlay need a shared RGB image. In the browser, a wheel gesture temporarily paints the moving Compose pane directly. The animation pass excludes those stale pixels until that pane repaints into the cache after 110 ms of inactivity. New damage to the overlay is merged and presented from the existing background. No wheel event is consumed by this optimization.

PanelScroll applies the Cocoa scroll unit once per unmodified unit event on each panel's own axis, preserving fractional deltas and OS-provided momentum. It leaves page scrolls, modified shortcuts and gestures on the other axis alone. Graph zoom, editor input, the report and the Ghidra code panes retain their own handlers.

The shared RGB buffer costs four bytes per device pixel. One additional buffer is reused for rapid toggles and released after 1.2 seconds at rest. Ordinary painting updates the dirty clip. The animated evidence pass restores only the dirty region from the shared frame. Routes are suspended while the endpoints move and when the window is inactive.

### Button hints

The mounted button owns both the 520 ms delay and dismissal. The hint is painted on the shared root after content, so it has no input surface within the application. When the top row needs space above the window, a non-focusable owned popup renders the same label. Placement avoids the button at the screen edge. A temporary AWT listener drops the hint on pointer exit across panes, wheel input, drag, key press or focus loss. Pointer exit and disposal also cancel the pending timer using the owner's identity. Native code popups remain under Ghidra control.

### Evidence arrows

An optional points array accompanies reviewOf in the existing model call. Each note carries one exact quote from that step. The runtime resolves unique occurrences against stored output, discards ambiguous or invented fragments and derives addresses from actual rows. No model-supplied display coordinates are used. StepLog removes orphaned review annotations. The serialized decision carries the notes through replay without a new database schema.

Each mounted Compose pin registers its clipped bounds in logical units. EvidenceOverlay resolves pins against the native CodeBrowser on the EDT. WorkspaceMotion paints cached paths over the completed frame. The glass pane stays hidden and the event mask stays empty. Never place a transparent Swing layer over the entire frame. AWT can subtract its bounds from all heavyweight Compose canvases even if Swing hit testing ignores the component. It uses the current decompiler function and displayed text, or the Listing address map. Only a visible source and a resolved target can produce a route. A target beyond the vertical viewport produces a dashed edge indicator. Repaint follows scrolling and layout changes while pins are mounted. Offscreen previews cannot register pins. Popups stay above the overlay.

### Inline evidence and step links

The model uses an exact phrase from the finding as the note for each verified quote. Answer.kt maps the formatted text to distinct ranges within each paragraph and table cell. It validates step destinations against the visible citations and accounts for inserted jump icons when computing subsequent ranges. The reader uses Compose link annotations and measures the first visible glyph of a phrase after layout. One dashed Java2D path joins the phrase to the target across the panel boundary. The phase is derived from monotonic time so the entire pattern travels toward the arrowhead. Selection, ordinary text and fenced code keep their own behavior. Side replies can reuse the active step's points without appending unrelated notes. Replay can reconstruct an equal guide frame with a new object identity.

### Native two-view comparison

An optional point source identifies the earlier visible result whose row or line contains the quote. The source must occur in the decision's evidence set and pass the current session's visibility check. Missing sources default to the step under review. StepLog translates nested sources when projecting storage IDs to playback IDs. The originating operation determines the native provider. Priorities 1 and 2 choose distinct providers, and citation order breaks ties.

ViewPair snapshots the Ghidra window manager layout on the EDT. It uses two native tab groups for comparison, saves the primary provider as the native focus target and keeps alternatives behind the secondary tab. The CodeBrowser template uses the installed DefinedStringsPlugin owner. The original layout is restored when comparison ends unless manual dock changes are detected. Incompatible or customized arrangements are left in place. Hover previews stay within the assistant Compose panel. A short reconciliation timer handles late focus changes from native docking. A user click in the browser cancels it. Code, table and hidden-tab arrows share the same rendering path.

Table lookups validate the current program, invalidate row indices on model updates and translate model rows through the current sort/filter. Deferred scrolling yields to Swing while providers load and is cancelled when the step changes. A missing or filtered target never causes a filter reset or a jump to another history step.

Ghidra 12.1.2 adjusts its saved divider percentage when a pane hits its minimum size. The layout signature therefore tracks provider membership, active state, tab groups and split orientation. ViewPair separately detects drag events on the native SplitPanel divider under this browser and releases automatic layout control. The listener is detached on shutdown.

### Decompiler citations on replay

The background decompiler and the CodeBrowser can assign different numbers to temporary variables. Guidance retains a per-citation address from the current program's versioned line map for the current decompile step. Duplicate source lines have no inferred address. On the EDT, NativeEvidence indexes Clang token addresses once per native decompile result and guide frame. A numbered-local translation is allowed only on one row at the same address in the same function. The local prefixes, repeated operand identities and all surrounding text must agree. The live fragment supplies the box coordinates. The stored quote remains unchanged. Other steps without an address map retain the unique exact-line lookup.

### Minimized workspaces

The EDT checks the frame's ICONIFIED bit before native navigation, docking changes and delayed tab selection. The guide keeps one pending cursor for the model while normal analysis and persistence continue. Iconification cancels any outstanding tab and arrow timers. On restore, the current guide frame is applied once if the same workspace is still following. The window manager never replays a list of hidden layout changes.

Brand keeps the macOS application artwork on Taskbar. The frame's icon list stays empty because [OpenJDK 21](https://github.com/openjdk/jdk21u/blob/master/src/java.desktop/macosx/classes/sun/lwawt/macosx/CPlatformWindow.java) forwards frame icons to the [AppKit miniwindow image](https://developer.apple.com/documentation/appkit/nswindow/miniwindowimage). The system can then generate the window preview itself.
