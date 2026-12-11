# OmniShare — Testing & Benchmarking Strategy

## Test Layers
1. **JVM Unit Tests (`app/src/test/`):**
   - `TransferStateMachineTest` (Phase 1)
   - OSTP binary framing, chunking, CRC-32, SHA-256, adaptive compression, and missing-chunk recovery (Phases 3–5)
2. **Android Instrumentation Tests (`app/src/androidTest/`):**
   - Room manifest persistence, SAF streaming, TLS handshake loopback, and recovery (Phases 4–5)
3. **Two-Device Hardware & Failure Tests (Phases 2–7):**
   - Real-device Wi-Fi Direct discovery, GO/GC role reversal, forced Wi-Fi toggle, process kill/resume, corrupt-frame rejection
4. **Measured Benchmarks (Phase 7):**
   - Distances: `5 m`, `15 m`, `30 m`, `50 m`, `75 m`, `100 m` (indoor & outdoor)
   - Bands: `2.4 GHz` vs `5 GHz`
   - File sizes: `100 MB`, `500 MB`, `1 GB`, `5 GB`, `10 GB`
   - Metrics: Median, min, and max goodput (separate from theoretical PHY link rate), setup latency, retransmissions, CPU, RAM, battery, and final SHA-256 match
