# Contributor instructions

- Read [the specification](docs/spec.md) before changing scope, behavior or design. Check [development notes](docs/development-notes.md) for device-dependent behavior.
- Use the pinned Android and Kotlin toolchain and the dependencies listed in the specification. Discuss a new dependency before adding it.
- Keep files small. Put Android-independent logic in `domain/` and cover it with JVM tests. Put interface strings in `res/values/`.
- Follow the existing theme, typography and accessibility conventions. Keep editable logo sources in `design/logo/`.
- Respect the available build environment. Record any checks that still need a build or device in the development notes.
- Leave signing material and machine-specific files out of version control. Maintainers generate the Gradle wrapper using the pinned distribution.
