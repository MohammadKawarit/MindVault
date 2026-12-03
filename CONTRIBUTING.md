# Contributing

MindVault is experimental. Small, focused fixes with clear reproduction steps
are welcome. Discuss major architecture changes in an issue first.

## Setup and checks

Use JDK 17, Android SDK 34, and the committed Gradle wrapper. Android Studio can
create the ignored SDK configuration. No model download or API key is needed to
compile the source or run domain unit tests.

```bash
./gradlew :domain:testDebugUnitTest assembleDebug
git diff --check
```

For inference testing, follow `docs/MODEL_SETUP.md`. Use synthetic test content
and record device, Android version, model version, and reproduction steps.
Do not attach personal messages, photos, credentials, model weights, or APKs to
pull requests. Model/runtime compatibility needs actual device testing.

## Pull requests

Explain the problem, resulting behavior, and checks performed. Keep Kotlin and
XML consistent with neighboring code. Add regression coverage for behavior
changes where practical. CI checks source builds and unit tests, not AI quality.

Contributions to original source are under the repository's MIT license.
Only submit work you have the right to contribute. Preserve third-party notices.
