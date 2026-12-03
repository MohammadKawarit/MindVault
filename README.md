# MindVault

An experimental Android assistant that indexes phone content and supports search and chat. Local inference is supported; an optional configured cloud QA fallback can send chat context to a remote service.

## Project status

This project is not production-ready. Model inference, search quality, memory use, and native-library compatibility require device testing. Model weights and tokenizers are excluded from source control. A fresh checkout needs separate model setup; building the APK alone does not enable offline chat.

See [known limitations and roadmap](docs/ROADMAP.md) for current gaps and contribution areas.

## Features

- **Semantic search** — Text or image queries over indexed content (documents, SMS, contacts, calendar, call logs, images)
- **Q&A chat** — Ask questions in natural language; answers are generated from your data using on-device models
- **Insights** — Periodic analysis of upcoming events and related content (Pro)
- **App lock** — PIN and biometric integration; see the production-readiness notes for outstanding hardening work
- **Billing integration** — Experimental Free / Pro logic; store products and entitlement behavior need release validation

## Requirements

- Android 8.0 (API 26) or higher
- LiteRT-LM chat requires Android 12 (API 31) or higher and a compatible separately installed model.
- For full offline AI: device with sufficient RAM; see [AI / ONNX](ai/src/main/java/com/mindvault/ai/onnx/README.md) and [docs/MODEL_SETUP.md](docs/MODEL_SETUP.md) for model/runtime notes

## Project structure

| Module      | Purpose |
|------------|---------|
| **app**    | UI, navigation, billing, security, DI |
| **domain** | Use cases, repository interfaces, domain models |
| **data**   | Repositories, Room persistence |
| **ai**     | Embeddings (ONNX), tokenizers, packaged on-device chat runtime, legacy QA fallback |
| **worker** | Background indexing and insight jobs |
| **benchmarking** | Performance tests |

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for details.

## Build and run

**Requirements:** JDK 17 and Android SDK 34. Set `JAVA_HOME` to JDK 17 if needed, e.g.:

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home   # macOS Homebrew
./gradlew assembleDebug
```

1. **SDK:** Ensure Android SDK is installed and `local.properties` has `sdk.dir=/path/to/Android/sdk` (or set `ANDROID_HOME`). Android Studio creates this automatically.
2. Run `bash scripts/setup_ai_assets.sh` to fetch text-search assets, then build the debug APK:
   ```bash
   ./gradlew assembleDebug
   ```
3. The APK is generated at: **`app/build/outputs/apk/debug/app-debug.apk`**
4. Run on a device or emulator:
   ```bash
   ./gradlew installDebug
   ```

To build from Android Studio, use **Build → Build Bundle(s) / APK(s) → Build APK(s)**; the APK path is the same.

## Tests

- **Domain unit tests** (use cases, etc.):
  ```bash
  ./gradlew :domain:testDebugUnitTest
  ```
- If the Gradle wrapper fails, run tests from Android Studio (right‑click `domain/src/test` → Run tests).

## Configuration

Keep private Gradle properties in `~/.gradle/gradle.properties`. Automatic model delivery requires `AI_PACK_URL`, `AI_PACK_VERSION`, `AI_PACK_SHA256`, and `AUTO_DOWNLOAD_AI_PACK=true`. Use a public direct-download URL without credentials. These values are embedded in the APK; the existing `OPENAI_API_KEY` option must not be used to ship production secrets in a public client.

- **Billing**: Pro subscription is wired via Google Play Billing; set up products and signing in the Play Console.
- **Models**: Embedding and QA models are loaded from app assets or the installed AI pack. The strongest ready-made mobile chat models are now trending toward LiteRT-LM (`.litertlm`). For local source builds, see [docs/MODEL_SETUP.md](docs/MODEL_SETUP.md).

## License

MindVault's original source is available under the [MIT License](LICENSE).
Dependencies and model assets retain their own terms; see [third-party notes](THIRD_PARTY_NOTICES.md).

See [CONTRIBUTING.md](CONTRIBUTING.md) for development and pull request guidance.
