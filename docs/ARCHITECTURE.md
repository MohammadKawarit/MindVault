# MindVault architecture

## Overview

MindVault follows a **multi-module** structure with clear separation between UI, business logic, data, and AI/workers.

```
app          → Android UI, navigation, billing, security
domain       → Use cases, repository interfaces, domain models (no Android)
data         → Repository implementations, ObjectBox
ai           → Embeddings (ONNX), tokenizers, QA service
worker       → WorkManager jobs (indexing, insights)
benchmarking → Performance tests
```

## Data flow

1. **Search**
   User enters text or picks an image → `SemanticSearchUseCase` → embedding via ONNX → vector search → results mapped to `SearchResult` (doc, SMS, contact, etc.).

2. **Q&A**
   User asks a question → `AskQuestionUseCase` → semantic search for context → prompt built from context + history → `QaService` (e.g. Gemma) or free-tier summary → answer + optional suggested action and sources.

3. **Indexing**
   Workers (documents, images, SMS, contacts, calendar, call log, etc.) run under WorkManager; they write to ObjectBox and call embedding/vector APIs. Subscription limits (document/image count) are enforced via `SubscriptionStatus`.

## Key design choices

- **Domain independence**
  `domain` does not depend on `app` or Android. Feature gating is done via `SubscriptionStatus` (interface in domain, implemented by `SubscriptionManager` in app).

- **Dependency injection**
  Koin; modules live in `app` (`appModule`, `dataModule`, `domainModule`). Workers resolve dependencies from the same Koin context.

- **Persistence**
  ObjectBox with encryption; entities and DAOs in `data`, repositories implement domain interfaces.

- **Errors**
  Use cases catch exceptions and return safe defaults (e.g. empty list, friendly message). ViewModels expose error state; UI shows toasts or empty states and upgrade prompts where relevant.

## Testing

- **Domain**
  Unit tests for use cases in `domain/src/test` with mocks for repositories and services. Run with `./gradlew :domain:testDebugUnitTest` or from Android Studio.

- **App / integration**
  Add instrumented or UI tests as needed; benchmarking in `benchmarking` module.
