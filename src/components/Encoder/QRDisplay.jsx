import React from 'react';
import { DISPLAY_MODES } from '../../lib/displayModes.js';
import { RefreshCw, Play, Pause, AlertCircle } from 'lucide-react';

export default function QRDisplay({
  currentQRDataUrl,
  chunkIndex,
  totalChunks,
  isMetadata,
  mode,
  countdownSeconds,
  loopCount,
  generatedCount,
  isPaused,
  isBlankFrame
}) {
  return (
    <div className="flex flex-col items-center justify-center space-y-4">
      {/* Mode Badge & Status Header */}
      <div className="flex items-center justify-between w-full max-w-md px-2">
        <div className="flex items-center gap-2">
          <span
            className={`px-3 py-1 rounded-full text-xs font-bold uppercase tracking-wider ${
              isMetadata
                ? 'bg-amber-500/20 text-amber-400 border border-amber-500/30'
                : mode === DISPLAY_MODES.TARGETED
                ? 'bg-red-500/20 text-red-400 border border-red-500/30 animate-pulse'
                : mode === DISPLAY_MODES.CATCH_UP
                ? 'bg-amber-500/20 text-amber-400 border border-amber-500/30'
                : 'bg-sky-500/20 text-sky-400 border border-sky-500/30'
            }`}
          >
            {isMetadata ? 'METADATA QR (0 / ' + totalChunks + ')' : `MODE: ${mode}`}
          </span>
        </div>

        <div className="flex items-center gap-3 text-xs text-slate-400 font-mono">
          <span>Loop: <strong className="text-slate-200">{loopCount}</strong></span>
          <span>•</span>
          <span>Gen: <strong className="text-slate-200">{generatedCount} / {totalChunks}</strong></span>
        </div>
      </div>

      {/* QR Code Container Card (400x400 min) */}
      <div className="relative w-full max-w-md aspect-square bg-white rounded-3xl p-6 shadow-2xl shadow-sky-500/10 border-4 border-slate-800 flex flex-col items-center justify-center overflow-hidden">
        {isBlankFrame ? (
          // 200ms White Frame Blanking transition to prevent scan tearing
          <div className="w-full h-full bg-white flex items-center justify-center">
            <span className="text-xs text-slate-300 font-mono">Syncing frame...</span>
          </div>
        ) : currentQRDataUrl ? (
          <img
            src={currentQRDataUrl}
            alt="Transfer QR Code"
            className="w-full h-full object-contain image-rendering-pixelated"
          />
        ) : (
          <div className="flex flex-col items-center justify-center text-slate-400 p-8 text-center">
            <RefreshCw className="w-10 h-10 animate-spin text-sky-500 mb-3" />
            <p className="font-semibold text-slate-700 text-sm">Generating QR Buffer...</p>
          </div>
        )}

        {/* Large High-Contrast Index Counter Overlay (Visible from 1-2m distance) */}
        <div className="absolute bottom-3 left-1/2 -translate-x-1/2 bg-slate-950/90 text-white border border-slate-800 px-5 py-2 rounded-xl text-center shadow-lg backdrop-blur-md">
          {isMetadata ? (
            <span className="font-bold text-amber-400 text-base">SCAN METADATA FIRST</span>
          ) : (
            <div className="flex items-center gap-1.5 font-bold text-lg font-mono">
              <span className="text-sky-400">#{(chunkIndex + 1).toLocaleString()}</span>
              <span className="text-slate-500">/</span>
              <span className="text-slate-300">{totalChunks.toLocaleString()}</span>
            </div>
          )}
        </div>

        {/* Pause Overlay indicator */}
        {isPaused && (
          <div className="absolute inset-0 bg-slate-950/60 backdrop-blur-xs flex items-center justify-center">
            <div className="bg-slate-900 border border-slate-700 text-white px-4 py-2 rounded-xl font-bold flex items-center gap-2 shadow-2xl">
              <Pause className="w-5 h-5 text-amber-400" />
              <span>PAUSED</span>
            </div>
          </div>
        )}
      </div>

      {/* Countdown Timer */}
      <div className="flex items-center gap-2 text-sm text-slate-400">
        {isPaused ? (
          <span className="text-amber-400 font-medium">Display paused</span>
        ) : (
          <>
            <span>Next slide in:</span>
            <span className="font-mono font-bold text-sky-400 text-base">
              {countdownSeconds.toFixed(1)}s
            </span>
          </>
        )}
      </div>
    </div>
  );
}
