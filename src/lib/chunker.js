/**
 * Splits binary file data into chunks of a given maximum size.
 * 
 * @param {Uint8Array|ArrayBuffer} fileData - The raw binary file buffer
 * @param {number} chunkSize - Maximum size per chunk in bytes (default: 1200)
 * @returns {Uint8Array[]} Array of Uint8Array chunks
 */
export function splitIntoChunks(fileData, chunkSize = 1200) {
  if (fileData instanceof ArrayBuffer) {
    fileData = new Uint8Array(fileData);
  }

  if (!(fileData instanceof Uint8Array)) {
    throw new Error('fileData must be a Uint8Array or ArrayBuffer');
  }

  const chunks = [];
  let offset = 0;

  while (offset < fileData.length) {
    const end = Math.min(offset + chunkSize, fileData.length);
    // Use slice to copy chunk data cleanly for memory safety
    chunks.push(fileData.slice(offset, end));
    offset = end;
  }

  return chunks;
}
