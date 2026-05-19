# DeckBridge

**DeckBridge** turns your Android phone into the control surface for a **hardware-style macro deck**—while **host agents** on your Windows or macOS machine receive actions over the **LAN** and drive the desktop for you.

Pair once with a short **onboarding** flow, link a computer via **QR / discovery**, and use the **live mirror** to see pad highlights, knobs, and host context at a glance. The app is built for a **two-device story**: phone as deck, PC or Mac as execution host.

<p align="center">
  <a href="https://github.com/JUANES545/DeckBridge/releases/latest">
    <img src="https://img.shields.io/github/v/release/JUANES545/DeckBridge?color=3DDC84&label=Download%20latest%20APK&logo=android&logoColor=white&style=for-the-badge" alt="Download latest DeckBridge APK from GitHub Releases" />
  </a>
  &nbsp;
  <a href="https://github.com/JUANES545/DeckBridge/releases/latest">
    <img src="https://img.shields.io/github/release-date/JUANES545/DeckBridge?label=Released&logo=github&style=for-the-badge" alt="Latest release date" />
  </a>
</p>

> **Stable build:** always grab the APK from **[Releases → Latest](https://github.com/JUANES545/DeckBridge/releases/latest)**. Version and release notes live next to the download.

---

## Host agents (ready flow)

DeckBridge is designed around **first-party host agents** on the same network:

| Capability | What you get |
|------------|----------------|
| **Discovery** | UDP broadcast on **8766** to find agents on Wi‑Fi |
| **Control plane** | HTTP to the agent (default **8765**) for health, pairing, and action delivery |
| **Pairing** | Guided **PC connection** flow with **QR** payload handoff so the phone trusts the right host |
| **Trust & recovery** | Settings let you refresh endpoints, re-run discovery, and open **“add another computer”** when you change machines |

Each agent lives in its own repository:

| Platform | Repository | Latest release |
|----------|-----------|---------------|
| **Windows** | [DeckBridgePcAgent](https://github.com/JUANES545/DeckBridgePcAgent) | [Releases](https://github.com/JUANES545/DeckBridgePcAgent/releases/latest) |
| **macOS** | [DeckBridgeMacAgent](https://github.com/JUANES545/DeckBridgeMacAgent) | [Releases](https://github.com/JUANES545/DeckBridgeMacAgent/releases/latest) |

This repo ships **only the Android app** (`:app`).

```mermaid
flowchart TB
  subgraph Phone["📱 DeckBridge (Android)"]
    UI[Dashboard + mirror]
    DISC[LAN discovery :8766]
    HTTP[HTTP client :8765]
    QR[QR pairing]
    UI --> DISC
    UI --> HTTP
    UI --> QR
  end
  subgraph Host["💻 Host agent (Windows / macOS)"]
    AG[HTTP agent]
    DESK[Desktop automation]
    AG --> DESK
  end
  DISC -.->|same Wi‑Fi| AG
  HTTP -->|actions + health| AG
  QR -.->|trust payload| AG
```

---

## User flow

```mermaid
flowchart LR
  A[Install APK] --> B[Onboarding]
  B --> C{Link PC now?}
  C -->|QR / discovery| D[Trusted host agent]
  C -->|Later| E[Dashboard]
  D --> E
  E --> F[Settings / add host / health]
```

---

## USB gadget HID (optional, advanced)

Some builds can probe **USB gadget HID** nodes (`hidg*`) for **direct keyboard injection** when the kernel exposes writable devices. That path is **fragile and device-specific**—it is aimed at **privileged / root-capable** setups and is **not** required for the normal **LAN agent** experience. Most users should rely on **Wi‑Fi + host agent** only.

---

## Build from source

```bash
./gradlew :app:assembleDebug
```

Release signing uses `keystore.properties` + `keystore/` (see `keystore.properties.example`); those files stay **out of git**.

```bash
./gradlew :app:assembleRelease
```

---

## Changelog & releases

Human-readable history: [`CHANGELOG.md`](CHANGELOG.md).  
GitHub Releases attach a **signed APK** for each stable tag (see **Download latest APK** above).
