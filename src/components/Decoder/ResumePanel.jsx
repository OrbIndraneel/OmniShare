import React from 'react';
import { RotateCcw, Trash2, FileCheck, ArrowRight } from 'lucide-react';
import { formatBytes } from '../Encoder/FileUpload.jsx';

export default function ResumePanel({
  transfers = [],
  activeFileId,
  onResumeTransfer,
  onDeleteTransfer
}) {
  if (transfers.length === 0) return null;

  return (
    <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 space-y-4">
      <h3 className="text-xs font-semibold text-slate-300 flex items-center gap-2 uppercase tracking-wider">
        <RotateCcw className="w-4 h-4 text-sky-400" />
        Saved Transfers in Storage
      </h3>

      <div className="space-y-3">
        {transfers.map((t) => {
          const isActive = t.fileId === activeFileId;
          const isCompleted = t.completedAt !== null;
          const dateStr = new Date(t.createdAt).toLocaleDateString();

          return (
            <div
              key={t.fileId}
              className={`p-3.5 rounded-xl border flex items-center justify-between gap-3 transition-all ${
                isActive
                  ? 'bg-sky-500/10 border-sky-500/30'
                  : 'bg-slate-950/60 border-slate-800 hover:border-slate-700'
              }`}
            >
              <div className="flex items-center gap-3">
                <div className="w-9 h-9 rounded-lg bg-slate-800 flex items-center justify-center text-slate-300">
                  <FileCheck className="w-5 h-5 text-sky-400" />
                </div>
                <div>
                  <h4 className="font-semibold text-sm text-slate-200">{t.fileName}</h4>
                  <p className="text-xs text-slate-400">
                    {formatBytes(t.fileSize || t.compressedSize)} • {t.totalChunks} chunks • {dateStr}
                  </p>
                </div>
              </div>

              <div className="flex items-center gap-2">
                {!isActive && (
                  <button
                    onClick={() => onResumeTransfer(t)}
                    className="px-3 py-1.5 rounded-lg bg-sky-500/20 text-sky-400 hover:bg-sky-500/30 font-semibold text-xs border border-sky-500/30 transition-all flex items-center gap-1"
                  >
                    <span>Resume</span>
                    <ArrowRight className="w-3.5 h-3.5" />
                  </button>
                )}

                <button
                  onClick={() => onDeleteTransfer(t.fileId)}
                  className="p-1.5 rounded-lg text-slate-500 hover:text-red-400 hover:bg-red-500/10 transition-all"
                  title="Delete transfer"
                >
                  <Trash2 className="w-4 h-4" />
                </button>
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
}
