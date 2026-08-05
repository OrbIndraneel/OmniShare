import React, { useState } from 'react';
import { Play, Pause, RotateCcw, ArrowRight } from 'lucide-react';

export default function ControlsPanel({
  isPaused,
  onTogglePause,
  onReset,
  onJumpToChunk,
  totalChunks,
  speedSeconds,
  setSpeedSeconds
}) {
  const [jumpInput, setJumpInput] = useState('');

  const handleJumpSubmit = (e) => {
    e.preventDefault();
    const chunkNum = parseInt(jumpInput, 10);
    if (!isNaN(chunkNum) && chunkNum >= 1 && chunkNum <= totalChunks) {
      onJumpToChunk(chunkNum - 1);
      setJumpInput('');
    }
  };

  return (
    <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 space-y-4 max-w-xl mx-auto">
      <div className="flex flex-wrap items-center justify-between gap-4">
        {/* Play/Pause & Reset */}
        <div className="flex items-center gap-3">
          <button
            onClick={onTogglePause}
            className={`px-5 py-2.5 rounded-xl font-semibold text-sm flex items-center gap-2 transition-all ${
              isPaused
                ? 'bg-emerald-500 text-white shadow-lg shadow-emerald-500/20 hover:bg-emerald-400'
                : 'bg-amber-500 text-white shadow-lg shadow-amber-500/20 hover:bg-amber-400'
            }`}
          >
            {isPaused ? <Play className="w-4 h-4" /> : <Pause className="w-4 h-4" />}
            <span>{isPaused ? 'Resume' : 'Pause'}</span>
          </button>

          <button
            onClick={onReset}
            className="px-4 py-2.5 rounded-xl bg-slate-800 border border-slate-700 text-slate-300 hover:text-white font-semibold text-sm flex items-center gap-2 transition-all"
          >
            <RotateCcw className="w-4 h-4" />
            <span>Reset</span>
          </button>
        </div>

        {/* Jump to Chunk Form */}
        <form onSubmit={handleJumpSubmit} className="flex items-center gap-2">
          <input
            type="number"
            min="1"
            max={totalChunks}
            placeholder={`Jump to # (1-${totalChunks})`}
            value={jumpInput}
            onChange={(e) => setJumpInput(e.target.value)}
            className="bg-slate-950 border border-slate-700 rounded-xl px-3 py-2 text-sm text-slate-200 w-44 focus:outline-none focus:border-sky-500 font-mono"
          />
          <button
            type="submit"
            className="px-3 py-2 rounded-xl bg-sky-500 text-white hover:bg-sky-400 transition-all font-semibold text-sm flex items-center gap-1"
          >
            <span>Go</span>
            <ArrowRight className="w-4 h-4" />
          </button>
        </form>
      </div>

      {/* Speed slider in controls */}
      <div className="pt-2 border-t border-slate-800/80 flex items-center justify-between gap-4">
        <span className="text-xs text-slate-400 font-medium">Loop Interval Speed:</span>
        <div className="flex items-center gap-3 flex-1 max-w-xs">
          <input
            type="range"
            min="3"
            max="15"
            step="1"
            value={speedSeconds}
            onChange={(e) => setSpeedSeconds(parseInt(e.target.value))}
            className="w-full accent-sky-500 cursor-pointer"
          />
          <span className="text-xs font-mono font-bold text-sky-400 w-10">
            {speedSeconds}s
          </span>
        </div>
      </div>
    </div>
  );
}
