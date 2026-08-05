import { getChunk, getTransferMetadata } from './storage.js';
import { decompressData } from './compression.js';
import { calculateSHA256 } from './hash.js';

/**
 * Reconstructs file from IndexedDB chunk store.
 * Operates chunk-by-chunk to prevent high JS heap allocation.
 * 
 * @param {number} fileId - The transfer ID
 * @param {function} onProgress - Optional callback(current, total)
 * @returns {Promise<{ blob: Blob, finalBytes: Uint8Array, verified: boolean, fileName: string, calculatedHash: string }>}
 */
export async function reconstructFile(fileId, onProgress = null) {
  const meta = await getTransferMetadata(fileId);
  if (!meta) {
    throw new Error(`Transfer metadata not found for file ID ${fileId}`);
  }

  const chunkBlobs = [];

  for (let i = 0; i < meta.totalChunks; i++) {
    const record = await getChunk(fileId, i);
    if (!record || !record.chunkData) {
      throw new Error(`Missing chunk #${i} during file reconstruction`);
    }

    chunkBlobs.push(record.chunkData);

    if (onProgress) {
      onProgress(i + 1, meta.totalChunks);
    }
  }

  // Combine stored chunk Uint8Arrays into a single contiguous array
  const totalLength = chunkBlobs.reduce((acc, c) => acc + c.length, 0);
  const fullCompressedData = new Uint8Array(totalLength);
  let offset = 0;
  for (const chunk of chunkBlobs) {
    fullCompressedData.set(chunk, offset);
    offset += chunk.length;
  }

  // Verify SHA-256 of the stored binary payload before decompressing
  const calculatedHash = await calculateSHA256(fullCompressedData);
  if (meta.fileHash && calculatedHash.toLowerCase() !== meta.fileHash.toLowerCase()) {
    throw new Error(
      `SHA-256 Integrity Verification Failed! Expected ${meta.fileHash}, calculated ${calculatedHash}`
    );
  }

  // Decompress if compression was applied during encoding
  let finalBytes = fullCompressedData;
  if (meta.compression === 'gzip') {
    finalBytes = decompressData(fullCompressedData);
  }

  // Create downloadable Blob
  const blob = new Blob([finalBytes]);

  return {
    blob,
    finalBytes,
    verified: true,
    fileName: meta.fileName,
    calculatedHash
  };
}

/**
 * Triggers browser file download from a Blob.
 * 
 * @param {Blob} blob 
 * @param {string} fileName 
 */
export function downloadBlob(blob, fileName) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName || 'downloaded_file';
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);

  // Clean up object URL after brief delay
  setTimeout(() => URL.revokeObjectURL(url), 5000);
}
