# OmniShare — Phase 0 Technical Feasibility Report

> **Status:** Phase 0 (Pre-Implementation Audit & Feasibility)  
> **Scope:** Native Android decentralized offline P2P file-transfer platform (`50–100 Mbps`, `30–100 m`, up to `10 GB`, zero internet/router dependency)

---

## 1. Local Development Environment Audit (Verified)

Inspected directly on the development workstation:

| Component | Status | Observed Details |
|---|---|---|
| **Android SDK** | Installed | `D:\Android\Sdk` (`platforms/android-35`, `build-tools/35.0.0`, `cmdline-tools/latest`, `platform-tools`) |
| **Env Vars** | Unset | `ANDROID_HOME` and `ANDROID_SDK_ROOT` are currently empty; `local.properties` (`sdk.dir=D\:\\Android\\Sdk`) must be generated for Gradle builds |
| **JDK** | Installed (Multiple) | `JAVA_HOME` points to `C:\Program Files\Amazon Corretto\jdk25.0.4_7`; **JDK 21.0.12** (`jdk21.0.12_8`) and **JDK 17.0.20** (`jdk17.0.20_8`, `jdk-17`) are installed and compatible with AGP 8.x / Gradle 8.14.3 |
| **Gradle** | Cached | `gradle-8.14.3-all` and `gradle-9.3.1-bin` cached at `C:\Users\indra\.gradle\wrapper\dists` |
| **Kotlin CLI** | Not on PATH | `kotlinc` is not installed globally; Kotlin compiler will be resolved via the Kotlin Gradle Plugin |
| **Android Studio** | Not at default paths | Neither `C:\Program Files\Android\Android Studio` nor `D:\Android\Android Studio` exists; CLI Gradle + ADB workflow is available |
| **ADB & Devices** | Ready / 0 devices | `D:\Android\Sdk\platform-tools\adb.exe` runs (`tcp:5037`); **0 physical devices currently attached** |
| **NDK** | Not installed | Pure Kotlin/Java (plus standard Java/Conscrypt TLS & compression APIs) requires no NDK in Phases 1–7 |

**Actionable Constraints:**
- Pin Gradle's JVM to **JDK 21** (`org.gradle.java.home=C:\\Program Files\\Amazon Corretto\\jdk21.0.12_8`) so builds do not fail on the system default JDK 25.
- Two physical Android smartphones are required before Phase 2 hardware verification and Phase 7/10 throughput benchmarks.

---

## 2. Radio, Throughput & Range Feasibility

| Target | Engineering Assessment | Confidence / Constraint |
|---|---|---|
| **Zero Internet / Zero Router** | **Feasible** via Android `WifiP2pManager` (Wi-Fi Direct creates an autonomous/negotiated P2P group with a local soft-AP Group Owner) | **High** — core Android API since API 14 |
| **Sustained 50–100 Mbps** | **Conditionally feasible** on 5 GHz Wi-Fi 5/6 devices at short-to-medium line-of-sight (`~40–250+ Mbps` TCP goodput typical under clean 5 GHz 80 MHz conditions; `~10–40 Mbps` typical on 2.4 GHz or congested RF) | **Unmeasured** — depends on chipset, antenna, thermal throttling, and UFS/eMMC flash write speed |
| **30–100 m Range** | **High risk at upper bound with 50–100 Mbps.** Smartphone internal antennas (~15–20 dBm TX) reach 30–100 m outdoors on 2.4 GHz at reduced MCS rates, whereas 5 GHz attenuates steeply past ~30 m or through walls | **Unmeasured** — must benchmark 5, 15, 30, 50, 75, 100 m indoors & outdoors separately |
| **10 GB File Target** | **Feasible** using streaming chunked I/O (`256 KB` default chunks, `Long` 64-bit offsets), Room manifest persistence, and `StatFs` free-space pre-checks | **Constraint:** FAT32 external SD cards cap single files at `4 GB`; internal app/MediaStore/SAF storage (`ext4`/`f2fs`) supports `>10 GB` |
| **Wi-Fi Aware (Phase 8)** | **Device-dependent.** Requires `PackageManager.FEATURE_WIFI_AWARE` (API 26+ / data-path API 29+) and is absent on many budget/mid-range phones; cannot reliably run concurrently with Wi-Fi Direct on single-radio chipsets | **Deferred to Phase 8** behind `RadioTransport` abstraction |
| **BLE Discovery (Optional)** | **Feasible for small beacons/pairing metadata only** (`<1 Mbps` practical throughput); never suitable for bulk file transport | **Optional discovery assist** |

