# Third-party dependencies and model assets

The MIT license applies to original MindVault source, not to dependencies,
generated upstream code, Android SDK components, or downloaded models.
Exact dependency versions are declared in the module Gradle files.

## Upstream references

- AndroidX and Material Components: https://source.android.com/docs/setup/about/licenses and https://github.com/material-components/material-components-android
- Kotlin and coroutines: https://github.com/JetBrains/kotlin and https://github.com/Kotlin/kotlinx.coroutines
- Koin: https://github.com/InsertKoinIO/koin
- ObjectBox runtime and code generator: https://github.com/objectbox/objectbox-java
- ONNX Runtime: https://github.com/microsoft/onnxruntime
- MediaPipe: https://github.com/google-ai-edge/mediapipe
- LiteRT-LM: https://github.com/google-ai-edge/LiteRT-LM
- DJL SentencePiece: https://github.com/deepjavalibrary/djl
- Google ML Kit: https://developers.google.com/ml-kit/terms
- Google Play Billing: https://developer.android.com/google/play/billing
- SQLCipher: https://github.com/sqlcipher/sqlcipher
- PDFBox Android: https://github.com/TomRoush/PdfBox-Android
- Apache POI and Commons Compress: https://poi.apache.org/ and https://commons.apache.org/proper/commons-compress/
- Gson and Glide: https://github.com/google/gson and https://github.com/bumptech/glide
- JUnit and Mockito: https://github.com/junit-team/junit4 and https://github.com/mockito/mockito

These references are an inventory, not a complete binary-distribution license
bundle. Review LICENSE/NOTICE files for the resolved versions and transitive
dependencies before distributing an APK. In particular, ObjectBox generator
and runtime terms must be considered separately; ML Kit and Play services have
their own service/SDK terms.

## Models

No weights or tokenizers are included in the source snapshot. Setup scripts
reference MiniLM from https://huggingface.co/sentence-transformers/all-MiniLM-L6-v2
and Gemma-related repositories. Review the exact model card and license for
every downloaded artifact, including converted community models. The app's MIT
license does not grant model redistribution rights or imply upstream endorsement.
