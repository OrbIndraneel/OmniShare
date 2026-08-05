import React from 'react';
import { formatBytes } from './FileUpload.jsx';
import { File, Database, Hash, Layers } from 'lucide-react';

export default function MetaPanel({ metadata }) {
  if (!metadata) return null;

  return (
    <div className="bg-slate-900/90 border border-slate-800 rounded-2xl p-5 space-y-4">
      <h3 className="text-sm font-semibold text-slate-300 flex items-center gap-2">
        <File className="w-4 h-4 text-sky-400" />
        Encoded Payload Metadata
      </h3>

      <div className="grid grid-cols-2 md:grid-cols-4 gap-4 text-sm">
        <div className="bg-slate-950 p-3 rounded-xl border border-slate-800/80">
          <div className="text-xs text-slate-400 flex items-center gap-1">
            <File className="w-3.5 h-3.5 text-slate-400" />
            <span>Original Size</span>
          </div>
          <div className="font-bold text-slate-200 mt-1">
            {formatBytes(metadata.fileSize)}
          </div>
        </div>

        <div className="bg-slate-950 p-3 rounded-xl border border-slate-800/80">
          <div className="text-xs text-slate-400 flex items-center gap-1">
            <Database className="w-3.5 h-3.5 text-sky-400" />
            <span>Transfer Payload</span>
          </div>
          <div className="font-bold text-sky-400 mt-1">
            {formatBytes(metadata.compressedSize)}
            {metadata.compression === 'gzip' && (
              <span className="text-xs font-normal text-emerald-400 ml-1">
                ({metadata.ratio}% ↓)
              </span>
            )}
          </div>
        </div>

        <div className="bg-slate-950 p-3 rounded-xl border border-slate-800/80">
          <div className="text-xs text-slate-400 flex items-center gap-1">
            <Layers className="w-3.5 h-3.5 text-purple-400" />
            <span>Total Chunks</span>
          </div>
          <div className="font-bold text-purple-400 mt-1">
            {metadata.totalChunks?.toLocaleString()}
          </div>
        </div>

        <div className="bg-slate-950 p-3 rounded-xl border border-slate-800/80">
          <div className="text-xs text-slate-400 flex items-center gap-1">
            <Hash className="w-3.5 h-3.5 text-amber-400" />
            <span>SHA-256 Hash</span>
          </div>
          <div className="font-mono text-xs text-slate-300 mt-1 truncate" title={metadata.fileHash}>
            {metadata.fileHash ? `${metadata.fileHash.slice(0, 10)}...` : 'N/A'}
          </div>
        </div>
      </div>
    </div>
  );
}
