# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build commands

```bash
# Debug build
./gradlew :app:assembleDebug

# Release build (requires keystore.properties + keystore/ — not in git)
./gradlew :app:assembleRelease

# Run all unit tests
./gradlew :app:testDebugUnitTest

# Run a single test class
./gradlew :app:testDebugUnitTest --tests "com.example.deckbridge.mac.MacBridgeServerTest"

# Install on connected device
./gradlew :app:installDebug
```

Release signing uses `keystore.properties` (see `keystore.properties.example`) referencing files under `keystore/`. Both are git-ignored.

## Architecture overview

Single-module Android app (`:app`). No dependency injection framework — all wiring is manual in `DeckBridgeApplication.onCreate()`.

### Entry points

- **`DeckBridgeApplication`** — wires all singletons: two `LanHostClient` instances (one per platform slot: Windows and Mac), their `LanTransportDispatcher`s and `LanCircuitBreaker`s, `MacBridgeServer`/`MacBridgeDispatcher`, `HostDeliveryRouter`, and the single `DeckBridgeRepositoryImpl`.
- **`MainActivity`** — hosts the Compose UI tree. Routes between `OnboardingFlow` and `DeckBridgeNavHost` based on `repository.onboardingComplete`. Dispatches raw `KeyEvent`/`MotionEvent` into the repository for hardware input capture.
- **`DeckBridgeService`** — foreground service started when the app goes to background, stopped on resume.

### Repository layer

`DeckBridgeRepository` (interface) / `DeckBridgeRepositoryImpl` is the single source of truth. It exposes `StateFlow<AppState>` consumed by `MainViewModel`. All persistence goes through `DataStore<Preferences>` (`data/preferences/`). There are no Room databases.

### Action delivery pipeline

```
User tap / hardware input
  → DeckBridgeRepository
    → PlatformActionResolver (resolves macro → ResolvedAction)
      → HostDeliveryRouter
          ├─ Windows slot → LanTransportDispatcher (winLanClient) → HTTP POST /action
          ├─ Mac slot, channel=LAN → LanTransportDispatcher (macLanClient) → HTTP POST /action
          └─ Mac slot, channel=MAC_BRIDGE → MacBridgeDispatcher → MacBridgeServer (local TCP)
```

`LanCircuitBreaker` wraps each LAN dispatcher — after repeated failures it opens the circuit to stop hammering an unreachable host.

### LAN / pairing

- **Discovery**: `LanDiscovery` sends UDP broadcast on port **8766**; agents reply with their address.
- **Control plane**: `LanHostClient` (OkHttp) talks to the agent HTTP server (default port **8765**). Endpoints: `GET /health`, `POST /action`, pairing v1.
- **QR pairing**: `QrScanScreen` decodes a QR payload → `PcConnectionViewModel` calls the repository to store host/port/token.

### UI / navigation

Compose + Navigation. All routes are in `DeckBridgeDestinations` (`ui/navigation/DeckBridgeNavHost.kt`):

| Route | Screen |
|---|---|
| `home` | `HomeScreen` + `MainViewModel` |
| `settings` | `SettingsScreen` |
| `calibration` | `CalibrationScreen` |
| `grid_edit/{buttonId}` | `GridButtonEditScreen` |
| `knob_edit/{knobId}` | `KnobEditScreen` |
| `connect_graph/{addHostFlow}` | nested graph: `PcConnectionHomeScreen` → `QrScanScreen` |

`MainViewModel` is reused across `HOME`, `SETTINGS`, and the edit screens (scoped per `viewModelStoreOwner`). `PcConnectionViewModel` is scoped to the `connect_graph` nested back-stack entry so state survives `HOME → QR` navigation.

### Package layout

```
actions/        ActionDispatcher interface, HostDeliveryRouter, LoggingActionDispatcher
accessibility/  DeckBridgeAccessibilityService
data/
  deck/         Grid/knob layout JSON, display helpers, validators, presets
  hardware/     HardwareBridge (USB HID + Bluetooth keyboard), CalibrationJson
  mock/         MockAppStateFactory (Compose previews)
  preferences/  DataStore read/write helpers
  repository/   DeckBridgeRepository interface + Impl
domain/
  deck/         Persisted deck/knob models, DeckMultiPageSurface
  hardware/     HardwareControlId, CalibrationSessionUi, KnobMirrorRotationAccum
  model/        AppState, ButtonAction, ConnectionStatus, HostPlatform, etc.
  pairing/      DeckbridgePairingPayload, PairingCodeFactory
input/          KeyboardCaptureRules, InputDeviceSnapshotFactory
lan/            LanHostClient, LanDiscovery, LanTransportDispatcher, LanCircuitBreaker
logging/        DeckBridgeLog (in-memory), SessionFileLog (file flush on stop)
mac/            MacBridgeServer (TCP), MacBridgeDispatcher
profiles/       Profile model
service/        DeckBridgeService (foreground)
ui/
  calibration/  CalibrationScreen
  connect/      PcConnectionHomeScreen, QrScanScreen, PcConnectionViewModel
  deck/         GridButtonEditScreen, KnobEditScreen, edit ViewModels
  hardware/     HardwareMirrorPanel (live pad highlights)
  home/         HomeScreen, MainViewModel, DashboardChrome, animated backgrounds
  navigation/   DeckBridgeNavHost, DeckBridgeDestinations
  onboarding/   OnboardingFlow, components
  settings/     SettingsScreen
  splash/       BrandedSplashScreen
  theme/        Color, Theme, Type
update/         AppUpdateManager, UpdateInfo, UpdateState
```

### Key data models

- **`AppState`** — the single UI snapshot consumed by all screens via `MainViewModel`.
- **`DeckMultiPageSurface`** — multi-page deck grid; each page has a `DeckGridLayoutPersisted` (list of `DeckGridButtonPersisted`) plus optional knob layout.
- **`HostPlatform`** — `WINDOWS` | `MAC`; determines which LAN slot is active.
- **`HostDeliveryChannel`** — `LAN` | `MAC_BRIDGE`; used only for the Mac slot.
- **`ResolvedAction`** — the fully resolved action (key combo, shortcut name, etc.) passed to `ActionDispatcher.dispatch()`.

### Versioning

`versionCode` and `versionName` live in `app/build.gradle.kts`. Changelog is in `CHANGELOG.md`. GitHub Releases attach a signed APK per tag.

## Related repositories

| Repo | Description |
|---|---|
| [DeckBridgeAgent](https://github.com/JUANES545/DeckBridgeAgent) | Cross-platform host agent (macOS + Windows) — single codebase, `server.py` entry point |
| [studio](https://github.com/JUANES545/studio) | Personal Studio page showcasing all projects |

The host agent protocol (ports, pairing v1 API, action JSON contract) is documented in `DeckBridgeAgent/README.md`.
