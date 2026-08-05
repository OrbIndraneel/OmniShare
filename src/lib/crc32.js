// Standard CRC32 implementation using polynomial 0xEDB88320
// Features a precomputed 256-entry lookup table for high performance

const crcTable = new Uint32Array(256);
for (let n = 0; n < 256; n++) {
  let c = n;
  for (let k = 0; k < 8; k++) {
    if (c & 1) {
      c = 0xEDB88320 ^ (c >>> 1);
    } else {
      c = c >>> 1;
    }
  }
  crcTable[n] = c >>> 0;
}

/**
 * Calculates standard CRC32 checksum for a Uint8Array.
 * @param {Uint8Array} data - Binary input buffer
 * @returns {number} Unsigned 32-bit integer
 */
export function calculateCRC32(data) {
  let crc = 0xFFFFFFFF;
  for (let i = 0; i < data.length; i++) {
    crc = crcTable[(crc ^ data[i]) & 0xFF] ^ (crc >>> 8);
  }
  return (crc ^ 0xFFFFFFFF) >>> 0;
}
