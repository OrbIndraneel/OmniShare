import React, { useRef, useEffect, useState } from 'react';
import jsQR from 'jsqr';
import { Camera, SwitchCamera, CheckCircle2, AlertTriangle, ScanLine } from 'lucide-react';
import { parseMetadataPayload, parseChunkPayload } from '../../lib/binaryProtocol.js';

export default function CameraScanner({
  onMetadataScanned,
  onChunkScanned,
  onCRCFailed,
  isScanning,
  setIsScanning
}) {
  const videoRef = useRef(null);
  const canvasRef = useRef(null);
  const [cameraError, setCameraError] = useState(null);
  const [facingMode, setFacingMode] = useState('environment'); // 'environment' | 'user'
  const [lastScannedText, setLastScannedText] = useState('');
  const [scanPulse, setScanPulse] = useState(false);

  const requestRef = useRef(null);

  // Initialize camera stream
  useEffect(() => {
    let stream = null;

    const startCamera = async () => {
      setCameraError(null);

      // Check for Secure Context / mediaDevices support
      if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
        if (window.location.protocol !== 'https:' && window.location.hostname !== 'localhost' && window.location.hostname !== '127.0.0.1') {
          setCameraError(
            `Camera access requires a Secure Context (HTTPS). Please open https://${window.location.host} in your browser and accept the self-signed certificate warning.`
          );
        } else {
          setCameraError(
            'Camera access is not supported by your browser or environment.'
          );
        }
        setIsScanning(false);
        return;
      }

      // Media constraints with fallbacks for mobile compatibility
      const constraintOptions = [
        { video: { facingMode, width: { ideal: 1280 }, height: { ideal: 720 } } },
        { video: { facingMode } },
        { video: true }
      ];

      let lastErr = null;
      for (const constraints of constraintOptions) {
        try {
          stream = await navigator.mediaDevices.getUserMedia(constraints);
          if (stream) break;
        } catch (err) {
          lastErr = err;
        }
      }

      if (stream) {
        if (videoRef.current) {
          videoRef.current.srcObject = stream;
          try {
            await videoRef.current.play();
          } catch (playErr) {
            console.warn('Video play deferred or blocked:', playErr);
          }
          setIsScanning(true);
        }
      } else {
        console.error('Camera access error:', lastErr);
        if (lastErr && (lastErr.name === 'NotAllowedError' || lastErr.name === 'PermissionDeniedError')) {
          setCameraError(
            'Camera permission was denied. Please allow camera access in your browser settings and refresh the page.'
          );
        } else if (lastErr && (lastErr.name === 'NotFoundError' || lastErr.name === 'DevicesNotFoundError')) {
          setCameraError('No camera hardware found on this device.');
        } else if (lastErr && (lastErr.name === 'NotReadableError' || lastErr.name === 'TrackStartError')) {
          setCameraError('Camera is currently in use by another application.');
        } else {
          setCameraError(
            lastErr?.message || 'Unable to access camera. Please check your browser permissions.'
          );
        }
        setIsScanning(false);
      }
    };

    startCamera();

    return () => {
      if (stream) {
        stream.getTracks().forEach(track => track.stop());
      }
      if (requestRef.current) {
        cancelAnimationFrame(requestRef.current);
      }
    };
  }, [facingMode]);

  // Frame processing loop
  useEffect(() => {
    if (!isScanning) return;

    const processFrame = () => {
      const video = videoRef.current;
      const canvas = canvasRef.current;

      if (video && canvas && video.readyState === video.HAVE_ENOUGH_DATA) {
        const ctx = canvas.getContext('2d', { willReadFrequently: true });
        canvas.width = video.videoWidth;
        canvas.height = video.videoHeight;

        ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
        const imageData = ctx.getImageData(0, 0, canvas.width, canvas.height);

        // Run jsQR detection
        const code = jsQR(imageData.data, imageData.width, imageData.height, {
          inversionAttempts: 'dontInvert'
        });

        if (code) {
          // Trigger visual scan pulse effect
          setScanPulse(true);
          setTimeout(() => setScanPulse(false), 300);

          try {
            // 1. Check if Metadata QR (UTF-8 string/JSON)
            const meta = parseMetadataPayload(code.data);
            if (meta) {
              setLastScannedText(`Metadata: ${meta.fileName} (${meta.totalChunks} chunks)`);
              onMetadataScanned(meta);
            } else if (code.binaryData && code.binaryData.length >= 16) {
              // 2. Binary Chunk QR (Use raw bytes from code.binaryData)
              const rawBytes = new Uint8Array(code.binaryData);
              try {
                const chunkInfo = parseChunkPayload(rawBytes);
                setLastScannedText(`Chunk #${chunkInfo.chunkIndex + 1} / ${chunkInfo.totalChunks}`);
                onChunkScanned(chunkInfo);
              } catch (crcErr) {
                console.warn(crcErr.message);
                onCRCFailed(crcErr);
              }
            }
          } catch (err) {
            console.warn('Decode error:', err);
          }
        }
      }

      requestRef.current = requestAnimationFrame(processFrame);
    };

    requestRef.current = requestAnimationFrame(processFrame);

    return () => {
      if (requestRef.current) {
        cancelAnimationFrame(requestRef.current);
      }
    };
  }, [isScanning, onMetadataScanned, onChunkScanned, onCRCFailed]);

  const toggleFacingMode = () => {
    setFacingMode(prev => (prev === 'environment' ? 'user' : 'environment'));
  };

  return (
    <div className="space-y-4">
      {/* Camera Feed Card */}
      <div className="relative w-full max-w-md mx-auto aspect-video sm:aspect-square bg-slate-900 rounded-3xl overflow-hidden border-2 border-slate-800 shadow-2xl shadow-emerald-500/10">
        <video
          ref={videoRef}
          autoPlay
          playsInline
          muted
          className="w-full h-full object-cover"
        />
        <canvas ref={canvasRef} className="hidden" />

        {/* Reticle / Scanner Overlay */}
        <div className="absolute inset-0 border-2 border-dashed border-emerald-500/40 rounded-3xl pointer-events-none flex items-center justify-center p-8">
          <div className="w-48 h-48 sm:w-64 sm:h-64 border-2 border-emerald-400/80 rounded-2xl relative">
            <div className="absolute top-0 left-0 w-4 h-4 border-t-4 border-l-4 border-emerald-400" />
            <div className="absolute top-0 right-0 w-4 h-4 border-t-4 border-r-4 border-emerald-400" />
            <div className="absolute bottom-0 left-0 w-4 h-4 border-b-4 border-l-4 border-emerald-400" />
            <div className="absolute bottom-0 right-0 w-4 h-4 border-b-4 border-r-4 border-emerald-400" />

            {/* Scan animation line */}
            <div className="w-full h-0.5 bg-gradient-to-r from-transparent via-emerald-400 to-transparent animate-scan-line shadow-lg shadow-emerald-400" />
          </div>
        </div>

        {/* Scan pulse feedback */}
        {scanPulse && (
          <div className="absolute inset-0 bg-emerald-500/20 backdrop-blur-xs transition-opacity duration-300 pointer-events-none flex items-center justify-center">
            <CheckCircle2 className="w-16 h-16 text-emerald-400 animate-ping" />
          </div>
        )}

        {/* Flip Camera Button */}
        <button
          onClick={toggleFacingMode}
          className="absolute top-4 right-4 p-2.5 rounded-xl bg-slate-900/80 backdrop-blur-md border border-slate-700 text-white hover:bg-slate-800 transition-all shadow-lg"
          title="Switch camera"
        >
          <SwitchCamera className="w-5 h-5" />
        </button>

        {/* Camera error message */}
        {cameraError && (
          <div className="absolute inset-0 bg-slate-950/90 p-6 flex flex-col items-center justify-center text-center space-y-3">
            <AlertTriangle className="w-12 h-12 text-amber-400" />
            <p className="text-sm font-semibold text-slate-200">{cameraError}</p>
          </div>
        )}

        {/* Status text badge */}
        {lastScannedText && (
          <div className="absolute bottom-3 left-1/2 -translate-x-1/2 bg-slate-950/90 text-emerald-400 border border-emerald-500/30 px-4 py-1.5 rounded-xl text-xs font-mono font-bold backdrop-blur-md truncate max-w-[85%]">
            ✓ {lastScannedText}
          </div>
        )}
      </div>
    </div>
  );
}
