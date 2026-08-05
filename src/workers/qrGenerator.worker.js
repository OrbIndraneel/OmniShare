import QRCode from 'qrcode';
import { buildChunkPayload } from '../lib/binaryProtocol.js';
import { splitIntoChunks } from '../lib/chunker.js';

let chunks = [];
let fileId = 0;
let totalChunks = 0;
let currentIndex = 0;
let ecLevel = 'M';
let isPaused = false;
let bufferCount = 0;
const MAX_BUFFER = 8;

self.onmessage = async (event) => {
  const { type, payload } = event.data;

  switch (type) {
    case 'START': {
      const { fileData, fileId: id, chunkSize = 1200, ecLevel: level = 'M' } = payload;
      fileId = id;
      ecLevel = level;
      chunks = splitIntoChunks(fileData, chunkSize);
      totalChunks = chunks.length;
      currentIndex = 0;
      bufferCount = 0;
      isPaused = false;

      self.postMessage({
        type: 'METADATA',
        payload: { totalChunks, fileId }
      });

      generateNextBatch();
      break;
    }

    case 'BUFFER_SPACE': {
      if (bufferCount > 0) bufferCount--;
      generateNextBatch();
      break;
    }

    case 'JUMP_TO': {
      if (typeof payload?.chunkIndex === 'number' && payload.chunkIndex >= 0 && payload.chunkIndex < totalChunks) {
        currentIndex = payload.chunkIndex;
        bufferCount = 0;
        generateNextBatch();
      }
      break;
    }

    case 'PAUSE': {
      isPaused = true;
      break;
    }

    case 'RESUME': {
      isPaused = false;
      generateNextBatch();
      break;
    }
  }
};

async function generateNextBatch() {
  if (isPaused || currentIndex >= totalChunks || bufferCount >= MAX_BUFFER) {
    if (currentIndex >= totalChunks && bufferCount === 0) {
      self.postMessage({ type: 'GENERATION_COMPLETE' });
    }
    return;
  }

  const idx = currentIndex;
  const chunkData = chunks[idx];
  const payloadBytes = buildChunkPayload(fileId, idx, totalChunks, chunkData);

  try {
    // Force byte-mode encoding for raw binary Uint8Array
    const dataUrl = await QRCode.toDataURL([{ data: payloadBytes, mode: 'byte' }], {
      errorCorrectionLevel: ecLevel,
      margin: 4,
      width: 400
    });

    bufferCount++;
    currentIndex++;

    self.postMessage({
      type: 'QR_READY',
      payload: {
        index: idx,
        totalChunks,
        dataUrl,
        payloadBytes
      }
    });

    // Continue generating up to buffer limit asynchronously
    if (bufferCount < MAX_BUFFER && currentIndex < totalChunks) {
      setTimeout(generateNextBatch, 0);
    }
  } catch (err) {
    self.postMessage({
      type: 'ERROR',
      payload: { index: idx, message: err.message }
    });
  }
}
