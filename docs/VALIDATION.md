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
