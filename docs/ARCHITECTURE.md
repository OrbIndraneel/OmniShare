# OmniShare — Phase 0 System Architecture & OSTP Specification

## 1. Layered Architecture

OmniShare separates transport, connection lifecycle, security, protocol framing, persistence, and UI into 7 strict layers so transports (`WifiDirectTransport`, future `WifiAwareTransport`) and engines (future Rust core) remain interchangeable.

```mermaid
flowchart TB
    L1["Layer 1: UI (Compose / Material 3, ViewModels, StateFlow)"]
    L2["Layer 2: Discovery & Pairing (CameraX QR Scanner, Pairing QR Generator, Optional BLE)"]
    L3["Layer 3: Radio Abstraction (RadioTransport interface -> WifiDirectTransport / WifiAwareTransport)"]
    L4["Layer 4: Connection Management (GO/GC Negotiation, Interface Binding, TCP Socket Lifecycle)"]
    L5["Layer 5: Secure Communication (TLS 1.3, Ephemeral Keys, Cert Pinning, Replay Nonces, Consent)"]
    L6["Layer 6: Transfer Engine (OSTP Framing, 256KB Chunking, Adaptive Compression, Resume, SHA-256)"]
    L7["Layer 7: Persistence (Room/SQLite Manifests, Chunk Bitmap, SAF Streaming, Temp .part Storage)"]

    L1 --> L2
    L1 --> L6
    L1 --> L7
    L2 --> L3
    L2 --> L5
    L3 --> L4
    L4 --> L5
    L5 --> L6
    L6 --> L7
```

---

## 2. Component Dependency Diagram

```mermaid
flowchart LR
    UI["ui/* (Home, Discovery, Pairing, Transfer, History, Diagnostics)"]
    SVC["service/TransferForegroundService"]
    ENG["transfer/* (Sender, Receiver, OSTP Codec, Chunker, Integrity)"]
    SEC["core/security (TlsSessionFactory, EphemeralCert, ReplayGuard)"]
    CONN["connection/* (ConnectionManager, SocketBinder)"]
    RADIO["transport/api (RadioTransport)"]
    WD["transport/wifidirect (WifiDirectTransport)"]
    WA["transport/wifiaware (WifiAwareTransport - Phase 8)"]
    DATA["data/* (Room DB, TransferManifestDao, FileRepository)"]

    UI --> SVC
    UI --> DATA
    SVC --> ENG
    SVC --> CONN
    ENG --> SEC
    ENG --> DATA
    CONN --> RADIO
    CONN --> SEC
    WD -. implements .-> RADIO
    WA -. implements .-> RADIO
```

**Strict Dependency Rules:**
- `ui/*` never imports `WifiP2pManager`, `Socket`, or OSTP byte codecs directly.
- `transfer/*` and `connection/*` depend only on `RadioTransport`, never on `WifiDirectTransport` internals.
- `WifiDirectTransport` owns all Android `WifiP2pManager` broadcast receivers and callbacks.

---

## 3. Wireless Connection & Transfer Workflow

```mermaid
sequenceDiagram
    participant A as Device A (User / Peer)
    participant B as Device B (User / Peer)

    Note over A,B: Phase 1 — Discovery & Out-of-Band Pairing
    B->>B: Start autonomous/discoverable P2P + Ephemeral Cert
    B-->>A: Display Pairing QR (sessionToken, certPin, P2P info) OR BLE/P2P Discovery
    A->>A: CameraX scans Pairing QR (or selects discovered peer)

    Note over A,B: Phase 2 — Wi-Fi Direct Link & Socket Setup
    A->>B: WifiP2pManager.connect() + GO Negotiation
    B-->>A: P2P Group Formed (GO @ 192.168.49.1, GC @ 192.168.49.x)
    Note over A,B: GO hosts TLS ServerSocket regardless of who sends files

    Note over A,B: Phase 3 — TLS 1.3 & OSTP Session
    A->>B: TCP Connect (bound to P2P interface) -> TLS 1.3 Handshake
    A->>B: Verify Peer Cert Pin == Pairing QR certPin
    A->>B: OSTP SESSION_INIT (protocolVersion, capabilities, nonce)
    B-->>A: OSTP SESSION_ACCEPT (selectedChunkSize, compressionSupport)

    Note over A,B: Phase 4 — Metadata, Consent & Chunk Stream
    A->>B: OSTP FILE_METADATA (transferId, name, size, totalChunks, SHA-256)
    B->>B: User Consent + Free Space Check + Open .part file
    B-->>A: OSTP TRANSFER_START (or MISSING_CHUNK_REQUEST if resuming)
    loop For each missing chunk
        A->>B: OSTP DATA_CHUNK (index, crc32, flags, payload)
        B->>B: Verify CRC-32 -> Write at offset -> Mark chunk bit in Room
        B-->>A: OSTP CHUNK_ACK (batched / window ACK)
    end
    A->>B: OSTP TRANSFER_COMPLETE
    B->>B: Verify File Size + Full-File SHA-256 -> Atomic Move to SAF Output
    B-->>A: OSTP INTEGRITY_RESULT (VERIFIED)
```

---

## 4. `RadioTransport` Abstraction (`transport/api`)

