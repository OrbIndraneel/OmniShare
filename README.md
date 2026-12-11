# OmniShare

**Decentralized, Offline Peer-to-Peer File-Transfer Platform (Native Android)**

OmniShare enables two compatible Android smartphones to discover each other, pair securely (via QR code or peer discovery), establish a direct **Wi-Fi Direct** link, and transfer large files without internet access, mobile data, cloud services, or external Wi-Fi routers.

---

## Engineering Targets (Unmeasured Until Real-Device Benchmarks)

| Parameter | Target |
|---|---|
| Communication range | 30–100 metres |
| Sustained transfer speed | 50–100 Mbps |
| Initial platform | Native Android (Kotlin, Jetpack Compose, Material 3) |
| Network topology | Direct device-to-device (`WifiP2pManager`) |
| Internet / router dependency | Zero |
| Maximum initial file target | 10 GB (streamed, resumable) |
| Security | Ephemeral QR/out-of-band pairing + TLS 1.3 + SHA-256 |

---

## Current Project Status

- **Phase 0 (Complete):** Environment audit, technical feasibility report, 7-layer architecture, OSTP v1 framing spec, and risk register.
- **Phase 1 (Complete):** Native Android Gradle project initialized under `android/` (`compileSdk 35`, `minSdk 26`, `targetSdk 35`) with Material 3 Compose shell, `RadioTransport` contract, and `TransferStateMachine` (4 passing unit tests + verified debug APK build).
- **Phase 2 (Implemented — Pending 2-Device Hardware Test):** `WifiDirectTransport` peer discovery, Group Owner/Client negotiation, interface-bound TCP `TcpMessageChannel`, `PocConnectionCoordinator`, and minimal Material 3 `WifiDirectPocScreen` for bidirectional test-message exchange.
- **Phase 3 (Implemented — Pending 100 MB 2-Device Hardware Test):** OSTP v1 binary framing (`OstpFrameCodec`), `256 KB` streaming chunking, per-chunk `CRC-32`, streaming `SHA-256` verification, safe `.part` -> `Downloads/OmniShare` export, and `TransferScreen` UI (`0.3.0-mvp`).
- **Phase 4 (Implemented — Pending 1 GB+ 2-Device Hardware Test):** Room manifest persistence (`transfers` + `received_chunks`), `ChunkTracker` duplicate skipping, pause/resume, selective `MISSING_CHUNK_REQUEST` retransmission, and `TransferForegroundService` (`0.4.0-recovery`).
- **Phase 5 (Implemented — Unit Tested Over Loopback TLS 1.3):** Ephemeral EC P-256 X.509 v3 certificates (`EphemeralSessionIdentity`), mutual TLS 1.3 socket upgrade & SHA-256 pinning (`TlsSocketFactory`), deterministic 6-digit SAS verification, HMAC pairing token verification, monotonic replay protection, and session TTL expiration (`0.5.0-security`).
- **Phase 6 (Implemented — QR Pairing & Polished UI):** Compact `PairingQrCodec`, ZXing QR generation (`QrBitmapGenerator`), live CameraX `ImageAnalysis` QR scanner (`CameraXQrAnalyzer`), unified `AppContainer`, persisted `SettingsRepository` (theme, band, chunk size, strict pin), and full Material 3 navigation across `HomeScreen`, `WifiDirectPocScreen`, `PairingScreen`, `TransferScreen`, `HistoryScreen`, `DiagnosticsScreen`, and `SettingsScreen` (`0.6.0-qr-ui`).
- **Phase 7 (Next):** Adaptive chunking, optional compression, performance tuning, and real two-phone 5–100 m benchmarks.

---

## Repository Layout

```text
omnishare/
├── android/                  # Native Android Gradle project (Kotlin + Compose + Room + CameraX)
├── docs/
│   ├── ARCHITECTURE.md       # 7-layer architecture, OSTP binary protocol & state machine
│   ├── DEVELOPMENT.md        # SDK, JDK, Gradle & ADB build/install instructions
│   ├── FEASIBILITY.md        # Radio, speed, range, OS & security feasibility audit
│   ├── NETWORKING.md         # RadioTransport & Wi-Fi Direct lifecycle details
│   ├── ROADMAP.md            # Phases 0–8 plan & risk register
│   ├── SECURITY.md           # TLS 1.3, cert pinning, replay protection & storage safety
│   └── TESTING.md            # Unit, instrumentation, failure & benchmark plan
├── CHANGELOG.md
└── omnishare_wifidirect_qr_flowchart.png
```

---

## Quick Build & Test

```powershell
cd d:\College\omnishare\android
.\gradlew.bat testDebugUnitTest assembleDebug
```

See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) for SDK/JDK configuration and `adb install` steps.
