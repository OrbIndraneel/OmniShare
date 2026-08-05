import pako from 'pako';

/**
 * Compresses binary data using gzip/deflate via pako.
 * Automatically disables compression if the compressed output is larger than the original.
 * 
 * @param {Uint8Array|ArrayBuffer} inputData 
 * @param {boolean} forceToggle - Optional manual override
 * @returns {{ compressedData: Uint8Array, isCompressed: boolean, originalSize: number, compressedSize: number, ratio: number }}
 */
export function compressData(inputData, forceToggle = true) {
  const bytes = inputData instanceof Uint8Array ? inputData : new Uint8Array(inputData);
  const originalSize = bytes.length;

  if (!forceToggle) {
    return {
      compressedData: bytes,
      isCompressed: false,
      originalSize,
      compressedSize: originalSize,
      ratio: 0
    };
  }

  try {
    const compressed = pako.deflate(bytes);
    const compressedSize = compressed.length;

    // If compression yielded a larger file (e.g. video, zip, jpg), use original
    if (compressedSize >= originalSize) {
      return {
        compressedData: bytes,
        isCompressed: false,
        originalSize,
        compressedSize: originalSize,
        ratio: 0
      };
    }

    const ratio = Math.round((1 - compressedSize / originalSize) * 100);
    return {
      compressedData: compressed,
      isCompressed: true,
      originalSize,
      compressedSize,
      ratio
    };
  } catch (err) {
    console.warn('Compression failed, falling back to raw bytes:', err);
    return {
      compressedData: bytes,
      isCompressed: false,
      originalSize,
      compressedSize: originalSize,
      ratio: 0
    };
  }
}

/**
 * Decompresses gzip/deflate compressed Uint8Array back into raw Uint8Array.
 * 
 * @param {Uint8Array} compressedData 
 * @returns {Uint8Array} Decompressed raw bytes
 */
export function decompressData(compressedData) {
  try {
    return pako.inflate(compressedData);
  } catch (err) {
    throw new Error(`Decompression failed: ${err.message}`);
  }
}
