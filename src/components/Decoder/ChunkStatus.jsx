import React, { useState } from 'react';
import { ListFilter, Eye, X } from 'lucide-react';

export default function ChunkStatus({ missingIndices = [], totalChunks }) {
  const [showAllModal, setShowAllModal] = useState(false);

  if (missingIndices.length === 0) {
    return null;
  }

  // First 5 and Last 5 missing chunk indices preview
  let previewIndices = [];
  if (missingIndices.length <= 10) {
    previewIndices = missingIndices;
  } else {
    const first5 = missingIndices.slice(0, 5);
    const last5 = missingIndices.slice(-5);
    previewIndices = [...first5, '...', ...last5];
  }

  return (
    <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 space-y-3">
      <div className="flex items-center justify-between">
        <span className="text-xs font-semibold text-slate-300 flex items-center gap-2 uppercase tracking-wider">
          <ListFilter className="w-4 h-4 text-amber-400" />
          Missing Chunks ({missingIndices.length})
        </span>

        {missingIndices.length > 10 && (
          <button
            onClick={() => setShowAllModal(true)}
            className="text-xs text-sky-400 hover:text-sky-300 font-medium flex items-center gap-1"
          >
            <Eye className="w-3.5 h-3.5" />
            <span>Show all</span>
          </button>
        )}
      </div>

      <div className="flex flex-wrap gap-1.5 pt-1">
        {previewIndices.map((idx, key) => (
          <span
            key={key}
            className={`px-2.5 py-1 rounded-md text-xs font-mono font-semibold ${
              idx === '...'
                ? 'bg-transparent text-slate-500'
                : 'bg-amber-500/10 text-amber-400 border border-amber-500/20'
            }`}
          >
            {typeof idx === 'number' ? `#${idx + 1}` : idx}
          </span>
        ))}
      </div>

      {/* Modal for All Missing Chunks */}
      {showAllModal && (
        <div className="fixed inset-0 z-50 bg-slate-950/80 backdrop-blur-md flex items-center justify-center p-4">
          <div className="bg-slate-900 border border-slate-800 rounded-3xl p-6 max-w-lg w-full max-h-[80vh] flex flex-col space-y-4 shadow-2xl">
            <div className="flex items-center justify-between border-b border-slate-800 pb-3">
              <h3 className="font-bold text-white text-base">
                All Missing Chunks ({missingIndices.length})
              </h3>
              <button
                onClick={() => setShowAllModal(false)}
                className="p-1 rounded-lg text-slate-400 hover:text-white"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="overflow-y-auto flex-1 p-2 grid grid-cols-4 sm:grid-cols-6 gap-2">
              {missingIndices.map((idx) => (
                <div
                  key={idx}
                  className="bg-amber-500/10 border border-amber-500/20 text-amber-400 text-xs font-mono font-bold px-2 py-1.5 rounded-lg text-center"
                >
                  #{idx + 1}
                </div>
              ))}
            </div>

            <button
              onClick={() => setShowAllModal(false)}
              className="w-full py-2.5 rounded-xl bg-slate-800 text-slate-200 font-semibold text-sm hover:bg-slate-700 transition-all"
            >
              Close
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
