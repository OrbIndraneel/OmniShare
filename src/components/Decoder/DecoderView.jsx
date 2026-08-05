import React, { useState, useEffect, useRef } from 'react';
import CameraScanner from './CameraScanner.jsx';
import ProgressPanel from './ProgressPanel.jsx';
import ChunkStatus from './ChunkStatus.jsx';
import ResumePanel from './ResumePanel.jsx';
import DownloadPanel from './DownloadPanel.jsx';
import {
  saveTransferMetadata,
  saveChunk,
  getStoredChunkCount,
  getMissingChunkIndices,
  deleteTransfer,
  getTransferMetadata
} from '../../lib/storage.js';
import { reconstructFile } from '../../lib/reconstruction.js';
import { ScanRateEstimator } from '../../lib/estimator.js';
import { useTransfer } from '../../context/TransferContext.jsx';
import { Play, Pause, RefreshCcw } from 'lucide-react';

export default function DecoderView() {
  const { savedTransfers, refreshSavedTransfers } = useTransfer();

  const [activeMeta, setActiveMeta] = useState(null);
  const [storedCount, setStoredCount] = useState(0);
  const [missingIndices, setMissingIndices] = useState([]);
  const [duplicateCount, setDuplicateCount] = useState(0);
  const [failedCRCCount, setFailedCRCCount] = useState(0);
  const [isScanning, setIsScanning] = useState(true);

  // Time estimator
  const estimatorRef = useRef(new ScanRateEstimator(30));
  const [etaFormatted, setEtaFormatted] = useState('Calculating...');
  const [scansPerSec, setScansPerSec] = useState(null);

  // Reconstruction state
  const [isReconstructing, setIsReconstructing] = useState(false);
  const [reconstructResult, setReconstructResult] = useState(null);
  const [reconstructError, setReconstructError] = useState(null);

  // Refresh missing indices & progress
  const refreshProgress = async (meta) => {
    if (!meta) return;
    try {
      const count = await getStoredChunkCount(meta.fileId);
      setStoredCount(count);

      const missing = await getMissingChunkIndices(meta.fileId, meta.totalChunks);
      setMissingIndices(missing);

      // Estimate remaining time
      const estimator = estimatorRef.current;
      setScansPerSec(estimator.scansPerSecond);
      setEtaFormatted(estimator.formatRemainingTime(missing.length));

      // Trigger completion reconstruction if 100% chunks collected
      if (count >= meta.totalChunks && meta.totalChunks > 0 && !reconstructResult && !isReconstructing) {
        setIsScanning(false);
        setIsReconstructing(true);
        try {
          const result = await reconstructFile(meta.fileId);
          setReconstructResult(result);
          setIsReconstructing(false);

          // Mark metadata completed in IDB
          await saveTransferMetadata({ ...meta, completedAt: Date.now() });
          refreshSavedTransfers();
        } catch (err) {
          console.error('Reconstruction failed:', err);
          setReconstructError(err.message);
          setIsReconstructing(false);
        }
      }
    } catch (err) {
      console.error('Error refreshing progress:', err);
    }
  };

  // Handler: Metadata QR scanned
  const handleMetadataScanned = async (meta) => {
    if (!activeMeta || activeMeta.fileId !== meta.fileId) {
      setActiveMeta(meta);
      await saveTransferMetadata(meta);
      refreshSavedTransfers();
      refreshProgress(meta);
    }
  };

  // Handler: Binary Chunk QR scanned
  const handleChunkScanned = async (chunkInfo) => {
    const { fileId, chunkIndex, totalChunks, chunkData } = chunkInfo;

    // Record scan timestamp in estimator
    estimatorRef.current.recordScan();

    // Auto-create fallback metadata if metadata QR was missed initially
    let currentMeta = activeMeta;
    if (!currentMeta || currentMeta.fileId !== fileId) {
      currentMeta = {
        fileId,
        fileName: `transfer_${fileId}`,
        fileSize: 0,
        compressedSize: 0,
        totalChunks,
        fileHash: '',
        compression: 'none'
      };
      setActiveMeta(currentMeta);
      await saveTransferMetadata(currentMeta);
      refreshSavedTransfers();
    }

    // Save chunk to IndexedDB
    const { isDuplicate } = await saveChunk(fileId, chunkIndex, chunkData);

    if (isDuplicate) {
      setDuplicateCount(prev => prev + 1);
    } else {
      refreshProgress(currentMeta);
    }
  };

  // Handler: CRC32 failure
  const handleCRCFailed = () => {
    setFailedCRCCount(prev => prev + 1);
  };

  // Resume an incomplete transfer from IndexedDB list
  const handleResumeTransfer = async (transferRecord) => {
    setActiveMeta(transferRecord);
    setReconstructResult(null);
    setReconstructError(null);
    setIsScanning(true);
    refreshProgress(transferRecord);
  };

  // Delete a transfer from IndexedDB
  const handleDeleteTransfer = async (fileId) => {
    await deleteTransfer(fileId);
    if (activeMeta && activeMeta.fileId === fileId) {
      setActiveMeta(null);
      setStoredCount(0);
      setMissingIndices([]);
      setReconstructResult(null);
    }
    refreshSavedTransfers();
  };

  // Reset entire decoder state
  const handleResetDecoder = () => {
    setActiveMeta(null);
    setStoredCount(0);
    setMissingIndices([]);
    setDuplicateCount(0);
    setFailedCRCCount(0);
    setReconstructResult(null);
    setReconstructError(null);
    setIsScanning(true);
  };

  return (
    <div className="space-y-6 max-w-4xl mx-auto pb-12">
      {/* Top Controls Bar */}
      <div className="flex items-center justify-between bg-slate-900 border border-slate-800 p-3 rounded-2xl">
        <span className="text-xs text-slate-300 font-semibold uppercase tracking-wider px-2">
          Decoder Scanner Engine
        </span>
        <div className="flex items-center gap-2">
          <button
            onClick={() => setIsScanning(!isScanning)}
            className={`px-3 py-1.5 rounded-xl font-semibold text-xs flex items-center gap-1.5 transition-all ${
              isScanning
                ? 'bg-amber-500/20 text-amber-400 border border-amber-500/30 hover:bg-amber-500/30'
                : 'bg-emerald-500/20 text-emerald-400 border border-emerald-500/30 hover:bg-emerald-500/30'
            }`}
          >
            {isScanning ? <Pause className="w-3.5 h-3.5" /> : <Play className="w-3.5 h-3.5" />}
            <span>{isScanning ? 'Pause Scanner' : 'Resume Scanner'}</span>
          </button>

          <button
            onClick={handleResetDecoder}
            className="p-1.5 rounded-xl bg-slate-800 border border-slate-700 text-slate-300 hover:text-white transition-all"
            title="Reset Scanner"
          >
            <RefreshCcw className="w-4 h-4" />
          </button>
        </div>
      </div>

      {/* Completion & Download Card (Appears on 100% verified reconstruction) */}
      <DownloadPanel
        reconstructResult={reconstructResult}
        isReconstructing={isReconstructing}
        reconstructError={reconstructError}
        onReset={handleResetDecoder}
      />

      {/* Live Camera Scanner Feed */}
      {!reconstructResult && (
        <CameraScanner
          onMetadataScanned={handleMetadataScanned}
          onChunkScanned={handleChunkScanned}
          onCRCFailed={handleCRCFailed}
          isScanning={isScanning}
          setIsScanning={setIsScanning}
        />
      )}

      {/* Transfer Progress Stats */}
      <ProgressPanel
        meta={activeMeta}
        storedCount={storedCount}
        duplicateCount={duplicateCount}
        failedCRCCount={failedCRCCount}
        etaFormatted={etaFormatted}
        scansPerSec={scansPerSec}
      />

      {/* Missing Chunks Indicator Grid */}
      <ChunkStatus
        missingIndices={missingIndices}
        totalChunks={activeMeta?.totalChunks || 0}
      />

      {/* Resume Partial Transfers from IndexedDB */}
      <ResumePanel
        transfers={savedTransfers}
        activeFileId={activeMeta?.fileId}
        onResumeTransfer={handleResumeTransfer}
        onDeleteTransfer={handleDeleteTransfer}
      />
    </div>
  );
}
