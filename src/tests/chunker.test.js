import { describe, it, expect } from 'vitest';
import { splitIntoChunks } from '../lib/chunker.js';

describe('File Splitter (Chunker)', () => {
  it('splits binary buffer into precise 1200 byte chunks', () => {
    const data = new Uint8Array(2500); // 1200 + 1200 + 100
    for (let i = 0; i < data.length; i++) {
      data[i] = i % 256;
    }

    const chunks = splitIntoChunks(data, 1200);
    expect(chunks.length).toBe(3);
    expect(chunks[0].length).toBe(1200);
    expect(chunks[1].length).toBe(1200);
    expect(chunks[2].length).toBe(100);

    // Concatenate back
    const reassembled = new Uint8Array(2500);
    reassembled.set(chunks[0], 0);
    reassembled.set(chunks[1], 1200);
    reassembled.set(chunks[2], 2400);

    expect(reassembled).toEqual(data);
  });
});
