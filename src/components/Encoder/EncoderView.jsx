import React, { useState, useEffect, useRef } from 'react';
import FileUpload from './FileUpload.jsx';
import MetaPanel from './MetaPanel.jsx';
import QRDisplay from './QRDisplay.jsx';
import ControlsPanel from './ControlsPanel.jsx';
import { compressData } from '../../lib/compression.js';
import { calculateSHA256 } from '../../lib/hash.js';
import { splitIntoChunks } from '../../lib/chunker.js';
import { buildChunkPayload, createMetadataPayload } from '../../lib/binaryProtocol.js';
import { determineDisplayMode, getModeFrameDuration } from '../../lib/displayModes.js';
import QRCode from 'qrcode';

export default function EncoderView() {
  const [file, setFile] = useState(null);
  const [compressEnabled, setCompressEnabled] = useState(true);
  const [speedSeconds, setSpeedSeconds] = useState(10);
  const [ecLevel, setEcLevel] = useState('M');

  // Encoding & QR display states
  const [isEncoding, setIsEncoding] = useState(false);
  const [metadata, setMetadata] = useState(null);
  const [metadataQRUrl, setMetadataQRUrl] = useState(null);
  const [chunkPayloads, setChunkPayloads] = useState([]);
  const [currentQRUrl, setCurrentQRUrl] = useState(null);
  
  const [currentIndex, setCurrentIndex] = useState(0);
  const [isMetadataDisplayed, setIsMetadataDisplayed] = useState(true);
  const [mode, setMode] = useState('SEQUENTIAL');
  const [loopCount, setLoopCount] = useState(1);
  const [isPaused, setIsPaused] = useState(false);
  const [countdownSeconds, setCountdownSeconds] = useState(speedSeconds);
  const [isBlankFrame, setIsBlankFrame] = useState(false);

  const qrCacheRef = useRef(new Map());
  const timerRef = useRef(null);

  // File selection & ingestion
  const handleFileSelect = (selectedFile) => {
    setFile(selectedFile);
    setIsEncoding(false);
    setMetadata(null);
    setChunkPayloads([]);
    qrCacheRef.current.clear();

    // Default compression: ON for files > 1MB, OFF for files < 1MB
    if (selectedFile.size > 1024 * 1024) {
      setCompressEnabled(true);
    } else {
      setCompressEnabled(false);
    }
  };

  // Start Encoding Pipeline
  const handleStartEncoding = async () => {
    if (!file) return;

    try {
      const arrayBuffer = await file.arrayBuffer();
      const rawBytes = new Uint8Array(arrayBuffer);

      // Compress (if enabled)
      const { compressedData, isCompressed, originalSize, compressedSize, ratio } = compressData(rawBytes, compressEnabled);

      // Hash calculation (Web Crypto SHA-256)
      const fileHash = await calculateSHA256(compressedData);

      // Random uint32 file_id
      const fileId = crypto.getRandomValues(new Uint32Array(1))[0];

      // Split into 1200 byte chunks
      const chunks = splitIntoChunks(compressedData, 1200);
      const totalChunks = chunks.length;

      // Build metadata payload
      const meta = {
        fileId,
        fileName: file.name,
        fileSize: originalSize,
        compressedSize,
        totalChunks,
        fileHash,
        compression: isCompressed ? 'gzip' : 'none',
        ratio
      };
      setMetadata(meta);

      // Build metadata QR Code DataURL
      const metaPayloadStr = createMetadataPayload(meta);
      const metaDataUrl = await QRCode.toDataURL(metaPayloadStr, {
        errorCorrectionLevel: ecLevel,
        margin: 4,
        width: 400
      });
      setMetadataQRUrl(metaDataUrl);

      // Build binary payload array
      const payloads = chunks.map((chunk, idx) =>
        buildChunkPayload(fileId, idx, totalChunks, chunk)
      );
      setChunkPayloads(payloads);

      // Reset state for QR animation loop
      setIsMetadataDisplayed(true);
      setCurrentIndex(0);
      setLoopCount(1);
      setIsPaused(false);
      setMode('SEQUENTIAL');
      setIsEncoding(true);
    } catch (err) {
      console.error('Encoding failed:', err);
      alert(`Encoding error: ${err.message}`);
    }
  };

  // Helper to get or generate QR Data URL asynchronously
  const getQRDataUrl = async (index) => {
    if (index === -1) return metadataQRUrl;
    if (qrCacheRef.current.has(index)) {
      return qrCacheRef.current.get(index);
    }
    if (chunkPayloads[index]) {
      const url = await QRCode.toDataURL(
        [{ data: chunkPayloads[index], mode: 'byte' }],
        { errorCorrectionLevel: ecLevel, margin: 4, width: 400 }
      );
      qrCacheRef.current.set(index, url);
      return url;
    }
    return null;
  };

  // Main QR Slide Loop Effect
  useEffect(() => {
    if (!isEncoding || isPaused) return;

    let targetDuration = speedSeconds * 1000;
    if (!isMetadataDisplayed) {
      targetDuration = getModeFrameDuration(mode, speedSeconds * 1000);
    }

    setCountdownSeconds(targetDuration / 1000);

    // Update displayed QR
    const updateQR = async () => {
      const activeIdx = isMetadataDisplayed ? -1 : currentIndex;
      const url = await getQRDataUrl(activeIdx);
      setCurrentQRUrl(url);
    };
    updateQR();

    const intervalMs = 100;
    let elapsed = 0;

    timerRef.current = setInterval(async () => {
      elapsed += intervalMs;
      const remaining = Math.max(0, (targetDuration - elapsed) / 1000);
      setCountdownSeconds(remaining);

      if (elapsed >= targetDuration) {
        clearInterval(timerRef.current);

        // 200ms white frame blanking transition
        setIsBlankFrame(true);
        setTimeout(async () => {
          setIsBlankFrame(false);

          if (isMetadataDisplayed) {
            setIsMetadataDisplayed(false);
            setCurrentIndex(0);
          } else {
            const nextIdx = currentIndex + 1;
            if (nextIdx >= chunkPayloads.length) {
              // Completed one full loop
              setLoopCount(prev => prev + 1);
              setCurrentIndex(0);
            } else {
              setCurrentIndex(nextIdx);
            }
          }
        }, 200);
      }
    }, intervalMs);

    return () => clearInterval(timerRef.current);
  }, [isEncoding, isPaused, isMetadataDisplayed, currentIndex, mode, speedSeconds, chunkPayloads.length]);

  return (
    <div className="space-y-8 max-w-4xl mx-auto pb-12">
      {!isEncoding ? (
        <FileUpload
          file={file}
          onFileSelect={handleFileSelect}
          compressEnabled={compressEnabled}
          setCompressEnabled={setCompressEnabled}
          speedSeconds={speedSeconds}
          setSpeedSeconds={setSpeedSeconds}
          ecLevel={ecLevel}
          setEcLevel={setEcLevel}
          onStartEncoding={handleStartEncoding}
          isEncoding={isEncoding}
        />
      ) : (
        <div className="space-y-6">
          <MetaPanel metadata={metadata} />

          <QRDisplay
            currentQRDataUrl={currentQRUrl}
            chunkIndex={currentIndex}
            totalChunks={metadata?.totalChunks || 0}
            isMetadata={isMetadataDisplayed}
            mode={mode}
            countdownSeconds={countdownSeconds}
            loopCount={loopCount}
            generatedCount={chunkPayloads.length}
            isPaused={isPaused}
            isBlankFrame={isBlankFrame}
          />

          <ControlsPanel
            isPaused={isPaused}
            onTogglePause={() => setIsPaused(!isPaused)}
            onReset={() => {
              setIsMetadataDisplayed(true);
              setCurrentIndex(0);
              setLoopCount(1);
              setIsPaused(false);
            }}
            onJumpToChunk={(chunkIdx) => {
              setIsMetadataDisplayed(false);
              setCurrentIndex(chunkIdx);
              setIsPaused(false);
            }}
            totalChunks={metadata?.totalChunks || 0}
            speedSeconds={speedSeconds}
            setSpeedSeconds={setSpeedSeconds}
          />

          <div className="text-center pt-4">
            <button
              onClick={() => setIsEncoding(false)}
              className="text-xs text-slate-400 hover:text-white underline font-mono"
            >
              ← Select a different file
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
