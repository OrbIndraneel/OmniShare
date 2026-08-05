import React, { useEffect } from 'react';
import confetti from 'canvas-confetti';
import { Download, CheckCircle, ShieldCheck, RefreshCw, FileText } from 'lucide-react';
import { downloadBlob } from '../../lib/reconstruction.js';

export default function DownloadPanel({
  reconstructResult,
  isReconstructing,
  reconstructError,
  onReset
}) {
  useEffect(() => {
    if (reconstructResult?.verified) {
      // Fire celebration confetti animation
      try {
        confetti({
          particleCount: 100,
          spread: 70,
          origin: { y: 0.6 }
        });
      } catch (err) {
        // ignore if canvas-confetti unavailable
      }
    }
  }, [reconstructResult]);

  if (isReconstructing) {
    return (
      <div className="bg-slate-900 border border-slate-800 rounded-3xl p-8 text-center space-y-4 shadow-2xl">
        <RefreshCw className="w-12 h-12 text-emerald-400 animate-spin mx-auto" />
        <h3 className="font-bold text-lg text-white">Reconstructing File Stream...</h3>
        <p className="text-xs text-slate-400 max-w-sm mx-auto">
          Assembling binary chunks from IndexedDB, verifying SHA-256 hash, and preparing downloadable Blob.
        </p>
      </div>
    );
  }

  if (reconstructError) {
    return (
      <div className="bg-red-950/40 border border-red-500/30 rounded-3xl p-6 text-center space-y-3 shadow-2xl">
        <h3 className="font-bold text-red-400 text-lg">Reconstruction Error</h3>
        <p className="text-sm text-slate-300">{reconstructError}</p>
        <button
          onClick={onReset}
          className="px-4 py-2 rounded-xl bg-slate-800 text-slate-200 hover:text-white font-semibold text-xs mt-2"
        >
          Reset & Retry Scan
        </button>
      </div>
    );
  }

  if (!reconstructResult) return null;

  const { blob, fileName, calculatedHash } = reconstructResult;

  return (
    <div className="bg-gradient-to-b from-slate-900 to-slate-950 border border-emerald-500/30 rounded-3xl p-8 space-y-6 shadow-2xl shadow-emerald-500/10 text-center">
      <div className="w-16 h-16 rounded-2xl bg-emerald-500/20 text-emerald-400 border border-emerald-500/30 flex items-center justify-center mx-auto shadow-lg shadow-emerald-500/20">
        <CheckCircle className="w-10 h-10" />
      </div>

      <div className="space-y-1">
        <h3 className="font-bold text-2xl text-white">Transfer Complete!</h3>
        <p className="text-sm text-emerald-400 flex items-center justify-center gap-1.5 font-medium">
          <ShieldCheck className="w-4 h-4" />
          <span>100% Chunks Verified & Reconstructed</span>
        </p>
      </div>

      {/* Hash Verification Card */}
      <div className="bg-slate-950/80 border border-slate-800 rounded-2xl p-4 space-y-2 max-w-md mx-auto text-left">
        <div className="flex items-center justify-between text-xs text-slate-400">
          <span className="flex items-center gap-1">
            <FileText className="w-3.5 h-3.5 text-sky-400" />
            File Name
          </span>
          <span className="font-bold text-slate-200">{fileName}</span>
        </div>

        <div className="flex items-center justify-between text-xs text-slate-400 pt-1 border-t border-slate-800/80">
          <span>SHA-256 Verified Hash</span>
          <span className="font-mono text-emerald-400 text-[11px] truncate max-w-[200px]" title={calculatedHash}>
            {calculatedHash}
          </span>
        </div>
      </div>

      {/* Download Button */}
      <div className="pt-2 max-w-md mx-auto space-y-3">
        <button
          onClick={() => downloadBlob(blob, fileName)}
          className="w-full py-4 rounded-2xl bg-gradient-to-r from-emerald-500 to-teal-600 text-white font-bold text-lg shadow-xl shadow-emerald-500/25 hover:from-emerald-400 hover:to-teal-500 transition-all flex items-center justify-center gap-2"
        >
          <Download className="w-6 h-6" />
          <span>DOWNLOAD FILE NOW</span>
        </button>

        <button
          onClick={onReset}
          className="text-xs text-slate-400 hover:text-white underline font-mono"
        >
          Clear transfer data and scan another file
        </button>
      </div>
    </div>
  );
}
