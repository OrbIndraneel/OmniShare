import React, { useRef } from 'react';
import { Upload, FileText, Settings, Zap, AlertTriangle } from 'lucide-react';
import { getPracticalCapabilityEstimate } from '../../lib/estimator.js';

export function formatBytes(bytes) {
  if (bytes === 0) return '0 Bytes';
  const k = 1024;
  const sizes = ['Bytes', 'KB', 'MB', 'GB'];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  return parseFloat((bytes / Math.pow(k, i)).toFixed(2)) + ' ' + sizes[i];
}

export default function FileUpload({
  file,
  onFileSelect,
  compressEnabled,
  setCompressEnabled,
  speedSeconds,
  setSpeedSeconds,
  ecLevel,
  setEcLevel,
  onStartEncoding,
  isEncoding
}) {
  const fileInputRef = useRef(null);

  const handleDragOver = (e) => {
    e.preventDefault();
    e.stopPropagation();
  };

  const handleDrop = (e) => {
    e.preventDefault();
    e.stopPropagation();
    if (e.dataTransfer.files && e.dataTransfer.files[0]) {
      onFileSelect(e.dataTransfer.files[0]);
    }
  };

  const estimate = file ? getPracticalCapabilityEstimate(file.size, compressEnabled) : null;

  return (
    <div className="space-y-6">
      {/* File Drop Zone */}
      <div
        onDragOver={handleDragOver}
        onDrop={handleDrop}
        onClick={() => fileInputRef.current?.click()}
        className={`border-2 border-dashed rounded-2xl p-8 text-center cursor-pointer transition-all ${
          file
            ? 'border-sky-500/50 bg-sky-500/5 hover:bg-sky-500/10'
            : 'border-slate-700 bg-slate-900/50 hover:border-sky-400 hover:bg-slate-800/50'
        }`}
      >
        <input
          ref={fileInputRef}
          type="file"
          className="hidden"
          onChange={(e) => e.target.files?.[0] && onFileSelect(e.target.files[0])}
        />

        <div className="flex flex-col items-center gap-3">
          <div className="w-14 h-14 rounded-2xl bg-sky-500/10 text-sky-400 border border-sky-500/20 flex items-center justify-center">
            {file ? <FileText className="w-8 h-8" /> : <Upload className="w-8 h-8" />}
          </div>

          {file ? (
            <div>
              <p className="font-semibold text-lg text-white">{file.name}</p>
              <p className="text-sm text-slate-400 mt-1">
                {formatBytes(file.size)} • {file.type || 'Binary File'}
              </p>
              <span className="inline-block text-xs text-sky-400 bg-sky-500/10 px-3 py-1 rounded-full border border-sky-500/20 mt-3 font-mono">
                Click or drop another file to replace
              </span>
            </div>
          ) : (
            <div>
              <p className="font-semibold text-base text-slate-200">
                Drop file here or click to browse
              </p>
              <p className="text-xs text-slate-400 mt-1">
                Supports all file types (images, videos, PDFs, zip, docs) up to 500MB
              </p>
            </div>
          )}
        </div>
      </div>

      {/* Practical Capability Speed Estimate Panel */}
      {file && estimate && (
        <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 space-y-3">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold uppercase tracking-wider text-slate-400 flex items-center gap-2">
              <Zap className="w-4 h-4 text-amber-400" />
              Transfer Estimate & Speed Advisory
            </span>
            <span
              className={`text-xs px-2.5 py-1 rounded-md font-bold ${
                estimate.color === 'GREEN'
                  ? 'bg-emerald-500/20 text-emerald-400 border border-emerald-500/30'
                  : estimate.color === 'YELLOW'
                  ? 'bg-amber-500/20 text-amber-400 border border-amber-500/30'
                  : estimate.color === 'ORANGE'
                  ? 'bg-orange-500/20 text-orange-400 border border-orange-500/30'
                  : 'bg-red-500/20 text-red-400 border border-red-500/30'
              }`}
            >
              {estimate.category}
            </span>
          </div>

          <div className="grid grid-cols-2 gap-4 text-sm pt-1">
            <div className="bg-slate-950/60 p-3 rounded-xl border border-slate-800">
              <div className="text-xs text-slate-500">Estimated Chunks</div>
              <div className="text-base font-bold text-slate-200 mt-0.5">
                ~{estimate.chunkCount.toLocaleString()} chunks
              </div>
            </div>

            <div className="bg-slate-950/60 p-3 rounded-xl border border-slate-800">
              <div className="text-xs text-slate-500">Est. Scan Duration</div>
              <div className="text-base font-bold text-sky-400 mt-0.5">
                {estimate.estDurationFormatted}
              </div>
            </div>
          </div>

          <p className="text-xs text-slate-400 flex items-center gap-1.5 pt-1">
            <AlertTriangle className="w-3.5 h-3.5 text-amber-400 flex-shrink-0" />
            <span>{estimate.advice}</span>
          </p>
        </div>
      )}

      {/* Settings Block */}
      <div className="bg-slate-900 border border-slate-800 rounded-2xl p-5 space-y-4">
        <h3 className="text-sm font-semibold text-slate-300 flex items-center gap-2">
          <Settings className="w-4 h-4 text-sky-400" />
          Transfer Settings
        </h3>

        <div className="grid grid-cols-1 md:grid-cols-3 gap-4 pt-1">
          {/* Compression Checkbox */}
          <label className="flex items-center gap-3 p-3 rounded-xl bg-slate-950/60 border border-slate-800 cursor-pointer hover:border-slate-700 transition-all">
            <input
              type="checkbox"
              checked={compressEnabled}
              onChange={(e) => setCompressEnabled(e.target.checked)}
              className="w-4 h-4 accent-sky-500 rounded cursor-pointer"
            />
            <div>
              <span className="text-sm font-medium text-slate-200">Compress (Gzip)</span>
              <p className="text-xs text-slate-500">Reduce payload size</p>
            </div>
          </label>

          {/* Speed Slider */}
          <div className="p-3 rounded-xl bg-slate-950/60 border border-slate-800 space-y-1">
            <div className="flex justify-between text-xs text-slate-300">
              <span>Display Speed</span>
              <span className="font-mono text-sky-400">{speedSeconds}s / QR</span>
            </div>
            <input
              type="range"
              min="3"
              max="15"
              step="1"
              value={speedSeconds}
              onChange={(e) => setSpeedSeconds(parseInt(e.target.value))}
              className="w-full accent-sky-500 cursor-pointer"
            />
          </div>

          {/* Error Correction Dropdown */}
          <div className="p-3 rounded-xl bg-slate-950/60 border border-slate-800 space-y-1">
            <label className="text-xs text-slate-400 block">QR Error Correction</label>
            <select
              value={ecLevel}
              onChange={(e) => setEcLevel(e.target.value)}
              className="w-full bg-slate-900 border border-slate-700 rounded-lg text-sm text-slate-200 px-2 py-1 focus:outline-none focus:border-sky-500"
            >
              <option value="M">Level M (15% Error Recovery - Recommended)</option>
              <option value="L">Level L (7% Error Recovery)</option>
              <option value="Q">Level Q (25% Error Recovery)</option>
              <option value="H">Level H (30% Error Recovery)</option>
            </select>
          </div>
        </div>
      </div>

      {/* Start Button */}
      {file && !isEncoding && (
        <button
          onClick={onStartEncoding}
          className="w-full py-4 rounded-xl bg-gradient-to-r from-sky-500 to-blue-600 text-white font-bold text-lg shadow-xl shadow-sky-500/25 hover:from-sky-400 hover:to-blue-500 transition-all flex items-center justify-center gap-2"
        >
          <Zap className="w-5 h-5 fill-white" />
          <span>START ENCODING FILE</span>
        </button>
      )}
    </div>
  );
}
