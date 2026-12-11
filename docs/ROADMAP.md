# OmniShare — Development Roadmap & Risk Register

## 1. Phased Implementation Plan

| Phase | Goal | Key Deliverables | Exit / Success Gate |
|---|---|---|---|
| **Phase 0** | Feasibility & Architecture | Environment audit, `FEASIBILITY.md`, `ARCHITECTURE.md`, `ROADMAP.md` | Confirmed target directory layout & tooling |
| **Phase 1** | Android Project Init | Gradle + Kotlin + Material 3 + Room + Coroutines + DI + Base Docs | `./gradlew assembleDebug testDebugUnitTest` passes |
| **Phase 2** | Wi-Fi Direct PoC | `RadioTransport`, `WifiDirectTransport`, permissions, P2P TCP ping/pong | Two real phones connect offline & exchange messages |
| **Phase 3** | File Transfer MVP | OSTP framing, 256 KB chunking, streaming I/O, progress, SHA-256 | Verified `100 MB` file transfer between two real phones |
| **Phase 4** | Reliability & Recovery | Room manifests, selective resend, pause/resume, Foreground Service | Verified `1 GB+` transfer survives forced disconnect & resume |
| **Phase 5** | Security | TLS 1.3, ephemeral cert pinning, replay protection, consent prompt | Invalid/unpinned peer rejected; encrypted traffic verified |
| **Phase 6** | QR Pairing & UI | CameraX QR scanner, pairing QR, full Material 3 screens & Diagnostics | Zero-typing QR-to-Wi-Fi-Direct transfer end-to-end |
| **Phase 7** | Performance Tuning | Benchmark 16 KB–1 MB chunks, adaptive compression, 2.4 vs 5 GHz, 5–100 m | Published real-device benchmark report (`50–100 Mbps` audit) |
| **Phase 8** | Wi-Fi Aware Extension | `WifiAwareTransport` capability-gated adapter & comparative benchmark | Independent benchmark without regressing Wi-Fi Direct |

---

## 2. Risk Register

| ID | Risk | Impact | Likelihood | Mitigation |
|---|---|---|---|---|
| **R1** | `5 GHz` attenuation drops speed below `50 Mbps` at `50–100 m` | High | High | Benchmark `2.4 GHz` vs `5 GHz` across `5–100 m`; document real operating envelope honestly |
| **R2** | Android OS kills background sockets during multi-GB transfers | High | High | Run transfers inside Foreground Service (`connectedDevice`/`dataSync`) + `WakeLock` + `WifiLock` |
| **R3** | Multi-network routing sends TCP over cellular/home Wi-Fi instead of `p2p0` | High | Medium | Bind sockets to P2P local interface IP (`InetAddress` / `Network.bindSocket`) |
| **R4** | OEM / Android API 29–35 differences in `WifiP2pManager` permissions & GO behavior | Medium | High | Version-branched permission checks (`NEARBY_WIFI_DEVICES` vs `ACCESS_FINE_LOCATION`) + real-device matrix |
| **R5** | No physical Android devices attached (`0` via `adb devices`) | High | Current | Connect 2 real Android devices before Phase 2 hardware testing |
| **R6** | System `JAVA_HOME` is JDK 25 (unsupported by AGP 8.x) | Medium | Current | Pin `org.gradle.java.home` in `gradle.properties` to installed JDK 21 (`jdk21.0.12_8`) |
| **R7** | FAT32 SD card `4 GB` file limit blocks `10 GB` target | Medium | Low | Target internal/SAF `ext4`/`f2fs` storage and validate available `StatFs` space upfront |
