export class ScanRateEstimator {
  constructor(windowSize = 30) {
    this.scanTimestamps = [];
    this.WINDOW_SIZE = windowSize;
  }

  recordScan() {
    const now = Date.now();
    this.scanTimestamps.push(now);
    if (this.scanTimestamps.length > this.WINDOW_SIZE) {
      this.scanTimestamps.shift();
    }
  }

  get scansPerSecond() {
    if (this.scanTimestamps.length < 2) return null;
    const elapsedSeconds = (this.scanTimestamps[this.scanTimestamps.length - 1] - this.scanTimestamps[0]) / 1000;
    if (elapsedSeconds <= 0) return null;
    return (this.scanTimestamps.length - 1) / elapsedSeconds;
  }

  estimateRemainingSeconds(missingChunksCount) {
    const rate = this.scansPerSecond;
    if (!rate || rate === 0) return null;
    return missingChunksCount / rate;
  }

  formatRemainingTime(missingChunksCount) {
    const seconds = this.estimateRemainingSeconds(missingChunksCount);
    if (seconds === null) return 'Calculating...';
    return formatDuration(seconds);
  }
}

/**
 * Formats seconds into human readable duration string.
 */
export function formatDuration(seconds) {
  if (seconds < 5) return 'Just a few seconds';
  if (seconds < 60) return `${Math.round(seconds)}s`;
  if (seconds < 3600) {
    const m = Math.floor(seconds / 60);
    const s = Math.round(seconds % 60);
    return `${m}m ${s}s`;
  }
  const h = Math.floor(seconds / 3600);
  const m = Math.round((seconds % 3600) / 60);
  return `${h}h ${m}m`;
}

/**
 * Returns practical time estimate & color status (GREEN, YELLOW, ORANGE, RED) based on file size.
 * Uses 1200B binary chunking and assumes 1 QR/sec scan rate.
 * 
 * @param {number} fileSizeBytes 
 * @param {boolean} compressable 
 */
export function getPracticalCapabilityEstimate(fileSizeBytes, compressable = true) {
  // Assume ~70% compression for text/uncompressed files, or 0% for media/zip
  const estimatedSize = compressable ? Math.max(fileSizeBytes * 0.3, fileSizeBytes) : fileSizeBytes;
  const chunkCount = Math.ceil(estimatedSize / 1200);

  // At 1 scan/sec
  const estSeconds = chunkCount;

  let color = 'GREEN';
  let category = 'Fast (< 5 min)';
  let advice = 'Ideal size for instant visual optical transfer.';

  if (estSeconds > 300 && estSeconds <= 3600) {
    color = 'YELLOW';
    category = 'Moderate (5 - 60 min)';
    advice = 'Requires continuous sender screen display and scanner.';
  } else if (estSeconds > 3600 && estSeconds <= 14400) {
    color = 'ORANGE';
    category = 'Long (1 - 4 hours)';
    advice = 'Consider splitting the file into smaller archives.';
  } else if (estSeconds > 14400) {
    color = 'RED';
    category = 'Extreme (> 4 hours)';
    advice = 'Optical QR transfer may take extended time. Ensure devices remain powered.';
  }

  return {
    chunkCount,
    estDurationFormatted: formatDuration(estSeconds),
    color,
    category,
    advice
  };
}
