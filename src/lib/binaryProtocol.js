import { calculateCRC32 } from './crc32.js';

export const HEADER_SIZE = 16;
export const MAX_CHUNK_DATA_SIZE = 1200;

/**
 * Builds a 16-byte fixed binary header + data payload for a chunk QR code.
 * Byte 0 - 3:   file_id (uint32)
 * Byte 4 - 7:   chunk_index (uint32)
 * Byte 8 - 11:  total_chunks (uint32)
 * Byte 12 - 15: crc32 of chunkData (uint32)
 * Byte 16+:     raw binary file_data
 * 
 * @param {number} fileId - Random 32-bit unsigned identifier
 * @param {number} chunkIndex - Zero-based index of this chunk
 * @param {number} totalChunks - Total count of chunks in transfer
 * @param {Uint8Array} chunkData - Raw binary segment (up to 1200 bytes)
 * @returns {Uint8Array} Binary payload array ready for Byte-mode QR encoding
 */
export function buildChunkPayload(fileId, chunkIndex, totalChunks, chunkData) {
  const payload = new Uint8Array(HEADER_SIZE + chunkData.length);
  const view = new DataView(payload.buffer, payload.byteOffset, payload.byteLength);

  const crc = calculateCRC32(chunkData);

  view.setUint32(0, fileId >>> 0, false);      // Big-endian
  view.setUint32(4, chunkIndex >>> 0, false);
  view.setUint32(8, totalChunks >>> 0, false);
  view.setUint32(12, crc >>> 0, false);

  payload.set(chunkData, HEADER_SIZE);

  return payload;
}

/**
 * Parses raw Uint8Array from QR scanner and verifies header & CRC32 integrity.
 * 
 * @param {Uint8Array} rawBytes - Raw byte array returned by QR scanner
 * @returns {{ fileId: number, chunkIndex: number, totalChunks: number, chunkData: Uint8Array, valid: boolean }}
 */
export function parseChunkPayload(rawBytes) {
  if (!(rawBytes instanceof Uint8Array)) {
    rawBytes = new Uint8Array(rawBytes);
  }

  if (rawBytes.length < HEADER_SIZE) {
    throw new Error(`Payload too short: ${rawBytes.length} bytes (minimum ${HEADER_SIZE} bytes required)`);
  }

  const view = new DataView(rawBytes.buffer, rawBytes.byteOffset, rawBytes.byteLength);

  const fileId = view.getUint32(0, false);
  const chunkIndex = view.getUint32(4, false);
  const totalChunks = view.getUint32(8, false);
  const storedCRC = view.getUint32(12, false);

  const chunkData = rawBytes.slice(HEADER_SIZE);
  const calculatedCRC = calculateCRC32(chunkData);

  if (calculatedCRC !== storedCRC) {
    throw new Error(
      `CRC32 mismatch on chunk #${chunkIndex}: expected 0x${storedCRC.toString(16).padStart(8, '0')}, got 0x${calculatedCRC.toString(16).padStart(8, '0')}`
    );
  }

  return {
    fileId,
    chunkIndex,
    totalChunks,
    chunkData,
    valid: true
  };
}

/**
 * Creates JSON string metadata payload for the initial Metadata QR code.
 */
export function createMetadataPayload({
  fileId,
  fileName,
  fileSize,
  compressedSize,
  totalChunks,
  fileHash,
  compression = 'gzip',
  chunkSize = MAX_CHUNK_DATA_SIZE
}) {
  return JSON.stringify({
    type: 'metadata',
    file_id: fileId >>> 0,
    file_name: fileName,
    file_size: fileSize,
    compressed_size: compressedSize,
    total_chunks: totalChunks,
    file_hash: fileHash,
    compression,
    chunk_size: chunkSize,
    version: 2,
    created_at: Date.now()
  });
}

/**
 * Attempts to parse a raw string or Uint8Array as metadata JSON.
 * @param {string|Uint8Array} data
 * @returns {object|null} Metadata object if valid metadata, else null
 */
export function parseMetadataPayload(data) {
  try {
    let str = '';
    if (data instanceof Uint8Array || Array.isArray(data)) {
      const decoder = new TextDecoder('utf-8');
      str = decoder.decode(new Uint8Array(data));
    } else if (typeof data === 'string') {
      str = data;
    } else {
      return null;
    }

    const json = JSON.parse(str);
    if (json && json.type === 'metadata' && typeof json.file_id === 'number') {
      return {
        type: json.type,
        fileId: json.file_id,
        fileName: json.file_name,
        fileSize: json.file_size,
        compressedSize: json.compressed_size,
        totalChunks: json.total_chunks,
        fileHash: json.file_hash,
        compression: json.compression,
        chunkSize: json.chunk_size,
        version: json.version || 2,
        createdAt: json.created_at || Date.now()
      };
    }
  } catch (err) {
    // Not valid metadata JSON
  }
  return null;
}
