import { describe, it, expect } from 'vitest';
import { compressData } from '../lib/compression.js';
import { calculateSHA256 } from '../lib/hash.js';
import { splitIntoChunks } from '../lib/chunker.js';
import { buildChunkPayload, parseChunkPayload, createMetadataPayload, parseMetadataPayload } from '../lib/binaryProtocol.js';
import { saveTransferMetadata, saveChunk, getMissingChunkIndices, getStoredChunkCount } from '../lib/storage.js';
import { reconstructFile } from '../lib/reconstruction.js';

describe('End-to-End Synthetic Transfer Pipeline Test', () => {
  it('successfully executes complete encode -> transfer -> decode -> reconstruct flow', async () => {
    // 1. Create test file data (200 KB text file)
    const fileContent = 'QR-Indexed Offline File Transfer Pipeline Verification String with lots of varied data 123456789. '.repeat(4000);
    const originalBytes = new TextEncoder().encode(fileContent);
    const fileName = 'test_document.txt';

    // 2. Compress & Hash
    const { compressedData, isCompressed, originalSize, compressedSize } = compressData(originalBytes);
    const fileHash = await calculateSHA256(compressedData);
    const fileId = 987654321;

    // 3. Split into 1200 byte binary chunks
    const rawChunks = splitIntoChunks(compressedData, 1200);
    const totalChunks = rawChunks.length;
    expect(totalChunks).toBeGreaterThan(1);

    // 4. Sender generates Metadata QR JSON and Chunk Binary Payloads
    const metaJSON = createMetadataPayload({
      fileId,
      fileName,
      fileSize: originalSize,
      compressedSize,
      totalChunks,
      fileHash,
      compression: isCompressed ? 'gzip' : 'none'
    });

    const binaryPayloads = rawChunks.map((chunk, idx) =>
      buildChunkPayload(fileId, idx, totalChunks, chunk)
    );

    // 5. Receiver processes Metadata QR first
    const parsedMeta = parseMetadataPayload(metaJSON);
    expect(parsedMeta).not.toBeNull();
    await saveTransferMetadata(parsedMeta);

    // 6. Receiver scans binary chunk QRs out of order (simulating camera capture)
    const indices = Array.from({ length: totalChunks }, (_, i) => i);
    const shuffled = [...indices].reverse(); // reverse order scan simulation

    for (const idx of shuffled) {
      const scannedBytes = binaryPayloads[idx];
      const parsedChunk = parseChunkPayload(scannedBytes);
      expect(parsedChunk.valid).toBe(true);

      // Save to IndexedDB
      await saveChunk(parsedChunk.fileId, parsedChunk.chunkIndex, parsedChunk.chunkData);
    }

    // 7. Verify receiver database state
    const storedCount = await getStoredChunkCount(fileId);
    expect(storedCount).toBe(totalChunks);

    const missing = await getMissingChunkIndices(fileId, totalChunks);
    expect(missing.length).toBe(0);

    // 8. Reconstruct File & verify SHA-256 hash match
    const result = await reconstructFile(fileId);
    expect(result.verified).toBe(true);
    expect(result.fileName).toBe(fileName);

    const reconstructedText = new TextDecoder().decode(result.finalBytes);
    expect(reconstructedText).toBe(fileContent);
  });
});
