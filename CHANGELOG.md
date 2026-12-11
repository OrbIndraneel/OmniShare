# Changelog

## [Phase 6] - QR Pairing & Polished Material 3 UI
- Added compact out-of-band pairing codec (`PairingQrCodec`), ZXing matrix/bitmap generator (`QrBitmapGenerator`), CameraX `ImageAnalysis` QR analyzer (`CameraXQrAnalyzer`), and `QrPairingCoordinator`.
- Moved `OstpTransferCoordinator`, `QrPairingCoordinator`, `SettingsRepository`, and Foreground Service lifecycle coordination into `AppContainer` so transfers, pins, and settings persist cleanly across screens.
- Added `HomeScreen`, `PairingScreen` (Show My QR + CameraX Scan Peer QR + manual code fallback), `HistoryScreen` (All/Completed/Interrupted/Failed filter chips + Resume/Delete), `DiagnosticsScreen` (strictly OS-reported & measured telemetry), and `SettingsScreen` (System/Dark/Light theme, preferred band, chunk size, strict QR pin, temp cache cleaner).
- Wired floating capsule Bottom Dock + TopHeader pill controls in `MainActivity`, bumped app version to `0.6.0-qr-ui` (`versionCode = 6`), and added `PairingQrCodecTest`.
- Applied Preview A **Obsidian Black, Golden (`#F5B700`), and Yellow-Green (`#A3E635`)** design system (`OmniShareColors`, `Components.kt`) with dual hero Send/Receive tiles, contour wave header, folder summary cards, and dark window startup theme.

## [Phase 5] - Security (TLS 1.3, Pinning, SAS & Replay Protection)
- Added `EphemeralSessionIdentity` + pure-Kotlin `Asn1X509Builder` (`core/security`) generating per-session EC P-256 (`secp256r1`) keypairs, self-signed X.509 v3 certificates (`SHA256withECDSA`), `SecureRandom` 128-bit session IDs, pairing tokens, and 6-digit SAS codes.
- Added `TlsSocketFactory` (`core/security`) upgrading P2P TCP sockets to mutual-authenticated TLS 1.3 (`needClientAuth = true`) with constant-time SHA-256 fingerprint pinning (`EphemeralPinningTrustManager`).
- Added strict monotonic 64-bit sequence replay protection (`readValidatedFrame`), session TTL expiration, HMAC pairing token proof, and `SecuritySessionInfo` state in `OstpConnectionSession` & `OstpPayloads`.
- Integrated mutual TLS 1.3 and fingerprint pinning into `OstpTransferCoordinator`, `TransferViewModel`, and `TransferScreen` (displaying TLS protocol/cipher, peer cert fingerprint, 6-digit SAS confirmation, and optional pin/token entry), and bumped version to `0.5.0-security` (`versionCode = 5`).
- Added `TlsSocketFactoryTest` and `OstpSecuritySessionTest` covering TLS 1.3 handshake, MitM cert rejection, replay detection, and session expiry.

## [Phase 4] - Reliability & Recovery
- Added Room database (`OmniShareDatabase`, `TransferManifestEntity`, `ChunkRecordEntity`, `TransferManifestDao`, `TransferManifestRepository`) to persist transfer state and verified chunk indices.
- Added `ChunkTracker` (`BitSet`-backed O(1) duplicate skipping and missing-chunk enumeration).
- Upgraded `OstpConnectionSession` & `OstpPayloads` with `TRANSFER_PAUSE`, `TRANSFER_RESUME`, selective `MISSING_CHUNK_REQUEST` retransmission, and safe `.part` preservation across disconnects.
- Added `TransferForegroundService` (`connectedDevice`, `PARTIAL_WAKE_LOCK`, `WifiLock`, progress notification) for multi-GB resilience.
- Updated `TransferScreen` & `TransferViewModel` with Pause/Resume controls and Room transfer manifest history, and bumped version to `0.4.0-recovery` (`versionCode = 4`).

## [Phase 3] - File Transfer MVP
- Implemented OSTP v1 length-prefixed binary framing (`OstpFrame`, `OstpFrameCodec`, `OstpPayloads`) across all 14 frame types.
- Implemented streaming `StreamChunkReader` (`256 KB` default chunks), `IntegrityVerifier` (per-chunk `CRC-32` + streaming `SHA-256`), and `TransferFileStorage` (`.part` staging, `StatFs` free-space checks, collision-safe `MediaStore.Downloads/OmniShare` export).
- Implemented bidirectional `OstpConnectionSession` and transport-agnostic `OstpTransferCoordinator`.
- Added `TransferScreen` & `TransferViewModel` with SAF file picker, receiver approval prompt, live speed (`Mbps`)/ETA/progress, SHA-256 readout, and shared `AppContainer`.
- Added unit tests (`OstpFrameCodecTest`, `IntegrityAndChunkerTest`, `OstpEndToEndTransferTest`) and bumped app version to `0.3.0-mvp` (`versionCode = 3`).

## [Phase 2] - Wi-Fi Direct Proof of Concept
- Implemented `WifiDirectTransport` (`transport/wifidirect`) and `WifiDirectPermissionHelper` (`NEARBY_WIFI_DEVICES` on API 33+, `ACCESS_FINE_LOCATION` on API ≤32).
- Implemented `P2pInterfaceResolver`, length-prefixed `PocMessageCodec`, and bidirectional `TcpMessageChannel` (`core/networking`).
- Implemented transport-agnostic `PocConnectionCoordinator` (`connection/session`) supporting role-independent messaging regardless of Group Owner/Client status.
- Added minimal Material 3 `WifiDirectPocScreen` + `WifiDirectPocViewModel` (`ui/discovery`) and wired navigation from `MainActivity`.
- Fixed `AndroidManifest.xml` lint warnings (`data_extraction_rules`, `backup_rules`, `tools:targetApi="s"`).
- Added JVM unit tests for `P2pInterfaceResolver`, `PocMessageCodec`, `TcpMessageChannel`, and `PocConnectionCoordinator`.

## [Phase 1 Cleanup] - Android-Only Repository
- Removed legacy browser Web PWA files (`src/`, `public/`, `dist/`, `node_modules/`, Vite/Tailwind/npm configs) per user confirmation.
- Updated root `README.md`, `.gitignore`, and `docs/` for the native Android project.

## [Phase 1] - Android Project Initialization
- Added `android/` native Kotlin + Jetpack Compose + Material 3 Gradle project (`compileSdk 35`, `minSdk 26`, `targetSdk 35`).
- Configured Room, Coroutines, Navigation Compose, CameraX, and ZXing dependencies via `gradle/libs.versions.toml`.
- Added foundational `RadioTransport` abstraction (`transport/api`) and 14-state `TransferStateMachine` (`core/common`) with unit tests.
- Added Phase 0 & Phase 1 documentation (`docs/FEASIBILITY.md`, `docs/ARCHITECTURE.md`, `docs/ROADMAP.md`, `docs/DEVELOPMENT.md`, `docs/NETWORKING.md`, `docs/SECURITY.md`, `docs/TESTING.md`).

## [Phase 0] - Technical Feasibility & Architecture
- Audited local Android SDK (`D:\Android\Sdk`), JDKs (`JDK 21`), Gradle (`8.14.3`), and ADB device availability.
- Produced technical feasibility report, 7-layer architecture diagrams, OSTP v1 protocol spec, and risk register.
