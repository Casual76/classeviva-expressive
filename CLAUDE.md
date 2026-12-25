# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Read [`android/STATO.md`](android/STATO.md) before changing anything: it holds the current state, what is frozen, and the owner's decisions. [`android/PIANO.md`](android/PIANO.md) holds the approved plan.

## Commands

All Gradle commands run from `android/`:

```bash
./gradlew.bat --no-daemon :app:assembleDebug       # Build debug APK
./gradlew.bat --no-daemon :app:assembleRelease      # Build release APK
./gradlew.bat --no-daemon testDebugUnitTest         # Run all unit tests
./gradlew.bat --no-daemon :module:testDebugUnitTest # Run tests for a specific module
./gradlew.bat --no-daemon lintDebug                 # Run lint
```

All Python (gateway) commands run from `backend/gateway/`:

```bash
python -m venv .venv && .venv\Scripts\activate
pip install -e .[test]
uvicorn app.main:app --reload --port 8088
pytest
```

## Architecture

### Module Layers

```
app  →  feature-*  →  core-data  →  core-domain (pure Kotlin)
                   →  core-network
                   →  core-database
                   →  core-datastore
                   →  core-assistant (tools exposed to PampAI)
         (all UI)  →  core-designsystem

wear                                    (watch app, reads snapshots sent by the phone)
wear-delivery, wear-delivery-phone      (install the watch app from the phone; frozen, Pampa Store takes over)
macrobenchmark
```

- **`core-domain`**: Models, repository interfaces, use cases — no Android dependencies.
- **`core-network`**: Retrofit/OkHttp clients. Two entry points are in use: `ClassevivaApiService` (REST, via `RestClient`) and `PortalClient` (scraped web-portal flows). `GatewayClient` (FastAPI gateway) is still in the tree but nothing injects it: do not build on it. `ApiSessionManager` owns token lifecycle; `NetworkModule` wires the shared OkHttp/Retrofit graph.
- **`core-data`**: Repository implementations, register sync (`SchoolSyncCoordinator`, `SyncWorkScheduler` in `SchoolSyncWorker.kt`), notifications, app backup, and the user-data sync with Account Pampa (`UserLocalSync`, `AccountSyncScheduler`).
- **`core-assistant`**: the school tools and cards that Aria uses through PampAI. The app has no assistant of its own.
- **`core-database`**: Room DAOs and entities.
- **`core-datastore`**: DataStore preferences and encrypted settings.
- **`core-designsystem`**: the app's own thin layer on top of the **Fluid Engine** (`android/engine`, a git submodule pinned to a tag). It re-exports `:engine-ui` as `api`, so feature modules get the whole design system without changing their build files, and holds only what is ClasseViva's: the brand accent and `ClassevivaExpressiveTheme`, `GradePill` (which knows what a passing grade is), `FeatureIdentity` (which maps the app's seven sections onto the engine's tone/motif ring), and the bridge from the domain `SyncStatus` to the engine's.

  **The components themselves live in the engine, not here.** Adding one that is generic means adding it to `android/engine` and cutting a release — see `android/engine/ADOZIONE.md` and the `fluid-engine` skill. Never edit files under `android/engine/` without committing them in the engine repo: they vanish at the next update.
- **`feature-*`**: 9 feature modules — `dashboard`, `grades`, `agenda`, `lessons`, `communications`, `absences`, `settings`, `assistant`, `widgets`. Each screen module owns its Screen composable and ViewModel. Secondary screens (homework, materials, documents, notes, schoolbooks, …) are hosted inside the `feature-*` modules above and reached from `MoreHubScreen`.

All Kotlin sources sit under the package root `dev.antigravity.classevivaexpressive`.

### Feature Capability System

Classeviva capabilities are year-scoped and tagged with a `FeatureCapabilityMode` (see [DomainModels.kt](android/core/core-domain/src/main/kotlin/dev/antigravity/classevivaexpressive/core/domain/model/DomainModels.kt)):
- `DIRECT_REST` — covered by the official Classeviva REST API (`ClassevivaApiService` / `RestClient`).
- `DIRECT_PORTAL` — scraped from the web portal via `PortalClient` when no stable REST exists.
- `GATEWAY` — kept only so that old saved data still reads. No feature uses it: justifications, homework and written noticeboard replies go through the portal, noticeboard joins and signatures through REST.
- `TENANT_OPTIONAL` / `UNSUPPORTED` — handled accordingly.

`RegistroFeature` enumerates every capability the app can expose. When adding or modifying a feature, pick the correct `RegistroFeature` entry and capability mode before choosing the data path — repositories in `core-data` branch on this to decide which client to hit.

### UI Pattern

MVVM with Jetpack Compose. ViewModels expose immutable state data classes (`*UiState`) combined from multiple flows using `combine()` + `SharingStarted.WhileSubscribed()`. Screens collect state via `collectAsStateWithLifecycle()`.

Navigation is handled in `MainApp.kt` using a typed NavHost with 5 top-level destinations (Home, Grades, Agenda, Communications, More). Secondary features live under a `MoreHubScreen`.

### Network Parsing

Some Classeviva REST responses include embedded HTML. `NetworkParsers` uses JSoup to convert these to domain models. Tests for this live in `core-network/src/test/` using OkHttp `MockWebServer`.

## Key Files

- `android/gradle/libs.versions.toml` — single source of truth for all dependency versions.
- `android/app/src/main/kotlin/.../MainApp.kt` — root Compose UI, navigation, auth flow.
- `android/app/src/main/kotlin/.../MainViewModel.kt` — session restoration, settings observation, sync scheduling.
- `android/core/core-domain/.../DomainModels.kt` — canonical domain entities.
- `backend/gateway/app/main.py` — FastAPI gateway entry point (not used by the app today).
- `.github/workflows/` — checks that run on every pull request.

## Notes

- `minSdk 26` (Android 8.0), `compileSdk`/`targetSdk 36`.
- Signing config is read from `android/keystore.properties` (git-ignored). The keystore is
  `C:\VibeCoded Projects\pampa.jks`, alias `pampa` — the same key for every app.
- The engine is a submodule: a fresh clone needs `git submodule update --init` before it builds.
- `android/engine.properties` records which engine version this app is pinned to;
  `engine/tools/engine-doctor.ps1 -AppRoot .` checks that everything agrees.
- Parallel builds and build cache are enabled in `gradle.properties`.
