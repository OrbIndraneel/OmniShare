import { describe, it, expect } from 'vitest';
import { compressData, decompressData } from '../lib/compression.js';

describe('Compression Module (Pako Gzip)', () => {
  it('compresses repetitive text and decompresses back byte-identically', () => {
    const text = 'QR-Indexed Offline File Transfer System '.repeat(100);
    const textBytes = new TextEncoder().encode(text);

    const { compressedData, isCompressed, ratio } = compressData(textBytes);
    expect(isCompressed).toBe(true);
    expect(ratio).toBeGreaterThan(50);

    const decompressed = decompressData(compressedData);
    const restoredText = new TextDecoder().decode(decompressed);

    expect(restoredText).toBe(text);
  });

  it('automatically disables compression if output would be larger than input', () => {
    // Generate pseudo-random uncompressible bytes
    const randomBytes = new Uint8Array(500);
    for (let i = 0; i < randomBytes.length; i++) {
      randomBytes[i] = Math.floor(Math.random() * 256);
    }

    const result = compressData(randomBytes);
    expect(result.isCompressed).toBe(false);
    expect(result.compressedData).toEqual(randomBytes);
  });
});