**Important:** No claim of `50–100 Mbps` or `30–100 m` will be made until measured on two physical Android devices under documented test conditions.

---

## 3. Android OS & Networking Constraints

1. **Runtime Permissions by API Level:**
   - **Android 13+ (API 33+):** `NEARBY_WIFI_DEVICES` (`usesPermissionFlags="neverForLocation"` when location is not derived) + `CAMERA` (for pairing QR). Note: some OEM stacks still enforce location service toggle enabled for P2P discovery.
   - **Android 12 and below (API ≤ 32):** `ACCESS_FINE_LOCATION` is required for `WifiP2pManager.discoverPeers()`.
   - **Android 14+ (API 34+):** Foreground Service requires explicit `foregroundServiceType` (`connectedDevice` and/or `dataSync`) plus `POST_NOTIFICATIONS`.
2. **Socket Routing & Interface Binding:**
   - If either smartphone keeps cellular data or an external router Wi-Fi active, default `Socket()` calls may route over `rmnet` or `wlan0` instead of `p2p-wlan0-0`.
   - Mitigation: bind sockets explicitly to the P2P local interface address obtained from `WifiP2pInfo.groupOwnerAddress` / `NetworkInterface` enumeration (and `Network.bindSocket` when a `Network` handle applies).
3. **Band & Channel Control:**
   - Android does not allow apps to force arbitrary Wi-Fi channels or DFS bands. `WifiP2pConfig.Builder.setGroupOperatingBand(...)` (API 29+) provides a `2.4 GHz` / `5 GHz` / `AUTO` preference only when creating an autonomous group, subject to chipset and regulatory country code.
4. **Role Independence (Group Owner ≠ Sender):**
   - `WifiP2pManager` Group Owner (`GO`) is the IP gateway (`192.168.49.1`), while the Group Client (`GC`) receives a DHCP address (`192.168.49.x`).
   - OmniShare decouples **P2P Group Role** (`GO`/`GC`) from **OSTP Transfer Role** (`Sender`/`Receiver`): the `GO` hosts the TLS listening socket (`ServerSocket` on `192.168.49.1:<port>`), and once the TLS session is established, **either side** can send or receive files.
5. **Doze / Screen-Off Resilience:**
   - Transfers running >30 seconds must run inside an active **Foreground Service** holding `PowerManager.PARTIAL_WAKE_LOCK` and `WifiManager.WifiLock` (`WIFI_MODE_FULL_HIGH_PERF` / `WIFI_MODE_FULL_LOW_LATENCY` on API 29+).

---

## 4. Security & Integrity Feasibility

- **Transport Security:** Standard `TLS 1.3` (`javax.net.ssl.SSLServerSocket` / `SSLSocket`, TLSv1.3 enabled by default on Android 10+/API 29+).
- **Out-of-Band Authentication (No CA / No Internet):**
  - Each session generates an ephemeral EC P-256 keypair and a self-signed X.509 certificate + 256-bit random session token.
  - The pairing QR carries `{ deviceName, sessionToken, certPinSha256, goPinOrP2pMac/Passphrase, protocolVersion }` (or out-of-band SAS confirmation code when discovered without QR).
  - The peer verifies the TLS peer certificate's SPKI/cert SHA-256 fingerprint against the pairing pin before accepting `SESSION_INIT`, blocking passive eavesdropping and active MITM attacks.
  - **QR contents, MACs, IPs, and Wi-Fi group membership are never treated as identity proof alone.**
- **Data Integrity:** Per-chunk CRC-32 for fast corrupt-frame detection + streaming full-file SHA-256 verification before promoting temporary `.part` files to final user storage.

---

## 5. Repository Structure Decision

The repository hosts the native Android Kotlin/Gradle project in `android/` alongside architecture, feasibility, security, networking, and testing documentation in `docs/`. Legacy browser-only Web PWA files were removed per user request so the repository focuses cleanly on the native Android Wi-Fi Direct platform.
