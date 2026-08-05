import React from 'react';
import { formatBytes } from '../Encoder/FileUpload.jsx';
import { Database, Clock, Layers, CopyX, AlertOctagon } from 'lucide-react';

export default function ProgressPanel({
  meta,
  storedCount,
  duplicateCount,
  failedCRCCount,
  etaFormatted,
  scansPerSec
}) {
  if (!meta) {
    return (
      <div className="bg-slate-900/80 border border-slate-800 rounded-2xl p-6 text-center space-y-2">
        <Layers className="w-8 h-8 text-sky-400 mx-auto animate-pulse" />
        <h3 className="font-semibold text-slate-200 text-base">Waiting for Transfer...</h3>
        <p className="text-xs text-slate-400 max-w-md mx-auto">
          Point camera at the sender screen. Scan the initial <strong>METADATA QR</strong> or any chunk QR to start ingestion.
        </p>
      </div>
    );
  }

  const total = meta.totalChunks || 1;
  const progressPercent = Math.min(100, Math.round((storedCount / total) * 100));

  return (
    <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 space-y-4">
      {/* File Header */}
      <div className="flex items-center justify-between">
        <div>
          <h3 className="font-bold text-base text-white">{meta.fileName}</h3>
          <p className="text-xs text-slate-400 mt-0.5">
            {formatBytes(meta.compressedSize || meta.fileSize)} • ID: #{meta.fileId}
          </p>
        </div>
        <span className="text-xs font-mono font-bold px-3 py-1 rounded-full bg-emerald-500/10 text-emerald-400 border border-emerald-500/20">
          {progressPercent}% COMPLETE
        </span>
      </div>

      {/* Progress Bar */}
      <div className="space-y-1.5">
        <div className="w-full bg-slate-950 rounded-full h-3 overflow-hidden p-0.5 border border-slate-800">
          <div
            className="bg-gradient-to-r from-sky-500 to-emerald-400 h-full rounded-full transition-all duration-300 shadow-md shadow-emerald-500/20"
            style={{ width: `${progressPercent}%` }}
          />
        </div>
        <div className="flex justify-between text-xs text-slate-400 font-mono">
          <span>{storedCount.toLocaleString()} / {total.toLocaleString()} chunks</span>
          <span>{total - storedCount} remaining</span>
        </div>
      </div>

      {/* Stats Grid */}
      <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 text-xs pt-1">
        <div className="bg-slate-950 p-2.5 rounded-xl border border-slate-800">
          <span className="text-slate-500 flex items-center gap-1">
            <Clock className="w-3.5 h-3.5 text-sky-400" />
            Est. Remaining
          </span>
          <span className="font-bold font-mono text-slate-200 mt-1 block">
            {etaFormatted}
          </span>
        </div>

        <div className="bg-slate-950 p-2.5 rounded-xl border border-slate-800">
          <span className="text-slate-500 flex items-center gap-1">
            <Database className="w-3.5 h-3.5 text-emerald-400" />
            Scan Speed
          </span>
          <span className="font-bold font-mono text-emerald-400 mt-1 block">
            {scansPerSec ? `${scansPerSec.toFixed(1)} scan/s` : 'Calculating'}
          </span>
        </div>

        <div className="bg-slate-950 p-2.5 rounded-xl border border-slate-800">
          <span className="text-slate-500 flex items-center gap-1">
            <CopyX className="w-3.5 h-3.5 text-slate-400" />
            Duplicates Skipped
          </span>
          <span className="font-bold font-mono text-slate-300 mt-1 block">
            {duplicateCount}
          </span>
        </div>

        <div className="bg-slate-950 p-2.5 rounded-xl border border-slate-800">
          <span className="text-slate-500 flex items-center gap-1">
            <AlertOctagon className="w-3.5 h-3.5 text-amber-400" />
            Failed CRC32
          </span>
          <span className="font-bold font-mono text-amber-400 mt-1 block">
            {failedCRCCount}
          </span>
        </div>
      </div>
    </div>
  );
}
