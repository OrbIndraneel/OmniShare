export const DISPLAY_MODES = {
  SEQUENTIAL: 'SEQUENTIAL',
  CATCH_UP: 'CATCH_UP',
  TARGETED: 'TARGETED'
};

/**
 * Determines current display mode based on progress percentage and missing chunks.
 * 
 * @param {number} totalChunks 
 * @param {number[]} missingIndices 
 * @returns {'SEQUENTIAL' | 'CATCH_UP' | 'TARGETED'}
 */
export function determineDisplayMode(totalChunks, missingIndices = []) {
  if (totalChunks <= 0) return DISPLAY_MODES.SEQUENTIAL;

  const missingCount = missingIndices.length;
  const receivedCount = totalChunks - missingCount;
  const progressRatio = receivedCount / totalChunks;

  if (progressRatio >= 0.99 || (missingCount > 0 && missingCount < 50)) {
    return DISPLAY_MODES.TARGETED;
  }

  if (progressRatio >= 0.80) {
    return DISPLAY_MODES.CATCH_UP;
  }

  return DISPLAY_MODES.SEQUENTIAL;
}

/**
 * Gets default frame display duration (in ms) for current mode.
 * 
 * @param {'SEQUENTIAL' | 'CATCH_UP' | 'TARGETED'} mode 
 * @param {number} baseSpeedMs - User-selected speed for sequential mode (default 10000)
 * @returns {number} Duration in milliseconds
 */
export function getModeFrameDuration(mode, baseSpeedMs = 10000) {
  switch (mode) {
    case DISPLAY_MODES.TARGETED:
      return 4000; // Fast cycling for final missing cleanup
    case DISPLAY_MODES.CATCH_UP:
      return 6000; // Accelerated missing chunk cycling
    case DISPLAY_MODES.SEQUENTIAL:
    default:
      return baseSpeedMs;
  }
}