```kotlin
interface RadioTransport {
    val transportType: TransportType // WIFI_DIRECT, WIFI_AWARE, BLE_DISCOVERY
    fun isSupported(): Boolean
    fun getCapabilities(): TransportCapabilities
    fun discoverPeers(): Flow<List<DiscoveredPeer>>
    suspend fun connect(peer: DiscoveredPeer, config: ConnectionConfig): Result<LinkInfo>
    suspend fun disconnect()
    fun getConnectionState(): StateFlow<ConnectionState>
    fun getConnectionInfo(): LinkInfo?
}
```

---

## 5. OmniShare Transfer Protocol (OSTP v1)

### Frame Envelope (Length-Prefixed over TCP/TLS Stream)
Because TCP is an unframed byte stream, every OSTP frame uses explicit big-endian length prefixing:

| Offset | Size | Field | Description |
|---|---|---|---|
| `0` | 4B | `magic` | `0x4F535450` (`"OSTP"`) |
| `4` | 2B | `version` | Protocol version (`1`) |
| `6` | 1B | `frameType` | Enum `1..14` |
| `7` | 1B | `flags` | Bitfield (e.g., compressed, ack-requested) |
| `8` | 8B | `sequenceNumber` | Monotonic per-session sequence (replay protection) |
| `16` | 4B | `payloadLength` | Length `N` of body (`0 .. MAX_FRAME_BYTES`) |
| `20` | `N`B | `payload` | Frame-specific binary payload |

### Frame Types (`1..14`)
1. `SESSION_INIT` (`0x01`) — Protocol version, device capability flags, ephemeral session nonce.
2. `SESSION_ACCEPT` (`0x02`) — Accepted version, negotiated chunk size, compression support.
3. `FILE_METADATA` (`0x03`) — Transfer ID (UUID), sender/receiver IDs, filename, size (`int64`), MIME, chunk size, total chunks, compression, SHA-256.
4. `TRANSFER_START` (`0x04`) — Receiver consent confirmation + starting offset/resume confirmation.
5. `DATA_CHUNK` (`0x05`) — `transferId`, `chunkIndex` (`uint32`), `crc32` (`uint32`), `rawLength`, `payload`.
6. `CHUNK_ACK` (`0x06`) — Cumulative/selective acknowledged chunk indices.
7. `TRANSFER_STATUS` (`0x07`) — Periodic progress, bytes written, observed rate.
8. `MISSING_CHUNK_REQUEST` (`0x08`) — List/ranges of missing chunk indices for selective retransmission.
9. `TRANSFER_PAUSE` (`0x09`) — Graceful pause request.
10. `TRANSFER_RESUME` (`0x0A`) — Resume request with last known state.
11. `TRANSFER_COMPLETE` (`0x0B`) — Sender finished sending all scheduled chunks.
12. `INTEGRITY_RESULT` (`0x0C`) — Receiver SHA-256 & byte-count verification result (`OK` / `MISMATCH`).
13. `TRANSFER_CANCEL` (`0x0D`) — User/system cancellation with reason code.
14. `ERROR` (`0x0E`) — Structured error code + diagnostic message.

---

## 6. Formal 14-State Transfer State Machine

```mermaid
stateDiagram-v2
    [*] --> INITIALIZED
    INITIALIZED --> DISCOVERING
    INITIALIZED --> PAIRING
    DISCOVERING --> PAIRING
    PAIRING --> CONNECTING
    CONNECTING --> AUTHENTICATING
    AUTHENTICATING --> READY
    READY --> TRANSFERRING
    TRANSFERRING --> PAUSED
    PAUSED --> RESUMING
    TRANSFERRING --> INTERRUPTED : Socket drop / OS sleep
    INTERRUPTED --> RESUMING : Reconnected
    RESUMING --> TRANSFERRING
    TRANSFERRING --> VERIFYING : All chunks stored
    VERIFYING --> COMPLETED : SHA-256 & size match
    VERIFYING --> FAILED : Integrity mismatch
    CONNECTING --> FAILED
    AUTHENTICATING --> FAILED
    TRANSFERRING --> FAILED : Disk full / fatal IO
    INITIALIZED --> CANCELLED
    DISCOVERING --> CANCELLED
    PAIRING --> CANCELLED
    CONNECTING --> CANCELLED
    AUTHENTICATING --> CANCELLED
    READY --> CANCELLED
    TRANSFERRING --> CANCELLED
    PAUSED --> CANCELLED
    INTERRUPTED --> CANCELLED
```

All transitions are enforced through a single `TransferStateMachine` validator that rejects invalid jumps and persists state changes to Room.

---

## 7. Persistence Schema (Room / SQLite)

- **`transfers` table**: `transferId` (PK), `direction` (`SEND`/`RECEIVE`), `peerId`, `peerName`, `fileName`, `mimeType`, `fileSize`, `chunkSize`, `totalChunks`, `compression`, `expectedSha256`, `tempFilePath`, `outputUri`, `state`, `bytesTransferred`, `createdAt`, `updatedAt`, `completedAt`.
- **`received_chunks` table** (or compressed bitset + chunk index table): `(transferId, chunkIndex)` composite PK, `crc32`, `byteLength`, `verifiedAt`.
- **`paired_sessions` table**: `sessionId`, `peerCertPin`, `expiresAt`, `lastNonce`.

**Safety Guarantees:**
- Incoming files stream to `context.filesDir/transfers/<transferId>.part` using `RandomAccessFile` / `FileChannel` positional writes (supporting out-of-order chunk arrival without RAM buffering).
- Final file is written/moved to user-selected SAF destination only after `SHA-256` and exact `fileSize` match; existing files are never overwritten without explicit user approval.
