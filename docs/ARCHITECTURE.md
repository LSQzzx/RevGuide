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
