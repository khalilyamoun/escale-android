# AGENTS.md

- `SPEC.md` is the source of truth for scope and design. Read it fully first.
- You cannot reach the network or run Gradle in this sandbox. Write code that compiles
  against the exact versions in SPEC.md. The maintainer builds the app and sends back
  any compiler errors.
- Do not create the Gradle wrapper jar/scripts, keystores, font files or binary assets.
- Keep dependencies to the allowed list in SPEC.md.
- Prefer small, readable files. Keep pure logic in `domain/` with JVM unit tests.
- When finished, update `NOTES.md` (assumptions, things to verify on a device).
