# OmniShare — Networking & OSTP Protocol Reference

## Transport Abstraction
All radio transports implement `com.omnishare.transport.api.RadioTransport`:
- `WifiDirectTransport` (Primary — Phases 2–7)
- `WifiAwareTransport` (Experimental — Phase 8, hardware-gated)

## Wi-Fi Direct Connection Lifecycle
1. Runtime permission check (`NEARBY_WIFI_DEVICES` on API 33+, `ACCESS_FINE_LOCATION` on API ≤32).
2. Peer discovery via `WifiP2pManager.discoverPeers()` (or out-of-band pairing QR).
3. Group formation (`WifiP2pManager.connect()` / `createGroup()`).
4. Group Owner (`GO`) starts the TLS listening socket on `192.168.49.1`; Group Client (`GC`) connects over the P2P interface (`Network.bindSocket` / local P2P `InetAddress`).
5. **Role Independence:** OSTP sender and receiver roles are negotiated inside the TLS session and do not depend on which phone became the Wi-Fi Direct Group Owner.

## OSTP Frame Format (v1)
- Length-prefixed binary framing over TCP/TLS (`magic=0x4F535450`, `version=1`, `frameType=1..14`, `flags`, `sequenceNumber`, `payloadLength`, `payload`).
- Default application chunk size: `256 KB` (to be benchmarked across `16 KB`, `64 KB`, `256 KB`, `512 KB`, `1 MB` in Phase 7).
