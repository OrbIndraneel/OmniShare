import { describe, it, expect } from 'vitest';
import { calculateCRC32 } from '../lib/crc32.js';

describe('CRC32 checksum generator', () => {
  it('correctly matches standard test vector "123456789"', () => {
    const encoder = new TextEncoder();
    const data = encoder.encode('123456789');
    const crc = calculateCRC32(data);
    // Standard CRC32 for "123456789" is 0xCBF43926 (3421780262)
    expect(crc).toBe(0xCBF43926 >>> 0);
  });

  it('handles empty buffer', () => {
    const data = new Uint8Array(0);
    const crc = calculateCRC32(data);
    expect(crc).toBe(0);
  });

  it('produces deterministic output for binary chunks', () => {
    const data1 = new Uint8Array([0x00, 0xFF, 0x42, 0x13, 0x37]);
    const data2 = new Uint8Array([0x00, 0xFF, 0x42, 0x13, 0x37]);
    expect(calculateCRC32(data1)).toBe(calculateCRC32(data2));
  });
});
