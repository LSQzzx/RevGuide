# RevGuide
Use JDK 21 and the verified 12.1.2 release, isolated from system Ghidra data. Run scripts/prepare once, ./gradlew test :app:stage and scripts/smoke on macOS arm64. scripts/run launches the app. Keep Swing calls on the EDT and database mutations serialized. No step limit, credentials in Keychain only. Test with fixtures built from source. Use short-lived feat branches, conventional commits, merge after tests, and annotated tags for verified milestones. Record progress and gaps in docs. Do not commit binaries, user data or keys or push without instruction.

During local development, after validating a new build, normally restart the running RevGuide development app and restore its session and page without asking again.
