import { describe, it, expect } from 'vitest';
import {
  buildChunkPayload,
  parseChunkPayload,
  createMetadataPayload,
  parseMetadataPayload,
  HEADER_SIZE
} from '../lib/binaryProtocol.js';

describe('Binary Protocol Module', () => {
  const fileId = 0x87654321;
  const chunkIndex = 42;
  const totalChunks = 100;
  const chunkData = new Uint8Array([0x01, 0x02, 0x03, 0xDE, 0xAD, 0xBE, 0xEF]);

  it('correctly packs and unpacks chunk payload with binary header', () => {
    const payload = buildChunkPayload(fileId, chunkIndex, totalChunks, chunkData);
    expect(payload.length).toBe(HEADER_SIZE + chunkData.length);

    const parsed = parseChunkPayload(payload);
    expect(parsed.valid).toBe(true);
    expect(parsed.fileId).toBe(fileId);
    expect(parsed.chunkIndex).toBe(chunkIndex);
    expect(parsed.totalChunks).toBe(totalChunks);
    expect(parsed.chunkData).toEqual(chunkData);
  });

  it('detects payload shorter than header size', () => {
    const shortPayload = new Uint8Array(10);
    expect(() => parseChunkPayload(shortPayload)).toThrow(/Payload too short/);
  });

  it('detects CRC32 corruption in payload data', () => {
    const payload = buildChunkPayload(fileId, chunkIndex, totalChunks, chunkData);
    // Mutate one byte in data payload (offset 16+)
    payload[HEADER_SIZE] ^= 0xFF;

    expect(() => parseChunkPayload(payload)).toThrow(/CRC32 mismatch/);
  });

  it('encodes and parses metadata QR JSON correctly', () => {
    const metaJSON = createMetadataPayload({
      fileId: 12345,
      fileName: 'test.png',
      fileSize: 5000,
      compressedSize: 3000,
      totalChunks: 3,
      fileHash: 'abcdef123456',
      compression: 'gzip'
    });

    const parsed = parseMetadataPayload(metaJSON);
    expect(parsed).not.toBeNull();
    expect(parsed.fileId).toBe(12345);
    expect(parsed.fileName).toBe('test.png');
    expect(parsed.totalChunks).toBe(3);
    expect(parsed.fileHash).toBe('abcdef123456');
    expect(parsed.compression).toBe('gzip');
  });
});
